package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val StudioDarkColorScheme = darkColorScheme(
    primary = SpotlightAmber,
    onPrimary = SpotlightAmberDark,
    primaryContainer = SpotlightAmberContainer,
    onPrimaryContainer = SpotlightAmberLight,
    secondary = SignalEmerald,
    onSecondary = Color(0xFF002114),
    secondaryContainer = SignalEmeraldContainer,
    onSecondaryContainer = SignalEmerald,
    tertiary = TallyCrimson,
    onTertiary = Color.White,
    tertiaryContainer = TallyCrimsonContainer,
    onTertiaryContainer = Color(0xFFFFB3B8),
    background = StudioObsidian,
    onBackground = ChampagneIvory,
    surface = StudioSurface,
    onSurface = ChampagneIvory,
    surfaceVariant = StudioSurfaceContainer,
    onSurfaceVariant = MutedSlate,
    surfaceContainerLow = StudioSurface,
    surfaceContainer = StudioSurfaceContainer,
    surfaceContainerHigh = StudioSurfaceHigh,
    outline = StudioOutline,
    outlineVariant = StudioOutlineVariant,
    error = TallyCrimson,
    onError = Color.White,
    errorContainer = TallyCrimsonContainer,
    onErrorContainer = Color(0xFFFFB3B8)
)

private val StudioLightColorScheme = lightColorScheme(
    primary = LightStudioAmber,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE5B4),
    onPrimaryContainer = Color(0xFF3A2000),
    secondary = Color(0xFF0B7D52),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD1F7E5),
    onSecondaryContainer = Color(0xFF002114),
    tertiary = Color(0xFFC82838),
    onTertiary = Color.White,
    background = LightStudioBg,
    onBackground = LightStudioText,
    surface = LightStudioSurface,
    onSurface = LightStudioText,
    surfaceVariant = LightStudioSurfaceVariant,
    onSurfaceVariant = LightStudioMuted,
    outline = Color(0xFFC9C1B2),
    error = Color(0xFFC82838),
    onError = Color.White
)

private val StudioShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun AjayTheLegendTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colors = if (darkTheme) StudioDarkColorScheme else StudioLightColorScheme

    MaterialTheme(
        colorScheme = colors,
        typography = StudioTypography,
        shapes = StudioShapes,
        content = content
    )
}
