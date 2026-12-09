package app.echostone.core

import app.echostone.core.mesh.MeshEvent
import app.echostone.core.protocol.Announce
import app.echostone.core.protocol.Channels
import app.echostone.core.protocol.Content
import app.echostone.core.protocol.Games
import app.echostone.core.crypto.LocalIdentity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TeamFeaturesTest {

    @Test fun allNewContentTypesRoundTrip() {
        val samples = listOf(
            Content.Reaction("ab12", "🔥"), Content.Reply("yes!", "ab12", "Lunch at 1?"),
            Content.Poll("p1", "Lunch?", listOf("12:30", "13:00", "13:30")), Content.Vote("p1", 2),
            Content.TodoState("t1", "Camp setup", listOf(Content.TodoItem("i1", "Tent", true), Content.TodoItem("i2", "Water", false)), 99L),
            Content.GameMove("g1", Games.TIC_TAC_TOE, "X........", 1),
            Content.MeetPoint("m1", "Lake shore", 35.01, -5.37, 1234L), Content.MeetPoint("m2", "Gate", 1.0, 2.0, null),
            Content.Location(35.0, -5.3, 8f, 42L), Content.Announcement("a1", "Fire drill at 3pm"), Content.Seen("a1"),
            Content.DisappearTimer(3600),
        )
        for (c in samples) assertEquals(c, Content.decode(c.encode()))
    }

    @Test fun announceCarriesStatus() {
        val a = Announce(LocalIdentity.generate().public, "Sam", emptyList(), 0, "At camp 🏕")
        assertEquals("At camp 🏕", Announce.decode(a.encode()).status)
    }

    @Test fun channelCodesDeriveSameKeyForEveryone() {
        val code = Channels.newCode()
        assertEquals(9, code.length)
        assertEquals(Channels.groupId("#Design", code), Channels.groupId("design ", code))
        assertTrue(Channels.key("design", code).contentEquals(Channels.key("#DESIGN", code)))
        assertNotEquals(Channels.groupId("design", code), Channels.groupId("design", Channels.newCode()))
    }

    @Test fun ticTacToeRules() {
        var s = Games.tttNew()
        for (cell in listOf(0, 3, 1, 4, 2)) s = Games.tttPlay(s, cell)!!
        assertEquals('X', Games.tttWinner(s))
        assertNull("no moves after a win", Games.tttPlay(s, 8))
        assertNull("occupied cell", Games.tttPlay("X........", 0))
        assertEquals('=', Games.tttWinner("XOXXOOOXX"))
        assertEquals(1, Games.rpsWinner('r', 's')); assertEquals(2, Games.rpsWinner('r', 'p')); assertEquals(0, Games.rpsWinner('s', 's'))
    }

    @Test fun statusSpreadsThroughTheMesh() = runBlocking {
        SimNetwork().use { net ->
            val a = net.device("A"); val b = net.device("B"); val c = net.device("C")
            c.node.status = "In a meeting"
            net.connect(a, b); net.connect(b, c); waitConnected(a, b); waitConnected(b, c)
            waitUntil(what = "A sees C's status") { a.node.topology.value.nodes.any { it.id == c.identity.nodeId && it.status == "In a meeting" } }
            c.node.anonymous = true
            assertFalse(a.node.topology.value.nodes.isEmpty())
        }
    }

    @Test fun pollVotesTravelInGroups() = runBlocking {
        SimNetwork().use { net ->
            val a = net.device("A"); val b = net.device("B")
            val code = Channels.newCode()
            val gid = Channels.groupId("lunch", code); val key = Channels.key("lunch", code)
            for (d in listOf(a, b)) d.node.groupKeyProvider = { if (it == gid) key else null }
            net.connect(a, b); waitConnected(a, b)
            a.node.sendGroup(gid, key, Content.Poll("p1", "Lunch?", listOf("1pm", "2pm")))
            waitUntil(what = "poll") { b.eventsOf<MeshEvent.GroupReceived>().any { it.content is Content.Poll } }
            b.node.sendGroup(gid, key, Content.Vote("p1", 1))
            waitUntil(what = "vote") { a.eventsOf<MeshEvent.GroupReceived>().any { it.content == Content.Vote("p1", 1) } }
        }
    }
}
