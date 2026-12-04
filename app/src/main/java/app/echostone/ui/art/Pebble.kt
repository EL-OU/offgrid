package app.echostone.ui.art

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke

/** Pebble — Echo Stone's mascot: a smooth river stone with a face. All art is drawn in code. */
enum class Eyes { DOTS, HAPPY, HEARTS, SLEEPY, WIDE, DOWN, FOCUSED }
enum class Mouth { SMILE, LAUGH, O, FLAT, SHOUT, TINY }

val StoneLight = Color(0xFFB7ACE6)
val StoneDark = Color(0xFF6E5FB8)
val StoneInk = Color(0xFF241A4A)
val Blush = Color(0xFFFF8FB8)
val Gold = Color(0xFFFFC83D)
val Orange = Color(0xFFFF8F3F)

fun stonePath(c: Offset, w: Float, h: Float): Path = Path().apply {
    moveTo(c.x - w * 0.5f, c.y + h * 0.08f)
    cubicTo(c.x - w * 0.53f, c.y - h * 0.42f, c.x - w * 0.12f, c.y - h * 0.56f, c.x + w * 0.1f, c.y - h * 0.5f)
    cubicTo(c.x + w * 0.44f, c.y - h * 0.46f, c.x + w * 0.56f, c.y - h * 0.12f, c.x + w * 0.5f, c.y + h * 0.14f)
    cubicTo(c.x + w * 0.46f, c.y + h * 0.47f, c.x + w * 0.16f, c.y + h * 0.53f, c.x - w * 0.04f, c.y + h * 0.5f)
    cubicTo(c.x - w * 0.34f, c.y + h * 0.5f, c.x - w * 0.49f, c.y + h * 0.34f, c.x - w * 0.5f, c.y + h * 0.08f)
    close()
}

/** Draws a stone body. [warm] tints it with fire light. */
fun DrawScope.stone(c: Offset, w: Float, h: Float, warm: Boolean = false, light: Color = StoneLight, dark: Color = StoneDark) {
    val p = stonePath(c, w, h)
    // contact shadow
    drawOval(Color.Black.copy(alpha = 0.25f), Offset(c.x - w * 0.42f, c.y + h * 0.4f), Size(w * 0.84f, h * 0.2f))
    drawPath(p, Brush.verticalGradient(listOf(if (warm) Color(0xFFE9C9A8) else light, dark), c.y - h / 2, c.y + h / 2))
    if (warm) drawPath(p, Brush.horizontalGradient(listOf(Gold.copy(alpha = 0.35f), Color.Transparent), c.x - w / 2, c.x + w / 3))
    drawPath(p, StoneInk.copy(alpha = 0.55f), style = Stroke(width = w * 0.03f))
    // glossy highlight
    drawOval(Color.White.copy(alpha = 0.28f), Offset(c.x - w * 0.32f, c.y - h * 0.36f), Size(w * 0.26f, h * 0.13f))
}

fun DrawScope.face(c: Offset, w: Float, eyes: Eyes, mouth: Mouth, blush: Boolean = true) {
    val ex = w * 0.17f
    val ey = c.y - w * 0.04f
    val er = w * 0.055f
    val sw = w * 0.035f
    val l = Offset(c.x - ex, ey); val r = Offset(c.x + ex, ey)
    when (eyes) {
        Eyes.DOTS -> { drawCircle(StoneInk, er, l); drawCircle(StoneInk, er, r); drawCircle(Color.White, er * 0.35f, l + Offset(er * 0.3f, -er * 0.3f)); drawCircle(Color.White, er * 0.35f, r + Offset(er * 0.3f, -er * 0.3f)) }
        Eyes.WIDE -> { drawCircle(Color.White, er * 1.5f, l); drawCircle(Color.White, er * 1.5f, r); drawCircle(StoneInk, er * 0.9f, l); drawCircle(StoneInk, er * 0.9f, r) }
        Eyes.HAPPY -> for (e in listOf(l, r)) drawArc(StoneInk, 200f, 140f, false, Offset(e.x - er * 1.3f, e.y - er * 0.6f), Size(er * 2.6f, er * 2.2f), style = Stroke(sw, cap = StrokeCap.Round))
        Eyes.SLEEPY -> for (e in listOf(l, r)) drawArc(StoneInk, 20f, 140f, false, Offset(e.x - er * 1.2f, e.y - er * 1.4f), Size(er * 2.4f, er * 2f), style = Stroke(sw, cap = StrokeCap.Round))
        Eyes.DOWN -> for (e in listOf(l, r)) drawCircle(StoneInk, er * 0.8f, e + Offset(0f, er * 0.8f))
        Eyes.FOCUSED -> for (e in listOf(l, r)) drawLine(StoneInk, e - Offset(er * 1.1f, 0f), e + Offset(er * 1.1f, 0f), sw * 1.2f, StrokeCap.Round)
        Eyes.HEARTS -> for (e in listOf(l, r)) heart(e, er * 2.4f, Color(0xFFFF4D7A))
    }
    if (blush) { drawOval(Blush.copy(alpha = 0.55f), Offset(l.x - er * 2.2f, ey + er * 1.3f), Size(er * 2.4f, er * 1.2f)); drawOval(Blush.copy(alpha = 0.55f), Offset(r.x - er * 0.2f, ey + er * 1.3f), Size(er * 2.4f, er * 1.2f)) }
    val my = c.y + w * 0.12f
    when (mouth) {
        Mouth.SMILE -> drawArc(StoneInk, 20f, 140f, false, Offset(c.x - w * 0.1f, my - w * 0.08f), Size(w * 0.2f, w * 0.13f), style = Stroke(sw, cap = StrokeCap.Round))
        Mouth.LAUGH -> {
            drawArc(StoneInk, 0f, 180f, true, Offset(c.x - w * 0.12f, my - w * 0.07f), Size(w * 0.24f, w * 0.18f))
            drawArc(Color(0xFFFF7A90), 30f, 120f, true, Offset(c.x - w * 0.07f, my + w * 0.0f), Size(w * 0.14f, w * 0.1f))
        }
        Mouth.O -> drawOval(StoneInk, Offset(c.x - w * 0.035f, my - w * 0.02f), Size(w * 0.07f, w * 0.08f))
        Mouth.FLAT -> drawLine(StoneInk, Offset(c.x - w * 0.06f, my), Offset(c.x + w * 0.06f, my), sw, StrokeCap.Round)
        Mouth.TINY -> drawArc(StoneInk, 30f, 120f, false, Offset(c.x - w * 0.04f, my - w * 0.03f), Size(w * 0.08f, w * 0.06f), style = Stroke(sw, cap = StrokeCap.Round))
        Mouth.SHOUT -> drawOval(StoneInk, Offset(c.x - w * 0.07f, my - w * 0.05f), Size(w * 0.14f, w * 0.16f))
    }
}

fun DrawScope.heart(c: Offset, s: Float, color: Color) {
    val p = Path().apply {
        moveTo(c.x, c.y + s * 0.35f)
        cubicTo(c.x - s * 0.6f, c.y - s * 0.05f, c.x - s * 0.35f, c.y - s * 0.55f, c.x, c.y - s * 0.2f)
        cubicTo(c.x + s * 0.35f, c.y - s * 0.55f, c.x + s * 0.6f, c.y - s * 0.05f, c.x, c.y + s * 0.35f)
        close()
    }
    drawPath(p, color)
}

fun DrawScope.flame(base: Offset, w: Float, h: Float, flicker: Float = 0f) {
    val tip = Offset(base.x + w * 0.1f * flicker, base.y - h)
    val outer = Path().apply {
        moveTo(base.x - w / 2, base.y)
        cubicTo(base.x - w * 0.6f, base.y - h * 0.45f, tip.x - w * 0.25f, base.y - h * 0.6f, tip.x, tip.y)
        cubicTo(tip.x + w * 0.15f, base.y - h * 0.55f, base.x + w * 0.65f, base.y - h * 0.4f, base.x + w / 2, base.y)
        close()
    }
    drawPath(outer, Brush.verticalGradient(listOf(Gold, Orange), tip.y, base.y))
    val inner = Path().apply {
        moveTo(base.x - w * 0.22f, base.y)
        cubicTo(base.x - w * 0.25f, base.y - h * 0.3f, base.x, base.y - h * 0.45f, base.x + w * 0.02f * flicker, base.y - h * 0.62f)
        cubicTo(base.x + w * 0.12f, base.y - h * 0.35f, base.x + w * 0.26f, base.y - h * 0.2f, base.x + w * 0.22f, base.y)
        close()
    }
    drawPath(inner, Color(0xFFFFF2B8))
}

fun DrawScope.logs(c: Offset, w: Float) {
    val brown = Color(0xFF6B3E2E); val end = Color(0xFFC98A5E)
    for (dir in listOf(-1f, 1f)) {
        val a = Offset(c.x - w * 0.45f * dir, c.y + w * 0.08f); val b = Offset(c.x + w * 0.45f * dir, c.y - w * 0.04f)
        drawLine(brown, a, b, w * 0.14f, StrokeCap.Round)
        drawCircle(end, w * 0.06f, a)
    }
}

fun DrawScope.roundRect(color: Color, x: Float, y: Float, w: Float, h: Float, r: Float) =
    drawRoundRect(color, Offset(x, y), Size(w, h), CornerRadius(r, r))
