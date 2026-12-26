package com.example.hisaabkitaab.feature

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.data.importexport.*
import com.example.hisaabkitaab.data.local.AccountBalance
import com.example.hisaabkitaab.domain.ledger.AccountKind

/** What a statement would change. Worked out before anything is written, and again by the ledger when it is. */
data class StatementCheck(val matched: Map<String, String>, val imported: Set<String>, val recordedAtEnd: Long)

@Composable
fun StatementForm(vm: DataViewModel, file: StatementFile, accounts: List<AccountBalance>, busy: Boolean) {
    var account by remember(file) { mutableStateOf<String?>(if (accounts.isEmpty()) "" else null) }
    var name by remember(file) { mutableStateOf("") }
    var columns by remember(file) { mutableStateOf(file.columns) }
    var editing by remember(file) { mutableStateOf(false) }
    val styles = remember(file, columns.date) { ImportPlanner.dateStyles(file.rows.filter { it.getOrNull(columns.date)?.any(Char::isDigit) == true }, columns.date) }
    var style by remember(file, columns.date) { mutableStateOf(styles.singleOrNull()) }
    var balanceOnly by remember(file) { mutableStateOf(false) }
    var match by remember(file) { mutableStateOf(true) }
    val chosen = accounts.find { it.id == account }
    val card = chosen?.kind == AccountKind.CREDIT_CARD
    val plan = remember(file, columns, style, account) { style?.let { StatementPlanner.plan(file, columns, it, account.orEmpty(), card) } }
    val check by produceState<StatementCheck?>(null, plan, account) { value = null; value = plan?.takeIf { it.rows.isNotEmpty() }?.let { vm.checkStatement(it, account?.takeIf { a -> a.isNotEmpty() }) } }
    Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp)) {
        val new = stringResource(R.string.a_new_account)
        Picker(stringResource(R.string.statement_account), accounts.map { it.id } + "", account, { id -> accounts.find { it.id == id }?.name ?: new }, false) { account = it }
        val taken = accounts.any { it.name.equals(name.trim(), true) }
        if (account == "") OutlinedTextField(name, { name = it.take(60) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.account_name)) }, singleLine = true, isError = taken, supportingText = if (taken) ({ Text(stringResource(R.string.name_taken)) }) else null)
        TextButton({ editing = !editing }) { Text(stringResource(if (editing) R.string.hide_columns else R.string.choose_columns)) }
        if (editing) {
            val none = stringResource(R.string.not_used); val all = file.header.indices.toList(); val label: @Composable (Int?) -> String = { i -> if (i == null) none else file.header[i].ifBlank { "${i + 1}" } }
            @Composable fun pick(title: Int, value: Int?, set: (Int?) -> StatementColumns) = Picker(stringResource(title), listOf<Int?>(null) + all, value, label, false) { columns = set(it) }
            Picker(stringResource(R.string.date), all, columns.date, { label(it) }, false) { columns = columns.copy(date = it) }
            pick(R.string.column_title, columns.title) { columns.copy(title = it) }; pick(R.string.column_out, columns.debit) { columns.copy(debit = it) }; pick(R.string.column_in, columns.credit) { columns.copy(credit = it) }
            pick(R.string.column_signed, columns.amount) { columns.copy(amount = it) }; pick(R.string.column_side, columns.type) { columns.copy(type = it) }; pick(R.string.column_balance, columns.balance) { columns.copy(balance = it) }
        }
        if (styles.isEmpty()) Text(stringResource(R.string.date_none), color = MaterialTheme.colorScheme.error)
        if (styles.size > 1) { Text(stringResource(R.string.date_ambiguous, file.rows.firstNotNullOf { r -> r.getOrNull(columns.date)?.takeIf { it.any(Char::isDigit) } }))
            Picker(stringResource(R.string.date_format), styles, style, { stringResource(when (it) { DateStyle.ISO -> R.string.style_iso; DateStyle.LONG -> R.string.style_long; DateStyle.DAY_FIRST -> R.string.style_day; DateStyle.MONTH_FIRST -> R.string.style_month }) }, false) { style = it } }
        val p = plan ?: return@Column
        if (p.rows.isEmpty()) { Text(stringResource(R.string.statement_empty)); return@Column }
        val shown = { v: Long -> if (card) -v else v }
        Text(stringResource(R.string.statement_range, p.rows.size, shortDate(p.rows.minOf { it.date }.toEpochDay()), shortDate(p.rows.maxOf { it.date }.toEpochDay())), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        p.opening?.let { LabelledAmount(stringResource(R.string.statement_opening), money(shown(it))) }; p.closing?.let { LabelledAmount(stringResource(R.string.statement_closing), money(shown(it))) }
        when (p.checked) { true -> Text(stringResource(R.string.statement_adds_up), color = MaterialTheme.colorScheme.secondary); false -> Text(stringResource(R.string.statement_gap), color = MaterialTheme.colorScheme.error); null -> Text(stringResource(R.string.statement_no_balance)) }
        if (p.problems.isNotEmpty()) Text(stringResource(R.string.import_invalid, p.problems.size, p.problems.take(10).joinToString { it.first.toString() } + if (p.problems.size > 10) "…" else ""), color = MaterialTheme.colorScheme.error)
        val c = check
        if (account == null || c == null) return@Column
        // A payment into a card, or a refund, needs the user to say which it is, so it is left for them to record.
        val fresh = p.rows.filter { it.stableKey !in c.matched && it.stableKey !in c.imported }
        val held = if (card) fresh.filter { it.signedMinor > 0 } else emptyList(); val adding = fresh - held.toSet()
        if (p.closing != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!balanceOnly, { balanceOnly = false }, { Text(stringResource(R.string.statement_all)) }); FilterChip(balanceOnly, { balanceOnly = true }, { Text(stringResource(R.string.statement_balance_only)) }) }
        val done = c.imported.size + c.matched.size
        if (!balanceOnly) {
            Text(pluralStringResource(R.plurals.statement_new, adding.size, adding.size), fontWeight = FontWeight.Medium)
            if (done > 0) Text(pluralStringResource(R.plurals.statement_known, done, done))
            if (held.isNotEmpty()) Text(pluralStringResource(R.plurals.statement_held, held.size, held.size))
            adding.take(5).forEach { Text("${shortDate(it.date.toEpochDay())}  ${it.title}  ${if (it.signedMinor < 0) "−" else "+"}${money(Math.abs(it.signedMinor))}", style = MaterialTheme.typography.bodyMedium) }
        }
        val difference = p.closing?.let { it - c.recordedAtEnd - if (balanceOnly) 0 else adding.sumOf { r -> r.signedMinor } }
        if (difference != null && difference != 0L) {
            Row(Modifier.fillMaxWidth().clickableRow { match = !match }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) { Checkbox(match || balanceOnly, null, enabled = !balanceOnly); Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.statement_adjust, money(Math.abs(difference)), stringResource(if (difference > 0) R.string.more_word else R.string.less_word))) }
            Text(stringResource(R.string.statement_adjust_help), style = MaterialTheme.typography.bodySmall)
        } else if (difference == 0L) Text(stringResource(R.string.balances_match), color = MaterialTheme.colorScheme.secondary)
        Button({ vm.importStatement(p, if (balanceOnly) emptyList() else adding, account!!, name, difference?.takeIf { it != 0L && (match || balanceOnly) }) }, Modifier.fillMaxWidth().heightIn(min = 48.dp),
            enabled = !busy && (account != "" || name.isNotBlank() && !taken) && (balanceOnly || adding.isNotEmpty() || difference != null)) { Text(stringResource(if (balanceOnly) R.string.set_balance else R.string.import_now)) }
        TextButton({ vm.asList() }) { Text(stringResource(R.string.statement_as_list)) }
    }
}
