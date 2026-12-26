package com.example.hisaabkitaab

import android.content.Context
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.core.content.edit
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.example.hisaabkitaab.app.*
import com.example.hisaabkitaab.data.repository.CommandResult
import com.example.hisaabkitaab.domain.ledger.AccountKind
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import java.time.LocalDate

/** Drives the real screens against the real encrypted database, starting from two accounts. Wipes app data. */
@OptIn(ExperimentalTestApi::class)
abstract class ScreenTest {
    @get:Rule val ui = createEmptyComposeRule()
    protected val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as HisaabApp
    protected lateinit var services: LedgerServices
    protected lateinit var activity: ActivityScenario<MainActivity>

    @Before fun open() {
        runBlocking {
            app.deleteEverything()
            services = (app.open() as OpenResult.Ready).services
            services.ledger.createAccount("Bank", AccountKind.BANK, 10_000_000, LocalDate.now()) as CommandResult.Success
            services.ledger.createAccount("Cash", AccountKind.CASH, 0, LocalDate.now()) as CommandResult.Success
        }
        app.getSharedPreferences("ui", Context.MODE_PRIVATE).edit(commit = true) { putBoolean("onboarded", true) }
        activity = ActivityScenario.launch(MainActivity::class.java)
    }
    @After fun close() { activity.close(); runBlocking { app.deleteEverything() } }

    protected fun wait(t: String) = ui.waitUntilAtLeastOneExists(hasText(t, substring = true), 15_000)
    protected fun gone(t: String) = ui.waitUntilDoesNotExist(hasText(t, substring = true), 15_000)
    protected fun tap(t: String) { wait(t); ui.onAllNodes(hasText(t) and hasClickAction()).onLast().performClick(); ui.waitForIdle() }
    protected fun icon(t: String) { ui.waitUntilAtLeastOneExists(hasContentDescription(t), 15_000); ui.onAllNodes(hasContentDescription(t) and hasClickAction()).onLast().performClick(); ui.waitForIdle() }
    /** Switches tab and insists that it worked. */
    protected fun tab(t: String) { wait(t); val item = hasText(t) and isSelectable() and !hasAnyAncestor(isPopup()); ui.onNode(item).performClick(); ui.waitForIdle(); ui.onNode(item).assertIsSelected() }
    /** The message bar covers the bottom of a list, exactly where the add buttons are. */
    protected fun messageGone() { wait("Undo"); ui.mainClock.advanceTimeBy(11_000); gone("Undo") }
    /** Scrolls the list on screen until [t] is there. */
    protected fun reveal(t: String) { ui.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText(t, substring = true)) }
    /** Scrolls to a row that can be tapped, not to a sentence that mentions it. */
    protected fun revealRow(t: String) { ui.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText(t) and hasClickAction()); ui.waitForIdle() }
    protected fun field(label: String) = ui.onNode(hasText(label) and hasSetTextAction())
    protected fun type(label: String, text: String) { ui.waitUntilAtLeastOneExists(hasText(label) and hasSetTextAction(), 10_000)
        runCatching { field(label).performScrollTo() }; field(label).performTextReplacement(text) }
    protected fun pick(label: String, option: String) {
        ui.onNode(hasText(label) and hasClickAction()).performScrollTo().press()
        ui.waitUntilAtLeastOneExists(hasText(option) and hasAnyAncestor(isPopup()), 5_000)
        ui.onNode(hasText(option) and hasClickAction() and hasAnyAncestor(isPopup())).performScrollTo().press(); ui.waitUntilDoesNotExist(isPopup(), 5_000)
    }
    /** Pressed directly, because the keyboard sliding in moves these while a tap by position is on its way. */
    protected fun SemanticsNodeInteraction.press() { performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) }
    protected fun save() = ui.onNodeWithText("Save").press()
    /** Home adds from its own buttons, the other tabs from Add. */
    protected fun startAdd() { startPanel(); tap("Details") }
    /** Stops at the compact panel. */
    protected fun startPanel() { val add = hasContentDescription("Add") and hasClickAction(); val home = hasText("Expense") and hasClickAction()
        ui.waitUntil(15_000) { ui.onAllNodes(add or home).fetchSemanticsNodes().isNotEmpty() }; ui.onAllNodes(add or home).onFirst().performClick(); ui.waitForIdle() }
    protected fun openAdd(type: String) { startAdd(); wait("Title (optional)"); ui.onNode(hasText(type) and isSelectable() and !hasAnyAncestor(isPopup())).press() }
    protected fun openMore(kind: String) { startAdd(); wait("Title (optional)"); ui.onNode(hasText(kind) and hasClickAction()).press(); ui.waitForIdle() }
    protected fun saved() {
        save()
        try { ui.waitUntilDoesNotExist(hasText("Title (optional)"), 10_000) } catch (e: ComposeTimeoutException) { throw AssertionError("The form stayed open showing: " + shown(), e) }
    }
    protected fun shown() = ui.onAllNodes(SemanticsMatcher("any") { true }).fetchSemanticsNodes().flatMap { n ->
        n.config.getOrNull(SemanticsProperties.EditableText)?.text?.let { listOf("[$it]") } ?: n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } }
    protected fun expense(amount: String, title: String, category: String = "Groceries") { openAdd("Expense"); type("Amount", amount); pick("Paid from", "Bank"); pick("Category", category); type("Title (optional)", title); saved() }
    protected fun balance(name: String) = runBlocking { services.db.ledger().balances().first().single { it.name == name }.balanceMinor }
}
