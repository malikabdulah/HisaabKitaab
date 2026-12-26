package com.example.hisaabkitaab.feature

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.core.money.Money
import com.example.hisaabkitaab.core.money.formatPkr
import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.data.repository.CommandResult
import com.example.hisaabkitaab.domain.people.*
import java.time.LocalDate
import java.util.UUID

/** The loans behind one person's total. [mine] are owed to the user. */
fun loansOf(rows: List<DebtRow>, mine: Boolean, terms: List<DebtTermsEntity>, payments: List<DebtPaymentEntity>): List<Loan> =
    Loans.split(rows.filter { it.mine == mine }.map { LoanEvent(it.eventId, LocalDate.ofEpochDay(it.epochDay), it.title, it.signedMinor) }, payments.associate { it.paymentEventId to it.debtEventId },
        terms.associate { it.eventId to LoanTerms(it.dueDay?.let(LocalDate::ofEpochDay), it.installmentMinor, it.everyMonths) })

@Composable
fun LoanCard(vm: LedgerViewModel, person: PersonBalance, l: Loan, mine: Boolean, onSettle: () -> Unit, onSaved: (String) -> Unit) {
    val context = LocalContext.current; val res = LocalResources.current
    var terms by rememberSaveable { mutableStateOf(false) }; var forgiving by rememberSaveable { mutableStateOf(false) }
    val late = l.overdue(LocalDate.now())
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerLowest)) {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(6.dp)) {
            Text(l.title.ifBlank { stringResource(if (mine) R.string.lent else R.string.borrowed) } + ", " + dayLabel(l.day.toEpochDay()), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(if (l.left == l.amount) money(l.left) else stringResource(R.string.left_of, money(l.left), money(l.amount)), style = MaterialTheme.typography.titleMedium.merge(Tabular), fontWeight = FontWeight.SemiBold)
            l.nextDue?.let { Text(stringResource(if (late) R.string.loan_overdue else R.string.loan_due, money(l.nextAmount ?: l.left), shortDate(it.toEpochDay())), color = if (late) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                FilledTonalButton(onSettle) { Text(stringResource(if (mine) R.string.got_back else R.string.paid_back)) }
                TextButton({ terms = true }) { Text(stringResource(R.string.loan_terms)) }
                // Opens the share sheet with the words filled in. The user picks who gets it, and can change or drop it.
                if (mine) TextButton({ val text = res.getString(R.string.reminder_text, person.name, formatPkr(l.nextAmount ?: l.left)) + (l.nextDue?.let { " " + res.getString(R.string.reminder_due, shortDate(it.toEpochDay())) } ?: "")
                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null)) }) { Text(stringResource(R.string.remind)) }
                TextButton({ forgiving = true }) { Text(stringResource(R.string.write_off)) }
            }
        }
    }
    if (terms) TermsDialog(vm, l) { terms = false }
    if (forgiving) {
        var saving by remember { mutableStateOf(false) }; var error by remember { mutableStateOf<Int?>(null) }; val key = rememberSaveable { UUID.randomUUID().toString() }
        AlertDialog({ forgiving = false }, { TextButton({ saving = true; vm.writeOff(person, mine, l, key) { r -> saving = false; if (r is CommandResult.Success) { forgiving = false; onSaved(r.entryId) } else error = failure(r) } }, enabled = !saving) { Text(stringResource(R.string.write_off)) } },
            dismissButton = { TextButton({ forgiving = false }) { Text(stringResource(R.string.cancel)) } }, title = { Text(stringResource(R.string.write_off_title, money(l.left))) },
            text = { Column { Text(stringResource(if (mine) R.string.write_off_mine else R.string.write_off_theirs)); error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) } } })
    }
}

@Composable
private fun TermsDialog(vm: LedgerViewModel, l: Loan, close: () -> Unit) {
    var due by rememberSaveable { mutableStateOf(l.terms.due?.toEpochDay()) }
    var part by rememberSaveable { mutableStateOf(l.terms.installment?.let(Money::toInput).orEmpty()) }
    var every by rememberSaveable { mutableIntStateOf(l.terms.everyMonths) }
    val minor = if (part.isBlank()) null else (Money.parse(part) as? Money.ParseResult.Ok)?.minor
    val bad = part.isNotBlank() && (minor == null || minor > l.amount)
    AlertDialog(close, { TextButton({ vm.setTerms(l.id, due, minor, every); close() }, enabled = !bad && (minor == null || due != null)) { Text(stringResource(R.string.save)) } },
        dismissButton = { if (l.terms.due != null) TextButton({ vm.setTerms(l.id, null, null, 1); close() }) { Text(stringResource(R.string.clear)) }; TextButton(close) { Text(stringResource(R.string.cancel)) } }, title = { Text(stringResource(R.string.loan_terms)) }, text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                DateButton(due?.let { stringResource(R.string.first_due, shortDate(it)) } ?: stringResource(R.string.choose_due), due, LocalDate.now().plusYears(10).toEpochDay()) { due = it }
                OutlinedTextField(part, { part = it.take(24) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.installment)) }, prefix = { Text("Rs. ") }, singleLine = true, isError = bad, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                if (part.isNotBlank()) Picker(stringResource(R.string.installment_every), (1..12).toList(), every, { pluralStringResource(R.plurals.months_n, it, it) }, false) { every = it }
            }
        })
}

/** Shares what one person owes and how it came about. Written by the user's own app and sent only by the user. */
fun shareStatement(context: android.content.Context, name: String, rows: List<DebtRow>, p: PersonBalance) {
    val res = context.resources
    val lines = rows.map { r -> val up = r.signedMinor > 0; val what = res.getString(when { r.type == com.example.hisaabkitaab.domain.ledger.EntryType.WRITE_OFF -> R.string.wrote_off; r.mine -> if (up) R.string.lent else R.string.got_back; else -> if (up) R.string.borrowed else R.string.paid_back })
        "${shortDate(r.epochDay)}  $what${if (r.title.isBlank()) "" else ", " + r.title}  ${formatPkr(Math.abs(r.signedMinor))}" }
    val end = listOfNotNull(p.owesMe.takeIf { it > 0 }?.let { res.getString(R.string.owes_you, formatPkr(it)) }, p.iOwe.takeIf { it > 0 }?.let { res.getString(R.string.you_owe, formatPkr(it)) }).ifEmpty { listOf(res.getString(R.string.settled)) }
    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, (listOf(res.getString(R.string.statement_with, name), "") + lines + "" + end).joinToString("\n")), null))
}
