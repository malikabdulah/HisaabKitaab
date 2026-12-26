package com.example.hisaabkitaab.feature

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.core.money.Money
import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.data.repository.CommandResult
import com.example.hisaabkitaab.domain.budget.InvestPlanner
import java.time.LocalDate
import java.util.UUID

/** Money waiting at the broker is added only when the value does not already include it. */
val BrokerValueEntity.worth get() = valueMinor + if (includesCash) 0 else cashMinor

enum class BrokerAct(val label: Int) { SEND(R.string.broker_send), TAKE(R.string.broker_take), VALUE(R.string.broker_value), DIVIDEND(R.string.broker_dividend), CHARGE(R.string.broker_charge), TARGET(R.string.broker_target) }

@Composable
fun BrokerRow(b: BrokerAccount, value: BrokerValueEntity?, onClick: () -> Unit) = FlatRow(onClick, { Text(b.name) },
    supporting = { Text(listOfNotNull(value?.let { stringResource(R.string.valued_on, shortDate(it.epochDay)) } ?: stringResource(R.string.broker_put_in), b.transitMinor.takeIf { it > 0 }?.let { stringResource(R.string.on_its_way, money(it)) }).joinToString(", ")) },
    trailing = { Text(money(value?.worth ?: b.cashMinor), style = MaterialTheme.typography.titleMedium.merge(Tabular)) })

@Composable
fun BrokerScreen(vm: LedgerViewModel, b: BrokerAccount, accounts: List<AccountBalance>, snack: SnackbarHostState, back: () -> Unit, onOpen: (ActivityRow) -> Unit, onSaved: (String) -> Unit) {
    val values by vm.brokerValues.collectAsStateWithLifecycle()
    val waiting by remember(b.id) { vm.inTransit(b.id) }.collectAsStateWithLifecycle(emptyList())
    val rows by remember(b.id) { vm.accountActivity(b.id) }.collectAsStateWithLifecycle(emptyList())
    var act by rememberSaveable { mutableStateOf<BrokerAct?>(null) }
    var arriving by remember { mutableStateOf<DebtRow?>(null) }
    val own = values.filter { it.accountId == b.id }; val latest = own.firstOrNull()
    SubScreen(b.name, back, snack) { inner ->
        LazyColumn(Modifier.padding(inner).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Text(stringResource(if (latest == null) R.string.broker_put_in else R.string.broker_worth), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(money(latest?.worth ?: b.cashMinor), style = MaterialTheme.typography.headlineMedium.merge(Tabular), fontWeight = FontWeight.SemiBold)
                if (latest != null) {
                    Text(stringResource(R.string.valued_on, shortDate(latest.epochDay)))
                    LabelledAmount(stringResource(R.string.broker_put_in), money(b.cashMinor))
                    val gain = latest.worth - b.cashMinor; LabelledAmount(stringResource(if (gain < 0) R.string.broker_loss else R.string.broker_gain), money(Math.abs(gain)))
                }
                Text(stringResource(R.string.broker_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(waiting, key = { "w" + it.entryId }) { w -> Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerLowest)) { Column(Modifier.padding(16.dp), Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.on_its_way, money(w.signedMinor)), fontWeight = FontWeight.SemiBold); Text(stringResource(R.string.sent_on, dayLabel(w.epochDay)))
                Button({ arriving = w }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.it_arrived)) } } } }
            if (b.targetMinor > 0) item { Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
                LabelledAmount(stringResource(R.string.sent_this_month), stringResource(R.string.budget_progress, money(maxOf(0, b.monthMinor)), money(b.targetMinor)))
                LinearProgressIndicator({ (b.monthMinor.toFloat() / b.targetMinor).coerceIn(0f, 1f) }, Modifier.fillMaxWidth().height(8.dp), color = MaterialTheme.colorScheme.secondary, drawStopIndicator = {}) } }
            item { FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { BrokerAct.entries.forEach { a -> if (a == BrokerAct.SEND) Button({ act = a }) { Text(stringResource(a.label)) } else OutlinedButton({ act = a }) { Text(stringResource(a.label)) } } } }
            if (own.isNotEmpty()) { item { SectionTitle(stringResource(R.string.past_values)) }
                items(own.take(12), key = { it.id }) { v -> Row(verticalAlignment = Alignment.CenterVertically) { Text(shortDate(v.epochDay), Modifier.weight(1f)); Text(money(v.worth), style = MaterialTheme.typography.bodyLarge.merge(Tabular)); TextButton({ vm.removeValue(v.id) }) { Text(stringResource(R.string.remove)) } } } }
            item { SectionTitle(stringResource(R.string.activity)) }
            if (rows.isEmpty()) item { Empty(stringResource(R.string.no_activity)) }
            items(rows, key = { it.id }) { EntryRow(it, onOpen, withinAccount = b.name) }
        }
    }
    act?.let { a -> BrokerDialog(vm, b, a, null, accounts, { act = null }) { act = null; it?.let(onSaved) } }
    arriving?.let { w -> BrokerDialog(vm, b, BrokerAct.SEND, w, accounts, { arriving = null }) { arriving = null; it?.let(onSaved) } }
}

/** One small form for everything that happens at a broker. With [arrived] it confirms a deposit instead of sending one. */
@Composable
private fun BrokerDialog(vm: LedgerViewModel, b: BrokerAccount, act: BrokerAct, arrived: DebtRow?, accounts: List<AccountBalance>, close: () -> Unit, done: (String?) -> Unit) {
    var amount by rememberSaveable { mutableStateOf((arrived?.signedMinor ?: b.targetMinor.takeIf { act == BrokerAct.TARGET && it > 0 })?.let(Money::toInput).orEmpty()) }
    var cash by rememberSaveable { mutableStateOf("") }
    var includes by rememberSaveable { mutableStateOf(true) }
    var account by rememberSaveable { mutableStateOf<String?>(accounts.filter { it.kind.isLiquid }.singleOrNull()?.id) }
    var day by rememberSaveable { mutableLongStateOf(LocalDate.now().toEpochDay()) }
    var saving by remember { mutableStateOf(false) }; var error by remember { mutableStateOf<Int?>(null) }
    val key = rememberSaveable { UUID.randomUUID().toString() }
    val minor = (Money.parse(amount) as? Money.ParseResult.Ok)?.minor; val waiting = if (includes || cash.isBlank()) 0L else (Money.parse(cash) as? Money.ParseResult.Ok)?.minor
    val needs = arrived == null && (act == BrokerAct.SEND || act == BrokerAct.TAKE)
    val fine = minor != null && (!needs || account != null) && (act != BrokerAct.VALUE || waiting != null) && (arrived == null || minor <= arrived.signedMinor)
    val number = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    AlertDialog(close, { TextButton({ saving = true; error = null
        val end: (CommandResult) -> Unit = { r -> saving = false; if (r is CommandResult.Success) done(r.entryId) else error = failure(r) }
        val date = LocalDate.ofEpochDay(day)
        when { arrived != null -> vm.brokerArrived(b.id, arrived.eventId, minor!!, date, key, end); act == BrokerAct.VALUE -> { vm.setValue(b.id, day, minor!!, waiting!!, includes); done(null) }; act == BrokerAct.TARGET -> { vm.setTarget(b.id, minor!!); done(null) }
            else -> vm.brokerMove(b.id, act, account, minor!!, date, key, end) } }, enabled = fine && !saving) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(close) { Text(stringResource(R.string.cancel)) } }, title = { Text(stringResource(if (arrived != null) R.string.it_arrived else act.label)) }, text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                if (arrived == null && act == BrokerAct.SEND) Text(stringResource(R.string.broker_send_help)); if (act == BrokerAct.VALUE) Text(stringResource(R.string.broker_value_help))
                OutlinedTextField(amount, { amount = it.take(24) }, Modifier.fillMaxWidth(), label = { Text(stringResource(if (arrived != null) R.string.amount_arrived else R.string.amount)) }, prefix = { Text("Rs. ") }, singleLine = true, isError = amount.isNotBlank() && minor == null, supportingText = if (amount.isNotBlank() && minor == null) ({ Text(amountProblem(amount).orEmpty()) }) else null, keyboardOptions = number)
                if (arrived != null && minor != null && minor < arrived.signedMinor) Text(stringResource(R.string.arrived_less, money(arrived.signedMinor - minor)))
                if (needs) Picker(stringResource(if (act == BrokerAct.SEND) R.string.from_account else R.string.to_account), accounts.filter { it.kind.isLiquid }, accounts.find { it.id == account }, { it.name }, false) { account = it.id }
                if (act == BrokerAct.VALUE) { Row(Modifier.fillMaxWidth().clickableRow { includes = !includes }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) { Checkbox(includes, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.value_includes_cash)) }
                    if (!includes) OutlinedTextField(cash, { cash = it.take(24) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.cash_at_broker)) }, prefix = { Text("Rs. ") }, singleLine = true, isError = waiting == null, keyboardOptions = number) }
                if (act != BrokerAct.TARGET) DateButton(stringResource(R.string.date_value, shortDate(day)), day, LocalDate.now().toEpochDay()) { day = it }
                error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            }
        })
}

/** What is free to invest, with every line that was taken off. The app never moves money or places an order. */
@Composable
fun InvestDialog(p: PlanView, close: () -> Unit) {
    val i = remember(p) { InvestPlanner.plan(p.inputs, p.payables) }
    AlertDialog(close, { TextButton(close) { Text(stringResource(R.string.close)) } }, title = { Text(stringResource(R.string.free_to_invest)) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
            LabelledAmount(stringResource(R.string.recorded_balance), money(i.cash))
            listOf(R.string.invest_aside to i.setAside, R.string.plan_cards to i.cards, R.string.invest_people to i.people, R.string.plan_bills to i.bills, R.string.invest_spending to i.spending, R.string.plan_extra to i.reserve).forEach { (l, v) -> if (v > 0) LabelledAmount(stringResource(l), "− " + money(v)) }
            HorizontalDivider()
            LabelledAmount(stringResource(R.string.free_to_invest), money(i.free), MaterialTheme.typography.titleMedium)
            if (i.short > 0) Text(stringResource(R.string.shortfall, money(i.short)), color = MaterialTheme.colorScheme.error)
            Text(stringResource(R.string.invest_note), style = MaterialTheme.typography.bodySmall)
        }
    })
}
