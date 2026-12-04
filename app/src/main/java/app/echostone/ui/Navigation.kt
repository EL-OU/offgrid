package app.echostone.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.echostone.EchoStoneApp
import app.echostone.R
import app.echostone.service.MeshService
import app.echostone.transport.Permissions
import app.echostone.ui.components.Dot
import app.echostone.ui.screens.AddContactScreen
import app.echostone.ui.screens.ChatScreen
import app.echostone.ui.screens.ChatsScreen
import app.echostone.ui.screens.ContactScreen
import app.echostone.ui.screens.EmergencyScreen
import app.echostone.ui.screens.FilesScreen
import app.echostone.ui.screens.MeshMapScreen
import app.echostone.ui.screens.NearbyScreen
import app.echostone.ui.screens.NetworkScreen
import app.echostone.ui.screens.NewGroupScreen
import app.echostone.ui.screens.OnboardingFlow
import app.echostone.ui.screens.PermissionScreen
import app.echostone.ui.screens.ProfileScreen
import app.echostone.ui.screens.SettingsScreen
import app.echostone.ui.theme.Emergency
import app.echostone.ui.theme.Signal
import app.echostone.ui.vm.HomeViewModel
import app.echostone.ui.vm.appViewModel

object Routes {
    const val HOME = "home"
    const val CHAT = "chat/{cid}"
    const val CONTACT = "contact/{nodeId}"
    const val ADD_CONTACT = "addContact"
    const val NEW_GROUP = "newGroup"
    const val MAP = "map"
    const val FILES = "files"
    const val EMERGENCY = "emergency"
    const val PROFILE = "profile"
    fun chat(cid: String) = "chat/${Uri.encode(cid)}"
    fun contact(id: String) = "contact/$id"
}

@Composable
fun EchoRoot(pendingRoute: MutableState<String?>) {
    val context = LocalContext.current
    val container = (context.applicationContext as EchoStoneApp).container
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    var permissionsVersion by remember { mutableIntStateOf(0) }
    val missing = remember(permissionsVersion) { Permissions.missing(context) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        permissionsVersion++
        MeshService.start(context)
        if (container.meshStarted) MeshService.restartRadios(context)
    }

    when {
        !settings.onboardingDone -> OnboardingFlow(onRequestPermissions = { launcher.launch(Permissions.required().toTypedArray()) })
        missing.any { it.contains("BLUETOOTH") || it.contains("LOCATION") } ->
            PermissionScreen(missing = missing, onGrant = { launcher.launch(Permissions.required().toTypedArray()) })
        else -> {
            LaunchedEffect(Unit) { MeshService.start(context) }
            MainNav(pendingRoute)
        }
    }
}

@Composable
private fun MainNav(pendingRoute: MutableState<String?>) {
    val nav = rememberNavController()
    LaunchedEffect(pendingRoute.value) {
        val r = pendingRoute.value ?: return@LaunchedEffect
        pendingRoute.value = null
        when {
            r.startsWith("chat/") -> nav.navigate(Routes.chat(r.removePrefix("chat/")))
            r == "emergency" -> nav.navigate(Routes.EMERGENCY)
            r == "nearby" -> nav.navigate(Routes.HOME)
        }
    }
    ConnectionRequestDialog()
    NavHost(nav, startDestination = Routes.HOME) {
        composable(Routes.HOME) { HomeScaffold(nav) }
        composable(Routes.CHAT, arguments = listOf(navArgument("cid") { type = NavType.StringType })) { entry ->
            val cid = Uri.decode(entry.arguments?.getString("cid") ?: return@composable)
            ChatScreen(cid, onBack = { nav.popBackStack() }, onOpenContact = { nav.navigate(Routes.contact(it)) })
        }
        composable(Routes.CONTACT) { entry ->
            ContactScreen(entry.arguments?.getString("nodeId") ?: return@composable, onBack = { nav.popBackStack() })
        }
        composable(Routes.ADD_CONTACT) { AddContactScreen(onBack = { nav.popBackStack() }, onAdded = { nav.popBackStack(); nav.navigate(Routes.chat(it)) }) }
        composable(Routes.NEW_GROUP) { NewGroupScreen(onBack = { nav.popBackStack() }, onCreated = { nav.popBackStack(); nav.navigate(Routes.chat(it)) }) }
        composable(Routes.MAP) { MeshMapScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.FILES) { FilesScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.EMERGENCY) { EmergencyScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.PROFILE) { ProfileScreen(onDone = { nav.popBackStack() }, isEditing = true) }
    }
}

private enum class Tab(val label: Int, val icon: ImageVector) {
    CHATS(R.string.tab_chats, Icons.Filled.Chat),
    NEARBY(R.string.tab_nearby, Icons.Filled.People),
    NETWORK(R.string.tab_network, Icons.Filled.AccountTree),
    SETTINGS(R.string.tab_settings, Icons.Filled.Settings),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeScaffold(nav: NavHostController) {
    val vm = appViewModel { HomeViewModel(it) }
    val header by vm.header.collectAsStateWithLifecycle()
    val (connected, nearby, activeSos) = header
    var tab by rememberSaveable { mutableStateOf(Tab.CHATS) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.width(12.dp))
                        Dot(if (connected > 0) Signal else MaterialTheme.colorScheme.outline)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            stringResource(R.string.header_counts, nearby, connected),
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    FilledTonalButton(
                        onClick = { nav.navigate(Routes.EMERGENCY) },
                        colors = androidx.compose.material3.ButtonDefaults.filledTonalButtonColors(containerColor = Emergency, contentColor = androidx.compose.ui.graphics.Color.White),
                        modifier = Modifier.padding(end = 8.dp),
                    ) {
                        BadgedBox(badge = { if (activeSos > 0) Badge { Text("$activeSos") } }) {
                            Icon(Icons.Filled.Warning, null, Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.sos))
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t, onClick = { tab = t },
                        icon = { Icon(t.icon, null) }, label = { Text(stringResource(t.label)) },
                    )
                }
            }
        },
    ) { padding ->
        val m = Modifier.padding(padding)
        when (tab) {
            Tab.CHATS -> ChatsScreen(m, onOpen = { nav.navigate(Routes.chat(it)) }, onNewGroup = { nav.navigate(Routes.NEW_GROUP) }, onAddContact = { nav.navigate(Routes.ADD_CONTACT) })
            Tab.NEARBY -> NearbyScreen(m, onOpenChat = { nav.navigate(Routes.chat(it)) })
            Tab.NETWORK -> NetworkScreen(m, onOpenMap = { nav.navigate(Routes.MAP) }, onOpenFiles = { nav.navigate(Routes.FILES) })
            Tab.SETTINGS -> SettingsScreen(m, onEditProfile = { nav.navigate(Routes.PROFILE) })
        }
    }
}

@Composable
private fun ConnectionRequestDialog() {
    val vm = appViewModel { HomeViewModel(it) }
    val requests by vm.requests.collectAsStateWithLifecycle()
    val r = requests.firstOrNull() ?: return
    AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(R.string.connection_request_title)) },
        text = {
            Text(stringResource(R.string.connection_request_body, r.name ?: "#${r.identity.nodeId.short}", r.identity.nodeId.hex.chunked(4).take(4).joinToString(" ")))
        },
        confirmButton = { TextButton(onClick = { vm.answer(r, true) }) { Text(stringResource(R.string.accept)) } },
        dismissButton = { TextButton(onClick = { vm.answer(r, false) }) { Text(stringResource(R.string.reject)) } },
    )
}
