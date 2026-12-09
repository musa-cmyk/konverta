package com.musacmyk.konverta.desktop.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musacmyk.konverta.desktop.engine.Action
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

private const val INNER_RATIO = 0.50f

private fun startAngle(n: Int): Float = -90f - 360f / n / 2f

/** Which slice a touch at [pos] falls on, or -1 for the hole and the outside. */
private fun sliceAt(pos: Offset, size: IntSize, n: Int): Int {
    if (n == 0) return -1
    val cx = size.width / 2f
    val cy = size.height / 2f
    val dx = pos.x - cx
    val dy = pos.y - cy
    val r = sqrt(dx * dx + dy * dy)
    val outer = min(size.width, size.height) / 2f
    if (r > outer || r < outer * INNER_RATIO) return -1
    val angle = Math.toDegrees(atan2(dy, dx).toDouble()).toFloat()
    val rel = ((angle - startAngle(n)) % 360f + 360f) % 360f
    return (rel / (360f / n)).toInt().coerceIn(0, n - 1)
}

/**
 * Filee's donut, for fingers: tap a slice to convert. While working, the hole shows the progress.
 */
@Composable
fun Donut(
    actions: List<Action>,
    enabled: Boolean,
    progress: Float?,
    running: Action?,
    centerTitle: String,
    centerSub: String,
    onPick: (Action) -> Unit,
    modifier: Modifier = Modifier,
) {
    val measurer = rememberTextMeasurer()
    val scheme = MaterialTheme.colorScheme
    val currentActions by rememberUpdatedState(actions)
    val currentEnabled by rememberUpdatedState(enabled)
    val currentOnPick by rememberUpdatedState(onPick)
    var pressed by remember { mutableIntStateOf(-1) }
    val sliceColors = listOf(Violet600, Violet500, Violet400)

    Canvas(
        modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .semantics { contentDescription = "Pilihan format: " + actions.joinToString { it.label + " " + it.sub } }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = { pos ->
                        val i = sliceAt(pos, size, currentActions.size)
                        if (currentEnabled && i >= 0) {
                            pressed = i
                            tryAwaitRelease()
                            pressed = -1
                        }
                    },
                    onTap = { pos ->
                        val i = sliceAt(pos, size, currentActions.size)
                        if (currentEnabled && i >= 0) currentOnPick(currentActions[i])
                    },
                )
            },
    ) {
        val n = actions.size
        if (n == 0) return@Canvas
        val outer = min(size.width, size.height) / 2f
        val inner = outer * INNER_RATIO
        val thickness = outer - inner
        val mid = (outer + inner) / 2f
        val c = Offset(size.width / 2f, size.height / 2f)
        val sweep = 360f / n
        val gap = if (n == 1) 0f else 1.6f
        val start = startAngle(n)

        actions.forEachIndexed { i, action ->
            val base = sliceColors[i % sliceColors.size]
            val color = when {
                running == action -> Teal500
                !enabled -> base.copy(alpha = 0.35f)
                pressed == i -> Violet700
                else -> base
            }
            drawArc(
                color = color,
                startAngle = start + i * sweep + gap / 2f,
                sweepAngle = sweep - gap,
                useCenter = false,
                topLeft = Offset(c.x - mid, c.y - mid),
                size = Size(mid * 2, mid * 2),
                style = Stroke(width = thickness),
            )
            val a = Math.toRadians((start + (i + 0.5f) * sweep).toDouble())
            val p = Offset(c.x + mid * cos(a).toFloat(), c.y + mid * sin(a).toFloat())
            val big = if (n > 9) 13.sp else 15.sp
            val label = measurer.measure(action.label, TextStyle(fontSize = big, fontWeight = FontWeight.Bold))
            val textColor = if (enabled || running == action) Color.White else Color.White.copy(alpha = 0.7f)
            if (action.sub.isEmpty()) {
                drawText(label, textColor, Offset(p.x - label.size.width / 2f, p.y - label.size.height / 2f))
            } else {
                val sub = measurer.measure(action.sub, TextStyle(fontSize = 10.sp))
                val total = label.size.height + sub.size.height
                drawText(label, textColor, Offset(p.x - label.size.width / 2f, p.y - total / 2f))
                drawText(sub, textColor.copy(alpha = 0.85f), Offset(p.x - sub.size.width / 2f, p.y - total / 2f + label.size.height))
            }
        }

        // The hole.
        drawCircle(scheme.surfaceVariant, radius = inner - 6.dp.toPx(), center = c)
        if (progress != null) {
            val ring = inner - 18.dp.toPx()
            drawCircle(scheme.primary.copy(alpha = 0.15f), radius = ring, center = c, style = Stroke(8.dp.toPx()))
            drawArc(
                color = Teal500,
                startAngle = -90f,
                sweepAngle = 360f * progress.coerceIn(0f, 1f),
                useCenter = false,
                topLeft = Offset(c.x - ring, c.y - ring),
                size = Size(ring * 2, ring * 2),
                style = Stroke(8.dp.toPx(), cap = StrokeCap.Round),
            )
        }
        val title = measurer.measure(centerTitle, TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, color = scheme.onSurface))
        val sub = measurer.measure(centerSub, TextStyle(fontSize = 12.sp, color = scheme.onSurface.copy(alpha = 0.7f)))
        val total = title.size.height + sub.size.height
        drawText(title, topLeft = Offset(c.x - title.size.width / 2f, c.y - total / 2f))
        drawText(sub, topLeft = Offset(c.x - sub.size.width / 2f, c.y - total / 2f + title.size.height))
    }
}
