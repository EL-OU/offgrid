package app.echostone.core

import app.echostone.core.crypto.Crypto
import app.echostone.core.mesh.MeshEvent
import app.echostone.core.protocol.CallSignal
import app.echostone.core.protocol.CallSignalType
import app.echostone.core.protocol.Campfire
import app.echostone.core.protocol.Content
import app.echostone.core.protocol.LinkFrame
import app.echostone.core.protocol.MediaFrame
import app.echostone.core.protocol.MediaKind
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections
import kotlin.random.Random

class CallsAndFunTest {

    @Test fun callSignalingBetweenDirectNeighbours() = runBlocking {
        SimNetwork().use { net ->
            val a = net.device("A"); val b = net.device("B")
            net.connect(a, b); waitConnected(a, b)
            val callId = Crypto.random(16)
            assertTrue(a.node.sendCallSignal(b.identity.nodeId, CallSignal(callId, CallSignalType.INVITE, video = true)))
            waitUntil(what = "invite") { b.eventsOf<MeshEvent.CallSignalReceived>().any { it.signal.type == CallSignalType.INVITE } }
            val inv = b.eventsOf<MeshEvent.CallSignalReceived>().first()
            assertEquals(a.identity.nodeId, inv.from); assertTrue(inv.signal.video)
            assertTrue(callId.contentEquals(inv.signal.callId))
            b.node.sendCallSignal(a.identity.nodeId, CallSignal(callId, CallSignalType.ACCEPT, true))
            waitUntil(what = "accept") { a.eventsOf<MeshEvent.CallSignalReceived>().any { it.signal.type == CallSignalType.ACCEPT } }
        }
    }

    @Test fun cannotCallSomeoneNotInDirectRange() = runBlocking {
        SimNetwork().use { net ->
            val a = net.device("A"); val b = net.device("B"); val c = net.device("C")
            net.connect(a, b); net.connect(b, c); waitConnected(a, b); waitConnected(b, c)
            assertFalse(a.node.sendCallSignal(c.identity.nodeId, CallSignal(Crypto.random(16), CallSignalType.INVITE, false)))
            assertEquals(null, a.node.callTransport(c.identity.nodeId))
            assertEquals(a.node.callTransport(b.identity.nodeId) != null, true)
        }
    }

    @Test fun mediaFlowsAndStaysLiveOnASlowLink() = runBlocking {
        SimNetwork().use { net ->
            val a = net.device("A"); val b = net.device("B")
            net.connect(a, b, bytesPerSecond = 200_000); waitConnected(a, b)
            val got = Collections.synchronizedList(mutableListOf<Int>())
            net.scope.launch(start = CoroutineStart.UNDISPATCHED) { b.node.media.collect { got += it.frame.seq } }
            val callId = Crypto.random(16)
            // 2 s of 15 fps video at 20 KB/frame = 600 KB/s, three times what the link carries
            for (i in 0 until 30) {
                a.node.sendMedia(b.identity.nodeId, MediaFrame(callId, MediaKind.VIDEO_JPEG, i, System.currentTimeMillis(), 90, Random.nextBytes(20_000)))
                delay(66)
            }
            waitUntil(what = "last frames arrive") { got.isNotEmpty() && got.last() >= 27 }
            assertTrue("old frames must be dropped, not queued (got ${got.size})", got.size < 30)
            // a chat message still gets through during the call
            a.node.sendDirect(b.identity.public, Content.Text("during call"))
            waitUntil(what = "text during call") { b.eventsOf<MeshEvent.DirectReceived>().any { (it.content as? Content.Text)?.text == "during call" } }
        }
    }

    @Test fun audioIsNotStarvedByVideo() = runBlocking {
        SimNetwork().use { net ->
            val a = net.device("A"); val b = net.device("B")
            net.connect(a, b, bytesPerSecond = 150_000); waitConnected(a, b)
            val audio = Collections.synchronizedList(mutableListOf<Int>())
            net.scope.launch(start = CoroutineStart.UNDISPATCHED) {
                b.node.media.collect { if (it.frame.kind == MediaKind.AUDIO_PCM16) audio += it.frame.seq }
            }
            val callId = Crypto.random(16)
            for (i in 0 until 50) { // 1 s of 20 ms audio (640 B) mixed with heavy video
                a.node.sendMedia(b.identity.nodeId, MediaFrame(callId, MediaKind.AUDIO_PCM16, i, 0, 0, ByteArray(640)))
                if (i % 4 == 0) a.node.sendMedia(b.identity.nodeId, MediaFrame(callId, MediaKind.VIDEO_JPEG, i, 0, 0, Random.nextBytes(25_000)))
                delay(20)
            }
            waitUntil(what = "audio") { audio.size >= 40 }
        }
    }

    @Test fun mediaFrameCodec() {
        val f = MediaFrame(Crypto.random(16), MediaKind.VIDEO_JPEG, 7, 123L, 270, byteArrayOf(1, 2, 3))
        val back = (LinkFrame.decode(LinkFrame.Media(f).encode()) as LinkFrame.Media).media
        assertEquals(7, back.seq); assertEquals(270, back.meta); assertEquals(MediaKind.VIDEO_JPEG, back.kind)
        assertTrue(f.callId.contentEquals(back.callId))
    }

    @Test fun stickersAndNudgesTravelMultiHop() = runBlocking {
        SimNetwork().use { net ->
            val a = net.device("A"); val b = net.device("B"); val c = net.device("C")
            net.connect(a, b); net.connect(b, c); waitConnected(a, b); waitConnected(b, c)
            a.node.sendDirect(c.identity.public, Content.Sticker("pebble_wave"))
            a.node.sendDirect(c.identity.public, Content.Nudge)
            waitUntil(what = "sticker + nudge") {
                val cs = c.eventsOf<MeshEvent.DirectReceived>().map { it.content }
                Content.Sticker("pebble_wave") in cs && Content.Nudge in cs
            }
        }
    }

    @Test fun campfireIsReadableByEveryoneNearby() = runBlocking {
        SimNetwork().use { net ->
            val devs = listOf("A", "B", "C").map { net.device(it) }
            devs.forEach { d -> d.node.groupKeyProvider = { if (it == Campfire.GROUP_ID) Campfire.KEY else null } }
            net.connect(devs[0], devs[1]); net.connect(devs[1], devs[2])
            waitConnected(devs[0], devs[1]); waitConnected(devs[1], devs[2])
            devs[0].node.sendGroup(Campfire.GROUP_ID, Campfire.KEY, Content.Text("anyone up for coffee?"))
            waitUntil(what = "campfire") {
                devs.drop(1).all { d -> d.eventsOf<MeshEvent.GroupReceived>().any { (it.content as? Content.Text)?.text == "anyone up for coffee?" } }
            }
        }
    }
}
