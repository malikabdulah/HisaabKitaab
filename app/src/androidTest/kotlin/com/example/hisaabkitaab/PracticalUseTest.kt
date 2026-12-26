package com.example.hisaabkitaab

import androidx.compose.ui.test.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.hisaabkitaab.data.repository.*
import com.example.hisaabkitaab.domain.ledger.EntryCommand
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Everyday situations: which months can be visited, which dates offered, and what happens to half-finished work. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class PracticalUseTest : ScreenTest() {
    private val month = DateTimeFormatter.ofPattern("MMMM yyyy")
    private val first = LocalDate.now().withDayOfMonth(1)
    private fun spend(title: String, day: LocalDate, amount: Long = 10_000) = runBlocking {
        val bank = services.ledger.account(services.db.ledger().balances().first().single { it.name == "Bank" }.id)!!
        (services.ledger.post(EntryCommand.Expense(bank, amount, "food"), EntryDetails(day, title), "p:$title") as CommandResult.Success).entryId
    }
    /** Home names the year only when it is not this one. */
    private fun name(d: LocalDate): String = d.format(DateTimeFormatter.ofPattern(if (d.year == LocalDate.now().year) "MMMM" else "MMMM yyyy"))
    private fun chooser(d: LocalDate) = hasText(name(d)) and hasClickAction() and !hasAnyAncestor(isPopup())
    private fun choices(from: LocalDate): List<String> { ui.waitUntilAtLeastOneExists(chooser(from), 15_000); ui.onNode(chooser(from)).performClick(); ui.waitUntilAtLeastOneExists(isPopup(), 5_000)
        return ui.onAllNodes(hasClickAction() and hasAnyAncestor(isPopup())).fetchSemanticsNodes().mapNotNull { n -> n.config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.Text) { null }?.firstOrNull()?.text } }
    private fun choose(d: LocalDate) = ui.onNode(hasText(name(d)) and hasClickAction() and hasAnyAncestor(isPopup())).performClick()
    private fun arrow(name: String) = ui.onNodeWithContentDescription(name)
    private fun shell(c: String) = android.os.ParcelFileDescriptor.AutoCloseInputStream(InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(c)).bufferedReader().readText()

    @Test fun onlyMonthsWithRecordsCanBeVisited() {
        wait(name(first)); ui.onNode(chooser(first)).assertDoesNotExist()
        spend("Three back", first.minusMonths(3)); spend("Two years back", first.minusMonths(24))
        assertEquals("Home stops at one year", listOf(name(first), name(first.minusMonths(3))), choices(first))
        choose(first.minusMonths(3)); wait("Three back"); wait("Transactions in"); gone("a day left")
        tab("Insights"); icon("Previous month"); wait(first.minusMonths(24).format(month)); arrow("Previous month").assertIsNotEnabled()
        tab("Home"); ui.waitUntilAtLeastOneExists(chooser(first), 15_000); wait("a day left")
    }
    @Test fun nextMonthAppearsOnlyWhenSomethingIsPlanned() {
        val next = first.plusMonths(1); val id = spend("Planned", next)
        assertEquals(listOf(name(next), name(first)), choices(first)); choose(next); ui.waitUntilAtLeastOneExists(chooser(next), 10_000)
        runBlocking { services.ledger.reverse(id) }; wait(name(first)); ui.waitUntilDoesNotExist(chooser(first), 10_000)
    }
    @Test fun datesStopOneMonthAhead() {
        openAdd("Expense"); ui.onNode(hasText("Date:", substring = true) and hasClickAction()).performScrollTo().press(); wait("OK")
        val far = LocalDate.now().plusMonths(1).plusDays(1)
        ui.onNode(hasContentDescription("Switch to text input mode", substring = true)).performClick()
        ui.onNode(hasSetTextAction() and hasContentDescription("Date,", substring = true)).performTextReplacement(far.format(DateTimeFormatter.ofPattern("MMddyyyy"))); ui.waitForIdle(); ui.onNodeWithText("OK").assertIsNotEnabled()
        ui.onNode(hasSetTextAction() and hasContentDescription("Date,", substring = true)).performTextReplacement(far.minusDays(2).format(DateTimeFormatter.ofPattern("MMddyyyy"))); ui.waitForIdle(); ui.onNodeWithText("OK").assertIsEnabled()
    }
    @Test fun halfFilledFormsAreNotLost() {
        openAdd("Expense"); type("Amount", "4321"); androidx.test.espresso.Espresso.closeSoftKeyboard(); ui.waitForIdle(); shell("input keyevent 4")
        wait("Discard this entry?"); tap("Keep editing"); gone("Discard this entry?"); wait("4321"); field("Amount").assertIsDisplayed()
        shell("input keyevent 4"); wait("Discard this entry?"); tap("Discard"); gone("Title (optional)")
        startAdd(); wait("Title (optional)"); androidx.test.espresso.Espresso.closeSoftKeyboard(); ui.waitForIdle(); shell("input keyevent 4"); gone("Title (optional)") // Nothing typed, nothing asked.
    }
    @Test fun reversingAsksFirst() {
        spend("Tea", LocalDate.now()); tab("Activity"); tap("Tea"); tap("Reverse"); tap("Cancel"); assertEquals(9_990_000, balance("Bank")); wait("Tea")
    }
    @Test fun cashBelowZeroAndEarlierDatesAreExplained() {
        openAdd("Expense"); type("Amount", "50"); pick("Paid from", "Cash"); wait("takes it below zero"); pick("Paid from", "Bank"); gone("takes it below zero")
    }
    @Test fun namesAreNotRepeated() {
        tab("Wallets"); ui.onNodeWithText("Add account").performScrollTo().performClick(); type("Name", "cash "); wait("already"); ui.onAllNodes(hasText("Add account") and hasClickAction()).onLast().performScrollTo().performClick(); ui.waitForIdle()
        assertEquals(2, runBlocking { services.db.ledger().balances().first() }.size)
    }
    @Test fun anAppLeftOpenOvernightMovesToTheNewMonth() {
        lateinit var vm: com.example.hisaabkitaab.feature.LedgerViewModel
        InstrumentationRegistry.getInstrumentation().runOnMainSync { vm = com.example.hisaabkitaab.feature.LedgerViewModel(services, app.ui); vm.refreshToday(first.plusMonths(1)) }
        assertEquals(first.plusMonths(1), vm.period.value.start)
    }

    /** The keyboard is switched on only for these checks. */
    @org.junit.After fun hideKeyboardAgain() { shell("settings put secure show_ime_with_hard_keyboard 0") }

    /** Presses every text box on screen with the real keyboard showing, and compares where both are. */
    private fun boxesStayVisible(where: String) {
        // Behind a dialog there may be another box, which is out of reach.
        val inDialog = ui.onAllNodes(isDialog()).fetchSemanticsNodes().isNotEmpty() && ui.onAllNodes(hasSetTextAction() and hasAnyAncestor(isDialog())).fetchSemanticsNodes().isNotEmpty()
        val boxes = if (inDialog) hasSetTextAction() and hasAnyAncestor(isDialog()) else hasSetTextAction(); val count = ui.onAllNodes(boxes).fetchSemanticsNodes().size; assertTrue("$where has no boxes", count > 0)
        repeat(count) { i ->
            val box = ui.onAllNodes(boxes)[i]; runCatching { box.performScrollTo() }; box.performClick()
            var top = 0; var bottom = 0f
            for (attempt in 1..25) {
                Thread.sleep(200); ui.waitForIdle()
                val w = shell("dumpsys window windows").substringAfter("InputMethod}", "")
                top = if ("mInputShown=true" in shell("dumpsys input_method")) Regex("touchable region=SkRegion\\(\\(\\d+,(\\d+)").find(w)?.groupValues?.get(1)?.toInt() ?: 0 else 0
                val n = ui.onAllNodes(boxes)[i].fetchSemanticsNode(); bottom = n.positionOnScreen.y + n.size.height
                if (attempt > 3 && top > 400 && bottom <= top + 4) break
            }
            assertTrue("$where: no keyboard", top > 400)
            assertTrue("$where, box ${i + 1}: ends at $bottom but the keyboard starts at $top", bottom <= top + 4)
        }
    }
    private fun again() { activity.close(); activity = androidx.test.core.app.ActivityScenario.launch(com.example.hisaabkitaab.app.MainActivity::class.java); wait("Balance") }
    private fun setting(row: String) { icon("Settings"); ui.onNodeWithText(row).performScrollTo().performClick(); ui.waitForIdle() }

    @Test fun keyboardNeverCoversAnEntryForm() {
        shell("settings put secure show_ime_with_hard_keyboard 1")
        openAdd("Transfer"); boxesStayVisible("Transfer"); again()
        openMore("Split bill"); wait("Total bill"); boxesStayVisible("Split bill"); again()
        openMore("Lent"); wait("Person's name"); boxesStayVisible("Lent"); again()
        tab("Wallets"); ui.onNodeWithText("Add account").performScrollTo().performClick(); wait("Balance now"); boxesStayVisible("Add account")
    }
    @Test fun keyboardNeverCoversAPlanningForm() {
        shell("settings put secure show_ime_with_hard_keyboard 1")
        ui.onNode(hasText("a day left", substring = true) and hasClickAction()).performClick(); wait("Extra to keep back"); boxesStayVisible("Available to spend"); again()
        tab("Insights"); revealRow("Set a budget"); tap("Set a budget"); boxesStayVisible("Budget"); again()
        tab("Insights"); revealRow("Add an event"); tap("Add an event"); boxesStayVisible("Event"); again()
        tab("Wallets"); revealRow("Add a fund"); tap("Add a fund"); boxesStayVisible("Fund")
    }
    @Test fun keyboardNeverCoversASettingsForm() {
        shell("settings put secure show_ime_with_hard_keyboard 1")
        setting("Regular bills and income"); tap("Add a regular item"); boxesStayVisible("Regular"); again()
        setting("Rules"); tap("Add a rule"); boxesStayVisible("Rule"); again()
        setting("Encrypted backup"); boxesStayVisible("Backup"); again()
        setting("Delete all data"); boxesStayVisible("Delete all"); again()
        tab("Activity"); tap("Filters"); boxesStayVisible("Filters"); again()
        tab("Wallets"); tap("Bank"); tap("Check balance"); type("Actual balance", "5"); ui.onNode(hasText("Record the difference", substring = true)).performClick(); boxesStayVisible("Check balance"); again()
        icon("Review inbox"); tap("Paste a bank alert"); boxesStayVisible("Paste")
    }
    @Test fun theIslandOpensToShowEveryAccount() {
        wait("2 accounts"); ui.onNodeWithText("Bank").assertDoesNotExist(); tap("2 accounts"); wait("Bank"); wait("Cash"); wait("Add account"); tap("Bank"); wait("Check balance"); icon("Back"); wait("2 accounts")
    }
    @Test fun darkColoursAreRememberedAndTheAddButtonHasAName() {
        icon("Settings"); pick("Dark mode colours", "Orchid"); assertEquals(com.example.hisaabkitaab.core.ui.DarkStyle.ORCHID, app.ui.darkStyle.value); app.ui.reload(); assertEquals(com.example.hisaabkitaab.core.ui.DarkStyle.ORCHID, app.ui.darkStyle.value); icon("Back")
        for (t in listOf("Activity", "Wallets", "Insights")) { tab(t); ui.onNode(hasContentDescription("Add") and hasClickAction()).assertIsDisplayed() }
    }
    @Test fun stonesOpenWhatTheyName() {
        for ((stone, sign) in listOf("Review inbox" to "Nothing to review", "Monthly review" to "Monthly review", "Regular bills and income" to "Add a regular item")) { icon(stone); wait(sign); shell("input keyevent 4"); wait("2 accounts") }
        icon("Split bill"); wait("Total bill"); again(); icon("Lend"); wait("Person's name")
    }
    private fun senders() { app.capture.setEnabled(true); setting("Bank SMS senders"); ui.waitUntilAtLeastOneExists(hasText("Sender") and hasSetTextAction(), 15_000) }
    @Test fun aTypedSmsSenderIsNeverLostUnnoticed() {
        senders(); type("Sender", "8001"); ui.onNodeWithText("Close").assertDoesNotExist(); tap("Add"); wait("Remove"); assertEquals(setOf("8001"), app.capture.senders.value)
        type("Sender", " 80-01 "); wait("already added"); type("Sender", " - "); gone("already added"); ui.onNodeWithText("Add").assertDoesNotExist()
        type("Sender", "HBL"); ui.onNode(hasSetTextAction()).performImeAction(); ui.waitUntil(5_000) { app.capture.senders.value.size == 2 }
        type("Sender", "Mistake"); tap("Cancel"); gone("as your SMS app shows it"); assertEquals(setOf("8001", "HBL"), app.capture.senders.value)
        ui.onNodeWithText("Bank SMS senders").performScrollTo().performClick(); wait("Remove"); ui.onAllNodes(hasText("Remove")).onFirst().performClick(); ui.waitUntil(5_000) { app.capture.senders.value == setOf("HBL") }
        assertTrue(app.capture.allowsSender("hbl")); assertFalse(app.capture.allowsSender("8001")); app.capture.setEnabled(false); assertFalse(app.capture.allowsSender("HBL"))
    }
    @Test fun keyboardNeverCoversTheSmsSenderBox() {
        shell("settings put secure show_ime_with_hard_keyboard 1"); app.capture.setEnabled(true); repeat(8) { app.capture.addSender("Bank $it") }; senders(); boxesStayVisible("SMS senders")
        ui.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText("Bank 7")); ui.onNodeWithText("Bank 7").assertIsDisplayed()
    }
}
