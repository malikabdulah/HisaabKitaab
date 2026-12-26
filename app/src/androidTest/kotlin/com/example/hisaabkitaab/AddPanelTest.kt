package com.example.hisaabkitaab

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import com.example.hisaabkitaab.data.repository.CommandResult
import com.example.hisaabkitaab.data.repository.EntryDetails
import com.example.hisaabkitaab.domain.ledger.EntryCommand
import com.example.hisaabkitaab.domain.ledger.EntryType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

/** The compact way to add an entry. The full form behind Details is covered by the other screen tests. */
@OptIn(ExperimentalTestApi::class)
class AddPanelTest : ScreenTest() {
    private fun keys(s: String) = s.forEach { k -> ui.onNode(hasContentDescription(when (k) { '.' -> "Decimal point"; '<' -> "Delete last digit"; else -> "$k" }) and hasClickAction()).press() }
    private fun chip(t: String) { wait(t); ui.onAllNodes(hasText(t) and hasClickAction() and !hasAnyAncestor(isPopup())).onLast().performScrollTo().press(); ui.waitForIdle() }
    private fun tabTo(t: String) = ui.onNode(hasText(t) and isSelectable() and !hasAnyAncestor(isPopup())).press()
    private fun choose(chip: String, option: String) { chip(chip); val o = hasText(option) and hasAnyAncestor(isPopup()); ui.waitUntilAtLeastOneExists(o, 5_000); ui.onNode(o and hasClickAction()).performScrollTo().press(); ui.waitUntilDoesNotExist(isPopup() and hasAnyDescendant(hasText(option)), 5_000) }
    private fun category(name: String) { if (ui.onAllNodes(hasText(name) and isSelectable()).fetchSemanticsNodes().isNotEmpty()) chip(name) else choose("All categories", name) }
    private fun amount(t: String) = ui.waitUntilAtLeastOneExists(hasContentDescription("Amount, Rs. $t"), 5_000)
    private fun done() { save(); ui.waitUntilDoesNotExist(hasText("Details"), 10_000) }
    private fun rows() = runBlocking { services.db.ledger().activity("", 50).first() }
    private fun spend(account: String, title: String) = runBlocking { val a = services.ledger.account(services.db.ledger().balances().first().single { it.name == account }.id)!!
        assertTrue(services.ledger.post(EntryCommand.Expense(a, 10_000, "food"), EntryDetails(LocalDate.now(), title), title) is CommandResult.Success) }

    @Test fun recordsEachKindExactly() {
        startPanel(); wait("Details"); keys("1250.7<5"); amount("1250.5"); choose("Paid from", "Bank"); category("Groceries"); done(); assertEquals(10_000_000L - 125_050, balance("Bank"))
        startPanel(); wait("Details"); tabTo("Income"); keys("0.05"); choose("Received in", "Cash"); category("Salary"); done(); assertEquals(5L, balance("Cash"))
        startPanel(); wait("Details"); tabTo("Transfer"); keys("300"); choose("From", "Bank"); chip("To Cash"); done()
        assertEquals(30_005L, balance("Cash")); assertEquals(10_000_000L - 155_050, balance("Bank"))
        assertEquals(1, rows().count { it.type == EntryType.TRANSFER }); assertTrue(rows().filter { it.type != EntryType.OPENING }.all { it.epochDay == LocalDate.now().toEpochDay() })
    }

    /** Nothing is saved until the amount, the account and the category are all there, and each gap is named. */
    @Test fun namesWhatIsMissing() {
        startPanel(); wait("Details"); save(); wait("Choose an account."); wait("Choose a category."); wait("Enter an amount"); keys("0"); save(); amount("0"); assertTrue(rows().none { it.type == EntryType.EXPENSE })
        tabTo("Transfer"); keys("5"); wait("Choose where it goes."); choose("From", "Bank"); save(); wait("Choose where it goes."); assertTrue(rows().none { it.type == EntryType.TRANSFER })
    }

    @Test fun suggestsTheLastAccountButNeverACategoryOrATransfer() {
        spend("Bank", "One"); spend("Cash", "Two")
        startPanel(); wait("Details"); ui.waitUntilAtLeastOneExists(hasText("Cash") and hasClickAction(), 10_000); keys("20"); save(); wait("Choose a category."); wait("takes it below zero")
        tabTo("Transfer"); ui.waitUntilAtLeastOneExists(hasText("From") and hasClickAction(), 5_000); gone("takes it below zero")
    }

    @Test fun detailsKeepsWhatWasEntered() {
        startPanel(); wait("Details"); keys("4321"); choose("Paid from", "Bank"); category("Groceries"); chip("Details"); wait("Title (optional)")
        ui.onNode(hasSetTextAction() and hasText("4321")).assertExists(); type("Title (optional)", "Weekly shop"); saved()
        assertEquals("Weekly shop", rows().single { it.type == EntryType.EXPENSE }.title); assertEquals(10_000_000L - 432_100, balance("Bank"))
    }

    /** A screen reader names every control, and each is big enough to press. */
    @Test fun everyControlIsNamedAndLargeEnough() {
        startPanel(); wait("Details"); val seen = ui.onAllNodes(hasClickAction() and hasAnyAncestor(hasAnyDescendant(hasContentDescription("Decimal point")))).fetchSemanticsNodes()
        val panel = seen.filter { it.touchBoundsInRoot.width > 0 }; assertTrue("${panel.size}", panel.size >= 18); val small = 47.5f * app.resources.displayMetrics.density
        panel.forEach { n -> val name = n.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString { it.text } + n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString()
            assertTrue("A control has no name", name.isNotBlank()); assertTrue("$name is ${n.touchBoundsInRoot}", n.touchBoundsInRoot.height >= small) }
    }

    @Test fun asksBeforeDiscardingAndSurvivesRotation() {
        startPanel(); wait("Details"); keys("75"); activity.recreate(); amount("75")
        ui.onNode(hasContentDescription("Delete last digit") and hasClickAction()).performSemanticsAction(SemanticsActions.OnLongClick); amount("0"); keys("9"); amount("9")
        InstrumentationShell.back(); wait("Discard this entry?"); tap("Keep editing"); amount("9"); InstrumentationShell.back(); wait("Discard this entry?"); tap("Discard"); gone("Details")
    }
}

private object InstrumentationShell { fun back() { androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("input keyevent 4").close(); Thread.sleep(700) } }
