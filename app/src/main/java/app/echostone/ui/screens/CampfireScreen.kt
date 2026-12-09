package app.echostone.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.echostone.R
import app.echostone.ui.art.CampfireScene
import app.echostone.ui.art.Sticker
import app.echostone.ui.components.GlassCard
import app.echostone.ui.components.GradientButton
import app.echostone.ui.components.glass
import app.echostone.ui.theme.GlassBorder
import app.echostone.ui.theme.Muted
import app.echostone.ui.vm.NearbyViewModel
import app.echostone.ui.vm.appViewModel

/** The Campfire: one public channel for everyone around — a crew at camp, a team on an office floor. */
@Composable
fun CampfireScreen(modifier: Modifier, onJoin: () -> Unit) {
    val vm = appViewModel { NearbyViewModel(it) }
    val neighbors by vm.neighbors.collectAsStateWithLifecycle()
    val reachable by vm.reachable.collectAsStateWithLifecycle()
    val around = neighbors.size + reachable.size
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        // Hero card
        Box(
            Modifier.fillMaxWidth().height(440.dp).clip(RoundedCornerShape(34.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFF2A1C5C), Color(0xFF3C2273), Color(0xFF1A1240))))
                .border(1.dp, GlassBorder, RoundedCornerShape(34.dp)),
        ) {
            CampfireScene(Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.65f))))
            // live badge
            Row(Modifier.padding(16.dp).glass(RoundedCornerShape(20.dp)).padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(if (around > 0) Color(0xFF3EE0A0) else Muted))
                Text("  " + stringResource(R.string.campfire_live), style = MaterialTheme.typography.labelSmall)
            }
            // side action column
            Column(
                Modifier.align(Alignment.CenterEnd).padding(end = 12.dp).glass(RoundedCornerShape(30.dp)).padding(vertical = 14.dp, horizontal = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                SideAction(Icons.Filled.Groups, "$around", onJoin)
                SideAction(Icons.Filled.ChatBubble, stringResource(R.string.campfire_chat_short), onJoin)
                SideAction(Icons.Filled.Mic, stringResource(R.string.walkie_clip), onJoin)
                SideAction(Icons.Filled.EmojiEmotions, stringResource(R.string.stickers), onJoin)
            }
            Column(Modifier.align(Alignment.BottomStart).padding(20.dp)) {
                Text(stringResource(R.string.campfire_title), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                Text(
                    if (around == 0) stringResource(R.string.campfire_nobody_short) else stringResource(R.string.campfire_around, around),
                    color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        GradientButton(stringResource(R.string.campfire_join), Modifier.fillMaxWidth(), onClick = onJoin)
        Spacer(Modifier.height(16.dp))
        GlassCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Sticker("pebble_echo", 60.dp)
                Text(stringResource(R.string.campfire_explainer), style = MaterialTheme.typography.bodyMedium, color = Muted,
                    modifier = Modifier.padding(start = 12.dp))
            }
        }
        Spacer(Modifier.height(10.dp))
        GlassCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Sticker("pebble_coffee", 60.dp)
                Text(stringResource(R.string.campfire_office), style = MaterialTheme.typography.bodyMedium, color = Muted,
                    modifier = Modifier.padding(start = 12.dp))
            }
        }
        Spacer(Modifier.size(16.dp))
    }
}

@Composable
private fun SideAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable(onClick = onClick)) {
        Box(Modifier.size(42.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            Icon(icon, label, tint = Color.White, modifier = Modifier.size(21.dp))
        }
        Text(label, style = MaterialTheme.typography.labelSmall, color = Color.White, maxLines = 1, modifier = Modifier.padding(top = 3.dp))
    }
}
