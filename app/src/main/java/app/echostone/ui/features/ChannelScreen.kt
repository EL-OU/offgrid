package app.echostone.ui.features

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.echostone.EchoStoneApp
import app.echostone.R
import app.echostone.core.protocol.Channels
import app.echostone.ui.components.GradientButton
import app.echostone.ui.components.SegmentedPills
import app.echostone.ui.components.glass
import app.echostone.ui.theme.Cyan
import app.echostone.ui.theme.Muted
import kotlinx.coroutines.launch

/** Create a team channel (get a join code) or join one with name + code. */
@Composable
fun ChannelScreen(onBack: () -> Unit, onOpen: (String) -> Unit) {
    val context = LocalContext.current
    val c = (context.applicationContext as EchoStoneApp).container
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var name by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    val newCode = remember { Channels.newCode() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        BackHeader(stringResource(R.string.channels), onBack)
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            SegmentedPills(listOf(stringResource(R.string.channel_create), stringResource(R.string.channel_join)), tab, { tab = it })
        }
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(if (tab == 0) R.string.channel_create_help else R.string.channel_join_help), color = Muted)
            OutlinedTextField(name, { name = it.take(32) }, label = { Text(stringResource(R.string.channel_name)) }, singleLine = true,
                prefix = { Text("#") }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp))
            if (tab == 0) {
                Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(24.dp)).padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.channel_code), color = Muted, style = MaterialTheme.typography.labelLarge)
                    Text(newCode, fontFamily = FontFamily.Monospace, fontSize = 30.sp, color = Cyan)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("code", "#${Channels.normalize(name)} $newCode"))
                            Toast.makeText(context, R.string.copied, Toast.LENGTH_SHORT).show()
                        }) { Text(stringResource(R.string.copy_contact_code)) }
                        OutlinedButton(onClick = {
                            context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                                .putExtra(Intent.EXTRA_TEXT, context.getString(R.string.channel_share_text, Channels.normalize(name), newCode)), null))
                        }) { Text(stringResource(R.string.share)) }
                    }
                }
            } else {
                OutlinedTextField(code, { code = it.uppercase().take(12) }, label = { Text(stringResource(R.string.channel_code)) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp))
            }
            Spacer(Modifier.height(8.dp))
            GradientButton(
                stringResource(if (tab == 0) R.string.channel_create else R.string.channel_join), Modifier.fillMaxWidth(),
                enabled = Channels.normalize(name).isNotEmpty() && (tab == 0 || code.length >= 8),
            ) {
                scope.launch { onOpen(c.repository.features.joinChannel(name, if (tab == 0) newCode else code)) }
            }
            Text(stringResource(R.string.channel_security), color = Muted, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
