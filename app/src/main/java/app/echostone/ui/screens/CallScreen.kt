package app.echostone.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.echostone.EchoStoneApp
import app.echostone.R
import app.echostone.call.CallPhase
import app.echostone.call.CameraCapture
import app.echostone.call.EndReason
import app.echostone.core.mesh.TransportKind
import app.echostone.transport.Permissions
import app.echostone.ui.art.Eyes
import app.echostone.ui.art.Mouth
import app.echostone.ui.components.AppBackground
import app.echostone.ui.art.face
import app.echostone.ui.art.stone
import app.echostone.ui.components.transportLabel
import app.echostone.ui.theme.Alarm
import app.echostone.ui.theme.Ember
import app.echostone.ui.theme.Moss
import kotlinx.coroutines.delay

@Composable
fun CallScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    val calls = (context.applicationContext as EchoStoneApp).container.calls
    val s by calls.state.collectAsStateWithLifecycle()
    val remote by calls.remoteFrame.collectAsStateWithLifecycle()
    val local by calls.localFrame.collectAsStateWithLifecycle()
    val owner = LocalLifecycleOwner.current
    val camera = remember { CameraCapture(context) }
    val perms = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }

    LaunchedEffect(s.phase) {
        if (s.phase == CallPhase.IDLE) onClose()
        if (s.phase == CallPhase.ACTIVE || s.phase == CallPhase.OUTGOING) {
            val need = buildList {
                if (!Permissions.granted(context, Manifest.permission.RECORD_AUDIO)) add(Manifest.permission.RECORD_AUDIO)
                if (s.videoCall && !Permissions.granted(context, Manifest.permission.CAMERA)) add(Manifest.permission.CAMERA)
            }
            if (need.isNotEmpty()) perms.launch(need.toTypedArray())
        }
    }
    val cameraWanted = s.cameraOn && (s.phase == CallPhase.ACTIVE || s.phase == CallPhase.OUTGOING) &&
        Permissions.granted(context, Manifest.permission.CAMERA)
    DisposableEffect(cameraWanted, s.frontCamera) {
        if (cameraWanted) camera.start(owner, s.frontCamera) { bmp, rot -> calls.onCameraFrame(bmp, rot) }
        onDispose { camera.stop() }
    }

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(s.phase) { while (s.phase == CallPhase.ACTIVE) { now = System.currentTimeMillis(); delay(1000) } }

    AppBackground(rings = true) {
        // remote video fills the screen
        val r = remote
        if (s.phase == CallPhase.ACTIVE && s.remoteVideoOn && r != null) {
            Image(r.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Column(Modifier.fillMaxSize().padding(top = 120.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                RingingStone(ringing = s.phase == CallPhase.OUTGOING || s.phase == CallPhase.INCOMING)
            }
        }
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(s.peerName, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
            Text(
                when (s.phase) {
                    CallPhase.OUTGOING -> stringResource(R.string.call_ringing)
                    CallPhase.INCOMING -> stringResource(if (s.videoCall) R.string.incoming_video_call else R.string.incoming_voice_call)
                    CallPhase.ACTIVE -> formatDuration(now - (s.startedAt ?: now)) + (s.transport?.let { " · " + transportLabel(it) } ?: "")
                    CallPhase.ENDED -> stringResource(endText(s.endReason))
                    CallPhase.IDLE -> ""
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (s.phase == CallPhase.ACTIVE && s.transport == TransportKind.BLE && s.videoCall) {
                Text(stringResource(R.string.call_ble_note), style = MaterialTheme.typography.labelSmall, color = Ember, modifier = Modifier.padding(top = 4.dp))
            }
            Spacer(Modifier.weight(1f))
            when (s.phase) {
                CallPhase.INCOMING -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    RoundAction(Icons.Filled.CallEnd, stringResource(R.string.decline), Alarm, big = true) { calls.decline() }
                    RoundAction(if (s.videoCall) Icons.Filled.Videocam else Icons.Filled.Call, stringResource(R.string.accept), Moss, big = true) {
                        val need = buildList {
                            if (!Permissions.granted(context, Manifest.permission.RECORD_AUDIO)) add(Manifest.permission.RECORD_AUDIO)
                            if (s.videoCall && !Permissions.granted(context, Manifest.permission.CAMERA)) add(Manifest.permission.CAMERA)
                        }
                        if (need.isNotEmpty()) perms.launch(need.toTypedArray())
                        calls.accept()
                    }
                }
                CallPhase.OUTGOING, CallPhase.ACTIVE -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    RoundAction(if (s.muted) Icons.Filled.MicOff else Icons.Filled.Mic, stringResource(R.string.mute), if (s.muted) Ember else null) { calls.toggleMute() }
                    RoundAction(if (s.cameraOn) Icons.Filled.Videocam else Icons.Filled.VideocamOff, stringResource(R.string.camera), if (s.cameraOn) Ember else null) { calls.toggleCamera() }
                    RoundAction(Icons.Filled.CallEnd, stringResource(R.string.hang_up), Alarm, big = true) { calls.hangUp() }
                    RoundAction(Icons.Filled.Cameraswitch, stringResource(R.string.switch_camera), null) { calls.switchCamera() }
                    RoundAction(if (s.speaker) Icons.Filled.VolumeUp else Icons.Filled.PhoneInTalk, stringResource(R.string.speaker), if (s.speaker) Ember else null) { calls.toggleSpeaker() }
                }
                else -> Unit
            }
            Spacer(Modifier.height(16.dp))
        }
        // own camera, picture-in-picture
        val l = local
        if (s.cameraOn && l != null && s.phase != CallPhase.ENDED) {
            Image(
                l.asImageBitmap(), null, contentScale = ContentScale.Crop,
                modifier = Modifier.align(Alignment.TopEnd).safeDrawingPadding().padding(16.dp).size(110.dp, 150.dp)
                    .clip(RoundedCornerShape(18.dp)).border(2.dp, Ember, RoundedCornerShape(18.dp)),
            )
        }
    }
}

@Composable
private fun RingingStone(ringing: Boolean) {
    val pulse by rememberInfiniteTransition(label = "ring").animateFloat(1f, if (ringing) 1.12f else 1f,
        infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "p")
    Canvas(Modifier.size(220.dp).scale(pulse)) {
        val u = size.minDimension
        val c = Offset(u / 2, u / 2)
        for (i in 0..2) drawCircle(Ember.copy(alpha = 0.35f - i * 0.1f), u * (0.32f + i * 0.08f), c, style = Stroke(u * 0.012f))
        stone(c, u * 0.46f, u * 0.38f, warm = true)
        face(c, u * 0.46f, Eyes.DOTS, Mouth.SMILE)
    }
}

@Composable
private fun RoundAction(icon: ImageVector, label: String, color: Color?, big: Boolean = false, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        FilledIconButton(
            onClick = onClick, modifier = Modifier.size(if (big) 72.dp else 56.dp),
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = color ?: MaterialTheme.colorScheme.surfaceContainerHighest,
                contentColor = if (color == null) MaterialTheme.colorScheme.onSurface else Color(0xFF1A1236),
            ),
        ) { Icon(icon, label, Modifier.size(if (big) 32.dp else 24.dp)) }
        Text(label, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 4.dp))
    }
}

private fun endText(r: EndReason?) = when (r) {
    EndReason.DECLINED -> R.string.call_declined
    EndReason.BUSY -> R.string.call_busy
    EndReason.NO_ANSWER -> R.string.call_no_answer
    EndReason.LINK_LOST -> R.string.call_link_lost
    EndReason.NOT_IN_RANGE -> R.string.call_not_in_range
    else -> R.string.call_ended
}

private fun formatDuration(ms: Long): String { val s = ms / 1000; return "%d:%02d".format(s / 60, s % 60) }

