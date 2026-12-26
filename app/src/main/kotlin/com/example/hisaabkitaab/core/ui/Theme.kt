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
/** Dark looks to choose from. Each keeps the bright island and stones of the light theme over its own night colour. */
enum class DarkStyle(val label: Int, val water: Long, val card: Long, val high: Long, val variant: Long, val muted: Long, val line: Long, val text: Long, val land: Long, val ink: Long, val ahead: Long, val accent: Long) {
    GLOW(R.string.dark_glow, 0xFF0C2733, 0xFF143644, 0xFF1B4252, 0xFF20495A, 0xFFA9CBD6, 0xFF2C5768, 0xFFEAF7FA, 0xFF8FE06A, 0xFF0F2A26, 0xFF57AB38, 0xFFA4EE80),
    MOONLIT(R.string.dark_moonlit, 0xFF12183A, 0xFF1B2350, 0xFF242E63, 0xFF2C376F, 0xFFB4BEE6, 0xFF3A4684, 0xFFEEF1FF, 0xFF86A2FF, 0xFF0E1436, 0xFF5B79DE, 0xFFB5C6FF),
    LAGOON(R.string.dark_lagoon, 0xFF052A30, 0xFF0C3A41, 0xFF124750, 0xFF17515A, 0xFF9FCBCB, 0xFF205E67, 0xFFE6FAF8, 0xFF45D3BF, 0xFF04262B, 0xFF219F8E, 0xFF79E6D6),
    ORCHID(R.string.dark_orchid, 0xFF1C1233, 0xFF291C48, 0xFF33245A, 0xFF3C2B67, 0xFFC3B3E0, 0xFF4B3979, 0xFFF5EFFF, 0xFFBE9DFF, 0xFF1B0F38, 0xFF9170DA, 0xFFD6C2FF),
    SUNSET(R.string.dark_sunset, 0xFF241426, 0xFF341F36, 0xFF402843, 0xFF4B304E, 0xFFD9B8CC, 0xFF5C3E5E, 0xFFFFF1F2, 0xFFFF9C7A, 0xFF2C1016, 0xFFD86C49, 0xFFFFBBA3),
    BLACK(R.string.dark_black, 0xFF000000, 0xFF131816, 0xFF1C2320, 0xFF242C29, 0xFFAEBFB8, 0xFF36413C, 0xFFF1F7F4, 0xFF8FE06A, 0xFF0F2A26, 0xFF57AB38, 0xFFA4EE80)
}
private fun island(d: DarkStyle) = LightIsland.copy(land = Color(d.land), onLand = Color(d.ink), path = Color(d.ink), pathAhead = Color(d.ahead), ink = Color(d.ink), badge = Color(d.text), onBadge = Color(d.ink))
private fun scheme(d: DarkStyle) = darkColorScheme(
    primary = Color(d.accent), onPrimary = Color(d.ink), primaryContainer = Color(d.land), onPrimaryContainer = Color(d.ink), secondary = Color(0xFF9ACDF5), onSecondary = Color(d.ink),
    secondaryContainer = Color(d.land), onSecondaryContainer = Color(d.ink), tertiary = Color(0xFFFFE14A), onTertiary = Color(d.ink), tertiaryContainer = Color(0xFFFFE14A), onTertiaryContainer = Color(d.ink),
    background = Color(d.water), onBackground = Color(d.text), surface = Color(d.water), onSurface = Color(d.text), surfaceVariant = Color(d.variant), onSurfaceVariant = Color(d.muted),
    surfaceContainerLowest = Color(d.card), surfaceContainerLow = Color(d.card), surfaceContainer = Color(d.card), surfaceContainerHigh = Color(d.high), surfaceContainerHighest = Color(d.variant),
    error = Color(0xFFFFB4A8), onError = Color(0xFF5F1410), outline = Color(d.muted), outlineVariant = Color(d.line), inverseSurface = Color(d.text), inverseOnSurface = Color(d.ink), inversePrimary = Color(0xFF17603A),
)

@OptIn(ExperimentalTextApi::class)
private fun face(weight: Int) = Font(R.font.bricolage_grotesque, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight), FontVariation.width(100f), FontVariation.Setting("opsz", 24f)))
private val Bricolage = FontFamily(face(400), face(500), face(600), face(700))

private fun TextStyle.ours() = copy(fontFamily = Bricolage)
private val Type = Typography().run { copy(
    displayLarge.ours(), displayMedium.ours(), displaySmall.ours(), headlineLarge.ours(), headlineMedium.ours(), headlineSmall.ours().copy(fontWeight = FontWeight.Bold),
    titleLarge.ours().copy(fontWeight = FontWeight.Bold), titleMedium.ours().copy(fontWeight = FontWeight.SemiBold), titleSmall.ours(),
    bodyLarge.ours().copy(letterSpacing = titleLarge.letterSpacing), bodyMedium.ours().copy(letterSpacing = titleLarge.letterSpacing), bodySmall.ours(), labelLarge.ours().copy(fontWeight = FontWeight.SemiBold), labelMedium.ours(), labelSmall.ours()) }

@Composable
fun HisaabTheme(dark: Boolean = isSystemInDarkTheme(), style: DarkStyle = DarkStyle.GLOW, content: @Composable () -> Unit) = CompositionLocalProvider(LocalIsland provides if (dark) island(style) else LightIsland) {
    MaterialTheme(
        colorScheme = if (dark) scheme(style) else Light, typography = Type,
        shapes = Shapes(extraSmall = RoundedCornerShape(14.dp), medium = RoundedCornerShape(18.dp), large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(28.dp)),
        content = content,
    )
}
