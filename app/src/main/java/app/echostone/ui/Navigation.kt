package app.echostone.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Sos
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.filled.QrCodeScanner
import kotlinx.coroutines.launch
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import app.echostone.ui.components.FloatingNavBar
import app.echostone.ui.components.NavItem
import app.echostone.ui.components.RoundButton
import app.echostone.ui.components.ScreenHeader
import app.echostone.ui.components.glass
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
import androidx.compose.material.icons.filled.LocalFireDepartment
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
import androidx.compose.ui.platform.testTag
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
import app.echostone.R
import app.echostone.EchoStoneApp
import app.echostone.service.MeshService
import app.echostone.transport.Permissions
import app.echostone.ui.components.Dot
import app.echostone.ui.screens.AddContactScreen
import app.echostone.ui.screens.CallScreen
import app.echostone.ui.screens.CampfireScreen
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
    const val CALL = "call"
    const val CHANNEL = "channel"
    const val OUTDOOR = "outdoor"
    const val RADAR = "radar"
    const val CHECKIN = "checkin"
    const val MEET = "meet/{id}"
    const val MY_QR = "myqr"
    const val SCAN_QR = "scanqr"
    fun meet(id: String) = "meet/$id"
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
            val locked by app.echostone.ui.features.AppLock.locked.collectAsStateWithLifecycle()
            if (locked && settings.appLock) app.echostone.ui.features.LockScreen() else MainNav(pendingRoute)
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
            r == "call" -> nav.navigate(Routes.CALL) { launchSingleTop = true }
            r == "checkin" -> nav.navigate(Routes.CHECKIN)
        }
    }
    // Any ringing call (incoming or outgoing) opens the call screen.
    val calls = (LocalContext.current.applicationContext as EchoStoneApp).container.calls
    val callState by calls.state.collectAsStateWithLifecycle()
    LaunchedEffect(callState.phase) {
        if (callState.phase == app.echostone.call.CallPhase.INCOMING || callState.phase == app.echostone.call.CallPhase.OUTGOING) {
            if (nav.currentDestination?.route != Routes.CALL) nav.navigate(Routes.CALL) { launchSingleTop = true }
        }
    }
    ConnectionRequestDialog()
    NavHost(nav, startDestination = Routes.HOME) {
        composable(Routes.HOME) { HomeScaffold(nav) }
        composable(Routes.CHAT, arguments = listOf(navArgument("cid") { type = NavType.StringType })) { entry ->
            val cid = Uri.decode(entry.arguments?.getString("cid") ?: return@composable)
            ChatScreen(cid, onBack = { nav.popBackStack() }, onOpenContact = { nav.navigate(Routes.contact(it)) }, onOpenMeet = { nav.navigate(Routes.meet(it)) })
        }
        composable(Routes.CONTACT) { entry ->
            ContactScreen(entry.arguments?.getString("nodeId") ?: return@composable, onBack = { nav.popBackStack() })
        }
        composable(Routes.ADD_CONTACT) {
            AddContactScreen(onBack = { nav.popBackStack() }, onAdded = { nav.popBackStack(); nav.navigate(Routes.chat(it)) }, onScan = { nav.navigate(Routes.SCAN_QR) })
        }
        composable(Routes.CHANNEL) { app.echostone.ui.features.ChannelScreen(onBack = { nav.popBackStack() }, onOpen = { nav.popBackStack(); nav.navigate(Routes.chat(it)) }) }
        composable(Routes.OUTDOOR) {
            app.echostone.ui.features.OutdoorHubScreen(onBack = { nav.popBackStack() }, onRadar = { nav.navigate(Routes.RADAR) }, onCheckIn = { nav.navigate(Routes.CHECKIN) })
        }
        composable(Routes.RADAR) { app.echostone.ui.features.RadarScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.CHECKIN) { app.echostone.ui.features.CheckInScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.MEET) { e -> app.echostone.ui.features.MeetScreen(e.arguments?.getString("id") ?: "", onBack = { nav.popBackStack() }) }
        composable(Routes.MY_QR) { app.echostone.ui.features.MyQrScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.SCAN_QR) {
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            val container = (LocalContext.current.applicationContext as EchoStoneApp).container
            app.echostone.ui.features.ScanQrScreen(onBack = { nav.popBackStack() }, onScanned = { code ->
                scope.launch {
                    val cid = container.repository.addContactFromCode(code, null)
                    nav.popBackStack(Routes.HOME, false)
                    if (cid != null) nav.navigate(Routes.chat(cid))
                }
            })
        }
        composable(Routes.NEW_GROUP) { NewGroupScreen(onBack = { nav.popBackStack() }, onCreated = { nav.popBackStack(); nav.navigate(Routes.chat(it)) }) }
        composable(Routes.MAP) { MeshMapScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.FILES) { FilesScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.EMERGENCY) { EmergencyScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.CALL) { CallScreen(onClose = { if (nav.currentDestination?.route == Routes.CALL) nav.popBackStack() }) }
        composable(Routes.PROFILE) { ProfileScreen(onDone = { nav.popBackStack() }, isEditing = true) }
    }
}

private enum class Tab(val label: Int, val title: Int, val icon: ImageVector) {
    CHATS(R.string.tab_chats, R.string.title_messages, Icons.Filled.ChatBubble),
    CAMPFIRE(R.string.tab_campfire, R.string.tab_campfire, Icons.Filled.LocalFireDepartment),
    NEARBY(R.string.tab_nearby, R.string.tab_nearby, Icons.Filled.Radar),
    NETWORK(R.string.tab_network, R.string.tab_network, Icons.Filled.Hub),
    SETTINGS(R.string.tab_settings, R.string.tab_settings, Icons.Filled.Person),
}

@Composable
private fun HomeScaffold(nav: NavHostController) {
    val vm = appViewModel { HomeViewModel(it) }
    val header by vm.header.collectAsStateWithLifecycle()
    val (_, _, activeSos) = header
    var tab by rememberSaveable { mutableStateOf(Tab.CHATS) }
    var newMenu by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            ScreenHeader(
                stringResource(tab.title),
                left = {
                    Box(Modifier.size(48.dp).glass(CircleShape), contentAlignment = Alignment.Center) { app.echostone.ui.art.EchoLogo(34.dp) }
                },
                right = {
                    if (tab == Tab.CHATS) {
                        Box {
                            RoundButton(Icons.Filled.Add, stringResource(R.string.new_chat)) { newMenu = true }
                            DropdownMenu(expanded = newMenu, onDismissRequest = { newMenu = false }) {
                                DropdownMenuItem(text = { Text(stringResource(R.string.add_contact)) }, leadingIcon = { Icon(Icons.Filled.PersonAdd, null) },
                                    onClick = { newMenu = false; nav.navigate(Routes.ADD_CONTACT) })
                                DropdownMenuItem(text = { Text(stringResource(R.string.new_group)) }, leadingIcon = { Icon(Icons.Filled.GroupAdd, null) },
                                    onClick = { newMenu = false; nav.navigate(Routes.NEW_GROUP) })
                                DropdownMenuItem(text = { Text(stringResource(R.string.channels)) }, leadingIcon = { Icon(Icons.Filled.Tag, null) },
                                    onClick = { newMenu = false; nav.navigate(Routes.CHANNEL) })
                                DropdownMenuItem(text = { Text(stringResource(R.string.scan_qr)) }, leadingIcon = { Icon(Icons.Filled.QrCodeScanner, null) },
                                    onClick = { newMenu = false; nav.navigate(Routes.SCAN_QR) })
                            }
                        }
                    }
                    RoundButton(Icons.Filled.Sos, stringResource(R.string.sos), tint = Color.White, dot = activeSos > 0,
                        filled = Brush.linearGradient(listOf(Emergency, Color(0xFFFF7A59))), modifier = Modifier.testTag("sos_button")) {
                        nav.navigate(Routes.EMERGENCY)
                    }
                },
            )
            val m = Modifier.weight(1f).fillMaxWidth().padding(bottom = 92.dp)
            Box(m) {
                when (tab) {
                    Tab.CHATS -> ChatsScreen(Modifier, onOpen = { nav.navigate(Routes.chat(it)) })
                    Tab.CAMPFIRE -> CampfireScreen(Modifier, onJoin = { nav.navigate(Routes.chat("g:" + app.echostone.core.protocol.Campfire.GROUP_ID.hex)) })
                    Tab.NEARBY -> NearbyScreen(Modifier, onOpenChat = { nav.navigate(Routes.chat(it)) }, onOutdoor = { nav.navigate(Routes.OUTDOOR) })
                    Tab.NETWORK -> NetworkScreen(Modifier, onOpenMap = { nav.navigate(Routes.MAP) }, onOpenFiles = { nav.navigate(Routes.FILES) })
                    Tab.SETTINGS -> SettingsScreen(Modifier, onEditProfile = { nav.navigate(Routes.PROFILE) }, onMyQr = { nav.navigate(Routes.MY_QR) },
                        onOutdoor = { nav.navigate(Routes.OUTDOOR) })
                }
            }
        }
        FloatingNavBar(
            Tab.entries.map { NavItem(it.name, stringResource(it.label), it.icon) },
            selected = tab.name, onSelect = { tab = Tab.valueOf(it) },
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 12.dp),
        )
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
