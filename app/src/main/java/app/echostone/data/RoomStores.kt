package app.echostone.data

import app.echostone.core.crypto.NodeId
import app.echostone.core.crypto.PublicIdentity
import app.echostone.core.mesh.IdentityDirectory
import app.echostone.core.mesh.KnownNode
import app.echostone.core.mesh.Origin
import app.echostone.core.mesh.PacketStore
import app.echostone.core.protocol.Packet
import app.echostone.core.protocol.PacketType
import app.echostone.data.db.AckedEntity
import app.echostone.data.db.ContactDao
import app.echostone.data.db.ContactEntity
import app.echostone.data.db.PacketDao
import app.echostone.data.db.PacketEntity
import app.echostone.data.db.SeenEntity

/** Persistent store-and-forward queue backed by the encrypted Room database. */
class RoomPacketStore(private val dao: PacketDao, private val clock: () -> Long = System::currentTimeMillis) : PacketStore {

    override suspend fun isSeen(id: String) = dao.isSeen(id)
    override suspend fun markSeen(id: String, keepUntil: Long): Boolean = dao.insertSeen(SeenEntity(id, keepUntil)) != -1L

    override suspend fun put(packet: Packet, origin: Origin) {
        val e = PacketEntity(
            id = packet.idHex, type = packet.type.code, src = packet.src.hex, dst = packet.dst.hex,
            priority = packet.isPriority || !packet.isFileChunk, own = origin == Origin.OWN,
            createdAt = packet.createdAt, expiresAt = packet.expiresAt, size = packet.encodedSize, bytes = packet.encode(),
        )
        if (packet.type == PacketType.ANNOUNCE) dao.replaceAnnounce(e) else dao.insertPacket(e)
    }

    override suspend fun get(id: String): Packet? = dao.bytes(id)?.let { runCatching { Packet.decode(it) }.getOrNull() }
    override suspend fun delete(id: String) = dao.delete(id)
    override suspend fun markAcked(id: String, keepUntil: Long) = dao.insertAcked(AckedEntity(id, keepUntil))
    override suspend fun isAcked(id: String) = dao.isAcked(id)
    override suspend fun inventory(limit: Int): List<String> = dao.inventory(clock(), limit)

    override suspend fun purgeExpired(now: Long): List<String> {
        val expired = dao.expiredOwnUnacked(now)
        dao.deleteExpired(now); dao.purgeSeen(now); dao.purgeAcked(now)
        return expired
    }

    override suspend fun enforceQuota(maxBytes: Long) {
        var total = dao.totalBytes()
        if (total <= maxBytes) return
        for (c in dao.evictionCandidates()) {
            if (total <= maxBytes) break
            dao.delete(c.id); total -= c.size
        }
    }

    override suspend fun storedBytes(): Long = dao.totalBytes()
}

/** Identity directory backed by the contacts table; preserves user-set flags on update. */
class RoomIdentityDirectory(private val dao: ContactDao) : IdentityDirectory {
    override suspend fun get(id: NodeId): KnownNode? = dao.get(id.hex)?.toKnownNode()

    override suspend fun upsert(node: KnownNode) {
        val old = dao.get(node.nodeId.hex)
        dao.upsert(
            ContactEntity(
                nodeId = node.nodeId.hex,
                signPub = node.identity.signPub, dhPub = node.identity.dhPub, binding = node.identity.binding,
                displayName = node.displayName ?: old?.displayName,
                alias = old?.alias, isContact = old?.isContact ?: false, verified = old?.verified ?: false,
                blocked = old?.blocked ?: node.blocked,
                lastSeen = node.lastSeen, hops = node.hops,
                neighborsCsv = if (node.neighbors.isEmpty()) old?.neighborsCsv ?: "" else node.neighbors.joinToString(",") { it.hex },
                createdAt = old?.createdAt ?: System.currentTimeMillis(),
                status = node.status ?: old?.status,
            ),
        )
    }
}

fun ContactEntity.publicIdentity() = PublicIdentity(signPub, dhPub, binding)

fun ContactEntity.toKnownNode() = KnownNode(
    identity = publicIdentity(), displayName = displayName, lastSeen = lastSeen,
    neighbors = neighborsCsv.split(',').filter { it.length == 32 }.map { NodeId(it) }, hops = hops, blocked = blocked,
)

fun ContactEntity.label(): String = alias ?: displayName ?: "#${nodeId.take(8)}"
