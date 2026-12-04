package app.echostone.ui.components

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.echostone.R
import app.echostone.core.mesh.LinkQuality
import app.echostone.core.mesh.TransportKind
import app.echostone.data.db.MessageStatus
import app.echostone.transport.TransportState
import app.echostone.ui.theme.Amber
import app.echostone.ui.theme.Emergency
import app.echostone.ui.theme.Signal

/** Deterministic colour + initials on a pebble-shaped avatar (no photos are ever broadcast). */
@Composable
fun Avatar(seed: String, label: String, size: Dp = 44.dp, group: Boolean = false) {
    val palette = listOf(0xFFFFC83D, 0xFF9C8CFF, 0xFFCB63DA, 0xFFFF8F3F, 0xFF7FD3FF, 0xFF5EE0A6, 0xFFFF8FB8)
    val color = Color(palette[(seed.hashCode() and 0x7fffffff) % palette.size])
    val initials = label.trim().removePrefix("#").split(" ").filter { it.isNotBlank() }.take(2)
        .joinToString("") { it.take(1).uppercase() }.ifBlank { "?" }
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        androidx.compose.foundation.Canvas(Modifier.size(size)) {
            val c = androidx.compose.ui.geometry.Offset(this.size.width / 2, this.size.height / 2)
            val p = app.echostone.ui.art.stonePath(c, this.size.width * 0.96f, this.size.height * (if (group) 0.96f else 0.88f))
            drawPath(p, color.copy(alpha = 0.22f))
            drawPath(p, color.copy(alpha = 0.6f), style = androidx.compose.ui.graphics.drawscope.Stroke(this.size.width * 0.04f))
        }
        Text(initials, color = color, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.36f).sp)
    }
}

@Composable
fun StatusIcon(status: Int, tint: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    val (icon, color, desc) = when (status) {
        MessageStatus.QUEUED -> Triple(Icons.Filled.Schedule, tint, R.string.status_queued)
        MessageStatus.SENT -> Triple(Icons.Filled.Done, tint, R.string.status_sent)
        MessageStatus.DELIVERED -> Triple(Icons.Filled.DoneAll, Signal, R.string.status_delivered)
        MessageStatus.FAILED -> Triple(Icons.Filled.ErrorOutline, Emergency, R.string.status_failed)
        else -> return
    }
    Icon(icon, stringResource(desc), tint = color, modifier = Modifier.size(15.dp))
}

@Composable
fun QualityBars(quality: LinkQuality) {
    val level = when (quality) { LinkQuality.EXCELLENT -> 4; LinkQuality.GOOD -> 3; LinkQuality.FAIR -> 2; LinkQuality.POOR -> 1; LinkQuality.UNKNOWN -> 0 }
    val color = when (level) { 4, 3 -> Signal; 2 -> Amber; 1 -> Emergency; else -> MaterialTheme.colorScheme.outline }
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
        for (i in 1..4) {
            Box(
                Modifier.size(width = 4.dp, height = (4 + i * 3).dp).clip(RoundedCornerShape(1.dp))
                    .background(if (i <= level) color else MaterialTheme.colorScheme.outlineVariant),
            )
        }
    }
}

@Composable
fun qualityLabel(q: LinkQuality) = stringResource(
    when (q) {
        LinkQuality.EXCELLENT -> R.string.quality_excellent; LinkQuality.GOOD -> R.string.quality_good
        LinkQuality.FAIR -> R.string.quality_fair; LinkQuality.POOR -> R.string.quality_poor; LinkQuality.UNKNOWN -> R.string.quality_measuring
    },
)

@Composable
fun transportLabel(k: TransportKind) = stringResource(
    when (k) {
        TransportKind.BLE -> R.string.transport_ble; TransportKind.WIFI_DIRECT -> R.string.transport_wifi_direct
        TransportKind.WIFI_AWARE -> R.string.transport_wifi_aware; TransportKind.MEMORY -> R.string.transport_memory
    },
)

@Composable
fun transportStateLabel(s: TransportState) = stringResource(
    when (s) {
        TransportState.UNSUPPORTED -> R.string.tstate_unsupported; TransportState.DISABLED_BY_USER -> R.string.tstate_disabled
        TransportState.RADIO_OFF -> R.string.tstate_radio_off; TransportState.MISSING_PERMISSION -> R.string.tstate_permission
        TransportState.STARTING -> R.string.tstate_starting; TransportState.RUNNING -> R.string.tstate_running
        TransportState.ERROR -> R.string.tstate_error
    },
)

fun transportStateColor(s: TransportState): Color = when (s) {
    TransportState.RUNNING -> Signal
    TransportState.STARTING -> Amber
    TransportState.ERROR, TransportState.MISSING_PERMISSION, TransportState.RADIO_OFF -> Emergency
    else -> Color(0xFF6B7C88)
}

@Composable
fun Dot(color: Color, size: Dp = 8.dp) = Box(Modifier.size(size).clip(CircleShape).background(color))

@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 8.dp),
    )
}

@Composable
fun InfoCard(modifier: Modifier = Modifier, containerColor: Color = MaterialTheme.colorScheme.surfaceContainer, content: @Composable () -> Unit) {
    Surface(modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), shape = RoundedCornerShape(20.dp), color = containerColor) {
        Column(Modifier.padding(PaddingValues(16.dp))) { content() }
    }
}

@Composable
fun StatTile(value: String, label: String, modifier: Modifier = Modifier, accent: Color = MaterialTheme.colorScheme.primary) {
    Surface(modifier, shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(14.dp)) {
            Text(value, style = MaterialTheme.typography.headlineSmall, color = accent, fontWeight = FontWeight.Bold)
            Spacer(Modifier.size(2.dp))
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
        }
    }
}

fun relativeTime(t: Long): String =
    DateUtils.getRelativeTimeSpanString(t, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString()

fun clockTime(context: android.content.Context, t: Long): String =
    android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date(t))

fun formatBytes(b: Long): String = when {
    b < 1024 -> "$b B"
    b < 1024 * 1024 -> "%.1f KB".format(b / 1024.0)
    else -> "%.1f MB".format(b / (1024.0 * 1024))
}
