package com.example.hisaabkitaab.feature

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalView

/** Touch feedback. The phone's own touch-vibration setting decides whether any of it is felt, so there is no switch here. */
class Haptics(private val view: android.view.View) {
    /** A key or a button. */
    fun tick() { view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP) }
    /** Something was chosen or opened. */
    fun pick() { view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK) }
    fun done() { view.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS) }
    fun refused() { view.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS) }
}
@Composable fun haptics(): Haptics { val view = LocalView.current; return remember(view) { Haptics(view) } }
@Composable private fun felt(action: () -> Unit): () -> Unit { val h = haptics(); return { h.tick(); action() } }

// These stand in for the Material buttons everywhere in this package: names declared here win over the starred import. The buttons
// are Material's own; they only gain the tap, so no screen can forget it.
@Composable fun Button(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, shape: Shape = ButtonDefaults.shape, contentPadding: PaddingValues = ButtonDefaults.ContentPadding, content: @Composable RowScope.() -> Unit) =
    androidx.compose.material3.Button(felt(onClick), modifier, enabled, shape, contentPadding = contentPadding, content = content)
@Composable fun FilledTonalButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, shape: Shape = ButtonDefaults.filledTonalShape, contentPadding: PaddingValues = ButtonDefaults.ContentPadding, content: @Composable RowScope.() -> Unit) =
    androidx.compose.material3.FilledTonalButton(felt(onClick), modifier, enabled, shape, contentPadding = contentPadding, content = content)
@Composable fun OutlinedButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) =
    androidx.compose.material3.OutlinedButton(felt(onClick), modifier, enabled, content = content)
@Composable fun TextButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) =
    androidx.compose.material3.TextButton(felt(onClick), modifier, enabled, content = content)
@Composable fun IconButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable () -> Unit) =
    androidx.compose.material3.IconButton(felt(onClick), modifier, enabled, content = content)
@Composable fun FilterChip(selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit, modifier: Modifier = Modifier, leadingIcon: @Composable (() -> Unit)? = null) =
    androidx.compose.material3.FilterChip(selected, felt(onClick), label, modifier, leadingIcon = leadingIcon)
