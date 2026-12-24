package com.example.hisaabkitaab.core.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val Light = lightColorScheme(
    primary = Color(0xFF17684E), onPrimary = Color.White, primaryContainer = Color(0xFFD5EBE0), onPrimaryContainer = Color(0xFF073526),
    secondary = Color(0xFF4667A4), onSecondary = Color.White, secondaryContainer = Color(0xFFE0E9E3), onSecondaryContainer = Color(0xFF18241E),
    background = Color(0xFFF6F7F4), onBackground = Color(0xFF18241E), surface = Color(0xFFF6F7F4), onSurface = Color(0xFF18241E),
    surfaceVariant = Color(0xFFEEF1EE), onSurfaceVariant = Color(0xFF56635B), surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White, surfaceContainer = Color(0xFFEEF1EE), surfaceContainerHigh = Color(0xFFEEF1EE), surfaceContainerHighest = Color(0xFFEEF1EE),
    error = Color(0xFFA63E3D), onError = Color.White, outline = Color(0xFF7A877F), outlineVariant = Color(0xFFD6DFD8),
)
private val Dark = darkColorScheme(
    primary = Color(0xFF75D6AC), onPrimary = Color(0xFF073526), primaryContainer = Color(0xFF1D4A39), onPrimaryContainer = Color(0xFFD5EBE0),
    secondary = Color(0xFFA9C7FF), onSecondary = Color(0xFF102F60), secondaryContainer = Color(0xFF2C3A33), onSecondaryContainer = Color(0xFFEDF3EF),
    background = Color(0xFF101513), onBackground = Color(0xFFEDF3EF), surface = Color(0xFF101513), onSurface = Color(0xFFEDF3EF),
    surfaceVariant = Color(0xFF232C27), onSurfaceVariant = Color(0xFFAAB8B0), surfaceContainerLowest = Color(0xFF1A211E),
    surfaceContainerLow = Color(0xFF1A211E), surfaceContainer = Color(0xFF232C27), surfaceContainerHigh = Color(0xFF232C27), surfaceContainerHighest = Color(0xFF232C27),
    error = Color(0xFFFFB4AC), onError = Color(0xFF5F1415), outline = Color(0xFF89968E), outlineVariant = Color(0xFF3C4A42),
)

@Composable
fun HisaabTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = if (dark) Dark else Light,
    shapes = Shapes(medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(20.dp), extraLarge = RoundedCornerShape(24.dp)),
    content = content,
)
