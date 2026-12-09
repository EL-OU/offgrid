package app.echostone

import android.Manifest
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import app.echostone.call.CallPhase
import app.echostone.call.CallState
import app.echostone.core.crypto.LocalIdentity
import app.echostone.core.mesh.KnownNode
import app.echostone.core.mesh.TransportKind
import app.echostone.core.protocol.Campfire
import app.echostone.data.ConversationIds
import app.echostone.data.RoomIdentityDirectory
import app.echostone.data.db.GroupEntity
import app.echostone.data.db.GroupMemberEntity
import app.echostone.data.db.MessageEntity
import app.echostone.data.db.MessageKind
import app.echostone.data.db.MessageStatus
import app.echostone.data.db.SosEntity
import app.echostone.ui.MainActivity
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Walks through the real app on an emulator and saves a PNG of each screen.
 * Conversations are DEMO data inserted by this test only — the app itself never invents users.
 */
@RunWith(AndroidJUnit4::class)
class ScreenshotTour {
    @get:Rule(order = 0)
    val permissions: GrantPermissionRule = GrantPermissionRule.grant(*buildList {
        add(Manifest.permission.RECORD_AUDIO); add(Manifest.permission.CAMERA); add(Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= 31) { add(Manifest.permission.BLUETOOTH_SCAN); add(Manifest.permission.BLUETOOTH_ADVERTISE); add(Manifest.permission.BLUETOOTH_CONNECT) }
        if (Build.VERSION.SDK_INT >= 33) { add(Manifest.permission.NEARBY_WIFI_DEVICES); add(Manifest.permission.POST_NOTIFICATIONS) }
    }.toTypedArray())

    @get:Rule(order = 1)
    val rule = createAndroidComposeRule<MainActivity>()

    private val outDir: File by lazy {
        File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null), "screens").apply { mkdirs() }
    }
    private val container get() = (InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as EchoStoneApp).container

    private fun settle(ms: Long = 1500) {
        var t = 0L
        while (t < ms) { rule.mainClock.advanceTimeBy(100); Thread.sleep(50); t += 100 }
    }

    private fun shot(name: String) {
        settle()
        val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
        File(outDir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Polls (advancing the frame clock) until [matcher] appears, up to [timeoutMs]. */
    private fun waitFor(matcher: androidx.compose.ui.test.SemanticsMatcher, timeoutMs: Long = 15_000) {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            if (rule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()) return
            settle(250)
        }
    }

    private fun back() = rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }

    private fun tryStep(name: String, block: () -> Unit) {
        try { block() } catch (e: Throwable) { File(outDir, "$name-FAILED.txt").writeText(e.stackTraceToString()) }
    }

    @Test
    fun tour() {
        rule.mainClock.autoAdvance = false // animations (stars, fire) never stop; drive the clock by hand
        settle(2500)
        tryStep("01") { shot("01_welcome") }
        tryStep("02") { waitFor(hasText("Get started")); rule.onNodeWithText("Get started").performClick(); waitFor(hasText("Later")); shot("02_permissions") }
        tryStep("03") { rule.onNodeWithText("Later").performClick() }
        tryStep("05") {
            waitFor(hasSetTextAction())
            rule.onNode(hasSetTextAction()).performTextInput("Sam")
            shot("03_create_profile")
            rule.onNodeWithText("Start").performClick()
        }
        settle(4000)
        seedDemo()
        settle(3000)
        waitFor(hasTestTag("tab_CAMPFIRE"), 20_000)
        tryStep("06") { shot("04_messages") }
        tryStep("07") { rule.onNodeWithTag("tab_CAMPFIRE").performClick().also { settle(1200) }; shot("05_campfire") }
        tryStep("08") { rule.onNodeWithText("Join the fire").performClick().also { settle(1200) }; settle(2500); shot("06_campfire_chat") }
        tryStep("09") { back(); settle(); rule.onNodeWithTag("tab_CHATS").performClick().also { settle(1200) }; settle() }
        tryStep("10") { rule.onAllNodesWithText("Lina").onFirst().performClick().also { settle(1200) }; settle(2500); shot("07_private_chat") }
        tryStep("11") { rule.onNodeWithContentDescription("Stickers").performClick().also { settle(1200) }; shot("08_sticker_picker") }
        tryStep("12") { back(); settle(1500) }
        tryStep("13") { rule.onNodeWithTag("tab_NEARBY").performClick().also { settle(1200) }; shot("09_nearby") }
        tryStep("14") { rule.onNodeWithTag("tab_NETWORK").performClick().also { settle(1200) }; shot("10_network") }
        tryStep("15") { rule.onNodeWithTag("tab_SETTINGS").performClick().also { settle(1200) }; shot("11_settings") }
        tryStep("16") { rule.onNodeWithTag("sos_button").performClick().also { settle(1200) }; settle(2000); shot("12_emergency_sos") }
        tryStep("17") { back(); settle() }
        tryStep("20") {
            rule.onNodeWithTag("tab_CHATS").performClick().also { settle(1200) }
            rule.onAllNodesWithText("Basecamp crew").onFirst().performClick().also { settle(1200) }; settle(2500); shot("15_team_features")
            back(); settle(1500)
        }
        tryStep("21") { rule.onNodeWithTag("tab_NEARBY").performClick().also { settle(1200) }; rule.onNodeWithText("Outdoor tools").performClick().also { settle(1500) }; shot("16_outdoor_tools") }
        tryStep("22") { rule.onNodeWithText("Friends radar").performClick().also { settle(1500) }; settle(4000); shot("17_friends_radar"); back(); settle() }
        tryStep("23") { rule.onNodeWithText("Check-in timer").performClick().also { settle(1500) }; shot("18_checkin_timer"); back(); settle(); back(); settle() }
        tryStep("24") { rule.onNodeWithTag("tab_SETTINGS").performClick().also { settle(1200) }; rule.onNodeWithText("QR").performClick().also { settle(1500) }; shot("19_my_qr"); back(); settle() }
        tryStep("25") {
            rule.onNodeWithTag("tab_CHATS").performClick().also { settle(1200) }
            rule.onNodeWithContentDescription("New").performClick().also { settle(1200) }
            rule.onNodeWithText("Team channels").performClick().also { settle(1500) }
            shot("20_team_channels"); back(); settle()
        }
        tryStep("18") {
            container.calls.showForPreview(
                CallState(CallPhase.INCOMING, demoIds["Lina"]!!.nodeId, "Lina", "00".repeat(16), videoCall = true, cameraOn = false,
                    transport = TransportKind.WIFI_DIRECT),
            )
            settle(2500); shot("13_incoming_video_call")
            container.calls.showForPreview(
                CallState(CallPhase.ACTIVE, demoIds["Lina"]!!.nodeId, "Lina", "00".repeat(16), videoCall = false, cameraOn = false,
                    startedAt = System.currentTimeMillis() - 83_000, transport = TransportKind.BLE),
            )
            settle(2000); shot("14_voice_call")
        }
    }

    private val demoIds = linkedMapOf<String, LocalIdentity>()

    private fun seedDemo() = runBlocking {
        val db = container.db
        val dir = RoomIdentityDirectory(db.contacts())
        val now = System.currentTimeMillis()
        for (name in listOf("Lina", "Yassine", "Nora", "Omar")) {
            val id = LocalIdentity.generate()
            demoIds[name] = id
            dir.upsert(KnownNode(id.public, name, now, hops = 1))
            db.contacts().accept(id.nodeId.hex)
        }
        db.contacts().setVerified(demoIds["Lina"]!!.nodeId.hex, true)
        val me = container.identity.nodeId.hex
        val lina = demoIds["Lina"]!!.nodeId
        val dm = ConversationIds.direct(lina)
        var t = now - 40 * 60_000
        fun msg(cid: String, from: String, out: Boolean, kind: Int, text: String?, hops: Int = 1, status: Int = if (out) MessageStatus.DELIVERED else MessageStatus.RECEIVED) =
            MessageEntity("demo-${t}-${(0..99999).random()}", cid, from, out, kind, text, null, status, t.also { t += 3 * 60_000 }, hops, read = true)
        listOf(
            msg(dm, lina.hex, false, MessageKind.TEXT, "Reached the ridge! Zero signal up here 😅"),
            msg(dm, me, true, MessageKind.TEXT, "Same at camp. Echo Stone works though!"),
            msg(dm, lina.hex, false, MessageKind.STICKER, "pebble_echo"),
            msg(dm, me, true, MessageKind.TEXT, "Fire is going, come down when you can"),
            msg(dm, me, true, MessageKind.STICKER, "pebble_campfire"),
            msg(dm, lina.hex, false, MessageKind.TEXT, "On my way, 20 min", hops = 3),
            msg(dm, lina.hex, false, MessageKind.STICKER, "pebble_otw", hops = 3),
            msg(dm, lina.hex, false, MessageKind.NUDGE, null, hops = 3),
            msg(dm, me, true, MessageKind.TEXT, "See you 🔥", status = MessageStatus.SENT),
        ).forEach { db.messages().insert(it) }

        val fire = ConversationIds.group(Campfire.GROUP_ID)
        t = now - 25 * 60_000
        listOf(
            msg(fire, demoIds["Yassine"]!!.nodeId.hex, false, MessageKind.TEXT, "Who has the spare headlamp?"),
            msg(fire, demoIds["Nora"]!!.nodeId.hex, false, MessageKind.STICKER, "pebble_wave"),
            msg(fire, demoIds["Nora"]!!.nodeId.hex, false, MessageKind.TEXT, "Me — at the blue tent", hops = 2),
            msg(fire, me, true, MessageKind.TEXT, "Dinner in 10! 🍲", status = MessageStatus.SENT),
            msg(fire, demoIds["Omar"]!!.nodeId.hex, false, MessageKind.STICKER, "pebble_love", hops = 2),
            msg(fire, demoIds["Yassine"]!!.nodeId.hex, false, MessageKind.STICKER, "pebble_coffee"),
        ).forEach { db.messages().insert(it) }

        val crew = app.echostone.core.crypto.NodeId.of(ByteArray(16) { 7 })
        db.groups().upsert(GroupEntity(crew.hex, "Basecamp crew", ByteArray(32), me, now))
        db.groups().addMembers((demoIds.values.map { it.nodeId.hex } + me).map { GroupMemberEntity(crew.hex, it) })
        t = now - 90 * 60_000
        db.messages().insert(msg(ConversationIds.group(crew), demoIds["Omar"]!!.nodeId.hex, false, MessageKind.TEXT, "Trail starts at 7am sharp"))
        t = now - 150 * 60_000
        db.messages().insert(msg(ConversationIds.direct(demoIds["Yassine"]!!.nodeId), demoIds["Yassine"]!!.nodeId.hex, false, MessageKind.STICKER, "pebble_meeting"))
        // ---- feature demo data ----
        val f = db.features()
        val lid = "demo-lina-1"
        db.messages().insert(MessageEntity(lid, dm, lina.hex, false, MessageKind.TEXT, "Anyone seen my blue jacket?", null, MessageStatus.RECEIVED, now - 5 * 60_000, 1, read = true))
        f.react(app.echostone.data.db.ReactionEntity(lid, me, "😂")); f.react(app.echostone.data.db.ReactionEntity(lid, demoIds["Nora"]!!.nodeId.hex, "😂"))
        db.messages().insert(MessageEntity("demo-reply-1", dm, me, true, MessageKind.TEXT, "It's in my tent!", null, MessageStatus.DELIVERED, now - 4 * 60_000,
            read = true, replyToId = lid, replyPreview = "Anyone seen my blue jacket?"))
        f.upsertGame(app.echostone.data.db.GameEntity("demo-game", dm, "ttt", "XO.X.O...", 4, me, now))
        db.messages().insert(MessageEntity("demo-game-msg", dm, me, true, MessageKind.GAME, "ttt", null, MessageStatus.DELIVERED, now - 3 * 60_000, read = true, refId = "demo-game"))
        val crewCid = ConversationIds.group(crew)
        db.messages().insert(MessageEntity("demo-ann", crewCid, me, true, MessageKind.ANNOUNCEMENT, "Storm expected after 6 pm — everyone back at base camp by 5:30 please 🙏",
            null, MessageStatus.SENT, now - 80 * 60_000, read = true, refId = "ann1"))
        listOf("Lina", "Nora", "Omar").forEach { f.markRead(app.echostone.data.db.AnnouncementReadEntity("ann1", demoIds[it]!!.nodeId.hex)) }
        f.upsertPoll(app.echostone.data.db.PollEntity("poll1", crewCid, "Dinner tonight?", "[\"Tajine 🍲\",\"Pasta 🍝\",\"Grill 🔥\"]", me, now))
        db.messages().insert(MessageEntity("demo-poll", crewCid, demoIds["Nora"]!!.nodeId.hex, false, MessageKind.POLL, "Dinner tonight?", null, MessageStatus.RECEIVED, now - 30 * 60_000, read = true, refId = "poll1"))
        listOf("Lina" to 0, "Nora" to 0, "Omar" to 2, "Yassine" to 1).forEach { (n, o) -> f.vote(app.echostone.data.db.VoteEntity("poll1", demoIds[n]!!.nodeId.hex, o)) }
        f.upsertTodo(app.echostone.data.db.TodoEntity("todo1", crewCid, "Camp setup",
            "[{\"id\":\"a\",\"t\":\"Pitch tents\",\"d\":true},{\"id\":\"b\",\"t\":\"Fetch water\",\"d\":true},{\"id\":\"c\",\"t\":\"Collect firewood\",\"d\":false}]", now))
        db.messages().insert(MessageEntity("demo-todo", crewCid, me, true, MessageKind.TODO, "Camp setup", null, MessageStatus.SENT, now - 20 * 60_000, read = true, refId = "todo1"))
        val base = 35.0110 to -5.3700
        listOf(Triple("Lina", 0.0021, 0.0009), Triple("Nora", -0.0012, 0.0031), Triple("Omar", 0.0007, -0.0026)).forEach { (n, dla, dlo) ->
            f.upsertLocation(app.echostone.data.db.LocationEntity(demoIds[n]!!.nodeId.hex, base.first + dla, base.second + dlo, 6f, now - 2 * 60_000))
        }
        container.settings.update { it.copy(status = "🏕 At camp") }
        db.sos().insert(SosEntity("demo-sos", demoIds["Nora"]!!.nodeId.hex, "Nora", "Twisted ankle near the waterfall, need help",
            35.0123, -5.3712, 8f, 41, now - 6 * 60_000, 3, outgoing = false))
    }
}
