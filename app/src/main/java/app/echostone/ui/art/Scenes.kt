package app.echostone.ui.art

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.echostone.ui.theme.CaveDeep
import app.echostone.ui.theme.CaveHigh
import app.echostone.ui.theme.Cave
import app.echostone.ui.theme.Lavender
import app.echostone.ui.theme.Magenta
import kotlin.math.sin
import kotlin.random.Random

/** Night sky with twinkling stars and soft violet hills — the app-wide backdrop. */
@Composable
fun StarrySky(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit = {}) {
    val stars = remember { val r = Random(42); List(70) { Triple(r.nextFloat(), r.nextFloat() * 0.7f, r.nextFloat()) } }
    val t by rememberInfiniteTransition(label = "sky").animateFloat(0f, 6.283f, infiniteRepeatable(tween(6000, easing = LinearEasing)), label = "tw")
    Box(modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Brush.verticalGradient(listOf(CaveDeep, Color(0xFF221747), Color(0xFF2B1D5A))))
            for ((x, y, phase) in stars) {
                val a = 0.25f + 0.55f * ((sin(t + phase * 6.283f) + 1f) / 2f)
                drawCircle(Color.White.copy(alpha = a), (1f + phase * 1.6f).dp.toPx() / 2f, Offset(x * size.width, y * size.height))
            }
            // soft hills like the swooshes in a night illustration
            val h = size.height
            val w = size.width
            drawPath(Path().apply {
                moveTo(0f, h * 0.82f); cubicTo(w * 0.3f, h * 0.7f, w * 0.6f, h * 0.95f, w, h * 0.78f); lineTo(w, h); lineTo(0f, h); close()
            }, Brush.verticalGradient(listOf(Cave.copy(alpha = 0.7f), CaveDeep), h * 0.7f, h))
            drawPath(Path().apply {
                moveTo(0f, h * 0.9f); cubicTo(w * 0.4f, h * 0.84f, w * 0.7f, h * 0.98f, w, h * 0.9f); lineTo(w, h); lineTo(0f, h); close()
            }, Lavender.copy(alpha = 0.08f))
        }
        content()
    }
}

/** Animated campfire glowing inside a low-poly cave, with Pebble sitting by the fire. */
@Composable
fun CampfireScene(modifier: Modifier = Modifier, showPebble: Boolean = true) {
    val inf = rememberInfiniteTransition(label = "fire")
    val flicker by inf.animateFloat(-1f, 1f, infiniteRepeatable(tween(420, easing = LinearEasing), RepeatMode.Reverse), label = "f")
    val glow by inf.animateFloat(0.85f, 1.05f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "g")
    Canvas(modifier) {
        val w = size.width; val h = size.height
        val fire = Offset(w * 0.5f, h * 0.78f)
        // cave mouth glow
        drawCircle(Brush.radialGradient(listOf(Magenta.copy(alpha = 0.55f), Color(0xFF7A3FA8).copy(alpha = 0.25f), Color.Transparent), fire, w * 0.55f * glow), w * 0.55f * glow, fire)
        // low-poly cave arch (jagged shards)
        val shard = Brush.verticalGradient(listOf(Color(0xFF8E6BD0), CaveHigh), 0f, h)
        val left = Path().apply {
            moveTo(0f, h * 0.15f); lineTo(w * 0.32f, h * 0.18f); lineTo(w * 0.18f, h * 0.3f); lineTo(w * 0.36f, h * 0.36f)
            lineTo(w * 0.12f, h * 0.5f); lineTo(w * 0.22f, h * 0.62f); lineTo(w * 0.06f, h * 0.84f); lineTo(0f, h * 0.84f); close()
        }
        val right = Path().apply {
            moveTo(w, h * 0.15f); lineTo(w * 0.68f, h * 0.18f); lineTo(w * 0.82f, h * 0.3f); lineTo(w * 0.64f, h * 0.36f)
            lineTo(w * 0.88f, h * 0.5f); lineTo(w * 0.78f, h * 0.62f); lineTo(w * 0.94f, h * 0.84f); lineTo(w, h * 0.84f); close()
        }
        val top = Path().apply {
            moveTo(0f, 0f); lineTo(w, 0f); lineTo(w, h * 0.16f); lineTo(w * 0.62f, h * 0.24f); lineTo(w * 0.55f, h * 0.14f)
            lineTo(w * 0.47f, h * 0.27f); lineTo(w * 0.4f, h * 0.15f); lineTo(0f, h * 0.16f); close()
        }
        for (p in listOf(left, right, top)) drawPath(p, shard, alpha = 0.9f)
        for (p in listOf(left, right)) drawPath(p, Color(0xFFFFB26B).copy(alpha = 0.18f), style = Stroke(2.dp.toPx()))
        // floor
        drawOval(Brush.radialGradient(listOf(Color(0xFFFFB26B).copy(alpha = 0.55f), Color.Transparent), fire, w * 0.45f),
            Offset(w * 0.08f, h * 0.74f), Size(w * 0.84f, h * 0.12f))
        // fire
        logs(Offset(fire.x, fire.y + h * 0.02f), w * 0.22f)
        flame(fire, w * 0.14f * glow, h * 0.26f * glow, flicker)
        // sparks
        for (i in 0..3) drawCircle(Color(0xFFFFE592).copy(alpha = 0.7f), 1.5.dp.toPx(),
            Offset(fire.x + (i - 1.5f) * w * 0.03f + flicker * 4f, fire.y - h * (0.3f + i * 0.04f)))
        if (showPebble) {
            val c = Offset(w * 0.7f, h * 0.76f)
            stone(c, w * 0.16f, h * 0.11f, warm = true)
            face(c, w * 0.16f, Eyes.HAPPY, Mouth.SMILE)
        }
    }
}

/** Echo Stone logo: a stone ringed by a golden crescent, with echo arcs. */
@Composable
fun EchoLogo(size: Dp = 96.dp) {
    Canvas(Modifier.size(size)) {
        val u = this.size.minDimension
        val c = Offset(u / 2, u / 2)
        drawArc(Gold, 40f, 290f, false, Offset(u * 0.06f, u * 0.06f), Size(u * 0.88f, u * 0.88f), style = Stroke(u * 0.09f, cap = StrokeCap.Round))
        stone(c + Offset(0f, u * 0.02f), u * 0.5f, u * 0.42f)
        face(c + Offset(0f, u * 0.02f), u * 0.5f, Eyes.HAPPY, Mouth.SMILE)
        for (i in 0..1) {
            val r = u * (0.36f + i * 0.1f)
            drawArc(Gold.copy(alpha = 0.8f - i * 0.35f), -25f, 50f, false, Offset(c.x - r, c.y - r), Size(r * 2, r * 2), style = Stroke(u * 0.035f, cap = StrokeCap.Round))
        }
    }
}
