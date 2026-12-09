package app.echostone.core.mesh

import app.echostone.core.crypto.NodeId
import app.echostone.core.crypto.PublicIdentity
import app.echostone.core.protocol.Packet
import app.echostone.core.protocol.PacketType
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class Origin { OWN, RELAY }

/**
 * Persistent store-and-forward storage. The Android app implements this with Room;
 * tests use [InMemoryPacketStore]. All methods must be safe to call concurrently.
 */
interface PacketStore {
    suspend fun isSeen(id: String): Boolean
    /** Atomically marks [id] as seen. Returns false if it was already seen (duplicate). */
    suspend fun markSeen(id: String, keepUntil: Long): Boolean
    suspend fun put(packet: Packet, origin: Origin)
    suspend fun get(id: String): Packet?
    suspend fun delete(id: String)
    suspend fun markAcked(id: String, keepUntil: Long)
    suspend fun isAcked(id: String): Boolean
    /** Ids of stored packets, highest priority and newest first. */
    suspend fun inventory(limit: Int): List<String>
    /** Deletes expired packets / seen entries. Returns ids of OWN unicast packets that expired un-acked. */
    suspend fun purgeExpired(now: Long): List<String>
    /** Evicts RELAY packets (low priority first, then oldest) until total payload <= [maxBytes]. */
    suspend fun enforceQuota(maxBytes: Long)
    suspend fun storedBytes(): Long
}

data class KnownNode(
    val identity: PublicIdentity,
    val displayName: String?,
    val lastSeen: Long,
    val neighbors: List<NodeId> = emptyList(),
    val hops: Int = 0,
    val blocked: Boolean = false,
    val status: String? = null,
) {
    val nodeId: NodeId get() = identity.nodeId
}

/** Directory of identities learned from announces, handshakes and incoming messages. */
interface IdentityDirectory {
    suspend fun get(id: NodeId): KnownNode?
    suspend fun upsert(node: KnownNode)
}

class InMemoryPacketStore : PacketStore {
    private class Entry(val packet: Packet, val origin: Origin)
    private val mutex = Mutex()
    private val packets = LinkedHashMap<String, Entry>()
    private val seen = HashMap<String, Long>()
    private val acked = HashMap<String, Long>()

    override suspend fun isSeen(id: String) = mutex.withLock { id in seen }
    override suspend fun markSeen(id: String, keepUntil: Long): Boolean = mutex.withLock {
        if (id in seen) false else { seen[id] = keepUntil; true }
    }

    override suspend fun put(packet: Packet, origin: Origin) = mutex.withLock {
        if (packet.type == PacketType.ANNOUNCE) {
            packets.entries.removeIf { it.value.packet.type == PacketType.ANNOUNCE && it.value.packet.src == packet.src }
        }
        packets[packet.idHex] = Entry(packet, origin)
    }

    override suspend fun get(id: String) = mutex.withLock { packets[id]?.packet }
    override suspend fun delete(id: String) { mutex.withLock { packets.remove(id) } }
    override suspend fun markAcked(id: String, keepUntil: Long) { mutex.withLock { acked[id] = keepUntil } }
    override suspend fun isAcked(id: String) = mutex.withLock { id in acked }

    override suspend fun inventory(limit: Int): List<String> = mutex.withLock {
        packets.values.sortedWith(compareByDescending<Entry> { it.packet.isPriority }.thenByDescending { it.packet.createdAt })
            .take(limit).map { it.packet.idHex }
    }

    override suspend fun purgeExpired(now: Long): List<String> = mutex.withLock {
        val expiredOwn = mutableListOf<String>()
        val it = packets.entries.iterator()
        while (it.hasNext()) {
            val e = it.next().value
            if (e.packet.expiresAt <= now) {
                if (e.origin == Origin.OWN && e.packet.type == PacketType.DIRECT && e.packet.idHex !in acked) expiredOwn += e.packet.idHex
                it.remove()
            }
        }
        seen.entries.removeIf { it.value <= now }
        acked.entries.removeIf { it.value <= now }
        expiredOwn
    }

    override suspend fun enforceQuota(maxBytes: Long) = mutex.withLock {
        var total = packets.values.sumOf { it.packet.payload.size.toLong() }
        if (total <= maxBytes) return@withLock
        val victims = packets.values.filter { it.origin == Origin.RELAY }
            .sortedWith(compareBy<Entry> { it.packet.isPriority }.thenBy { it.packet.createdAt })
        for (v in victims) {
            if (total <= maxBytes) break
            packets.remove(v.packet.idHex); total -= v.packet.payload.size
        }
    }

    override suspend fun storedBytes(): Long = mutex.withLock { packets.values.sumOf { it.packet.payload.size.toLong() } }

    suspend fun count(): Int = mutex.withLock { packets.size }
    suspend fun all(): List<Packet> = mutex.withLock { packets.values.map { it.packet } }
}

class InMemoryIdentityDirectory : IdentityDirectory {
    private val mutex = Mutex()
    private val nodes = HashMap<NodeId, KnownNode>()
    override suspend fun get(id: NodeId) = mutex.withLock { nodes[id] }
    override suspend fun upsert(node: KnownNode) {
        mutex.withLock {
            val old = nodes[node.nodeId]
            nodes[node.nodeId] = node.copy(blocked = old?.blocked ?: node.blocked)
        }
    }
    suspend fun block(id: NodeId) = mutex.withLock { nodes[id]?.let { nodes[id] = it.copy(blocked = true) } }
}
