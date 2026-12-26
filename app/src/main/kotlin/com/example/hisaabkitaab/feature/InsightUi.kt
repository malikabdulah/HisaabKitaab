package com.example.hisaabkitaab.feature

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.core.time.Period
import com.example.hisaabkitaab.core.ui.LocalAccents
import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.domain.insight.*
import com.example.hisaabkitaab.domain.scale.*
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

@Composable
private fun InsightCard(title: Int, content: @Composable ColumnScope.() -> Unit) = Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerLowest)) {
    Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) { Text(stringResource(title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold); content() } }

/** Estimates are named as such and never stand beside a recorded total without saying so. */
@Composable
fun PaceCard(vm: LedgerViewModel, o: Overview) {
    val now by vm.weights.collectAsStateWithLifecycle(); val past by vm.earlier.collectAsStateWithLifecycle()
    val entries = now?.takeIf { it.first == o.period }?.second.orEmpty()
    val today = LocalDate.now()
    val pace = remember(entries, o.period) { InsightMath.pace(entries.filter { it.spending != 0L }.map { DaySpend(LocalDate.ofEpochDay(it.epochDay), it.spending) }, o.period.start, o.period.endExclusive, today) }
    val rate = InsightMath.savingsRate(o.totals.income, o.totals.spending)
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    InsightCard(R.string.how_it_goes) {
        if (rate != null) Text(if (LocalHideAmounts.current) stringResource(R.string.amounts_hidden) else if (rate >= 0) stringResource(R.string.kept_share, rate) else stringResource(R.string.spent_beyond, -rate))
        else Text(stringResource(R.string.no_rate), color = soft)
        if (today in o.period) { if (pace != null) {
            Text(stringResource(R.string.pace_projected, money(pace.projected), o.period.endExclusive.minusDays(1).format(DateTimeFormatter.ofPattern("d MMM"))))
            Text(stringResource(R.string.pace_how, money(pace.perDay)), style = MaterialTheme.typography.bodySmall, color = soft)
        } else Text(stringResource(R.string.pace_early), color = soft) }
    }
    val odd = remember(entries, past) { fun of(l: List<EntryWeight>) = l.filter { it.spending > 0 && it.categoryId != null }.map { SpendEntry(it.id, it.title, it.categoryId!!, LocalDate.ofEpochDay(it.epochDay), it.spending) }
        InsightMath.unusual(of(entries), of(past)).take(3) }
    if (odd.isNotEmpty()) { Spacer(Modifier.height(12.dp)); val categories by vm.allCategories.collectAsStateWithLifecycle()
        InsightCard(R.string.larger_than_usual) { odd.forEach { u -> val c = categories.find { c -> c.id == entries.find { it.id == u.id }?.categoryId }?.name.orEmpty()
            LabelledAmount(u.title.ifBlank { c }, money(u.minor)); Text(stringResource(R.string.usual_for, money(u.usual), c), style = MaterialTheme.typography.bodySmall, color = soft) } } }
}

@Composable
fun RegularCard(vm: LedgerViewModel) {
    val items by vm.recurring.collectAsStateWithLifecycle(); val paid by vm.paidRegular.collectAsStateWithLifecycle()
    val bills = items.filter { !it.income && it.status == RecurringStatus.ACTIVE }
    if (bills.isEmpty()) return
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    InsightCard(R.string.regular_costs) {
        LabelledAmount(stringResource(R.string.a_year_all), money(bills.sumOf { InsightMath.yearly(it.amountMinor, it.cadence, it.every) }), MaterialTheme.typography.titleMedium)
        bills.sortedByDescending { InsightMath.yearly(it.amountMinor, it.cadence, it.every) }.take(8).forEach { b ->
            LabelledAmount(b.title, stringResource(R.string.a_year, money(InsightMath.yearly(b.amountMinor, b.cadence, b.every))))
            val amounts = paid.filter { it.recurringId == b.id }.map { it.minor }; val change = InsightMath.priceChange(b.title, amounts)
            if (change != null) Text(stringResource(if (change.now > change.before) R.string.went_up else R.string.went_down, money(change.before), money(change.now)), style = MaterialTheme.typography.bodySmall, color = if (change.now > change.before) MaterialTheme.colorScheme.error else soft)
            else amounts.lastOrNull()?.takeIf { it != b.amountMinor }?.let { Text(stringResource(R.string.expected_paid, money(b.amountMinor), money(it)), style = MaterialTheme.typography.bodySmall, color = soft) }
        }
    }
}

/** The month on the scale, one day at a time. */
@Composable
fun ReplayCard(vm: LedgerViewModel, o: Overview) {
    val live by vm.weights.collectAsStateWithLifecycle()
    val entries = live?.takeIf { it.first == o.period }?.second ?: return
    if (entries.isEmpty()) return
    val first = o.period.start.toEpochDay(); val days = (minOf(LocalDate.now().toEpochDay(), o.period.endExclusive.toEpochDay() - 1) - first).toInt() + 1
    if (days < 2) return
    var day by rememberSaveable(o.period.start) { mutableIntStateOf(days) }
    var playing by remember(o.period) { mutableStateOf(false) }
    val scale = remember(o.period) { Tarazu() }
    val feel = haptics()
    LaunchedEffect(playing) { while (playing) { delay(420); if (day >= days) playing = false else day++ } }
    val shown = remember(entries, day) { entries.filter { it.epochDay < first + day } }
    val weights = remember(shown) { o.period to shown.flatMap { w -> listOfNotNull(w.income.takeIf { it != 0L }?.let { Weight(w.id, Side.INCOME, it, (w.categoryId ?: "") + "|i") }, w.spending.takeIf { it != 0L }?.let { Weight(w.id, Side.SPENDING, it, (w.categoryId ?: "") + "|o") }) } }
    val income = shown.sumOf { it.income }; val spending = shown.sumOf { it.spending }; val date = LocalDate.ofEpochDay(first + day - 1).format(DateTimeFormatter.ofPattern("d MMMM"))
    val hidden = LocalHideAmounts.current
    InsightCard(R.string.replay) {
        val says = stringResource(R.string.up_to, date) + ". " + if (hidden) stringResource(R.string.amounts_hidden) else stringResource(R.string.scale_says, money(income), money(spending))
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(LocalAccents.current.air)) { CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) { Scale(scale, weights, null, hidden, null, says) { } } }
        Text(stringResource(R.string.up_to, date), fontWeight = FontWeight.SemiBold)
        Row { Metric(stringResource(R.string.income), income, Modifier.weight(1f)); Metric(stringResource(R.string.personal_spending), spending, Modifier.weight(1f)) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton({ if (!playing && day >= days) day = 1; playing = !playing }) { Icon(if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, stringResource(if (playing) R.string.pause else R.string.play)) }
            val label = stringResource(R.string.day)
            Slider(day.toFloat(), { v -> val n = Math.round(v); if (n != day) { playing = false; day = n; feel.tick() } }, Modifier.weight(1f).semantics { contentDescription = label; stateDescription = date }, valueRange = 1f..days.toFloat(), steps = (days - 2).coerceAtLeast(0),
                colors = SliderDefaults.colors(activeTickColor = androidx.compose.ui.graphics.Color.Transparent, inactiveTickColor = androidx.compose.ui.graphics.Color.Transparent))
        }
    }
}
