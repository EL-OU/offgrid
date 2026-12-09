package app.echostone.ui.vm

import android.net.Uri
import android.os.PowerManager
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.echostone.AppContainer
import app.echostone.ConnectionRequest
import app.echostone.EchoStoneApp
import app.echostone.core.crypto.NodeId
import app.echostone.core.crypto.SafetyNumber
import app.echostone.core.mesh.MeshStats
import app.echostone.core.mesh.NeighborInfo
import app.echostone.core.mesh.TopologyNode
import app.echostone.data.ChatRepository
import app.echostone.data.ConversationIds
import app.echostone.data.Settings
import app.echostone.data.db.ContactEntity
import app.echostone.data.db.TransferEntity
import app.echostone.data.label
import app.echostone.data.publicIdentity
import app.echostone.location.LocationHelper
import app.echostone.media.VoiceRecorder
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@Composable
inline fun <reified VM : ViewModel> appViewModel(key: String? = null, crossinline factory: (AppContainer) -> VM): VM {
    val container = (LocalContext.current.applicationContext as EchoStoneApp).container
    return viewModel(key = key, factory = object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = factory(container) as T
    })
}

private fun <T> ViewModel.state(flow: kotlinx.coroutines.flow.Flow<T>, initial: T): StateFlow<T> =
    flow.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

// ---------------------------------------------------------------- onboarding / profile

class ProfileViewModel(private val c: AppContainer) : ViewModel() {
    val settings = c.settings.settings
    fun save(name: String, anonymous: Boolean) {
        c.settings.update { it.copy(displayName = name.trim().take(40), anonymous = anonymous, onboardingDone = true) }
    }
}

// ---------------------------------------------------------------- chats list

class ChatsViewModel(c: AppContainer) : ViewModel() {
    val conversations = state(c.repository.conversations(), emptyList())
    val neighbors = c.mesh.neighbors
    val activeSos = state(c.repository.activeSosCount(), 0)
}

// ---------------------------------------------------------------- conversation

class ChatViewModel(private val c: AppContainer, val conversationId: String) : ViewModel() {
    private val repo = c.repository
    val isGroup = ConversationIds.isGroup(conversationId)
    private val target: NodeId = ConversationIds.target(conversationId)
    val myNodeId = c.identity.nodeId.hex

    val messages = state(repo.messages(conversationId), emptyList())
    val transfers = state(repo.transfers(conversationId).map { l -> l.associateBy { it.transferId } }, emptyMap())
    val contact: StateFlow<ContactEntity?> = state(if (isGroup) flowOf(null) else repo.contact(target.hex), null)
    val names = state(repo.allKnown().map { l -> l.associate { it.nodeId to it.label() } }, emptyMap())
    val title = state(
        if (isGroup) repo.group(target.hex).map { it?.name ?: "" } else repo.contact(target.hex).map { it?.label() ?: "#${target.short}" },
        "",
    )
    val memberCount = state(if (isGroup) repo.groupMemberCount(target.hex) else flowOf(0), 0)
    val directlyConnected = state(c.mesh.neighbors.map { n -> n.any { it.nodeId == target } }, false)
    val reachableHops = state(c.mesh.topology.map { t -> t.nodes.firstOrNull { it.id == target }?.hops }, null)

    private val _toast = MutableSharedFlow<Int>(extraBufferCapacity = 4)
    val toast: SharedFlow<Int> = _toast

    private val recorder = VoiceRecorder(c.app)
    private val _recording = MutableStateFlow(false)
    val recording = _recording.asStateFlow()

    fun onVisible() { repo.activeConversation = conversationId; viewModelScope.launch { repo.markRead(conversationId) } }
    fun onHidden() { if (repo.activeConversation == conversationId) repo.activeConversation = null }

    fun sendText(text: String) = viewModelScope.launch { repo.sendText(conversationId, text) }

    fun sendFile(uri: Uri) = viewModelScope.launch {
        when (repo.sendFile(conversationId, uri)) {
            ChatRepository.SendFileResult.TooLarge -> _toast.tryEmit(app.echostone.R.string.file_too_large)
            ChatRepository.SendFileResult.Failed -> _toast.tryEmit(app.echostone.R.string.file_failed)
            ChatRepository.SendFileResult.Ok -> Unit
        }
    }

    fun startRecording() { _recording.value = recorder.start() }
    fun stopRecording(send: Boolean) {
        val f = recorder.stop()
        _recording.value = false
        if (send && f != null) viewModelScope.launch { repo.sendVoice(conversationId, f) } else f?.delete()
    }

    // ---- team & outdoor features ----
    private val f = repo.features
    private val fdao = c.db.features()
    val myId = c.identity.nodeId.hex
    val reactions = state(fdao.observeReactions(conversationId).map { l -> l.groupBy { it.messageId } }, emptyMap())
    val polls = state(fdao.observePolls(conversationId).map { l -> l.associateBy { it.pollId } }, emptyMap())
    val votes = state(fdao.observeVotes(conversationId).map { l -> l.groupBy { it.pollId } }, emptyMap())
    val todos = state(fdao.observeTodos(conversationId).map { l -> l.associateBy { it.listId } }, emptyMap())
    val games = state(fdao.observeGames(conversationId).map { l -> l.associateBy { it.gameId } }, emptyMap())
    val meets = state(fdao.observeMeets(conversationId).map { l -> l.associateBy { it.id } }, emptyMap())
    val reads = state(fdao.observeReads(conversationId).map { l -> l.groupBy { it.announcementId }.mapValues { it.value.size } }, emptyMap())
    val convSetting = state(fdao.observeSetting(conversationId), null)

    fun react(messageId: String, emoji: String) = viewModelScope.launch { f.react(conversationId, messageId, emoji) }
    fun reply(text: String, target: app.echostone.data.db.MessageEntity) = viewModelScope.launch { f.reply(conversationId, text, target) }
    fun deleteForMe(id: String) = viewModelScope.launch { f.deleteForMe(id) }
    fun createPoll(q: String, opts: List<String>) = viewModelScope.launch { f.createPoll(conversationId, q, opts) }
    fun vote(pollId: String, option: Int) = viewModelScope.launch { f.vote(conversationId, pollId, option) }
    fun createTodo(title: String) = viewModelScope.launch { f.createTodo(conversationId, title) }
    fun toggleTodo(listId: String, itemId: String) = viewModelScope.launch {
        f.editTodo(conversationId, listId) { items -> val i = items.indexOfFirst { it.id == itemId }; if (i >= 0) items[i] = items[i].copy(done = !items[i].done) }
    }
    fun addTodo(listId: String, text: String) = viewModelScope.launch { f.editTodo(conversationId, listId) { it.add(f.newTodoItem(text)) } }
    fun startGame(type: String) = viewModelScope.launch { f.startGame(conversationId, type) }
    fun playCell(gameId: String, cell: Int) = viewModelScope.launch { f.playTicTacToe(conversationId, gameId, cell) }
    fun playRps(gameId: String, choice: Char) = viewModelScope.launch { f.playRps(conversationId, gameId, choice) }
    fun dropMeet(label: String) = viewModelScope.launch {
        if (!f.dropMeetPoint(conversationId, label, null)) _toast.tryEmit(app.echostone.R.string.need_gps)
    }
    fun shareLocation(minutes: Int) = viewModelScope.launch { f.setLocationSharing(conversationId, minutes) }
    fun announce(text: String) = viewModelScope.launch { f.announce(conversationId, text) }
    fun setDisappearing(seconds: Long) = viewModelScope.launch { f.setDisappearing(conversationId, seconds) }

    fun sendSticker(id: String) = viewModelScope.launch { repo.sendSticker(conversationId, id) }
    fun nudge() = viewModelScope.launch { repo.sendNudge(conversationId) }

    // Walkie-talkie: hold to talk, release to send
    private val _talking = MutableStateFlow(false)
    val talking = _talking.asStateFlow()
    fun startTalking() { if (!_talking.value) _talking.value = recorder.start() }
    fun stopTalking(send: Boolean) {
        if (!_talking.value) return
        val f = recorder.stop()
        _talking.value = false
        if (send && f != null) viewModelScope.launch { repo.sendPushToTalk(conversationId, f) } else {
            f?.delete(); if (send) _toast.tryEmit(app.echostone.R.string.ptt_too_short)
        }
    }

    /** Starts a call; false if the person is not in direct radio range. */
    fun call(video: Boolean): Boolean {
        if (isGroup) return false
        val ok = c.calls.startCall(target, video)
        if (!ok) _toast.tryEmit(app.echostone.R.string.call_not_in_range)
        return ok
    }

    fun accept() = viewModelScope.launch { repo.acceptRequest(target.hex) }
    fun block() = viewModelScope.launch { repo.setBlocked(target.hex, true) }

    override fun onCleared() { recorder.stopAndDiscard(); onHidden() }
}

// ---------------------------------------------------------------- nearby

class NearbyViewModel(private val c: AppContainer) : ViewModel() {
    val neighbors: StateFlow<List<NeighborInfo>> = c.mesh.neighbors
    val statuses = c.transports.statuses
    val nearbyCount = c.transports.nearbyCount
    val requests: StateFlow<List<ConnectionRequest>> = c.connectionRequests.pending
    val reachable: StateFlow<List<TopologyNode>> = state(c.mesh.topology.map { t -> t.nodes.filter { !it.isNeighbor }.sortedBy { it.hops } }, emptyList())
    val meshRunning = MutableStateFlow(c.meshStarted)

    fun refresh() { meshRunning.value = c.meshStarted }
    fun answer(r: ConnectionRequest, accept: Boolean) = c.connectionRequests.answer(r, accept)

    fun openChat(id: NodeId, done: (String) -> Unit) = viewModelScope.launch {
        c.repository.startChatWith(id)?.let(done)
    }
}

// ---------------------------------------------------------------- network status & map

class NetworkViewModel(private val c: AppContainer) : ViewModel() {
    val statuses = c.transports.statuses
    val neighbors = c.mesh.neighbors
    val topology = c.mesh.topology
    val nearbyCount = c.transports.nearbyCount
    val names = state(c.repository.allKnown().map { l -> l.associate { it.nodeId to it.label() } }, emptyMap())
    private val _stats = MutableStateFlow<MeshStats?>(null)
    val stats = _stats.asStateFlow()
    val myNodeId = c.identity.nodeId

    init {
        viewModelScope.launch {
            while (isActive) {
                _stats.value = runCatching { c.mesh.statsWithStore() }.getOrNull()
                delay(2_000)
            }
        }
    }
}

// ---------------------------------------------------------------- emergency

class EmergencyViewModel(private val c: AppContainer) : ViewModel() {
    val alerts = state(c.repository.sosAlerts(), emptyList())
    val settings = c.settings.settings
    val neighbors = c.mesh.neighbors
    val myNodeId = c.identity.nodeId.hex

    sealed class SendState { data object Idle : SendState(); data object Locating : SendState(); data object Sending : SendState(); data class Sent(val withLocation: Boolean) : SendState() }

    private val _sendState = MutableStateFlow<SendState>(SendState.Idle)
    val sendState = _sendState.asStateFlow()

    fun setAttachLocation(v: Boolean) = c.settings.update { it.copy(attachLocationToSos = v) }

    fun send(message: String) = viewModelScope.launch {
        var lat: Double? = null; var lon: Double? = null; var acc: Float? = null
        if (c.settings.current.attachLocationToSos && LocationHelper.hasPermission(c.app)) {
            _sendState.value = SendState.Locating
            LocationHelper.currentLocation(c.app)?.let { lat = it.latitude; lon = it.longitude; acc = if (it.hasAccuracy()) it.accuracy else null }
        }
        _sendState.value = SendState.Sending
        c.repository.sendSos(message, lat, lon, acc, LocationHelper.batteryPercent(c.app))
        _sendState.value = SendState.Sent(lat != null)
    }

    fun reset() { _sendState.value = SendState.Idle }
    fun dismiss(id: String) = viewModelScope.launch { c.repository.dismissSos(id) }
}

// ---------------------------------------------------------------- files

class FilesViewModel(c: AppContainer) : ViewModel() {
    val transfers: StateFlow<List<TransferEntity>> = state(c.repository.allTransfers(), emptyList())
    val names = state(c.repository.allKnown().map { l -> l.associate { it.nodeId to it.label() } }, emptyMap())
}

// ---------------------------------------------------------------- settings

class SettingsViewModel(private val c: AppContainer) : ViewModel() {
    val settings: StateFlow<Settings> = c.settings.settings
    val nodeId = c.identity.nodeId.hex
    val contactCode = c.identity.public.toContactCode()
    fun update(f: (Settings) -> Settings) = c.settings.update(f)
    fun ignoringBatteryOptimizations(): Boolean =
        c.app.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(c.app.packageName) == true

    /** Panic wipe: stops the mesh, deletes keys, database and files. The app restarts as new. */
    fun wipeEverything() {
        c.stopMesh()
        runCatching { c.db.close() }
        c.app.deleteDatabase("echostone.db")
        c.vault.destroyAll()
        c.settings.clear()
        c.app.filesDir.listFiles()?.forEach { it.deleteRecursively() }
        c.app.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
    }
}

// ---------------------------------------------------------------- contacts & groups

class ContactViewModel(private val c: AppContainer, private val nodeId: String) : ViewModel() {
    val contact = state(c.repository.contact(nodeId), null)
    val safetyNumber: StateFlow<String?> = state(
        c.repository.contact(nodeId).map { it?.let { e -> SafetyNumber.compute(c.identity.public, e.publicIdentity()) } }, null,
    )
    fun setVerified(v: Boolean) = viewModelScope.launch { c.repository.setVerified(nodeId, v) }
    fun setBlocked(v: Boolean) = viewModelScope.launch { c.repository.setBlocked(nodeId, v) }
    fun setAlias(a: String) = viewModelScope.launch { c.repository.setAlias(nodeId, a) }
    fun deleteChat() = viewModelScope.launch { c.repository.deleteConversation(ConversationIds.direct(NodeId(nodeId))) }
}

class AddContactViewModel(private val c: AppContainer) : ViewModel() {
    fun add(code: String, alias: String, done: (String?) -> Unit) = viewModelScope.launch { done(c.repository.addContactFromCode(code, alias)) }
}

class NewGroupViewModel(private val c: AppContainer) : ViewModel() {
    val contacts = state(c.repository.contacts(), emptyList())
    fun create(name: String, members: List<String>, done: (String) -> Unit) = viewModelScope.launch { done(c.repository.createGroup(name, members)) }
}

/** Combined counters for the home header. */
class HomeViewModel(private val c: AppContainer) : ViewModel() {
    val callState = c.calls.state
    val header = state(
        combine(c.mesh.neighbors, c.transports.nearbyCount, c.repository.activeSosCount()) { n, nearby, sos -> Triple(n.size, maxOf(nearby, n.size), sos) },
        Triple(0, 0, 0),
    )
    val requests = c.connectionRequests.pending
    fun answer(r: ConnectionRequest, accept: Boolean) = c.connectionRequests.answer(r, accept)
}
