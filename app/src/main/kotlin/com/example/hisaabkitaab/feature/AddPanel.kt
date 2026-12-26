package com.example.hisaabkitaab.feature

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.core.ui.LocalIsland
import com.example.hisaabkitaab.data.local.AccountBalance
import com.example.hisaabkitaab.data.local.CategoryEntity
import com.example.hisaabkitaab.data.repository.AddType
import java.time.LocalDate

/** What the number keys do to an amount. It only builds text; [com.example.hisaabkitaab.core.money.Money] still decides what is valid. */
object AmountKeys {
    const val DELETE = '<'
    fun press(text: String, key: Char): String = when {
        key == DELETE -> text.dropLast(1)
        key == '.' -> if ('.' in text) text else text.ifEmpty { "0" } + "."
        key !in '0'..'9' -> text
        text == "0" -> "$key"
        '.' in text && text.substringAfter('.').length >= 2 -> text
        '.' !in text && text.length >= 12 -> text
        else -> text + key
    }
    /** With commas, for reading. */
    fun shown(text: String): String { val whole = text.substringBefore('.'); if (whole.isEmpty() || whole.any { it !in '0'..'9' }) return text
        return whole.reversed().chunked(3).joinToString(",").reversed() + text.drop(whole.length) }
}

/** The compact panel needs room for its keys. On a sideways phone the full form is easier. */
@Composable fun panelFits() = LocalConfiguration.current.screenHeightDp >= 560

private val Soft = Color.White.copy(alpha = .55f)
/** Dark enough for every island colour, in both themes. */
private val Wrong = Color(0xFF8A1410)

@Composable private fun PanelChip(text: String, selected: Boolean?, back: Color = Soft, icon: ImageVector? = null, opens: Boolean = false, onClick: () -> Unit) {
    val ink = LocalIsland.current.ink; val on = selected == true
    val tap = if (selected == null) Modifier.clickableRow(onClick) else Modifier.selectable(on, role = Role.RadioButton, onClick = onClick)
    Row(Modifier.clip(CircleShape).background(if (on) ink else back).then(tap).heightIn(min = 48.dp).padding(horizontal = 14.dp), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
        val color = if (on) Color.White else ink
        if (icon != null) Icon(icon, null, Modifier.size(20.dp), color)
        Text(text, color = color, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1)
        if (opens) Icon(Icons.Outlined.KeyboardArrowDown, null, Modifier.size(18.dp), color)
    }
}

/** A chip that opens a list. */
@Composable private fun <T> MenuChip(text: String, options: List<T>, back: Color, icon: ImageVector?, name: (T) -> String, onPick: (T) -> Unit) { var open by remember { mutableStateOf(false) }
    Box { PanelChip(text, null, back, icon, true) { open = true }
        DropdownMenu(open, { open = false }) { options.forEach { o -> DropdownMenuItem({ Text(name(o)) }, { onPick(o); open = false }) } } }
}

@Composable private fun ChipRow(content: @Composable RowScope.() -> Unit) =
    Row(Modifier.bleed().horizontalScroll(rememberScrollState()).padding(horizontal = PageSide), Arrangement.spacedBy(8.dp), content = content)

/**
 * The quick way to add an entry: amount, account, date and category with number keys on one island. It edits the same
 * values as the full form, which [onDetails] opens with everything kept.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AddPanel(
    type: AddType, onType: (AddType) -> Unit, amount: String, onAmount: (String) -> Unit, amountError: Int?,
    sources: List<AccountBalance>, from: String?, onFrom: (String) -> Unit, to: String?, onTo: (String) -> Unit,
    categories: List<CategoryEntity>, usual: List<String>, category: String?, onCategory: (String) -> Unit,
    epochDay: Long, onDay: (Long) -> Unit, tried: Boolean, error: Int?, saving: Boolean, notes: @Composable () -> Unit,
    onMore: (MoreKind) -> Unit, onDetails: () -> Unit, onSave: () -> Unit,
) = CompositionLocalProvider(LocalContentColor provides LocalIsland.current.ink) {
    val ink = LocalIsland.current.ink; val hardware = remember { FocusRequester() }
    LaunchedEffect(Unit) { hardware.requestFocus() }
    @Composable fun problem(text: Int) = Text(stringResource(text), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = Wrong, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
    Column(Modifier.fillMaxWidth().padding(horizontal = PageSide)) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
            IslandTabs(AddType.entries, type, { addTypeLabel(it) }, onType)
            Column {
                val said = stringResource(R.string.amount) + ", Rs. " + amount.ifEmpty { "0" }
                // A connected keyboard types here too.
                BasicText("Rs. " + AmountKeys.shown(amount.ifEmpty { "0" }), Modifier.fillMaxWidth().focusRequester(hardware).onKeyEvent { e ->
                    val key = if (e.key == Key.Backspace) AmountKeys.DELETE else e.utf16CodePoint.toChar().takeIf { it in '0'..'9' || it == '.' }
                    if (key == null) false else { if (e.type == KeyEventType.KeyDown) onAmount(AmountKeys.press(amount, key)); true }
                }.focusable().clearAndSetSemantics { contentDescription = said; liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.displaySmall.merge(Tabular).copy(color = if (amount.isEmpty()) ink.copy(alpha = .6f) else ink, fontWeight = FontWeight.Bold, letterSpacing = (-.03).em, lineHeight = 1.2.em),
                    maxLines = 1, softWrap = false, autoSize = TextAutoSize.StepBased(22.sp, 48.sp, 1.sp))
                Box(Modifier.fillMaxWidth().height(2.5.dp).background(if (amountError != null) Wrong else ink, CircleShape))
                if (amountError != null) { Spacer(Modifier.height(6.dp)); problem(amountError) }
            }
            ChipRow {
                var picking by remember { mutableStateOf(false) }
                val account = sources.find { it.id == from }
                MenuChip(account?.name ?: stringResource(when (type) { AddType.EXPENSE -> R.string.paid_from; AddType.INCOME -> R.string.received_in; else -> R.string.from_account }),
                    sources, Color.White, account?.let { accountIcon(it.kind) } ?: Icons.Outlined.AccountBalanceWallet, { it.name }) { onFrom(it.id) }
                PanelChip(if (epochDay == LocalDate.now().toEpochDay()) stringResource(R.string.today) else shortDate(epochDay), null, Color.White, Icons.Outlined.Event) { picking = true }
                if (picking) DateDialog(epochDay, onClose = { picking = false }, onPick = onDay)
                PanelChip(stringResource(R.string.details), null, Color.White, Icons.AutoMirrored.Outlined.Notes, onClick = onDetails)
                MoreKind.entries.forEach { k -> PanelChip(stringResource(k.label), null) { onMore(k) } }
            }
            if (tried && sources.none { it.id == from }) problem(R.string.choose_account)
            ChipRow {
                if (type == AddType.TRANSFER) sources.filter { it.id != from }.forEach { a -> PanelChip(stringResource(R.string.to_x, a.name), a.id == to) { onTo(a.id) } }
                else {
                    val ordered = remember(categories, usual) { categories.sortedBy { c -> usual.indexOf(c.name).let { if (it < 0) Int.MAX_VALUE else it } } }
                    val near = ordered.take(8); val chosen = ordered.find { it.id == category }
                    (listOfNotNull(chosen.takeIf { it !in near }) + near).forEach { c -> PanelChip(c.name, c.id == category) { onCategory(c.id) } }
                    if (ordered.size > near.size) MenuChip(stringResource(R.string.all_categories), categories, Soft, null, { it.name }) { onCategory(it.id) }
                }
            }
            if (tried && (if (type == AddType.TRANSFER) to == null || to == from else category == null)) problem(if (type == AddType.TRANSFER) R.string.choose_to else R.string.choose_category)
            notes()
        }
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val big = with(LocalDensity.current) { 25.dp.toSp() * minOf(fontScale, 1.3f) } // The keys keep their size, so very large text must still fit.
            listOf("123", "456", "789", ".0<").forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { row.forEach { k ->
                val label = when (k) { AmountKeys.DELETE -> stringResource(R.string.key_delete); '.' -> stringResource(R.string.key_point); else -> "$k" }
                Box(Modifier.weight(1f).height(50.dp).clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = .3f))
                    .combinedClickable(role = Role.Button, onLongClickLabel = if (k == AmountKeys.DELETE) stringResource(R.string.clear) else null, onLongClick = if (k == AmountKeys.DELETE) ({ onAmount("") }) else null) { onAmount(AmountKeys.press(amount, k)) }
                    .semantics { contentDescription = label }, Alignment.Center) {
                    if (k == AmountKeys.DELETE) Icon(Icons.AutoMirrored.Outlined.Backspace, null, Modifier.size(26.dp), ink)
                    else Text("$k", Modifier.clearAndSetSemantics { }, color = ink, fontSize = big, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleLarge)
                }
            } } }
        }
        if (error != null) { Spacer(Modifier.height(8.dp)); problem(error) }
        val dark = MaterialTheme.colorScheme.background.luminance() < .5f
        Button(onSave, Modifier.fillMaxWidth().padding(vertical = 12.dp).heightIn(min = 52.dp), enabled = !saving, colors = ButtonDefaults.buttonColors(if (dark) ink else MaterialTheme.colorScheme.primary, Color.White)) { Text(stringResource(R.string.save), style = MaterialTheme.typography.titleMedium) }
    }
}
