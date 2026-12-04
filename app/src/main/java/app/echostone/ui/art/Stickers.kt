package app.echostone.ui.art

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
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
class StickerDef(val id: String, val label: Int, val draw: DrawScope.() -> Unit)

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
    )
    private val byId = all.associateBy { it.id }
    fun get(id: String): StickerDef? = byId[id]
}

@Composable
fun Sticker(id: String, size: Dp = 120.dp, modifier: Modifier = Modifier) {
    val def = StickerPack.get(id) ?: StickerPack.all.first()
    Canvas(modifier.size(size)) { def.draw(this) }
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
