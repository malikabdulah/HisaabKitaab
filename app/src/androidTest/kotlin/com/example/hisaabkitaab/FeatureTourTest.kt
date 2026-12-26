package com.example.hisaabkitaab

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.data.repository.*
import com.example.hisaabkitaab.domain.ledger.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** One pass through each feature, by tapping, checking the ledger as well as the screen. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class FeatureTourTest : ScreenTest() {
    private fun account(name: String) = runBlocking { services.ledger.account(services.db.ledger().balances().first().single { it.name == name }.id)!! }
    private fun post(c: EntryCommand, title: String, day: LocalDate = LocalDate.now()) = runBlocking { (services.ledger.post(c, EntryDetails(day, title), "t:$title") as CommandResult.Success).entryId }
    private fun people() = runBlocking { services.db.people().people().first() }
    private fun fund(name: String) = runBlocking { services.db.funds().load().single { it.name == name }.balanceMinor }

    @Test fun editThenReverse() {
        expense("500", "Milk"); assertEquals(9_950_000, balance("Bank"))
        tab("Activity"); tap("Milk"); tap("Edit"); wait("Edit transaction"); type("Amount", "750.25"); saved(); wait("Updated")
        assertEquals(9_924_975, balance("Bank"))
        tap("Milk"); wait("Edited 1 time"); tap("Reverse"); wait("Reverse this transaction?"); tap("Reverse"); wait("Transaction reversed"); assertEquals(10_000_000, balance("Bank"))
    }
    @Test fun undoRightAfterSaving() { expense("90", "Oops"); tap("Undo"); wait("Transaction reversed"); assertEquals(10_000_000, balance("Bank")) }

    @Test fun splitBillThenGetPaidBack() {
        openMore("Split bill"); wait("Total bill"); type("Total bill", "1000"); pick("Paid from", "Bank"); type("Person's name", "Ali"); tap("Add"); type("Person's name", "Sara"); tap("Add")
        pick("Category", "Restaurant"); saved()
        assertEquals(setOf(33_333L), people().map { it.owesMe }.toSet()); assertEquals(9_900_000, balance("Bank"))
        messageGone(); tab("Wallets"); reveal("Ali"); tap("Ali"); tap("Paid back to me"); wait("Received in"); type("Amount", "999"); pick("Received in", "Cash"); save(); wait("more than is owed")
        type("Amount", "333.33"); saved(); assertEquals(33_333, balance("Cash")); assertEquals(0L, people().single { it.name == "Ali" }.owesMe)
    }
    @Test fun borrowRepayAndRefund() {
        openMore("Borrowed"); wait("Received in"); type("Amount", "2000"); pick("Received in", "Cash"); type("Person's name", "Bilal"); saved(); assertEquals(200_000L, people().single().iOwe)
        openMore("I paid back"); type("Amount", "500"); pick("Paid from", "Cash"); type("Person's name", "bilal"); saved(); assertEquals(150_000L, people().single().iOwe)
        expense("800", "Shoes", "Shopping"); tab("Activity"); tap("Shoes"); tap("Add a refund"); wait("Received in"); type("Amount", "900"); pick("Received in", "Bank"); save(); wait("more than the amount left")
        type("Amount", "300"); saved(); assertEquals(9_950_000, balance("Bank"))
        val today = LocalDate.now().toEpochDay(); assertEquals(50_000L, runBlocking { services.db.ledger().periodTotals(today, today + 1).first() }.spending)
    }
    @Test fun fundsHoldAndRelease() {
        tab("Wallets"); reveal("Add a fund"); tap("Add a fund"); type("Name", "Trip"); type("Target (optional)", "-5"); wait("without a minus sign"); type("Target (optional)", "50000"); save()
        reveal("Trip"); tap("Trip"); tap("Set money aside"); type("Amount", "20000"); save(); gone("Free to set aside"); assertEquals(2_000_000, fund("Trip"))
        tap("Take out"); wait("In this fund"); type("Amount", "30000"); save(); wait("There isn't enough in that fund"); type("Amount", "5000"); save(); ui.waitUntilDoesNotExist(hasText("Amount") and hasSetTextAction(), 10_000); assertEquals(1_500_000, fund("Trip"))
        tap("Spend from this"); wait("Title (optional)"); type("Amount", "15001"); pick("Paid from", "Bank"); pick("Category", "Travel"); save(); wait("There isn't enough in that fund"); type("Amount", "15000"); saved()
        assertEquals(0, fund("Trip")); assertEquals(8_500_000, balance("Bank"))
    }
    @Test fun eventsGroupSpending() {
        expense("1200", "Hotel", "Travel"); messageGone(); tab("Insights"); reveal("Add an event"); tap("Add an event"); type("Name", "Murree"); save(); reveal("Murree"); tap("Murree")
        tap("Choose transactions"); tap("Hotel"); icon("Back"); wait("Rs. 1,200"); assertEquals(120_000L, runBlocking { services.db.events().totals().first().single().personal })
        tap("Delete"); tap("Delete"); wait("Month by month"); assertEquals(9_880_000, balance("Bank"))
    }
    @Test fun regularBillIsPaidOnceAndCanBeSkipped() {
        icon("Settings"); ui.onNodeWithText("Regular bills and income").performScrollTo().performClick(); tap("Add a regular item"); save(); wait("Enter a name"); wait("Enter an amount")
        type("Name", "Rent"); type("Usual amount", "25000"); pick("Category", "Housing"); save(); wait("Due today")
        ui.onAllNodes(hasText("Due today", substring = true) and hasClickAction()).onFirst().performClick(); tap("Record payment"); wait("Title (optional)"); pick("Paid from", "Bank"); saved()
        assertEquals(7_500_000, balance("Bank")); gone("Due today")
    }
    @Test fun rulesFillTheCategory() {
        icon("Settings"); ui.onNodeWithText("Rules").performScrollTo().performClick(); tap("Add a rule"); type("Shop or title", "Imtiaz"); pick("Category", "Groceries"); save(); wait("Imtiaz".lowercase()); icon("Back")
        openAdd("Expense"); type("Amount", "10"); pick("Paid from", "Bank"); type("Title (optional)", "IMTIAZ #22"); wait("Groceries"); saved()
        assertEquals("Groceries", runBlocking { services.db.ledger().activity("", 1).first().single().categoryName })
    }
    @Test fun pastedAlertBecomesAnEntryOnlyAfterReview() {
        icon("Review inbox"); tap("Paste a bank alert"); ui.onAllNodes(hasSetTextAction()).onLast().performTextReplacement("Your account ****1234 was debited PKR 1,250.00 at Test Cafe. Ref TEST-001."); tap("Read")
        wait("Rs. 1,250"); assertEquals(10_000_000, balance("Bank")); tap("Review"); wait("Title (optional)"); pick("Paid from", "Bank"); pick("Category", "Restaurant"); saved(); assertEquals(9_875_000, balance("Bank"))
        tap("Paste a bank alert"); ui.onAllNodes(hasSetTextAction()).onLast().performTextReplacement("Your account ****1234 was debited PKR 1,250.00 at Test Cafe. Ref TEST-001."); tap("Read"); wait("already"); assertEquals(9_875_000, balance("Bank"))
    }
    @Test fun checkingABalanceRecordsTheDifference() {
        tab("Wallets"); tap("Bank"); tap("Check balance"); type("Actual balance", "99,000"); wait("Rs. 1,000"); ui.onNodeWithText("Mark as checked").assertIsNotEnabled()
        ui.onNode(hasText("Record", substring = true) and hasClickAction() and hasAnyAncestor(isDialog())).performScrollTo().performClick(); type("Reason", "Missed fee"); tap("Mark as checked"); gone("Mark as checked"); assertEquals(9_900_000, balance("Bank"))
        val today = LocalDate.now().toEpochDay(); assertEquals(0L, runBlocking { services.db.ledger().periodTotals(today, today + 1).first() }.spending)
    }
    @Test fun searchFiltersAndNoMatch() {
        expense("100", "Bread"); expense("5000", "Jacket", "Shopping"); tab("Activity"); type("Search", "jack"); gone("Bread"); type("Search", "zzz"); wait("match"); type("Search", ""); wait("Bread")
        tap("Filters"); type("Minimum amount", "-5"); wait("without a minus sign"); type("Minimum amount", "900"); type("Maximum amount", "100"); wait("maximum is below"); ui.onNodeWithText("Apply").assertIsNotEnabled()
        type("Maximum amount", "9000"); tap("Apply"); gone("Bread"); wait("Jacket"); tap("Filters (1)"); tap("Clear"); wait("Bread")
    }
    @Test fun hiddenAmountsStayHiddenEverywhere() {
        val bank = account("Bank")
        post(EntryCommand.Expense(bank, 77_700, "food"), "Secret"); runBlocking { val p = services.ledger.ensurePerson("Ali"); post(EntryCommand.Lend(bank, services.ledger.account(PersonBalance.receivable(p))!!, 55_500), "Loan")
            services.funds.create("Trip", FundKind.PERSONAL, 100_000); services.db.data().setBudget(BudgetEntity(BudgetEntity.OVERALL, 500_000, 1)) }
        app.ui.setHideAmounts(true); wait("••••")
        fun clean(where: String) { ui.waitForIdle(); val shown = ui.onAllNodes(SemanticsMatcher("any") { true }, useUnmergedTree = true).fetchSemanticsNodes().flatMap { n ->
            n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }.filter { Regex("Rs\\. ?\\d|\\d,\\d{3}").containsMatchIn(it) }; assertEquals(where, emptyList<String>(), shown) }
        clean("Home"); for (t in listOf("Activity", "Wallets", "Insights")) { tab(t); clean(t) }
        tab("Wallets"); reveal("Ali"); tap("Ali"); clean("Person"); tap("Paid back to me"); wait("Received in"); clean("Paid back to me"); close(); open(); app.ui.setHideAmounts(true)
        post(EntryCommand.Expense(account("Bank"), 77_700, "food"), "Secret"); openMore("Refund"); wait("Received in"); ui.onNode(hasText("Which expense?") and hasClickAction()).performScrollTo().performClick(); wait("Secret"); clean("Refund list")
    }
    @Test fun chartShowsAndSwitchesMonths() {
        val last = LocalDate.now().withDayOfMonth(1).minusMonths(1); post(EntryCommand.Income(account("Cash"), 4_321_000, "income.salary"), "Old pay", last)
        tab("Insights"); wait("Month by month"); val name = last.format(DateTimeFormatter.ofPattern("MMMM yyyy"))
        ui.onNode(hasContentDescription("$name. Income Rs. 43,210. Personal spending Rs. 0.")).performClick().assertIsSelected(); wait(name); wait("Rs. 43,210")
    }
    @Test fun categoriesThemeAndMonthStart() {
        icon("Settings"); pick("Appearance", "Dark"); pick("Month starts on day", "25"); pick("Appearance", "Light"); ui.onNodeWithText("Categories").performScrollTo().performClick()
        tap("Add category"); type("Name", "Pets"); save(); reveal("Pets"); wait("Pets"); icon("Back"); icon("Back"); wait("25 "); expense("60", "Cat food", "Pets"); assertEquals(9_994_000, balance("Bank"))
    }
    @Test fun rotationKeepsWhatWasTyped() {
        openAdd("Expense"); type("Amount", "123.45"); type("Title (optional)", "Half done")
        activity.onActivity { it.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }; wait("Half done"); wait("123.45")
        activity.onActivity { it.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }; wait("Half done"); wait("123.45")
    }
}
