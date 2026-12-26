package com.example.hisaabkitaab

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.core.content.edit
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.hisaabkitaab.app.*
import com.example.hisaabkitaab.data.repository.CommandResult
import com.example.hisaabkitaab.domain.ledger.AccountKind
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.time.LocalDate

/** Types good and bad amounts into the real forms and checks what reached the encrypted ledger. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class AmountFormsTest : ScreenTest() {
    private val negative = "without a minus sign"; private val invalid = "valid amount above zero"; private val large = "too large"; private val precise = "two decimal places"
    private val bad = linkedMapOf("" to "Enter an amount", "-500" to negative, "−1,000.50" to negative, "-0" to negative, "0" to invalid, "0.00" to invalid, "abc" to invalid, "1e5" to invalid,
        "--5" to invalid, "5-" to invalid, "+5" to invalid, "1.2.3" to invalid, "1,23" to invalid, "Rs 5" to invalid, "=1+1" to invalid, "NaN" to invalid, "1.005" to precise,
        "0.001" to precise, "10000000000.01" to large, "99999999999999999999" to large)

    private fun entries() = runBlocking { services.db.data().allEntries().size }
    /** One of each kind of mistake, for forms that share the field already tested in full. */
    private val sample get() = bad.filterKeys { it in setOf("", "-500", "0", "abc", "1.005", "99999999999999999999") }
    private fun refuses(label: String, inputs: Map<String, String> = bad, save: () -> Unit) {
        val before = entries()
        inputs.forEach { (text, message) ->
            field(label).performTextReplacement(text); save(); ui.waitForIdle()
            assertTrue("$label '$text' should say '$message'", ui.onAllNodes(hasText(message, substring = true)).fetchSemanticsNodes().isNotEmpty())
        }
        assertEquals("a refused amount was recorded", before, entries())
    }
    @Test fun expenseIncomeAndTransferRefuseBadAmounts() {
        openAdd("Expense"); pick("Paid from", "Bank"); pick("Category", "Groceries"); refuses("Amount") { save() }
        ui.onNode(hasText("Income") and isSelectable()).performScrollTo().press(); pick("Category", "Salary"); refuses("Amount") { save() }
        ui.onNode(hasText("Transfer") and isSelectable()).performScrollTo().press(); pick("To", "Cash"); refuses("Amount") { save() }
        field("Amount").performTextReplacement("100")
        val before = entries()
        listOf("-5" to negative, "abc" to invalid, "1.005" to precise, "99999999999" to large).forEach { (t, m) -> ui.onNode(hasText("Fee", substring = true) and hasSetTextAction()).performScrollTo().performTextReplacement(t); save(); wait(m) }
        assertEquals(before, entries())
    }

    @Test fun everyPeopleFormRefusesBadAmounts() {
        listOf("Split bill", "Refund", "Lent", "Paid back to me", "Borrowed", "I paid back", "Someone paid for me").forEach { kind ->
            openMore(kind); wait(if (kind == "Split bill") "Total bill" else "Received in".takeIf { kind in setOf("Refund", "Paid back to me", "Borrowed") } ?: "Amount")
            refuses(if (kind == "Split bill") "Total bill" else "Amount", sample) { save() }
            activity.close(); activity = ActivityScenario.launch(MainActivity::class.java)
        }
    }

    @Test fun goodAmountsAreStoredExactly() {
        val good = linkedMapOf("0.01" to 1L, ".5" to 50L, "5." to 500L, "007" to 700L, "1,234.56" to 123_456L, "12,34,567" to 123_456_700L, " 42 " to 4_200L, "9999999999.99" to 999_999_999_999L, "10000000000" to 1_000_000_000_000L)
        for (type in listOf("Income", "Expense")) good.forEach { (text, minor) ->
            openAdd(type); field("Amount").performTextReplacement(text); pick(if (type == "Income") "Received in" else "Paid from", "Bank"); pick("Category", if (type == "Income") "Salary" else "Groceries"); save()
            ui.waitUntilDoesNotExist(hasText("Title (optional)"), 10_000)
            val row = runBlocking { services.db.ledger().activity("", 1).first().single() }
            assertEquals("$type $text", minor, row.amountMinor)
        }
        val sum = good.values.sum()
        runBlocking {
            val today = LocalDate.now().toEpochDay()
            val t = services.db.ledger().periodTotals(today, today + 1).first()
            assertEquals(sum, t.income); assertEquals(sum, t.spending)
            assertEquals(10_000_000L, services.db.ledger().balances().first().single { it.name == "Bank" }.balanceMinor)
        }
        // Totals of billions still draw on every tab.
        tap("Insights"); wait("Month by month"); tap("Wallets"); wait("Rs. 100,000"); tap("Activity"); wait("10,000,000,000")
    }

    @Test fun openingBalancesFollowTheAccountType() {
        fun add(kind: String, name: String, balance: String) {
            tap("Wallets"); ui.onNodeWithText("Add account").performScrollTo().performClick(); wait("Type")
            if (kind != "Cash") pick("Type", kind); field("Name").performTextReplacement(name)
            ui.onNode(hasSetTextAction() and (hasText("Balance now") or hasText("Amount owed now"))).performTextReplacement(balance)
            ui.onAllNodes(hasText("Add account") and hasClickAction()).onLast().performScrollTo().performClick()
        }
        add("Cash", "Purse", "-100"); wait(negative)
        ui.onNode(hasSetTextAction() and hasText("Balance now")).performTextReplacement("0"); ui.onAllNodes(hasText("Add account") and hasClickAction()).onLast().performScrollTo().performClick()
        ui.waitUntilDoesNotExist(hasText("Balance now"), 10_000)
        add("Bank", "Overdrawn", "-250.75"); ui.waitUntilDoesNotExist(hasText("Balance now"), 10_000)
        add("Credit card", "Card", "3,000"); ui.waitUntilDoesNotExist(hasText("Amount owed now"), 10_000)
        assertEquals(mapOf("Purse" to 0L, "Overdrawn" to -25_075L, "Card" to -300_000L), runBlocking { services.db.ledger().balances().first() }.associate { it.name to it.balanceMinor }.filterKeys { it !in setOf("Bank", "Cash") })
    }

    @Test fun budgetsAndFundsRefuseBadAmounts() {
        tap("Insights"); wait("Set a budget"); revealRow("Set a budget"); tap("Set a budget"); wait("Monthly limit")
        refuses("Monthly limit", sample) { save() }; tap("Cancel")
        assertTrue(runBlocking { services.db.data().allBudgets().isEmpty() })
        runBlocking { services.funds.create("Trip", com.example.hisaabkitaab.data.local.FundKind.PERSONAL, null) }
        tap("Wallets"); wait("Trip"); tap("Trip"); tap("Set money aside"); wait("Amount")
        refuses("Amount", sample) { save() }
        field("Amount").performTextReplacement("100000.01"); save(); wait("already set aside")
        assertEquals(0L, runBlocking { services.db.funds().load().single().balanceMinor })
    }
}
