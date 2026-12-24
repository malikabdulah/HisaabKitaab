package com.example.hisaabkitaab

import com.example.hisaabkitaab.core.money.Money
import com.example.hisaabkitaab.feature.ChartScale
import org.junit.Assert.*
import org.junit.Test

class ChartScaleTest {
    @Test fun topAlwaysCoversTheTallestBar() {
        mapOf(0L to 1_000L, 1L to 1_000L, 1_001L to 2_000L, 2_100L to 2_500L, 2_501L to 5_000L, 11_850_000L to 20_000_000L).forEach { (max, top) -> assertEquals("$max", top, ChartScale.top(max)) }
        listOf(999L, 123_456_789L, Money.MAX_MINOR, Money.MAX_MINOR * 1_000, Long.MAX_VALUE / 2, Long.MAX_VALUE).forEach { assertTrue("$it", ChartScale.top(it) >= it) }
    }
    @Test fun axisLabelsAreShortAndExact() {
        mapOf(0L to "0", 50_000L to "500", 100_000L to "1K", 1_250_000L to "12.5K", 125_000L to "1.25K", 25_000_000L to "250K", 100_000_000L to "1M", 1_000_000_000_000L to "10B").forEach { (v, t) -> assertEquals(t, ChartScale.label(v)) }
    }
}
