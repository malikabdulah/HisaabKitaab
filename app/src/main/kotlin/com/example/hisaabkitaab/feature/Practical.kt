package com.example.hisaabkitaab.feature

import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.res.stringResource
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.data.local.AccountBalance
import com.example.hisaabkitaab.domain.ledger.AccountKind
import kotlinx.coroutines.launch
import java.time.LocalDate

/** The dates worth offering, as epoch days. Wider ranges only make mistakes easy. */
object DayLimits {
    /** One month ahead is enough to note something already arranged; anything regular belongs in regular items. */
    fun entryMax(today: LocalDate = LocalDate.now()) = today.plusMonths(1).toEpochDay()
    fun entryMin(today: LocalDate = LocalDate.now()) = today.minusYears(10).toEpochDay()
    /** Trips, yearly bills and saving plans. */
    fun planMax(today: LocalDate = LocalDate.now()) = today.plusYears(1).toEpochDay()
}

/** A form that asks before throwing away what was typed, however it is dismissed. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FormSheet(changed: Boolean, onDismiss: () -> Unit, island: androidx.compose.ui.graphics.Color? = null, content: @Composable () -> Unit) {
    val dirty by rememberUpdatedState(changed)
    var asking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = { v -> if (v == SheetValue.Hidden && dirty) { asking = true; false } else true })
    ModalBottomSheet({ if (dirty) asking = true else onDismiss() }, sheetState = state, containerColor = island ?: MaterialTheme.colorScheme.background,
        shape = if (island != null) com.example.hisaabkitaab.core.ui.ShoreShape else BottomSheetDefaults.ExpandedShape,
        dragHandle = { if (island != null) BottomSheetDefaults.DragHandle(Modifier.padding(top = 6.dp), color = com.example.hisaabkitaab.core.ui.LocalIsland.current.ink.copy(alpha = .5f)) else BottomSheetDefaults.DragHandle() }) { content() }
    val keep: () -> Unit = { asking = false; scope.launch { state.show() } }
    if (asking) AlertDialog(keep, { TextButton(keep) { Text(stringResource(R.string.keep_editing)) } }, dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.discard)) } },
        title = { Text(stringResource(R.string.discard_title)) }, text = { Text(stringResource(R.string.discard_body)) })
}

/** Notes under a form about things that are possible but probably not meant. They never block saving. */
@Composable
fun EntryNotes(account: AccountBalance?, leaving: Long?, epochDay: Long, onIsland: androidx.compose.ui.graphics.Color? = null) {
    if (account == null) return
    val style = MaterialTheme.typography.bodyMedium; val color = onIsland ?: MaterialTheme.colorScheme.onSurfaceVariant
    val physical = account.kind == AccountKind.CASH || account.kind == AccountKind.DIGITAL_WALLET
    if (physical && leaving != null && leaving > account.balanceMinor) Text(stringResource(R.string.more_than_held, account.name, money(account.balanceMinor)), style = style, color = onIsland ?: MaterialTheme.colorScheme.error)
    if (account.openedDay != null && epochDay < account.openedDay) Text(stringResource(R.string.before_opening, account.name, shortDate(account.openedDay)), style = style, color = color)
}
