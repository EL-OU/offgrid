package app.echostone.ui.features

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Poll
import androidx.compose.material.icons.filled.Reply
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.echostone.R
import app.echostone.core.protocol.Content
import app.echostone.core.protocol.Games
import app.echostone.data.db.GameEntity
import app.echostone.data.db.MeetPointEntity
import app.echostone.data.db.PollEntity
import app.echostone.data.db.ReactionEntity
import app.echostone.data.db.TodoEntity
import app.echostone.data.db.VoteEntity
import app.echostone.ui.components.glass
import app.echostone.ui.theme.AccentGradient
import app.echostone.ui.theme.Cyan
import app.echostone.ui.theme.GlassBorder
import app.echostone.ui.theme.Gold
import app.echostone.ui.theme.Indigo
import app.echostone.ui.theme.Muted
import app.echostone.ui.theme.Rose

val QuickReactions = listOf("❤️", "😂", "👍", "🔥", "😮", "🙏")

// ------------------------------------------------------------------ message actions

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MessageActionsSheet(myReaction: String?, canCopy: Boolean, onReact: (String) -> Unit, onReply: () -> Unit, onCopy: () -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            QuickReactions.forEach { e ->
                Box(
                    Modifier.size(50.dp).clip(CircleShape)
                        .background(if (e == myReaction) Indigo.copy(alpha = 0.5f) else Color.White.copy(alpha = 0.06f))
                        .clickable { onReact(if (e == myReaction) "" else e) },
                    contentAlignment = Alignment.Center,
                ) { Text(e, fontSize = 24.sp) }
            }
        }
        Spacer(Modifier.height(12.dp))
        SheetRow(Icons.Filled.Reply, stringResource(R.string.act_reply), onReply)
        if (canCopy) SheetRow(Icons.Filled.ContentCopy, stringResource(R.string.act_copy), onCopy)
        SheetRow(Icons.Filled.Delete, stringResource(R.string.act_delete_me), onDelete, tint = Rose)
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
fun SheetRow(icon: ImageVector, label: String, onClick: () -> Unit, tint: Color = MaterialTheme.colorScheme.onSurface, sub: String? = null) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.07f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(16.dp))
        Column {
            Text(label, color = tint, style = MaterialTheme.typography.titleMedium)
            sub?.let { Text(it, color = Muted, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

/** Reaction chips under a bubble, e.g. "❤️ 2  🔥 1". */
@Composable
fun ReactionsRow(reactions: List<ReactionEntity>, myId: String, alignEnd: Boolean) {
    if (reactions.isEmpty()) return
    val groups = reactions.groupBy { it.emoji }
    Row(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        groups.forEach { (emoji, list) ->
            val mine = list.any { it.nodeId == myId }
            Text(
                "$emoji ${list.size}", fontSize = 13.sp,
                modifier = Modifier.clip(RoundedCornerShape(12.dp))
                    .background(if (mine) Indigo.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.1f))
                    .border(1.dp, GlassBorder, RoundedCornerShape(12.dp)).padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
    }
}

@Composable
fun ReplyQuote(preview: String, onDark: Boolean) {
    Row(Modifier.padding(bottom = 6.dp).clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = if (onDark) 0.18f else 0.25f))) {
        Box(Modifier.width(3.dp).height(36.dp).background(Cyan))
        Text(preview, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.8f), modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
    }
}

// ------------------------------------------------------------------ "+" menu

enum class PlusAction { FILE, POLL, TODO, GAME, MEET, LOCATION, ANNOUNCE, TIMER }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlusSheet(isGroup: Boolean, onPick: (PlusAction) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
        SheetRow(Icons.Filled.AttachFile, stringResource(R.string.plus_file), { onPick(PlusAction.FILE) }, sub = stringResource(R.string.plus_file_sub))
        SheetRow(Icons.Filled.Poll, stringResource(R.string.plus_poll), { onPick(PlusAction.POLL) }, sub = stringResource(R.string.plus_poll_sub))
        SheetRow(Icons.Filled.Checklist, stringResource(R.string.plus_todo), { onPick(PlusAction.TODO) }, sub = stringResource(R.string.plus_todo_sub))
        SheetRow(Icons.Filled.SportsEsports, stringResource(R.string.plus_game), { onPick(PlusAction.GAME) }, sub = stringResource(R.string.plus_game_sub))
        SheetRow(Icons.Filled.Place, stringResource(R.string.plus_meet), { onPick(PlusAction.MEET) }, sub = stringResource(R.string.plus_meet_sub))
        SheetRow(Icons.Filled.MyLocation, stringResource(R.string.plus_location), { onPick(PlusAction.LOCATION) }, sub = stringResource(R.string.plus_location_sub))
        if (isGroup) SheetRow(Icons.Filled.Campaign, stringResource(R.string.plus_announce), { onPick(PlusAction.ANNOUNCE) }, sub = stringResource(R.string.plus_announce_sub))
        SheetRow(Icons.Filled.Timer, stringResource(R.string.plus_timer), { onPick(PlusAction.TIMER) }, sub = stringResource(R.string.plus_timer_sub))
        Spacer(Modifier.height(24.dp))
    }
}

// ------------------------------------------------------------------ dialogs

@Composable
fun TextInputDialog(title: String, label: String, confirm: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit, minLines: Int = 1) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(title) },
        text = { OutlinedTextField(text, { text = it.take(500) }, label = { Text(label) }, minLines = minLines, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { TextButton(onClick = { onConfirm(text) }, enabled = text.isNotBlank()) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun CreatePollDialog(onCreate: (String, List<String>) -> Unit, onDismiss: () -> Unit) {
    var q by remember { mutableStateOf("") }
    val opts = remember { mutableStateListOf("", "") }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(stringResource(R.string.plus_poll)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(q, { q = it.take(200) }, label = { Text(stringResource(R.string.poll_question)) }, modifier = Modifier.fillMaxWidth())
                opts.forEachIndexed { i, o ->
                    OutlinedTextField(o, { opts[i] = it.take(80) }, label = { Text(stringResource(R.string.poll_option, i + 1)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                if (opts.size < 6) TextButton(onClick = { opts.add("") }) { Text("+ " + stringResource(R.string.poll_add_option)) }
            }
        },
        confirmButton = { TextButton(onClick = { onCreate(q, opts.toList()) }, enabled = q.isNotBlank() && opts.count { it.isNotBlank() } >= 2) { Text(stringResource(R.string.create)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun ChoiceDialog(title: String, choices: List<Pair<String, () -> Unit>>, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(title) },
        text = {
            Column {
                choices.forEach { (label, action) ->
                    Text(label, style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { action(); onDismiss() }.padding(14.dp))
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

// ------------------------------------------------------------------ cards

@Composable
fun FeatureCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.widthIn(max = 300.dp).fillMaxWidth().glass(RoundedCornerShape(24.dp), strong = true).padding(14.dp)) { content() }
}

@Composable
fun CardTitle(icon: ImageVector, title: String, sub: String? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(32.dp).clip(CircleShape).background(AccentGradient), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            sub?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = Muted) }
        }
    }
    Spacer(Modifier.height(10.dp))
}

@Composable
fun PollCard(poll: PollEntity, options: List<String>, votes: List<VoteEntity>, myId: String, onVote: (Int) -> Unit) {
    val total = votes.size
    val mine = votes.firstOrNull { it.nodeId == myId }?.option
    FeatureCard {
        CardTitle(Icons.Filled.Poll, poll.question, stringResource(R.string.poll_votes, total))
        options.forEachIndexed { i, o ->
            val count = votes.count { it.option == i }
            val frac = if (total == 0) 0f else count.toFloat() / total
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(14.dp)).clickable { onVote(i) }
                .background(if (mine == i) Indigo.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.05f)).padding(10.dp)) {
                Row {
                    Text((if (mine == i) "✓ " else "") + o, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text("$count", style = MaterialTheme.typography.labelLarge, color = Cyan)
                }
                LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp).height(4.dp).clip(CircleShape),
                    color = Cyan, trackColor = Color.White.copy(alpha = 0.08f))
            }
        }
    }
}

@Composable
fun TodoCard(todo: TodoEntity, items: List<Content.TodoItem>, onToggle: (String) -> Unit, onAdd: (String) -> Unit) {
    var adding by remember { mutableStateOf(false) }
    val done = items.count { it.done }
    FeatureCard {
        CardTitle(Icons.Filled.Checklist, todo.title, stringResource(R.string.todo_progress, done, items.size))
        items.forEach { it ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onToggle(it.id) }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(if (it.done) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank, null, tint = if (it.done) Cyan else Muted)
                Spacer(Modifier.width(8.dp))
                Text(it.text, style = MaterialTheme.typography.bodyMedium, color = if (it.done) Muted else MaterialTheme.colorScheme.onSurface,
                    textDecoration = if (it.done) androidx.compose.ui.text.style.TextDecoration.LineThrough else null)
            }
        }
        TextButton(onClick = { adding = true }) { Text("+ " + stringResource(R.string.todo_add)) }
    }
    if (adding) TextInputDialog(stringResource(R.string.todo_add), stringResource(R.string.todo_item), stringResource(R.string.add),
        onConfirm = { onAdd(it); adding = false }, onDismiss = { adding = false })
}

@Composable
fun GameCard(game: GameEntity, myId: String, names: Map<String, String>, onCell: (Int) -> Unit, onRps: (Char) -> Unit) {
    FeatureCard {
        if (game.type == Games.TIC_TAC_TOE) {
            val myMark = if (game.creator == myId) 'X' else 'O'
            val winner = Games.tttWinner(game.state)
            val status = when {
                winner == '=' -> stringResource(R.string.game_draw)
                winner != null -> if (winner == myMark) stringResource(R.string.game_you_won) else stringResource(R.string.game_they_won)
                Games.tttTurn(game.state) == myMark -> stringResource(R.string.game_your_turn)
                else -> stringResource(R.string.game_their_turn)
            }
            CardTitle(Icons.Filled.SportsEsports, stringResource(R.string.game_ttt), status)
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (r in 0..2) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (c in 0..2) {
                        val i = r * 3 + c
                        val ch = game.state[i]
                        Box(
                            Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.07f))
                                .clickable(enabled = ch == '.' && winner == null) { onCell(i) },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (ch != '.') Text(ch.toString(), fontSize = 30.sp, fontWeight = FontWeight.Bold, color = if (ch == 'X') Cyan else Rose)
                        }
                    }
                }
            }
        } else {
            val (a, b) = game.state.split(":").let { it[0] to it.getOrElse(1) { "-" } }
            val iAmCreator = game.creator == myId
            val mine = if (iAmCreator) a else b
            val theirs = if (iAmCreator) b else a
            val emoji = mapOf("r" to "✊", "p" to "✋", "s" to "✌️")
            val status = when {
                mine != "-" && theirs != "-" -> when (app.echostone.core.protocol.Games.rpsWinner(mine[0], theirs[0])) {
                    0 -> stringResource(R.string.game_draw) + "  ${emoji[mine]} vs ${emoji[theirs]}"
                    1 -> stringResource(R.string.game_you_won) + "  ${emoji[mine]} vs ${emoji[theirs]}"
                    else -> stringResource(R.string.game_they_won) + "  ${emoji[mine]} vs ${emoji[theirs]}"
                }
                mine != "-" -> stringResource(R.string.game_waiting)
                else -> stringResource(R.string.game_pick)
            }
            CardTitle(Icons.Filled.SportsEsports, stringResource(R.string.game_rps), status)
            if (mine == "-") Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                listOf('r', 'p', 's').forEach { ch ->
                    Box(Modifier.size(64.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.08f)).clickable { onRps(ch) },
                        contentAlignment = Alignment.Center) { Text(emoji[ch.toString()]!!, fontSize = 30.sp) }
                }
            }
        }
    }
}

@Composable
fun MeetCard(meet: MeetPointEntity, distanceText: String?, bearingDeg: Float?, onOpen: () -> Unit) {
    FeatureCard(Modifier.clickable(onClick = onOpen)) {
        val ctx = androidx.compose.ui.platform.LocalContext.current
        CardTitle(Icons.Filled.Place, meet.label, meet.meetAt?.let { stringResource(R.string.meet_at, app.echostone.ui.components.clockTime(ctx, it)) })
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(52.dp).clip(CircleShape).background(AccentGradient), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Navigation, null, tint = Color.White, modifier = Modifier.size(28.dp).rotate(bearingDeg ?: 0f))
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text(distanceText ?: stringResource(R.string.meet_locating), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.meet_tap), style = MaterialTheme.typography.labelSmall, color = Muted)
            }
        }
    }
}

@Composable
fun AnnouncementCard(text: String, readCount: Int, mine: Boolean, author: String?) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(
        androidx.compose.ui.graphics.Brush.linearGradient(listOf(Gold.copy(alpha = 0.22f), Rose.copy(alpha = 0.15f)))).border(1.dp, Gold.copy(alpha = 0.4f), RoundedCornerShape(24.dp)).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Campaign, null, tint = Gold)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.announcement) + (author?.let { " · $it" } ?: ""), style = MaterialTheme.typography.labelLarge, color = Gold)
        }
        Spacer(Modifier.height(6.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge)
        if (mine) Text(stringResource(R.string.announcement_seen, readCount), style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 6.dp))
    }
}
