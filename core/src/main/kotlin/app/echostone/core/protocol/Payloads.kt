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
    /** Short mood/status shown to people nearby, e.g. "At camp". */
    val status: String? = null,
) {
    fun encode(): ByteArray {
        val w = ByteWriter().raw(identity.encode()).nullableString(displayName).i32(capabilities).u16(neighbors.size)
        neighbors.forEach { w.raw(it.bytes) }
        w.nullableString(status?.take(MAX_STATUS))
        return w.toByteArray()
    }

    companion object {
        const val MAX_NAME = 64
        const val MAX_NEIGHBORS = 64
        const val MAX_STATUS = 40
        fun decode(bytes: ByteArray): Announce {
            val r = ByteReader(bytes)
            val id = PublicIdentity.read(r)
            val name = r.nullableString(MAX_NAME * 4)?.take(MAX_NAME)
            val caps = r.i32()
            val n = r.u16()
            if (n > MAX_NEIGHBORS) throw MalformedDataException("too many neighbors")
            val list = List(n) { NodeId.of(r.raw(NodeId.SIZE)) }
            val status = r.nullableString(MAX_STATUS * 4)?.take(MAX_STATUS)
            r.expectEnd()
            return Announce(id, name, list, caps, status)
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

    /** Emoji reaction to a message ([targetId] = its packet id). Empty emoji removes the reaction. */
    data class Reaction(val targetId: String, val emoji: String) : Content()

    /** Text that quotes an earlier message. */
    data class Reply(val text: String, val replyToId: String, val replyPreview: String) : Content()

    data class Poll(val pollId: String, val question: String, val options: List<String>) : Content()
    data class Vote(val pollId: String, val option: Int) : Content()

    data class TodoItem(val id: String, val text: String, val done: Boolean)
    /** Full state of a shared checklist; newest [updatedAt] wins. */
    data class TodoState(val listId: String, val title: String, val items: List<TodoItem>, val updatedAt: Long) : Content()

    /** A move in a mini game; [state] is the whole game state after the move (newest [seq] wins). */
    data class GameMove(val gameId: String, val type: String, val state: String, val seq: Int) : Content()

    /** "Meet here": a pin everyone in the chat can navigate to with a compass arrow. */
    data class MeetPoint(val id: String, val label: String, val latitude: Double, val longitude: Double, val meetAt: Long?) : Content()

    /** Opt-in position share for the friends radar. */
    data class Location(val latitude: Double, val longitude: Double, val accuracy: Float, val at: Long) : Content()

    /** Pinned team announcement; members answer with [Seen] so the author sees a read count. */
    data class Announcement(val id: String, val text: String) : Content()
    data class Seen(val targetId: String) : Content()

    /** Sets disappearing messages for the conversation (0 = off). */
    data class DisappearTimer(val seconds: Long) : Content()

    fun encode(): ByteArray = when (this) {
        is Reaction -> ByteWriter().u8(7).string(targetId).string(emoji).toByteArray()
        is Reply -> ByteWriter().u8(8).string(text).string(replyToId).string(replyPreview.take(140)).toByteArray()
        is Poll -> ByteWriter().u8(9).string(pollId).string(question).also { w -> w.u16(options.size); options.forEach { w.string(it) } }.toByteArray()
        is Vote -> ByteWriter().u8(10).string(pollId).i32(option).toByteArray()
        is TodoState -> ByteWriter().u8(11).string(listId).string(title).also { w ->
            w.u16(items.size); items.forEach { w.string(it.id).string(it.text).bool(it.done) }
        }.i64(updatedAt).toByteArray()
        is GameMove -> ByteWriter().u8(12).string(gameId).string(type).string(state).i32(seq).toByteArray()
        is MeetPoint -> ByteWriter().u8(13).string(id).string(label).f64(latitude).f64(longitude).i64(meetAt ?: -1).toByteArray()
        is Location -> ByteWriter().u8(14).f64(latitude).f64(longitude).f32(accuracy).i64(at).toByteArray()
        is Announcement -> ByteWriter().u8(15).string(id).string(text).toByteArray()
        is Seen -> ByteWriter().u8(16).string(targetId).toByteArray()
        is DisappearTimer -> ByteWriter().u8(17).i64(seconds).toByteArray()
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
                7 -> Reaction(r.string(64), r.string(32))
                8 -> Reply(r.string(MAX_TEXT * 4), r.string(64), r.string(1024))
                9 -> { val id = r.string(64); val q = r.string(1024); val n = r.u16(); if (n > 12) throw MalformedDataException("too many options"); Poll(id, q, List(n) { r.string(512) }) }
                10 -> Vote(r.string(64), r.i32())
                11 -> {
                    val id = r.string(64); val title = r.string(512); val n = r.u16()
                    if (n > 200) throw MalformedDataException("too many items")
                    TodoState(id, title, List(n) { TodoItem(r.string(64), r.string(1024), r.bool()) }, r.i64())
                }
                12 -> GameMove(r.string(64), r.string(16), r.string(1024), r.i32())
                13 -> MeetPoint(r.string(64), r.string(512), r.f64(), r.f64(), r.i64().takeIf { it >= 0 })
                14 -> Location(r.f64(), r.f64(), r.f32(), r.i64())
                15 -> Announcement(r.string(64), r.string(MAX_TEXT * 4))
                16 -> Seen(r.string(64))
                17 -> DisappearTimer(r.i64())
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

/**
 * Team channels: anyone who knows the channel name + join code can derive the same id and key,
 * so joining needs no invite. Share the code only with your team.
 */
object Channels {
    fun normalize(name: String) = name.trim().lowercase().removePrefix("#")
    fun groupId(name: String, code: String): app.echostone.core.crypto.NodeId =
        app.echostone.core.crypto.NodeId.of(app.echostone.core.crypto.Crypto.sha256("echostone/channel/id/v1".toByteArray(), normalize(name).toByteArray(), code.trim().toByteArray()).copyOfRange(0, 16))
    fun key(name: String, code: String): ByteArray =
        app.echostone.core.crypto.Crypto.hkdf(code.trim().toByteArray(), normalize(name).toByteArray(), "echostone/channel/key/v1".toByteArray(), 32)
    /** A random, easy-to-read join code like "7KQ2-M9XA". */
    fun newCode(): String {
        val alphabet = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
        val b = app.echostone.core.crypto.Crypto.random(8)
        return (0 until 8).map { alphabet[(b[it].toInt() and 0xFF) % alphabet.length] }.joinToString("").let { it.take(4) + "-" + it.drop(4) }
    }
}

/** Pure game logic shared by the app and tests. */
object Games {
    const val TIC_TAC_TOE = "ttt"
    const val ROCK_PAPER_SCISSORS = "rps"

    /** Tic-tac-toe state: 9 chars of 'X','O','.' ; X always starts. */
    fun tttNew() = "........."
    fun tttTurn(state: String): Char = if (state.count { it == 'X' } <= state.count { it == 'O' }) 'X' else 'O'
    fun tttWinner(s: String): Char? {
        val lines = listOf(intArrayOf(0, 1, 2), intArrayOf(3, 4, 5), intArrayOf(6, 7, 8), intArrayOf(0, 3, 6), intArrayOf(1, 4, 7), intArrayOf(2, 5, 8), intArrayOf(0, 4, 8), intArrayOf(2, 4, 6))
        for (l in lines) if (s[l[0]] != '.' && s[l[0]] == s[l[1]] && s[l[1]] == s[l[2]]) return s[l[0]]
        return if ('.' !in s) '=' else null
    }
    fun tttPlay(state: String, cell: Int): String? {
        if (state.length != 9 || cell !in 0..8 || state[cell] != '.' || tttWinner(state) != null) return null
        return state.substring(0, cell) + tttTurn(state) + state.substring(cell + 1)
    }

    /** Rock-paper-scissors: state "a:b" where each side is '-', or a committed choice r/p/s. */
    fun rpsWinner(a: Char, b: Char): Int = when {
        a == b -> 0
        (a == 'r' && b == 's') || (a == 's' && b == 'p') || (a == 'p' && b == 'r') -> 1
        else -> 2
    }
}
