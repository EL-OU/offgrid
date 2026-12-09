package app.echostone.ui.screens

import android.annotation.SuppressLint
import android.app.LocaleManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.LocaleList
import android.os.Process
import android.provider.Settings as AndroidSettings
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.echostone.R
import app.echostone.ui.components.InfoCard
import app.echostone.ui.components.SectionHeader
import app.echostone.ui.theme.Emergency
import app.echostone.ui.vm.SettingsViewModel
import app.echostone.ui.vm.appViewModel
import kotlin.system.exitProcess

@Composable
fun SettingsScreen(modifier: Modifier, onEditProfile: () -> Unit, onMyQr: () -> Unit = {}, onOutdoor: () -> Unit = {}) {
    val vm = appViewModel { SettingsViewModel(it) }
    val s by vm.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var confirmWipe by remember { mutableStateOf(false) }

    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        SectionHeader(stringResource(R.string.profile))
        InfoCard {
            Text(s.displayName.ifBlank { stringResource(R.string.anonymous) }, style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.your_id, vm.nodeId.chunked(4).joinToString(" ")), style = MaterialTheme.typography.bodyMedium,
                fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState())) {
                OutlinedButton(onClick = onEditProfile) { Text(stringResource(R.string.edit)) }
                OutlinedButton(onClick = onMyQr) { Text(stringResource(R.string.qr_short)) }
                OutlinedButton(onClick = {
                    val cm = context.getSystemService(ClipboardManager::class.java)
                    cm.setPrimaryClip(ClipData.newPlainText("Echo Stone contact", vm.contactCode))
                    Toast.makeText(context, R.string.contact_code_copied, Toast.LENGTH_SHORT).show()
                }) { Text(stringResource(R.string.copy_contact_code)) }
                OutlinedButton(onClick = {
                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, vm.contactCode), null))
                }) { Text(stringResource(R.string.share)) }
            }
        }

        SectionHeader(stringResource(R.string.status_title))
        androidx.compose.foundation.lazy.LazyRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val presets = listOf(R.string.status_camp, R.string.status_trail, R.string.status_meeting, R.string.status_break, R.string.status_sleeping, R.string.status_help)
            items(presets.size + 1) { i ->
                val label = if (i < presets.size) stringResource(presets[i]) else stringResource(R.string.status_clear)
                val value = if (i < presets.size) label else ""
                androidx.compose.material3.FilterChip(selected = s.status == value && value.isNotEmpty(), onClick = { vm.update { it.copy(status = value) } },
                    label = { Text(label) })
            }
        }

        SectionHeader(stringResource(R.string.privacy))
        val activity = context as androidx.fragment.app.FragmentActivity
        ToggleRow(R.string.app_lock, R.string.app_lock_desc, s.appLock) { v ->
            if (v) app.echostone.ui.features.enableAppLock(activity) { vm.update { it.copy(appLock = true) } } else vm.update { it.copy(appLock = false) }
        }
        ToggleRow(R.string.anonymous_mode, R.string.anonymous_mode_desc, s.anonymous) { v -> vm.update { it.copy(anonymous = v) } }
        ToggleRow(R.string.ask_before_connecting, R.string.ask_before_connecting_desc, s.askBeforeConnecting) { v -> vm.update { it.copy(askBeforeConnecting = v) } }
        ToggleRow(R.string.relay_for_others, R.string.relay_for_others_desc, s.relayForOthers) { v -> vm.update { it.copy(relayForOthers = v) } }
        ToggleRow(R.string.sos_attach_location, R.string.sos_attach_location_desc, s.attachLocationToSos) { v -> vm.update { it.copy(attachLocationToSos = v) } }

        SectionHeader(stringResource(R.string.communication_methods))
        ToggleRow(R.string.transport_ble, R.string.ble_desc, s.bleEnabled) { v -> vm.update { it.copy(bleEnabled = v) } }
        ToggleRow(R.string.transport_wifi_direct, R.string.wifi_direct_desc, s.wifiDirectEnabled) { v -> vm.update { it.copy(wifiDirectEnabled = v) } }
        ToggleRow(R.string.transport_wifi_aware, R.string.wifi_aware_desc, s.wifiAwareEnabled) { v -> vm.update { it.copy(wifiAwareEnabled = v) } }

        SectionHeader(stringResource(R.string.outdoor_tools))
        app.echostone.ui.features.BatterySaverCard()
        Text(stringResource(R.string.outdoor_tools_sub) + " ›", color = app.echostone.ui.theme.Cyan, style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.fillMaxWidth().clickable(onClick = onOutdoor).padding(20.dp))

        SectionHeader(stringResource(R.string.battery))
        InfoCard {
            val ok = vm.ignoringBatteryOptimizations()
            Text(stringResource(if (ok) R.string.battery_ok else R.string.battery_restricted), style = MaterialTheme.typography.bodyMedium)
            if (!ok) {
                OutlinedButton(onClick = { requestIgnoreBattery(context) }, modifier = Modifier.padding(top = 8.dp)) {
                    Text(stringResource(R.string.battery_allow))
                }
            }
            Text(stringResource(R.string.battery_vendor_note), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
        }

        SectionHeader(stringResource(R.string.language))
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("" to R.string.lang_system, "en" to R.string.lang_en, "fr" to R.string.lang_fr, "ar" to R.string.lang_ar).forEach { (tag, label) ->
                FilterChip(selected = currentLanguage(context) == tag, onClick = { setLanguage(context, tag) }, label = { Text(stringResource(label)) })
            }
        }
        if (Build.VERSION.SDK_INT < 33) {
            Text(stringResource(R.string.lang_system_only), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
        }

        SectionHeader(stringResource(R.string.danger_zone))
        Text(
            stringResource(R.string.wipe_everything), color = Emergency, style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.fillMaxWidth().clickable { confirmWipe = true }.padding(20.dp),
        )
        Text(stringResource(R.string.about_text), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(20.dp))
    }

    if (confirmWipe) {
        AlertDialog(
            onDismissRequest = { confirmWipe = false },
            title = { Text(stringResource(R.string.wipe_confirm_title)) },
            text = { Text(stringResource(R.string.wipe_confirm_body)) },
            confirmButton = {
                TextButton(onClick = {
                    vm.wipeEverything()
                    Process.killProcess(Process.myPid()); exitProcess(0)
                }) { Text(stringResource(R.string.wipe), color = Emergency) }
            },
            dismissButton = { TextButton(onClick = { confirmWipe = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun ToggleRow(title: Int, desc: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(desc), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@SuppressLint("BatteryLife")
private fun requestIgnoreBattery(context: android.content.Context) {
    // Opens the system list where the user can exempt Echo Stone (no restricted permission needed).
    runCatching { context.startActivity(Intent(AndroidSettings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        .onFailure { runCatching { context.startActivity(Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))) } }
}

private fun currentLanguage(context: android.content.Context): String =
    if (Build.VERSION.SDK_INT >= 33) context.getSystemService(LocaleManager::class.java).applicationLocales.let { if (it.isEmpty()) "" else it.get(0).language } else ""

private fun setLanguage(context: android.content.Context, tag: String) {
    if (Build.VERSION.SDK_INT >= 33) {
        context.getSystemService(LocaleManager::class.java).applicationLocales =
            if (tag.isEmpty()) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(tag)
    } else {
        runCatching { context.startActivity(Intent(AndroidSettings.ACTION_LOCALE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}

