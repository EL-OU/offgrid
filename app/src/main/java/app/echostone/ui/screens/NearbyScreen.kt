package app.echostone.ui.screens

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.echostone.R
import app.echostone.core.mesh.TransportKind
import app.echostone.transport.TransportState
import app.echostone.ui.components.Avatar
import app.echostone.ui.components.Dot
import app.echostone.ui.components.InfoCard
import app.echostone.ui.components.QualityBars
import app.echostone.ui.components.SectionHeader
import app.echostone.ui.components.StatTile
import app.echostone.ui.components.qualityLabel
import app.echostone.ui.components.relativeTime
import app.echostone.ui.components.transportLabel
import app.echostone.ui.theme.Amber
import app.echostone.ui.theme.Signal
import app.echostone.ui.vm.NearbyViewModel
import app.echostone.ui.vm.appViewModel

@Composable
fun NearbyScreen(modifier: Modifier, onOpenChat: (String) -> Unit, onOutdoor: () -> Unit = {}) {
    val vm = appViewModel { NearbyViewModel(it) }
    val context = LocalContext.current
    val neighbors by vm.neighbors.collectAsStateWithLifecycle()
    val reachable by vm.reachable.collectAsStateWithLifecycle()
    val requests by vm.requests.collectAsStateWithLifecycle()
    val nearby by vm.nearbyCount.collectAsStateWithLifecycle()
    val statuses by vm.statuses.collectAsStateWithLifecycle()
    val ble = statuses.firstOrNull { it.kind == TransportKind.BLE }

    LazyColumn(modifier.fillMaxSize()) {
        item {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(24.dp))
                    .background(app.echostone.ui.theme.AccentGradient).clickable(onClick = onOutdoor).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("🧭", style = MaterialTheme.typography.headlineSmall)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(stringResource(R.string.outdoor_tools), style = MaterialTheme.typography.titleMedium, color = androidx.compose.ui.graphics.Color.White)
                    Text(stringResource(R.string.outdoor_tools_sub), style = MaterialTheme.typography.bodyMedium, color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.85f))
                }
                Text("›", style = MaterialTheme.typography.headlineSmall, color = androidx.compose.ui.graphics.Color.White)
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("${maxOf(nearby, neighbors.size)}", stringResource(R.string.stat_nearby), Modifier.weight(1f))
                StatTile("${neighbors.size}", stringResource(R.string.stat_connected), Modifier.weight(1f), accent = Signal)
                StatTile("${reachable.size}", stringResource(R.string.stat_reachable), Modifier.weight(1f), accent = Amber)
            }
        }
        if (ble?.state == TransportState.RADIO_OFF) item {
            InfoCard(containerColor = MaterialTheme.colorScheme.errorContainer) {
                Text(stringResource(R.string.bluetooth_off), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.size(8.dp))
                Button(onClick = { runCatching { context.startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }) {
                    Text(stringResource(R.string.turn_on_bluetooth))
                }
            }
        }
        if (requests.isNotEmpty()) {
            item { SectionHeader(stringResource(R.string.connection_requests)) }
            items(requests, key = { it.identity.nodeId.hex }) { r ->
                InfoCard {
                    Text(r.name ?: "#${r.identity.nodeId.short}", style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.wants_to_connect_via, transportLabel(r.transport)), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 8.dp)) {
                        Button(onClick = { vm.answer(r, true) }) { Text(stringResource(R.string.accept)) }
                        OutlinedButton(onClick = { vm.answer(r, false) }) { Text(stringResource(R.string.reject)) }
                    }
                }
            }
        }
        item { SectionHeader(stringResource(R.string.connected_now)) }
        if (neighbors.isEmpty()) item {
            Text(
                stringResource(R.string.no_neighbors), color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }
        items(neighbors, key = { it.nodeId.hex }) { n ->
            val label = n.displayName ?: "#${n.nodeId.short}"
            Row(
                Modifier.fillMaxWidth().clickable { vm.openChat(n.nodeId, onOpenChat) }.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar("d:${n.nodeId.hex}", label)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(label, style = MaterialTheme.typography.titleMedium)
                    Text(
                        (n.status?.let { "$it · " } ?: "") + n.transports.map { transportLabel(it) }.joinToString(" + ") +
                            (n.rttMs?.let { " · $it ms" } ?: "") + (n.rssi?.let { " · $it dBm" } ?: ""),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    QualityBars(n.quality)
                    Text(qualityLabel(n.quality), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (reachable.isNotEmpty()) {
            item { SectionHeader(stringResource(R.string.reachable_through_mesh)) }
            items(reachable, key = { it.id.hex }) { n ->
                val label = n.name ?: "#${n.id.short}"
                Row(
                    Modifier.fillMaxWidth().clickable { vm.openChat(n.id, onOpenChat) }.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Avatar("d:${n.id.hex}", label, 40.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(label, style = MaterialTheme.typography.titleMedium)
                        Text((n.status?.let { "$it · " } ?: "") + stringResource(R.string.hops_seen, n.hops, relativeTime(n.lastSeen)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Dot(Amber)
                }
            }
        }
        item {
            Text(
                stringResource(R.string.range_disclaimer), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(20.dp),
            )
        }
    }
}
