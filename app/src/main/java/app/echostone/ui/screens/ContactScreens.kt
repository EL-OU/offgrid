package app.echostone.ui.screens

import android.content.ClipboardManager
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.echostone.R
import app.echostone.data.label
import app.echostone.ui.components.Avatar
import app.echostone.ui.components.InfoCard
import app.echostone.ui.components.SectionHeader
import app.echostone.ui.theme.Emergency
import app.echostone.ui.theme.Signal
import app.echostone.ui.vm.AddContactViewModel
import app.echostone.ui.vm.ContactViewModel
import app.echostone.ui.vm.NewGroupViewModel
import app.echostone.ui.vm.appViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BackScaffold(title: String, onBack: () -> Unit, content: @Composable (Modifier) -> Unit) {
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(title) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
        )
    }) { padding -> content(Modifier.padding(padding)) }
}

/** Contact details + safety-number verification (protects against impostors). */
@Composable
fun ContactScreen(nodeId: String, onBack: () -> Unit) {
    val vm = appViewModel(key = nodeId) { ContactViewModel(it, nodeId) }
    val c by vm.contact.collectAsStateWithLifecycle()
    val safety by vm.safetyNumber.collectAsStateWithLifecycle()
    var alias by rememberSaveable(c?.nodeId) { mutableStateOf(c?.alias ?: "") }
    BackScaffold(c?.label() ?: "", onBack) { m ->
        val contact = c ?: return@BackScaffold
        Column(m.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.size(16.dp))
            Avatar("d:${contact.nodeId}", contact.label(), 88.dp)
            Spacer(Modifier.size(8.dp))
            Text(contact.label(), style = MaterialTheme.typography.headlineSmall)
            if (contact.displayName != null && contact.alias != null) Text(contact.displayName, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(contact.nodeId.chunked(4).joinToString(" "), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)

            SectionHeader(stringResource(R.string.safety_number), Modifier.fillMaxWidth())
            InfoCard {
                Text(safety ?: "", fontFamily = FontFamily.Monospace, fontSize = 20.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.safety_number_help), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.size(8.dp))
                if (contact.verified) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.VerifiedUser, null, tint = Signal); Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.verified), color = Signal, modifier = Modifier.weight(1f))
                        TextButton(onClick = { vm.setVerified(false) }) { Text(stringResource(R.string.unverify)) }
                    }
                } else {
                    Button(onClick = { vm.setVerified(true) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.mark_verified)) }
                }
            }

            SectionHeader(stringResource(R.string.nickname), Modifier.fillMaxWidth())
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(alias, { alias = it.take(40) }, Modifier.weight(1f), singleLine = true, placeholder = { Text(contact.displayName ?: "") })
                TextButton(onClick = { vm.setAlias(alias) }) { Text(stringResource(R.string.save)) }
            }

            SectionHeader(stringResource(R.string.danger_zone), Modifier.fillMaxWidth())
            Text(
                stringResource(if (contact.blocked) R.string.unblock else R.string.block), color = Emergency, style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.fillMaxWidth().clickable { vm.setBlocked(!contact.blocked) }.padding(20.dp),
            )
            Text(
                stringResource(R.string.delete_chat), color = Emergency, style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.fillMaxWidth().clickable { vm.deleteChat(); onBack() }.padding(20.dp),
            )
        }
    }
}

@Composable
fun AddContactScreen(onBack: () -> Unit, onAdded: (String) -> Unit, onScan: () -> Unit = {}) {
    val vm = appViewModel { AddContactViewModel(it) }
    val context = LocalContext.current
    var code by rememberSaveable { mutableStateOf("") }
    var alias by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    BackScaffold(stringResource(R.string.add_contact), onBack) { m ->
        Column(m.fillMaxSize().padding(16.dp)) {
            app.echostone.ui.components.GradientButton(stringResource(R.string.scan_qr), Modifier.fillMaxWidth(), onClick = onScan)
            Spacer(Modifier.size(16.dp))
            Text(stringResource(R.string.add_contact_help), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.size(16.dp))
            OutlinedTextField(code, { code = it; error = false }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.contact_code)) },
                isError = error, supportingText = { if (error) Text(stringResource(R.string.contact_code_invalid)) }, minLines = 3)
            TextButton(onClick = {
                context.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.let { code = it.toString() }
            }) { Text(stringResource(R.string.paste)) }
            OutlinedTextField(alias, { alias = it.take(40) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.nickname_optional)) }, singleLine = true)
            Spacer(Modifier.size(24.dp))
            Button(onClick = { vm.add(code, alias) { cid -> if (cid == null) error = true else onAdded(cid) } }, modifier = Modifier.fillMaxWidth(), enabled = code.isNotBlank()) {
                Text(stringResource(R.string.add))
            }
        }
    }
}

@Composable
fun NewGroupScreen(onBack: () -> Unit, onCreated: (String) -> Unit) {
    val vm = appViewModel { NewGroupViewModel(it) }
    val contacts by vm.contacts.collectAsStateWithLifecycle()
    var name by rememberSaveable { mutableStateOf("") }
    val selected = remember { mutableStateListOf<String>() }
    LaunchedEffect(contacts) { selected.retainAll(contacts.map { it.nodeId }.toSet()) }
    BackScaffold(stringResource(R.string.new_group), onBack) { m ->
        Column(m.fillMaxSize()) {
            OutlinedTextField(name, { name = it.take(64) }, Modifier.fillMaxWidth().padding(16.dp), label = { Text(stringResource(R.string.group_name)) }, singleLine = true)
            if (contacts.isEmpty()) Text(stringResource(R.string.group_no_contacts), Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            LazyColumn(Modifier.weight(1f)) {
                items(contacts, key = { it.nodeId }) { c ->
                    Row(
                        Modifier.fillMaxWidth().clickable { if (c.nodeId in selected) selected.remove(c.nodeId) else selected.add(c.nodeId) }.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Avatar("d:${c.nodeId}", c.label(), 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(c.label(), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        Checkbox(checked = c.nodeId in selected, onCheckedChange = null)
                    }
                }
            }
            Text(stringResource(R.string.group_crypto_note), Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.padding(16.dp)) {
                OutlinedButton(onClick = onBack, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.cancel)) }
                Spacer(Modifier.width(12.dp))
                Button(onClick = { vm.create(name, selected.toList(), onCreated) }, enabled = name.isNotBlank() && selected.isNotEmpty(), modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.create))
                }
            }
        }
    }
}
