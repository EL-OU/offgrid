package app.echostone.transport

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.wifi.WpsInfo
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pInfo
import android.net.wifi.p2p.WifiP2pManager
import android.net.wifi.p2p.nsd.WifiP2pDnsSdServiceInfo
import android.net.wifi.p2p.nsd.WifiP2pDnsSdServiceRequest
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import app.echostone.core.crypto.Crypto
import app.echostone.core.mesh.FrameLink
import app.echostone.core.mesh.StreamFrameLink
import app.echostone.core.mesh.TransportKind
import app.echostone.core.util.toHex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap

/**
 * Wi-Fi Direct (P2P) transport for high-throughput links (photos, video, bulk sync).
 *
 *  - Discovery: DNS-SD service "_echostone._tcp" with instance name "es-<token>".
 *  - Group formation: the side with the lower token initiates `connect()`. Android may show a
 *    one-time system confirmation dialog on the receiving phone (vendor-dependent).
 *  - Data: the group owner listens on TCP [PORT]; clients connect to the owner's address.
 *  - Limitation: a phone can be in only one P2P group at a time, so Wi-Fi Direct forms
 *    star-shaped clusters; BLE links bridge between clusters.
 */
@SuppressLint("MissingPermission")
class WifiDirectTransport(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onLink: (FrameLink) -> Unit,
) : Transport {
    override val kind = TransportKind.WIFI_DIRECT
    private val _status = MutableStateFlow(TransportStatus(kind, TransportState.STARTING))
    override val status: StateFlow<TransportStatus> = _status

    private val manager: WifiP2pManager? = context.getSystemService(WifiP2pManager::class.java)
    private var channel: WifiP2pManager.Channel? = null
    private val token = Crypto.random(6).toHex()
    private val discovered = ConcurrentHashMap<String, Pair<String, Long>>() // token -> (deviceAddress, lastSeen)
    private val links: MutableSet<FrameLink> = ConcurrentHashMap.newKeySet()
    private var server: ServerSocket? = null
    private var jobs = mutableListOf<Job>()
    @Volatile private var inGroup = false
    @Volatile private var connecting = false
    @Volatile private var clientConnectedTo: String? = null
    private var receiverRegistered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION -> {
                    val enabled = i.getIntExtra(WifiP2pManager.EXTRA_WIFI_STATE, -1) == WifiP2pManager.WIFI_P2P_STATE_ENABLED
                    if (!enabled) _status.value = TransportStatus(kind, TransportState.RADIO_OFF)
                    else if (_status.value.state == TransportState.RADIO_OFF) startDiscovery()
                }
                WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> {
                    manager?.requestConnectionInfo(channel) { info -> onConnectionInfo(info) }
                }
            }
        }
    }

    override fun start() {
        when {
            manager == null || !context.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT) -> {
                _status.value = TransportStatus(kind, TransportState.UNSUPPORTED, detail = "Wi-Fi Direct not available on this phone"); return
            }
            !Permissions.hasWifiP2p(context) -> { _status.value = TransportStatus(kind, TransportState.MISSING_PERMISSION); return }
        }
        channel = manager!!.initialize(context, Looper.getMainLooper()) {
            _status.value = _status.value.copy(state = TransportState.ERROR, detail = "Wi-Fi Direct channel lost")
        }
        if (!receiverRegistered) {
            val filter = IntentFilter().apply {
                addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
                addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
            }
            ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            receiverRegistered = true
        }
        startDiscovery()
        jobs += scope.launch { maintenanceLoop() }
    }

    override fun stop() {
        jobs.forEach { it.cancel() }; jobs.clear()
        if (receiverRegistered) { runCatching { context.unregisterReceiver(receiver) }; receiverRegistered = false }
        links.forEach { it.close() }; links.clear()
        runCatching { server?.close() }; server = null
        manager?.let { m ->
            channel?.let { ch ->
                m.clearLocalServices(ch, null); m.clearServiceRequests(ch, null); m.removeGroup(ch, null)
            }
        }
        inGroup = false
        _status.value = TransportStatus(kind, TransportState.DISABLED_BY_USER)
    }

    private fun startDiscovery() {
        val m = manager ?: return
        val ch = channel ?: return
        val info = WifiP2pDnsSdServiceInfo.newInstance("es-$token", SERVICE_TYPE, mapOf("v" to "1"))
        m.clearLocalServices(ch, object : WifiP2pManager.ActionListener {
            override fun onSuccess() { m.addLocalService(ch, info, logListener("addLocalService")) }
            override fun onFailure(reason: Int) { m.addLocalService(ch, info, logListener("addLocalService")) }
        })
        m.setDnsSdResponseListeners(ch, { instanceName, registrationType, device ->
            if (registrationType.startsWith(SERVICE_TYPE) && instanceName.startsWith("es-")) {
                val tok = instanceName.removePrefix("es-")
                if (tok != token) discovered[tok] = device.deviceAddress to System.currentTimeMillis()
            }
        }, null)
        m.clearServiceRequests(ch, object : WifiP2pManager.ActionListener {
            override fun onSuccess() { m.addServiceRequest(ch, WifiP2pDnsSdServiceRequest.newInstance(), logListener("addServiceRequest")) }
            override fun onFailure(reason: Int) { m.addServiceRequest(ch, WifiP2pDnsSdServiceRequest.newInstance(), logListener("addServiceRequest")) }
        })
        _status.value = TransportStatus(kind, TransportState.RUNNING, discovered.size)
    }

    private suspend fun maintenanceLoop() {
        while (scope.isActive) {
            val m = manager; val ch = channel
            if (m != null && ch != null) {
                // Service discovery stops after ~2 minutes on most devices; refresh it.
                m.discoverServices(ch, logListener("discoverServices"))
                val now = System.currentTimeMillis()
                discovered.entries.removeIf { now - it.value.second > 120_000 }
                _status.value = _status.value.copy(discovered = discovered.size)
                if (!inGroup && !connecting) {
                    discovered.entries.filter { it.key > token }.minByOrNull { it.key }?.let { (_, v) -> connectTo(v.first) }
                }
            }
            delay(20_000)
        }
    }

    private fun connectTo(address: String) {
        val m = manager ?: return
        val ch = channel ?: return
        connecting = true
        val config = WifiP2pConfig().apply {
            deviceAddress = address
            wps.setup = WpsInfo.PBC
            groupOwnerIntent = 15 // initiator prefers to own the group so several peers can join it
        }
        m.connect(ch, config, object : WifiP2pManager.ActionListener {
            override fun onSuccess() { scope.launch { delay(30_000); connecting = false } }
            override fun onFailure(reason: Int) { connecting = false; Log.d(TAG, "connect failed $reason") }
        })
    }

    private fun onConnectionInfo(info: WifiP2pInfo?) {
        if (info == null || !info.groupFormed) {
            inGroup = false; clientConnectedTo = null
            return
        }
        inGroup = true; connecting = false
        if (info.isGroupOwner) {
            if (server == null) startServer()
        } else {
            val owner = info.groupOwnerAddress?.hostAddress ?: return
            if (clientConnectedTo == owner) return
            clientConnectedTo = owner
            jobs += scope.launch(Dispatchers.IO) { connectClient(owner) }
        }
    }

    private fun startServer() {
        val srv = try { ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(PORT)) } } catch (e: IOException) {
            Log.w(TAG, "server bind failed", e); return
        }
        server = srv
        jobs += scope.launch(Dispatchers.IO) {
            while (isActive) {
                val s = try { srv.accept() } catch (e: IOException) { break }
                register(s, outbound = false)
            }
            server = null
        }
    }

    private suspend fun connectClient(host: String) {
        repeat(6) { attempt ->
            try {
                val s = Socket()
                s.connect(InetSocketAddress(host, PORT), 5_000)
                register(s, outbound = true)
                return
            } catch (e: IOException) {
                delay(1_000L * (attempt + 1))
            }
        }
        clientConnectedTo = null
    }

    private fun register(s: Socket, outbound: Boolean) {
        s.tcpNoDelay = true
        s.keepAlive = true
        lateinit var link: StreamFrameLink
        link = StreamFrameLink(s.getInputStream(), s.getOutputStream(), TransportKind.WIFI_DIRECT,
            "Wi-Fi Direct ${if (outbound) "→" else "←"} ${s.inetAddress.hostAddress}", outbound,
            onClose = {
                runCatching { s.close() }; links.remove(link)
                if (outbound) clientConnectedTo = null
            })
        links += link
        onLink(link)
    }

    private fun logListener(op: String) = object : WifiP2pManager.ActionListener {
        override fun onSuccess() {}
        override fun onFailure(reason: Int) { Log.d(TAG, "$op failed: $reason") }
    }

    companion object {
        private const val TAG = "EchoP2p"
        private const val SERVICE_TYPE = "_echostone._tcp"
        const val PORT = 47321
    }
}
