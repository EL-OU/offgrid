package app.echostone.transport

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.ParcelUuid
import android.util.Log
import androidx.core.content.ContextCompat
import app.echostone.core.crypto.Crypto
import app.echostone.core.crypto.NodeId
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
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Bluetooth LE transport.
 *  - Discovery: connectable BLE advertising of the Echo Stone service UUID; the scan response
 *    carries [version][L2CAP PSM][8-byte rotating token]. No name or stable id is broadcast.
 *  - Data: BLE L2CAP connection-oriented channel (Android 10+), a reliable byte stream.
 *  - Who dials: the side with the lower token; the other side dials too after a grace
 *    period if nobody connected (covers one-way visibility). Duplicates are collapsed by the router.
 */
@SuppressLint("MissingPermission")
class BleTransport(
    private val context: Context,
    private val scope: CoroutineScope,
    private val isConnectedTo: (NodeId) -> Boolean,
    private val onLink: (FrameLink) -> Unit,
) : Transport {
    override val kind = TransportKind.BLE
    private val _status = MutableStateFlow(TransportStatus(kind, TransportState.STARTING))
    override val status: StateFlow<TransportStatus> = _status

    private val adapter: BluetoothAdapter? get() = context.getSystemService(BluetoothManager::class.java)?.adapter

    private class Sighting(val device: BluetoothDevice, val psm: Int, var rssi: Int, val firstSeen: Long, var lastSeen: Long)

    private val sightings = ConcurrentHashMap<String, Sighting>()
    private val outboundLinks = ConcurrentHashMap<String, BleLink>()
    private val inboundLinks: MutableSet<BleLink> = ConcurrentHashMap.newKeySet()
    private val tokenToNode = ConcurrentHashMap<String, NodeId>()
    private val dialing: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val failures = ConcurrentHashMap<String, Int>()
    private val nextAttempt = ConcurrentHashMap<String, Long>()
    @Volatile private var lastInboundAt = 0L

    private var token: ByteArray = Crypto.random(8)
    private var server: BluetoothServerSocket? = null
    private var jobs = mutableListOf<Job>()
    private var advertiseCallback: AdvertiseCallback? = null
    private var scanCallback: ScanCallback? = null
    @Volatile private var wanted = false
    /** Battery saver: slower scanning/advertising (finds people a bit later, uses much less power). */
    @Volatile var lowPower = false
        set(v) { if (field != v) { field = v; if (wanted) { stopRadio(); startRadio() } } }
    private var receiverRegistered = false

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1)) {
                BluetoothAdapter.STATE_ON -> if (wanted) { stopRadio(); startRadio() }
                BluetoothAdapter.STATE_OFF -> { stopRadio(); _status.value = TransportStatus(kind, TransportState.RADIO_OFF) }
            }
        }
    }

    override fun start() {
        wanted = true
        if (!receiverRegistered) {
            ContextCompat.registerReceiver(context, stateReceiver, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
            receiverRegistered = true
        }
        startRadio()
    }

    override fun stop() {
        wanted = false
        if (receiverRegistered) { runCatching { context.unregisterReceiver(stateReceiver) }; receiverRegistered = false }
        stopRadio()
        _status.value = TransportStatus(kind, TransportState.DISABLED_BY_USER)
    }

    private fun startRadio() {
        val a = adapter
        when {
            a == null -> { _status.value = TransportStatus(kind, TransportState.UNSUPPORTED, detail = "No Bluetooth adapter"); return }
            !Permissions.hasBle(context) -> { _status.value = TransportStatus(kind, TransportState.MISSING_PERMISSION); return }
            !a.isEnabled -> { _status.value = TransportStatus(kind, TransportState.RADIO_OFF); return }
        }
        try {
            val srv = a!!.listenUsingInsecureL2capChannel()
            server = srv
            jobs += scope.launch(Dispatchers.IO) { acceptLoop(srv) }
            val advertising = startAdvertising(a, srv.psm)
            startScanning(a)
            jobs += scope.launch { maintenanceLoop() }
            _status.value = TransportStatus(
                kind, TransportState.RUNNING, 0,
                detail = if (advertising) null else "This phone cannot advertise over BLE; it can still find and connect to others",
            )
        } catch (e: Exception) {
            Log.w(TAG, "BLE start failed", e)
            _status.value = TransportStatus(kind, TransportState.ERROR, detail = e.message)
        }
    }

    private fun stopRadio() {
        jobs.forEach { it.cancel() }; jobs.clear()
        runCatching { server?.close() }; server = null
        val a = adapter
        advertiseCallback?.let { cb -> runCatching { a?.bluetoothLeAdvertiser?.stopAdvertising(cb) } }; advertiseCallback = null
        scanCallback?.let { cb -> runCatching { a?.bluetoothLeScanner?.stopScan(cb) } }; scanCallback = null
        outboundLinks.values.forEach { it.close() }; outboundLinks.clear()
        inboundLinks.forEach { it.close() }; inboundLinks.clear()
        sightings.clear()
    }

    private suspend fun acceptLoop(srv: BluetoothServerSocket) {
        while (scope.isActive) {
            val socket = try { srv.accept() } catch (e: IOException) { break }
            lastInboundAt = System.currentTimeMillis()
            if (inboundLinks.size + outboundLinks.size >= MAX_LINKS) { runCatching { socket.close() }; continue }
            lateinit var link: BleLink
            link = BleLink(socket, outbound = false) { inboundLinks.remove(link) }
            inboundLinks += link
            onLink(link)
        }
    }

    private fun startAdvertising(a: BluetoothAdapter, psm: Int): Boolean {
        val advertiser = a.bluetoothLeAdvertiser ?: return false
        advertiseCallback?.let { runCatching { advertiser.stopAdvertising(it) } }
        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(if (lowPower) AdvertiseSettings.ADVERTISE_MODE_LOW_POWER else AdvertiseSettings.ADVERTISE_MODE_BALANCED)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
            .setConnectable(true)
            .setTimeout(0)
            .build()
        val data = AdvertiseData.Builder()
            .addServiceUuid(ParcelUuid(SERVICE_UUID))
            .setIncludeDeviceName(false).setIncludeTxPowerLevel(false)
            .build()
        val payload = byteArrayOf(PROTOCOL_VERSION, (psm ushr 8).toByte(), psm.toByte()) + token
        val response = AdvertiseData.Builder()
            .addServiceData(ParcelUuid(SERVICE_UUID), payload)
            .setIncludeDeviceName(false).setIncludeTxPowerLevel(false)
            .build()
        val cb = object : AdvertiseCallback() {
            override fun onStartFailure(errorCode: Int) {
                Log.w(TAG, "advertise failed: $errorCode")
                _status.value = _status.value.copy(detail = "BLE advertising failed (code $errorCode)")
            }
        }
        advertiseCallback = cb
        advertiser.startAdvertising(settings, data, response, cb)
        return true
    }

    private fun startScanning(a: BluetoothAdapter) {
        val scanner = a.bluetoothLeScanner ?: return
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) = onSighting(result)
            override fun onBatchScanResults(results: MutableList<ScanResult>) = results.forEach { onSighting(it) }
            override fun onScanFailed(errorCode: Int) {
                _status.value = _status.value.copy(state = TransportState.ERROR, detail = "BLE scan failed (code $errorCode)")
            }
        }
        scanCallback = cb
        val filter = ScanFilter.Builder().setServiceUuid(ParcelUuid(SERVICE_UUID)).build()
        val settings = ScanSettings.Builder().setScanMode(if (lowPower) ScanSettings.SCAN_MODE_LOW_POWER else ScanSettings.SCAN_MODE_BALANCED).build()
        scanner.startScan(listOf(filter), settings, cb)
    }

    private fun onSighting(r: ScanResult) {
        val data = r.scanRecord?.getServiceData(ParcelUuid(SERVICE_UUID)) ?: return
        if (data.size < 11 || data[0] != PROTOCOL_VERSION) return
        val psm = ((data[1].toInt() and 0xFF) shl 8) or (data[2].toInt() and 0xFF)
        val tok = data.copyOfRange(3, 11).toHex()
        if (tok == token.toHex()) return
        val now = System.currentTimeMillis()
        val s = sightings[tok]
        if (s == null || s.psm != psm || s.device.address != r.device.address) {
            sightings[tok] = Sighting(r.device, psm, r.rssi, s?.firstSeen ?: now, now)
        } else { s.rssi = r.rssi; s.lastSeen = now }
        outboundLinks[tok]?.rssi = r.rssi
    }

    private suspend fun maintenanceLoop() {
        var lastRotation = System.currentTimeMillis()
        while (scope.isActive) {
            val now = System.currentTimeMillis()
            sightings.entries.removeIf { now - it.value.lastSeen > SIGHTING_TTL_MS }
            _status.value = _status.value.copy(discovered = sightings.size)
            val myToken = token.toHex()
            for ((tok, s) in sightings) {
                if (tok in dialing || outboundLinks.containsKey(tok)) continue
                if ((nextAttempt[tok] ?: 0) > now) continue
                if (tokenToNode[tok]?.let(isConnectedTo) == true) continue
                if (inboundLinks.size + outboundLinks.size >= MAX_LINKS) break
                val iDial = myToken < tok
                val fallback = now - s.firstSeen > FALLBACK_DIAL_MS && lastInboundAt < s.firstSeen
                if (iDial || fallback) dial(tok, s)
            }
            if (now - lastRotation > TOKEN_ROTATION_MS) {
                lastRotation = now
                token = Crypto.random(8)
                adapter?.let { a -> server?.let { srv -> runCatching { startAdvertising(a, srv.psm) } } }
            }
            delay(3_000)
        }
    }

    private fun dial(tok: String, s: Sighting) {
        dialing += tok
        scope.launch(Dispatchers.IO) {
            try {
                val socket = s.device.createInsecureL2capChannel(s.psm)
                socket.connect()
                lateinit var link: BleLink
                link = BleLink(socket, outbound = true) { outboundLinks.remove(tok, link) }
                link.rssi = s.rssi
                link.authListener = { node -> tokenToNode[tok] = node }
                outboundLinks[tok] = link
                failures.remove(tok)
                onLink(link)
            } catch (e: Exception) {
                val n = (failures[tok] ?: 0) + 1
                failures[tok] = n
                nextAttempt[tok] = System.currentTimeMillis() + (5_000L shl minOf(n, 5)) // 10s .. 160s backoff
                Log.d(TAG, "L2CAP dial failed ($n): ${e.message}")
            } finally {
                dialing -= tok
            }
        }
    }

    private class BleLink(socket: BluetoothSocket, outbound: Boolean, onClosed: () -> Unit) : StreamFrameLink(
        socket.inputStream, socket.outputStream, TransportKind.BLE,
        "BLE ${if (outbound) "→" else "←"} ${socket.remoteDevice?.address?.takeLast(5) ?: "?"}",
        outbound,
        onClose = { runCatching { socket.close() }; onClosed() },
    )

    companion object {
        private const val TAG = "EchoBle"
        /** Random 128-bit UUID owned by this project. */
        val SERVICE_UUID: UUID = UUID.fromString("7f2c1b9e-4d3a-4e8b-9a61-0ff9d1c0a5e1")
        private const val PROTOCOL_VERSION: Byte = 1
        private const val MAX_LINKS = 6
        private const val SIGHTING_TTL_MS = 30_000L
        private const val FALLBACK_DIAL_MS = 25_000L
        private const val TOKEN_ROTATION_MS = 15 * 60_000L
    }
}
