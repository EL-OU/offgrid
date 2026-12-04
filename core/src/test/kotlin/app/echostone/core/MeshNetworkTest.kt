package app.echostone.core

import app.echostone.core.crypto.Crypto
import app.echostone.core.crypto.NodeId
import app.echostone.core.files.ChunkAssembler
import app.echostone.core.files.FileChunker
import app.echostone.core.mesh.MeshEvent
import app.echostone.core.protocol.Content
import app.echostone.core.protocol.FileKind
import app.echostone.core.protocol.PacketType
import app.echostone.core.protocol.SosPayload
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

class MeshNetworkTest {

    private fun texts(d: SimDevice) = d.eventsOf<MeshEvent.DirectReceived>().mapNotNull { (it.content as? Content.Text)?.text }

    @Test fun twoDevicesCommunicateDirectly() = runBlocking {
        SimNetwork().use { net ->
            val a = net.device("A"); val b = net.device("B")
            net.connect(a, b); waitConnected(a, b)
            val id = a.node.sendDirect(b.identity.public, Content.Text("hello B"))
            waitUntil(what = "B receives") { texts(b) == listOf("hello B") }
            waitUntil(what = "A gets ACK") { a.eventsOf<MeshEvent.Delivered>().any { it.packetId == id } }
            assertTrue(a.eventsOf<MeshEvent.Sent>().any { it.packetId == id })
            val rx = b.eventsOf<MeshEvent.DirectReceived>().single()
            assertEquals(a.identity.public, rx.sender); assertEquals(1, rx.hops)
            // reply works because the sender's keys travel inside the sealed envelope
            b.node.sendDirect(rx.sender, Content.Text("hi A"))
            waitUntil(what = "A receives reply") { texts(a) == listOf("hi A") }
        }
    }

    @Test fun multiHopChainAtoD_relaysCannotRead() = runBlocking {
        SimNetwork().use { net ->
            val a = net.device("A"); val b = net.device("B"); val c = net.device("C"); val d = net.device("D")
            net.connect(a, b); net.connect(b, c); net.connect(c, d)
            waitConnected(a, b); waitConnected(b, c); waitConnected(c, d)
            val secret = "meet at the north gate at 6"
            val id = a.node.sendDirect(d.identity.public, Content.Text(secret))
            waitUntil(what = "D receives through B and C") { texts(d) == listOf(secret) }
            assertEquals(3, d.eventsOf<MeshEvent.DirectReceived>().single().hops)
            waitUntil(what = "ACK returns to A") { a.eventsOf<MeshEvent.Delivered>().any { it.packetId == id && it.by == d.identity.nodeId } }
            // relays never decrypted anything and never surfaced the message
            assertTrue(texts(b).isEmpty() && texts(c).isEmpty())
            // and the ack "vaccine" removed relay copies
            waitUntil(what = "relays purge delivered copy") { b.store.get(id) == null && c.store.get(id) == null }
        }
    }

    @Test fun relayStoredCopyIsCiphertextOnly() = runBlocking {
        SimNetwork().use { net ->
            val a = net.device("A"); val b = net.device("B"); val d = net.device("D") // D offline
            net.connect(a, b); waitConnected(a, b)
            val secret = "PLAINTEXT-MARKER-12345"
            val id = a.node.sendDirect(d.identity.public, Content.Text(secret))
            waitUntil(what = "B stores for forwarding") { b.store.get(id) != null }
            val held = b.store.get(id)!!
            assertFalse(String(held.payload, Charsets.ISO_8859_1).contains(secret))
            assertThrows<Exception> { Crypto.open(b.identity.dhPriv, held.payload, held.payloadAad()) }
        }
    }

    @Test fun storeAndForward_offlineRecipientGetsMessageWhenReachable() = runBlocking {
        SimNetwork().use { net ->
            val a = net.device("A"); val b = net.device("B"); val d = net.device("D")
            val ab = net.connect(a, b); waitConnected(a, b)
            val id = a.node.sendDirect(d.identity.public, Content.Text("for when you're back"))
            waitUntil(what = "B carries message") { b.store.get(id) != null }
            ab.cut()                                    // A leaves; B walks over to D (data mule)
            waitUntil(what = "A-B disconnected") { !a.node.isConnectedTo(b.identity.nodeId) }
            net.connect(b, d); waitConnected(b, d)
            waitUntil(what = "D receives after reconnection") { texts(d) == listOf("for when you're back") }
            assertTrue(a.eventsOf<MeshEvent.Delivered>().isEmpty())
            net.connect(a, b); waitConnected(a, b)    // B meets A again and hands back the ACK
            waitUntil(what = "A learns delivery") { a.eventsOf<MeshEvent.Delivered>().any { it.packetId == id } }
        }
    }

    @Test fun duplicatePreventionInARing() = runBlocking {
        SimNetwork().use { net ->
            val a = net.device("A"); val b = net.device("B"); val c = net.device("C")
            net.connect(a, b); net.connect(b, c); net.connect(c, a)
            waitConnected(a, b); waitConnected(b, c); waitConnected(c, a)
            a.node.sendSos(SosPayload("SOS test", "A", null, null, null, null))
            waitUntil(what = "SOS reaches B and C") { b.eventsOf<MeshEvent.SosReceived>().isNotEmpty() && c.eventsOf<MeshEvent.SosReceived>().isNotEmpty() }
            delay(1_500) // let inventories/sync rounds run
            assertEquals(1, b.eventsOf<MeshEvent.SosReceived>().size)
            assertEquals(1, c.eventsOf<MeshEvent.SosReceived>().size)
            assertTrue(a.eventsOf<MeshEvent.SosReceived>().isEmpty())
        }
    }

    @Test fun ttlLimitsPropagationRadius() = runBlocking {
        SimNetwork().use { net ->
            val n0 = net.device("N0", FAST.copy(sosTtl = 2))
            val n = listOf(n0) + (1..4).map { net.device("N$it") }
            for (i in 0 until 4) net.connect(n[i], n[i + 1])
            for (i in 0 until 4) waitConnected(n[i], n[i + 1])
            n0.node.sendSos(SosPayload("short range", null, null, null, null, null))
            waitUntil(what = "N2 receives") { n[2].eventsOf<MeshEvent.SosReceived>().isNotEmpty() }
            delay(1_500)
            assertEquals(1, n[1].eventsOf<MeshEvent.SosReceived>().size)
            assertTrue("N3 must not receive (ttl exhausted)", n[3].eventsOf<MeshEvent.SosReceived>().isEmpty())
            assertTrue(n[4].eventsOf<MeshEvent.SosReceived>().isEmpty())
        }
    }

    @Test fun messageExpiresWhenNeverDelivered() = runBlocking {
        SimNetwork().use { net ->
            val a = net.device("A"); val nobody = net.device("Z")
            val id = a.node.sendDirect(nobody.identity.public, Content.Text("too late"), lifetimeMs = 500)
            waitUntil(what = "expiry event") { a.eventsOf<MeshEvent.Expired>().any { it.packetId == id } }
            assertEquals(null, a.store.get(id))
        }
    }

    @Test fun replayViaInjectionIsDropped() = runBlocking {
        SimNetwork().use { net ->
            val a = net.device("A"); val b = net.device("B")
            // build the packet on A without a link, capture it, then inject twice into B
            val id = a.node.sendDirect(b.identity.public, Content.Text("once only"))
            val captured = a.store.get(id)!!
            b.node.handleIncoming(captured, null)
            b.node.handleIncoming(captured, null)
            b.node.handleIncoming(captured.forwarded(), null) // same id, bumped hops
            waitUntil(what = "delivered") { texts(b).isNotEmpty() }
            delay(200)
            assertEquals(listOf("once only"), texts(b))
            assertTrue(b.node.stats().duplicatesDropped >= 2)
        }
    }

    @Test fun tamperedPacketIsRejectedByRelay() = runBlocking {
        SimNetwork().use { net ->
            val a = net.device("A"); val b = net.device("B")
            val id = a.node.sendDirect(b.identity.public, Content.Text("original"))
            val p = a.store.get(id)!!
            val evil = app.echostone.core.protocol.Packet(p.type, p.flags, p.ttl, p.hops, p.id, p.srcKey, p.dst,
                p.createdAt, p.expiresAt, p.payload.copyOf().also { it[40] = (it[40].toInt() xor 0xFF).toByte() }, p.signature)
            b.node.handleIncoming(evil, null)
            waitUntil(what = "rejection") { b.eventsOf<MeshEvent.PacketRejected>().any { it.reason == "bad signature" } }
            assertTrue(texts(b).isEmpty())
        }
    }

    @Test fun fileTransferResumesAfterDisconnection() = runBlocking {
        SimNetwork().use { net ->
            val a = net.device("A"); val b = net.device("B")
            val src = File.createTempFile("es-src", ".bin").apply { writeBytes(Random(7).nextBytes(FileChunker.CHUNK_SIZE * 40 + 1234)); deleteOnExit() }
            val dst = File.createTempFile("es-dst", ".bin").apply { delete(); deleteOnExit() }
            val offer = FileChunker.createOffer(src, "video.mp4", "video/mp4", FileKind.VIDEO)
            assertEquals(41, offer.chunkCount)
            var assembler: ChunkAssembler? = null
            net.scope.launch {
                b.node.events.collect { e ->
                    if (e is MeshEvent.DirectReceived) when (val c = e.content) {
                        is Content.FileOffer -> assembler = ChunkAssembler(dst, c)
                        is Content.FileChunk -> assembler?.accept(c)
                        else -> {}
                    }
                }
            }
            val link = net.connect(a, b); waitConnected(a, b)
            a.node.sendDirect(b.identity.public, offer)
            waitUntil(what = "offer arrives") { assembler != null }
            for (i in 0 until offer.chunkCount) a.node.sendDirect(b.identity.public, FileChunker.readChunk(src, offer, i))
            waitUntil(what = "some chunks") { (assembler?.receivedCount ?: 0) >= 5 }
            link.cut()                                       // connection drops mid-transfer
            waitUntil(what = "disconnect") { !a.node.isConnectedTo(b.identity.nodeId) }
            val before = assembler!!.receivedCount
            assertTrue("transfer must be incomplete at disconnection (had $before)", before < offer.chunkCount)
            delay(300)
            net.connect(a, b); waitConnected(a, b)          // reconnect: only missing chunks flow
            waitUntil(20_000, "transfer completes") { assembler!!.isComplete }
            assertTrue("sha-256 must match", assembler!!.verify())
            assertTrue(src.readBytes().contentEquals(dst.readBytes()))
        }
    }

    @Test fun congestion_manyMessagesAllDeliveredExactlyOnce() = runBlocking {
        SimNetwork().use { net ->
            val a = net.device("A"); val b = net.device("B"); val c = net.device("C")
            net.connect(a, b); net.connect(b, c); waitConnected(a, b); waitConnected(b, c)
            val ids = (1..300).map { a.node.sendDirect(c.identity.public, Content.Text("m$it")) }
            waitUntil(30_000, "all 300 delivered") { texts(c).size >= 300 }
            delay(500)
            assertEquals((1..300).map { "m$it" }.toSet(), texts(c).toSet())
            assertEquals(300, texts(c).size)
            waitUntil(30_000, "all acks") { a.eventsOf<MeshEvent.Delivered>().map { it.packetId }.toSet().containsAll(ids) }
        }
    }

    @Test fun sosOvertakesBulkFileTraffic() = runBlocking {
        SimNetwork().use { net ->
            val a = net.device("A"); val b = net.device("B")
            // 150 chunks (3.6 MB) queued while offline, then the link comes up and an SOS is raised
            repeat(150) { a.node.sendDirect(b.identity.public, Content.FileChunk("bulk", it, Random.nextBytes(FileChunker.CHUNK_SIZE))) }
            net.connect(a, b); waitConnected(a, b)
            a.node.sendSos(SosPayload("fire on 3rd floor", "A", null, null, null, null))
            waitUntil(what = "SOS arrives") { b.eventsOf<MeshEvent.SosReceived>().isNotEmpty() }
            val chunksBeforeSos = synchronized(b.events) {
                b.events.takeWhile { it !is MeshEvent.SosReceived }.count { it is MeshEvent.DirectReceived }
            }
            assertTrue("SOS should overtake bulk traffic (waited behind $chunksBeforeSos chunks)", chunksBeforeSos < 20)
            waitUntil(60_000, "bulk finishes") { b.eventsOf<MeshEvent.DirectReceived>().size == 150 }
        }
    }

    @Test fun groupMessagesReadableOnlyByMembers() = runBlocking {
        SimNetwork().use { net ->
            val a = net.device("A"); val b = net.device("B"); val c = net.device("C"); val d = net.device("D")
            net.connect(a, b); net.connect(b, c); net.connect(c, d)
            waitConnected(a, b); waitConnected(b, c); waitConnected(c, d)
            val groupId = NodeId.of(Crypto.random(16)); val key = Crypto.random(32)
            a.node.groupKeyProvider = { if (it == groupId) key else null }
            // A invites B and D (C is a non-member relay in the middle)
            for (dev in listOf(b, d)) {
                dev.node.groupKeyProvider = { gid ->
                    dev.eventsOf<MeshEvent.DirectReceived>().map { it.content }.filterIsInstance<Content.GroupInvite>()
                        .firstOrNull { it.groupId == gid }?.key
                }
                a.node.sendDirect(dev.identity.public, Content.GroupInvite(groupId, "Family", key, listOf(a.identity.public, b.identity.public, d.identity.public)))
            }
            waitUntil(what = "invites") { listOf(b, d).all { dev -> dev.eventsOf<MeshEvent.DirectReceived>().any { it.content is Content.GroupInvite } } }
            a.node.sendGroup(groupId, key, Content.Text("everyone safe?"))
            waitUntil(what = "B and D read group msg") {
                listOf(b, d).all { dev -> dev.eventsOf<MeshEvent.GroupReceived>().any { (it.content as? Content.Text)?.text == "everyone safe?" } }
            }
            assertTrue("non-member relay must not read", c.eventsOf<MeshEvent.GroupReceived>().isEmpty())
            assertEquals(a.identity.nodeId, d.eventsOf<MeshEvent.GroupReceived>().single().sender)
        }
    }

    @Test fun announcesBuildTopologyAndNames() = runBlocking {
        SimNetwork().use { net ->
            val a = net.device("Amina"); val b = net.device("Badr"); val c = net.device("Chafik")
            net.connect(a, b); net.connect(b, c); waitConnected(a, b); waitConnected(b, c)
            waitUntil(what = "A learns C via B's announce relay") {
                a.node.topology.value.nodes.any { it.id == c.identity.nodeId && it.name == "Chafik" && !it.isNeighbor }
            }
            val topo = a.node.topology.value
            val bc = if (b.identity.nodeId < c.identity.nodeId) b.identity.nodeId to c.identity.nodeId else c.identity.nodeId to b.identity.nodeId
            assertTrue(bc in topo.edges)
            waitUntil(what = "neighbour name") { a.node.neighbors.value.singleOrNull()?.displayName == "Badr" }
            waitUntil(what = "RTT measured") { a.node.neighbors.value.single().rttMs != null }
        }
    }

    @Test fun anonymousModeHidesNameAndStaysOneHop() = runBlocking {
        SimNetwork().use { net ->
            val a = net.device("A"); val b = net.device("B"); val c = net.device("Secret")
            c.node.anonymous = true
            net.connect(a, b); net.connect(b, c); waitConnected(a, b); waitConnected(b, c)
            waitUntil(what = "B hears C's announce") { b.eventsOf<MeshEvent.AnnounceReceived>().any { it.node.nodeId == c.identity.nodeId } }
            assertTrue(b.eventsOf<MeshEvent.AnnounceReceived>().filter { it.node.nodeId == c.identity.nodeId }.all { it.node.displayName == null })
            delay(2_500)
            assertTrue(a.eventsOf<MeshEvent.AnnounceReceived>().none { it.node.nodeId == c.identity.nodeId })
        }
    }

    @Test fun rejectedConnectionIsNotUsed() = runBlocking {
        SimNetwork().use { net ->
            val a = net.device("A"); val b = net.device("B")
            b.node.connectionGate = { _, _ -> false } // user tapped "Reject"
            net.connect(a, b)
            waitUntil(what = "link failure reported") { b.eventsOf<MeshEvent.LinkFailed>().isNotEmpty() }
            delay(300)
            assertFalse(b.node.isConnectedTo(a.identity.nodeId))
            assertFalse(a.node.isConnectedTo(b.identity.nodeId))
        }
    }

    @Test fun duplicateLinksCollapseToOne() = runBlocking {
        SimNetwork().use { net ->
            val a = net.device("A"); val b = net.device("B")
            net.connect(a, b); net.connect(b, a) // both phones dialled each other at once
            waitConnected(a, b)
            delay(1_000)
            assertEquals(1, a.node.neighbors.value.size)
            a.node.sendDirect(b.identity.public, Content.Text("still works"))
            waitUntil(what = "delivery over surviving link") { texts(b) == listOf("still works") }
        }
    }

    @Test fun relayDisabledDoesNotCarryTrafficButStillRelaysSos() = runBlocking {
        SimNetwork().use { net ->
            val a = net.device("A"); val b = net.device("B"); val c = net.device("C")
            b.node.relayEnabled = false
            net.connect(a, b); net.connect(b, c); waitConnected(a, b); waitConnected(b, c)
            a.node.sendDirect(c.identity.public, Content.Text("via b?"))
            a.node.sendSos(SosPayload("help", null, null, null, null, null))
            waitUntil(what = "SOS crosses B") { c.eventsOf<MeshEvent.SosReceived>().isNotEmpty() }
            delay(1_500)
            assertTrue(texts(c).isEmpty())
        }
    }
}
