package app.echostone.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import app.echostone.core.crypto.Crypto
import app.echostone.core.crypto.LocalIdentity
import app.echostone.core.crypto.NodeId
import app.echostone.core.crypto.PublicIdentity
import app.echostone.core.files.ChunkAssembler
import app.echostone.core.files.FileChunker
import app.echostone.core.mesh.KnownNode
import app.echostone.core.mesh.MeshEvent
import app.echostone.core.mesh.MeshNode
import app.echostone.core.protocol.Content
import app.echostone.core.protocol.FileKind
import app.echostone.core.protocol.SosPayload
import app.echostone.core.protocol.Campfire
import app.echostone.data.db.ChunkPacketEntity
import app.echostone.data.db.ContactEntity
import app.echostone.data.db.GroupEntity
import app.echostone.data.db.GroupMemberEntity
import app.echostone.data.db.MessageEntity
import app.echostone.data.db.MessageKind
import app.echostone.data.db.MessageStatus
import app.echostone.data.db.EchoDatabase
import app.echostone.data.db.SosEntity
import app.echostone.data.db.TransferEntity
import app.echostone.data.db.TransferStatus
import app.echostone.service.Notifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

data class ConversationSummary(
    val id: String,
    val title: String,
    val isGroup: Boolean,
    val lastText: String?,
    val lastKind: Int,
    val lastAt: Long,
    val lastOutgoing: Boolean,
    val lastStatus: Int,
    val unread: Int,
    val isRequest: Boolean,
    val verified: Boolean,
)

object ConversationIds {
    fun direct(id: NodeId) = "d:${id.hex}"
    fun group(id: NodeId) = "g:${id.hex}"
    fun isGroup(cid: String) = cid.startsWith("g:")
    fun target(cid: String) = NodeId(cid.substring(2))
}

class ChatRepository(
    private val context: Context,
    private val db: EchoDatabase,
    private val mesh: MeshNode,
    private val identity: LocalIdentity,
    private val settings: SettingsStore,
    private val notifier: Notifier,
    private val scope: CoroutineScope,
) {
    @Volatile var activeConversation: String? = null
    private var job: Job? = null
    private val assemblers = ConcurrentHashMap<String, ChunkAssembler>()
    private val transferLock = Mutex()
    private val receivedDir get() = File(context.filesDir, "received")
    private val sentDir get() = File(context.filesDir, "sent")
    private val pendingDir get() = File(context.filesDir, "pending_chunks")

    val myNodeId: NodeId get() = identity.nodeId

    /** Team & outdoor features (reactions, polls, to-dos, games, meet-ups, …). */
    val features = FeatureRepository(context, db, mesh, identity, settings, notifier, scope) { cid, c -> sendContent(cid, c) }

    /** The public Campfire channel always exists, for everyone nearby. */
    suspend fun ensureCampfire() {
        if (db.groups().get(Campfire.GROUP_ID.hex) == null) {
            db.groups().upsert(GroupEntity(Campfire.GROUP_ID.hex, "Campfire", Campfire.KEY, "", 0L))
        }
    }

    val campfireConversationId: String get() = ConversationIds.group(Campfire.GROUP_ID)

    fun start() {
        if (job != null) return
        scope.launch(Dispatchers.IO) { ensureCampfire() }
        features.start()
        job = scope.launch(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
            mesh.events.collect { e -> runCatching { handle(e) } }
        }
    }

    // ------------------------------------------------------------------ observation

    fun conversations(): Flow<List<ConversationSummary>> =
        combine(db.messages().observeConversations(), db.contacts().observeAll(), db.groups().observeAll()) { rows, contacts, groups ->
            val byId = contacts.associateBy { it.nodeId }
            val gById = groups.associateBy { it.groupId }
            rows.mapNotNull { r ->
                val group = ConversationIds.isGroup(r.conversationId)
                val target = r.conversationId.substring(2)
                val contact = if (group) null else byId[target]
                if (contact?.blocked == true) return@mapNotNull null
                ConversationSummary(
                    id = r.conversationId,
                    title = if (group) gById[target]?.name ?: "Group" else contact?.label() ?: "#${target.take(8)}",
                    isGroup = group, lastText = r.lastText, lastKind = r.lastKind, lastAt = r.lastAt,
                    lastOutgoing = r.lastOutgoing, lastStatus = r.lastStatus, unread = r.unread,
                    isRequest = !group && contact?.isContact != true, verified = contact?.verified == true,
                )
            }
        }

    fun messages(cid: String) = db.messages().observe(cid)
    fun transfers(cid: String) = db.transfers().observeForConversation(cid)
    fun allTransfers() = db.transfers().observeAll()
    fun contacts() = db.contacts().observeContacts()
    fun allKnown() = db.contacts().observeAll()
    fun contact(id: String) = db.contacts().observe(id)
    fun group(id: String) = db.groups().observe(id)
    fun groupMemberCount(id: String) = db.groups().observeMemberCount(id)
    fun sosAlerts() = db.sos().observeAll()
    fun activeSosCount() = db.sos().observeActiveCount()
    fun storedPacketCount() = db.packets().observeCount()

    suspend fun markRead(cid: String) = db.messages().markRead(cid)
    suspend fun groupKey(id: NodeId): ByteArray? = db.groups().get(id.hex)?.groupKey

    // ------------------------------------------------------------------ contacts

    /** Makes sure a node heard on the mesh is a contact; returns the conversation id. */
    suspend fun startChatWith(node: KnownNode): String {
        db.contacts().get(node.nodeId.hex) ?: RoomIdentityDirectory(db.contacts()).upsert(node)
        db.contacts().accept(node.nodeId.hex)
        return ConversationIds.direct(node.nodeId)
    }

    suspend fun startChatWith(id: NodeId): String? {
        db.contacts().get(id.hex) ?: return null
        db.contacts().accept(id.hex)
        return ConversationIds.direct(id)
    }

    suspend fun addContactFromCode(code: String, alias: String?): String? {
        val pub = PublicIdentity.fromContactCode(code) ?: return null
        if (pub.nodeId == myNodeId) return null
        RoomIdentityDirectory(db.contacts()).upsert(KnownNode(pub, null, System.currentTimeMillis(), hops = 0))
        db.contacts().accept(pub.nodeId.hex)
        if (!alias.isNullOrBlank()) db.contacts().setAlias(pub.nodeId.hex, alias.trim())
        return ConversationIds.direct(pub.nodeId)
    }

    suspend fun acceptRequest(nodeId: String) = db.contacts().accept(nodeId)
    suspend fun setBlocked(nodeId: String, blocked: Boolean) = db.contacts().setBlocked(nodeId, blocked)
    suspend fun setVerified(nodeId: String, verified: Boolean) = db.contacts().setVerified(nodeId, verified)
    suspend fun setAlias(nodeId: String, alias: String?) = db.contacts().setAlias(nodeId, alias?.takeIf { it.isNotBlank() })
    suspend fun deleteConversation(cid: String) = db.messages().deleteConversation(cid)

    // ------------------------------------------------------------------ sending

    suspend fun sendText(cid: String, text: String) = withContext(Dispatchers.IO) {
        val trimmed = text.trim().take(Content.MAX_TEXT)
        if (trimmed.isEmpty()) return@withContext
        val packetId = sendContent(cid, Content.Text(trimmed)) ?: return@withContext
        db.messages().insert(
            MessageEntity(packetId, cid, myNodeId.hex, true, MessageKind.TEXT, trimmed, null, MessageStatus.QUEUED, System.currentTimeMillis()),
        )
    }

    suspend fun sendSticker(cid: String, stickerId: String) = withContext(Dispatchers.IO) {
        val id = sendContent(cid, Content.Sticker(stickerId)) ?: return@withContext
        db.messages().insert(MessageEntity(id, cid, myNodeId.hex, true, MessageKind.STICKER, stickerId, null, MessageStatus.QUEUED, System.currentTimeMillis()))
    }

    suspend fun sendNudge(cid: String) = withContext(Dispatchers.IO) {
        val id = sendContent(cid, Content.Nudge) ?: return@withContext
        db.messages().insert(MessageEntity(id, cid, myNodeId.hex, true, MessageKind.NUDGE, null, null, MessageStatus.QUEUED, System.currentTimeMillis()))
    }

    /** Walkie-talkie: a voice clip that plays by itself on arrival. */
    suspend fun sendPushToTalk(cid: String, file: File): SendFileResult = withContext(Dispatchers.IO) {
        sentDir.mkdirs()
        val local = File(sentDir, "${System.nanoTime()}_ptt.m4a")
        file.copyTo(local, overwrite = true); file.delete()
        sendLocalFile(cid, local, "walkie-talkie.m4a", "audio/mp4", FileKind.PUSH_TO_TALK, null)
    }

    /** Sends [content] to a private or group conversation; returns the packet id, or null if impossible. */
    private suspend fun sendContent(cid: String, content: Content): String? {
        val target = ConversationIds.target(cid)
        return if (ConversationIds.isGroup(cid)) {
            val g = db.groups().get(target.hex) ?: return null
            mesh.sendGroup(target, g.groupKey, content)
        } else {
            val c = db.contacts().get(target.hex) ?: return null
            if (c.blocked) return null
            db.contacts().accept(c.nodeId)
            mesh.sendDirect(c.publicIdentity(), content)
        }
    }

    sealed class SendFileResult {
        data object Ok : SendFileResult()
        data object TooLarge : SendFileResult()
        data object Failed : SendFileResult()
    }

    suspend fun sendFile(cid: String, uri: Uri, caption: String? = null): SendFileResult = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri) ?: "application/octet-stream"
        var name = "file"
        var size = -1L
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                name = c.getString(0) ?: name
                if (!c.isNull(1)) size = c.getLong(1)
            }
        }
        if (size > FileChunker.MAX_FILE_SIZE) return@withContext SendFileResult.TooLarge
        sentDir.mkdirs()
        val local = File(sentDir, "${System.nanoTime()}_${sanitize(name)}")
        try {
            resolver.openInputStream(uri)?.use { input -> local.outputStream().use { input.copyTo(it) } } ?: return@withContext SendFileResult.Failed
        } catch (e: Exception) { return@withContext SendFileResult.Failed }
        if (local.length() > FileChunker.MAX_FILE_SIZE) { local.delete(); return@withContext SendFileResult.TooLarge }
        sendLocalFile(cid, local, name, mime, kindFor(mime), caption)
    }

    suspend fun sendVoice(cid: String, file: File): SendFileResult = withContext(Dispatchers.IO) {
        sentDir.mkdirs()
        val local = File(sentDir, "${System.nanoTime()}_voice.m4a")
        file.copyTo(local, overwrite = true); file.delete()
        sendLocalFile(cid, local, "voice-message.m4a", "audio/mp4", FileKind.AUDIO, null)
    }

    private suspend fun sendLocalFile(cid: String, file: File, name: String, mime: String, kind: FileKind, caption: String?): SendFileResult {
        val offer = FileChunker.createOffer(file, name, mime, kind, caption)
        val target = ConversationIds.target(cid)
        val offerPacket = sendContent(cid, offer) ?: return SendFileResult.Failed
        val now = System.currentTimeMillis()
        db.transfers().upsert(
            TransferEntity(
                offer.transferId, cid, target.hex, true, name, mime, offer.size, offer.chunkSize, offer.chunkCount,
                offer.sha256, kind.code, caption, file.absolutePath, createdAt = now,
                status = if (offer.chunkCount == 0) TransferStatus.COMPLETE else TransferStatus.IN_PROGRESS,
            ),
        )
        db.messages().insert(MessageEntity(offerPacket, cid, myNodeId.hex, true, MessageKind.FILE, caption, offer.transferId, MessageStatus.QUEUED, now))
        for (i in 0 until offer.chunkCount) {
            val pid = sendContent(cid, FileChunker.readChunk(file, offer, i)) ?: return SendFileResult.Failed
            db.transfers().addChunkPacket(ChunkPacketEntity(pid, offer.transferId, i))
        }
        return SendFileResult.Ok
    }

    suspend fun createGroup(name: String, memberIds: List<String>): String = withContext(Dispatchers.IO) {
        val groupId = NodeId.of(Crypto.random(NodeId.SIZE))
        val key = Crypto.random(32)
        val members = memberIds.mapNotNull { db.contacts().get(it) }.filter { !it.blocked }
        db.groups().upsert(GroupEntity(groupId.hex, name.trim().take(64), key, myNodeId.hex, System.currentTimeMillis()))
        db.groups().addMembers((members.map { it.nodeId } + myNodeId.hex).map { GroupMemberEntity(groupId.hex, it) })
        val identities = members.map { it.publicIdentity() } + identity.public
        val invite = Content.GroupInvite(groupId, name.trim().take(64), key, identities)
        members.forEach { mesh.sendDirect(it.publicIdentity(), invite) }
        val cid = ConversationIds.group(groupId)
        db.messages().insert(
            MessageEntity("sys-${groupId.hex}", cid, myNodeId.hex, true, MessageKind.SYSTEM, "group_created", null, MessageStatus.SENT, System.currentTimeMillis(), read = true),
        )
        cid
    }

    suspend fun sendSos(message: String, latitude: Double?, longitude: Double?, accuracy: Float?, battery: Int?): String =
        withContext(Dispatchers.IO) {
            val s = settings.current
            val sos = SosPayload(message.take(500), if (s.anonymous) null else s.displayName.ifBlank { null }, latitude, longitude, accuracy, battery)
            val id = mesh.sendSos(sos)
            db.sos().insert(
                SosEntity(id, myNodeId.hex, sos.senderName, sos.message, latitude, longitude, accuracy, battery, System.currentTimeMillis(), 0, outgoing = true),
            )
            id
        }

    suspend fun dismissSos(id: String) = db.sos().dismiss(id)

    // ------------------------------------------------------------------ incoming events

    private suspend fun handle(e: MeshEvent) {
        when (e) {
            is MeshEvent.DirectReceived -> onContent(ConversationIds.direct(e.sender.nodeId), e.sender.nodeId, e.packetId, e.content, e.createdAt, e.hops)
            is MeshEvent.GroupReceived -> onContent(ConversationIds.group(e.groupId), e.sender, e.packetId, e.content, e.createdAt, e.hops)
            is MeshEvent.SosReceived -> {
                val inserted = db.sos().insert(
                    SosEntity(e.packetId, e.sender.hex, e.sos.senderName, e.sos.message, e.sos.latitude, e.sos.longitude,
                        e.sos.accuracyMeters, e.sos.batteryPercent, e.createdAt, e.hops, outgoing = false),
                )
                if (inserted != -1L) notifier.showSos(e.packetId, e.sos.senderName, e.sos.message, e.hops)
            }
            is MeshEvent.Sent -> {
                db.messages().advanceStatus(e.packetId, MessageStatus.SENT)
                db.transfers().chunkPacket(e.packetId)?.let { cp ->
                    val t = db.transfers().get(cp.transferId)
                    if (t != null && ConversationIds.isGroup(t.conversationId)) chunkDone(cp)
                }
            }
            is MeshEvent.Delivered -> {
                val m = db.messages().get(e.packetId)
                if (m != null && m.conversationId == ConversationIds.direct(e.by)) db.messages().advanceStatus(e.packetId, MessageStatus.DELIVERED)
                db.transfers().chunkPacket(e.packetId)?.let { cp ->
                    val t = db.transfers().get(cp.transferId)
                    if (t != null && t.peerNodeId == e.by.hex) chunkDone(cp)
                }
            }
            is MeshEvent.Expired -> {
                db.messages().markFailed(e.packetId)
                db.transfers().chunkPacket(e.packetId)?.let { db.transfers().setStatus(it.transferId, TransferStatus.FAILED) }
            }
            else -> Unit
        }
    }

    private suspend fun chunkDone(cp: ChunkPacketEntity) = transferLock.withLock {
        db.transfers().deleteChunkPacket(cp.packetId)
        db.transfers().incrementDone(cp.transferId)
        val t = db.transfers().get(cp.transferId) ?: return@withLock
        if (t.doneChunks >= t.chunkCount) db.transfers().setStatus(t.transferId, TransferStatus.COMPLETE)
    }

    private suspend fun onContent(cid: String, sender: NodeId, packetId: String, content: Content, createdAt: Long, hops: Int) {
        val senderContact = db.contacts().get(sender.hex)
        if (senderContact?.blocked == true) return
        val senderName = senderContact?.label() ?: "#${sender.short}"
        when (content) {
            is Content.Text -> {
                val ok = db.messages().insert(
                    MessageEntity(packetId, cid, sender.hex, false, MessageKind.TEXT, content.text, null, MessageStatus.RECEIVED, createdAt, hops,
                        read = activeConversation == cid),
                )
                if (ok != -1L && activeConversation != cid) notifier.showMessage(cid, senderName, content.text)
            }
            is Content.Sticker -> {
                val ok = db.messages().insert(
                    MessageEntity(packetId, cid, sender.hex, false, MessageKind.STICKER, content.stickerId.take(64), null, MessageStatus.RECEIVED, createdAt, hops,
                        read = activeConversation == cid),
                )
                if (ok != -1L && activeConversation != cid) notifier.showMessage(cid, senderName, "🪨 Sticker")
            }
            Content.Nudge -> {
                val ok = db.messages().insert(
                    MessageEntity(packetId, cid, sender.hex, false, MessageKind.NUDGE, null, null, MessageStatus.RECEIVED, createdAt, hops,
                        read = activeConversation == cid),
                )
                if (ok != -1L) {
                    buzz()
                    if (activeConversation != cid) notifier.showMessage(cid, senderName, "👋 Nudge!")
                }
            }
            is Content.FileOffer -> onFileOffer(cid, sender, packetId, content, createdAt, hops, senderName)
            is Content.FileChunk -> onFileChunk(content)
            is Content.GroupInvite -> {
                if (ConversationIds.isGroup(cid)) return // invites are only valid as private messages
                val dir = RoomIdentityDirectory(db.contacts())
                content.members.filter { it.isValid() && it.nodeId != myNodeId }.forEach { m ->
                    if (db.contacts().get(m.nodeId.hex) == null) dir.upsert(KnownNode(m, null, createdAt, hops = 0))
                }
                if (db.groups().get(content.groupId.hex) == null) {
                    db.groups().upsert(GroupEntity(content.groupId.hex, content.name.take(64), content.key, sender.hex, createdAt))
                }
                db.groups().addMembers(content.members.map { GroupMemberEntity(content.groupId.hex, it.nodeId.hex) })
                val gcid = ConversationIds.group(content.groupId)
                db.messages().insert(MessageEntity("sys-$packetId", gcid, sender.hex, false, MessageKind.SYSTEM, "group_invited", null, MessageStatus.RECEIVED, createdAt))
                notifier.showMessage(gcid, content.name, null)
            }
            else -> {
                val visible = features.onContent(cid, sender, senderName, packetId, content, createdAt, hops, activeConversation == cid)
                if (visible && activeConversation != cid) notifier.showMessage(cid, senderName, previewFor(content))
            }
        }
    }

    private fun previewFor(c: Content): String = when (c) {
        is Content.Reply -> c.text
        is Content.Poll -> "📊 " + c.question
        is Content.TodoState -> "✅ " + c.title
        is Content.GameMove -> "🎮 Game invite"
        is Content.MeetPoint -> "📍 " + c.label
        is Content.Announcement -> "📢 " + c.text
        is Content.DisappearTimer -> "⏱ Disappearing messages changed"
        else -> "New message"
    }

    private suspend fun onFileOffer(cid: String, sender: NodeId, packetId: String, offer: Content.FileOffer, createdAt: Long, hops: Int, senderName: String) =
        transferLock.withLock {
            if (offer.size > FileChunker.MAX_FILE_SIZE || offer.chunkCount != FileChunker.chunkCount(offer.size, offer.chunkSize)) return@withLock
            if (db.transfers().get(offer.transferId) != null) return@withLock
            val dir = File(receivedDir, offer.transferId).apply { mkdirs() }
            val target = File(dir, sanitize(offer.fileName))
            val assembler = ChunkAssembler(target, offer)
            assemblers[offer.transferId] = assembler
            db.transfers().upsert(
                TransferEntity(
                    offer.transferId, cid, sender.hex, false, offer.fileName, offer.mimeType, offer.size, offer.chunkSize, offer.chunkCount,
                    offer.sha256, offer.kind.code, offer.caption, target.absolutePath, createdAt = createdAt,
                ),
            )
            db.messages().insert(
                MessageEntity(packetId, cid, sender.hex, false, MessageKind.FILE, offer.caption, offer.transferId, MessageStatus.RECEIVED, createdAt, hops,
                    read = activeConversation == cid),
            )
            if (activeConversation != cid) notifier.showMessage(cid, senderName, "📎 ${offer.fileName}")
            // chunks that overtook the offer on another mesh path
            File(pendingDir, offer.transferId).listFiles()?.forEach { f ->
                f.name.toIntOrNull()?.let { idx -> assembler.accept(Content.FileChunk(offer.transferId, idx, f.readBytes())) }
                f.delete()
            }
            File(pendingDir, offer.transferId).delete()
            persistProgress(offer.transferId, assembler)
        }

    private suspend fun onFileChunk(chunk: Content.FileChunk) = transferLock.withLock {
        val assembler = assemblers[chunk.transferId] ?: db.transfers().get(chunk.transferId)?.let { t ->
            if (t.outgoing) return@withLock
            ChunkAssembler(File(t.localPath), t.toOffer(), t.bitmap).also { assemblers[t.transferId] = it }
        }
        if (assembler == null) {
            val dir = File(pendingDir, chunk.transferId).apply { mkdirs() }
            if ((pendingDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }) < MAX_PENDING_BYTES) {
                File(dir, chunk.index.toString()).writeBytes(chunk.data)
            }
            return@withLock
        }
        if (assembler.accept(chunk)) persistProgress(chunk.transferId, assembler)
    }

    private suspend fun persistProgress(transferId: String, assembler: ChunkAssembler) {
        db.transfers().progress(transferId, assembler.bitmap(), assembler.receivedCount)
        if (assembler.isComplete) {
            val ok = assembler.verify()
            db.transfers().setStatus(transferId, if (ok) TransferStatus.COMPLETE else TransferStatus.CORRUPT)
            assemblers.remove(transferId)
            val t = db.transfers().get(transferId)
            if (ok && t != null && t.kind == FileKind.PUSH_TO_TALK.code && activeConversation == t.conversationId) {
                withContext(Dispatchers.Main) { app.echostone.media.VoicePlayer.toggle(t.localPath) {} }
            }
        }
    }

    private fun buzz() {
        val v = context.getSystemService(android.os.Vibrator::class.java) ?: return
        v.vibrate(android.os.VibrationEffect.createWaveform(longArrayOf(0, 120, 80, 120, 80, 260), -1))
    }

    private fun TransferEntity.toOffer() = Content.FileOffer(transferId, fileName, mimeType, size, chunkSize, chunkCount, sha256, FileKind.of(kind), caption)

    companion object {
        private const val MAX_PENDING_BYTES = 30L * 1024 * 1024

        fun sanitize(name: String): String =
            name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim().trimStart('.').take(120).ifBlank { "file" }

        fun kindFor(mime: String): FileKind = when {
            mime.startsWith("image/") -> FileKind.IMAGE
            mime.startsWith("video/") -> FileKind.VIDEO
            mime.startsWith("audio/") -> FileKind.AUDIO
            else -> FileKind.DOCUMENT
        }
    }
}
