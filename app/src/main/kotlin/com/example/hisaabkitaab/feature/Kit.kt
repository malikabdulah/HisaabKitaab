package com.example.hisaabkitaab.feature

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.example.hisaabkitaab.core.money.formatPkr
import com.example.hisaabkitaab.core.ui.*

/** The side margin of every page. */
val PageSide = 24.dp

/** Lets an item reach the screen edges inside a list that has side margins. */
fun Modifier.bleed(side: Dp = PageSide) = layout { m, c ->
    val extra = side.roundToPx() * 2; val p = m.measure(c.copy(minWidth = c.maxWidth + extra, maxWidth = c.maxWidth + extra))
    layout(c.maxWidth, c.constrainHeight(p.height)) { p.place(-extra / 2, 0) }
}

/** The coloured land at the top of a page, holding its main figure. Home is green, Wallets lilac, Insights blue. */
@Composable
fun PageIsland(color: Color, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = CompositionLocalProvider(LocalContentColor provides LocalIsland.current.ink) {
    Column(modifier.bleed().fillMaxWidth().background(color, IslandShape).padding(start = PageSide, end = PageSide, top = 36.dp, bottom = 34.dp), Arrangement.spacedBy(4.dp), content = content)
}

/** The one big figure on a page. Shrinks to fit rather than wrap. */
@Composable
fun BigFigure(text: String, modifier: Modifier = Modifier) = androidx.compose.foundation.text.BasicText(text, modifier.fillMaxWidth(),
    style = MaterialTheme.typography.displaySmall.merge(Tabular).copy(color = LocalContentColor.current, fontWeight = FontWeight.Bold, letterSpacing = (-.035).em, lineHeight = 1.1.em),
    maxLines = 1, softWrap = false, autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(20.sp, 42.sp, 1.sp))

/** A figure without "Rs.", which every figure in a list shares. Screen readers still hear it, unless amounts are hidden. */
@Composable
fun Figure(minor: Long, sign: String = "", modifier: Modifier = Modifier, color: Color = LocalContentColor.current) {
    val said = sign + money(minor); val hidden = LocalHideAmounts.current
    Text(sign + if (hidden) "••••" else formatPkr(minor).replace("Rs. ", ""), modifier.semantics { contentDescription = said },
        color = color, style = MaterialTheme.typography.bodyLarge.merge(Tabular), fontWeight = FontWeight.Bold, textAlign = TextAlign.End, maxLines = 1)
}

/** A label above a figure on an island. */
@Composable
fun Fact(label: String, value: String, modifier: Modifier = Modifier) = Column(modifier) {
    Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    Text(value, style = MaterialTheme.typography.titleMedium.merge(Tabular), fontWeight = FontWeight.Bold)
}

/** How much of something is used. Decorative: the words beside it say the same. */
@Composable
fun Meter(part: Float, color: Color = MaterialTheme.colorScheme.primary, modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)) {
    Box(Modifier.fillMaxHeight().fillMaxWidth(part.coerceIn(0f, 1f)).background(color, CircleShape))
}

class Act(val label: String, val enabled: Boolean = true, val go: () -> Unit)

/** Secondary actions in even pairs. An odd one out takes the full width, so both edges always line up. */
@Composable
fun ActionGrid(actions: List<Act>, modifier: Modifier = Modifier) = Column(modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
    val one = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f
    actions.chunked(if (one) 1 else 2).forEach { pair ->
        Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(10.dp)) { pair.forEach { a ->
            OutlinedButton(a.go, Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp), a.enabled, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp), border = androidx.compose.foundation.BorderStroke(1.5.dp, MaterialTheme.colorScheme.outlineVariant)) {
                Text(a.label, color = if (a.enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = .5f), textAlign = TextAlign.Center) }
        } }
    }
}

/** The page's one main action. */
@Composable
fun MainButton(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) = Button(onClick, modifier.fillMaxWidth().heightIn(min = 52.dp), enabled) { Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }

/** Figures side by side in equal columns, or stacked when text is large. */
@Composable
fun Facts(facts: List<Pair<String, String>>, modifier: Modifier = Modifier) {
    if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f) Column(modifier, Arrangement.spacedBy(8.dp)) { facts.forEach { Fact(it.first, it.second) } }
    else Row(modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { facts.forEach { Fact(it.first, it.second, Modifier.weight(1f)) } }
}

/** A person or anything else known by its name. */
@Composable
fun NameStone(name: String, color: Color, size: Dp = 46.dp) = Box(Modifier.size(size).background(color, StoneShape), Alignment.Center) {
    Text(name.trim().take(1).uppercase(), Modifier.clearAndSetSemantics { }, color = LocalIsland.current.ink, style = MaterialTheme.typography.titleLarge.copy(fontSize = with(androidx.compose.ui.platform.LocalDensity.current) { (size * .45f).toSp() }))
}

/** A tappable row that starts with a stone. */
@Composable
fun StoneRow(stone: @Composable () -> Unit, title: String, detail: String?, onClick: () -> Unit, trailing: @Composable (() -> Unit)? = null) =
    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickableRow(onClick).heightIn(min = 62.dp).padding(vertical = 7.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        stone()
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
            if (!detail.isNullOrEmpty()) Text(detail, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
        if (trailing != null) trailing() else Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null)
    }
