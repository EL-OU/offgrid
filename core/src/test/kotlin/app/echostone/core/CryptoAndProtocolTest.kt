package app.echostone.core

import app.echostone.core.crypto.Crypto
import app.echostone.core.crypto.CryptoException
import app.echostone.core.crypto.LocalIdentity
import app.echostone.core.crypto.NodeId
import app.echostone.core.crypto.PublicIdentity
import app.echostone.core.crypto.SafetyNumber
import app.echostone.core.mesh.FrameLink
import app.echostone.core.mesh.HandshakeException
import app.echostone.core.mesh.Hello
import app.echostone.core.mesh.MemoryLink
import app.echostone.core.mesh.SecureSession
import app.echostone.core.mesh.TransportKind
import app.echostone.core.protocol.Announce
import app.echostone.core.protocol.Content
import app.echostone.core.protocol.FileKind
import app.echostone.core.protocol.LinkFrame
import app.echostone.core.protocol.Packet
import app.echostone.core.protocol.PacketType
import app.echostone.core.protocol.PacketValidator
import app.echostone.core.protocol.SosPayload
import app.echostone.core.protocol.Validation
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException

class CryptoAndProtocolTest {

    @Test fun sealedBoxRoundTripAndWrongKeyFails() {
        val bob = LocalIdentity.generate(); val eve = LocalIdentity.generate()
        val msg = "rendezvous at the water tower".toByteArray()
        val box = Crypto.seal(bob.public.dhPub, msg, "aad".toByteArray())
        assertArrayEquals(msg, Crypto.open(bob.dhPriv, box, "aad".toByteArray()))
        assertThrows<CryptoException> { Crypto.open(eve.dhPriv, box, "aad".toByteArray()) }
        assertThrows<CryptoException> { Crypto.open(bob.dhPriv, box, "other".toByteArray()) }
        val tampered = box.copyOf().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 1).toByte() }
        assertThrows<CryptoException> { Crypto.open(bob.dhPriv, tampered, "aad".toByteArray()) }
    }

    @Test fun identityBindingAndContactCode() {
        val a = LocalIdentity.generate()
        assertTrue(a.public.isValid())
        val code = a.public.toContactCode()
        assertEquals(a.public, PublicIdentity.fromContactCode(code))
        // attacker swaps in their own encryption key -> binding fails
        val evil = LocalIdentity.generate()
        val forged = PublicIdentity(a.public.signPub, evil.public.dhPub, a.public.binding)
        assertFalse(forged.isValid())
        assertNull(PublicIdentity.fromContactCode(forged.toContactCode()))
        assertNull(PublicIdentity.fromContactCode("echostone:garbage"))
    }

    @Test fun safetyNumberIsSymmetric() {
        val a = LocalIdentity.generate().public; val b = LocalIdentity.generate().public
        val s = SafetyNumber.compute(a, b)
        assertEquals(s, SafetyNumber.compute(b, a))
        assertEquals(8, s.split(" ").size)
    }

    @Test fun packetSignatureCoversContentAndAddressing() {
        val a = LocalIdentity.generate(); val now = System.currentTimeMillis()
        val p = Packet.create(a, PacketType.SOS, NodeId.BROADCAST, SosPayload("help", "A", 34.0, -6.8, 5f, 50).encode(), 8, 60_000, now)
        assertEquals(Validation.Ok, PacketValidator.validate(Packet.decode(p.encode()), now))
        // relays may change ttl/hops only
        assertEquals(Validation.Ok, PacketValidator.validate(p.forwarded().forwarded(), now))
        val tamperedPayload = Packet(p.type, p.flags, p.ttl, p.hops, p.id, p.srcKey, p.dst, p.createdAt, p.expiresAt,
            p.payload.copyOf().also { it[0] = 9 }, p.signature)
        assertEquals(Validation.Rejected("bad signature"), PacketValidator.validate(tamperedPayload, now))
        val longerLife = Packet(p.type, p.flags, p.ttl, p.hops, p.id, p.srcKey, p.dst, p.createdAt, p.expiresAt + 1000, p.payload, p.signature)
        assertEquals(Validation.Rejected("bad signature"), PacketValidator.validate(longerLife, now))
        val impostor = LocalIdentity.generate()
        val spoofed = Packet(p.type, p.flags, p.ttl, p.hops, p.id, impostor.public.signPub, p.dst, p.createdAt, p.expiresAt, p.payload, p.signature)
        assertEquals(Validation.Rejected("bad signature"), PacketValidator.validate(spoofed, now))
    }

    @Test fun expiredAndFutureDatedPacketsRejected() {
        val a = LocalIdentity.generate(); val now = System.currentTimeMillis()
        val p = Packet.create(a, PacketType.SOS, NodeId.BROADCAST, SosPayload("x", null, null, null, null, null).encode(), 4, 1_000, now)
        assertTrue(PacketValidator.validate(p, now + 5_000) is Validation.Rejected)
        val future = Packet.create(a, PacketType.SOS, NodeId.BROADCAST, ByteArray(3), 4, 60_000, now + 3_600_000)
        assertEquals(Validation.Rejected("created in the future"), PacketValidator.validate(future, now))
    }

    @Test fun payloadCodecsRoundTrip() {
        val id = LocalIdentity.generate().public
        val ann = Announce(id, "Amina", listOf(NodeId.fromSigningKey(Crypto.random(32))), 7)
        val ann2 = Announce.decode(ann.encode())
        assertEquals(ann.displayName, ann2.displayName); assertEquals(ann.neighbors, ann2.neighbors); assertEquals(id, ann2.identity)
        val sos = SosPayload("Injured, need water", "Youssef", 31.63, -8.0, 12.5f, 34)
        assertEquals(sos, SosPayload.decode(sos.encode()))
        val offer = Content.FileOffer("t1", "photo.jpg", "image/jpeg", 1000, 24576, 1, Crypto.random(32), FileKind.IMAGE, "hi")
        val back = Content.decode(offer.encode()) as Content.FileOffer
        assertEquals(offer.fileName, back.fileName); assertArrayEquals(offer.sha256, back.sha256)
        assertEquals(Content.Text("سلام — bonjour"), Content.decode(Content.Text("سلام — bonjour").encode()))
        val inv = LinkFrame.decode(LinkFrame.Inventory(listOf(Packet.newId().joinToString("") { "%02x".format(it) })).encode())
        assertEquals(1, (inv as LinkFrame.Inventory).ids.size)
    }

    @Test fun handshakeEstablishesMatchingKeys() = runBlocking {
        val a = LocalIdentity.generate(); val b = LocalIdentity.generate()
        val (la, lb) = MemoryLink.pair()
        coroutineScope {
            val ca = async { SecureSession.establish(la, a) }
            val cb = async { SecureSession.establish(lb, b) }
            val x = ca.await(); val y = cb.await()
            assertEquals(b.public, x.peer); assertEquals(a.public, y.peer)
            assertArrayEquals(x.transcriptHash, y.transcriptHash)
            x.send("ping".toByteArray())
            assertArrayEquals("ping".toByteArray(), y.receive())
        }
    }

    @Test fun handshakeRejectsForgedHello() = runBlocking {
        val victim = LocalIdentity.generate(); val attacker = LocalIdentity.generate(); val b = LocalIdentity.generate()
        val (la, lb) = MemoryLink.pair()
        // attacker claims victim's identity but can only sign with its own key
        val eph = Crypto.agreementPublicKey(Crypto.newAgreementKey())
        val nonce = Crypto.random(16)
        val forged = Hello(victim.public, eph, nonce, attacker.sign(Hello.signedPart(eph, nonce)))
        la.send(forged.encode())
        try { SecureSession.establish(lb, b); fail("expected rejection") } catch (e: HandshakeException) {
            assertEquals("invalid hello signature", e.message)
        }
    }

    @Test fun secureChannelRejectsReplayedFrame() = runBlocking {
        val a = LocalIdentity.generate(); val b = LocalIdentity.generate()
        val (la, lb) = MemoryLink.pair()
        val tap = TapLink(la)
        coroutineScope {
            val ca = async { SecureSession.establish(tap, a) }
            val cb = async { SecureSession.establish(lb, b) }
            val x = ca.await(); val y = cb.await()
            x.send("transfer 1".toByteArray())
            assertArrayEquals("transfer 1".toByteArray(), y.receive())
            la.send(tap.lastSent!!) // attacker re-injects the captured ciphertext
            try { y.receive(); fail("replay accepted") } catch (e: IOException) { assertNotNull(e.message) }
        }
    }

    private class TapLink(val inner: FrameLink) : FrameLink by inner {
        var lastSent: ByteArray? = null
        override suspend fun send(frame: ByteArray) { lastSent = frame; inner.send(frame) }
        override val transport: TransportKind get() = inner.transport
    }
}

inline fun <reified T : Throwable> assertThrows(block: () -> Unit) {
    try { block() } catch (t: Throwable) { if (t is T) return; throw AssertionError("expected ${T::class.simpleName}, got $t", t) }
    throw AssertionError("expected ${T::class.simpleName}")
}
