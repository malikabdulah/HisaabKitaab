package com.example.hisaabkitaab.feature

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.core.time.Period
import java.time.format.DateTimeFormatter

data class MonthBar(val period: Period, val income: Long, val spending: Long)

/** Chart scale, kept apart from drawing so it can be tested. Integers only. */
object ChartScale {
    /** The smallest 1, 2, 2.5 or 5 times a power of ten that is at least [max]. In minor units, and never below Rs. 10. */
    fun top(max: Long): Long {
        var unit = 1_000L
        while (true) {
            for (step in longArrayOf(unit, unit * 2, unit * 5 / 2, unit * 5)) if (step >= max) return step
            if (unit > Long.MAX_VALUE / 100) return max
            unit *= 10
        }
    }
    /** "500", "12.5K", "3M", "10B": short enough for an axis. */
    fun label(minor: Long): String {
        val rupees = minor / 100
        val (size, suffix) = when { rupees >= 1_000_000_000 -> 1_000_000_000L to "B"; rupees >= 1_000_000 -> 1_000_000L to "M"; rupees >= 1_000 -> 1_000L to "K"; else -> return "$rupees" }
        val hundredths = rupees * 100 / size
        return java.math.BigDecimal.valueOf(hundredths, 2).stripTrailingZeros().toPlainString() + suffix
    }
}

/** Income and spending keep these colours everywhere they are charted. Checked for colour blindness and contrast in both themes. */
private data class ChartColors(val income: Color, val spending: Color)
@Composable private fun chartColors() = if (MaterialTheme.colorScheme.background.luminance() < .5f) ChartColors(Color(0xFF8FE06A), Color(0xFFFF8063)) else ChartColors(Color(0xFF1F7A3A), Color(0xFFF26B4D))

@Composable private fun Key(color: Color, label: String) = Row(verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(12.dp).clip(CircleShape).background(color)); Spacer(Modifier.width(6.dp))
    Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Side-by-side bars per month on one shared scale. Tapping a month shows it, so every exact figure is one tap away. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TrendChart(months: List<MonthBar>, shown: Period, onPick: (Period) -> Unit) {
    val colors = chartColors()
    val hide = LocalHideAmounts.current
    val top = ChartScale.top(months.maxOf { maxOf(it.income, it.spending) })
    val measurer = rememberTextMeasurer()
    val axis = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val labels = if (hide) emptyList() else listOf(top, top / 2, 0L).map { measurer.measure(ChartScale.label(it), axis, maxLines = 1) }
    val grid = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .7f)
    val density = LocalDensity.current
    val gutter = with(density) { ((labels.maxOfOrNull { it.size.width } ?: 0).toDp()) + if (hide) 0.dp else 8.dp }
    val name = DateTimeFormatter.ofPattern("MMM"); val full = DateTimeFormatter.ofPattern("MMMM yyyy")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) { Key(colors.income, stringResource(R.string.income)); Key(colors.spending, stringResource(R.string.personal_spending)) }
    Box(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(start = gutter)) {
            months.forEach { m ->
                val on = m.period == shown
                val text = stringResource(R.string.trend_month, m.period.start.format(full), money(m.income), money(m.spending))
                Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(if (on) MaterialTheme.colorScheme.onSurface.copy(alpha = .1f) else Color.Transparent) // Quiet, so the bars stay the loudest thing here.
                    
                    .selectable(on, role = Role.Button) { onPick(m.period) }
                    .clearAndSetSemantics { contentDescription = text; selected = on; role = Role.Button; onClick { onPick(m.period); true } }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.height(168.dp))
                    Text(m.period.start.format(name), Modifier.padding(vertical = 6.dp), maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelLarge, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                        color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Canvas(Modifier.fillMaxWidth().height(168.dp)) {
            val y0 = size.height; val yTop = 16.dp.toPx(); val x0 = gutter.toPx()
            fun y(v: Long) = y0 - (y0 - yTop) * (v.coerceAtLeast(0).toDouble() / top).toFloat()
            listOf(top, top / 2, 0L).forEachIndexed { i, v ->
                drawLine(grid, Offset(x0, y(v)), Offset(size.width, y(v)), 1.dp.toPx())
                labels.getOrNull(i)?.let { drawText(it, topLeft = Offset(x0 - 8.dp.toPx() - it.size.width, y(v) - it.size.height / 2f)) }
            }
            val slot = (size.width - x0) / months.size
            val bar = minOf(18.dp.toPx(), slot * .32f); val gap = 3.dp.toPx(); val r = CornerRadius(6.dp.toPx())
            months.forEachIndexed { i, m ->
                val mid = x0 + slot * (i + .5f)
                listOf(m.income to mid - gap / 2 - bar, m.spending to mid + gap / 2).forEachIndexed { k, (v, x) ->
                    if (v > 0) drawPath(Path().apply { addRoundRect(RoundRect(Rect(Offset(x, minOf(y(v), y0 - 2.dp.toPx())), Size(bar, maxOf(y0 - y(v), 2.dp.toPx()))), topLeft = r, topRight = r)) }, if (k == 0) colors.income else colors.spending)
                }
            }
        }
    }
}
