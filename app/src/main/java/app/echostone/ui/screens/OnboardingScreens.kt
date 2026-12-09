package app.echostone.ui.screens

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.echostone.R
import app.echostone.ui.art.EchoLogo
import app.echostone.ui.art.Sticker
import app.echostone.ui.components.AppBackground
import app.echostone.ui.components.Chip
import app.echostone.ui.components.GradientButton
import app.echostone.ui.components.glass
import app.echostone.ui.theme.Cyan
import app.echostone.ui.theme.GlassBorder
import app.echostone.ui.theme.Indigo
import app.echostone.ui.theme.Muted
import app.echostone.ui.theme.Rose
import app.echostone.ui.theme.Violet
import app.echostone.ui.vm.ProfileViewModel
import app.echostone.ui.vm.appViewModel

@Composable
fun OnboardingFlow(onRequestPermissions: () -> Unit) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    when (step) {
        0 -> WelcomeOrbit(onStart = { step = 1 })
        1 -> PermissionScreen(missing = emptyList(), onGrant = { onRequestPermissions(); step = 2 }, onSkip = { step = 2 })
        else -> ProfileScreen(onDone = {}, isEditing = false)
    }
}

/** Welcome: Pebble friends orbiting in sonar rings, like voices echoing outwards. */
@Composable
private fun WelcomeOrbit(onStart: () -> Unit) {
    val float by rememberInfiniteTransition(label = "orbit").animateFloat(-6f, 6f, infiniteRepeatable(tween(2200), RepeatMode.Reverse), label = "f")
    AppBackground(rings = true) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            BoxWithConstraints(Modifier.fillMaxWidth().height(400.dp)) {
                val w = maxWidth
                @Composable
                fun bubble(id: String, x: Float, y: Float, size: Dp, ring: Brush, phase: Float) {
                    Box(
                        Modifier.offset(w * x - size / 2, 400.dp * y - size / 2 + (float * phase).dp).size(size).clip(CircleShape)
                            .background(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.04f))))
                            .border(2.dp, ring, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { Sticker(id, size * 0.92f) }
                }
                val g1 = Brush.linearGradient(listOf(Indigo, Cyan)); val g2 = Brush.linearGradient(listOf(Rose, Violet))
                bubble("pebble_campfire", 0.5f, 0.38f, 120.dp, g1, 1f)
                bubble("pebble_tent", 0.2f, 0.2f, 78.dp, g2, -0.8f)
                bubble("pebble_coffee", 0.8f, 0.17f, 82.dp, g1, 0.6f)
                bubble("pebble_wave", 0.16f, 0.62f, 74.dp, g1, 0.9f)
                bubble("pebble_love", 0.84f, 0.6f, 70.dp, g2, -1f)
                bubble("pebble_echo", 0.52f, 0.8f, 84.dp, g2, 0.5f)
                Chip(stringResource(R.string.chip_campers), Modifier.offset(w * 0.3f, 22.dp))
                Chip(stringResource(R.string.chip_office), Modifier.offset(w * 0.56f, 112.dp))
                Chip(stringResource(R.string.chip_hikers), Modifier.offset(w * 0.02f, 200.dp))
                Chip(stringResource(R.string.chip_festival), Modifier.offset(w * 0.6f, 290.dp))
            }
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                EchoLogo(30.dp)
                Text("  " + stringResource(R.string.app_name), style = MaterialTheme.typography.titleMedium, color = Muted)
            }
            Spacer(Modifier.height(14.dp))
            Text(stringResource(R.string.welcome_headline), style = MaterialTheme.typography.displaySmall, textAlign = TextAlign.Center)
            Spacer(Modifier.height(10.dp))
            Text(stringResource(R.string.welcome_sub), style = MaterialTheme.typography.bodyLarge, color = Muted, textAlign = TextAlign.Center)
            Spacer(Modifier.height(28.dp))
            GradientButton(stringResource(R.string.get_started), Modifier.fillMaxWidth(0.72f), onClick = onStart)
            Spacer(Modifier.height(18.dp))
            Text(stringResource(R.string.welcome_footer), style = MaterialTheme.typography.labelSmall, color = Muted, textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
fun PermissionScreen(missing: List<String>, onGrant: () -> Unit, onSkip: (() -> Unit)? = null) {
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp)) {
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.perm_title), style = MaterialTheme.typography.headlineLarge)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.perm_intro), color = Muted)
        Spacer(Modifier.height(20.dp))
        PermissionRow(Icons.Filled.Bluetooth, R.string.perm_nearby, R.string.perm_nearby_why)
        PermissionRow(Icons.Filled.Wifi, R.string.perm_wifi, R.string.perm_wifi_why)
        PermissionRow(Icons.Filled.Notifications, R.string.perm_notifications, R.string.perm_notifications_why)
        PermissionRow(Icons.Filled.LocationOn, R.string.perm_location, R.string.perm_location_why)
        if (missing.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.perm_still_missing), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(Modifier.height(24.dp))
        GradientButton(stringResource(R.string.perm_grant), Modifier.fillMaxWidth(), onClick = onGrant)
        onSkip?.let { TextButton(onClick = it, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) { Text(stringResource(R.string.later), color = Muted) } }
    }
}

@Composable
private fun PermissionRow(icon: ImageVector, title: Int, why: Int) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).glass(RoundedCornerShape(22.dp)).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Indigo, Cyan))), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.padding(start = 14.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(why), style = MaterialTheme.typography.bodyMedium, color = Muted)
        }
    }
}

@Composable
fun ProfileScreen(onDone: () -> Unit, isEditing: Boolean) {
    val vm = appViewModel { ProfileViewModel(it) }
    val s by vm.settings.collectAsStateWithLifecycle()
    var name by rememberSaveable { mutableStateOf(s.displayName) }
    var anonymous by rememberSaveable { mutableStateOf(s.anonymous) }
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(24.dp))
        app.echostone.ui.components.RingAvatar("me", name.ifBlank { "?" }, 104.dp, active = true)
        Spacer(Modifier.height(20.dp))
        Text(stringResource(if (isEditing) R.string.profile_edit_title else R.string.profile_title), style = MaterialTheme.typography.headlineLarge)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.profile_intro), color = Muted, textAlign = TextAlign.Center)
        Spacer(Modifier.height(24.dp))
        OutlinedTextField(
            value = name, onValueChange = { name = it.take(40) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.profile_name)) }, enabled = !anonymous, shape = RoundedCornerShape(22.dp),
            supportingText = { Text(stringResource(R.string.profile_name_hint)) },
            colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = GlassBorder, focusedBorderColor = Cyan,
                unfocusedContainerColor = Color.White.copy(alpha = 0.05f), focusedContainerColor = Color.White.copy(alpha = 0.07f)),
        )
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth().glass(RoundedCornerShape(22.dp)).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.anonymous_mode), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.anonymous_mode_desc), style = MaterialTheme.typography.bodyMedium, color = Muted)
            }
            Switch(checked = anonymous, onCheckedChange = { anonymous = it },
                colors = SwitchDefaults.colors(checkedTrackColor = Indigo))
        }
        Spacer(Modifier.height(32.dp))
        GradientButton(
            stringResource(if (isEditing) R.string.save else R.string.profile_start), Modifier.fillMaxWidth(),
            enabled = anonymous || name.isNotBlank(),
        ) { vm.save(name, anonymous); onDone() }
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.welcome_footer), style = MaterialTheme.typography.labelSmall, color = Muted, fontWeight = FontWeight.Normal)
    }
}
