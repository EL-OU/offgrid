package app.echostone.core.mesh

import app.echostone.core.crypto.Crypto
import app.echostone.core.crypto.LocalIdentity
import app.echostone.core.crypto.NodeId
import app.echostone.core.crypto.PublicIdentity
import app.echostone.core.protocol.Announce
import app.echostone.core.protocol.Capabilities
import app.echostone.core.protocol.Content
import app.echostone.core.protocol.DirectEnvelope
import app.echostone.core.protocol.LinkFrame
import app.echostone.core.protocol.Packet
import app.echostone.core.protocol.PacketFlags
import app.echostone.core.protocol.PacketType
import app.echostone.core.protocol.PacketValidator
import app.echostone.core.protocol.SosPayload
import app.echostone.core.protocol.Validation
import app.echostone.core.util.MalformedDataException
import app.echostone.core.util.toHex
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import app.echostone.core.protocol.CallSignal
import app.echostone.core.protocol.MediaFrame
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong

/**
 * The mesh router. One instance per device.
 *
 * Routing strategy: epidemic store-and-forward with signed ACK "vaccines".
 *  - every valid, unseen packet is stored and offered to every neighbour that lacks it;
 *  - on a new link both sides exchange inventories and request what they miss;
 *  - an ACK from the recipient removes stored copies along the way;
 *  - TTL bounds the radius, signed expiry bounds the lifetime.
 */
class MeshNode(
    val identity: LocalIdentity,
    private val store: PacketStore,
    private val directory: IdentityDirectory,
    private val scope: CoroutineScope,
    val config: MeshConfig = MeshConfig(),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    val nodeId: NodeId get() = identity.nodeId

    @Volatile var displayName: String? = null
    @Volatile var anonymous: Boolean = false
    /** Short mood shown to people nearby ("At camp", "In a meeting"). */
    @Volatile var status: String? = null
    @Volatile var capabilities: Int = Capabilities.RELAY
    /** When false this device does not carry other people's traffic (SOS is always relayed). */
    @Volatile var relayEnabled: Boolean = true

    /** Decides whether to accept an authenticated neighbour (e.g. ask the user). */
    @Volatile var connectionGate: suspend (PublicIdentity, TransportKind) -> Boolean = { _, _ -> true }

    /** Returns the key for a group this device belongs to, or null. */
    @Volatile var groupKeyProvider: suspend (NodeId) -> ByteArray? = { null }

    private val _events = MutableSharedFlow<MeshEvent>(extraBufferCapacity = 4096)
    val events: SharedFlow<MeshEvent> = _events.asSharedFlow()

    private val _media = MutableSharedFlow<IncomingMedia>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    /** Live call media from neighbours. Lossy by design: slow consumers lose old frames, never block the mesh. */
    val media: SharedFlow<IncomingMedia> = _media.asSharedFlow()

    private val _neighbors = MutableStateFlow<List<NeighborInfo>>(emptyList())
    val neighbors: StateFlow<List<NeighborInfo>> = _neighbors.asStateFlow()

    private val _topology = MutableStateFlow(TopologySnapshot.empty(identity.nodeId))
    val topology: StateFlow<TopologySnapshot> = _topology.asStateFlow()

    private val peers = CopyOnWriteArrayList<Peer>()
    private val remote = ConcurrentHashMap<NodeId, KnownNode>()
    private val firstSent: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val announceRequests = Channel<Unit>(Channel.CONFLATED)
    private var loops: Job? = null

    private val cReceived = AtomicLong(); private val cRelayed = AtomicLong(); private val cRejected = AtomicLong()
    private val cDuplicates = AtomicLong(); private val cFrames = AtomicLong()
    private val cBytesOut = AtomicLong(); private val cBytesIn = AtomicLong()

    // ------------------------------------------------------------------ lifecycle

    fun start() {
        if (loops != null) return
        loops = scope.launch {
            launch { announceLoop() }
            launch { maintenanceLoop() }
        }
    }

    fun stop() {
        loops?.cancel(); loops = null
        peers.forEach { it.close() }
    }

    /** Hands a freshly opened radio connection to the router. Returns the job serving it. */
    fun attach(link: FrameLink): Job = scope.launch {
        var peer: Peer? = null
        try {
            val channel = SecureSession.establish(link, identity, config.handshakeTimeoutMs)
            val pid = channel.peer.nodeId
            link.onAuthenticated(pid)
            val known = directory.get(pid)
            if (known?.blocked == true) throw HandshakeException("peer is blocked")
            val accepted = withTimeoutOrNull(config.gateTimeoutMs) { connectionGate(channel.peer, link.transport) } ?: false
            if (!accepted) {
                runCatching { channel.send(LinkFrame.Bye.encode()) }
                throw HandshakeException("connection rejected")
            }
            directory.upsert(
                KnownNode(channel.peer, known?.displayName, clock(), known?.neighbors ?: emptyList(), 1, known?.blocked ?: false),
            )
            peers.firstOrNull { it.nodeId == pid && it.transport == link.transport }?.let { existing ->
                // Two links over the same radio (both sides dialled). Keep the one dialled by the lower id,
                // a rule both sides evaluate identically.
                if (link.outbound == (nodeId < pid)) existing.close() else throw HandshakeException("duplicate link")
            }
            val p = Peer(channel)
            peer = p
            peers += p
            refreshNeighbors()
            _events.emit(MeshEvent.PeerConnected(neighborInfo(listOf(p))))
            announceRequests.trySend(Unit)
            coroutineScope {
                launch { writerLoop(p) }
                launch { mediaLoop(p) }
                launch { pingLoop(p) }
                launch { syncLoop(p) }
                readerLoop(p)
                coroutineContext.cancelChildren()
            }
        } catch (e: TimeoutCancellationException) {
            _events.tryEmit(MeshEvent.LinkFailed(link.description, "timeout"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _events.tryEmit(MeshEvent.LinkFailed(link.description, e.message ?: e.javaClass.simpleName))
        } finally {
            link.close()
            peer?.let {
                peers -= it
                refreshNeighbors()
                _events.tryEmit(MeshEvent.PeerDisconnected(it.nodeId, it.transport))
                announceRequests.trySend(Unit)
            }
        }
    }

    fun isConnectedTo(id: NodeId): Boolean = peers.any { it.nodeId == id }
    fun connectedTransports(id: NodeId): Set<TransportKind> = peers.filter { it.nodeId == id }.map { it.transport }.toSet()

    fun stats(): MeshStats = MeshStats(
        cReceived.get(), cRelayed.get(), cRejected.get(), cDuplicates.get(), cFrames.get(), cBytesOut.get(), cBytesIn.get(),
        storedPackets = -1, storedBytes = -1,
    )

    suspend fun statsWithStore(): MeshStats = stats().copy(storedBytes = store.storedBytes(), storedPackets = store.inventory(100_000).size)

    // ------------------------------------------------------------------ public sending API

    /** Sends end-to-end encrypted [content] to [to]. Returns the packet id (hex). */
    suspend fun sendDirect(to: PublicIdentity, content: Content, lifetimeMs: Long? = null): String {
        require(to.nodeId != nodeId) { "cannot message self" }
        val now = clock()
        val id = Packet.newId()
        val chunk = content is Content.FileChunk
        val envelope = DirectEnvelope(identity.public, content.encode()).encode()
        val sealed = Crypto.seal(to.dhPub, envelope, Packet.payloadAad(id, identity.public.signPub, to.nodeId))
        val packet = Packet.create(
            identity, PacketType.DIRECT, to.nodeId, sealed,
            ttl = if (chunk) config.fileTtl else config.directTtl,
            lifetimeMs = lifetimeMs ?: if (chunk) config.fileLifetimeMs else config.directLifetimeMs,
            now = now, flags = if (chunk) PacketFlags.FILE_CHUNK else 0, id = id,
        )
        originate(packet)
        return packet.idHex
    }

    suspend fun sendGroup(groupId: NodeId, groupKey: ByteArray, content: Content): String {
        val now = clock()
        val id = Packet.newId()
        val box = Crypto.secretBoxSeal(groupKey, content.encode(), Packet.payloadAad(id, identity.public.signPub, groupId))
        val packet = Packet.create(
            identity, PacketType.GROUP, groupId, box, config.groupTtl,
            if (content is Content.FileChunk) config.fileLifetimeMs else config.groupLifetimeMs, now,
            flags = if (content is Content.FileChunk) PacketFlags.FILE_CHUNK else 0, id = id,
        )
        originate(packet)
        return packet.idHex
    }

    suspend fun sendSos(sos: SosPayload): String {
        val packet = Packet.create(
            identity, PacketType.SOS, NodeId.BROADCAST, sos.encode(), config.sosTtl, config.sosLifetimeMs, clock(),
            flags = PacketFlags.PRIORITY,
        )
        originate(packet)
        return packet.idHex
    }

    suspend fun announce() {
        val neighborIds = if (anonymous) emptyList() else peers.map { it.nodeId }.distinct().take(Announce.MAX_NEIGHBORS)
        val ann = Announce(identity.public, if (anonymous) null else displayName?.take(Announce.MAX_NAME), neighborIds, capabilities,
            if (anonymous) null else status?.take(Announce.MAX_STATUS))
        val packet = Packet.create(
            identity, PacketType.ANNOUNCE, NodeId.BROADCAST, ann.encode(),
            ttl = if (anonymous) 1 else config.announceTtl, lifetimeMs = config.announceLifetimeMs, now = clock(),
        )
        originate(packet)
        updateTopology()
    }

    // ------------------------------------------------------------------ real-time calls (direct links only)

    private fun callLink(peer: NodeId): Peer? = bestLinkPerNode().firstOrNull { it.nodeId == peer }

    /** Transport a call with [peer] would use, or null if the peer is not directly linked. */
    fun callTransport(peer: NodeId): TransportKind? = callLink(peer)?.transport

    /** Sends call control to a direct neighbour. Returns false if not directly linked. */
    suspend fun sendCallSignal(peer: NodeId, signal: CallSignal): Boolean {
        val p = callLink(peer) ?: return false
        return runCatching { p.sendFrame(LinkFrame.Call(signal)) }.isSuccess
    }

    /**
     * Queues a media frame for a direct neighbour without blocking. If the link is slower than the
     * media rate, the oldest queued frames are dropped (live media must stay live).
     */
    fun sendMedia(peer: NodeId, frame: MediaFrame): Boolean {
        val p = callLink(peer) ?: return false
        p.lastMediaAt = clock()
        val q = if (frame.kind == app.echostone.core.protocol.MediaKind.AUDIO_PCM16) p.audioQueue else p.videoQueue
        return q.trySend(LinkFrame.Media(frame).encode()).isSuccess
    }

    // ------------------------------------------------------------------ packet processing

    private suspend fun originate(p: Packet) {
        store.markSeen(p.idHex, p.expiresAt + config.seenGraceMs)
        store.put(p, Origin.OWN)
        route(p, exclude = null)
    }

    /** Entry point for every packet received from a neighbour (or injected by tests). */
    internal suspend fun handleIncoming(p: Packet, from: Peer?) {
        val now = clock()
        val v = PacketValidator.validate(p, now)
        if (v is Validation.Rejected) { reject(p.idHex, v.reason); return }
        if (!store.markSeen(p.idHex, p.expiresAt + config.seenGraceMs)) { cDuplicates.incrementAndGet(); return }
        cReceived.incrementAndGet()

        when (p.type) {
            PacketType.ANNOUNCE -> if (!handleAnnounce(p)) return
            PacketType.DIRECT -> {
                if (p.dst == nodeId) { deliverDirect(p); return }
                if (store.isAcked(p.idHex)) return
            }
            PacketType.ACK -> { handleAck(p); if (p.dst == nodeId) return }
            PacketType.GROUP -> deliverGroup(p)
            PacketType.SOS -> deliverSos(p)
        }

        val mayRelay = relayEnabled || p.type == PacketType.SOS || p.type == PacketType.ANNOUNCE
        if (p.ttl > 1 && mayRelay) {
            val fwd = p.forwarded()
            store.put(fwd, Origin.RELAY)
            cRelayed.incrementAndGet()
            route(fwd, exclude = from?.nodeId)
            store.enforceQuota(config.maxStoreBytes)
        }
    }

    private suspend fun reject(id: String, reason: String) {
        cRejected.incrementAndGet()
        _events.emit(MeshEvent.PacketRejected(id, reason))
    }

    private suspend fun handleAnnounce(p: Packet): Boolean {
        val ann = try { Announce.decode(p.payload) } catch (e: MalformedDataException) { reject(p.idHex, "bad announce"); return false }
        if (!ann.identity.signPub.contentEquals(p.srcKey) || !ann.identity.isValid()) { reject(p.idHex, "announce identity mismatch"); return false }
        if (ann.identity.nodeId == nodeId) return false
        val old = directory.get(ann.identity.nodeId)
        val node = KnownNode(ann.identity, ann.displayName, clock(), ann.neighbors, p.hops + 1, old?.blocked ?: false, ann.status)
        directory.upsert(node)
        remote[node.nodeId] = node
        updateTopology()
        _events.emit(MeshEvent.AnnounceReceived(node))
        return true
    }

    private suspend fun deliverDirect(p: Packet) {
        val envelope = try {
            DirectEnvelope.decode(Crypto.open(identity.dhPriv, p.payload, p.payloadAad()))
        } catch (e: Exception) { reject(p.idHex, "cannot decrypt"); return }
        if (!envelope.sender.signPub.contentEquals(p.srcKey) || !envelope.sender.isValid()) { reject(p.idHex, "sender mismatch"); return }
        val content = try { Content.decode(envelope.content) } catch (e: MalformedDataException) { reject(p.idHex, "bad content"); return }
        val old = directory.get(p.src)
        if (old?.blocked == true) return
        directory.upsert(KnownNode(envelope.sender, old?.displayName, clock(), old?.neighbors ?: emptyList(), p.hops + 1))
        _events.emit(MeshEvent.DirectReceived(p.idHex, envelope.sender, content, p.createdAt, p.hops + 1))
        sendAck(p)
    }

    private suspend fun sendAck(original: Packet) {
        val now = clock()
        val lifetime = (original.expiresAt - now).coerceIn(60_000L, Packet.MAX_LIFETIME_MS)
        val ack = Packet.create(identity, PacketType.ACK, original.src, original.id, config.ackTtl, lifetime, now, PacketFlags.PRIORITY)
        originate(ack)
    }

    private suspend fun handleAck(ack: Packet) {
        val ackedId = ack.payload.toHex()
        val original = store.get(ackedId)
        if (original != null && original.dst == ack.src) {
            store.delete(ackedId)
            store.markAcked(ackedId, original.expiresAt + config.seenGraceMs)
        }
        if (ack.dst == nodeId) {
            // If our original is gone (e.g. after reinstall) the app re-checks recipient == by.
            if (original == null || original.dst == ack.src) _events.emit(MeshEvent.Delivered(ackedId, ack.src))
        }
    }

    private suspend fun deliverGroup(p: Packet) {
        val key = groupKeyProvider(p.dst) ?: return
        val content = try {
            Content.decode(Crypto.secretBoxOpen(key, p.payload, p.payloadAad()))
        } catch (e: Exception) { reject(p.idHex, "cannot decrypt group packet"); return }
        if (directory.get(p.src)?.blocked == true) return
        _events.emit(MeshEvent.GroupReceived(p.idHex, p.dst, p.src, content, p.createdAt, p.hops + 1))
    }

    private suspend fun deliverSos(p: Packet) {
        val sos = try { SosPayload.decode(p.payload) } catch (e: MalformedDataException) { reject(p.idHex, "bad sos"); return }
        _events.emit(MeshEvent.SosReceived(p.idHex, p.src, sos, p.createdAt, p.hops + 1))
    }

    /** Queues [p] (already in the store) to the neighbours that should receive it. */
    private fun route(p: Packet, exclude: NodeId?) {
        val best = bestLinkPerNode()
        val unicast = p.type == PacketType.DIRECT || p.type == PacketType.ACK
        val direct = if (unicast) best.firstOrNull { it.nodeId == p.dst } else null
        val targets = if (direct != null) listOf(direct) else best.filter { it.nodeId != exclude && it.nodeId != p.src }
        val high = isHighPriority(p)
        targets.forEach { it.enqueue(p.idHex, high) }
    }

    private fun isHighPriority(p: Packet) = p.isPriority || !p.isFileChunk

    private fun bestLinkPerNode(): List<Peer> =
        peers.groupBy { it.nodeId }.values.map { links -> links.maxBy { it.transport.speedRank } }

    // ------------------------------------------------------------------ per-link loops

    private suspend fun readerLoop(peer: Peer) {
        while (scope.isActive) {
            val raw = peer.channel.receive()
            cBytesIn.addAndGet(raw.size.toLong())
            peer.lastRx = clock()
            val frame = try { LinkFrame.decode(raw) } catch (e: MalformedDataException) { cRejected.incrementAndGet(); continue }
            when (frame) {
                is LinkFrame.Pkt -> { peer.markKnown(frame.packet.idHex); handleIncoming(frame.packet, peer) }
                is LinkFrame.Inventory -> {
                    frame.ids.forEach { peer.markKnown(it) }
                    val wanted = frame.ids.filter { !store.isSeen(it) }
                    wanted.chunked(LinkFrame.MAX_IDS).forEach { peer.sendFrame(LinkFrame.Request(it)) }
                }
                is LinkFrame.Request -> frame.ids.forEach { id ->
                    val p = store.get(id) ?: return@forEach
                    peer.forget(id)
                    peer.enqueue(id, isHighPriority(p))
                }
                is LinkFrame.Ping -> peer.sendFrame(LinkFrame.Pong(frame.nonce))
                is LinkFrame.Pong -> { peer.rttMs = (clock() - frame.nonce).coerceAtLeast(0); refreshNeighbors() }
                LinkFrame.Bye -> return
                is LinkFrame.Call -> _events.emit(MeshEvent.CallSignalReceived(peer.nodeId, peer.identity, frame.signal))
                is LinkFrame.Media -> _media.tryEmit(IncomingMedia(peer.nodeId, frame.media))
            }
        }
    }

    private suspend fun writerLoop(peer: Peer) {
        while (scope.isActive) {
            val next = peer.poll()
            if (next == null) { peer.signal.receive(); continue }
            val (id, high) = next
            // A live call shares this link: let bulk transfers (file chunks) wait so audio/video stays smooth.
            while (!high && clock() - peer.lastMediaAt < 1_000) delay(50)
            if (peer.knows(id)) continue
            val p = store.get(id) ?: continue
            if (p.expiresAt <= clock()) continue
            peer.markKnown(id)
            peer.sendFrame(LinkFrame.Pkt(p))
            if (p.src == nodeId && p.type != PacketType.ACK && p.type != PacketType.ANNOUNCE && firstSent.add(id)) {
                _events.emit(MeshEvent.Sent(id, peer.nodeId))
            }
        }
    }

    private suspend fun mediaLoop(peer: Peer) {
        while (scope.isActive) {
            // audio first: a late video frame is fine, a late audio frame is a glitch
            val bytes = peer.audioQueue.tryReceive().getOrNull() ?: peer.videoQueue.tryReceive().getOrNull()
            if (bytes == null) {
                kotlinx.coroutines.selects.select<Unit> {
                    peer.audioQueue.onReceive { peer.sendRaw(it) }
                    peer.videoQueue.onReceive { peer.sendRaw(it) }
                }
                continue
            }
            peer.sendRaw(bytes)
        }
    }

    private suspend fun syncLoop(peer: Peer) {
        // Initial full inventory, then periodic incremental inventories (covers anything missed).
        while (scope.isActive) {
            val ids = store.inventory(config.inventoryLimit).filter { !peer.knows(it) }
            ids.chunked(LinkFrame.MAX_IDS).forEach { peer.sendFrame(LinkFrame.Inventory(it)) }
            delay(config.syncIntervalMs)
        }
    }

    private suspend fun pingLoop(peer: Peer) {
        while (scope.isActive) {
            peer.sendFrame(LinkFrame.Ping(clock()))
            delay(config.pingIntervalMs)
            if (clock() - peer.lastRx > config.idleTimeoutMs) {
                peer.close()
                return
            }
        }
    }

    // ------------------------------------------------------------------ periodic maintenance

    private suspend fun announceLoop() {
        delay(250)
        while (scope.isActive) {
            runCatching { announce() }
            withTimeoutOrNull(config.announceIntervalMs) { announceRequests.receive() }
            delay(1_500) // debounce bursts of neighbour changes
        }
    }

    private suspend fun maintenanceLoop() {
        while (scope.isActive) {
            delay(config.purgeIntervalMs)
            runCatching {
                store.purgeExpired(clock()).forEach { _events.emit(MeshEvent.Expired(it)) }
                store.enforceQuota(config.maxStoreBytes)
                val cutoff = clock() - config.topologyMaxAgeMs
                remote.entries.removeIf { it.value.lastSeen < cutoff }
                updateTopology()
            }
        }
    }

    // ------------------------------------------------------------------ state publication

    private fun neighborInfo(links: List<Peer>): NeighborInfo {
        val first = links.first()
        return NeighborInfo(
            first.nodeId, first.identity, remote[first.nodeId]?.displayName ?: first.cachedName,
            links.map { it.transport }.toSet(), links.mapNotNull { it.rttMs }.minOrNull(),
            links.mapNotNull { it.channel.link.rssi }.maxOrNull(), links.minOf { it.connectedAt },
            remote[first.nodeId]?.status,
        )
    }

    private fun refreshNeighbors() {
        _neighbors.value = peers.groupBy { it.nodeId }.values.map { neighborInfo(it) }.sortedBy { it.connectedAt }
        updateTopology()
    }

    private fun updateTopology() {
        val neighborIds = peers.map { it.nodeId }.toSet()
        val nodes = LinkedHashMap<NodeId, TopologyNode>()
        val edges = HashSet<Pair<NodeId, NodeId>>()
        fun edge(a: NodeId, b: NodeId) { if (a != b) edges += if (a < b) a to b else b to a }
        for (n in neighborIds) {
            nodes[n] = TopologyNode(n, remote[n]?.displayName ?: peers.firstOrNull { it.nodeId == n }?.cachedName, 1, clock(), true)
            edge(nodeId, n)
        }
        for ((id, k) in remote) {
            if (id !in nodes) nodes[id] = TopologyNode(id, k.displayName, k.hops, k.lastSeen, false, k.status)
            else nodes[id] = nodes[id]!!.copy(status = k.status)
            k.neighbors.forEach { edge(id, it) }
        }
        _topology.value = TopologySnapshot(nodeId, nodes.values.toList(), edges)
    }

    // ------------------------------------------------------------------ peer state

    internal inner class Peer(val channel: SecureChannel) {
        val identity: PublicIdentity get() = channel.peer
        val nodeId: NodeId = channel.peer.nodeId
        val transport: TransportKind = channel.link.transport
        val connectedAt: Long = clock()
        @Volatile var rttMs: Long? = null
        @Volatile var lastRx: Long = clock()
        @Volatile var cachedName: String? = null
        val signal = Channel<Unit>(Channel.CONFLATED)
        @Volatile var lastMediaAt: Long = 0
        val audioQueue = Channel<ByteArray>(12, BufferOverflow.DROP_OLDEST)
        val videoQueue = Channel<ByteArray>(2, BufferOverflow.DROP_OLDEST)

        private val lock = Any()
        private val high = LinkedHashSet<String>()
        private val low = LinkedHashSet<String>()
        private val known = object : LinkedHashMap<String, Boolean>(1024, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?) = size > 50_000
        }

        fun knows(id: String) = synchronized(lock) { known.containsKey(id) }
        fun markKnown(id: String) { synchronized(lock) { known[id] = true; high.remove(id); low.remove(id) } }
        fun forget(id: String) { synchronized(lock) { known.remove(id) } }

        fun enqueue(id: String, highPriority: Boolean) {
            synchronized(lock) {
                if (known.containsKey(id)) return
                if (highPriority) high.add(id) else low.add(id)
            }
            signal.trySend(Unit)
        }

        /** Next packet id to send and whether it is high priority. */
        fun poll(): Pair<String, Boolean>? = synchronized(lock) {
            val isHigh = high.isNotEmpty()
            val it = if (isHigh) high.iterator() else if (low.isNotEmpty()) low.iterator() else return null
            val id = it.next(); it.remove(); id to isHigh
        }

        suspend fun sendFrame(f: LinkFrame) {
            val bytes = f.encode()
            channel.send(bytes)
            cFrames.incrementAndGet(); cBytesOut.addAndGet(bytes.size.toLong())
        }

        suspend fun sendRaw(bytes: ByteArray) {
            channel.send(bytes)
            cFrames.incrementAndGet(); cBytesOut.addAndGet(bytes.size.toLong())
        }

        fun close() = channel.link.close()
    }

    init {
        scope.launch {
            // keep neighbour names fresh from the directory
            events.collect { e ->
                if (e is MeshEvent.AnnounceReceived) {
                    peers.filter { it.nodeId == e.node.nodeId }.forEach { it.cachedName = e.node.displayName }
                    refreshNeighbors()
                }
            }
        }
    }
}
