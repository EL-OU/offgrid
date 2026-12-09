package app.echostone.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.echostone.ui.theme.Abyss
import app.echostone.ui.theme.AccentGradient
import app.echostone.ui.theme.Alarm
import app.echostone.ui.theme.Cyan
import app.echostone.ui.theme.Deep
import app.echostone.ui.theme.GlassBorder
import app.echostone.ui.theme.GlassFill
import app.echostone.ui.theme.GlassFillStrong
import app.echostone.ui.theme.Indigo
import app.echostone.ui.theme.Ink
import app.echostone.ui.theme.Muted
import app.echostone.ui.theme.Rose
import app.echostone.ui.theme.TealMid
import app.echostone.ui.theme.TealTop
import app.echostone.ui.theme.Violet

/** App-wide backdrop: teal light from above fading into near-black, like deep water. */
@Composable
fun AppBackground(modifier: Modifier = Modifier, rings: Boolean = false, content: @Composable BoxScope.() -> Unit) {
    Box(modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Brush.verticalGradient(0f to TealTop, 0.35f to TealMid, 0.7f to Deep, 1f to Abyss))
            drawCircle(Brush.radialGradient(listOf(Cyan.copy(alpha = 0.10f), Color.Transparent), Offset(size.width * 0.85f, 0f), size.width * 0.8f),
                size.width * 0.8f, Offset(size.width * 0.85f, 0f))
            if (rings) {
                val c = Offset(size.width * 0.5f, size.height * 0.27f)
                for (i in 1..5) drawCircle(Color.White.copy(alpha = 0.045f), size.width * 0.12f * i, c, style = Stroke(1.dp.toPx()))
            }
        }
        content()
    }
}

/** Frosted glass: translucent white fill + hairline border. */
fun Modifier.glass(shape: Shape = RoundedCornerShape(26.dp), strong: Boolean = false): Modifier =
    this.clip(shape).background(if (strong) GlassFillStrong else GlassFill, shape).border(1.dp, GlassBorder, shape)

@Composable
fun GlassCard(modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(26.dp), content: @Composable () -> Unit) {
    Column(modifier.glass(shape).padding(16.dp)) { content() }
}

/** Round glass icon button (48 dp) with an optional red dot. */
@Composable
fun RoundButton(icon: ImageVector, description: String?, modifier: Modifier = Modifier, size: Dp = 48.dp,
                tint: Color = Ink, dot: Boolean = false, filled: Brush? = null, enabled: Boolean = true, onClick: () -> Unit) {
    Box(modifier.size(size)) {
        Box(
            Modifier.fillMaxSize().clip(CircleShape)
                .then(if (filled != null) Modifier.background(filled) else Modifier.background(GlassFill).border(1.dp, GlassBorder, CircleShape))
                .clickable(enabled = enabled, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, description, tint = if (enabled) tint else tint.copy(alpha = 0.35f), modifier = Modifier.size(size * 0.46f)) }
        if (dot) Box(Modifier.align(Alignment.TopEnd).offset((-4).dp, 4.dp).size(10.dp).clip(CircleShape).background(Alarm))
    }
}

/** Primary call-to-action: indigo → cyan pill. */
@Composable
fun GradientButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, icon: ImageVector? = null, onClick: () -> Unit) {
    Row(
        modifier.height(56.dp).clip(RoundedCornerShape(28.dp))
            .background(if (enabled) AccentGradient else Brush.horizontalGradient(listOf(GlassFillStrong, GlassFillStrong)))
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 28.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        icon?.let { Icon(it, null, tint = Color.White, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)) }
        Text(text, color = if (enabled) Color.White else Muted, style = MaterialTheme.typography.titleMedium)
    }
}

/** Glass pill with options; the selected one lights up with the accent gradient. */
@Composable
fun SegmentedPills(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.glass(RoundedCornerShape(30.dp)).padding(5.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEachIndexed { i, label ->
            val sel = i == selected
            Box(
                Modifier.clip(RoundedCornerShape(24.dp))
                    .then(if (sel) Modifier.background(AccentGradient) else Modifier.background(Color.Transparent))
                    .clickable { onSelect(i) }.padding(horizontal = 18.dp, vertical = 10.dp),
            ) { Text(label, color = if (sel) Color.White else Muted, style = MaterialTheme.typography.labelLarge, maxLines = 1) }
        }
    }
}

class NavItem(val key: String, val label: String, val icon: ImageVector, val badge: Boolean = false)

/** Floating glass bottom bar: selected tab expands into a labelled pill. */
@Composable
fun FloatingNavBar(items: List<NavItem>, selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.glass(RoundedCornerShape(36.dp), strong = true).background(Deep.copy(alpha = 0.55f)).padding(7.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEach { item ->
            val sel = item.key == selected
            val bg by animateColorAsState(if (sel) Color.White.copy(alpha = 0.92f) else Color.Transparent, label = "nav")
            Row(
                Modifier.clip(RoundedCornerShape(28.dp)).background(bg).clickable { onSelect(item.key) }
                    .padding(horizontal = if (sel) 16.dp else 13.dp, vertical = 12.dp)
                    .then(Modifier.navTag(item.key)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box {
                    Icon(item.icon, item.label, tint = if (sel) Indigo else Ink.copy(alpha = 0.8f), modifier = Modifier.size(22.dp))
                    if (item.badge) Box(Modifier.align(Alignment.TopEnd).size(8.dp).clip(CircleShape).background(Alarm))
                }
                if (sel) {
                    Spacer(Modifier.width(6.dp))
                    Text(item.label, color = Abyss, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
        }
    }
}

private fun Modifier.navTag(key: String) = this.testTag("tab_$key")

/** Screen header: round button left, centered title, actions right. */
@Composable
fun ScreenHeader(title: String, modifier: Modifier = Modifier, left: (@Composable () -> Unit)? = null, right: @Composable RowScope.() -> Unit = {}) {
    Box(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).height(56.dp)) {
        Box(Modifier.align(Alignment.CenterStart)) { left?.invoke() }
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.align(Alignment.Center), maxLines = 1)
        Row(Modifier.align(Alignment.CenterEnd), horizontalArrangement = Arrangement.spacedBy(8.dp), content = right)
    }
}

/** Avatar with an animated gradient ring when the person is reachable right now. */
@Composable
fun RingAvatar(seed: String, label: String, size: Dp = 56.dp, active: Boolean = false, group: Boolean = false) {
    val spin by rememberInfiniteTransition(label = "ring").animateFloat(0f, 360f, infiniteRepeatable(tween(6000, easing = LinearEasing)), label = "r")
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        if (active) {
            Canvas(Modifier.fillMaxSize().rotate(spin)) {
                drawCircle(Brush.sweepGradient(listOf(Indigo, Cyan, Rose, Violet, Indigo)), this.size.minDimension / 2 - 1.5.dp.toPx(), style = Stroke(2.5.dp.toPx()))
            }
        }
        Avatar(seed, label, if (active) size - 9.dp else size, group)
    }
}

/** Small glass label chip, e.g. "Campers". */
@Composable
fun Chip(text: String, modifier: Modifier = Modifier) {
    Text(text, color = Ink.copy(alpha = 0.85f), fontSize = 12.sp, fontWeight = FontWeight.Medium,
        modifier = modifier.glass(RoundedCornerShape(20.dp)).padding(horizontal = 12.dp, vertical = 6.dp))
}

/** Big round "+" story-style bubble. */
@Composable
fun AddBubble(label: String, size: Dp = 56.dp, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(size + 16.dp)) {
        Box(Modifier.size(size).clip(CircleShape).border(1.5.dp, GlassBorder, CircleShape).background(GlassFill).clickable(onClick = onClick),
            contentAlignment = Alignment.Center) {
            Text("+", color = Ink, fontSize = 26.sp, fontWeight = FontWeight.Light)
        }
        Spacer(Modifier.height(6.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = Muted, maxLines = 1, textAlign = TextAlign.Center)
    }
}
