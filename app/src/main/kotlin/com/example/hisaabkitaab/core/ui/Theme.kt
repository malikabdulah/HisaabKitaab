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
    primary = Color(0xFF17684E), onPrimary = Color.White, primaryContainer = Color(0xFFD5EBE0), onPrimaryContainer = Color(0xFF073526),
    secondary = Color(0xFF85540E), onSecondary = Color.White, secondaryContainer = Color(0xFFDCE8E1), onSecondaryContainer = Color(0xFF16221C),
    background = Color(0xFFEDF2EF), onBackground = Color(0xFF16221C), surface = Color(0xFFEDF2EF), onSurface = Color(0xFF16221C),
    surfaceVariant = Color(0xFFE2EAE5), onSurfaceVariant = Color(0xFF51605A), surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White, surfaceContainer = Color(0xFFE6EDE9), surfaceContainerHigh = Color(0xFFE6EDE9), surfaceContainerHighest = Color(0xFFDFE8E3),
    error = Color(0xFFA33B39), onError = Color.White, outline = Color(0xFF6F8279), outlineVariant = Color(0xFFCAD6CF),
    inverseSurface = Color(0xFF16221C), inverseOnSurface = Color.White, inversePrimary = Color(0xFF8FE0BE),
    tertiary = Color(0xFF85540E), onTertiary = Color.White, tertiaryContainer = Color(0xFFF3E4CC), onTertiaryContainer = Color(0xFF2E1B02),
)
private val Dark = darkColorScheme(
    primary = Color(0xFF7FD6B2), onPrimary = Color(0xFF08241A), primaryContainer = Color(0xFF1D4A39), onPrimaryContainer = Color(0xFFD5EBE0),
    secondary = Color(0xFFE6B160), onSecondary = Color(0xFF2E1B02), secondaryContainer = Color(0xFF263A30), onSecondaryContainer = Color(0xFFEDF4F0),
    background = Color(0xFF0E1713), onBackground = Color(0xFFEDF4F0), surface = Color(0xFF0E1713), onSurface = Color(0xFFEDF4F0),
    surfaceVariant = Color(0xFF22332A), onSurfaceVariant = Color(0xFFA5B6AD), surfaceContainerLowest = Color(0xFF1A2922),
    surfaceContainerLow = Color(0xFF1A2922), surfaceContainer = Color(0xFF22332A), surfaceContainerHigh = Color(0xFF22332A), surfaceContainerHighest = Color(0xFF22332A),
    error = Color(0xFFFFB1AA), onError = Color(0xFF5F1415), outline = Color(0xFF7F958A), outlineVariant = Color(0xFF33473C),
    inverseSurface = Color(0xFF263A30), inverseOnSurface = Color.White, inversePrimary = Color(0xFF8FE0BE),
    tertiary = Color(0xFFE6B160), onTertiary = Color(0xFF2E1B02), tertiaryContainer = Color(0xFF4A3612), onTertiaryContainer = Color(0xFFF6E3CB),
)

/** Colours with one job each: the scale, the counter it stands on, and the bar that grows. Text pairs are at least 4.5:1. */
@Immutable
data class AccentColors(
    /** Behind the scale, and the paper under it. */
    val air: Color, val counter: Color, val tint: Color,
    val iron: Color, val thread: Color, val income: Color, val incomeAlt: Color, val spending: Color, val spendingAlt: Color,
    val bar: Color, val barButton: Color, val barSoft: Color,
    val moneyIn: Color, val moneyMoved: Color, val moneyOut: Color, val onMoney: Color,
)
/** On the bar in both themes. */
object OnBar { val ink = Color(0xFF16221C); val go = Color(0xFF7FD6B2); val onGo = Color(0xFF08241A); val warn = Color(0xFFFFC2BC); val link = Color(0xFF8FE0BE) }

private val LightAccents = AccentColors(
    air = Color(0xFFDCE8E1), counter = Color.White, tint = Color(0xFFEDF2EF),
    iron = Color(0xFF16221C), thread = Color(0xFF6F8279), income = Color(0xFF17684E), incomeAlt = Color(0xFF2A7F63), spending = Color(0xFF9A6614), spendingAlt = Color(0xFFA87420),
    bar = Color(0xFF16221C), barButton = Color(0xFF3B4A42), barSoft = Color(0xFFB9C8C0),
    moneyIn = Color(0xFFCFE6DA), moneyMoved = Color(0xFFDDE5E0), moneyOut = Color(0xFFF3E4CC), onMoney = Color(0xFF16221C),
)
private val DarkAccents = AccentColors(
    air = Color(0xFF16241D), counter = Color(0xFF0E1713), tint = Color(0xFF1A2922),
    iron = Color(0xFFDCE7E1), thread = Color(0xFF7F958A), income = Color(0xFF4FB58F), incomeAlt = Color(0xFF6CC9A6), spending = Color(0xFFD79A3C), spendingAlt = Color(0xFFE6B160),
    bar = Color(0xFF263A30), barButton = Color(0xFF3A5346), barSoft = Color(0xFFB9C8C0),
    moneyIn = Color(0xFF1D4A39), moneyMoved = Color(0xFF263A30), moneyOut = Color(0xFF4A3612), onMoney = Color(0xFFEDF4F0),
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
