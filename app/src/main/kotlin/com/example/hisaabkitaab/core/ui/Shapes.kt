package com.example.hisaabkitaab.core.ui

import androidx.compose.foundation.shape.GenericShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import kotlin.math.hypot
import kotlin.math.min

/** Joins [points] with the corners eased by [radius], so an edge never comes to a sharp point. */
fun Path.softPolygon(points: List<Offset>, radius: Float) {
    points.forEachIndexed { i, p ->
        val before = points[(i + points.size - 1) % points.size]; val after = points[(i + 1) % points.size]
        fun towards(q: Offset): Offset { val d = hypot(q.x - p.x, q.y - p.y); val t = if (d == 0f) 0f else min(radius, d / 2) / d; return Offset(p.x + (q.x - p.x) * t, p.y + (q.y - p.y) * t) }
        val a = towards(before); val b = towards(after)
        if (i == 0) moveTo(a.x, a.y) else lineTo(a.x, a.y)
        quadraticTo(p.x, p.y, b.x, b.y)
    }
    close()
}

/** Six-sided, like a shopkeeper's iron weight. Used wherever something is weighed or added to the scale. */
val WeightShape: Shape = GenericShape { s, _ ->
    val w = s.width; val h = s.height
    softPolygon(listOf(Offset(w * .25f, 0f), Offset(w * .75f, 0f), Offset(w, h / 2), Offset(w * .75f, h), Offset(w * .25f, h), Offset(0f, h / 2)), min(w, h) * .1f)
}
