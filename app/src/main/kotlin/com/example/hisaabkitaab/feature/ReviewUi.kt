package com.example.hisaabkitaab.feature

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.Icons
import com.example.hisaabkitaab.core.ui.*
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
import com.example.hisaabkitaab.data.local.CaptureDraftEntity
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
}

@Composable
fun ReviewScreen(drafts: List<CaptureDraftEntity>, rules: List<RuleEntity>, categories: List<CategoryEntity>, people: List<PersonBalance>, onSettle: (CaptureDraftEntity, PersonBalance) -> Unit, due: List<DueItem>, onDue: (CaptureDraftEntity, DueItem) -> Unit, onReview: (CaptureDraftEntity) -> Unit, onIgnore: (CaptureDraftEntity) -> Unit, onPaste: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = PageSide, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { val c = LocalIsland.current; PageIsland(if (drafts.isEmpty()) c.land else c.coral) { BigFigure(if (drafts.isEmpty()) stringResource(R.string.all_clear) else pluralStringResource(R.plurals.to_review, drafts.size, drafts.size)); Text(stringResource(if (drafts.isEmpty()) R.string.review_empty else R.string.review_lead), style = MaterialTheme.typography.bodyLarge) } }
        items(drafts, key = { it.id }) { d ->
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerLowest), shape = MaterialTheme.shapes.large) {
                Column(Modifier.padding(18.dp), Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(when (d.direction) { Direction.DEBIT -> R.string.debit_detected; Direction.CREDIT -> R.string.credit_detected; null -> R.string.movement_detected }), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(d.amountMinor?.let { money(it) } ?: stringResource(R.string.amount_unknown), style = MaterialTheme.typography.headlineMedium.merge(Tabular), fontWeight = FontWeight.Bold)
                    Text(listOfNotNull(d.merchant, d.accountHint?.let { "••$it" }, Instant.ofEpochMilli(d.receivedAt).atZone(ZoneId.systemDefault())
                        .format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT))).joinToString(" · "), style = MaterialTheme.typography.bodyMedium)
                    d.feeMinor?.let { Text(stringResource(R.string.fee_noted, money(it)), style = MaterialTheme.typography.bodyMedium) }
                    if (d.direction == Direction.CREDIT) Text(stringResource(R.string.credit_question), style = MaterialTheme.typography.bodyMedium)
                    d.reasons.split(',').mapNotNull { n -> ReviewReason.entries.find { it.name == n } }.mapNotNull(::reasonText).forEach { Text(stringResource(it), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
                    if (d.direction != null) {
                        val s = remember(rules, d) { RuleEngine.suggest(rules, RuleInput(d.merchant, d.direction == Direction.CREDIT, d.amountMinor, d.accountHint, d.source)) }
                        categories.find { it.id == s[RuleField.CATEGORY] }?.let { Text(stringResource(R.string.category_suggested, it.name), style = MaterialTheme.typography.bodyMedium) }
                        WhySuggested(s, setOf(RuleField.CATEGORY, RuleField.ACCOUNT))
                    }
                    // An equal amount is only a hint; the user still confirms who it was.
                    people.filter { d.amountMinor != null && (if (d.direction == Direction.CREDIT) it.owesMe else if (d.direction == Direction.DEBIT) it.iOwe else 0L) == d.amountMinor }.take(2).forEach { p ->
                        FilledTonalButton({ onSettle(d, p) }) { Text(stringResource(if (d.direction == Direction.CREDIT) R.string.maybe_from else R.string.maybe_to, p.name)) }
                    }
                    due.filter { x -> x.item.amountMinor == d.amountMinor && Math.abs(x.dueDay - d.epochDay) <= 10 && d.direction == (if (x.item.income) Direction.CREDIT else Direction.DEBIT) }.take(2).forEach { x ->
                        FilledTonalButton({ onDue(d, x) }) { Text(stringResource(R.string.maybe_due, x.item.title)) }
                    }
                    Row(Modifier.padding(top = 6.dp), Arrangement.spacedBy(10.dp)) {
                        MainButton(stringResource(R.string.review), Modifier.weight(1f)) { onReview(d) }
                        Box(Modifier.weight(1f)) { ActionGrid(listOf(Act(stringResource(R.string.ignore)) { onIgnore(d) })) }
                    }
                }
            }
        }
        item { val c = LocalIsland.current; StoneRow({ Stone(c.yellow, Icons.Outlined.ContentPaste, 46.dp, c.ink) }, stringResource(R.string.paste_alert), null, onPaste) }
    }
}

@Composable
fun PasteDialog(initial: String, close: () -> Unit, submit: (String) -> Unit) {
    var text by remember { mutableStateOf(initial.take(1000)) }
    AlertDialog(close, { TextButton({ submit(text) }, enabled = text.isNotBlank()) { Text(stringResource(R.string.read_alert)) } },
        dismissButton = { TextButton(close) { Text(stringResource(R.string.cancel)) } }, title = { Text(stringResource(R.string.paste_alert)) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { Text(stringResource(R.string.paste_help)); OutlinedTextField(text, { text = it.take(1000) }, Modifier.fillMaxWidth(), minLines = 3, maxLines = 8) } })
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
