package app.echostone.ui.features

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.BatterySaver
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.echostone.EchoStoneApp
import app.echostone.R
import app.echostone.data.label
import app.echostone.location.LocationHelper
import app.echostone.ui.components.GradientButton
import app.echostone.ui.components.RoundButton
import app.echostone.ui.components.ScreenHeader
import app.echostone.ui.components.SegmentedPills
import app.echostone.ui.components.glass
import app.echostone.ui.theme.AccentGradient
import app.echostone.ui.theme.Cyan
import app.echostone.ui.theme.Gold
import app.echostone.ui.theme.Indigo
import app.echostone.ui.theme.Muted
import app.echostone.ui.theme.Rose
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

@Composable
private fun container() = (LocalContext.current.applicationContext as EchoStoneApp).container

@Composable
fun BackHeader(title: String, onBack: () -> Unit) =
    ScreenHeader(title, Modifier.statusBarsPadding(), left = { RoundButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), size = 44.dp, onClick = onBack) })

// ------------------------------------------------------------------ hub

@Composable
fun OutdoorHubScreen(onBack: () -> Unit, onRadar: () -> Unit, onCheckIn: () -> Unit) {
    val c = container()
    val s by c.settings.settings.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        BackHeader(stringResource(R.string.outdoor_tools), onBack)
        ToolRow(Icons.Filled.Radar, stringResource(R.string.radar_title), stringResource(R.string.radar_sub), onRadar)
        ToolRow(Icons.Filled.Timer, stringResource(R.string.checkin_title),
            if (s.checkInDeadline > 0) stringResource(R.string.checkin_active) else stringResource(R.string.checkin_sub), onCheckIn)
        BatterySaverCard()
    }
}

@Composable
private fun ToolRow(icon: ImageVector, title: String, sub: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).glass(RoundedCornerShape(24.dp)).clickable(onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(46.dp).clip(CircleShape).background(AccentGradient), contentAlignment = Alignment.Center) { Icon(icon, null, tint = Color.White) }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(sub, style = MaterialTheme.typography.bodyMedium, color = Muted)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Muted)
    }
}

@Composable
fun BatterySaverCard() {
    val c = container()
    val s by c.settings.settings.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    var pct by remember { mutableStateOf(LocationHelper.batteryPercent(ctx)) }
    val estimate = remember(pct) { BatteryEstimator.hoursLeft(pct) }
    LaunchedEffect(Unit) { while (true) { pct = LocationHelper.batteryPercent(ctx); pct?.let { BatteryEstimator.sample(it) }; delay(60_000) } }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).glass(RoundedCornerShape(24.dp)).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(46.dp).clip(CircleShape).background(AccentGradient), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.BatterySaver, null, tint = Color.White)
            }
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(stringResource(R.string.battery_saver), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.battery_saver_sub), style = MaterialTheme.typography.bodyMedium, color = Muted)
            }
            Switch(s.batterySaver, { v -> c.settings.update { it.copy(batterySaver = v) } }, colors = SwitchDefaults.colors(checkedTrackColor = Indigo))
        }
        Spacer(Modifier.height(10.dp))
        Text(
            (pct?.let { "🔋 $it%" } ?: "🔋 —") + "   " + (estimate?.let { stringResource(R.string.battery_left, it) } ?: stringResource(R.string.battery_measuring)),
            style = MaterialTheme.typography.titleMedium, color = Cyan,
        )
    }
}

/** Estimates hours left from the drain observed while the app is open (no guesswork from specs). */
object BatteryEstimator {
    private var firstPct: Int? = null
    private var firstAt = 0L
    fun sample(pct: Int) { if (firstPct == null || pct > firstPct!!) { firstPct = pct; firstAt = System.currentTimeMillis() } }
    fun hoursLeft(pct: Int?): Int? {
        val p0 = firstPct ?: return null; pct ?: return null
        val dropped = p0 - pct
        val hours = (System.currentTimeMillis() - firstAt) / 3_600_000.0
        if (dropped < 2 || hours < 0.25) return null
        return (pct / (dropped / hours)).toInt()
    }
}

// ------------------------------------------------------------------ friends radar

@Composable
fun RadarScreen(onBack: () -> Unit) {
    val c = container()
    val ctx = LocalContext.current
    val since = remember { System.currentTimeMillis() - 3 * 3600_000L }
    val locations by c.db.features().observeLocations(since).collectAsStateWithLifecycle(emptyList())
    val people by c.repository.allKnown().collectAsStateWithLifecycle(emptyList())
    val names = remember(people) { people.associate { it.nodeId to it.label() } }
    val me by rememberMyLocation()
    val heading by rememberHeading()
    val measurer = rememberTextMeasurer()
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}
    val myId = c.identity.nodeId.hex
    val friends = locations.filter { it.nodeId != myId }
    val rel = me?.let { m -> friends.map { f -> Triple(f, distanceAndBearing(m, f.latitude, f.longitude).first, distanceAndBearing(m, f.latitude, f.longitude).second) } }.orEmpty()
    val maxDist = (rel.maxOfOrNull { it.second } ?: 100f).coerceAtLeast(50f) * 1.15f

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        BackHeader(stringResource(R.string.radar_title), onBack)
        if (!LocationHelper.hasPermission(ctx)) {
            GradientButton(stringResource(R.string.allow_location), Modifier.fillMaxWidth().padding(16.dp)) {
                perm.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            }
        }
        Box(Modifier.fillMaxWidth().padding(16.dp).aspectRatio(1f).glass(CircleShape)) {
            Canvas(Modifier.fillMaxSize()) {
                val ctr = Offset(size.width / 2, size.height / 2)
                val R0 = min(size.width, size.height) / 2 - 24f
                for (i in 1..4) drawCircle(Color.White.copy(alpha = 0.08f), R0 * i / 4, ctr, style = Stroke(1.5f))
                // north marker (rotates with the phone)
                val northA = Math.toRadians((-(heading ?: 0f) - 90).toDouble())
                drawText(measurer, "N", ctr + Offset((R0 * cos(northA)).toFloat() - 8f, (R0 * sin(northA)).toFloat() - 14f), TextStyle(color = Rose, fontSize = 14.sp, fontWeight = FontWeight.Bold))
                drawCircle(AccentGradient, 14f, ctr)
                for ((f, dist, bearing) in rel) {
                    val a = Math.toRadians((bearing - (heading ?: 0f) - 90).toDouble())
                    val r = R0 * (dist / maxDist)
                    val p = ctr + Offset((r * cos(a)).toFloat(), (r * sin(a)).toFloat())
                    drawCircle(Gold, 12f, p); drawCircle(Color.White, 12f, p, style = Stroke(3f))
                    drawText(measurer, (names[f.nodeId] ?: "#" + f.nodeId.take(6)).take(12), p + Offset(-30f, 16f), TextStyle(color = Color.White, fontSize = 11.sp))
                }
            }
            Text(stringResource(R.string.radar_scale, formatDistance(maxDist)), style = MaterialTheme.typography.labelSmall, color = Muted,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp))
        }
        if (me == null) Text(stringResource(R.string.meet_locating), color = Muted, modifier = Modifier.padding(horizontal = 20.dp))
        if (friends.isEmpty()) Text(stringResource(R.string.radar_empty), color = Muted, modifier = Modifier.padding(20.dp))
        rel.sortedBy { it.second }.forEach { (f, dist, bearing) ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp).glass(RoundedCornerShape(20.dp)).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Navigation, null, tint = Cyan, modifier = Modifier.rotate((bearing - (heading ?: 0f) + 360) % 360))
                Text(names[f.nodeId] ?: "#" + f.nodeId.take(6), modifier = Modifier.weight(1f).padding(horizontal = 12.dp), style = MaterialTheme.typography.titleMedium)
                Column(horizontalAlignment = Alignment.End) {
                    Text(formatDistance(dist), style = MaterialTheme.typography.titleMedium, color = Cyan)
                    Text(app.echostone.ui.components.relativeTime(f.at), style = MaterialTheme.typography.labelSmall, color = Muted)
                }
            }
        }
        Text(stringResource(R.string.radar_how), style = MaterialTheme.typography.bodyMedium, color = Muted, modifier = Modifier.padding(20.dp))
    }
}

// ------------------------------------------------------------------ meet-up compass

@Composable
fun MeetScreen(meetId: String, onBack: () -> Unit) {
    val c = container()
    val meet by c.db.features().observeMeet(meetId).collectAsStateWithLifecycle(null)
    val me by rememberMyLocation()
    val heading by rememberHeading()
    val m = meet
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        BackHeader(m?.label ?: "", onBack)
        Spacer(Modifier.weight(0.4f))
        val db = if (m != null && me != null) distanceAndBearing(me!!, m.latitude, m.longitude) else null
        Box(Modifier.size(260.dp).glass(CircleShape), contentAlignment = Alignment.Center) {
            Box(Modifier.size(180.dp).clip(CircleShape).background(AccentGradient), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Navigation, null, tint = Color.White,
                    modifier = Modifier.size(110.dp).rotate(db?.let { (it.second - (heading ?: 0f) + 360) % 360 } ?: 0f))
            }
        }
        Spacer(Modifier.height(28.dp))
        Text(db?.let { formatDistance(it.first) } ?: stringResource(R.string.meet_locating), style = MaterialTheme.typography.displaySmall)
        Text(m?.label ?: "", style = MaterialTheme.typography.titleLarge, color = Muted)
        if (heading == null) Text(stringResource(R.string.no_compass), color = Gold, textAlign = TextAlign.Center, modifier = Modifier.padding(16.dp))
        Spacer(Modifier.weight(1f))
        Text(stringResource(R.string.meet_offline_note), color = Muted, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(24.dp))
    }
}

// ------------------------------------------------------------------ check-in timer

@Composable
fun CheckInScreen(onBack: () -> Unit) {
    val c = container()
    val s by c.settings.settings.collectAsStateWithLifecycle()
    val convs by c.repository.conversations().collectAsStateWithLifecycle(emptyList())
    var target by remember(convs) { mutableStateOf(s.checkInConversation.ifEmpty { convs.firstOrNull()?.id ?: "" }) }
    val intervals = listOf(30, 60, 120, 240)
    var interval by remember { mutableStateOf(intervals.indexOf(s.checkInIntervalMin).coerceAtLeast(2)) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000) } }
    val f = c.repository.features
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        BackHeader(stringResource(R.string.checkin_title), onBack)
        if (s.checkInDeadline > 0) {
            val left = (s.checkInDeadline - now).coerceAtLeast(0)
            Spacer(Modifier.height(24.dp))
            Box(Modifier.size(230.dp).glass(CircleShape), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("%d:%02d:%02d".format(left / 3_600_000, left / 60_000 % 60, left / 1000 % 60), style = MaterialTheme.typography.displaySmall,
                        color = if (left < 600_000) Rose else Cyan)
                    Text(stringResource(R.string.checkin_left), color = Muted)
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.checkin_explain_active, convs.firstOrNull { it.id == s.checkInConversation }?.title ?: ""),
                textAlign = TextAlign.Center, color = Muted, modifier = Modifier.padding(horizontal = 24.dp))
            Spacer(Modifier.height(24.dp))
            GradientButton(stringResource(R.string.checkin_ok), Modifier.fillMaxWidth().padding(horizontal = 24.dp)) { f.checkIn() }
            Text(stringResource(R.string.checkin_stop), color = Rose, style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(20.dp).clickable { f.stopCheckIn() })
        } else {
            Text(stringResource(R.string.checkin_explain), color = Muted, modifier = Modifier.padding(20.dp))
            Text(stringResource(R.string.checkin_every), style = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp))
            Spacer(Modifier.height(8.dp))
            SegmentedPills(listOf("30m", "1h", "2h", "4h"), interval, { interval = it })
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.checkin_alert_who), style = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp))
            convs.take(8).forEach { cv ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(18.dp))
                    .background(if (cv.id == target) Indigo.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.05f))
                    .clickable { target = cv.id }.padding(14.dp)) {
                    Text((if (cv.id == target) "● " else "○ ") + cv.title, style = MaterialTheme.typography.titleMedium)
                }
            }
            Spacer(Modifier.height(20.dp))
            GradientButton(stringResource(R.string.checkin_start), Modifier.fillMaxWidth().padding(horizontal = 24.dp), enabled = target.isNotEmpty()) {
                f.startCheckIn(target, intervals[interval])
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

