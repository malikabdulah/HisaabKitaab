package com.example.hisaabkitaab

import com.example.hisaabkitaab.domain.scale.*
import org.junit.Assert.*
import org.junit.Test

class TarazuTest {
    private val pay = Weight("pay", Side.INCOME, 9_500_000)
    private val rent = Weight("rent", Side.SPENDING, 3_500_000)
    private fun run(t: Tarazu): Int { var n = 0; while (t.step(1 / 60f)) { n++; check(n < 2000) { "never came to rest" } }; return n }
    private fun tall(t: Tarazu, s: Side) = t.layers(s).sumOf { it.height.toDouble() }

    @Test fun leansTowardsTheHeavierSideAndComesToRest() {
        val t = Tarazu(); t.load(1, listOf(pay, rent), null, false); run(t)
        assertTrue(t.angle < -3); assertEquals(t.goal, t.angle, .02f)
        t.load(1, listOf(pay, rent, Weight("car", Side.SPENDING, 20_000_000)), null, false); run(t)
        assertTrue(t.angle > 3)
    }
    @Test fun levelWhenEvenOrEmpty() {
        val t = Tarazu(); t.load(1, emptyList(), null, false); run(t); assertEquals(0f, t.angle, .02f)
        t.load(1, listOf(pay, rent.copy(minor = pay.minor)), null, false); run(t); assertEquals(0f, t.angle, .02f)
    }
    @Test fun hiddenAmountsGiveNothingAway() {
        val t = Tarazu(); t.load(1, listOf(pay, rent), null, false); run(t)
        t.load(1, listOf(pay, rent), null, true); run(t)
        assertEquals(0f, t.angle, .02f); assertEquals(0.0, tall(t, Side.INCOME) + tall(t, Side.SPENDING), .01)
        // Something saved while hidden must not drop onto the scale either.
        t.load(1, listOf(pay, rent, Weight("new", Side.SPENDING, 9_000_000)), null, true)
        assertTrue(t.layers(Side.SPENDING).all { it.height < .05f && it.lift == 0f }); run(t); assertEquals(0f, t.angle, .02f)
    }
    @Test fun typingShowsAGhostThatBecomesTheSavedWeight() {
        val t = Tarazu(); t.load(1, listOf(pay, rent), null, false); run(t); val before = t.angle
        t.load(1, listOf(pay, rent), Draft(Side.SPENDING, 4_200_000), false); run(t)
        assertTrue(t.angle > before); assertEquals(1, t.layers(Side.SPENDING).count { it.ghost })
        t.load(1, listOf(pay, rent, Weight("new", Side.SPENDING, 4_200_000)), null, false)
        assertEquals(2, t.layers(Side.SPENDING).size); assertTrue(t.layers(Side.SPENDING).none { it.ghost || it.lift > 0 }); run(t)
        t.load(1, listOf(pay, rent), null, false); run(t); assertEquals(before, t.angle, .05f) // Undone
    }
    @Test fun cancellingRemovesTheGhost() {
        val t = Tarazu(); t.load(1, listOf(pay, rent), null, false); run(t); val before = t.angle
        t.load(1, listOf(pay, rent), Draft(Side.INCOME, 1_000_000), false); run(t)
        t.load(1, listOf(pay, rent), null, false); run(t)
        assertEquals(1, t.layers(Side.INCOME).size); assertEquals(before, t.angle, .05f)
    }
    @Test fun editingStandsInForTheEntry() {
        val t = Tarazu(); t.load(1, listOf(pay, rent), Draft(Side.SPENDING, 9_500_000, "rent"), false); run(t)
        assertEquals(0f, t.angle, .02f); assertEquals(1, t.layers(Side.SPENDING).size)
        t.load(1, listOf(pay, Weight("rent2", Side.SPENDING, 9_500_000)), null, false); run(t) // A correction is a new entry
        assertEquals(listOf("rent2"), t.layers(Side.SPENDING).map { it.key })
    }
    @Test fun manySmallEntriesAreOneWeight() {
        val t = Tarazu(); t.load(1, listOf(pay, rent) + (1..400).map { Weight("s$it", Side.SPENDING, 5_000) }, null, false); run(t)
        assertEquals(listOf("rent", Tarazu.REST), t.layers(Side.SPENDING).map { it.key })
        assertEquals(66.0 * 5_500_000 / 9_500_000, tall(t, Side.SPENDING), .2)
    }
    @Test fun refundsTakeWeightOff() {
        val t = Tarazu(); t.load(1, listOf(pay, rent, Weight("back", Side.SPENDING, -1_500_000)), null, false); run(t)
        assertEquals(66.0 * 2_000_000 / 9_500_000, tall(t, Side.SPENDING), .2)
        t.load(2, listOf(Weight("back", Side.SPENDING, -1_500_000)), null, false); run(t)
        assertEquals(0.0, tall(t, Side.SPENDING), .01); assertEquals(0f, t.angle, .02f)
    }
    @Test fun anotherMonthStartsClean() {
        val t = Tarazu(); t.load(1, listOf(pay, rent), null, false); run(t)
        t.load(2, listOf(Weight("old", Side.SPENDING, 8_000_000)), null, false); run(t)
        assertTrue(t.layers(Side.INCOME).isEmpty()); assertTrue(t.angle > 10)
    }
    @Test fun settleIsInstantAndMatchesRunning() {
        val a = Tarazu(); val b = Tarazu(); listOf(a, b).forEach { it.load(1, listOf(pay, rent), null, false) }
        a.settle(); assertFalse(a.step(1 / 60f)); run(b); assertEquals(a.angle, b.angle, .02f)
        assertEquals(tall(a, Side.INCOME), tall(b, Side.INCOME), .1)
    }
}
