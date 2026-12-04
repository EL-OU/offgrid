package app.echostone.core.protocol

import app.echostone.core.crypto.NodeId
import app.echostone.core.crypto.PublicIdentity
import app.echostone.core.util.ByteReader
import app.echostone.core.util.ByteWriter
import app.echostone.core.util.MalformedDataException

object Capabilities {
    const val BLE = 0x01
    const val WIFI_DIRECT = 0x02
    const val WIFI_AWARE = 0x04
    const val RELAY = 0x08
}

/** Periodic presence broadcast. Carries keys so others can send sealed messages. */
data class Announce(
    val identity: PublicIdentity,
    val displayName: String?,
    val neighbors: List<NodeId>,
    val capabilities: Int,
) {
    fun encode(): ByteArray {
        val w = ByteWriter().raw(identity.encode()).nullableString(displayName).i32(capabilities).u16(neighbors.size)
        neighbors.forEach { w.raw(it.bytes) }
        return w.toByteArray()
    }

    companion object {
        const val MAX_NAME = 64
        const val MAX_NEIGHBORS = 64
        fun decode(bytes: ByteArray): Announce {
            val r = ByteReader(bytes)
            val id = PublicIdentity.read(r)
            val name = r.nullableString(MAX_NAME * 4)?.take(MAX_NAME)
            val caps = r.i32()
            val n = r.u16()
            if (n > MAX_NEIGHBORS) throw MalformedDataException("too many neighbors")
            val list = List(n) { NodeId.of(r.raw(NodeId.SIZE)) }
            r.expectEnd()
            return Announce(id, name, list, caps)
        }
    }
}

/** Emergency broadcast. Signed by the packet, intentionally not encrypted. */
data class SosPayload(
    val message: String,
    val senderName: String?,
    val latitude: Double?,
    val longitude: Double?,
    val accuracyMeters: Float?,
    val batteryPercent: Int?,
) {
    fun encode(): ByteArray {
        val w = ByteWriter().string(message).nullableString(senderName)
        val hasLoc = latitude != null && longitude != null
        w.bool(hasLoc)
        if (hasLoc) { w.f64(latitude!!).f64(longitude!!).f32(accuracyMeters ?: -1f) }
        w.u8(batteryPercent?.coerceIn(0, 100) ?: 255)
        return w.toByteArray()
    }

    companion object {
        fun decode(bytes: ByteArray): SosPayload {
            val r = ByteReader(bytes)
            val msg = r.string(2048)
            val name = r.nullableString(256)
            var lat: Double? = null; var lon: Double? = null; var acc: Float? = null
            if (r.bool()) {
                lat = r.f64(); lon = r.f64(); acc = r.f32().takeIf { it >= 0f }
                if (lat !in -90.0..90.0 || lon !in -180.0..180.0) throw MalformedDataException("bad coordinates")
            }
            val bat = r.u8().takeIf { it <= 100 }
            r.expectEnd()
            return SosPayload(msg, name, lat, lon, acc, bat)
        }
    }
}

/** Plaintext inside a sealed DIRECT packet: who sent it (so the recipient can reply) + content. */
class DirectEnvelope(val sender: PublicIdentity, val content: ByteArray) {
    fun encode(): ByteArray = ByteWriter(content.size + 140).raw(sender.encode()).bytes(content).toByteArray()
    companion object {
        fun decode(bytes: ByteArray): DirectEnvelope {
            val r = ByteReader(bytes)
            val e = DirectEnvelope(PublicIdentity.read(r), r.bytes(Packet.MAX_PAYLOAD))
            r.expectEnd()
            return e
        }
    }
}

enum class FileKind(val code: Int) {
    IMAGE(1), VIDEO(2), AUDIO(3), DOCUMENT(4),
    /** Walkie-talkie clip: plays automatically on arrival. */
    PUSH_TO_TALK(5);
    companion object { fun of(c: Int) = entries.firstOrNull { it.code == c } ?: DOCUMENT }
}

/** Application-level content carried inside DIRECT (sealed) and GROUP (group-key) packets. */
sealed class Content {
    data class Text(val text: String) : Content()

    data class FileOffer(
        val transferId: String,
        val fileName: String,
        val mimeType: String,
        val size: Long,
        val chunkSize: Int,
        val chunkCount: Int,
        val sha256: ByteArray,
        val kind: FileKind,
        val caption: String?,
    ) : Content()

    class FileChunk(val transferId: String, val index: Int, val data: ByteArray) : Content()

    data class GroupInvite(
        val groupId: NodeId,
        val name: String,
        val key: ByteArray,
        val members: List<PublicIdentity>,
    ) : Content()

    /** One of the built-in "Stone Pals" stickers, identified by a short id (tiny payload — ideal for Bluetooth). */
    data class Sticker(val stickerId: String) : Content()

    /** "Hey, look at your phone!" — makes the recipient's phone buzz. */
    data object Nudge : Content()

    fun encode(): ByteArray = when (this) {
        is Sticker -> ByteWriter().u8(5).string(stickerId).toByteArray()
        Nudge -> byteArrayOf(6)
        is Text -> ByteWriter().u8(1).string(text).toByteArray()
        is FileOffer -> ByteWriter().u8(2).string(transferId).string(fileName).string(mimeType).i64(size)
            .i32(chunkSize).i32(chunkCount).bytes(sha256).u8(kind.code).nullableString(caption).toByteArray()
        is FileChunk -> ByteWriter(data.size + 64).u8(3).string(transferId).i32(index).bytes(data).toByteArray()
        is GroupInvite -> {
            val w = ByteWriter().u8(4).raw(groupId.bytes).string(name).bytes(key).u16(members.size)
            members.forEach { w.raw(it.encode()) }
            w.toByteArray()
        }
    }

    companion object {
        const val MAX_TEXT = 16 * 1024
        const val MAX_GROUP_MEMBERS = 128

        fun decode(bytes: ByteArray): Content {
            val r = ByteReader(bytes)
            val c = when (val tag = r.u8()) {
                1 -> Text(r.string(MAX_TEXT * 4))
                2 -> FileOffer(
                    r.string(64), r.string(1024), r.string(256), r.i64(), r.i32(), r.i32(), r.bytes(32),
                    FileKind.of(r.u8()), r.nullableString(4096),
                ).also {
                    if (it.size < 0 || it.chunkCount < 0 || it.chunkSize <= 0) throw MalformedDataException("bad offer")
                }
                3 -> FileChunk(r.string(64), r.i32(), r.bytes(Packet.MAX_PAYLOAD))
                4 -> {
                    val gid = NodeId.of(r.raw(NodeId.SIZE)); val name = r.string(512); val key = r.bytes(32)
                    val n = r.u16()
                    if (n > MAX_GROUP_MEMBERS) throw MalformedDataException("too many members")
                    GroupInvite(gid, name, key, List(n) { PublicIdentity.read(r) })
                }
                5 -> Sticker(r.string(64))
                6 -> Nudge
                else -> throw MalformedDataException("unknown content tag $tag")
            }
            r.expectEnd()
            return c
        }
    }
}

/**
 * The Campfire: a public channel every Echo Stone user nearby can read and post to
 * (like a walkie-talkie channel). Signed by senders, but readable by anyone — not private.
 */
object Campfire {
    val GROUP_ID: app.echostone.core.crypto.NodeId =
        app.echostone.core.crypto.NodeId.of(app.echostone.core.crypto.Crypto.sha256("echostone/campfire/id/v1".toByteArray()).copyOfRange(0, 16))
    val KEY: ByteArray = app.echostone.core.crypto.Crypto.sha256("echostone/campfire/key/v1".toByteArray())
}
