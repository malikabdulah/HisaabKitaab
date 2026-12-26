package com.example.hisaabkitaab

import com.example.hisaabkitaab.core.money.Money
import com.example.hisaabkitaab.feature.AmountKeys
import org.junit.Assert.*
import org.junit.Test

class AmountKeysTest {
    private fun type(keys: String) = keys.fold("") { t, k -> AmountKeys.press(t, k) }

    @Test fun buildsAmounts() {
        assertEquals("650", type("650")); assertEquals("0.5", type(".5")); assertEquals("7", type("007")); assertEquals("0.05", type("0.05"))
        assertEquals("12.34", type("12.3.456")); assertEquals("6", type("65<")); assertEquals("", type("<<")); assertEquals("12", type("12x"))
    }
    @Test fun showsCommas() {
        assertEquals("1,234,567.8", AmountKeys.shown("1234567.8")); assertEquals("999", AmountKeys.shown("999")); assertEquals("0.", AmountKeys.shown("0.")); assertEquals("", AmountKeys.shown(""))
    }
    /** Whatever is pressed, the amount is either right to the paisa or refused, never misread. */
    @Test fun everyResultIsReadExactly() {
        listOf("650" to 65_000L, "1234.5" to 123_450L, ".05" to 5L, "99." to 9_900L).forEach { (keys, minor) -> assertEquals(keys, minor, (Money.parse(type(keys)) as Money.ParseResult.Ok).minor) }
        assertTrue(Money.parse(type("0")) is Money.ParseResult.Invalid); assertTrue(Money.parse(type("9".repeat(40))) is Money.ParseResult.Invalid)
    }
}
