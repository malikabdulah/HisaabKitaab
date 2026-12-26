package com.example.hisaabkitaab.domain.scale

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tanh

enum class Side { INCOME, SPENDING }

/** One entry on the scale. */
data class Weight(val id: String, val side: Side, val minor: Long)

/** An amount being typed. With an [editing] id it stands in for that entry instead of adding to it. */
data class Draft(val side: Side, val minor: Long, val editing: String? = null)

/** A weight as drawn. Lengths are in the drawing's own units, which are dp on a 360 dp wide phone. */
class Layer internal constructor(val key: String, var height: Float, var lift: Float, var alpha: Float) {
    internal var target = 0f
    internal var fall = 0f
    var ghost = false; internal set
    var leaving = false; internal set
}

/**
 * A shop scale that weighs income against spending. Only for drawing: exact figures always come from the ledger.
 *
 * The beam is a damped spring, the pans swing from it, and new weights drop onto their pan.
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
    private val seen = mutableSetOf<String>()
    /** Entries that arrived while looking, in order. They stay on top of the pile where they landed. */
    private val fresh = mutableListOf<String>()

    fun layers(side: Side): List<Layer> = piles[side.ordinal]
    fun swing(side: Side) = swing[side.ordinal]

    /** Puts [weights] on the pans. Hidden amounts leave it level and empty, so the picture gives nothing away. */
    fun load(period: Any, weights: List<Weight>, draft: Draft?, hidden: Boolean) {
        val first = this.period != period
        if (first) { this.period = period; piles.forEach { it.clear() }; seen.clear(); fresh.clear() }
        val ids = weights.mapTo(mutableSetOf()) { it.id }
        val arrived = if (first) emptyList() else weights.filter { it.id !in seen }
        fresh.retainAll(ids); arrived.forEach { if (it.id !in fresh) fresh += it.id }
        seen.clear(); seen += ids

        val shown = weights.map { if (draft?.editing == it.id) it.copy(minor = draft.minor) else it } +
            listOfNotNull(draft?.takeIf { it.editing == null && it.minor > 0 }?.let { Weight(DRAFT, it.side, it.minor) })
        val totals = Side.entries.map { s -> max(0L, shown.filter { it.side == s }.sumOf { it.minor }) }
        val heavier = max(totals[0], totals[1])
        goal = if (hidden || heavier == 0L) 0f else TILT * tanh(1.7f * ((totals[1] - totals[0]).toDouble() / heavier).toFloat())

        for (side in Side.entries) {
            val pile = piles[side.ordinal]
            val mine = shown.filter { it.side == side && it.minor > 0 }
            // Refunds take weight off the whole pan, so the pile is as tall as the total and not as the sum of its parts.
            val sum = mine.sumOf { it.minor }
            val unit = if (hidden || sum == 0L) 0.0 else TALLEST / max(heavier, FLOOR).toDouble() * totals[side.ordinal] / sum
            val ghostId = draft?.takeIf { it.side == side }?.let { it.editing ?: DRAFT }

            // What was being typed has just been saved, so its outline becomes the weight rather than a second one falling.
            val landed = arrived.singleOrNull { it.side == side && it.minor > 0 }
            if (landed != null && ghostId == null) pile.find { it.ghost && !it.leaving }?.let { g ->
                pile[pile.indexOf(g)] = Layer(landed.id, g.height, 0f, 1f)
                speed += sign(side) * min(40f, 14f + landed.minor * 6e-6f)
            }

            val (own, usual) = mine.partition { it.id in fresh || it.id == ghostId }
            val (tiny, big) = usual.sortedByDescending { it.minor }.partition { it.minor * unit < SMALLEST }
            // Entries too light to see are drawn as one weight, so the pile never looks heavier than it is.
            val want = buildList {
                big.forEach { add(it.id to it.minor * unit) }
                if (tiny.size == 1) add(tiny[0].id to tiny[0].minor * unit) else if (tiny.isNotEmpty()) add(REST to tiny.sumOf { it.minor } * unit)
                own.sortedBy { if (it.id == DRAFT) Int.MAX_VALUE else fresh.indexOf(it.id) }.forEach { add(it.id to if (hidden) 0.0 else max(2.0, it.minor * unit)) }
            }
            val keys = want.mapTo(mutableSetOf()) { it.first }
            val old = pile.toList()
            pile.clear()
            want.forEach { (key, h) ->
                val drops = arrived.any { it.id == key }
                val layer = old.find { it.key == key && !it.leaving }
                    ?: if (drops && !hidden) Layer(key, h.toFloat(), 74f, 0f) else Layer(key, 0f, 0f, 1f)
                layer.target = h.toFloat(); layer.ghost = key == ghostId
                pile += layer
            }
            old.filter { it.leaving || it.key !in keys }.forEach { it.leaving = true; it.target = it.height; pile += it }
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
                    l.lift += 260 * dt; l.alpha -= 5 * dt; busy = true
                    if (l.alpha <= 0) each.remove()
                    continue
                }
                if (l.alpha < 1) { l.alpha = min(1f, l.alpha + 7 * dt); busy = true }
                l.height += (l.target - l.height) * min(1f, 14 * dt)
                if (abs(l.target - l.height) > .05f) busy = true else l.height = l.target
                if (l.lift > 0) {
                    l.fall += 1500 * dt; l.lift -= l.fall * dt; busy = true
                    if (l.lift <= 0) { l.lift = 0f; l.fall = 0f; speed += sign(side) * min(46f, 16 + l.height * 1.1f) }
                }
            }
        }
        return busy
    }

    /** Straight to the resting position, for people who turned animations off. */
    fun settle() {
        angle = goal; speed = 0f; swing.fill(0f); swingSpeed.fill(0f)
        piles.forEach { p -> p.removeAll { it.leaving }; p.forEach { it.height = it.target; it.lift = 0f; it.fall = 0f; it.alpha = 1f } }
    }

    private fun sign(side: Side) = if (side == Side.SPENDING) 1f else -1f

    companion object {
        const val DRAFT = "draft"
        const val REST = "rest"
        private const val TILT = 12.5f
        private const val TALLEST = 66.0
        private const val SMALLEST = 2.2
        /** Below this a month's pile is drawn low, so a few small entries do not look like a fortune. */
        private const val FLOOR = 2_000_000L
    }
}
