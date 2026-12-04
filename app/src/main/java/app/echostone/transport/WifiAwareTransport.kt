package app.echostone.transport

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.aware.AttachCallback
import android.net.wifi.aware.DiscoverySessionCallback
import android.net.wifi.aware.PeerHandle
import android.net.wifi.aware.PublishConfig
import android.net.wifi.aware.PublishDiscoverySession
import android.net.wifi.aware.SubscribeConfig
import android.net.wifi.aware.SubscribeDiscoverySession
import android.net.wifi.aware.WifiAwareManager
import android.net.wifi.aware.WifiAwareNetworkInfo
import android.net.wifi.aware.WifiAwareNetworkSpecifier
import android.net.wifi.aware.WifiAwareSession
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import androidx.core.content.ContextCompat
import app.echostone.core.crypto.Crypto
import app.echostone.core.mesh.FrameLink
import app.echostone.core.mesh.StreamFrameLink
import app.echostone.core.mesh.TransportKind
import app.echostone.core.util.toHex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.IOException
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap

/**
 * Wi-Fi Aware (NAN) transport — infrastructure-free Wi-Fi between nearby phones.
 * Only on devices reporting FEATURE_WIFI_AWARE (e.g. Pixel 2+, many Samsung Galaxy S/Note).
 *
 * Flow: every phone publishes AND subscribes "echostone.mesh" with its token as service info.
 * The subscriber with the lower token sends a message to the publisher, both sides request
 * a NAN data path (PSK), the publisher serves TCP on an ephemeral port, the subscriber
 * connects over the peer's IPv6 link-local address.
 * The NAN passphrase only gates the data path; real security is Echo Stone's own handshake.
 */
@SuppressLint("MissingPermission")
class WifiAwareTransport(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onLink: (FrameLink) -> Unit,
) : Transport {
    override val kind = TransportKind.WIFI_AWARE
    private val _status = MutableStateFlow(TransportStatus(kind, TransportState.STARTING))
    override val status: StateFlow<TransportStatus> = _status

    private val supported = context.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI_AWARE)
    private val aware: WifiAwareManager? = if (supported) context.getSystemService(WifiAwareManager::class.java) else null
    private val cm = context.getSystemService(ConnectivityManager::class.java)
    private val thread = HandlerThread("echostone-aware").apply { start() }
    private val handler = Handler(thread.looper)

    private val token = Crypto.random(6).toHex()
    private var session: WifiAwareSession? = null
    private var publish: PublishDiscoverySession? = null
    private var subscribe: SubscribeDiscoverySession? = null
    private val peersSeen = ConcurrentHashMap<String, Long>()
    private val connectedTokens: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val callbacks = ConcurrentHashMap<String, ConnectivityManager.NetworkCallback>()
    private var receiverRegistered = false
    @Volatile private var wanted = false

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (aware?.isAvailable == true) { if (wanted && session == null) attach() } else { teardown(); _status.value = TransportStatus(kind, TransportState.RADIO_OFF, detail = "Wi-Fi Aware unavailable (Wi-Fi off or hotspot on)") }
        }
    }

    override fun start() {
        wanted = true
        if (aware == null) { _status.value = TransportStatus(kind, TransportState.UNSUPPORTED, detail = "This phone has no Wi-Fi Aware hardware"); return }
        if (!Permissions.hasWifiP2p(context)) { _status.value = TransportStatus(kind, TransportState.MISSING_PERMISSION); return }
        if (!receiverRegistered) {
            ContextCompat.registerReceiver(context, stateReceiver, IntentFilter(WifiAwareManager.ACTION_WIFI_AWARE_STATE_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
            receiverRegistered = true
        }
        if (!aware.isAvailable) { _status.value = TransportStatus(kind, TransportState.RADIO_OFF); return }
        attach()
    }

    override fun stop() {
        wanted = false
        if (receiverRegistered) { runCatching { context.unregisterReceiver(stateReceiver) }; receiverRegistered = false }
        teardown()
        _status.value = TransportStatus(kind, if (aware == null) TransportState.UNSUPPORTED else TransportState.DISABLED_BY_USER)
    }

    private fun teardown() {
        callbacks.values.forEach { runCatching { cm.unregisterNetworkCallback(it) } }; callbacks.clear()
        publish?.close(); subscribe?.close(); session?.close()
        publish = null; subscribe = null; session = null
        connectedTokens.clear(); peersSeen.clear()
    }

    private fun attach() {
        aware?.attach(object : AttachCallback() {
            override fun onAttached(s: WifiAwareSession) {
                session = s
                startPublish(s); startSubscribe(s)
                _status.value = TransportStatus(kind, TransportState.RUNNING, peersSeen.size)
            }
            override fun onAttachFailed() { _status.value = TransportStatus(kind, TransportState.ERROR, detail = "Wi-Fi Aware attach failed") }
        }, handler)
    }

    private fun startPublish(s: WifiAwareSession) {
        val cfg = PublishConfig.Builder().setServiceName(SERVICE).setServiceSpecificInfo(token.toByteArray()).build()
        s.publish(cfg, object : DiscoverySessionCallback() {
            override fun onPublishStarted(session: PublishDiscoverySession) { publish = session }
            override fun onMessageReceived(peerHandle: PeerHandle, message: ByteArray) {
                val tok = String(message)
                if (tok.length != token.length || tok in connectedTokens) return
                connectedTokens += tok
                servePeer(peerHandle, tok)
            }
        }, handler)
    }

    private fun startSubscribe(s: WifiAwareSession) {
        val cfg = SubscribeConfig.Builder().setServiceName(SERVICE).build()
        s.subscribe(cfg, object : DiscoverySessionCallback() {
            override fun onSubscribeStarted(session: SubscribeDiscoverySession) { subscribe = session }
            override fun onServiceDiscovered(peerHandle: PeerHandle, serviceSpecificInfo: ByteArray, matchFilter: MutableList<ByteArray>) {
                val tok = String(serviceSpecificInfo)
                if (tok == token) return
                peersSeen[tok] = System.currentTimeMillis()
                _status.value = _status.value.copy(discovered = peersSeen.size)
                if (token < tok && tok !in connectedTokens) {
                    connectedTokens += tok
                    subscribe?.sendMessage(peerHandle, tok.hashCode(), token.toByteArray())
                    requestAsSubscriber(peerHandle, tok)
                }
            }
        }, handler)
    }

    /** Publisher side: open a server socket and request the data path that carries its port. */
    private fun servePeer(peer: PeerHandle, tok: String) {
        val pub = publish ?: return
        val srv = try { ServerSocket(0) } catch (e: IOException) { connectedTokens -= tok; return }
        val spec = WifiAwareNetworkSpecifier.Builder(pub, peer).setPskPassphrase(PSK).setPort(srv.localPort).build()
        val req = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI_AWARE).setNetworkSpecifier(spec).build()
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                scope.launch(Dispatchers.IO) {
                    try {
                        srv.soTimeout = 30_000
                        val s = srv.accept()
                        register(s, outbound = false, tok)
                    } catch (e: IOException) { release(tok) } finally { runCatching { srv.close() } }
                }
            }
            override fun onLost(network: Network) { release(tok) }
            override fun onUnavailable() { runCatching { srv.close() }; release(tok) }
        }
        callbacks[tok] = cb
        cm.requestNetwork(req, cb, handler, 30_000)
    }

    /** Subscriber side: once the data path is up, read the peer's IPv6 + port and connect. */
    private fun requestAsSubscriber(peer: PeerHandle, tok: String) {
        val sub = subscribe ?: return
        val spec = WifiAwareNetworkSpecifier.Builder(sub, peer).setPskPassphrase(PSK).build()
        val req = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI_AWARE).setNetworkSpecifier(spec).build()
        val cb = object : ConnectivityManager.NetworkCallback() {
            @Volatile var connected = false
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                if (connected) return
                val info = caps.transportInfo as? WifiAwareNetworkInfo ?: return
                val addr = info.peerIpv6Addr ?: return
                val port = info.port
                if (port <= 0) return
                connected = true
                scope.launch(Dispatchers.IO) {
                    try {
                        val s: Socket = network.socketFactory.createSocket(addr, port)
                        register(s, outbound = true, tok)
                    } catch (e: IOException) { Log.d(TAG, "aware connect failed: ${e.message}"); release(tok) }
                }
            }
            override fun onLost(network: Network) { release(tok) }
            override fun onUnavailable() { release(tok) }
        }
        callbacks[tok] = cb
        cm.requestNetwork(req, cb, handler, 30_000)
    }

    private fun register(s: Socket, outbound: Boolean, tok: String) {
        s.tcpNoDelay = true
        val link = StreamFrameLink(s.getInputStream(), s.getOutputStream(), TransportKind.WIFI_AWARE,
            "Wi-Fi Aware ${if (outbound) "→" else "←"} $tok", outbound, onClose = { runCatching { s.close() }; release(tok) })
        onLink(link)
    }

    private fun release(tok: String) {
        connectedTokens -= tok
        callbacks.remove(tok)?.let { runCatching { cm.unregisterNetworkCallback(it) } }
    }

    companion object {
        private const val TAG = "EchoAware"
        private const val SERVICE = "echostone.mesh"
        private const val PSK = "echostone-nan-datapath-v1"
    }
}
