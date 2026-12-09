package app.echostone.data

import android.content.Context
import app.echostone.core.crypto.Crypto
import app.echostone.core.crypto.LocalIdentity
import app.echostone.core.crypto.NodeId
import app.echostone.core.mesh.MeshNode
import app.echostone.core.protocol.Channels
import app.echostone.core.protocol.Content
import app.echostone.core.protocol.Games
import app.echostone.core.util.toHex
import app.echostone.data.db.AnnouncementReadEntity
import app.echostone.data.db.ConversationSettingEntity
import app.echostone.data.db.EchoDatabase
import app.echostone.data.db.GameEntity
import app.echostone.data.db.GroupEntity
import app.echostone.data.db.LocationEntity
import app.echostone.data.db.MeetPointEntity
import app.echostone.data.db.MessageEntity
import app.echostone.data.db.MessageKind
import app.echostone.data.db.MessageStatus
import app.echostone.data.db.PollEntity
import app.echostone.data.db.ReactionEntity
import app.echostone.data.db.TodoEntity
import app.echostone.data.db.VoteEntity
import app.echostone.location.LocationHelper
import app.echostone.service.Notifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Team & outdoor features layered on the mesh: reactions, replies, polls, shared to-dos, mini games,
 * meet-up points, opt-in location sharing, announcements with read counts, disappearing messages,
 * team channels and the check-in timer.
 */
class FeatureRepository(
    private val context: Context,
    private val db: EchoDatabase,
    private val mesh: MeshNode,
    private val identity: LocalIdentity,
    private val settings: SettingsStore,
    private val notifier: Notifier,
    private val scope: CoroutineScope,
    private val send: suspend (cid: String, content: Content) -> String?,
) {
    private val dao = db.features()
    private val me get() = identity.nodeId.hex
    private fun newId() = Crypto.random(8).toHex()
    private val now get() = System.currentTimeMillis()

    fun start() {
        scope.launch(Dispatchers.IO) {
            while (isActive) {
                runCatching { dao.purgeDisappeared(now) }
                runCatching { shareLocations() }
                runCatching { checkInWatch() }
                delay(30_000)
            }
        }
    }

    private suspend fun insertOwn(id: String?, cid: String, kind: Int, text: String?, refId: String? = null, replyTo: String? = null, preview: String? = null) {
        id ?: return
        db.messages().insert(MessageEntity(id, cid, me, true, kind, text, null, MessageStatus.QUEUED, now, refId = refId, replyToId = replyTo, replyPreview = preview, read = true))
    }

    // ------------------------------------------------------------------ sending

    suspend fun react(cid: String, messageId: String, emoji: String) = withContext(Dispatchers.IO) {
        if (emoji.isEmpty()) dao.unreact(messageId, me) else dao.react(ReactionEntity(messageId, me, emoji))
        send(cid, Content.Reaction(messageId, emoji))
    }

    suspend fun reply(cid: String, text: String, target: MessageEntity) = withContext(Dispatchers.IO) {
        val preview = (target.text ?: "📎").take(140)
        insertOwn(send(cid, Content.Reply(text.trim(), target.id, preview)), cid, MessageKind.TEXT, text.trim(), replyTo = target.id, preview = preview)
    }

    suspend fun deleteForMe(messageId: String) = withContext(Dispatchers.IO) { dao.deleteMessage(messageId) }

    suspend fun createPoll(cid: String, question: String, options: List<String>) = withContext(Dispatchers.IO) {
        val id = newId(); val opts = options.map { it.trim() }.filter { it.isNotEmpty() }.take(12)
        dao.upsertPoll(PollEntity(id, cid, question.trim(), JSONArray(opts).toString(), me, now))
        insertOwn(send(cid, Content.Poll(id, question.trim(), opts)), cid, MessageKind.POLL, question.trim(), refId = id)
    }

    suspend fun vote(cid: String, pollId: String, option: Int) = withContext(Dispatchers.IO) {
        dao.vote(VoteEntity(pollId, me, option)); send(cid, Content.Vote(pollId, option))
    }

    suspend fun createTodo(cid: String, title: String) = withContext(Dispatchers.IO) {
        val id = newId()
        dao.upsertTodo(TodoEntity(id, cid, title.trim(), "[]", now))
        insertOwn(send(cid, Content.TodoState(id, title.trim(), emptyList(), now)), cid, MessageKind.TODO, title.trim(), refId = id)
    }

    /** Applies an edit to a shared checklist and broadcasts the new full state. */
    suspend fun editTodo(cid: String, listId: String, edit: (MutableList<Content.TodoItem>) -> Unit) = withContext(Dispatchers.IO) {
        val t = dao.todo(listId) ?: return@withContext
        val items = parseItems(t.itemsJson).toMutableList().also(edit)
        val updated = maxOf(now, t.updatedAt + 1)
        dao.upsertTodo(t.copy(itemsJson = itemsJson(items), updatedAt = updated))
        send(cid, Content.TodoState(listId, t.title, items, updated))
    }

    fun newTodoItem(text: String) = Content.TodoItem(newId(), text.trim().take(200), false)

    suspend fun startGame(cid: String, type: String) = withContext(Dispatchers.IO) {
        val id = newId()
        val state = if (type == Games.TIC_TAC_TOE) Games.tttNew() else "-:-"
        // creator = X (tic-tac-toe) / first player (RPS)
        dao.upsertGame(GameEntity(id, cid, type, state, 0, me, now))
        insertOwn(send(cid, Content.GameMove(id, type, "$me|$state", 0)), cid, MessageKind.GAME, type, refId = id)
    }

    suspend fun playTicTacToe(cid: String, gameId: String, cell: Int) = withContext(Dispatchers.IO) {
        val g = dao.game(gameId) ?: return@withContext
        val myMark = if (g.creator == me) 'X' else 'O'
        if (Games.tttTurn(g.state) != myMark) return@withContext
        val next = Games.tttPlay(g.state, cell) ?: return@withContext
        dao.upsertGame(g.copy(state = next, seq = g.seq + 1, updatedAt = now))
        send(cid, Content.GameMove(gameId, g.type, "${g.creator}|$next", g.seq + 1))
    }

    /** RPS: each side commits r/p/s; state "a:b" where a = creator's choice, b = opponent's. */
    suspend fun playRps(cid: String, gameId: String, choice: Char) = withContext(Dispatchers.IO) {
        val g = dao.game(gameId) ?: return@withContext
        val (a, b) = g.state.split(":").let { it[0] to it[1] }
        val next = if (g.creator == me) (if (a == "-") "$choice:$b" else return@withContext) else (if (b == "-") "$a:$choice" else return@withContext)
        dao.upsertGame(g.copy(state = next, seq = g.seq + 1, updatedAt = now))
        send(cid, Content.GameMove(gameId, g.type, "${g.creator}|$next", g.seq + 1))
    }

    suspend fun dropMeetPoint(cid: String, label: String, meetAt: Long?): Boolean = withContext(Dispatchers.IO) {
        val loc = LocationHelper.currentLocation(context) ?: return@withContext false
        val id = newId()
        dao.upsertMeet(MeetPointEntity(id, cid, label.trim(), loc.latitude, loc.longitude, meetAt, me, now))
        insertOwn(send(cid, Content.MeetPoint(id, label.trim(), loc.latitude, loc.longitude, meetAt)), cid, MessageKind.MEET, label.trim(), refId = id)
        true
    }

    suspend fun setLocationSharing(cid: String, minutes: Int) = withContext(Dispatchers.IO) {
        val cur = dao.setting(cid) ?: ConversationSettingEntity(cid)
        dao.upsertSetting(cur.copy(shareLocationUntil = if (minutes <= 0) 0 else now + minutes * 60_000L))
        if (minutes > 0) shareLocations()
    }

    private suspend fun shareLocations() {
        val shares = dao.activeLocationShares(now)
        if (shares.isEmpty() || !LocationHelper.hasPermission(context)) return
        val loc = LocationHelper.currentLocation(context, 15_000) ?: return
        val c = Content.Location(loc.latitude, loc.longitude, if (loc.hasAccuracy()) loc.accuracy else -1f, now)
        dao.upsertLocation(LocationEntity(me, c.latitude, c.longitude, c.accuracy, c.at))
        shares.forEach { send(it.conversationId, c) }
    }

    suspend fun announce(cid: String, text: String) = withContext(Dispatchers.IO) {
        val id = newId()
        insertOwn(send(cid, Content.Announcement(id, text.trim())), cid, MessageKind.ANNOUNCEMENT, text.trim(), refId = id)
    }

    suspend fun setDisappearing(cid: String, seconds: Long) = withContext(Dispatchers.IO) {
        val cur = dao.setting(cid) ?: ConversationSettingEntity(cid)
        dao.upsertSetting(cur.copy(disappearSeconds = seconds))
        insertOwn(send(cid, Content.DisappearTimer(seconds)), cid, MessageKind.TIMER, "$seconds")
    }

    /** Creates or joins a team channel from its name + code. Returns the conversation id. */
    suspend fun joinChannel(name: String, code: String): String = withContext(Dispatchers.IO) {
        val gid = Channels.groupId(name, code)
        if (db.groups().get(gid.hex) == null) {
            db.groups().upsert(GroupEntity(gid.hex, "#" + Channels.normalize(name), Channels.key(name, code), me, now))
        }
        ConversationIds.group(gid)
    }

    // ------------------------------------------------------------------ check-in timer

    fun checkIn() {
        settings.update { it.copy(checkInDeadline = if (it.checkInDeadline == 0L) 0 else now + it.checkInIntervalMin * 60_000L, checkInAlerted = false) }
    }

    fun startCheckIn(cid: String, intervalMin: Int) =
        settings.update { it.copy(checkInConversation = cid, checkInIntervalMin = intervalMin, checkInDeadline = now + intervalMin * 60_000L, checkInAlerted = false) }

    fun stopCheckIn() = settings.update { it.copy(checkInDeadline = 0, checkInAlerted = false) }

    private suspend fun checkInWatch() {
        val s = settings.current
        if (s.checkInDeadline == 0L || s.checkInAlerted || s.checkInConversation.isEmpty()) return
        val left = s.checkInDeadline - now
        if (left in 1..10 * 60_000L) notifier.showCheckInReminder((left / 60_000).toInt() + 1)
        if (left > 0) return
        settings.update { it.copy(checkInAlerted = true) }
        val name = s.displayName.ifBlank { "Someone" }
        val loc = LocationHelper.currentLocation(context, 15_000)
        val where = loc?.let { " Last position: %.5f, %.5f".format(it.latitude, it.longitude) } ?: ""
        val text = "⚠️ $name missed their check-in.$where"
        val id = send(s.checkInConversation, Content.Text(text))
        insertOwn(id, s.checkInConversation, MessageKind.TEXT, text)
        if (loc != null) send(s.checkInConversation, Content.Location(loc.latitude, loc.longitude, loc.accuracy, now))
        notifier.showMessage(s.checkInConversation, "Echo Stone", text)
    }

    // ------------------------------------------------------------------ receiving

    /** Handles feature content. Returns true if it produced a visible chat item. */
    suspend fun onContent(cid: String, sender: NodeId, senderName: String, packetId: String, content: Content, createdAt: Long, hops: Int, active: Boolean): Boolean {
        val from = sender.hex
        fun msg(kind: Int, text: String?, refId: String? = null, replyTo: String? = null, preview: String? = null) =
            MessageEntity(packetId, cid, from, false, kind, text, null, MessageStatus.RECEIVED, createdAt, hops, read = active,
                replyToId = replyTo, replyPreview = preview, refId = refId)
        when (content) {
            is Content.Reaction -> { if (content.emoji.isEmpty()) dao.unreact(content.targetId, from) else dao.react(ReactionEntity(content.targetId, from, content.emoji.take(8))); return false }
            is Content.Reply -> return db.messages().insert(msg(MessageKind.TEXT, content.text, replyTo = content.replyToId, preview = content.replyPreview)) != -1L
            is Content.Poll -> {
                dao.upsertPoll(PollEntity(content.pollId, cid, content.question, JSONArray(content.options).toString(), from, createdAt))
                return db.messages().insert(msg(MessageKind.POLL, content.question, content.pollId)) != -1L
            }
            is Content.Vote -> { dao.vote(VoteEntity(content.pollId, from, content.option)); return false }
            is Content.TodoState -> {
                val old = dao.todo(content.listId)
                if (old == null || content.updatedAt > old.updatedAt) {
                    dao.upsertTodo(TodoEntity(content.listId, cid, content.title, itemsJson(content.items), content.updatedAt))
                }
                return if (old == null) db.messages().insert(msg(MessageKind.TODO, content.title, content.listId)) != -1L else false
            }
            is Content.GameMove -> {
                val creator = content.state.substringBefore("|"); val state = content.state.substringAfter("|")
                val old = dao.game(content.gameId)
                if (old == null || content.seq > old.seq) dao.upsertGame(GameEntity(content.gameId, cid, content.type, state, content.seq, creator, createdAt))
                return if (old == null && content.seq == 0) db.messages().insert(msg(MessageKind.GAME, content.type, content.gameId)) != -1L else false
            }
            is Content.MeetPoint -> {
                dao.upsertMeet(MeetPointEntity(content.id, cid, content.label, content.latitude, content.longitude, content.meetAt, from, createdAt))
                return db.messages().insert(msg(MessageKind.MEET, content.label, content.id)) != -1L
            }
            is Content.Location -> { dao.upsertLocation(LocationEntity(from, content.latitude, content.longitude, content.accuracy, content.at)); return false }
            is Content.Announcement -> {
                val ok = db.messages().insert(msg(MessageKind.ANNOUNCEMENT, content.text, content.id)) != -1L
                // tell the author we saw it (read count); only if we can reach them privately
                db.contacts().get(from)?.let { c -> if (!c.blocked) mesh.sendDirect(c.publicIdentity(), Content.Seen(content.id)) }
                return ok
            }
            is Content.Seen -> { dao.markRead(AnnouncementReadEntity(content.targetId, from)); return false }
            is Content.DisappearTimer -> {
                val cur = dao.setting(cid) ?: ConversationSettingEntity(cid)
                dao.upsertSetting(cur.copy(disappearSeconds = content.seconds.coerceIn(0, 30L * 24 * 3600)))
                return db.messages().insert(msg(MessageKind.TIMER, "${content.seconds}")) != -1L
            }
            else -> return false
        }
    }

    companion object {
        fun parseItems(json: String): List<Content.TodoItem> = runCatching {
            val a = JSONArray(json)
            List(a.length()) { i -> a.getJSONObject(i).let { Content.TodoItem(it.getString("id"), it.getString("t"), it.getBoolean("d")) } }
        }.getOrDefault(emptyList())

        fun itemsJson(items: List<Content.TodoItem>): String =
            JSONArray(items.map { JSONObject().put("id", it.id).put("t", it.text).put("d", it.done) }).toString()

        fun parseOptions(json: String): List<String> = runCatching { JSONArray(json).let { a -> List(a.length()) { a.getString(it) } } }.getOrDefault(emptyList())
    }
}
