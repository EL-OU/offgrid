package app.echostone.ui.screens

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.remember
import app.echostone.data.db.ReactionEntity
import app.echostone.ui.features.AnnouncementCard
import app.echostone.ui.features.ChoiceDialog
import app.echostone.ui.features.CreatePollDialog
import app.echostone.ui.features.GameCard
import app.echostone.ui.features.MeetCard
import app.echostone.ui.features.MessageActionsSheet
import app.echostone.ui.features.PlusAction
import app.echostone.ui.features.PlusSheet
import app.echostone.ui.features.PollCard
import app.echostone.ui.features.ReactionsRow
import app.echostone.ui.features.ReplyQuote
import app.echostone.ui.features.TextInputDialog
import app.echostone.ui.features.TodoCard
import app.echostone.ui.features.distanceAndBearing
import app.echostone.ui.features.formatDistance
import app.echostone.ui.features.rememberHeading
import app.echostone.ui.features.rememberMyLocation
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import app.echostone.ui.components.GradientButton
import app.echostone.ui.components.RingAvatar
import app.echostone.ui.components.RoundButton
import app.echostone.ui.components.glass
import app.echostone.ui.theme.AccentGradient
import app.echostone.ui.theme.Rose
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.ui.input.pointer.pointerInput
import app.echostone.ui.art.Sticker
import app.echostone.ui.art.StickerPack
import app.echostone.ui.theme.Ember
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.echostone.R
import app.echostone.core.protocol.FileKind
import app.echostone.data.db.MessageEntity
import app.echostone.data.db.MessageKind
import app.echostone.data.db.TransferEntity
import app.echostone.data.db.TransferStatus
import app.echostone.media.VoicePlayer
import app.echostone.ui.components.Avatar
import app.echostone.ui.components.StatusIcon
import app.echostone.ui.components.clockTime
import app.echostone.ui.components.formatBytes
import app.echostone.ui.theme.Amber
import app.echostone.ui.theme.Emergency
import app.echostone.ui.theme.Signal
import app.echostone.ui.vm.ChatViewModel
import app.echostone.ui.vm.appViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(conversationId: String, onBack: () -> Unit, onOpenContact: (String) -> Unit, onOpenMeet: (String) -> Unit = {}) {
    val vm = appViewModel(key = conversationId) { ChatViewModel(it, conversationId) }
    val context = LocalContext.current
    val messages by vm.messages.collectAsStateWithLifecycle()
    val transfers by vm.transfers.collectAsStateWithLifecycle()
    val title by vm.title.collectAsStateWithLifecycle()
    val contact by vm.contact.collectAsStateWithLifecycle()
    val names by vm.names.collectAsStateWithLifecycle()
    val direct by vm.directlyConnected.collectAsStateWithLifecycle()
    val hops by vm.reachableHops.collectAsStateWithLifecycle()
    val members by vm.memberCount.collectAsStateWithLifecycle()
    var input by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()

    DisposableEffect(conversationId) { vm.onVisible(); onDispose { vm.onHidden() } }
    LaunchedEffect(messages.size) { if (messages.isNotEmpty()) { listState.animateScrollToItem(messages.size - 1); vm.onVisible() } }
    LaunchedEffect(Unit) { vm.toast.collect { Toast.makeText(context, it, Toast.LENGTH_LONG).show() } }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { vm.sendFile(it) } }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val talking by vm.talking.collectAsStateWithLifecycle()
    var showStickers by rememberSaveable { mutableStateOf(false) }
    val isCampfire = conversationId == "g:" + app.echostone.core.protocol.Campfire.GROUP_ID.hex
    val reactions by vm.reactions.collectAsStateWithLifecycle()
    val polls by vm.polls.collectAsStateWithLifecycle()
    val votes by vm.votes.collectAsStateWithLifecycle()
    val todos by vm.todos.collectAsStateWithLifecycle()
    val games by vm.games.collectAsStateWithLifecycle()
    val meets by vm.meets.collectAsStateWithLifecycle()
    val reads by vm.reads.collectAsStateWithLifecycle()
    val convSetting by vm.convSetting.collectAsStateWithLifecycle()
    val myLoc by rememberMyLocation()
    val heading by rememberHeading()
    var selected by remember { mutableStateOf<MessageEntity?>(null) }
    var replyTo by remember { mutableStateOf<MessageEntity?>(null) }
    var showPlus by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf<PlusAction?>(null) }
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val pinned = messages.lastOrNull { it.kind == MessageKind.ANNOUNCEMENT }

    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
        // ---- glass header ----
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), size = 44.dp, onClick = onBack)
            Spacer(Modifier.width(10.dp))
            Row(
                Modifier.weight(1f).clickable(enabled = !vm.isGroup) { contact?.let { onOpenContact(it.nodeId) } },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RingAvatar(conversationId, title, 46.dp, active = direct, group = vm.isGroup)
                Spacer(Modifier.width(10.dp))
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
                        if (contact?.verified == true) Icon(Icons.Filled.VerifiedUser, null, Modifier.padding(start = 4.dp).size(14.dp), tint = Signal)
                    }
                    Text(
                        when {
                            isCampfire -> stringResource(R.string.campfire_public_short)
                            vm.isGroup -> stringResource(R.string.group_members, members)
                            direct -> stringResource(R.string.presence_direct)
                            hops != null -> stringResource(R.string.presence_hops, hops!!)
                            else -> stringResource(R.string.presence_offline)
                        },
                        style = MaterialTheme.typography.labelSmall, maxLines = 1,
                        color = if (direct) Signal else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (!vm.isGroup) {
                RoundButton(Icons.Filled.Call, stringResource(R.string.voice_call), size = 42.dp, enabled = direct) { vm.call(false) }
                Spacer(Modifier.width(6.dp))
                RoundButton(Icons.Filled.Videocam, stringResource(R.string.video_call), size = 42.dp, enabled = direct) { vm.call(true) }
                Spacer(Modifier.width(6.dp))
            }
            RoundButton(Icons.Filled.Vibration, stringResource(R.string.nudge), size = 42.dp) { vm.nudge() }
        }
        if (!vm.isGroup && contact != null && !contact!!.isContact) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).glass(RoundedCornerShape(22.dp)).padding(16.dp)) {
                Text(stringResource(R.string.request_banner), style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 10.dp)) {
                    GradientButton(stringResource(R.string.accept), Modifier.height(44.dp)) { vm.accept() }
                    OutlinedButton(onClick = { vm.block(); onBack() }) { Text(stringResource(R.string.block)) }
                }
            }
        }
        if (pinned != null) {
            Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                AnnouncementCard(pinned.text ?: "", reads[pinned.refId] ?: 0, pinned.outgoing, if (pinned.outgoing) null else names[pinned.senderNodeId])
            }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = listState, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 8.dp)) {
            items(messages, key = { it.id }) { m ->
                val label = if (vm.isGroup && !m.outgoing) names[m.senderNodeId] ?: "#${m.senderNodeId.take(8)}" else null
                val align = if (m.outgoing) Alignment.End else Alignment.Start
                when (m.kind) {
                    MessageKind.POLL -> polls[m.refId]?.let { p ->
                        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalAlignment = align) {
                            label?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = Ember) }
                            PollCard(p, app.echostone.data.FeatureRepository.parseOptions(p.optionsJson), votes[p.pollId].orEmpty(), vm.myId) { vm.vote(p.pollId, it) }
                        }
                    }
                    MessageKind.TODO -> todos[m.refId]?.let { t ->
                        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalAlignment = align) {
                            TodoCard(t, app.echostone.data.FeatureRepository.parseItems(t.itemsJson), { vm.toggleTodo(t.listId, it) }, { vm.addTodo(t.listId, it) })
                        }
                    }
                    MessageKind.GAME -> games[m.refId]?.let { g ->
                        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalAlignment = align) {
                            label?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = Ember) }
                            GameCard(g, vm.myId, names, { vm.playCell(g.gameId, it) }, { vm.playRps(g.gameId, it) })
                        }
                    }
                    MessageKind.MEET -> meets[m.refId]?.let { mp ->
                        val db = myLoc?.let { distanceAndBearing(it, mp.latitude, mp.longitude) }
                        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalAlignment = align) {
                            label?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = Ember) }
                            MeetCard(mp, db?.let { formatDistance(it.first) }, db?.let { (it.second - (heading ?: 0f) + 360) % 360 }) { onOpenMeet(mp.id) }
                        }
                    }
                    MessageKind.ANNOUNCEMENT -> if (m.id != pinned?.id) Box(Modifier.padding(vertical = 4.dp)) {
                        AnnouncementCard(m.text ?: "", reads[m.refId] ?: 0, m.outgoing, label)
                    }
                    MessageKind.TIMER -> Text(
                        timerLabel(m.text?.toLongOrNull() ?: 0), style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth().padding(8.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                    else -> MessageBubble(m, transfers[m.transferId], label, reactions[m.id].orEmpty(), vm.myId) { selected = m }
                }
            }
        }
        if (talking) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(20.dp)).background(AccentGradient).padding(12.dp),
                contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.ptt_talking), color = Color.White, style = MaterialTheme.typography.titleMedium)
            }
        }
        if (showStickers) StickerPicker(onPick = { vm.sendSticker(it); showStickers = false })
        val secs = convSetting?.disappearSeconds ?: 0
        Text(
            stringResource(if (isCampfire) R.string.campfire_footer else R.string.e2e_footer) + (if (secs > 0) "  ·  ⏱ " + shortDuration(secs) else ""),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.align(Alignment.CenterHorizontally).padding(4.dp),
        )
        replyTo?.let { r ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).glass(RoundedCornerShape(18.dp)).padding(start = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(3.dp).height(30.dp).background(Ember))
                Text(r.text ?: "📎", maxLines = 1, modifier = Modifier.weight(1f).padding(horizontal = 10.dp), style = MaterialTheme.typography.bodyMedium)
                IconButton(onClick = { replyTo = null }) { Icon(Icons.Filled.Close, stringResource(R.string.cancel)) }
            }
        }
        // ---- floating input pill ----
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp)
                .glass(RoundedCornerShape(32.dp), strong = true).padding(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { showStickers = !showStickers }) {
                Icon(Icons.Filled.EmojiEmotions, stringResource(R.string.stickers), tint = if (showStickers) Ember else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = { showPlus = true }) { Icon(Icons.Filled.AddCircle, stringResource(R.string.attach), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            TextField(
                value = input, onValueChange = { input = it }, modifier = Modifier.weight(1f).heightIn(min = 48.dp, max = 140.dp),
                placeholder = { Text(stringResource(R.string.message_hint)) },
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, cursorColor = Ember,
                ),
            )
            if (input.isBlank()) {
                // Walkie-talkie: press and hold to talk, release to send
                val hasMic = app.echostone.transport.Permissions.granted(context, android.Manifest.permission.RECORD_AUDIO)
                Box(
                    Modifier.size(48.dp).clip(CircleShape)
                        .then(if (talking) Modifier.background(Rose) else Modifier.background(AccentGradient))
                        .pointerInput(hasMic) {
                            detectTapGestures(onPress = {
                                if (!hasMic) { micPermission.launch(android.Manifest.permission.RECORD_AUDIO); return@detectTapGestures }
                                vm.startTalking()
                                val released = tryAwaitRelease()
                                vm.stopTalking(send = released)
                            })
                        },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Filled.Mic, stringResource(R.string.ptt_hold), tint = Color.White) }
            } else {
                RoundButton(Icons.AutoMirrored.Filled.Send, stringResource(R.string.send), filled = AccentGradient) {
                    val r = replyTo
                    if (r != null) vm.reply(input, r) else vm.sendText(input)
                    input = ""; replyTo = null
                }
            }
        }
    }

    selected?.let { m ->
        MessageActionsSheet(
            myReaction = reactions[m.id]?.firstOrNull { it.nodeId == vm.myId }?.emoji,
            canCopy = !m.text.isNullOrBlank() && m.kind == MessageKind.TEXT,
            onReact = { vm.react(m.id, it); selected = null },
            onReply = { replyTo = m; selected = null },
            onCopy = { clipboard.setText(androidx.compose.ui.text.AnnotatedString(m.text ?: "")); selected = null },
            onDelete = { vm.deleteForMe(m.id); selected = null },
            onDismiss = { selected = null },
        )
    }
    if (showPlus) PlusSheet(vm.isGroup, onPick = { a -> showPlus = false; if (a == PlusAction.FILE) picker.launch(arrayOf("*/*")) else dialog = a }, onDismiss = { showPlus = false })
    when (dialog) {
        PlusAction.POLL -> CreatePollDialog(onCreate = { q, o -> vm.createPoll(q, o); dialog = null }, onDismiss = { dialog = null })
        PlusAction.TODO -> TextInputDialog(stringResource(R.string.plus_todo), stringResource(R.string.todo_title), stringResource(R.string.create),
            onConfirm = { vm.createTodo(it); dialog = null }, onDismiss = { dialog = null })
        PlusAction.GAME -> ChoiceDialog(stringResource(R.string.plus_game), listOf(
            stringResource(R.string.game_ttt) to { vm.startGame(app.echostone.core.protocol.Games.TIC_TAC_TOE); Unit },
            stringResource(R.string.game_rps) to { vm.startGame(app.echostone.core.protocol.Games.ROCK_PAPER_SCISSORS); Unit },
        ), onDismiss = { dialog = null })
        PlusAction.MEET -> TextInputDialog(stringResource(R.string.plus_meet), stringResource(R.string.meet_label), stringResource(R.string.share),
            onConfirm = { vm.dropMeet(it); dialog = null }, onDismiss = { dialog = null })
        PlusAction.LOCATION -> ChoiceDialog(stringResource(R.string.plus_location), listOf(
            stringResource(R.string.share_15m) to { vm.shareLocation(15); Unit },
            stringResource(R.string.share_1h) to { vm.shareLocation(60); Unit },
            stringResource(R.string.share_8h) to { vm.shareLocation(480); Unit },
            stringResource(R.string.share_stop) to { vm.shareLocation(0); Unit },
        ), onDismiss = { dialog = null })
        PlusAction.ANNOUNCE -> TextInputDialog(stringResource(R.string.plus_announce), stringResource(R.string.announcement), stringResource(R.string.send),
            onConfirm = { vm.announce(it); dialog = null }, onDismiss = { dialog = null }, minLines = 3)
        PlusAction.TIMER -> ChoiceDialog(stringResource(R.string.plus_timer), listOf(
            stringResource(R.string.timer_off) to { vm.setDisappearing(0); Unit },
            stringResource(R.string.timer_1h) to { vm.setDisappearing(3600); Unit },
            stringResource(R.string.timer_1d) to { vm.setDisappearing(86_400); Unit },
            stringResource(R.string.timer_1w) to { vm.setDisappearing(604_800); Unit },
        ), onDismiss = { dialog = null })
        else -> Unit
    }
}

@Composable
private fun StickerPicker(onPick: (String) -> Unit) {
    var pack by remember { mutableStateOf(0) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp).glass(RoundedCornerShape(28.dp), strong = true).padding(top = 8.dp)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            app.echostone.ui.components.SegmentedPills(
                listOf(stringResource(R.string.pack_pebble), stringResource(R.string.pack_office), stringResource(R.string.pack_outdoor)), pack, { pack = it },
            )
        }
        LazyVerticalGrid(GridCells.Fixed(4), Modifier.height(230.dp).padding(8.dp)) {
            gridItems(StickerPack.all.filter { it.pack == pack }, key = { it.id }) { st ->
                Column(
                    Modifier.clip(RoundedCornerShape(16.dp)).clickable { onPick(st.id) }.padding(6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Sticker(st.id, 64.dp)
                    Text(stringResource(st.label), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(m: MessageEntity, transfer: TransferEntity?, senderLabel: String?, reactions: List<ReactionEntity>, myId: String, onLongPress: () -> Unit) {
    val context = LocalContext.current
    if (m.kind == MessageKind.SYSTEM) {
        Text(
            stringResource(if (m.text == "group_created") R.string.sys_group_created else R.string.sys_group_invited),
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().padding(8.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        return
    }
    val mine = m.outgoing
    if (m.kind == MessageKind.STICKER) {
        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
            senderLabel?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = Ember) }
            Box(Modifier.combinedClickable(onClick = {}, onLongClick = onLongPress)) { Sticker(m.text ?: "", 132.dp, animated = true) }
            ReactionsRow(reactions, myId, mine)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(clockTime(context, m.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (mine) StatusIcon(m.status)
            }
        }
        return
    }
    if (m.kind == MessageKind.NUDGE) {
        Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
            Text(
                if (mine) stringResource(R.string.nudge_sent) else stringResource(R.string.nudge_received, senderLabel ?: stringResource(R.string.they)),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.glass(RoundedCornerShape(20.dp)).padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
        return
    }
    val shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomStart = if (mine) 22.dp else 6.dp, bottomEnd = if (mine) 6.dp else 22.dp)
    Column(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
        Column(
            Modifier.widthIn(max = 290.dp)
                .clip(shape).combinedClickable(onClick = {}, onLongClick = onLongPress)
                .then(if (mine) Modifier.clip(shape).background(AccentGradient) else Modifier.glass(shape))
                .padding(horizontal = 14.dp, vertical = 9.dp),
        ) {
            senderLabel?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = Ember) }
            m.replyPreview?.let { ReplyQuote(it, mine) }
            if (m.kind == MessageKind.FILE) {
                if (transfer != null) FileContent(transfer) else Text(stringResource(R.string.attachment))
                m.text?.takeIf { it.isNotBlank() }?.let { Text(it, modifier = Modifier.padding(top = 4.dp)) }
            } else {
                Text(m.text ?: "", style = MaterialTheme.typography.bodyLarge, color = Color.White)
            }
            Row(Modifier.align(Alignment.End).padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!mine && m.hops > 1) Text(stringResource(R.string.via_hops, m.hops), style = MaterialTheme.typography.labelSmall, color = Amber)
                Text(clockTime(context, m.createdAt), style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.7f))
                if (mine) StatusIcon(m.status, tint = Color.White.copy(alpha = 0.8f))
            }
        }
        ReactionsRow(reactions, myId, mine)
    }
}

@Composable
private fun FileContent(t: TransferEntity) {
    val context = LocalContext.current
    val complete = t.status == TransferStatus.COMPLETE
    val file = File(t.localPath)
    val kind = FileKind.of(t.kind)
    if (kind == FileKind.IMAGE && (complete || t.outgoing)) {
        val bmp by produceState<ImageBitmap?>(null, t.localPath, complete) { value = withContext(Dispatchers.IO) { decodeThumb(file) } }
        bmp?.let {
            Image(it, t.fileName, contentScale = ContentScale.Crop,
                modifier = Modifier.size(240.dp, 180.dp).clip(RoundedCornerShape(12.dp)).clickable { openFile(context, t) })
        }
    } else if ((kind == FileKind.AUDIO || kind == FileKind.PUSH_TO_TALK) && complete) {
        var playing by remember { mutableStateOf(VoicePlayer.playingPath == t.localPath) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { VoicePlayer.toggle(t.localPath) { playing = false }; playing = VoicePlayer.playingPath == t.localPath }) {
                Icon(if (playing) Icons.Filled.Stop else Icons.Filled.PlayArrow, stringResource(R.string.play))
            }
            Text(stringResource(if (kind == FileKind.PUSH_TO_TALK) R.string.walkie_clip else R.string.voice_message), style = MaterialTheme.typography.bodyMedium)
        }
    } else {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable(enabled = complete) { openFile(context, t) }) {
            Icon(if (kind == FileKind.VIDEO) Icons.Filled.Videocam else Icons.Filled.Description, null, Modifier.size(32.dp))
            Spacer(Modifier.size(8.dp))
            Column {
                Text(t.fileName, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                Text(formatBytes(t.size), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    TransferProgress(t)
}

@Composable
fun TransferProgress(t: TransferEntity) {
    when (t.status) {
        TransferStatus.IN_PROGRESS -> {
            val p = if (t.chunkCount == 0) 1f else t.doneChunks.toFloat() / t.chunkCount
            LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
            Text(
                stringResource(if (t.outgoing) R.string.transfer_sending else R.string.transfer_receiving, (p * 100).toInt()),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TransferStatus.FAILED -> Text(stringResource(R.string.transfer_failed), color = Emergency, style = MaterialTheme.typography.labelSmall)
        TransferStatus.CORRUPT -> Text(stringResource(R.string.transfer_corrupt), color = Emergency, style = MaterialTheme.typography.labelSmall)
        else -> Unit
    }
}

private fun decodeThumb(file: File): ImageBitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    var sample = 1
    while (bounds.outWidth / sample > 720 || bounds.outHeight / sample > 720) sample *= 2
    BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
}.getOrNull()

fun openFile(context: Context, t: TransferEntity) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", File(t.localPath))
    val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, t.mimeType).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try { context.startActivity(intent) } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, R.string.no_app_to_open, Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun timerLabel(seconds: Long): String =
    if (seconds <= 0) stringResource(R.string.timer_set_off) else stringResource(R.string.timer_set, shortDuration(seconds))

private fun shortDuration(s: Long): String = when {
    s >= 604_800 -> "${s / 604_800}w"
    s >= 86_400 -> "${s / 86_400}d"
    s >= 3600 -> "${s / 3600}h"
    else -> "${s / 60}m"
}
