package app.echostone.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.echostone.R
import app.echostone.core.protocol.FileKind
import app.echostone.data.db.TransferStatus
import app.echostone.ui.components.formatBytes
import app.echostone.ui.components.relativeTime
import app.echostone.ui.vm.FilesViewModel
import app.echostone.ui.vm.appViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilesScreen(onBack: () -> Unit) {
    val vm = appViewModel { FilesViewModel(it) }
    val transfers by vm.transfers.collectAsStateWithLifecycle()
    val names by vm.names.collectAsStateWithLifecycle()
    val context = LocalContext.current
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.file_transfers)) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
        )
    }) { padding ->
        if (transfers.isEmpty()) {
            Text(stringResource(R.string.files_empty), Modifier.padding(padding).padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LazyColumn(Modifier.padding(padding).fillMaxSize()) {
            items(transfers, key = { it.transferId }) { t ->
                Row(
                    Modifier.fillMaxWidth().clickable(enabled = t.status == TransferStatus.COMPLETE) { openFile(context, t) }.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        when (FileKind.of(t.kind)) {
                            FileKind.IMAGE -> Icons.Filled.Image; FileKind.VIDEO -> Icons.Filled.Videocam
                            FileKind.AUDIO, FileKind.PUSH_TO_TALK -> Icons.Filled.Audiotrack; FileKind.DOCUMENT -> Icons.Filled.Description
                        },
                        null, tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(t.fileName, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                        val who = names[t.peerNodeId] ?: "#${t.peerNodeId.take(8)}"
                        Text(
                            stringResource(if (t.outgoing) R.string.file_to else R.string.file_from, who) + " · ${formatBytes(t.size)} · ${relativeTime(t.createdAt)}",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TransferProgress(t)
                    }
                }
            }
        }
    }
}
