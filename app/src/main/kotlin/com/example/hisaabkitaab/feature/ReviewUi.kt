package com.example.hisaabkitaab.feature

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.input.ImeAction
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.data.local.AccountBalance
import com.example.hisaabkitaab.data.local.CaptureDraftEntity
import com.example.hisaabkitaab.data.local.Channel
import com.example.hisaabkitaab.data.local.SameEntry
import com.example.hisaabkitaab.data.repository.DraftMatch
import com.example.hisaabkitaab.domain.capture.AlertKind
import androidx.compose.foundation.shape.RoundedCornerShape
import com.example.hisaabkitaab.data.local.CategoryEntity
import com.example.hisaabkitaab.data.local.DueItem
import com.example.hisaabkitaab.data.local.RuleEngine
import com.example.hisaabkitaab.data.local.RuleEntity
import com.example.hisaabkitaab.data.local.RuleField
import com.example.hisaabkitaab.data.local.RuleInput
import com.example.hisaabkitaab.data.local.PersonBalance
import com.example.hisaabkitaab.domain.capture.Direction
import com.example.hisaabkitaab.domain.capture.ReviewReason
import com.example.hisaabkitaab.domain.capture.SmsSender
import com.example.hisaabkitaab.platform.notifications.CaptureSettings
import com.example.hisaabkitaab.platform.notifications.SourceApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private fun reasonText(r: ReviewReason) = when (r) {
    ReviewReason.UNVERIFIED_FORMAT -> null
    ReviewReason.SEVERAL_AMOUNTS -> R.string.why_several; ReviewReason.UNREADABLE_AMOUNT -> R.string.why_unreadable
    ReviewReason.OTHER_CURRENCY -> R.string.why_currency; ReviewReason.UNCLEAR_DIRECTION -> R.string.why_direction
    ReviewReason.REFUND_OR_REVERSAL -> R.string.why_refund; ReviewReason.POSSIBLE_DUPLICATE -> R.string.why_duplicate
    ReviewReason.UNCLEAR_DATE -> R.string.why_date
}

/** What can be done with an alert. */
class ReviewActions(
    val review: (CaptureDraftEntity) -> Unit, val ignore: (CaptureDraftEntity) -> Unit, val settle: (CaptureDraftEntity, PersonBalance) -> Unit, val due: (CaptureDraftEntity, DueItem) -> Unit,
    val link: (CaptureDraftEntity, SameEntry) -> Unit, val merge: (CaptureDraftEntity, CaptureDraftEntity) -> Unit, val pair: (CaptureDraftEntity, CaptureDraftEntity) -> Unit, val refund: (CaptureDraftEntity) -> Unit,
    val cash: (CaptureDraftEntity) -> Unit, val balance: (ReportedBalance) -> Unit, val paste: () -> Unit,
)

@Composable
fun ReviewScreen(vm: LedgerViewModel, drafts: List<CaptureDraftEntity>, accounts: List<AccountBalance>, rules: List<RuleEntity>, categories: List<CategoryEntity>, people: List<PersonBalance>, due: List<DueItem>, act: ReviewActions) {
    val matches by vm.matches.collectAsStateWithLifecycle()
    val reported by vm.reported.collectAsStateWithLifecycle()
    val waiting = drafts.filter { it.kind != AlertKind.BALANCE }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (waiting.isEmpty() && reported.isEmpty()) item { Empty(stringResource(R.string.review_empty)) }
        items(waiting, key = { it.id }) { d -> AlertCard(d, matches[d.id] ?: DraftMatch(), accounts, rules, categories, people, due, act) }
        if (reported.isNotEmpty()) item { SectionTitle(stringResource(R.string.balances_reported)) }
        items(reported, key = { "b" + it.draft.id }) { r -> ReportedCard(vm, r, accounts, act.balance) }
        item { OutlinedButton(act.paste, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.paste_alert)) } }
        item { Text(stringResource(R.string.paste_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun AlertCard(d: CaptureDraftEntity, m: DraftMatch, accounts: List<AccountBalance>, rules: List<RuleEntity>, categories: List<CategoryEntity>, people: List<PersonBalance>, due: List<DueItem>, act: ReviewActions) {
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerLowest)) {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(6.dp)) {
            Text(stringResource(when (d.kind) { AlertKind.ATM -> R.string.alert_atm; AlertKind.SALARY -> R.string.alert_salary; AlertKind.REFUND -> R.string.alert_refund; AlertKind.FEE -> R.string.alert_fee; AlertKind.CARD_BILL -> R.string.alert_card_bill; AlertKind.BROKER -> R.string.alert_broker
                else -> when (d.direction) { Direction.DEBIT -> R.string.debit_detected; Direction.CREDIT -> R.string.credit_detected; null -> R.string.movement_detected } }), color = soft)
            Text(d.amountMinor?.let { (if (d.direction == Direction.DEBIT) "−" else if (d.direction == Direction.CREDIT) "+" else "") + money(it) } ?: stringResource(R.string.amount_unknown), style = MaterialTheme.typography.titleLarge.merge(Tabular), fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
            Text(listOfNotNull(d.merchant, alertTime(d), d.accountHint?.let { "••$it" }, stringResource(channelName(d.channel))).joinToString(", "), style = MaterialTheme.typography.bodyMedium)
            d.feeMinor?.let { Text(stringResource(R.string.fee_noted, money(it)), style = MaterialTheme.typography.bodyMedium) }
            d.balanceMinor?.let { b -> Text(stringResource(balanceName(d.balanceType), money(b)), style = MaterialTheme.typography.bodyMedium) }
            d.reasons.split(',').mapNotNull { n -> ReviewReason.entries.find { it.name == n } }.filter { it != ReviewReason.POSSIBLE_DUPLICATE || m.twin == null && m.entries.isEmpty() }.mapNotNull(::reasonText)
                .forEach { Text(stringResource(it), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
            val s = if (d.direction == null) null else remember(rules, d) { RuleEngine.suggest(rules, RuleInput(d.merchant, d.direction == Direction.CREDIT, d.amountMinor, d.accountHint, d.source)) }
            val account = accounts.find { it.id == (s?.get(RuleField.ACCOUNT) ?: m.usualAccount) }
            val category = categories.find { it.id == s?.get(RuleField.CATEGORY) }
            if (account != null || category != null) Text(stringResource(R.string.will_suggest, listOfNotNull(category?.name, account?.name).joinToString(", ")), style = MaterialTheme.typography.bodyMedium)
            if (s != null) WhySuggested(s, setOf(RuleField.CATEGORY, RuleField.ACCOUNT))

            // Each of these is only offered. An equal amount is a hint, and the user says whether it is the same payment.
            @Composable fun offer(text: String, onClick: () -> Unit) = FilledTonalButton(onClick, Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = RoundedCornerShape(12.dp), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) { Text(text, Modifier.weight(1f)) }
            m.twin?.let { t -> offer(stringResource(R.string.same_alert, stringResource(channelName(t.channel)), alertTime(t))) { act.merge(d, t) } }
            m.entries.take(2).forEach { e -> offer(stringResource(R.string.alert_recorded, e.title.ifBlank { e.accountName }, dayLabel(e.epochDay))) { act.link(d, e) } }
            m.pair?.let { p -> if (d.direction == Direction.DEBIT || m.twin == null) offer(stringResource(R.string.own_transfer, alertTime(p))) { if (d.direction == Direction.DEBIT) act.pair(d, p) else act.pair(p, d) } }
            if (d.kind == AlertKind.ATM && accounts.any { it.kind == com.example.hisaabkitaab.domain.ledger.AccountKind.CASH }) offer(stringResource(R.string.atm_to_cash)) { act.cash(d) }
            if (d.kind == AlertKind.REFUND && d.direction != Direction.DEBIT) offer(stringResource(R.string.find_purchase)) { act.refund(d) }
            people.filter { d.amountMinor != null && (if (d.direction == Direction.CREDIT) it.owesMe else if (d.direction == Direction.DEBIT) it.iOwe else 0L) == d.amountMinor }.take(2).forEach { p ->
                offer(stringResource(if (d.direction == Direction.CREDIT) R.string.maybe_from else R.string.maybe_to, p.name)) { act.settle(d, p) } }
            due.filter { x -> x.item.amountMinor == d.amountMinor && Math.abs(x.dueDay - d.epochDay) <= 10 && d.direction == (if (x.item.income) Direction.CREDIT else Direction.DEBIT) }.take(2).forEach { x ->
                offer(stringResource(R.string.maybe_due, x.item.title)) { act.due(d, x) } }
            if (d.direction == Direction.CREDIT && d.kind == AlertKind.PAYMENT) Text(stringResource(R.string.credit_question), style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ act.review(d) }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.review)) }
                TextButton({ act.ignore(d) }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.ignore)) }
            }
        }
    }
}

internal fun channelName(c: Channel) = when (c) { Channel.NOTIFICATION -> R.string.from_notification; Channel.SMS -> R.string.from_sms; Channel.SHARED -> R.string.from_shared }

/** The moment the message gives, else the day. A shared message says nothing about when it was sent. */
@Composable
internal fun alertTime(d: CaptureDraftEntity): String = d.occurredAt?.let { dayLabel(d.epochDay) + " " + Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)) } ?: dayLabel(d.epochDay)

/** Two alerts, one movement between the user's own accounts: neither income nor spending. */
@Composable
fun OwnTransferDialog(vm: LedgerViewModel, out: CaptureDraftEntity, into: CaptureDraftEntity, accounts: List<AccountBalance>, close: () -> Unit, saved: (String) -> Unit) {
    val m = vm.matches.collectAsStateWithLifecycle().value
    var from by rememberSaveable { mutableStateOf(m[out.id]?.usualAccount) }
    var to by rememberSaveable { mutableStateOf(m[into.id]?.usualAccount) }
    var error by remember { mutableStateOf<Int?>(null) }
    var saving by remember { mutableStateOf(false) }
    val fee = (out.amountMinor!! - into.amountMinor!!).takeIf { it > 0 } ?: out.feeMinor ?: 0
    AlertDialog(close, { TextButton({ saving = true; vm.confirmTransfer(out.id, into.id, from!!, to!!) { r -> saving = false; if (r is com.example.hisaabkitaab.data.repository.CommandResult.Success) saved(r.entryId) else error = failure(r) } }, enabled = !saving && from != null && to != null && from != to) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(close) { Text(stringResource(R.string.cancel)) } }, title = { Text(stringResource(R.string.own_transfer_title)) }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(money(into.amountMinor), style = MaterialTheme.typography.titleLarge.merge(Tabular))
                Text(stringResource(R.string.own_transfer_help)); if (fee > 0) Text(stringResource(R.string.fee_value, money(fee)))
                Picker(stringResource(R.string.from_account), accounts, accounts.find { it.id == from }, { it.name + (out.accountHint?.takeIf { _ -> it.id == from }?.let { h -> " ••$h" } ?: "") }, false) { from = it.id }
                Picker(stringResource(R.string.to_account), accounts.filter { it.id != from }, accounts.find { it.id == to }, { it.name }, false) { to = it.id }
                error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            }
        })
}

@Composable
fun PasteDialog(initial: String, close: () -> Unit, submit: (String) -> Unit) {
    var text by remember(initial) { mutableStateOf(initial.take(4000)) }
    AlertDialog(close, { TextButton({ submit(text) }, enabled = text.isNotBlank()) { Text(stringResource(R.string.read_alert)) } },
        dismissButton = { TextButton(close) { Text(stringResource(R.string.cancel)) } }, title = { Text(stringResource(R.string.paste_alert)) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { Text(stringResource(R.string.paste_help)); OutlinedTextField(text, { text = it.take(4000) }, Modifier.fillMaxWidth(), minLines = 3, maxLines = 8) } })
}

@Composable
fun CaptureSection(settings: CaptureSettings) {
    val context = LocalContext.current
    val enabled by settings.enabled.collectAsStateWithLifecycle()
    val packages by settings.packages.collectAsStateWithLifecycle()
    val senders by settings.senders.collectAsStateWithLifecycle()
    var access by remember { mutableStateOf(settings.hasAccess()) }
    var disclose by remember { mutableStateOf(false) }
    var choosing by remember { mutableStateOf(false) }
    var editingSenders by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) { access = settings.hasAccess(); onPauseOrDispose { } }
    val notify = rememberLauncherForActivityResult(RequestPermission()) { }
    fun openAccess() = context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    val status = when { !enabled -> R.string.capture_off; !access -> R.string.capture_no_access; packages.isEmpty() && senders.isEmpty() -> R.string.capture_no_apps; else -> R.string.capture_on }
    SettingRow(R.string.capture, status, trailing = { Switch(enabled, null) }) { if (enabled) settings.setEnabled(false) else disclose = true }
    if (enabled) {
        if (!access) SettingRow(R.string.capture_access, R.string.capture_access_help) { openAccess() }
        SettingRow(R.string.capture_apps, R.string.capture_apps_help) { choosing = true }
        SettingRow(R.string.capture_senders, R.string.capture_senders_help) { editingSenders = true }
        if (Build.VERSION.SDK_INT >= 33) SettingRow(R.string.capture_prompts, R.string.capture_prompts_help) { notify.launch(Manifest.permission.POST_NOTIFICATIONS) }
    }
    if (disclose) AlertDialog({ disclose = false }, { TextButton({ disclose = false; settings.setEnabled(true); if (!access) openAccess() }) { Text(stringResource(R.string.enable_settings)) } },
        dismissButton = { TextButton({ disclose = false }) { Text(stringResource(R.string.not_now)) } }, title = { Text(stringResource(R.string.capture)) }, text = { Text(stringResource(R.string.capture_disclosure)) })
    if (editingSenders) SendersDialog(senders.sortedBy { it.lowercase() }, settings::addSender, settings::removeSender) { editingSenders = false }
    if (choosing) {
        val apps by produceState<List<SourceApp>?>(null) { value = withContext(Dispatchers.IO) { settings.installedApps() } }
        AlertDialog({ choosing = false }, { TextButton({ choosing = false }) { Text(stringResource(R.string.close)) } }, title = { Text(stringResource(R.string.capture_apps)) }, text = {
            Column { Text(stringResource(R.string.capture_unverified), style = MaterialTheme.typography.bodySmall)
                LazyColumn(Modifier.heightIn(max = 360.dp)) { items(apps.orEmpty(), key = { it.packageName }) { a ->
                    ListItem({ Text(a.label) }, Modifier.clickableRow { settings.setPackage(a.packageName, a.packageName !in packages) }, trailingContent = { Checkbox(a.packageName in packages, null) }, colors = ListItemDefaults.colors(MaterialTheme.colorScheme.surfaceContainerHigh)) } } }
        })
    }
}

@Composable
private fun SendersDialog(senders: List<String>, add: (String) -> Boolean, remove: (String) -> Unit, close: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    val usable = SmsSender.normalize(name).isNotEmpty(); val known = SmsSender.matches(name, senders.toSet())
    val submit = { if (add(name)) name = "" }
    // Closing with a sender still typed would lose it unnoticed, so the button adds it first.
    AlertDialog({ if (!usable || known) close() }, { if (usable && !known) TextButton(submit) { Text(stringResource(R.string.add)) } else TextButton(close) { Text(stringResource(R.string.close)) } },
        dismissButton = { if (usable && !known) TextButton(close) { Text(stringResource(R.string.cancel)) } }, title = { Text(stringResource(R.string.capture_senders)) }, text = {
        // One list, so everything can be scrolled to when the keyboard leaves little room.
        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item("name") { OutlinedTextField(name, { name = it.take(SmsSender.MAX) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.capture_sender)) }, singleLine = true, isError = known,
                supportingText = if (known) { { Text(stringResource(R.string.capture_sender_known)) } } else null, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { submit() })) }
            items(senders, key = { "s$it" }) { s ->
                ListItem({ Text(s) }, trailingContent = { TextButton({ remove(s) }) { Text(stringResource(R.string.remove)) } }, colors = ListItemDefaults.colors(MaterialTheme.colorScheme.surfaceContainerHigh)) }
            item("explain") { Text(stringResource(R.string.capture_senders_explain), style = MaterialTheme.typography.bodySmall) }
        }
    })
}
