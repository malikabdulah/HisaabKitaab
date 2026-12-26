package com.example.hisaabkitaab.core.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.material3.Icon

/** A soft, slightly uneven stone. Drawn in a 46-unit box. */
val StoneShape = GenericShape { size, _ ->
    val x = size.width / 46f; val y = size.height / 46f
    fun c(a: Float, b: Float, c: Float, d: Float, e: Float, f: Float) = cubicTo(a * x, b * y, c * x, d * y, e * x, f * y)
    moveTo(23 * x, 2 * y); c(33f, 0f, 43f, 7f, 44f, 18f); c(45f, 29f, 45f, 40f, 33f, 43f); c(21f, 46f, 6f, 43f, 3f, 31f); c(0f, 19f, 1f, 14f, 8f, 7f); c(15f, 0f, 17f, 3f, 23f, 2f); close()
}

/** The top of an island rising from the bottom of the screen. */
val ShoreShape = GenericShape { size, _ ->
    val u = size.width / 390f
    moveTo(0f, 30 * u); cubicTo(14 * u, 16 * u, 56 * u, 14 * u, 120 * u, 11 * u); cubicTo(186 * u, 7 * u, 262 * u, 0f, 326 * u, 8 * u); cubicTo(356 * u, 12 * u, 378 * u, 18 * u, 390 * u, 32 * u)
    lineTo(size.width, size.height); lineTo(0f, size.height); close()
}

/** Land that runs off both sides of the screen. The curves keep their size; only the middle grows with the content. */
val IslandShape = GenericShape { size, d ->
    val x = size.width / 390f; val u = size.width / 390f; val h = size.height
    fun top(a: Float, b: Float, c: Float, e: Float, f: Float, g: Float) = cubicTo(a * x, b * u, c * x, e * u, f * x, g * u)
    fun low(a: Float, b: Float, c: Float, e: Float, f: Float, g: Float) = cubicTo(a * x, h - b * u, c * x, h - e * u, f * x, h - g * u)
    moveTo(-14 * x, 62 * u); top(-14f, 18f, 50f, 20f, 118f, 14f); top(186f, 8f, 262f, 0f, 326f, 10f); top(390f, 20f, 404f, 30f, 404f, 68f)
    lineTo(404 * x, h - 58 * u); low(404f, 12f, 344f, 12f, 276f, 14f); low(208f, 16f, 136f, -4f, 68f, 2f); low(0f, 8f, -14f, 12f, -14f, 54f); close()
}

@Composable
fun Stone(color: Color, icon: ImageVector, size: Dp, tint: Color, modifier: Modifier = Modifier, iconSize: Dp = size * .45f) =
    Box(modifier.size(size).background(color, StoneShape), Alignment.Center) { Icon(icon, null, Modifier.size(iconSize), tint) }

/** The month as a wavy path. [progress] is how much of it has passed, 0 to 1. Decorative: the words beside it say the same. */
@Composable
fun MonthPath(progress: Float, colors: IslandColors, modifier: Modifier = Modifier) = Canvas(modifier.fillMaxWidth().height(32.dp)) {
    val stroke = 7.dp.toPx(); val r = 12.5.dp.toPx(); val pad = stroke / 2; val half = (size.width - 2 * pad) / 12; val mid = size.height / 2; val rise = 14.dp.toPx()
    val path = Path().apply { moveTo(pad, mid); repeat(12) { relativeQuadraticTo(half / 2, if (it % 2 == 0) -rise else rise, half, 0f) } }
    val line = Stroke(stroke, cap = StrokeCap.Round)
    drawPath(path, colors.pathAhead, style = line)
    val p = progress.coerceIn(0f, 1f); val at = (size.width - 2 * r) * p + r
    if (p > 0f) clipRect(right = if (p == 1f) size.width else at) { drawPath(path, colors.path, style = line) }
    if (p > 0f && p < 1f) {
        val t = (at - pad) / half; val k = t.toInt().coerceAtMost(11); val f = t - k
        val y = mid + (if (k % 2 == 0) -rise else rise) * 2 * f * (1 - f)
        drawCircle(colors.path, r + stroke * .36f, Offset(at, y)); drawCircle(colors.marker, r - stroke * .36f, Offset(at, y))
    }
}
