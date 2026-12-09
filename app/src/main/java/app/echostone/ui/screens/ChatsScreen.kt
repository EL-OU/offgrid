package app.echostone.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.echostone.R
import app.echostone.data.ConversationSummary
import app.echostone.data.db.MessageKind
import app.echostone.ui.art.Sticker
import app.echostone.ui.components.RingAvatar
import app.echostone.ui.components.SegmentedPills
import app.echostone.ui.components.StatusIcon
import app.echostone.ui.components.relativeTime
import app.echostone.ui.theme.AccentGradient
import app.echostone.ui.theme.Gold
import app.echostone.ui.theme.Moss
import app.echostone.ui.theme.Muted
import app.echostone.ui.vm.ChatsViewModel
import app.echostone.ui.vm.appViewModel

@Composable
fun ChatsScreen(modifier: Modifier, onOpen: (String) -> Unit) {
    val vm = appViewModel { ChatsViewModel(it) }
    val conversations by vm.conversations.collectAsStateWithLifecycle()
    val neighbors by vm.neighbors.collectAsStateWithLifecycle()
    val online = remember(neighbors) { neighbors.map { "d:${it.nodeId.hex}" }.toSet() }
    var filter by rememberSaveable { mutableIntStateOf(0) }
    val shown = when (filter) {
        1 -> conversations.filter { it.unread > 0 }
        2 -> conversations.filter { it.isRequest }
        else -> conversations
    }
    // Story-style row: people in radio range first, then recent private chats.
    val people = remember(neighbors, conversations) {
        val near = neighbors.map { Triple("d:${it.nodeId.hex}", it.displayName ?: "#${it.nodeId.short}", true) }
        val recent = conversations.filter { !it.isGroup && it.id !in near.map { n -> n.first } }.map { Triple(it.id, it.title, false) }
        (near + recent).take(12)
    }

    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 12.dp)) {
        if (people.isNotEmpty()) item {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.padding(top = 6.dp, bottom = 14.dp)) {
                items(people, key = { it.first }) { (cid, name, active) ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(68.dp).clickable { onOpen(cid) }) {
                        RingAvatar(cid, name, 64.dp, active = active)
                        Spacer(Modifier.height(6.dp))
                        Text(name.split(" ").first(), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = if (active) MaterialTheme.colorScheme.onSurface else Muted)
                    }
                }
            }
        }
        item {
            Box(Modifier.fillMaxWidth().padding(bottom = 10.dp), contentAlignment = Alignment.Center) {
                SegmentedPills(
                    listOf(
                        stringResource(R.string.pill_inbox) + " " + conversations.size,
                        stringResource(R.string.pill_unread),
                        stringResource(R.string.pill_requests),
                    ),
                    filter, { filter = it },
                )
            }
        }
        if (shown.isEmpty()) item {
            Column(Modifier.fillMaxWidth().padding(top = 40.dp, start = 40.dp, end = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Sticker("pebble_echo", 130.dp)
                Text(stringResource(R.string.chats_empty_title), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                Spacer(Modifier.size(6.dp))
                Text(stringResource(R.string.chats_empty_body), color = Muted, textAlign = TextAlign.Center)
            }
        }
        items(shown, key = { it.id }) { c -> ConversationRow(c, c.id in online) { onOpen(c.id) } }
    }
}

@Composable
private fun ConversationRow(c: ConversationSummary, online: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        RingAvatar(c.id, c.title, 58.dp, active = online, group = c.isGroup)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(c.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (c.verified) { Spacer(Modifier.width(4.dp)); Icon(Icons.Filled.VerifiedUser, null, Modifier.size(14.dp), tint = Moss) }
                if (c.isRequest) {
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.request_badge), color = Gold, style = MaterialTheme.typography.labelSmall)
                }
            }
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (c.lastOutgoing) StatusIcon(c.lastStatus)
                Text(
                    previewText(c), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
                    color = if (c.unread > 0) MaterialTheme.colorScheme.onSurface else Muted,
                    fontWeight = if (c.unread > 0) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(relativeTime(c.lastAt), style = MaterialTheme.typography.labelSmall, color = Muted)
            Spacer(Modifier.height(6.dp))
            if (c.unread > 0) {
                Box(Modifier.widthIn(min = 22.dp).height(22.dp).clip(CircleShape).background(AccentGradient).padding(horizontal = 6.dp),
                    contentAlignment = Alignment.Center) {
                    Text("${c.unread}", style = MaterialTheme.typography.labelSmall, color = androidx.compose.ui.graphics.Color.White)
                }
            } else Spacer(Modifier.height(22.dp))
        }
    }
}

@Composable
private fun previewText(c: ConversationSummary): String = when (c.lastKind) {
    MessageKind.FILE -> "📎 " + (c.lastText ?: stringResource(R.string.attachment))
    MessageKind.STICKER -> "🪨 " + (app.echostone.ui.art.StickerPack.get(c.lastText ?: "")?.let { stringResource(it.label) } ?: stringResource(R.string.stickers))
    MessageKind.NUDGE -> "👋 " + stringResource(R.string.nudge)
    MessageKind.SYSTEM -> stringResource(if (c.lastText == "group_created") R.string.sys_group_created else R.string.sys_group_invited)
    else -> c.lastText ?: ""
}
