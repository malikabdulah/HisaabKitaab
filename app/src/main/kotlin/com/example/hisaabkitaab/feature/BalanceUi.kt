package com.example.hisaabkitaab.feature

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.data.repository.CommandResult
import com.example.hisaabkitaab.domain.capture.BalanceType
import com.example.hisaabkitaab.domain.ledger.AccountKind
import java.util.UUID

internal fun balanceName(t: BalanceType?) = when (t) {
    BalanceType.LEDGER -> R.string.balance_ledger; BalanceType.CURRENT -> R.string.balance_current; BalanceType.AVAILABLE -> R.string.balance_available
    BalanceType.OUTSTANDING -> R.string.balance_outstanding; BalanceType.AVAILABLE_CREDIT -> R.string.balance_credit; else -> R.string.balance_unknown }

/** The figure as the ledger holds it: what is owed on a card is below zero. */
private fun ReportedBalance.signed(kind: AccountKind) = draft.balanceMinor!!.let { if (kind == AccountKind.CREDIT_CARD) -it else it }
/** A card alert is about a debt and a bank alert is not, so each is only offered accounts it can describe. */
private fun ReportedBalance.fits(kind: AccountKind) = kind.isUserAccount && (draft.balanceType == BalanceType.OUTSTANDING) == (kind == AccountKind.CREDIT_CARD)

@Composable
internal fun ReportedCard(vm: LedgerViewModel, r: ReportedBalance, accounts: List<AccountBalance>, onOpen: (ReportedBalance) -> Unit) {
    val account = accounts.find { it.id == r.accountId && r.fits(it.kind) }
    val recorded by produceState<BalanceAt?>(null, r, accounts) { value = account?.let { vm.recordedAt(it.id, r.draft) } }
    val difference = recorded?.let { r.signed(account!!.kind) - it.minor }
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerLowest)) {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(6.dp)) {
            Text(account?.name ?: r.draft.accountHint?.let { stringResource(R.string.account_ending, it) } ?: stringResource(R.string.unknown_account), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(balanceName(r.draft.balanceType), money(r.draft.balanceMinor!!)), style = MaterialTheme.typography.titleMedium.merge(Tabular), fontWeight = FontWeight.SemiBold)
            Text(alertTime(r.draft) + ", " + stringResource(channelName(r.draft.channel)), style = MaterialTheme.typography.bodyMedium)
            if (difference == 0L) Text(stringResource(R.string.balances_match), color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.bodyMedium)
            else if (difference != null) Text(stringResource(R.string.differs_by, money(Math.abs(difference))), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ onOpen(r) }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(if (account == null) R.string.use_balance else R.string.check_balance)) }
                TextButton({ vm.setBalanceAside(r.draft) }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.ignore)) }
            }
        }
    }
}

/** Compares a reported balance with the records at that moment, or starts an account from it. Says what confirming will do before it does it. */
@Composable
fun ReportedBalanceDialog(vm: LedgerViewModel, r: ReportedBalance, accounts: List<AccountBalance>, drafts: List<CaptureDraftEntity>, onRecord: (CaptureDraftEntity, String) -> Unit, close: () -> Unit) {
    val d = r.draft
    val usable = accounts.filter { !it.archived && r.fits(it.kind) }
    // An ending alone is only a suggestion, so the account is chosen for the user only when a payment of theirs tied it to this source.
    var chosen by rememberSaveable { mutableStateOf(r.accountId?.takeIf { id -> usable.any { it.id == id } }) }
    var fresh by rememberSaveable { mutableStateOf(usable.isEmpty()) }
    var name by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf(if (d.balanceType == BalanceType.OUTSTANDING) AccountKind.CREDIT_CARD else AccountKind.BANK) }
    var covered by rememberSaveable { mutableStateOf(true) }
    var adjust by rememberSaveable { mutableStateOf(false) }
    var reason by rememberSaveable { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    val key = rememberSaveable { "reconcile:" + UUID.randomUUID() }
    val account = usable.find { it.id == chosen }.takeIf { !fresh }
    val recorded by produceState<BalanceAt?>(null, account, accounts) { value = account?.let { vm.recordedAt(it.id, d) } }
    val newer by produceState<Long?>(null, account) { value = account?.let { vm.lastCheck(it.id)?.epochDay?.takeIf { e -> e > d.epochDay } } }
    val unposted = d.status == DraftStatus.PENDING && d.effectMinor != null
    val difference = recorded?.let { x -> r.signed(account!!.kind) - x.minor - (if (unposted) d.effectMinor!! else 0) }
    val others by produceState(emptyList<SameEntry>(), account, difference) { value = if (account != null && difference != null && difference != 0L) vm.couldExplain(account.id, -difference, d.epochDay) else emptyList() }
    val also by produceState(0) { value = vm.alsoCovered(d) }
    val waiting = drafts.filter { it.id != d.id && it.effectMinor != null && it.effectMinor == difference && it.source == d.source && it.accountHint == d.accountHint }
    val taken = accounts.any { it.name.equals(name.trim(), true) }
    // Working back to what was there before needs a figure the bank stands behind and an amount that is not in doubt.
    val canInfer = unposted && d.balanceType?.isBooked == true
    val ready = !saving && if (fresh) name.isNotBlank() && !taken else account != null && !unposted && newer == null && difference != null && (difference == 0L || adjust && reason.isNotBlank())
    AlertDialog(close, {
        TextButton({
            saving = true; error = null
            val done: (CommandResult) -> Unit = { x -> saving = false; if (x is CommandResult.Success) { close(); if (fresh && !covered) onRecord(d, x.entryId) } else error = if (x is CommandResult.Dependent) R.string.newer_check else failure(x) }
            if (fresh) vm.openFromBalance(name, kind, d, covered || !canInfer, done) else vm.checkReported(account!!.id, d, r.signed(account.kind), reason.trim().takeIf { adjust && difference != 0L }, key, done)
        }, enabled = ready) { Text(stringResource(if (fresh) R.string.add_account else R.string.mark_checked)) }
    }, dismissButton = { TextButton(close) { Text(stringResource(R.string.cancel)) } }, title = { Text(stringResource(if (fresh) R.string.start_from_balance else R.string.check_balance)) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
            Text(stringResource(balanceName(d.balanceType), money(d.balanceMinor!!)), style = MaterialTheme.typography.titleMedium.merge(Tabular), fontWeight = FontWeight.SemiBold)
            Text(alertTime(d) + ", " + stringResource(channelName(d.channel)), style = MaterialTheme.typography.bodyMedium)
            if (d.balanceType == BalanceType.AVAILABLE) Text(stringResource(R.string.available_note), style = MaterialTheme.typography.bodyMedium)
            if (d.balanceType == BalanceType.UNKNOWN) Text(stringResource(R.string.unknown_balance_note), style = MaterialTheme.typography.bodyMedium)
            if (usable.isNotEmpty()) {
                val new = stringResource(R.string.a_new_account)
                Picker(stringResource(R.string.account), usable.map { it.id } + "", if (fresh) "" else chosen, { id -> usable.find { it.id == id }?.name ?: new }, false) { fresh = it.isEmpty(); chosen = it.takeIf { x -> x.isNotEmpty() }; adjust = false }
            }
            if (fresh) {
                OutlinedTextField(name, { name = it.take(60) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.account_name)) }, singleLine = true, isError = taken, supportingText = if (taken) ({ Text(stringResource(R.string.name_taken)) }) else null)
                if (d.balanceType != BalanceType.OUTSTANDING) Picker(stringResource(R.string.account_type), listOf(AccountKind.BANK, AccountKind.DIGITAL_WALLET), kind, { kindLabel(it) }, false) { kind = it }
                val signed = d.balanceMinor.let { if (kind == AccountKind.CREDIT_CARD) -it else it }
                if (canInfer) {
                    val before = signed - d.effectMinor!!
                    @Composable fun way(on: Boolean, text: String, pick: () -> Unit) = Row(Modifier.fillMaxWidth().selectable(on, role = Role.RadioButton, onClick = pick).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) { RadioButton(on, null); Spacer(Modifier.width(8.dp)); Text(text) }
                    way(covered, stringResource(R.string.start_covered, money(Math.abs(signed)))) { covered = true }
                    way(!covered, stringResource(R.string.start_before, money(Math.abs(before)), money(d.amountMinor!!))) { covered = false }
                } else Text(stringResource(R.string.start_covered, money(Math.abs(signed))))
                if ((covered || !canInfer) && also > 0) Text(pluralStringResource(R.plurals.alerts_covered, also, also), style = MaterialTheme.typography.bodyMedium)
            } else if (account != null) {
                val shown = { v: Long -> if (account.kind == AccountKind.CREDIT_CARD) -v else v }
                recorded?.let { x -> LabelledAmount(stringResource(R.string.your_records_then), money(shown(x.minor))); if (unposted) LabelledAmount(stringResource(R.string.this_payment), (if (d.effectMinor!! < 0) "−" else "+") + money(Math.abs(d.effectMinor!!)))
                    if (x.unsure) Text(stringResource(R.string.same_day_unsure), style = MaterialTheme.typography.bodyMedium) }
                if (newer != null) Text(stringResource(R.string.newer_check), color = MaterialTheme.colorScheme.error)
                else if (unposted) { Text(stringResource(R.string.record_first)); FilledTonalButton({ close(); onRecord(d, account.id) }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.review)) } }
                else if (difference == 0L) Text(stringResource(R.string.balances_match), color = MaterialTheme.colorScheme.secondary)
                else if (difference != null) {
                    Text(stringResource(if (shown(difference) > 0) R.string.actual_higher else R.string.actual_lower, money(Math.abs(difference))), color = MaterialTheme.colorScheme.error)
                    waiting.forEach { w -> Text(stringResource(R.string.explains_alert, w.merchant ?: alertTime(w)), fontWeight = FontWeight.Medium) }
                    others.forEach { o -> Text(stringResource(R.string.explains_entry, o.title.ifBlank { stringResource(R.string.activity) }, dayLabel(o.epochDay)), fontWeight = FontWeight.Medium) }
                    if (waiting.isEmpty() && others.isEmpty()) Text(stringResource(R.string.difference_help), style = MaterialTheme.typography.bodyMedium)
                    Row(Modifier.fillMaxWidth().clickableRow { adjust = !adjust }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) { Checkbox(adjust, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.adjust_note)) }
                    if (adjust) OutlinedTextField(reason, { reason = it.take(200) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.reason)) }, singleLine = true)
                }
            }
            error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
        }
    })
}
