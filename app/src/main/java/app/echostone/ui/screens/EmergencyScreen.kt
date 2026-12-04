package app.echostone.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.echostone.R
import app.echostone.data.db.SosEntity
import app.echostone.location.LocationHelper
import app.echostone.ui.components.InfoCard
import app.echostone.ui.components.SectionHeader
import app.echostone.ui.components.relativeTime
import app.echostone.ui.theme.Emergency
import app.echostone.ui.theme.EmergencyDark
import app.echostone.ui.vm.EmergencyViewModel
import app.echostone.ui.vm.appViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmergencyScreen(onBack: () -> Unit) {
    val vm = appViewModel { EmergencyViewModel(it) }
    val context = LocalContext.current
    val alerts by vm.alerts.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val neighbors by vm.neighbors.collectAsStateWithLifecycle()
    val sendState by vm.sendState.collectAsStateWithLifecycle()
    val presets = listOf(R.string.sos_preset_injured, R.string.sos_preset_trapped, R.string.sos_preset_water, R.string.sos_preset_safe)
    val presetTexts = presets.map { stringResource(it) }
    var message by rememberSaveable { mutableStateOf(presetTexts[0]) }
    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        vm.setAttachLocation(r.values.any { it })
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.emergency_title)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
            )
        },
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize()) {
            item {
                Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    SosButton(
                        label = when (sendState) {
                            EmergencyViewModel.SendState.Locating -> stringResource(R.string.sos_locating)
                            EmergencyViewModel.SendState.Sending -> stringResource(R.string.sos_sending)
                            is EmergencyViewModel.SendState.Sent -> stringResource(R.string.sos_sent)
                            else -> stringResource(R.string.sos_hold)
                        },
                        enabled = sendState == EmergencyViewModel.SendState.Idle || sendState is EmergencyViewModel.SendState.Sent,
                        onLongPress = { vm.send(message) },
                    )
                    Spacer(Modifier.size(12.dp))
                    Text(
                        if (neighbors.isEmpty()) stringResource(R.string.sos_no_neighbors) else stringResource(R.string.sos_neighbors, neighbors.size),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    (sendState as? EmergencyViewModel.SendState.Sent)?.let {
                        Text(
                            stringResource(if (it.withLocation) R.string.sos_sent_with_location else R.string.sos_sent_no_location),
                            style = MaterialTheme.typography.bodyMedium, color = Emergency,
                        )
                        TextButton(onClick = vm::reset) { Text(stringResource(R.string.ok)) }
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    presetTexts.take(2).forEach { t -> FilterChip(selected = message == t, onClick = { message = t }, label = { Text(t, maxLines = 1) }) }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    presetTexts.drop(2).forEach { t -> FilterChip(selected = message == t, onClick = { message = t }, label = { Text(t, maxLines = 1) }) }
                }
                OutlinedTextField(
                    value = message, onValueChange = { message = it.take(500) },
                    label = { Text(stringResource(R.string.sos_message)) },
                    modifier = Modifier.fillMaxWidth().padding(16.dp), minLines = 2,
                )
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.LocationOn, null, tint = Emergency)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(stringResource(R.string.sos_attach_location), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.sos_attach_location_desc), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = settings.attachLocationToSos, onCheckedChange = { on ->
                        if (on && !LocationHelper.hasPermission(context)) {
                            locationPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                        } else vm.setAttachLocation(on)
                    })
                }
                Text(
                    stringResource(R.string.sos_privacy_note), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp),
                )
            }
            item { SectionHeader(stringResource(R.string.sos_alerts)) }
            if (alerts.isEmpty()) item {
                Text(stringResource(R.string.sos_none), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp))
            }
            items(alerts, key = { it.packetId }) { a -> SosCard(a, vm.myNodeId, onDismiss = { vm.dismiss(a.packetId) }) }
            item { Spacer(Modifier.size(32.dp)) }
        }
    }
}

@Composable
private fun SosButton(label: String, enabled: Boolean, onLongPress: () -> Unit) {
    val pulse = rememberInfiniteTransition(label = "pulse")
    val scale by pulse.animateFloat(1f, 1.08f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "scale")
    Box(
        Modifier.size(200.dp).scale(if (enabled) scale else 1f).clip(CircleShape)
            .background(if (enabled) Emergency else EmergencyDark)
            .pointerInput(enabled) { if (enabled) detectTapGestures(onLongPress = { onLongPress() }) },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("SOS", color = Color.White, fontSize = 52.sp, fontWeight = FontWeight.Black)
            Text(label, color = Color.White, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun SosCard(a: SosEntity, myNodeId: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    InfoCard(containerColor = if (a.outgoing) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.errorContainer) {
        Text(
            if (a.outgoing) stringResource(R.string.sos_yours) else (a.senderName ?: "#${a.senderNodeId.take(8)}"),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(a.message, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(vertical = 4.dp))
        val meta = buildList {
            add(relativeTime(a.createdAt))
            if (!a.outgoing) add(context.getString(R.string.hops_away, a.hops))
            a.battery?.let { add("🔋 $it%") }
        }.joinToString(" · ")
        Text(meta, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (a.latitude != null && a.longitude != null) {
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(
                    onClick = {
                        // geo: URIs open any installed offline map app (OsmAnd, Organic Maps, ...)
                        val uri = Uri.parse("geo:${a.latitude},${a.longitude}?q=${a.latitude},${a.longitude}(SOS)")
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    },
                    label = { Text("%.5f, %.5f".format(a.latitude, a.longitude) + (a.accuracy?.let { " ±${it.toInt()} m" } ?: "")) },
                    leadingIcon = { Icon(Icons.Filled.LocationOn, null) },
                )
            }
        }
        if (!a.outgoing && !a.dismissed && a.senderNodeId != myNodeId) {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.sos_mark_seen)) }
        }
    }
}
