package app.echostone.core.mesh

import app.echostone.core.crypto.NodeId
import app.echostone.core.crypto.PublicIdentity
import app.echostone.core.protocol.Content
import app.echostone.core.protocol.SosPayload

data class MeshConfig(
    val announceIntervalMs: Long = 120_000,
    val announceTtl: Int = 4,
    val announceLifetimeMs: Long = 10 * 60_000,
    val directTtl: Int = 10,
    val directLifetimeMs: Long = 72 * 3600_000L,
    val fileTtl: Int = 6,
    val fileLifetimeMs: Long = 24 * 3600_000L,
    val groupTtl: Int = 10,
    val groupLifetimeMs: Long = 72 * 3600_000L,
    val ackTtl: Int = 12,
    val sosTtl: Int = 16,
    val sosLifetimeMs: Long = 6 * 3600_000L,
    val syncIntervalMs: Long = 30_000,
    val pingIntervalMs: Long = 15_000,
    val idleTimeoutMs: Long = 75_000,
    val purgeIntervalMs: Long = 60_000,
    val handshakeTimeoutMs: Long = 15_000,
    val gateTimeoutMs: Long = 60_000,
    val maxStoreBytes: Long = 64L * 1024 * 1024,
    val inventoryLimit: Int = 4000,
    val topologyMaxAgeMs: Long = 15 * 60_000,
    val seenGraceMs: Long = 3600_000,
)

enum class LinkQuality { EXCELLENT, GOOD, FAIR, POOR, UNKNOWN }

data class NeighborInfo(
    val nodeId: NodeId,
    val identity: PublicIdentity,
    val displayName: String?,
    val transports: Set<TransportKind>,
    val rttMs: Long?,
    val rssi: Int?,
    val connectedAt: Long,
    val status: String? = null,
) {
    /** Estimated from measured round-trip time and (when known) BLE signal strength. */
    val quality: LinkQuality
        get() {
            val rttScore = when (val r = rttMs) { null -> null; in 0..80 -> 3; in 81..250 -> 2; in 251..800 -> 1; else -> 0 }
            val rssiScore = when (val s = rssi) { null -> null; in -60..0 -> 3; in -75..-61 -> 2; in -88..-76 -> 1; else -> 0 }
            val scores = listOfNotNull(rttScore, rssiScore)
            if (scores.isEmpty()) return LinkQuality.UNKNOWN
            return when (scores.min()) { 3 -> LinkQuality.EXCELLENT; 2 -> LinkQuality.GOOD; 1 -> LinkQuality.FAIR; else -> LinkQuality.POOR }
        }
}

data class TopologyNode(val id: NodeId, val name: String?, val hops: Int, val lastSeen: Long, val isNeighbor: Boolean, val status: String? = null)

data class TopologySnapshot(val self: NodeId, val nodes: List<TopologyNode>, val edges: Set<Pair<NodeId, NodeId>>) {
    companion object { fun empty(self: NodeId) = TopologySnapshot(self, emptyList(), emptySet()) }
}

data class MeshStats(
    val packetsReceived: Long,
    val packetsRelayed: Long,
    val packetsRejected: Long,
    val duplicatesDropped: Long,
    val framesSent: Long,
    val bytesSent: Long,
    val bytesReceived: Long,
    val storedPackets: Int,
    val storedBytes: Long,
)

sealed class MeshEvent {
    data class PeerConnected(val neighbor: NeighborInfo) : MeshEvent()
    data class PeerDisconnected(val nodeId: NodeId, val transport: TransportKind) : MeshEvent()
    /** A connection attempt failed or was refused. */
    data class LinkFailed(val description: String, val reason: String) : MeshEvent()
    data class DirectReceived(
        val packetId: String, val sender: PublicIdentity, val content: Content, val createdAt: Long, val hops: Int,
    ) : MeshEvent()
    data class GroupReceived(
        val packetId: String, val groupId: NodeId, val sender: NodeId, val content: Content, val createdAt: Long, val hops: Int,
    ) : MeshEvent()
    data class SosReceived(
        val packetId: String, val sender: NodeId, val sos: SosPayload, val createdAt: Long, val hops: Int,
    ) : MeshEvent()
    /** Own packet handed to at least one neighbour for the first time. */
    data class Sent(val packetId: String, val via: NodeId) : MeshEvent()
    /** Signed acknowledgement from the recipient arrived. */
    data class Delivered(val packetId: String, val by: NodeId) : MeshEvent()
    /** Own packet expired without acknowledgement. */
    data class Expired(val packetId: String) : MeshEvent()
    data class AnnounceReceived(val node: KnownNode) : MeshEvent()
    data class PacketRejected(val packetId: String, val reason: String) : MeshEvent()
    /** Call control from a directly linked neighbour. */
    data class CallSignalReceived(val from: NodeId, val identity: PublicIdentity, val signal: app.echostone.core.protocol.CallSignal) : MeshEvent()
}

/** Real-time media from a direct neighbour (delivered on [MeshNode.media], not [MeshNode.events]). */
class IncomingMedia(val from: NodeId, val frame: app.echostone.core.protocol.MediaFrame)
