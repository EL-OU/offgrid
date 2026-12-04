package app.echostone.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Every identity this device knows: contacts, message requests, and nodes heard via announces. */
@Entity(tableName = "contacts")
data class ContactEntity(
    @PrimaryKey val nodeId: String,
    val signPub: ByteArray,
    val dhPub: ByteArray,
    val binding: ByteArray,
    val displayName: String?,
    val alias: String? = null,
    /** User accepted this person (added, replied, or created a chat). */
    val isContact: Boolean = false,
    /** Safety number compared in person. */
    val verified: Boolean = false,
    val blocked: Boolean = false,
    val lastSeen: Long,
    val hops: Int,
    val neighborsCsv: String = "",
    val createdAt: Long = System.currentTimeMillis(),
)

object MessageStatus {
    const val QUEUED = 0      // stored, waiting for any neighbour
    const val SENT = 1        // handed to at least one neighbour
    const val DELIVERED = 2   // signed ACK received from recipient
    const val FAILED = 3      // expired without ACK
    const val RECEIVED = 10   // incoming
}

object MessageKind {
    const val TEXT = 0
    const val FILE = 1
    const val SYSTEM = 2
    const val STICKER = 3   // text = sticker id
    const val NUDGE = 4
}

@Entity(
    tableName = "messages",
    indices = [Index("conversationId", "createdAt")],
)
data class MessageEntity(
    /** Packet id (hex) for mesh messages; guarantees app-level de-duplication. */
    @PrimaryKey val id: String,
    /** "d:<nodeId>" for private chats, "g:<groupId>" for groups. */
    val conversationId: String,
    val senderNodeId: String,
    val outgoing: Boolean,
    val kind: Int,
    val text: String?,
    val transferId: String? = null,
    val status: Int,
    val createdAt: Long,
    val hops: Int = 0,
    val read: Boolean = false,
)

@Entity(tableName = "groups")
data class GroupEntity(
    @PrimaryKey val groupId: String,
    val name: String,
    val groupKey: ByteArray,
    val createdBy: String,
    val createdAt: Long,
)

@Entity(tableName = "group_members", primaryKeys = ["groupId", "nodeId"])
data class GroupMemberEntity(val groupId: String, val nodeId: String)

object TransferStatus {
    const val IN_PROGRESS = 0
    const val COMPLETE = 1
    const val FAILED = 2
    const val CORRUPT = 3
}

@Entity(tableName = "transfers", indices = [Index("conversationId")])
data class TransferEntity(
    @PrimaryKey val transferId: String,
    val conversationId: String,
    val peerNodeId: String,
    val outgoing: Boolean,
    val fileName: String,
    val mimeType: String,
    val size: Long,
    val chunkSize: Int,
    val chunkCount: Int,
    val sha256: ByteArray,
    val kind: Int,
    val caption: String?,
    val localPath: String,
    /** Received-chunk bitmap (incoming) – persisted so transfers resume after restart. */
    val bitmap: ByteArray = ByteArray(0),
    /** Incoming: chunks received. Outgoing: chunks acknowledged (or sent, for groups). */
    val doneChunks: Int = 0,
    val status: Int = TransferStatus.IN_PROGRESS,
    val createdAt: Long,
)

/** Maps an outgoing chunk packet to its transfer (for ACK-based progress). */
@Entity(tableName = "chunk_packets", indices = [Index("transferId")])
data class ChunkPacketEntity(@PrimaryKey val packetId: String, val transferId: String, val chunkIndex: Int)

/** Store-and-forward queue (own and relayed packets). Contents are E2E ciphertext for DIRECT/GROUP. */
@Entity(tableName = "packets", indices = [Index("expiresAt"), Index("src")])
data class PacketEntity(
    @PrimaryKey val id: String,
    val type: Int,
    val src: String,
    val dst: String,
    val priority: Boolean,
    val own: Boolean,
    val createdAt: Long,
    val expiresAt: Long,
    val size: Int,
    val bytes: ByteArray,
)

@Entity(tableName = "seen")
data class SeenEntity(@PrimaryKey val id: String, val keepUntil: Long)

@Entity(tableName = "acked")
data class AckedEntity(@PrimaryKey val id: String, val keepUntil: Long)

@Entity(tableName = "sos", indices = [Index("createdAt")])
data class SosEntity(
    @PrimaryKey val packetId: String,
    val senderNodeId: String,
    val senderName: String?,
    val message: String,
    val latitude: Double?,
    val longitude: Double?,
    val accuracy: Float?,
    val battery: Int?,
    val createdAt: Long,
    val hops: Int,
    val outgoing: Boolean,
    val dismissed: Boolean = false,
)
