package com.example.hisaabkitaab.core.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.hisaabkitaab.R

private val Light = lightColorScheme(
    primary = Color(0xFF682945), onPrimary = Color.White, primaryContainer = Color(0xFFF2D5DF), onPrimaryContainer = Color(0xFF3A1024),
    secondary = Color(0xFF04585C), onSecondary = Color.White, secondaryContainer = Color(0xFFF2D5DF), onSecondaryContainer = Color(0xFF291719),
    background = Color(0xFFF8F2F2), onBackground = Color(0xFF291719), surface = Color(0xFFF8F2F2), onSurface = Color(0xFF291719),
    surfaceVariant = Color(0xFFF2E8E9), onSurfaceVariant = Color(0xFF685657), surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White, surfaceContainer = Color(0xFFF2E8E9), surfaceContainerHigh = Color(0xFFF2E8E9), surfaceContainerHighest = Color(0xFFE9E0E1),
    error = Color(0xFFAE2518), onError = Color.White, outline = Color(0xFF85696C), outlineVariant = Color(0xFFDCCFD0),
    inverseSurface = Color(0xFF291719), inverseOnSurface = Color.White, inversePrimary = Color(0xFFF7CDD1),
    tertiary = Color(0xFFB22F5E), onTertiary = Color.White, tertiaryContainer = Color(0xFFFDDDE2), onTertiaryContainer = Color(0xFF4A0C24),
)
private val Dark = darkColorScheme(
    primary = Color(0xFFF2C1D3), onPrimary = Color(0xFF2A111C), primaryContainer = Color(0xFF5B3444), onPrimaryContainer = Color(0xFFFBE4EC),
    secondary = Color(0xFF7CCED2), onSecondary = Color(0xFF06292B), secondaryContainer = Color(0xFF5B3444), onSecondaryContainer = Color(0xFFF7EDEE),
    background = Color(0xFF130C0D), onBackground = Color(0xFFF7EDEE), surface = Color(0xFF130C0D), onSurface = Color(0xFFF7EDEE),
    surfaceVariant = Color(0xFF382B2C), onSurfaceVariant = Color(0xFFC2AFB0), surfaceContainerLowest = Color(0xFF23191A),
    surfaceContainerLow = Color(0xFF23191A), surfaceContainer = Color(0xFF2D2122), surfaceContainerHigh = Color(0xFF2D2122), surfaceContainerHighest = Color(0xFF382B2C),
    error = Color(0xFFFDA293), onError = Color(0xFF44100A), outline = Color(0xFF9A8183), outlineVariant = Color(0xFF3A2C2E),
    inverseSurface = Color(0xFF402D2F), inverseOnSurface = Color.White, inversePrimary = Color(0xFFF7CDD1),
    tertiary = Color(0xFFF487A2), onTertiary = Color(0xFF3B0A1B), tertiaryContainer = Color(0xFF4F2731), onTertiaryContainer = Color(0xFFFFE3E9),
)

/**
 * Colours with one job each. One main colour (rose), neutrals that lean towards it, and one colour per side of the
 * scale. The scale, the bar and the icon tiles stay neutral so those two are what the eye finds. Text pairs are at least 4.5:1.
 */
@Immutable
data class AccentColors(
    /** Behind the scale, and quieter text on it. */
    val air: Color, val airSoft: Color,
    val iron: Color, val thread: Color,
    val income: Color, val incomeAlt: Color, val onIncome: Color, val incomeTint: Color,
    val spending: Color, val spendingAlt: Color, val onSpending: Color, val spendingTint: Color,
    val rule: Color, val tile: Color,
    val bar: Color, val barButton: Color, val barSoft: Color,
)
/** On the bar in both themes. */
object OnBar { val ink = Color(0xFF291719); val go = Color(0xFFF9EDED); val soft = Color(0xFFDCCBCD); val warn = Color(0xFFFFC2B8); val link = Color(0xFFF7CDD1) }

private val LightAccents = AccentColors(
    air = Color(0xFFF7CDD1), airSoft = Color(0xFF5B4345), iron = Color(0xFF291719), thread = Color(0xFF85696C),
    income = Color(0xFF04585C), incomeAlt = Color(0xFF196D71), onIncome = Color.White, incomeTint = Color(0xFFD3EEEF),
    spending = Color(0xFFB22F5E), spendingAlt = Color(0xFFC9496E), onSpending = Color.White, spendingTint = Color(0xFFFDDDE2),
    rule = Color(0xFFE9E0E1), tile = Color(0xFFF2E8E9), bar = Color(0xFF291719), barButton = Color(0xFF473133), barSoft = Color(0xFFC9B9BA),
)
private val DarkAccents = AccentColors(
    air = Color(0xFF371C21), airSoft = Color(0xFFD2BCBE), iron = Color(0xFFEDD8DA), thread = Color(0xFF866D6F),
    income = Color(0xFF7CCED2), incomeAlt = Color(0xFF9EDEE2), onIncome = Color(0xFF06292B), incomeTint = Color(0xFF193C3D),
    spending = Color(0xFFF487A2), spendingAlt = Color(0xFFFBA4B6), onSpending = Color(0xFF3B0A1B), spendingTint = Color(0xFF4F2731),
    rule = Color(0xFF3A2C2E), tile = Color(0xFF382B2C), bar = Color(0xFF402D2F), barButton = Color(0xFF5A4346), barSoft = Color(0xFFD6C6C7),
)
val LocalAccents = staticCompositionLocalOf { LightAccents }

private val Anek = FontFamily(Font(R.font.anek_regular), Font(R.font.anek_medium, FontWeight.Medium), Font(R.font.anek_semibold, FontWeight.SemiBold), Font(R.font.anek_bold, FontWeight.Bold))
private val Type = Typography().run {
    fun TextStyle.anek() = copy(fontFamily = Anek, letterSpacing = 0.sp) // The default spacing is tuned for Roboto.
    Typography(displayLarge.anek(), displayMedium.anek(), displaySmall.anek(), headlineLarge.anek(), headlineMedium.anek(), headlineSmall.anek(), titleLarge.anek(), titleMedium.anek(), titleSmall.anek(),
        bodyLarge.anek(), bodyMedium.anek(), bodySmall.anek(), labelLarge.anek(), labelMedium.anek(), labelSmall.anek())
}

@Composable
fun HisaabTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) = CompositionLocalProvider(LocalAccents provides if (dark) DarkAccents else LightAccents) {
    MaterialTheme(
        colorScheme = if (dark) Dark else Light,
        shapes = Shapes(medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(20.dp), extraLarge = RoundedCornerShape(24.dp)),
        typography = Type,
        content = content,
    )
}
