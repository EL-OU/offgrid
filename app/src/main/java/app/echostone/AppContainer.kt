package app.echostone

import android.app.Application
import app.echostone.call.CallManager
import app.echostone.core.crypto.LocalIdentity
import app.echostone.core.crypto.PublicIdentity
import app.echostone.core.mesh.MeshNode
import app.echostone.core.mesh.TransportKind
import app.echostone.data.ChatRepository
import app.echostone.data.RoomIdentityDirectory
import app.echostone.data.RoomPacketStore
import app.echostone.data.SettingsStore
import app.echostone.data.db.EchoDatabase
import app.echostone.security.KeyVault
import app.echostone.service.Notifier
import app.echostone.transport.TransportManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ConnectionRequest(val identity: PublicIdentity, val name: String?, val transport: TransportKind, val answer: CompletableDeferred<Boolean>)

/** Holds pending "accept / reject" decisions when the user enabled "Ask before connecting". */
class ConnectionRequestBroker {
    private val _pending = MutableStateFlow<List<ConnectionRequest>>(emptyList())
    val pending: StateFlow<List<ConnectionRequest>> = _pending.asStateFlow()

    suspend fun ask(identity: PublicIdentity, name: String?, transport: TransportKind): Boolean {
        _pending.value.firstOrNull { it.identity == identity }?.let { return it.answer.await() }
        val req = ConnectionRequest(identity, name, transport, CompletableDeferred())
        _pending.update { it + req }
        return try { req.answer.await() } finally { _pending.update { list -> list - req } }
    }

    fun answer(req: ConnectionRequest, accept: Boolean) { req.answer.complete(accept) }
}

/** Manual dependency injection: one instance per process. */
class AppContainer(val app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val settings = SettingsStore(app)
    val vault = KeyVault(app)
    val identity: LocalIdentity by lazy { vault.loadOrCreateIdentity() }
    val db: EchoDatabase by lazy { EchoDatabase.open(app, vault.databasePassphrase()) }
    val notifier by lazy { Notifier(app) }
    val connectionRequests = ConnectionRequestBroker()

    val mesh: MeshNode by lazy {
        MeshNode(identity, RoomPacketStore(db.packets()), RoomIdentityDirectory(db.contacts()), scope).apply {
            groupKeyProvider = { id -> repository.groupKey(id) }
            connectionGate = { peer, transport ->
                val contact = db.contacts().get(peer.nodeId.hex)
                when {
                    contact?.blocked == true -> false
                    !settings.current.askBeforeConnecting -> true
                    contact?.isContact == true -> true
                    else -> {
                        val name = contact?.displayName
                        notifier.showConnectionRequest(name ?: "#${peer.nodeId.short}")
                        connectionRequests.ask(peer, name, transport)
                    }
                }
            }
        }
    }

    val repository: ChatRepository by lazy { ChatRepository(app, db, mesh, identity, settings, notifier, scope) }
    val calls: CallManager by lazy { CallManager(app, mesh, db, notifier, scope) }
    val transports: TransportManager by lazy { TransportManager(app, mesh, settings, scope) }

    @Volatile var meshStarted = false
        private set

    fun applyProfile() {
        val s = settings.current
        mesh.displayName = s.displayName.ifBlank { null }
        mesh.anonymous = s.anonymous
        mesh.relayEnabled = s.relayForOthers
        mesh.status = s.status.ifBlank { null }
    }

    /** Called by MeshService. Order matters: subscribe to events before radios produce links. */
    @Synchronized
    fun startMesh() {
        if (meshStarted) return
        meshStarted = true
        applyProfile()
        repository.start()
        calls.start()
        mesh.start()
        transports.start()
        scope.launch { settings.settings.collect { applyProfile(); transports.applySettings() } }
    }

    @Synchronized
    fun stopMesh() {
        if (!meshStarted) return
        meshStarted = false
        transports.stop()
        mesh.stop()
    }
}
