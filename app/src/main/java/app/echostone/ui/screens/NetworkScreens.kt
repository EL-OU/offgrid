package app.echostone.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.echostone.R
import app.echostone.core.crypto.NodeId
import app.echostone.ui.components.Dot
import app.echostone.ui.components.InfoCard
import app.echostone.ui.components.SectionHeader
import app.echostone.ui.components.StatTile
import app.echostone.ui.components.formatBytes
import app.echostone.ui.components.transportLabel
import app.echostone.ui.components.transportStateColor
import app.echostone.ui.components.transportStateLabel
import app.echostone.ui.theme.Amber
import app.echostone.ui.theme.Signal
import app.echostone.ui.vm.NetworkViewModel
import app.echostone.ui.vm.appViewModel
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

@Composable
fun NetworkScreen(modifier: Modifier, onOpenMap: () -> Unit, onOpenFiles: () -> Unit) {
    val vm = appViewModel { NetworkViewModel(it) }
    val statuses by vm.statuses.collectAsStateWithLifecycle()
    val neighbors by vm.neighbors.collectAsStateWithLifecycle()
    val topology by vm.topology.collectAsStateWithLifecycle()
    val stats by vm.stats.collectAsStateWithLifecycle()
    val nearby by vm.nearbyCount.collectAsStateWithLifecycle()

    LazyColumn(modifier.fillMaxSize()) {
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("${maxOf(nearby, neighbors.size)}", stringResource(R.string.stat_nearby), Modifier.weight(1f))
                StatTile("${neighbors.size}", stringResource(R.string.stat_connected), Modifier.weight(1f), accent = Signal)
                StatTile("${topology.nodes.size}", stringResource(R.string.stat_known_nodes), Modifier.weight(1f), accent = Amber)
            }
        }
        item { SectionHeader(stringResource(R.string.communication_methods)) }
        statuses.forEach { s ->
            item(key = s.kind.name) {
                InfoCard {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Dot(transportStateColor(s.state), 10.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(transportLabel(s.kind), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        Text(transportStateLabel(s.state), style = MaterialTheme.typography.bodyMedium, color = transportStateColor(s.state))
                    }
                    Text(
                        stringResource(R.string.transport_discovered, s.discovered) + (s.detail?.let { "\n$it" } ?: ""),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp, start = 20.dp),
                    )
                }
            }
        }
        item { SectionHeader(stringResource(R.string.traffic)) }
        item {
            val st = stats
            InfoCard {
                if (st == null) Text(stringResource(R.string.loading)) else {
                    StatLine(R.string.stat_received, "${st.packetsReceived}")
                    StatLine(R.string.stat_relayed, "${st.packetsRelayed}")
                    StatLine(R.string.stat_duplicates, "${st.duplicatesDropped}")
                    StatLine(R.string.stat_rejected, "${st.packetsRejected}")
                    StatLine(R.string.stat_bytes, "${formatBytes(st.bytesSent)} ↑  ${formatBytes(st.bytesReceived)} ↓")
                    StatLine(R.string.stat_stored, "${st.storedPackets} · ${formatBytes(st.storedBytes)}")
                }
            }
        }
        item {
            NavRow(Icons.Filled.AccountTree, R.string.mesh_map, onOpenMap)
            NavRow(Icons.Filled.Folder, R.string.file_transfers, onOpenFiles)
            Text(
                stringResource(R.string.stats_honesty), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(20.dp),
            )
        }
    }
}

@Composable
private fun StatLine(label: Int, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(stringResource(label), modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun NavRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: Int, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(16.dp))
        Text(stringResource(label), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
    }
}

/** Live map of the mesh as this phone knows it: itself, direct links, and nodes learned from announces. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MeshMapScreen(onBack: () -> Unit) {
    val vm = appViewModel { NetworkViewModel(it) }
    val topology by vm.topology.collectAsStateWithLifecycle()
    val names by vm.names.collectAsStateWithLifecycle()
    val measurer = rememberTextMeasurer()
    val primary = MaterialTheme.colorScheme.primary
    val outline = MaterialTheme.colorScheme.outline
    val onSurface = MaterialTheme.colorScheme.onSurface
    val me = stringResource(R.string.you)

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.mesh_map)) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
        )
    }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            Canvas(Modifier.fillMaxWidth().weight(1f).padding(16.dp)) {
                val center = Offset(size.width / 2, size.height / 2)
                val maxR = min(size.width, size.height) / 2 - 40f
                val byHops = topology.nodes.groupBy { it.hops.coerceIn(1, 4) }
                val ringCount = (byHops.keys.maxOrNull() ?: 1)
                val pos = HashMap<NodeId, Offset>()
                pos[topology.self] = center
                for ((hops, list) in byHops) {
                    val r = maxR * hops / ringCount
                    drawCircle(outline.copy(alpha = 0.25f), r, center, style = Stroke(1.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f))))
                    list.sortedBy { it.id.hex }.forEachIndexed { i, n ->
                        val a = 2 * PI * i / list.size - PI / 2 + hops * 0.4
                        pos[n.id] = Offset(center.x + (r * cos(a)).toFloat(), center.y + (r * sin(a)).toFloat())
                    }
                }
                for ((a, b) in topology.edges) {
                    val pa = pos[a] ?: continue; val pb = pos[b] ?: continue
                    val direct = a == topology.self || b == topology.self
                    drawLine(if (direct) primary else Amber.copy(alpha = 0.6f), pa, pb, strokeWidth = if (direct) 4f else 2f)
                }
                drawCircle(primary, 22f, center)
                drawText(measurer, me, center + Offset(-20f, 28f), TextStyle(color = onSurface, fontSize = 12.sp))
                for (n in topology.nodes) {
                    val p = pos[n.id] ?: continue
                    drawCircle(if (n.isNeighbor) Signal else Amber, 14f, p)
                    val label = (names[n.id.hex] ?: n.name ?: "#${n.id.short}").take(14)
                    drawText(measurer, label, p + Offset(-30f, 18f), TextStyle(color = onSurface, fontSize = 11.sp))
                }
            }
            Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Dot(Signal); Text(stringResource(R.string.legend_direct), style = MaterialTheme.typography.bodyMedium)
                Dot(Amber); Text(stringResource(R.string.legend_multihop), style = MaterialTheme.typography.bodyMedium)
            }
            Text(
                if (topology.nodes.isEmpty()) stringResource(R.string.map_empty) else stringResource(R.string.map_note),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
            )
        }
    }
}

