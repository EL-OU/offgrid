package app.offgrid

import android.app.Application
import app.offgrid.core.crypto.LocalIdentity
import app.offgrid.core.crypto.PublicIdentity
import app.offgrid.core.mesh.MeshNode
import app.offgrid.core.mesh.TransportKind
import app.offgrid.data.ChatRepository
import app.offgrid.data.RoomIdentityDirectory
import app.offgrid.data.RoomPacketStore
import app.offgrid.data.SettingsStore
import app.offgrid.data.db.OffgridDatabase
import app.offgrid.security.KeyVault
import app.offgrid.service.Notifier
import app.offgrid.transport.TransportManager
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
    val db: OffgridDatabase by lazy { OffgridDatabase.open(app, vault.databasePassphrase()) }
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
    val transports: TransportManager by lazy { TransportManager(app, mesh, settings, scope) }

    @Volatile var meshStarted = false
        private set

    fun applyProfile() {
        val s = settings.current
        mesh.displayName = s.displayName.ifBlank { null }
        mesh.anonymous = s.anonymous
        mesh.relayEnabled = s.relayForOthers
    }

    /** Called by MeshService. Order matters: subscribe to events before radios produce links. */
    @Synchronized
    fun startMesh() {
        if (meshStarted) return
        meshStarted = true
        applyProfile()
        repository.start()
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
