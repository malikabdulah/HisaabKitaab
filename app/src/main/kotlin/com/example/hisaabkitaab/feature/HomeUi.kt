package com.example.hisaabkitaab.feature

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.sp
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.core.time.Period
import com.example.hisaabkitaab.core.ui.LocalAccents
import com.example.hisaabkitaab.data.repository.AddType
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.PI
import kotlin.math.sin

/** Space the card's curves need, so text never meets an edge. Fixed, because the card grows with its text. */
private val CurveTop = 30.dp
private val CurveBottom = 46.dp

/** The curves keep their depth in dp whatever the height, so the outline looks the same with large text. */
private fun cardShape(d: Density) = GenericShape { s, _ ->
    fun y(v: Int) = with(d) { v.dp.toPx() }
    val w = s.width; val h = s.height
    moveTo(0f, y(10))
    cubicTo(w * .2f, y(24), w * .35f, y(18), w * .52f, y(8))
    cubicTo(w * .76f, y(-6), w, y(6), w, y(64))
    lineTo(w, h - y(76))
    cubicTo(w, h - y(28), w * .8f, h - y(12), w * .6f, h - y(20))
    cubicTo(w * .4f, h - y(30), w * .25f, h - y(2), 0f, h - y(2))
    close()
}

/** A soft pebble. [flip] mirrors it, so two side by side do not look stamped. */
private fun pebble(flip: Boolean) = GenericShape { s, _ ->
    fun x(v: Float) = s.width * if (flip) 1 - v else v
    val h = s.height
    moveTo(x(0f), h * .46f)
    cubicTo(x(0f), h * .1f, x(.16f), 0f, x(.46f), h * .01f)
    cubicTo(x(.82f), h * .02f, x(1f), h * .16f, x(1f), h * .52f)
    cubicTo(x(1f), h * .88f, x(.86f), h, x(.52f), h)
    cubicTo(x(.16f), h, x(0f), h * .84f, x(0f), h * .46f)
    close()
}

/** Reaches past the list's side margins to the screen edges. */
private fun Modifier.bleed(by: Dp) = layout { m, c ->
    val extra = by.roundToPx() * 2
    val p = m.measure(c.offset(horizontal = extra))
    layout(p.width - extra, p.height) { p.place(-extra / 2, 0) }
}

/** Follows the finger, and springs back from wherever it was if let go early. */
@Composable
private fun Modifier.pressable(shape: Shape, label: String? = null, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) .96f else 1f, tween(150, easing = LinearOutSlowInEasing), label = "press")
    return graphicsLayer { scaleX = scale; scaleY = scale }.clip(shape).clickable(source, ripple(), onClickLabel = label, role = Role.Button, onClick = onClick)
}

@Composable
fun BalanceCard(o: Overview, now: Boolean, plan: PlanView?, onHide: () -> Unit, onAdd: (AddType) -> Unit) {
    val a = LocalAccents.current
    val density = LocalDensity.current
    val shape = remember(density) { cardShape(density) }
    CompositionLocalProvider(LocalContentColor provides a.onCard) {
        Column(Modifier.bleed(16.dp).fillMaxWidth().background(Brush.linearGradient(listOf(a.cardStart, a.cardEnd)), shape)
            .padding(start = 16.dp, end = 16.dp, top = CurveTop, bottom = CurveBottom), Arrangement.spacedBy(16.dp)) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(if (now) R.string.recorded_balance else R.string.balance_now), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    val hidden = LocalHideAmounts.current
                    IconButton(onHide) { Icon(if (hidden) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, stringResource(if (hidden) R.string.show_amounts else R.string.hide_amounts)) }
                }
                // Shrinks before it would wrap, so a very large balance stays on one line.
                Text(money(o.liquid), Modifier.fillMaxWidth(), autoSize = TextAutoSize.StepBased(20.sp, 44.sp, 1.sp), maxLines = 1,
                    style = MaterialTheme.typography.displayMedium.merge(Tabular), fontWeight = FontWeight.Bold, letterSpacing = (-1).sp)
                if (o.owed != 0L) Text(stringResource(R.string.card_owed, money(o.owed)), style = MaterialTheme.typography.bodyMedium)
            }
            if (now) DayWave(o.period, plan)
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                Metric(stringResource(R.string.income), o.totals.income, Modifier.weight(1f))
                Metric(stringResource(R.string.personal_spending), o.totals.spending, Modifier.weight(1f))
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AddButton(R.string.expense, R.string.shortcut_expense, Icons.Outlined.Add, a.spend, a.spendIcon) { onAdd(AddType.EXPENSE) }
                AddButton(R.string.income, R.string.shortcut_income, Icons.Outlined.ArrowDownward, a.earn, a.onButton) { onAdd(AddType.INCOME) }
            }
            Text(stringResource(R.string.balance_note), Modifier.padding(end = 24.dp), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun AddButton(label: Int, action: Int, icon: ImageVector, fill: Color, dot: Color, onClick: () -> Unit) =
    Row(Modifier.pressable(CircleShape, stringResource(action), onClick).background(fill).heightIn(min = 48.dp).padding(start = 18.dp, end = 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Text(stringResource(label), color = LocalAccents.current.onButton, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        Box(Modifier.size(36.dp).background(dot, CircleShape), Alignment.Center) { Icon(icon, null, Modifier.size(20.dp), Color.White) }
    }

/** How far through the month today is. The words under it say the same, so the drawing itself is left out for screen readers. */
@Composable
private fun DayWave(p: Period, plan: PlanView?) {
    val a = LocalAccents.current
    val days = ChronoUnit.DAYS.between(p.start, p.endExclusive).toInt()
    val day = ChronoUnit.DAYS.between(p.start, LocalDate.now()).toInt() + 1
    // Draws itself once per visit to the app, not on every return to Home.
    var drawn by rememberSaveable { mutableStateOf(false) }
    val part = remember { Animatable(if (drawn) day.toFloat() / days else 0f) }
    LaunchedEffect(day, days) { part.animateTo(day.toFloat() / days, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessVeryLow)); drawn = true }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(Modifier.fillMaxWidth().height(24.dp)) {
            val knob = 9.dp.toPx(); val mid = size.height / 2; val rise = 4.dp.toPx(); val length = 28.dp.toPx()
            fun y(x: Float) = mid + rise * sin(x / length * 2 * PI).toFloat()
            val line = Path().apply {
                var x = 2.dp.toPx(); moveTo(x, y(x))
                while (x < size.width - 4.dp.toPx()) { x += 2.dp.toPx(); lineTo(x, y(x)) }
            }
            val at = knob + (size.width - 2 * knob) * part.value
            val stroke = Stroke(4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            clipRect(left = at) { drawPath(line, a.onCard.copy(alpha = .45f), style = stroke) }
            clipRect(right = at) { drawPath(line, a.wave, style = stroke) }
            drawCircle(a.wave, knob, Offset(at, y(at))); drawCircle(a.onCard, knob - 3.dp.toPx(), Offset(at, y(at)))
        }
        FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Arrangement.spacedBy(2.dp)) {
            Text(stringResource(R.string.day_of, day, days), Modifier.padding(end = 12.dp), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            if (plan != null) Text(stringResource(R.string.per_day_value, money(plan.plan.daily)), style = MaterialTheme.typography.bodyMedium.merge(Tabular), fontWeight = FontWeight.Medium)
        }
    }
}

/** The things waiting for the user. Side by side, or stacked when large text needs the width. */
@Composable
fun WaitingShapes(pending: Int, onReview: () -> Unit, month: Period?, onMonth: () -> Unit) {
    val a = LocalAccents.current
    val stacked = LocalDensity.current.fontScale > 1.3f
    val alone = stacked || pending == 0 || month == null
    val left = remember { pebble(false) }; val right = remember { pebble(true) }
    val first: (@Composable (Modifier) -> Unit)? = if (pending > 0) ({ m ->
        Pebble(left, a.shapeOne, onReview, alone, m) {
            Text("$pending", style = MaterialTheme.typography.headlineMedium.merge(Tabular), fontWeight = FontWeight.Bold)
            Text(pluralStringResource(R.plurals.waiting_review, pending), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        } }) else null
    val second: (@Composable (Modifier) -> Unit)? = if (month != null) ({ m ->
        Pebble(right, a.shapeTwo, onMonth, alone, m) {
            Icon(Icons.Outlined.EventAvailable, null, Modifier.padding(vertical = 4.dp).size(28.dp))
            Text(stringResource(R.string.review_last_month, month.start.format(DateTimeFormatter.ofPattern("MMMM"))), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        } }) else null
    val both = listOfNotNull(first, second)
    if (stacked) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { both.forEach { it(Modifier.fillMaxWidth()) } }
    else Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) { both.forEach { it(Modifier.weight(1f).fillMaxHeight()) } }
}

@Composable
private fun Pebble(shape: Shape, fill: Color, onClick: () -> Unit, alone: Boolean, modifier: Modifier, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalContentColor provides LocalAccents.current.onAccent) {
        val body = modifier.pressable(shape, onClick = onClick).background(fill)
        // On its own line it is as wide as the screen, so its parts sit on one line and it stays low.
        if (alone) Row(body.heightIn(min = 72.dp).padding(horizontal = 28.dp, vertical = 16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { content() }
        else Column(body.heightIn(min = 116.dp).padding(horizontal = 28.dp, vertical = 20.dp), Arrangement.Center) { content() }
    }
