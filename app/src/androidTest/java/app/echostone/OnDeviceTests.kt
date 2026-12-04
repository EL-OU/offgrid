package app.echostone

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.echostone.core.crypto.Crypto
import app.echostone.core.crypto.LocalIdentity
import app.echostone.core.crypto.NodeId
import app.echostone.core.mesh.InMemoryIdentityDirectory
import app.echostone.core.mesh.MemoryLink
import app.echostone.core.mesh.MeshEvent
import app.echostone.core.mesh.MeshNode
import app.echostone.core.mesh.Origin
import app.echostone.core.protocol.Content
import app.echostone.core.protocol.Packet
import app.echostone.core.protocol.PacketType
import app.echostone.data.RoomPacketStore
import app.echostone.data.db.EchoDatabase
import app.echostone.security.KeyVault
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Runs on a real phone/emulator: `./gradlew :app:connectedDebugAndroidTest`.
 * Verifies the Android-specific pieces the JVM tests cannot: Keystore, SQLCipher/Room store,
 * BouncyCastle + AES-GCM on ART, and the router running on the Room store.
 */
@RunWith(AndroidJUnit4::class)
class OnDeviceTests {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun keystoreWrapsIdentityStably() {
        val vault = KeyVault(ctx)
        val a = vault.loadOrCreateIdentity()
        val b = KeyVault(ctx).loadOrCreateIdentity()
        assertEquals(a.public, b.public)
        assertArrayEquals(vault.databasePassphrase(), KeyVault(ctx).databasePassphrase())
    }

    @Test fun cryptoWorksOnArt() {
        val id = LocalIdentity.generate()
        val box = Crypto.seal(id.public.dhPub, "ok".toByteArray(), ByteArray(0))
        assertArrayEquals("ok".toByteArray(), Crypto.open(id.dhPriv, box, ByteArray(0)))
    }

    @Test fun encryptedDatabaseOpensAndStoresPackets() = runBlocking {
        ctx.deleteDatabase("echostone.db")
        val db = EchoDatabase.open(ctx, Crypto.random(32))
        val store = RoomPacketStore(db.packets())
        val id = LocalIdentity.generate()
        val p = Packet.create(id, PacketType.SOS, NodeId.BROADCAST, ByteArray(10), 4, 60_000, System.currentTimeMillis())
        assertTrue(store.markSeen(p.idHex, p.expiresAt))
        assertFalse("second markSeen must report duplicate", store.markSeen(p.idHex, p.expiresAt))
        store.put(p, Origin.OWN)
        assertEquals(p.idHex, store.get(p.idHex)?.idHex)
        assertEquals(listOf(p.idHex), store.inventory(10))
        store.purgeExpired(p.expiresAt + 1)
        assertNull(store.get(p.idHex))
        db.close()
        ctx.deleteDatabase("echostone.db")
    }

    @Test fun routerOnRoomStoreDeliversOverLink() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        fun mem() = Room.inMemoryDatabaseBuilder(ctx, EchoDatabase::class.java).build()
        val dbA = mem(); val dbB = mem()
        val a = MeshNode(LocalIdentity.generate(), RoomPacketStore(dbA.packets()), InMemoryIdentityDirectory(), scope)
        val b = MeshNode(LocalIdentity.generate(), RoomPacketStore(dbB.packets()), InMemoryIdentityDirectory(), scope)
        val (la, lb) = MemoryLink.pair()
        a.attach(la); b.attach(lb)
        val received = async(Dispatchers.Default, start = CoroutineStart.UNDISPATCHED) {
            b.events.filterIsInstance<MeshEvent.DirectReceived>().first()
        }
        a.sendDirect(b.identity.public, Content.Text("on device"))
        val e = withTimeout(15_000) { received.await() }
        assertEquals("on device", (e.content as Content.Text).text)
        scope.cancel(); dbA.close(); dbB.close()
    }
}
