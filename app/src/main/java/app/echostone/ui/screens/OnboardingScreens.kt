package app.echostone.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.echostone.R
import app.echostone.ui.components.Dot
import app.echostone.ui.vm.ProfileViewModel
import app.echostone.ui.vm.appViewModel

private data class Page(val icon: ImageVector, val title: Int, val body: Int)

@Composable
fun OnboardingFlow(onRequestPermissions: () -> Unit) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    val pages = listOf(
        Page(Icons.Filled.WifiOff, R.string.onb1_title, R.string.onb1_body),
        Page(Icons.Filled.AccountTree, R.string.onb2_title, R.string.onb2_body),
        Page(Icons.Filled.Lock, R.string.onb3_title, R.string.onb3_body),
    )
    when {
        step < pages.size -> WelcomePage(pages[step], step, pages.size, onNext = { step++ })
        step == pages.size -> PermissionScreen(missing = emptyList(), onGrant = { onRequestPermissions(); step++ }, onSkip = { step++ })
        else -> ProfileScreen(onDone = {}, isEditing = false)
    }
}

@Composable
private fun WelcomePage(page: Page, index: Int, count: Int, onNext: () -> Unit) {
    app.echostone.ui.art.StarrySky {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                app.echostone.ui.art.EchoLogo(44.dp)
                Spacer(Modifier.size(10.dp))
                Text(stringResource(R.string.app_name).uppercase(), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.weight(0.3f))
            when (index) {
                0 -> app.echostone.ui.art.CampfireScene(Modifier.fillMaxWidth().height(280.dp))
                1 -> Row(verticalAlignment = Alignment.Bottom) {
                    app.echostone.ui.art.Sticker("pebble_cairn", 150.dp)
                    app.echostone.ui.art.Sticker("pebble_echo", 130.dp)
                }
                else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Row { app.echostone.ui.art.Sticker("pebble_wave", 100.dp); app.echostone.ui.art.Sticker("pebble_tent", 100.dp) }
                    Row { app.echostone.ui.art.Sticker("pebble_coffee", 100.dp); app.echostone.ui.art.Sticker("pebble_love", 100.dp) }
                }
            }
            Spacer(Modifier.height(28.dp))
            Text(stringResource(page.title), style = MaterialTheme.typography.headlineLarge, textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            Text(stringResource(page.body), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(count) { Dot(if (it == index) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline) }
            }
            Spacer(Modifier.height(20.dp))
            Button(onClick = onNext, modifier = Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(28.dp)) {
                Text(stringResource(R.string.next).uppercase())
            }
        }
    }
}

@Composable
fun PermissionScreen(missing: List<String>, onGrant: () -> Unit, onSkip: (() -> Unit)? = null) {
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp)) {
        Spacer(Modifier.height(24.dp))
        Text(stringResource(R.string.perm_title), style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.perm_intro), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(20.dp))
        PermissionRow(Icons.Filled.Bluetooth, R.string.perm_nearby, R.string.perm_nearby_why)
        PermissionRow(Icons.Filled.Wifi, R.string.perm_wifi, R.string.perm_wifi_why)
        PermissionRow(Icons.Filled.Notifications, R.string.perm_notifications, R.string.perm_notifications_why)
        PermissionRow(Icons.Filled.LocationOn, R.string.perm_location, R.string.perm_location_why)
        if (missing.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.perm_still_missing), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(Modifier.height(28.dp))
        Button(onClick = onGrant, modifier = Modifier.fillMaxWidth().height(54.dp)) { Text(stringResource(R.string.perm_grant)) }
        onSkip?.let { TextButton(onClick = it, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.later)) } }
    }
}

@Composable
private fun PermissionRow(icon: ImageVector, title: Int, why: Int) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.Top) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 2.dp, end = 16.dp))
        Column {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(why), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun ProfileScreen(onDone: () -> Unit, isEditing: Boolean) {
    val vm = appViewModel { ProfileViewModel(it) }
    val s by vm.settings.collectAsStateWithLifecycle()
    var name by rememberSaveable { mutableStateOf(s.displayName) }
    var anonymous by rememberSaveable { mutableStateOf(s.anonymous) }
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp)) {
        Spacer(Modifier.height(24.dp))
        Text(stringResource(if (isEditing) R.string.profile_edit_title else R.string.profile_title), style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.profile_intro), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(24.dp))
        OutlinedTextField(
            value = name, onValueChange = { name = it.take(40) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.profile_name)) }, enabled = !anonymous,
            supportingText = { Text(stringResource(R.string.profile_name_hint)) },
        )
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.anonymous_mode), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.anonymous_mode_desc), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = anonymous, onCheckedChange = { anonymous = it })
        }
        Spacer(Modifier.height(32.dp))
        Button(
            onClick = { vm.save(name, anonymous); onDone() },
            enabled = anonymous || name.isNotBlank(),
            modifier = Modifier.fillMaxWidth().height(54.dp),
        ) { Text(stringResource(if (isEditing) R.string.save else R.string.profile_start)) }
    }
}
