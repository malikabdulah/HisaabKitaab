package com.example.hisaabkitaab

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import com.example.hisaabkitaab.data.repository.*
import com.example.hisaabkitaab.domain.ledger.EntryCommand
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

/** The scale, the bar that grows, and the number pad. */
@OptIn(ExperimentalTestApi::class)
class HomeTest : ScreenTest() {
    private fun quick(type: String, vararg keys: String) { icon("Add"); tap(type); keys.forEach { tap(it) } }
    private fun scale() = ui.onNode(SemanticsMatcher("scale") { n -> n.config.getOrNull(SemanticsProperties.Role) == androidx.compose.ui.semantics.Role.Image }).fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single()
    /** Opened directly, because the row may sit behind the bar. Its buttons must then be where a finger can reach them. */
    private fun row(t: String) { ui.onNode(hasText(t) and hasClickAction()).press(); ui.waitForIdle() }
    private fun rows() = runBlocking { services.db.ledger().activity("", 50).first() }

    @Test fun typingSavingAndUndoing() {
        quick("Income", "9", "000"); tap("Add"); wait("Rs. 9,000 ahead this month"); assertTrue(scale().contains("Income Rs. 9,000"))
        messageGone()
        quick("Expense", "4", "2", "000"); wait("This leaves you"); assertEquals(1, rows().count { it.amountMinor == 900_000L }); assertEquals(0, rows().count { it.amountMinor == 4_200_000L }) // Nothing is recorded by typing.
        ui.onNode(hasText("Groceries") and hasClickAction()).performScrollTo().performClick()
        tap("Add"); wait("Groceries added, Rs. 42,000"); wait("Rs. 33,000 overspent this month")
        assertEquals("Groceries", rows().first().categoryName)
        tap("Undo"); wait("Rs. 9,000 ahead this month"); assertEquals(0, rows().count { it.amountMinor == 4_200_000L })
    }
    @Test fun anEmptyAmountIsRefusedAndBackDropsIt() {
        quick("Expense"); tap("Add"); wait("Enter an amount.")
        listOf("5", ".", "2", "5", "9").forEach { tap(it) }; wait("This leaves you Rs. 5.25 overspent") // A third decimal is not taken.
        icon("Delete last digit"); wait("This leaves you Rs. 5.20 overspent")
        shell("input keyevent 4"); wait("Nothing on the scale yet"); assertEquals(0, rows().count { it.type.name == "EXPENSE" })
    }
    @Test fun moreDetailsKeepsWhatWasTyped() {
        quick("Expense", "7", "7"); icon("More details"); wait("Title (optional)"); wait("77"); type("Title (optional)", "Tea"); saved(); wait("Rs. 77 overspent this month"); assertEquals("Tea", rows().first().title)
    }
    @Test fun aSideListsWhatIsOnItAndEditsKeepTheRest() {
        runBlocking {
            val bank = services.db.ledger().balances().first().single { it.name == "Bank" }; val from = services.ledger.account(bank.id)!!
            services.ledger.post(EntryCommand.Expense(from, 30_000, "food.groceries"), EntryDetails(LocalDate.now(), "Bread", "from the corner"), "k1") as CommandResult.Success
            services.ledger.post(EntryCommand.Expense(from, 90_000, "food.groceries"), EntryDetails(LocalDate.now(), "Rice", ""), "k2") as CommandResult.Success
            services.ledger.post(EntryCommand.Income(from, 500_000, "income.salary"), EntryDetails(LocalDate.now(), "Pay", ""), "k3") as CommandResult.Success
        }
        wait("Rs. 3,800 ahead"); tap("Personal spending"); wait("Shop or person"); gone("Pay")
        // Every way of grouping adds up to the same pan.
        wait("2 entries, 100%"); tap("Account"); wait("Bank"); wait("2 entries, 100%"); tap("Shop or person"); wait("Rice"); wait("75%"); tap("Category")
        row("Groceries"); row("Bread"); tap("Edit amount"); wait("Edit Bread"); repeat(3) { icon("Delete last digit") }; listOf("8", "0", "0").forEach { tap(it) }; wait("This leaves you Rs. 3,300 ahead"); tap("Save")
        wait("Rs. 3,300 ahead this month")
        val bread = rows().single { it.title == "Bread" }; assertEquals(80_000L, bread.amountMinor); assertEquals("from the corner", bread.notes); assertEquals("Groceries", bread.categoryName)
        reveal("Bread"); row("Bread"); tap("Reverse"); wait("Reverse this transaction?"); ui.onAllNodes(hasText("Reverse") and hasClickAction() and hasAnyAncestor(isDialog())).onLast().press(); gone("Bread"); assertEquals(1, rows().count { it.type.name == "EXPENSE" })
    }
    @Test fun hiddenAmountsStayHidden() {
        quick("Income", "9", "000"); tap("Add"); wait("Rs. 9,000 ahead"); messageGone(); icon("Hide amounts"); wait("Amounts are hidden")
        assertEquals("Amounts are hidden", scale()); assertTrue(shown().none { it.contains("9,000") })
        quick("Expense", "5", "0", "0"); assertEquals("Amounts are hidden", scale()); tap("Add"); wait("added, Rs. ••••"); assertTrue(shown().none { it.contains("500") })
        icon("Show amounts"); wait("Rs. 8,500 ahead")
    }
    private fun shell(c: String) { androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(c).close(); ui.waitForIdle() }
}
