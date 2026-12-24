package com.example.hisaabkitaab.domain.ledger

import com.example.hisaabkitaab.core.money.Money
import com.example.hisaabkitaab.core.money.sumExact

enum class SplitMode { EQUAL, AMOUNTS, PERCENT }
data class Split(val own: Long, val others: List<Long>)

/** Exact bill splitting. Null means the inputs do not make a valid split yet. */
object SplitCalculator {
    /** [values] holds one amount or percentage per other person; the user's own share is the remainder. */
    fun split(total: Long, people: Int, mode: SplitMode, includeMe: Boolean = true, values: List<String> = emptyList()): Split? {
        if (total !in 1..Money.MAX_MINOR || people < 1) return null
        fun parsed() = values.takeIf { it.size == people }?.map { (Money.parse(it) as? Money.ParseResult.Ok)?.minor ?: return null }
        val result = when (mode) {
            SplitMode.EQUAL -> if (includeMe) Money.splitEqually(total, people + 1).let { Split(it[0], it.drop(1)) } else Split(0, Money.splitEqually(total, people))
            SplitMode.AMOUNTS -> { val v = parsed() ?: return null; Split(total - v.sumExact(), v) }
            SplitMode.PERCENT -> { // Two decimals of a percent are exactly basis points.
                val v = parsed() ?: return null
                val sum = v.sumExact()
                if (sum > 10_000) return null
                Money.splitByBasisPoints(total, listOf((10_000 - sum).toInt()) + v.map { it.toInt() }).let { Split(it[0], it.drop(1)) }
            }
        }
        return result.takeIf { it.own >= 0 && it.others.all { o -> o > 0 } }
    }
}
