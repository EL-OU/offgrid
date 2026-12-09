package app.echostone.ui.art

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.echostone.R

/** "Stone Pals" sticker pack. Only the id travels over the mesh (a few bytes), so stickers are instant even on Bluetooth. */
class StickerDef(val id: String, val label: Int, val pack: Int = 0, val draw: DrawScope.() -> Unit)

object StickerPack {
    val all: List<StickerDef> = listOf(
        StickerDef("pebble_wave", R.string.st_wave) { pebble(Eyes.DOTS, Mouth.SMILE); waveHand() },
        StickerDef("pebble_laugh", R.string.st_laugh) { pebble(Eyes.HAPPY, Mouth.LAUGH); tears() },
        StickerDef("pebble_love", R.string.st_love) { pebble(Eyes.HEARTS, Mouth.SMILE); floatingHearts() },
        StickerDef("pebble_thumbs", R.string.st_thumbs) { pebble(Eyes.HAPPY, Mouth.SMILE); thumbsUp() },
        StickerDef("pebble_coffee", R.string.st_coffee) { pebble(Eyes.HAPPY, Mouth.TINY, dx = -0.08f); coffee() },
        StickerDef("pebble_meeting", R.string.st_meeting) { pebble(Eyes.FOCUSED, Mouth.FLAT, dy = -0.08f, blush = false); laptop() },
        StickerDef("pebble_otw", R.string.st_otw) { speedLines(); pebble(Eyes.WIDE, Mouth.O, tilt = -12f) },
        StickerDef("pebble_campfire", R.string.st_campfire) { pebble(Eyes.HAPPY, Mouth.SMILE, dx = -0.15f, warm = true); campfire() },
        StickerDef("pebble_tent", R.string.st_tent) { tent() },
        StickerDef("pebble_sleep", R.string.st_sleep) { pebble(Eyes.SLEEPY, Mouth.TINY, blush = false); zzz() },
        StickerDef("pebble_echo", R.string.st_echo) { pebble(Eyes.HAPPY, Mouth.SHOUT, dx = -0.12f); echoWaves() },
        StickerDef("pebble_help", R.string.st_help) { pebble(Eyes.WIDE, Mouth.O, dx = -0.05f); flag() },
        StickerDef("pebble_cairn", R.string.st_cairn) { cairn() },
        StickerDef("pebble_shy", R.string.st_shy) { pebble(Eyes.DOWN, Mouth.TINY); bigBlush() },
        // ---- Office pack ----
        StickerDef("office_deadline", R.string.st_deadline, 1) { pebble(Eyes.WIDE, Mouth.O, dx = -0.1f); clock() },
        StickerDef("office_idea", R.string.st_idea, 1) { pebble(Eyes.HAPPY, Mouth.SMILE, dy = 0.06f); bulb() },
        StickerDef("office_done", R.string.st_done, 1) { pebble(Eyes.HAPPY, Mouth.LAUGH, dx = -0.1f); bigCheck() },
        StickerDef("office_lunch", R.string.st_lunch, 1) { pebble(Eyes.HEARTS, Mouth.SMILE, dy = -0.06f); bowl() },
        StickerDef("office_focus", R.string.st_focus, 1) { pebble(Eyes.FOCUSED, Mouth.FLAT, blush = false); headphones() },
        StickerDef("office_party", R.string.st_party, 1) { confetti(); pebble(Eyes.HAPPY, Mouth.LAUGH) },
        // ---- Outdoor pack ----
        StickerDef("out_summit", R.string.st_summit, 2) { mountain(); pebbleAt(0.5f, 0.3f, 0.3f, Eyes.HAPPY, Mouth.SMILE) },
        StickerDef("out_rain", R.string.st_rain, 2) { pebble(Eyes.DOWN, Mouth.FLAT, dy = 0.08f); cloud() },
        StickerDef("out_night", R.string.st_night, 2) { moon(); pebble(Eyes.SLEEPY, Mouth.TINY, dy = 0.06f, blush = false) },
        StickerDef("out_fish", R.string.st_fish, 2) { pebble(Eyes.WIDE, Mouth.SMILE, dx = -0.12f); fish() },
        StickerDef("out_marshmallow", R.string.st_marshmallow, 2) { pebble(Eyes.HEARTS, Mouth.SMILE, dx = -0.12f, warm = true); marshmallow() },
        StickerDef("out_compass", R.string.st_compass, 2) { pebble(Eyes.FOCUSED, Mouth.TINY, dx = -0.1f); compass() },
    )
    private val byId = all.associateBy { it.id }
    fun get(id: String): StickerDef? = byId[id]
}

/** Draws a sticker. [animated] adds a gentle bob-and-wiggle, like it's alive. */
@Composable
fun Sticker(id: String, size: Dp = 120.dp, modifier: Modifier = Modifier, animated: Boolean = false) {
    val def = StickerPack.get(id) ?: StickerPack.all.first()
    if (!animated) { Canvas(modifier.size(size)) { def.draw(this) }; return }
    val t by androidx.compose.animation.core.rememberInfiniteTransition(label = "st").animateFloat(
        -1f, 1f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(900), androidx.compose.animation.core.RepeatMode.Reverse), label = "b",
    )
    Canvas(modifier.size(size).graphicsLayer { translationY = t * size.toPx() * 0.03f; rotationZ = t * 4f }) { def.draw(this) }
}

// ----------------------------------------------------------------------------- building blocks
private val DrawScope.u: Float get() = size.minDimension

private fun DrawScope.pebble(eyes: Eyes, mouth: Mouth, dx: Float = 0f, dy: Float = 0f, tilt: Float = 0f, warm: Boolean = false, blush: Boolean = true) {
    val c = Offset(u * (0.5f + dx), u * (0.56f + dy))
    rotate(tilt, c) {
        stone(c, u * 0.66f, u * 0.56f, warm)
        face(c, u * 0.66f, eyes, mouth, blush)
    }
}

private fun DrawScope.waveHand() {
    val h = Offset(u * 0.85f, u * 0.32f)
    drawCircle(StoneLight, u * 0.08f, h); drawCircle(StoneInk.copy(alpha = 0.5f), u * 0.08f, h, style = Stroke(u * 0.015f))
    for (i in 0..1) drawArc(Gold, -60f, 70f, false, Offset(h.x - u * (0.06f + i * 0.05f), h.y - u * (0.16f + i * 0.05f)),
        Size(u * (0.2f + i * 0.1f), u * (0.2f + i * 0.1f)), style = Stroke(u * 0.02f, cap = StrokeCap.Round))
}

private fun DrawScope.tears() {
    val blue = Color(0xFF7FD3FF)
    for (s in listOf(-1f, 1f)) drawOval(blue, Offset(u * 0.5f + s * u * 0.3f - u * 0.03f, u * 0.5f), Size(u * 0.06f, u * 0.1f))
}

private fun DrawScope.floatingHearts() {
    heart(Offset(u * 0.82f, u * 0.2f), u * 0.14f, Color(0xFFFF4D7A))
    heart(Offset(u * 0.18f, u * 0.26f), u * 0.09f, Color(0xFFFF8FB8))
}

private fun DrawScope.thumbsUp() {
    val x = u * 0.7f; val y = u * 0.55f
    roundRect(Gold, x, y, u * 0.2f, u * 0.18f, u * 0.05f)
    roundRect(Gold, x + u * 0.02f, y - u * 0.17f, u * 0.08f, u * 0.2f, u * 0.04f)
    drawRoundRect(StoneInk.copy(alpha = 0.5f), Offset(x, y), Size(u * 0.2f, u * 0.18f), androidx.compose.ui.geometry.CornerRadius(u * 0.05f), style = Stroke(u * 0.012f))
}

private fun DrawScope.coffee() {
    val x = u * 0.66f; val y = u * 0.52f
    roundRect(Color(0xFFF4EFFF), x, y, u * 0.2f, u * 0.24f, u * 0.04f)
    roundRect(Color(0xFF8B5A3C), x + u * 0.02f, y + u * 0.02f, u * 0.16f, u * 0.05f, u * 0.02f)
    drawArc(Color(0xFFF4EFFF), -90f, 180f, false, Offset(x + u * 0.15f, y + u * 0.06f), Size(u * 0.12f, u * 0.12f), style = Stroke(u * 0.03f))
    for (i in 0..1) {
        val sx = x + u * (0.06f + i * 0.08f)
        drawArc(LavenderMist, 180f, 180f, false, Offset(sx, y - u * 0.16f), Size(u * 0.05f, u * 0.07f), style = Stroke(u * 0.015f, cap = StrokeCap.Round))
        drawArc(LavenderMist, 0f, 180f, false, Offset(sx, y - u * 0.1f), Size(u * 0.05f, u * 0.07f), style = Stroke(u * 0.015f, cap = StrokeCap.Round))
    }
}
private val LavenderMist = Color(0xFFD9D1FF)

private fun DrawScope.laptop() {
    val x = u * 0.22f; val y = u * 0.62f
    roundRect(Color(0xFF9C8CFF), x, y, u * 0.56f, u * 0.24f, u * 0.03f)
    roundRect(Color(0xFF3B2E78), x + u * 0.04f, y + u * 0.03f, u * 0.48f, u * 0.17f, u * 0.02f)
    roundRect(Color(0xFFB9AEF0), x - u * 0.06f, y + u * 0.23f, u * 0.68f, u * 0.05f, u * 0.02f)
    drawCircle(Gold, u * 0.02f, Offset(u * 0.5f, y + u * 0.115f))
}

private fun DrawScope.speedLines() {
    for (i in 0..2) drawLine(LavenderMist.copy(alpha = 0.8f - i * 0.2f), Offset(u * 0.02f, u * (0.45f + i * 0.1f)), Offset(u * (0.2f - i * 0.03f), u * (0.45f + i * 0.1f)), u * 0.025f, StrokeCap.Round)
}

private fun DrawScope.campfire() {
    val base = Offset(u * 0.76f, u * 0.82f)
    logs(base, u * 0.3f)
    flame(Offset(base.x, base.y - u * 0.02f), u * 0.2f, u * 0.32f)
}

private fun DrawScope.tent() {
    val path = androidx.compose.ui.graphics.Path().apply {
        moveTo(u * 0.1f, u * 0.85f); lineTo(u * 0.5f, u * 0.18f); lineTo(u * 0.9f, u * 0.85f); close()
    }
    drawPath(path, androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Gold, Orange), u * 0.18f, u * 0.85f))
    val door = androidx.compose.ui.graphics.Path().apply {
        moveTo(u * 0.32f, u * 0.85f); lineTo(u * 0.5f, u * 0.45f); lineTo(u * 0.68f, u * 0.85f); close()
    }
    drawPath(door, Color(0xFF2F2361))
    val c = Offset(u * 0.5f, u * 0.72f)
    stone(c, u * 0.26f, u * 0.22f)
    face(c, u * 0.26f, Eyes.DOTS, Mouth.SMILE)
    drawLine(Color(0xFF6B3E2E), Offset(u * 0.5f, u * 0.18f), Offset(u * 0.5f, u * 0.08f), u * 0.02f, StrokeCap.Round)
}

private fun DrawScope.zzz() {
    for ((i, s) in listOf(0.12f, 0.09f, 0.07f).withIndex()) {
        val x = u * (0.68f + i * 0.08f); val y = u * (0.3f - i * 0.1f)
        val p = androidx.compose.ui.graphics.Path().apply { moveTo(x, y); lineTo(x + u * s, y); lineTo(x, y + u * s); lineTo(x + u * s, y + u * s) }
        drawPath(p, LavenderMist, style = Stroke(u * 0.022f, cap = StrokeCap.Round))
    }
}

private fun DrawScope.echoWaves() {
    for (i in 0..2) {
        val r = u * (0.12f + i * 0.1f)
        drawArc(Gold.copy(alpha = 1f - i * 0.28f), -40f, 80f, false, Offset(u * 0.62f - r, u * 0.62f - r), Size(r * 2, r * 2),
            style = Stroke(u * 0.025f, cap = StrokeCap.Round))
    }
}

private fun DrawScope.flag() {
    drawLine(Color(0xFF6B3E2E), Offset(u * 0.8f, u * 0.85f), Offset(u * 0.8f, u * 0.15f), u * 0.025f, StrokeCap.Round)
    val p = androidx.compose.ui.graphics.Path().apply {
        moveTo(u * 0.8f, u * 0.16f); lineTo(u * 0.97f, u * 0.24f); lineTo(u * 0.8f, u * 0.33f); close()
    }
    drawPath(p, Color(0xFFFF4D63))
}

private fun DrawScope.cairn() {
    val sizes = listOf(0.62f to 0.24f, 0.46f to 0.2f, 0.32f to 0.17f)
    var y = u * 0.84f
    sizes.forEachIndexed { i, (w, h) ->
        val c = Offset(u * (0.5f + if (i == 1) 0.03f else 0f), y - u * h / 2)
        stone(c, u * w, u * h, light = if (i == 2) StoneLight else Color(0xFF9C8FD8), dark = if (i == 2) StoneDark else Color(0xFF5B4D9E))
        if (i == 2) face(c, u * w, Eyes.HAPPY, Mouth.SMILE)
        y -= u * h * 0.9f
    }
}

private fun DrawScope.bigBlush() {
    drawOval(Blush.copy(alpha = 0.75f), Offset(u * 0.22f, u * 0.56f), Size(u * 0.14f, u * 0.07f))
    drawOval(Blush.copy(alpha = 0.75f), Offset(u * 0.64f, u * 0.56f), Size(u * 0.14f, u * 0.07f))
}

// ----------------------------------------------------------------------------- office & outdoor props
private val Ink2 = Color(0xFF241A4A)

private fun DrawScope.pebbleAt(x: Float, y: Float, w: Float, eyes: Eyes, mouth: Mouth) {
    val c = Offset(u * x, u * y); stone(c, u * w, u * w * 0.85f); face(c, u * w, eyes, mouth)
}

private fun DrawScope.clock() {
    val c = Offset(u * 0.8f, u * 0.26f); val r = u * 0.14f
    drawCircle(Color.White, r, c); drawCircle(Color(0xFFFF4D63), r, c, style = Stroke(u * 0.025f))
    drawLine(Ink2, c, c + Offset(0f, -r * 0.65f), u * 0.02f, StrokeCap.Round)
    drawLine(Ink2, c, c + Offset(r * 0.5f, 0f), u * 0.02f, StrokeCap.Round)
}

private fun DrawScope.bulb() {
    val c = Offset(u * 0.5f, u * 0.17f)
    drawCircle(Gold.copy(alpha = 0.3f), u * 0.16f, c)
    drawCircle(Color(0xFFFFE592), u * 0.1f, c)
    roundRect(Color(0xFFB9AEF0), c.x - u * 0.05f, c.y + u * 0.08f, u * 0.1f, u * 0.06f, u * 0.015f)
    for (a in listOf(-50f, 0f, 50f)) rotate(a, c) { drawLine(Gold, c + Offset(0f, -u * 0.17f), c + Offset(0f, -u * 0.22f), u * 0.02f, StrokeCap.Round) }
}

private fun DrawScope.bigCheck() {
    val c = Offset(u * 0.8f, u * 0.3f)
    drawCircle(Color(0xFF3EE0A0), u * 0.13f, c)
    val p = androidx.compose.ui.graphics.Path().apply { moveTo(c.x - u * 0.06f, c.y); lineTo(c.x - u * 0.015f, c.y + u * 0.05f); lineTo(c.x + u * 0.07f, c.y - u * 0.05f) }
    drawPath(p, Color.White, style = Stroke(u * 0.03f, cap = StrokeCap.Round))
}

private fun DrawScope.bowl() {
    drawArc(Color(0xFFFF8F3F), 0f, 180f, true, Offset(u * 0.2f, u * 0.62f), Size(u * 0.6f, u * 0.3f))
    drawOval(Color(0xFFFFE592), Offset(u * 0.22f, u * 0.7f), Size(u * 0.56f, u * 0.08f))
    for (i in 0..1) drawLine(Color(0xFF8B5A3C), Offset(u * (0.55f + i * 0.06f), u * 0.74f), Offset(u * (0.75f + i * 0.06f), u * 0.5f), u * 0.02f, StrokeCap.Round)
}

private fun DrawScope.headphones() {
    drawArc(Color(0xFF2DBDF7), 180f, 180f, false, Offset(u * 0.16f, u * 0.2f), Size(u * 0.68f, u * 0.6f), style = Stroke(u * 0.04f, cap = StrokeCap.Round))
    roundRect(Color(0xFF6355FF), u * 0.12f, u * 0.45f, u * 0.1f, u * 0.18f, u * 0.04f)
    roundRect(Color(0xFF6355FF), u * 0.78f, u * 0.45f, u * 0.1f, u * 0.18f, u * 0.04f)
}

private fun DrawScope.confetti() {
    val colors = listOf(Color(0xFFFF5C8A), Color(0xFF2DBDF7), Gold, Color(0xFF3EE0A0), Color(0xFF9B6BFF))
    val pts = listOf(0.12f to 0.15f, 0.85f to 0.12f, 0.2f to 0.38f, 0.9f to 0.4f, 0.5f to 0.08f, 0.7f to 0.22f, 0.3f to 0.1f)
    pts.forEachIndexed { i, (x, y) -> rotate(i * 37f, Offset(u * x, u * y)) { roundRect(colors[i % colors.size], u * x, u * y, u * 0.06f, u * 0.025f, u * 0.01f) } }
}

private fun DrawScope.mountain() {
    val p = androidx.compose.ui.graphics.Path().apply { moveTo(u * 0.02f, u * 0.92f); lineTo(u * 0.5f, u * 0.38f); lineTo(u * 0.98f, u * 0.92f); close() }
    drawPath(p, androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFF9B6BFF), Color(0xFF2A2470)), u * 0.38f, u * 0.92f))
    val snow = androidx.compose.ui.graphics.Path().apply { moveTo(u * 0.4f, u * 0.5f); lineTo(u * 0.5f, u * 0.38f); lineTo(u * 0.6f, u * 0.5f); lineTo(u * 0.53f, u * 0.47f); lineTo(u * 0.47f, u * 0.52f); close() }
    drawPath(snow, Color.White)
    drawLine(Color(0xFF6B3E2E), Offset(u * 0.66f, u * 0.3f), Offset(u * 0.66f, u * 0.08f), u * 0.02f, StrokeCap.Round)
    drawPath(androidx.compose.ui.graphics.Path().apply { moveTo(u * 0.66f, u * 0.08f); lineTo(u * 0.8f, u * 0.13f); lineTo(u * 0.66f, u * 0.18f); close() }, Color(0xFFFF5C8A))
}

private fun DrawScope.cloud() {
    val g = Color(0xFFB9C4D6)
    drawCircle(g, u * 0.12f, Offset(u * 0.38f, u * 0.2f)); drawCircle(g, u * 0.15f, Offset(u * 0.55f, u * 0.16f)); drawCircle(g, u * 0.11f, Offset(u * 0.7f, u * 0.22f))
    roundRect(g, u * 0.28f, u * 0.2f, u * 0.52f, u * 0.12f, u * 0.06f)
    for (i in 0..3) drawLine(Color(0xFF7FD3FF), Offset(u * (0.34f + i * 0.12f), u * 0.37f), Offset(u * (0.31f + i * 0.12f), u * 0.45f), u * 0.02f, StrokeCap.Round)
}

private fun DrawScope.moon() {
    drawCircle(Color(0xFFFFE592), u * 0.13f, Offset(u * 0.78f, u * 0.2f))
    drawCircle(Color(0xFF15293C), u * 0.11f, Offset(u * 0.84f, u * 0.15f))
    for ((x, y) in listOf(0.15f to 0.15f, 0.3f to 0.08f, 0.55f to 0.12f)) drawCircle(Color.White, u * 0.012f, Offset(u * x, u * y))
}

private fun DrawScope.fish() {
    val c = Offset(u * 0.78f, u * 0.62f)
    drawOval(Color(0xFF2DBDF7), Offset(c.x - u * 0.12f, c.y - u * 0.06f), Size(u * 0.2f, u * 0.12f))
    drawPath(androidx.compose.ui.graphics.Path().apply { moveTo(c.x + u * 0.06f, c.y); lineTo(c.x + u * 0.15f, c.y - u * 0.06f); lineTo(c.x + u * 0.15f, c.y + u * 0.06f); close() }, Color(0xFF2DBDF7))
    drawCircle(Color.White, u * 0.015f, c + Offset(-u * 0.07f, -u * 0.01f))
    drawLine(Color(0xFF8B5A3C), Offset(u * 0.62f, u * 0.75f), Offset(u * 0.95f, u * 0.08f), u * 0.018f, StrokeCap.Round)
}

private fun DrawScope.marshmallow() {
    drawLine(Color(0xFF8B5A3C), Offset(u * 0.6f, u * 0.75f), Offset(u * 0.92f, u * 0.18f), u * 0.02f, StrokeCap.Round)
    roundRect(Color(0xFFFFF4E6), u * 0.8f, u * 0.14f, u * 0.13f, u * 0.13f, u * 0.04f)
    roundRect(Color(0xFFE0A86B), u * 0.8f, u * 0.22f, u * 0.13f, u * 0.05f, u * 0.02f)
    flame(Offset(u * 0.86f, u * 0.42f), u * 0.1f, u * 0.14f)
}

private fun DrawScope.compass() {
    val c = Offset(u * 0.8f, u * 0.34f); val r = u * 0.14f
    drawCircle(Color(0xFFF4EFFF), r, c); drawCircle(Gold, r, c, style = Stroke(u * 0.02f))
    drawPath(androidx.compose.ui.graphics.Path().apply { moveTo(c.x, c.y - r * 0.8f); lineTo(c.x + r * 0.2f, c.y); lineTo(c.x - r * 0.2f, c.y); close() }, Color(0xFFFF4D63))
    drawPath(androidx.compose.ui.graphics.Path().apply { moveTo(c.x, c.y + r * 0.8f); lineTo(c.x + r * 0.2f, c.y); lineTo(c.x - r * 0.2f, c.y); close() }, Color(0xFF6E5FB8))
}
