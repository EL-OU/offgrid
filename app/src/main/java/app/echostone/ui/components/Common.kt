package app.echostone.ui.components

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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

/** Circular gradient avatar with initials (no photos are ever broadcast). */
@Composable
fun Avatar(seed: String, label: String, size: Dp = 44.dp, group: Boolean = false) {
    val palettes = listOf(
        listOf(0xFF6355FF, 0xFF2DBDF7), listOf(0xFFFF5C8A, 0xFF9B6BFF), listOf(0xFF2DBDF7, 0xFF3EE0A0),
        listOf(0xFFFF8F3F, 0xFFFF5C8A), listOf(0xFF9B6BFF, 0xFF2DBDF7), listOf(0xFF3EE0A0, 0xFF6355FF), listOf(0xFFFFC83D, 0xFFFF8F3F),
    )
    val p = palettes[(seed.hashCode() and 0x7fffffff) % palettes.size]
    val initials = label.trim().removePrefix("#").split(" ").filter { it.isNotBlank() }.take(2)
        .joinToString("") { it.take(1).uppercase() }.ifBlank { "?" }
    val shape = if (group) RoundedCornerShape(size / 3) else CircleShape
    Box(
        Modifier.size(size).clip(shape).background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(p[0]), Color(p[1])))),
        contentAlignment = Alignment.Center,
    ) {
        Text(initials, color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.36f).sp)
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
        text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 8.dp),
    )
}

@Composable
fun InfoCard(modifier: Modifier = Modifier, containerColor: Color? = null, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(26.dp)
    Column(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
            .then(if (containerColor != null) Modifier.clip(shape).background(containerColor.copy(alpha = 0.55f)).border(1.dp, app.echostone.ui.theme.GlassBorder, shape) else Modifier.glass(shape))
            .padding(16.dp),
    ) { content() }
}

@Composable
fun StatTile(value: String, label: String, modifier: Modifier = Modifier, accent: Color = app.echostone.ui.theme.Cyan) {
    Column(modifier.glass(RoundedCornerShape(22.dp)).padding(14.dp)) {
        Text(value, style = MaterialTheme.typography.headlineSmall, color = accent, fontWeight = FontWeight.Bold)
        Spacer(Modifier.size(2.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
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
