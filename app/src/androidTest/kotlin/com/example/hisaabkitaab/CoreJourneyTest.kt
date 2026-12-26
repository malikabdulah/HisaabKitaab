package com.example.hisaabkitaab

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.hisaabkitaab.app.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** M1 exit journey through the real UI and encrypted database. Requires cleared app data. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class CoreJourneyTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    /** Pressed directly: with the keyboard open the form moves, and a tap by position can miss. */
    private fun SemanticsNodeInteraction.press() { performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) }
    private fun waitText(t: String) = ui.waitUntilAtLeastOneExists(hasText(t, substring = true), 15_000)
    private fun tap(t: String) { waitText(t); ui.onAllNodes(hasText(t) and hasClickAction()).onLast().press() }
    private fun field(label: String) = ui.onNode(hasText(label) and hasSetTextAction())
    private fun pick(label: String, option: String) {
        ui.onNode(hasText(label) and hasClickAction()).performScrollTo().press()
        ui.waitUntilAtLeastOneExists(hasText(option) and hasAnyAncestor(isPopup()), 5_000)
        ui.onNode(hasText(option) and hasClickAction() and hasAnyAncestor(isPopup())).performScrollTo().press()
        ui.waitUntilDoesNotExist(isPopup(), 5_000)
    }
    private fun account(kind: String, name: String, balance: String) {
        pick("Type", kind); field("Name").performTextReplacement(name)
        ui.onNode(hasSetTextAction() and (hasText("Balance now") or hasText("Amount owed now"))).performTextInput(balance)
        ui.onAllNodes(hasText("Add account") and hasClickAction()).onLast().performScrollTo().press()
    }
    private fun entry(type: String, amount: String, from: String, second: Pair<String, String>, fromLabel: String) {
        val add = hasContentDescription("Add") and hasClickAction(); ui.waitUntilAtLeastOneExists(add, 15_000); ui.onNode(add).press(); waitText("Details"); ui.onNode(hasText("Details") and hasClickAction()).press(); waitText("Title (optional)")
        ui.onNode(hasText(type) and isSelectable() and !hasAnyAncestor(isPopup())).performClick()
        field("Amount").performTextInput(amount); pick(fromLabel, from); pick(second.first, second.second)
        ui.onNodeWithText("Save").press()
        ui.waitUntilDoesNotExist(hasText("Title (optional)"), 10_000)
    }

    @Test fun accountsSpendingTransferAndCardRepayment() {
        tap("Get started"); account("Bank", "Test Bank", "20000")
        tap("Wallets"); tap("Add account"); account("Credit card", "Test Card", ""); waitText("Test Card")
        tap("Add account"); waitText("Balance now"); field("Name").performTextReplacement("Pocket")
        ui.onAllNodes(hasText("Add account") and hasClickAction()).onLast().performScrollTo().press(); waitText("Pocket")
        entry("Expense", "1200", "Test Bank", "Category" to "Groceries", "Paid from")
        entry("Transfer", "5000", "Test Bank", "To" to "Pocket", "From")
        entry("Expense", "3000", "Test Card", "Category" to "Shopping", "Paid from")
        entry("Transfer", "3000", "Test Bank", "To" to "Test Card", "From")
        // Lists leave out "Rs."; screen readers still hear it.
        for (t in listOf("Rs. 10,800", "Rs. 5,000")) ui.waitUntilAtLeastOneExists(hasContentDescription(t), 15_000)
        tap("Home"); waitText("Rs. 15,800"); ui.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Rs. 4,200")); waitText("Rs. 4,200")
    }
}
