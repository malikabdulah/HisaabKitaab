package com.example.hisaabkitaab.core.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val Light = lightColorScheme(
    primary = Color(0xFF0B5CB8), onPrimary = Color.White, primaryContainer = Color(0xFFC1E1FF), onPrimaryContainer = Color(0xFF091734),
    secondary = Color(0xFFA8432F), onSecondary = Color.White, secondaryContainer = Color(0xFFD3E9FF), onSecondaryContainer = Color(0xFF091734),
    background = Color(0xFFEEF6FF), onBackground = Color(0xFF091734), surface = Color(0xFFEEF6FF), onSurface = Color(0xFF091734),
    surfaceVariant = Color(0xFFDFEBF8), onSurfaceVariant = Color(0xFF4A5A74), surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White, surfaceContainer = Color(0xFFE6F0FB), surfaceContainerHigh = Color(0xFFE6F0FB), surfaceContainerHighest = Color(0xFFDFEBF8),
    error = Color(0xFFA63E3D), onError = Color.White, outline = Color(0xFF6B7B93), outlineVariant = Color(0xFFC9D9EA),
    inverseSurface = Color(0xFF1B2A48), inverseOnSurface = Color(0xFFEEF6FF), inversePrimary = Color(0xFF9CCBFF),
    tertiary = Color(0xFF8A5A1C), onTertiary = Color.White, tertiaryContainer = Color(0xFFF6E3CB), onTertiaryContainer = Color(0xFF2E1B02),
)
private val Dark = darkColorScheme(
    primary = Color(0xFFBEE976), onPrimary = Color(0xFF06181B), primaryContainer = Color(0xFF104147), onPrimaryContainer = Color(0xFFDDF5F0),
    secondary = Color(0xFFFF91B9), onSecondary = Color(0xFF06181B), secondaryContainer = Color(0xFF104147), onSecondaryContainer = Color(0xFFDDF5F0),
    background = Color(0xFF06181B), onBackground = Color(0xFFEAF5F4), surface = Color(0xFF06181B), onSurface = Color(0xFFEAF5F4),
    surfaceVariant = Color(0xFF173039), onSurfaceVariant = Color(0xFFA3BABD), surfaceContainerLowest = Color(0xFF0E242C),
    surfaceContainerLow = Color(0xFF0E242C), surfaceContainer = Color(0xFF173039), surfaceContainerHigh = Color(0xFF173039), surfaceContainerHighest = Color(0xFF173039),
    error = Color(0xFFFFB4AC), onError = Color(0xFF5F1415), outline = Color(0xFF7D979A), outlineVariant = Color(0xFF2C474E),
    inverseSurface = Color(0xFFDCE9E8), inverseOnSurface = Color(0xFF06181B), inversePrimary = Color(0xFF0B5CB8),
    tertiary = Color(0xFFE9BE86), onTertiary = Color(0xFF472A03), tertiaryContainer = Color(0xFF624010), onTertiaryContainer = Color(0xFFF6E3CB),
)

/** Colours with one job each on the balance card, the shapes under it and the entry icons. Text pairs are at least 4.5:1. */
@Immutable
data class AccentColors(
    val cardStart: Color, val cardEnd: Color, val onCard: Color, val wave: Color,
    val spend: Color, val spendIcon: Color, val earn: Color, val onButton: Color,
    val shapeOne: Color, val shapeTwo: Color, val iconOne: Color, val iconTwo: Color, val onAccent: Color,
)
private val LightAccents = AccentColors(
    cardStart = Color(0xFF0A62CD), cardEnd = Color(0xFF0A6A87), onCard = Color.White, wave = Color(0xFFFCDD68),
    spend = Color(0xFFFCDD68), spendIcon = Color(0xFF1661B5), earn = Color.White, onButton = Color(0xFF091734),
    shapeOne = Color(0xFFFB9E8E), shapeTwo = Color(0xFFFED848), iconOne = Color(0xFFFED3C6), iconTwo = Color(0xFFFFF2B0), onAccent = Color(0xFF091734),
)
private val DarkAccents = AccentColors(
    cardStart = Color(0xFF0E7F6B), cardEnd = Color(0xFF2E4FC4), onCard = Color.White, wave = Color(0xFFCFF481),
    spend = Color(0xFFCFF481), spendIcon = Color(0xFF077A63), earn = Color.White, onButton = Color(0xFF06181B),
    shapeOne = Color(0xFFBEE976), shapeTwo = Color(0xFFFF91B9), iconOne = Color(0xFFBEE976), iconTwo = Color(0xFFFF91B9), onAccent = Color(0xFF06181B),
)
val LocalAccents = staticCompositionLocalOf { LightAccents }

@Composable
fun HisaabTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) = CompositionLocalProvider(LocalAccents provides if (dark) DarkAccents else LightAccents) {
    MaterialTheme(
        colorScheme = if (dark) Dark else Light,
        shapes = Shapes(medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(20.dp), extraLarge = RoundedCornerShape(24.dp)),
        content = content,
    )
}
