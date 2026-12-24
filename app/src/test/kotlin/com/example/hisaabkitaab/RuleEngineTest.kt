package com.example.hisaabkitaab

import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.data.local.RuleField.*
import org.junit.Assert.*
import org.junit.Test

class RuleEngineTest {
    private var n = 0L
    private fun rule(m: String?, cat: String? = null, prefix: Boolean = false, f: RuleEntity.() -> RuleEntity = { this }) = RuleEntity("r${n}", m, prefix, categoryId = cat, createdAt = n++).f()
    private fun input(m: String?, income: Boolean? = false, amount: Long? = 500, hint: String? = null, source: String? = null) = RuleInput(m, income, amount, hint, source)
    private fun cat(rules: List<RuleEntity>, i: RuleInput) = RuleEngine.suggest(rules, i)[CATEGORY]

    @Test fun normalizes() {
        assertEquals("cafe xyz", RuleEngine.normalize("  CAFE-XYZ  #1234 ")); assertEquals("k2 store", RuleEngine.normalize("K2 Store")); assertEquals("", RuleEngine.normalize("12-34"))
        assertTrue(RuleEngine.normalize("a".repeat(100_000)).length <= 200)
    }
    @Test fun prefixesStopAtWords() {
        val r = listOf(rule("car", "transport", prefix = true)); assertEquals("transport", cat(r, input("Car Wash"))); assertNull(cat(r, input("Careem"))); assertNull(cat(listOf(rule("car", "x")), input("Car Wash")))
    }
    @Test fun moreSpecificWins() {
        val r = listOf(rule("careem", "transport", true), rule("careem food", "food", true), rule("careem food lahore", "gifts"))
        assertEquals("transport", cat(r, input("Careem Ride"))); assertEquals("food", cat(r, input("CAREEM FOOD 99 Karachi"))); assertEquals("gifts", cat(r, input("Careem Food Lahore")))
        val big = rule("shop", "travel") { copy(minMinor = 1000) }
        assertEquals("shopping", cat(listOf(rule("shop", "shopping"), big), input("shop"))); assertEquals("travel", cat(listOf(rule("shop", "shopping"), big), input("shop", amount = 1000)))
    }
    @Test fun equalRulesThatDisagreeSuggestNothing() {
        val r = RuleEngine.suggest(listOf(rule("shop", "food") { copy(title = "Shop") }, rule("shop", "travel")), input("Shop")); assertNull(r[CATEGORY]); assertEquals(setOf(CATEGORY), r.conflicts); assertEquals("Shop", r[TITLE])
        assertEquals("food", cat(listOf(rule("shop", "food"), rule("shop", "food")), input("Shop")))
    }
    @Test fun conditionsMustAllHold() {
        val hint = rule(null) { copy(accountHint = "1234", accountId = "bank", source = "app.a") }
        assertEquals("bank", RuleEngine.suggest(listOf(hint), input(null, hint = "1234", source = "app.a"))[ACCOUNT]); assertTrue(RuleEngine.suggest(listOf(hint), input(null, hint = "1234", source = "app.b")).values.isEmpty())
        assertNull(cat(listOf(rule("shop", "food") { copy(income = true) }), input("shop"))); assertNull(cat(listOf(rule("shop", "food") { copy(maxMinor = 499) }), input("shop"))); assertNull(cat(listOf(rule("shop", "food") { copy(maxMinor = 499) }), input("shop", amount = null)))
        assertNull(cat(listOf(rule("shop", "food") { copy(enabled = false) }), input("shop"))); assertNull(cat(listOf(rule(null, "food"), rule("", "food")), input("shop"))); assertFalse(rule("shop").isUsable)
    }
}
