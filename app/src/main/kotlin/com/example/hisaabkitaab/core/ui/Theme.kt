package com.example.hisaabkitaab.core.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.hisaabkitaab.R

/** The island, the path across it, and the stones. [ink] is for text and icons on any of them. */
data class IslandColors(
    val land: Color, val onLand: Color, val path: Color, val pathAhead: Color, val marker: Color, val ink: Color,
    val yellow: Color, val coral: Color, val blue: Color, val lilac: Color, val white: Color, val peach: Color, val badge: Color, val onBadge: Color,
)
private val LightIsland = IslandColors(
    land = Color(0xFF8FE06A), onLand = Color(0xFF12302B), path = Color(0xFF12302B), pathAhead = Color(0xFF5FB53C), marker = Color.White, ink = Color(0xFF12302B),
    yellow = Color(0xFFFFE14A), coral = Color(0xFFFF8063), blue = Color(0xFF5FB6FF), lilac = Color(0xFFE3C2FF), white = Color.White, peach = Color(0xFFFFB3A1), badge = Color(0xFF12302B), onBadge = Color.White,
)
private val DarkIsland = IslandColors(
    land = Color(0xFF1F5A34), onLand = Color(0xFFEFFAE8), path = Color(0xFFFFE14A), pathAhead = Color(0xFF4B8A55), marker = Color.White, ink = Color(0xFF0D2420),
    yellow = Color(0xFFF2D449), coral = Color(0xFFF58A70), blue = Color(0xFF6FB8F2), lilac = Color(0xFFD3B4EE), white = Color(0xFFE6F2F0), peach = Color(0xFFF0AC9B), badge = Color(0xFFEFFAE8), onBadge = Color(0xFF0D2420),
)
val LocalIsland = staticCompositionLocalOf { LightIsland }

private val Light = lightColorScheme(
    primary = Color(0xFF17603A), onPrimary = Color.White, primaryContainer = Color(0xFFBDEFA4), onPrimaryContainer = Color(0xFF12302B),
    secondary = Color(0xFF2B5F8A), onSecondary = Color.White, secondaryContainer = Color(0xFF8FE06A), onSecondaryContainer = Color(0xFF12302B),
    background = Color(0xFFD8F1F8), onBackground = Color(0xFF12302B), surface = Color(0xFFD8F1F8), onSurface = Color(0xFF12302B),
    surfaceVariant = Color(0xFFC4E5EE), onSurfaceVariant = Color(0xFF345A54), surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White, surfaceContainer = Color.White, surfaceContainerHigh = Color(0xFFF1FAFD), surfaceContainerHighest = Color(0xFFE4F5FA),
    error = Color(0xFFA52A22), onError = Color.White, outline = Color(0xFF5C807A), outlineVariant = Color(0xFFB4D7E0),
    inverseSurface = Color(0xFF12302B), inverseOnSurface = Color(0xFFEAF7FA), inversePrimary = Color(0xFF8FE06A),
    tertiary = Color(0xFF7A5200), onTertiary = Color.White, tertiaryContainer = Color(0xFFFFE14A), onTertiaryContainer = Color(0xFF12302B),
)
private val Dark = darkColorScheme(
    primary = Color(0xFF9BE27A), onPrimary = Color(0xFF0B2A17), primaryContainer = Color(0xFF1F5A34), onPrimaryContainer = Color(0xFFEFFAE8),
    secondary = Color(0xFF9ACDF5), onSecondary = Color(0xFF08304D), secondaryContainer = Color(0xFF2B6B40), onSecondaryContainer = Color(0xFFEFFAE8),
    background = Color(0xFF0B1F26), onBackground = Color(0xFFE8F5F6), surface = Color(0xFF0B1F26), onSurface = Color(0xFFE8F5F6),
    surfaceVariant = Color(0xFF1B3A43), onSurfaceVariant = Color(0xFFA9C6C8), surfaceContainerLowest = Color(0xFF122B33),
    surfaceContainerLow = Color(0xFF122B33), surfaceContainer = Color(0xFF122B33), surfaceContainerHigh = Color(0xFF19353E), surfaceContainerHighest = Color(0xFF203F49),
    error = Color(0xFFFFB4A8), onError = Color(0xFF5F1410), outline = Color(0xFF7FA0A2), outlineVariant = Color(0xFF2A4C55),
    inverseSurface = Color(0xFFE8F5F6), inverseOnSurface = Color(0xFF12302B), inversePrimary = Color(0xFF17603A),
    tertiary = Color(0xFFF2D449), onTertiary = Color(0xFF332900), tertiaryContainer = Color(0xFF5B4A00), onTertiaryContainer = Color(0xFFFFF0A6),
)

@OptIn(ExperimentalTextApi::class)
private fun face(weight: Int) = Font(R.font.bricolage_grotesque, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight), FontVariation.width(100f), FontVariation.Setting("opsz", 24f)))
private val Bricolage = FontFamily(face(400), face(500), face(600), face(700))

private fun TextStyle.ours() = copy(fontFamily = Bricolage)
private val Type = Typography().run { copy(
    displayLarge.ours(), displayMedium.ours(), displaySmall.ours(), headlineLarge.ours(), headlineMedium.ours(), headlineSmall.ours(),
    titleLarge.ours().copy(fontWeight = FontWeight.Bold), titleMedium.ours().copy(fontWeight = FontWeight.SemiBold), titleSmall.ours(),
    bodyLarge.ours().copy(letterSpacing = titleLarge.letterSpacing), bodyMedium.ours().copy(letterSpacing = titleLarge.letterSpacing), bodySmall.ours(), labelLarge.ours(), labelMedium.ours(), labelSmall.ours()) }

@Composable
fun HisaabTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) = CompositionLocalProvider(LocalIsland provides if (dark) DarkIsland else LightIsland) {
    MaterialTheme(
        colorScheme = if (dark) Dark else Light, typography = Type,
        shapes = Shapes(medium = RoundedCornerShape(18.dp), large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(28.dp)),
        content = content,
    )
}
