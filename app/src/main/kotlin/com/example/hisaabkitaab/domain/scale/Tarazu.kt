package com.example.hisaabkitaab.domain.scale

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tanh

enum class Side { INCOME, SPENDING }

/** One entry on the scale. Entries of the same [group] stand on the pan as a single weight. */
data class Weight(val id: String, val side: Side, val minor: Long, val group: String = id)

/** An amount being typed. With an [editing] id it stands in for that entry instead of adding to it. */
data class Draft(val side: Side, val minor: Long, val editing: String? = null)

/** A weight as drawn. Lengths are in the drawing's own units, which are dp on a 360 dp wide phone. */
class Layer internal constructor(val key: String, var height: Float, /** Height above the pan. */ var base: Float, /** Extra height while falling or leaving. */ var lift: Float, var alpha: Float) {
    internal var target = 0f
    internal var targetBase = 0f
    internal var fall = 0f
    var ghost = false; internal set
    var leaving = false; internal set
}

/**
 * A shop scale that weighs income against spending. Only for drawing: exact figures always come from the ledger.
 *
 * Stacking: one weight per group, the heaviest at the bottom, each as tall as its share of the heavier side.
 * Groups too light to see share one weight. A new entry lands on top, rests, then joins its group, and the
 * pile slides into its new order. The beam is a damped spring and the pans swing from it.
 */
class Tarazu {
    /** Degrees; positive leans towards spending. */
    var angle = 0f; private set
    private var speed = 0f
    var goal = 0f; private set
    private val swing = FloatArray(2)
    private val swingSpeed = FloatArray(2)
    private val piles = Array(2) { mutableListOf<Layer>() }
    private var period: Any? = null
    private var weights = emptyList<Weight>()
    private var draft: Draft? = null
    private var hidden = false
    private val seen = mutableSetOf<String>()
    /** Entries still on top of the pile, with the time each has left before it joins its group. */
    private val guests = LinkedHashMap<String, Float>()

    fun layers(side: Side): List<Layer> = piles[side.ordinal]
    fun swing(side: Side) = swing[side.ordinal]

    /** Puts [weights] on the pans. Hidden amounts leave it level and empty, so the picture gives nothing away. */
    fun load(period: Any, weights: List<Weight>, draft: Draft?, hidden: Boolean) {
        val first = this.period != period
        if (first) { this.period = period; piles.forEach { it.clear() }; seen.clear(); guests.clear() }
        val arrived = if (first || hidden) emptyList() else weights.filter { it.id !in seen && it.minor > 0 }
        val ids = weights.mapTo(HashSet()) { it.id }
        guests.keys.retainAll(ids); arrived.forEach { guests[it.id] = REST }
        seen.clear(); seen += ids
        this.weights = weights; this.draft = draft; this.hidden = hidden

        // What was being typed has just been saved, so its outline becomes the weight rather than a second one falling.
        for (side in Side.entries) {
            val landed = arrived.singleOrNull { it.side == side } ?: continue
            if (draft?.side == side) continue
            val pile = piles[side.ordinal]
            val g = pile.indexOfFirst { it.ghost && !it.leaving }
            if (g >= 0) { pile[g] = Layer(landed.id, pile[g].height, pile[g].base, 0f, 1f); speed += sign(side) * min(40f, 14f + landed.minor * 6e-6f) }
        }
        arrange(arrived.mapTo(HashSet()) { it.id })
    }

    private fun arrange(dropping: Set<String> = emptySet()) {
        val shown = weights.map { if (draft?.editing == it.id) it.copy(minor = draft!!.minor) else it }
        val extra = draft?.takeIf { it.editing == null && it.minor > 0 }
        val totals = Side.entries.map { s -> max(0L, shown.filter { it.side == s }.sumOf { it.minor } + (extra?.takeIf { it.side == s }?.minor ?: 0L)) }
        val heavier = max(totals[0], totals[1])
        goal = if (hidden || heavier == 0L) 0f else TILT * tanh(1.7f * ((totals[1] - totals[0]).toDouble() / heavier).toFloat())

        for (side in Side.entries) {
            val pile = piles[side.ordinal]
            val ghostId = draft?.takeIf { it.side == side }?.let { it.editing ?: DRAFT }
            val mine = shown.filter { it.side == side }
            val (own, settled) = mine.partition { it.id == ghostId || it.id in guests }
            // A refund lightens its own group first. If a group ends up below zero, the rest of the pan carries it.
            val groups = settled.groupBy { it.group }.mapValues { (_, l) -> l.sumOf { it.minor } }.filterValues { it > 0 }
            val top = own.filter { it.minor > 0 }.map { it.id to it.minor } + listOfNotNull(extra?.takeIf { it.side == side }?.let { DRAFT to it.minor })
            val sum = groups.values.sum() + top.sumOf { it.second }
            val unit = if (hidden || sum == 0L) 0.0 else TALLEST / max(heavier, FLOOR).toDouble() * totals[side.ordinal] / sum
            val (light, heavy) = groups.toList().partition { it.second * unit < SMALLEST }
            val standing = heavy.map { (g, v) -> g to v * unit } + when {
                light.isEmpty() -> emptyList()
                light.size == 1 -> listOf(light[0].first to light[0].second * unit)
                else -> listOf(OTHERS to light.sumOf { it.second } * unit)
            }
            val want = standing.sortedWith(compareByDescending<Pair<String, Double>> { it.second }.thenBy { it.first }) +
                top.sortedBy { (id, _) -> if (id == DRAFT) Int.MAX_VALUE else guests.keys.indexOf(id) }.map { (id, v) -> id to if (hidden) 0.0 else max(2.0, v * unit) }

            val keys = want.mapTo(HashSet()) { it.first }
            val old = pile.toList()
            pile.clear()
            var base = 0f
            want.forEach { (key, h) ->
                val layer = old.find { it.key == key && !it.leaving }
                    ?: if (key in dropping && !hidden) Layer(key, h.toFloat(), base, 74f, 0f) else Layer(key, 0f, base, 0f, 1f)
                layer.target = h.toFloat(); layer.targetBase = base; layer.ghost = key == ghostId
                base += h.toFloat(); pile += layer
            }
            old.filter { it.leaving || it.key !in keys }.forEach { it.leaving = true; pile += it }
        }
    }

    /** Moves everything on by [seconds]. False once it is all at rest. */
    fun step(seconds: Float): Boolean {
        var busy = false
        var left = min(seconds, .05f)
        while (left > 0f) { busy = tick(min(left, 1 / 120f)); left -= 1 / 120f }
        return busy
    }

    private fun tick(dt: Float): Boolean {
        val pull = -62 * (angle - goal) - 6.2f * speed
        speed += pull * dt; angle += speed * dt
        var busy = abs(speed) > .02f || abs(angle - goal) > .01f
        for (side in Side.entries) {
            val i = side.ordinal
            swingSpeed[i] += (-78 * swing[i] - 5 * swingSpeed[i] - sign(side) * pull * .16f) * dt
            swing[i] += swingSpeed[i] * dt
            if (abs(swingSpeed[i]) > .02f || abs(swing[i]) > .02f) busy = true
            val each = piles[i].iterator()
            while (each.hasNext()) {
                val l = each.next()
                if (l.leaving) {
                    // One that joined its group fades where it stands; one that was removed lifts away.
                    if (l.key in joined) l.alpha -= 7 * dt else { l.lift += 260 * dt; l.alpha -= 5 * dt }
                    busy = true
                    if (l.alpha <= 0) each.remove()
                    continue
                }
                if (l.alpha < 1) { l.alpha = min(1f, l.alpha + 7 * dt); busy = true }
                val ease = min(1f, 14 * dt)
                l.height += (l.target - l.height) * ease; l.base += (l.targetBase - l.base) * ease
                if (abs(l.target - l.height) > .05f || abs(l.targetBase - l.base) > .05f) busy = true else { l.height = l.target; l.base = l.targetBase }
                if (l.lift > 0) {
                    l.fall += 1500 * dt; l.lift -= l.fall * dt; busy = true
                    if (l.lift <= 0) { l.lift = 0f; l.fall = 0f; speed += sign(side) * min(46f, 16 + l.height * 1.1f) }
                }
            }
        }
        if (guests.isNotEmpty()) {
            busy = true
            guests.keys.toList().forEach { guests[it] = guests.getValue(it) - dt }
            val ready = guests.filterValues { it <= 0 }.keys.toList()
            if (ready.isNotEmpty()) { guests.keys.removeAll(ready.toSet()); joined.clear(); joined += ready; arrange() }
        }
        return busy
    }
    private val joined = mutableSetOf<String>()

    /** Straight to the resting position, for people who turned animations off. */
    fun settle() {
        guests.clear(); arrange()
        angle = goal; speed = 0f; swing.fill(0f); swingSpeed.fill(0f)
        piles.forEach { p -> p.removeAll { it.leaving }; p.forEach { it.height = it.target; it.base = it.targetBase; it.lift = 0f; it.fall = 0f; it.alpha = 1f } }
    }

    private fun sign(side: Side) = if (side == Side.SPENDING) 1f else -1f

    companion object {
        const val DRAFT = "\u0000draft"
        const val OTHERS = "\u0000others"
        private const val TILT = 12.5f
        private const val TALLEST = 66.0
        /** A weight thinner than this cannot be told apart from its neighbours. */
        private const val SMALLEST = 4.5
        /** How long a new entry stands on its own before it joins its group. */
        private const val REST = 1.1f
        /** Below this a month's pile is drawn low, so a few small entries do not look like a fortune. */
        private const val FLOOR = 2_000_000L
    }
}
