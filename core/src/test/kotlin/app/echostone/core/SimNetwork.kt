package app.echostone.core

import app.echostone.core.crypto.LocalIdentity
import app.echostone.core.mesh.InMemoryIdentityDirectory
import app.echostone.core.mesh.InMemoryPacketStore
import app.echostone.core.mesh.MemoryLink
import app.echostone.core.mesh.MeshConfig
import app.echostone.core.mesh.MeshEvent
import app.echostone.core.mesh.MeshNode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import java.util.Collections

val FAST = MeshConfig(
    announceIntervalMs = 1_000, syncIntervalMs = 300, pingIntervalMs = 500, idleTimeoutMs = 10_000,
    purgeIntervalMs = 300, handshakeTimeoutMs = 5_000,
)

/** A simulated phone: real MeshNode + in-memory stores. */
class SimDevice(val name: String, val scope: CoroutineScope, config: MeshConfig = FAST) {
    val identity = LocalIdentity.generate()
    val store = InMemoryPacketStore()
    val directory = InMemoryIdentityDirectory()
    val node = MeshNode(identity, store, directory, scope, config)
    val events: MutableList<MeshEvent> = Collections.synchronizedList(mutableListOf())

    init {
        node.displayName = name
        scope.launch(start = CoroutineStart.UNDISPATCHED) { node.events.collect { events += it } }
        node.start()
    }

    inline fun <reified T : MeshEvent> eventsOf(): List<T> = synchronized(events) { events.filterIsInstance<T>() }
    override fun toString() = name
}

class SimLink(val a: MemoryLink, val b: MemoryLink) {
    fun cut() { a.close(); b.close() }
}

class SimNetwork : AutoCloseable {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun device(name: String, config: MeshConfig = FAST) = SimDevice(name, scope, config)

    /** Default 250 KB/s ≈ a good BLE L2CAP link. */
    fun connect(x: SimDevice, y: SimDevice, bytesPerSecond: Long = 250_000): SimLink {
        val (la, lb) = MemoryLink.pair("${x.name}-${y.name}", bytesPerSecond = bytesPerSecond)
        x.node.attach(la); y.node.attach(lb)
        return SimLink(la, lb)
    }

    override fun close() { scope.cancel() }
}

suspend fun waitUntil(timeoutMs: Long = 15_000, what: String = "condition", cond: suspend () -> Boolean) {
    try {
        withTimeout(timeoutMs) { while (!cond()) delay(20) }
    } catch (e: Exception) {
        throw AssertionError("timed out waiting for $what", e)
    }
}

suspend fun waitConnected(a: SimDevice, b: SimDevice) =
    waitUntil(what = "$a<->$b connected") { a.node.isConnectedTo(b.identity.nodeId) && b.node.isConnectedTo(a.identity.nodeId) }
