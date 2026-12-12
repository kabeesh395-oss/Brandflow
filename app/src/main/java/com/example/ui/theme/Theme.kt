package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val GeometricLightColorScheme = lightColorScheme(
    primary = CornflowerBlue,
    onPrimary = Color.White,
    primaryContainer = Cornflower20,
    onPrimaryContainer = Mirage,
    secondary = Mirage,
    onSecondary = Color.White,
    secondaryContainer = Mirage10,
    onSecondaryContainer = Mirage,
    tertiary = JungleGreen,
    onTertiary = Color.White,
    tertiaryContainer = Jungle20,
    onTertiaryContainer = Mirage,
    background = CoolCanvas,
    onBackground = Mirage,
    surface = CrispWhite,
    onSurface = Mirage,
    surfaceVariant = SoftGridSurface,
    onSurfaceVariant = Mirage60,
    surfaceContainerLowest = CrispWhite,
    surfaceContainerLow = Cornflower10,
    surfaceContainer = SoftGridSurface,
    surfaceContainerHigh = Jungle10,
    outline = Mirage20,
    outlineVariant = Mirage10,
    error = AttentionCrimson,
    onError = Color.White,
    errorContainer = AttentionCrimsonContainer,
    onErrorContainer = AttentionCrimson
)

private val GeometricDarkColorScheme = darkColorScheme(
    primary = DarkCornflower,
    onPrimary = Mirage,
    primaryContainer = Color(0xFF282463),
    onPrimaryContainer = Cornflower20,
    secondary = DarkInk,
    onSecondary = Mirage,
    secondaryContainer = DarkMirageSurfaceHigh,
    onSecondaryContainer = DarkInk,
    tertiary = DarkJungle,
    onTertiary = Mirage,
    tertiaryContainer = Color(0xFF0D442B),
    onTertiaryContainer = Jungle20,
    background = DarkMirageBackground,
    onBackground = DarkInk,
    surface = DarkMirageSurface,
    onSurface = DarkInk,
    surfaceVariant = DarkMirageSurfaceHigh,
    onSurfaceVariant = DarkMutedInk,
    surfaceContainerLowest = DarkMirageBackground,
    surfaceContainerLow = DarkMirageSurface,
    surfaceContainer = DarkMirageSurfaceHigh,
    outline = DarkMirageOutline,
    outlineVariant = Color(0xFF1F2A40),
    error = Color(0xFFFF8A80),
    onError = Color(0xFF560E0E),
    errorContainer = Color(0xFF7B1B1B),
    onErrorContainer = Color(0xFFFFDAD6)
)

val BrandFlowShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun BrandFlowTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) GeometricDarkColorScheme else GeometricLightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = BrandFlowTypography,
        shapes = BrandFlowShapes,
        content = content
    )
}
