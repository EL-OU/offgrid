package app.echostone.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Badge
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.echostone.R
import app.echostone.data.ConversationSummary
import app.echostone.data.db.MessageKind
import app.echostone.ui.components.Avatar
import app.echostone.ui.components.StatusIcon
import app.echostone.ui.components.relativeTime
import app.echostone.ui.theme.Amber
import app.echostone.ui.theme.Signal
import app.echostone.ui.vm.ChatsViewModel
import app.echostone.ui.vm.appViewModel

@Composable
fun ChatsScreen(modifier: Modifier, onOpen: (String) -> Unit, onNewGroup: () -> Unit, onAddContact: () -> Unit) {
    val vm = appViewModel { ChatsViewModel(it) }
    val conversations by vm.conversations.collectAsStateWithLifecycle()
    val neighbors by vm.neighbors.collectAsStateWithLifecycle()
    val online = remember(neighbors) { neighbors.map { "d:${it.nodeId.hex}" }.toSet() }
    var menu by remember { mutableStateOf(false) }

    Box(modifier.fillMaxSize()) {
        if (conversations.isEmpty()) {
            Column(Modifier.align(Alignment.Center).padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.chats_empty_title), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.chats_empty_body), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                items(conversations, key = { it.id }) { c -> ConversationRow(c, c.id in online) { onOpen(c.id) } }
            }
        }
        Box(Modifier.align(Alignment.BottomEnd).padding(20.dp)) {
            FloatingActionButton(onClick = { menu = true }) { Icon(Icons.Filled.Add, stringResource(R.string.new_chat)) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text(stringResource(R.string.add_contact)) }, leadingIcon = { Icon(Icons.Filled.PersonAdd, null) },
                    onClick = { menu = false; onAddContact() })
                DropdownMenuItem(text = { Text(stringResource(R.string.new_group)) }, leadingIcon = { Icon(Icons.Filled.GroupAdd, null) },
                    onClick = { menu = false; onNewGroup() })
            }
        }
    }
}

@Composable
private fun ConversationRow(c: ConversationSummary, online: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box {
            Avatar(c.id, c.title, group = c.isGroup)
            if (online) Surface(Modifier.size(12.dp).align(Alignment.BottomEnd), shape = androidx.compose.foundation.shape.CircleShape, color = Signal) {}
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(c.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (c.verified) { Spacer(Modifier.width(4.dp)); Icon(Icons.Filled.VerifiedUser, null, Modifier.size(14.dp), tint = Signal) }
                if (c.isRequest) {
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.request_badge), color = Amber, style = MaterialTheme.typography.labelSmall)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (c.lastOutgoing) StatusIcon(c.lastStatus)
                Text(
                    previewText(c), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (c.unread > 0) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(relativeTime(c.lastAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (c.unread > 0) { Spacer(Modifier.size(4.dp)); Badge(containerColor = MaterialTheme.colorScheme.primary) { Text("${c.unread}") } }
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
