package com.example.hisaabkitaab.feature

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.example.hisaabkitaab.core.money.Money
import com.example.hisaabkitaab.core.ui.*

private val FieldShape = RoundedCornerShape(20.dp)

@Composable
private fun fieldColors(): TextFieldColors { val c = MaterialTheme.colorScheme; val fill = c.surfaceContainerLowest; return TextFieldDefaults.colors(
    unfocusedContainerColor = fill, focusedContainerColor = fill, errorContainerColor = fill, disabledContainerColor = fill, unfocusedIndicatorColor = Color.Transparent, disabledIndicatorColor = Color.Transparent) }

/**
 * The app's text box: a soft filled row with its label inside. It has the same name as Material's so that every form in this package uses it;
 * a function in the package is chosen before one from a star import.
 */
@Composable
internal fun OutlinedTextField(
    value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, readOnly: Boolean = false, textStyle: TextStyle = LocalTextStyle.current,
    label: @Composable (() -> Unit)? = null, placeholder: @Composable (() -> Unit)? = null, leadingIcon: @Composable (() -> Unit)? = null, trailingIcon: @Composable (() -> Unit)? = null,
    prefix: @Composable (() -> Unit)? = null, supportingText: @Composable (() -> Unit)? = null, isError: Boolean = false, visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default, keyboardActions: KeyboardActions = KeyboardActions.Default, singleLine: Boolean = false, maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE, minLines: Int = 1,
    shape: Shape = FieldShape, colors: TextFieldColors = fieldColors(),
) = androidx.compose.material3.TextField(value, onValueChange, modifier, enabled, readOnly, textStyle, label, placeholder, leadingIcon, trailingIcon, prefix, null, supportingText, isError,
    visualTransformation, keyboardOptions, keyboardActions, singleLine, maxLines, minLines, shape = shape, colors = colors)

/** A small stone at the start of a box. White would vanish on it, so it is toned down. */
@Composable
fun FieldStone(color: Color, icon: ImageVector) = Box(Modifier.padding(start = 6.dp)) {
    Stone(if (color == LocalIsland.current.white) MaterialTheme.colorScheme.surfaceVariant else color, icon, 36.dp, if (color == LocalIsland.current.white) MaterialTheme.colorScheme.onSurface else LocalIsland.current.ink)
}

/** The amount, written large straight onto the island. [reason] is why it was refused, if it was. */
@Composable
fun AmountEntry(value: String, label: String, reason: Money.Reason?, inner: Modifier = Modifier, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    val ink = LocalIsland.current.ink; val wrong = Color(0xFF8A1410) // Dark enough for every island colour, in both themes.
    val big = MaterialTheme.typography.displaySmall.merge(Tabular).copy(fontWeight = FontWeight.Bold, letterSpacing = (-.03).em)
    val clear = Color.Transparent; val line = if (reason != null) wrong else ink
    Column(modifier.fillMaxWidth()) {
        // Material insets the text by 16 dp. Widening the box puts the figure back on the page margin.
        androidx.compose.material3.TextField(value, { onChange(it.take(24)) }, Modifier.then(inner).bleed(16.dp).fillMaxWidth(), textStyle = big, label = { Text(label, fontWeight = FontWeight.Medium) }, prefix = { Text("Rs. ", style = big) }, singleLine = true, isError = reason != null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            colors = TextFieldDefaults.colors(focusedTextColor = ink, unfocusedTextColor = ink, errorTextColor = ink, cursorColor = ink, errorCursorColor = ink, focusedLabelColor = ink, unfocusedLabelColor = ink, errorLabelColor = wrong,
                focusedPrefixColor = ink, unfocusedPrefixColor = ink, errorPrefixColor = ink, focusedContainerColor = clear, unfocusedContainerColor = clear, errorContainerColor = clear,
                focusedIndicatorColor = clear, unfocusedIndicatorColor = clear, errorIndicatorColor = clear))
        Box(Modifier.fillMaxWidth().height(2.5.dp).background(line, CircleShape))
        if (reason != null) Text(stringResource(amountError(reason)), Modifier.padding(top = 6.dp), color = wrong, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
    }
}

/** Equal choices side by side on an island. */
@Composable
fun <T> IslandTabs(options: List<T>, selected: T, name: @Composable (T) -> String, onPick: (T) -> Unit) = Row(Modifier.fillMaxWidth().selectableGroup(), Arrangement.spacedBy(8.dp)) {
    val ink = LocalIsland.current.ink
    options.forEach { o -> val on = o == selected
        Box(Modifier.weight(1f).clip(CircleShape).background(if (on) ink else Color.White.copy(alpha = .55f)).selectable(on, role = Role.Tab) { onPick(o) }.heightIn(min = 48.dp).padding(horizontal = 6.dp), Alignment.Center) {
            val full = MaterialTheme.typography.labelLarge.fontSize // Shrinks rather than lose a letter when text is very large.
            androidx.compose.foundation.text.BasicText(name(o), style = MaterialTheme.typography.labelLarge.copy(color = if (on) Color.White else ink, fontWeight = FontWeight.Bold), maxLines = 1, softWrap = false, autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(full * .5f, full, full * .05f)) }
    }
}

/** Other things to choose, on the page rather than an island. */
@Composable
fun SoftChip(text: String, onClick: () -> Unit) = Box(Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerLowest).clickableRow(onClick).heightIn(min = 48.dp).padding(horizontal = 18.dp), Alignment.Center) {
    Text(text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
}

/** The app's filter pill, used wherever Material's chip was. Named the same for the reason given at [OutlinedTextField]. */
@Composable
internal fun FilterChip(selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit, modifier: Modifier = Modifier, leadingIcon: @Composable (() -> Unit)? = null) { val c = MaterialTheme.colorScheme
    Row(modifier.clip(CircleShape).background(if (selected) c.secondaryContainer else c.surfaceContainerLowest).selectable(selected, role = Role.Checkbox, onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 18.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        CompositionLocalProvider(LocalContentColor provides if (selected) c.onSecondaryContainer else c.onSurface) { leadingIcon?.invoke(); ProvideTextStyle(MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), label) }
    }
}

/** A quieter action than the main button. */
@Composable
internal fun FilledTonalButton(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) = Button(onClick, modifier.heightIn(min = 48.dp),
    colors = ButtonDefaults.buttonColors(LocalIsland.current.yellow, LocalIsland.current.ink), content = content)
