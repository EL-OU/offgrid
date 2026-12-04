package app.echostone.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.echostone.R
import app.echostone.ui.art.CampfireScene
import app.echostone.ui.art.Sticker
import app.echostone.ui.components.InfoCard
import app.echostone.ui.vm.NearbyViewModel
import app.echostone.ui.vm.appViewModel

/** The Campfire: one public channel for everyone around — a crew at camp, a team on an office floor. */
@Composable
fun CampfireScreen(modifier: Modifier, onJoin: () -> Unit) {
    val vm = appViewModel { NearbyViewModel(it) }
    val neighbors by vm.neighbors.collectAsStateWithLifecycle()
    val reachable by vm.reachable.collectAsStateWithLifecycle()
    val around = neighbors.size + reachable.size
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        CampfireScene(Modifier.fillMaxWidth().height(300.dp))
        Text(stringResource(R.string.campfire_title), style = MaterialTheme.typography.displaySmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(
            if (around == 0) stringResource(R.string.campfire_nobody) else stringResource(R.string.campfire_around, around),
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 24.dp),
        )
        Spacer(Modifier.height(20.dp))
        Button(onClick = onJoin, modifier = Modifier.padding(horizontal = 32.dp).fillMaxWidth().height(54.dp)) {
            Text(stringResource(R.string.campfire_join))
        }
        Spacer(Modifier.height(16.dp))
        InfoCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Sticker("pebble_echo", 64.dp)
                Text(stringResource(R.string.campfire_explainer), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 12.dp))
            }
        }
        InfoCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Sticker("pebble_coffee", 64.dp)
                Text(stringResource(R.string.campfire_office), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 12.dp))
            }
        }
        Spacer(Modifier.size(24.dp))
    }
}
