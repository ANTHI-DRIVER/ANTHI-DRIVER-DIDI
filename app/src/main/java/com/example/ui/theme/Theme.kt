package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val AnthiDarkColorScheme = darkColorScheme(
    primary = AnthiDidiOrange,
    onPrimary = AnthiObsidian,
    primaryContainer = AnthiDidiOrangeContainer,
    onPrimaryContainer = AnthiDidiOrangeBright,
    secondary = AnthiEmerald,
    onSecondary = AnthiObsidian,
    secondaryContainer = AnthiEmeraldContainer,
    onSecondaryContainer = AnthiEmerald,
    tertiary = AnthiCyan,
    onTertiary = AnthiObsidian,
    tertiaryContainer = AnthiCyanContainer,
    onTertiaryContainer = AnthiCyan,
    background = AnthiObsidian,
    onBackground = AnthiTextPrimary,
    surface = AnthiSlateSurface,
    onSurface = AnthiTextPrimary,
    surfaceVariant = AnthiSlateElevated,
    onSurfaceVariant = AnthiTextSecondary,
    outline = AnthiSlateStroke,
    outlineVariant = AnthiSlateStroke.copy(alpha = 0.6f),
    error = AnthiCrimson,
    onError = AnthiObsidian,
    errorContainer = AnthiCrimsonContainer,
    onErrorContainer = AnthiCrimson
)

val AnthiShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun AnthiDriverTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = AnthiDarkColorScheme,
        typography = AnthiTypography,
        shapes = AnthiShapes,
        content = content
    )
}
