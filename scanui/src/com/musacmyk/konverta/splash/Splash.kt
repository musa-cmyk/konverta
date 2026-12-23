package com.musacmyk.konverta.splash

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musacmyk.konverta.convert.KONVERTA
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

private val Violet = Color(0xFF534AB7)
private val VioletLight = Color(0xFF7F77DD)
private val Teal = Color(0xFF1D9E75)

private enum class Glyph { VIDEO, AUDIO, PHOTO, TEXT, HEADED_TEXT }
private class FileCard(val name: String, val glyph: Glyph)

/** What Konverta does, as pairs: from → to. */
private val CARDS = listOf(
    FileCard("MP4", Glyph.VIDEO), FileCard("MP3", Glyph.AUDIO),
    FileCard("JPG", Glyph.PHOTO), FileCard("PDF", Glyph.TEXT),
    FileCard("PDF", Glyph.TEXT), FileCard("DOCX", Glyph.HEADED_TEXT),
)
private val CAPTIONS = listOf("Video jadi audio", "Foto jadi PDF", "PDF jadi Word")

private const val CARDS_AT = 320f
private const val CARD_MS = 270f
private const val FLIP_MS = 75f
private const val DONE_AT = CARDS_AT + 6 * CARD_MS
private const val REVEAL_AT = DONE_AT + 380f

/** Whole opening, in milliseconds. */
const val SPLASH_MS = REVEAL_AT + 420f

/**
 * Plays the opening over [content], which is already being prepared underneath, then opens the donut's hole onto it.
 * A tap skips it, and it is skipped by itself when the device has animations switched off. [content] is told whether
 * the opening is still running, so pop-ups can wait.
 */
@Composable
fun WithSplash(play: Boolean, content: @Composable (opening: Boolean) -> Unit) {
    var opening by rememberSaveable { mutableStateOf(play) }
    Box(Modifier.fillMaxSize()) {
        content(opening)
        if (opening) {
            val clock = remember { Animatable(0f) }
            var skipped by remember { mutableStateOf(false) }
            LaunchedEffect(skipped) {
                if (skipped && clock.value < REVEAL_AT) clock.snapTo(REVEAL_AT)
                clock.animateTo(SPLASH_MS, tween((SPLASH_MS - clock.value).toInt(), easing = LinearEasing))
                opening = false
            }
            SplashFrame(clock.value, Modifier.pointerInput(Unit) { detectTapGestures { skipped = true } })
        }
    }
}

/** One moment of the opening, [ms] after the start. */
@Composable
fun SplashFrame(ms: Float, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer()
    Canvas(
        modifier.fillMaxSize().semantics { contentDescription = KONVERTA.name }
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen },
    ) {
        drawRect(scheme.background)
        val reveal = easeIn(part(ms, REVEAL_AT, SPLASH_MS))
        val grow = overshoot(part(ms, 0f, 620f))
        val settle = easeOut(part(ms, 0f, 620f))

        // Starts as the app icon in the middle, then grows and moves up to make room for the name.
        val full = min(min(size.width, size.height) * 0.27f, 118.dp.toPx())
        val r = lerp(full * 0.42f, full, grow)
        val c = Offset(size.width / 2, lerp(size.height * 0.5f, size.height * 0.42f, settle))

        // The hole grows from the donut's own to the whole screen.
        val stroke = r * lerp(0.62f, 0.27f, settle)
        val far = hypot(size.width, size.height)
        val hole = lerp(r - stroke / 2, far, reveal)
        val textAlpha = 1f - part(ms, REVEAL_AT, REVEAL_AT + 160f)

        // One third of a turn with every conversion, so each colour takes its place in turn.
        var turn = lerp(-230f, 0f, settle)
        for (pair in 0 until 3) turn += 120f * easeInOut(part(ms, CARDS_AT + (2 * pair + 0.55f) * CARD_MS, CARDS_AT + (2 * pair + 1.75f) * CARD_MS))
        ring(c, if (reveal > 0f) hole + stroke / 2 else r, stroke, turn)

        if (reveal > 0f) {
            drawCircle(Color.Black, hole, c, blendMode = BlendMode.Clear)
        } else {
            card(measurer, ms, c, r - stroke / 2)
            tick(ms, c, r - stroke / 2)
        }
        words(measurer, ms, c.y + r + stroke / 2 + 30.dp.toPx(), scheme.primary, scheme.onSurface, textAlpha)
    }
}

/** The three arcs of the app icon. */
private fun DrawScope.ring(c: Offset, r: Float, stroke: Float, turn: Float) {
    val cap = (stroke / 2 / r) * 180f / PI.toFloat()
    val sweep = 120f - 2 * cap - 5f
    if (sweep <= 0f) return
    listOf(Violet, VioletLight, Teal).forEachIndexed { i, color ->
        drawArc(color, -90f + turn + i * 120f + cap + 2.5f, sweep, false, Offset(c.x - r, c.y - r), Size(2 * r, 2 * r),
            style = Stroke(stroke, cap = StrokeCap.Round))
    }
}

/** The file in the middle: flips over to show the next format. */
private fun DrawScope.card(measurer: TextMeasurer, ms: Float, c: Offset, room: Float) {
    val t = ms - CARDS_AT
    if (t < 0f || ms >= DONE_AT) return
    val i = (t / CARD_MS).toInt().coerceIn(0, CARDS.lastIndex)
    val local = t - i * CARD_MS
    val file = CARDS[i]
    val isResult = i % 2 == 1
    val color = if (isResult) Teal else Violet
    val pop = if (i == 0) overshoot(part(local, 0f, 180f)) else 1f
    val flip = min(if (i == 0) 1f else part(local, 0f, FLIP_MS), part(CARD_MS - local, 0f, FLIP_MS))
    val h = room * 1.36f
    val w = h * 0.76f
    val left = c.x - w / 2
    val top = c.y - h / 2
    val fold = w * 0.26f
    val round = w * 0.09f

    scale(scaleX = pop * sin(flip * PI.toFloat() / 2).coerceAtLeast(0.02f), scaleY = pop, pivot = c) {
        val sheet = Path().apply {
            moveTo(left + round, top)
            lineTo(left + w - fold, top)
            lineTo(left + w, top + fold)
            lineTo(left + w, top + h - round)
            quadraticTo(left + w, top + h, left + w - round, top + h)
            lineTo(left + round, top + h)
            quadraticTo(left, top + h, left, top + h - round)
            lineTo(left, top + round)
            quadraticTo(left, top, left + round, top)
            close()
        }
        val line = w * 0.045f
        drawPath(sheet, Color.White)
        drawPath(sheet, color, style = Stroke(line, join = StrokeJoin.Round))
        drawPath(Path().apply {
            moveTo(left + w - fold, top); lineTo(left + w - fold, top + fold); lineTo(left + w, top + fold); close()
        }, color)
        glyph(file.glyph, Offset(c.x, top + h * 0.42f), w * 0.5f, color, ms)

        val band = h * 0.25f
        drawRoundRect(color, Offset(left - w * 0.08f, top + h * 0.66f), Size(w * 1.16f, band), CornerRadius(band * 0.28f))
        val label = measurer.measure(file.name, TextStyle(fontSize = (band * 0.6f / density / fontScale).sp, fontWeight = FontWeight.ExtraBold, color = Color.White))
        drawText(label, topLeft = Offset(c.x - label.size.width / 2f, top + h * 0.66f + (band - label.size.height) / 2f))
    }
}

private fun DrawScope.glyph(g: Glyph, at: Offset, s: Float, color: Color, ms: Float) {
    val line = Stroke(s * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    when (g) {
        Glyph.VIDEO -> drawPath(Path().apply {
            moveTo(at.x - s * 0.26f, at.y - s * 0.36f); lineTo(at.x + s * 0.38f, at.y); lineTo(at.x - s * 0.26f, at.y + s * 0.36f); close()
        }, color)

        Glyph.AUDIO -> for (k in -2..2) {
            // Dancing level bars.
            val high = s * (0.16f + 0.26f * abs(sin(ms / 70f + k * 1.3f)))
            drawLine(color, Offset(at.x + k * s * 0.2f, at.y - high), Offset(at.x + k * s * 0.2f, at.y + high), s * 0.11f, StrokeCap.Round)
        }

        Glyph.PHOTO -> {
            drawCircle(color, s * 0.11f, Offset(at.x - s * 0.22f, at.y - s * 0.26f))
            drawPath(Path().apply {
                moveTo(at.x - s * 0.48f, at.y + s * 0.36f); lineTo(at.x - s * 0.14f, at.y - s * 0.02f); lineTo(at.x + s * 0.02f, at.y + s * 0.14f)
                lineTo(at.x + s * 0.2f, at.y - s * 0.14f); lineTo(at.x + s * 0.48f, at.y + s * 0.36f); close()
            }, color)
        }

        Glyph.TEXT, Glyph.HEADED_TEXT -> for (k in 0..3) {
            val y = at.y + (k - 1.5f) * s * 0.24f
            val head = g == Glyph.HEADED_TEXT && k == 0
            val end = if (head) 0.05f else if (k == 3) 0.1f else 0.42f
            drawLine(color, Offset(at.x - s * 0.42f, y), Offset(at.x + s * end, y), if (head) line.width * 1.7f else line.width, StrokeCap.Round)
        }
    }
}

/** All done: a tick, just before the app opens. */
private fun DrawScope.tick(ms: Float, c: Offset, room: Float) {
    if (ms < DONE_AT) return
    val k = overshoot(part(ms, DONE_AT, DONE_AT + 240f))
    val r = room * 0.62f * k
    drawCircle(Teal, r, c)
    // A ripple running out to the ring.
    val wave = part(ms, DONE_AT + 60f, REVEAL_AT)
    drawCircle(Teal.copy(alpha = 0.35f * (1f - wave)), lerp(r, room, wave), c, style = Stroke(room * 0.05f))
    val a = Offset(c.x - r * 0.42f, c.y + r * 0.02f)
    val b = Offset(c.x - r * 0.1f, c.y + r * 0.34f)
    val d = Offset(c.x + r * 0.44f, c.y - r * 0.3f)
    val p = part(ms, DONE_AT + 90f, DONE_AT + 280f)
    if (p <= 0f) return
    val path = Path().apply {
        moveTo(a.x, a.y)
        val first = (p / 0.35f).coerceAtMost(1f)
        lineTo(lerp(a.x, b.x, first), lerp(a.y, b.y, first))
        if (p > 0.35f) {
            val second = (p - 0.35f) / 0.65f
            lineTo(lerp(b.x, d.x, second), lerp(b.y, d.y, second))
        }
    }
    drawPath(path, Color.White, style = Stroke(r * 0.18f, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/** Name (letter by letter), what is being converted, and who made it. */
private fun DrawScope.words(measurer: TextMeasurer, ms: Float, top: Float, primary: Color, onSurface: Color, alpha: Float) {
    if (alpha <= 0f) return
    val style = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.Bold)
    val name = measurer.measure(KONVERTA.name, style)
    var x = (size.width - name.size.width) / 2
    KONVERTA.name.forEachIndexed { i, ch ->
        val p = easeOut(part(ms, 260f + i * 38f, 560f + i * 38f))
        val letter = measurer.measure(ch.toString(), style)
        drawText(letter, primary.copy(alpha = p * alpha), Offset(x, top + (1f - p) * 22.dp.toPx()))
        x += letter.size.width
    }

    val capTop = top + name.size.height + 6.dp.toPx()
    CAPTIONS.forEachIndexed { i, text ->
        val from = CARDS_AT + 2 * i * CARD_MS
        val show = min(part(ms, from + 40f, from + 150f), part(from + 2 * CARD_MS - ms, 0f, 90f))
        if (show > 0f) {
            val m = measurer.measure(text, TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Medium))
            drawText(m, onSurface.copy(alpha = 0.8f * show * alpha), Offset((size.width - m.size.width) / 2, capTop + (1f - show) * 6.dp.toPx()))
        }
    }
    val ready = part(ms, DONE_AT + 40f, DONE_AT + 160f)
    if (ready > 0f) {
        val m = measurer.measure("Siap dipakai", TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold))
        drawText(m, Teal.copy(alpha = ready * alpha), Offset((size.width - m.size.width) / 2, capTop))
    }

    val by = measurer.measure(KONVERTA.createdBy, TextStyle(fontSize = 13.sp))
    drawText(by, onSurface.copy(alpha = 0.6f * part(ms, 620f, 900f) * alpha),
        Offset((size.width - by.size.width) / 2, size.height - by.size.height - 52.dp.toPx()))
}

private fun part(v: Float, from: Float, to: Float) = ((v - from) / (to - from)).coerceIn(0f, 1f)
private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
private fun easeOut(t: Float) = 1f - (1f - t) * (1f - t) * (1f - t)
private fun easeIn(t: Float) = t * t * t
private fun easeInOut(t: Float) = t * t * (3f - 2f * t)
private fun overshoot(t: Float): Float { val u = t - 1f; return 1f + 2.4f * u * u * u + 1.4f * u * u }
