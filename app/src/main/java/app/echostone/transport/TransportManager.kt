package app.echostone.transport

import android.content.Context
import app.echostone.core.mesh.MeshNode
import app.echostone.core.mesh.TransportKind
import app.echostone.core.protocol.Capabilities
import app.echostone.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/** Owns all radios and feeds every connection they produce into the mesh router. */
class TransportManager(context: Context, private val mesh: MeshNode, private val settings: SettingsStore, scope: CoroutineScope) {
    private val app = context.applicationContext
    private val ble = BleTransport(app, scope, mesh::isConnectedTo) { mesh.attach(it) }
    private val wifiDirect = WifiDirectTransport(app, scope) { mesh.attach(it) }
    private val wifiAware = WifiAwareTransport(app, scope) { mesh.attach(it) }
    private val all: List<Transport> = listOf(ble, wifiDirect, wifiAware)
    @Volatile var running = false
        private set

    val statuses: StateFlow<List<TransportStatus>> =
        combine(all.map { it.status }) { it.toList() }.stateIn(scope, SharingStarted.Eagerly, all.map { it.status.value })

    /** Nearby Echo Stone devices heard on any radio (max over radios, since one phone appears on several). */
    val nearbyCount: StateFlow<Int> =
        combine(all.map { it.status }) { arr -> arr.maxOfOrNull { it.discovered } ?: 0 }.stateIn(scope, SharingStarted.Eagerly, 0)

    fun start() {
        running = true
        applySettings()
    }

    fun applySettings() {
        if (!running) return
        val s = settings.current
        ble.lowPower = s.batterySaver
        toggle(ble, s.bleEnabled); toggle(wifiDirect, s.wifiDirectEnabled); toggle(wifiAware, s.wifiAwareEnabled)
        var caps = if (s.relayForOthers) Capabilities.RELAY else 0
        if (s.bleEnabled) caps = caps or Capabilities.BLE
        if (s.wifiDirectEnabled) caps = caps or Capabilities.WIFI_DIRECT
        if (s.wifiAwareEnabled) caps = caps or Capabilities.WIFI_AWARE
        mesh.capabilities = caps
    }

    private val applied = HashMap<TransportKind, Boolean>()

    /** Starts/stops a radio only when its switch actually changed. */
    @Synchronized
    private fun toggle(t: Transport, enabled: Boolean) {
        if (applied[t.kind] == enabled) return
        applied[t.kind] = enabled
        if (enabled) t.start() else t.stop()
    }

    /** Restart radios, e.g. after permissions were granted or Bluetooth turned on. */
    @Synchronized
    fun restart() { if (running) { all.forEach { it.stop() }; applied.clear(); applySettings() } }

    @Synchronized
    fun stop() {
        running = false
        applied.clear()
        all.forEach { it.stop() }
    }

    fun status(kind: TransportKind) = statuses.value.first { it.kind == kind }
}
