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

private val FleetLightColorScheme = lightColorScheme(
    primary = DispatchNavy,
    onPrimary = Color.White,
    primaryContainer = RouteCyanContainer,
    onPrimaryContainer = DispatchNavyDark,
    secondary = RouteCyan,
    onSecondary = Color.White,
    secondaryContainer = RouteCyanContainer,
    onSecondaryContainer = DispatchNavy,
    tertiary = DeliveredGreen,
    onTertiary = Color.White,
    tertiaryContainer = DeliveredGreenContainer,
    onTertiaryContainer = DeliveredGreenDark,
    error = ErrorRed,
    onError = Color.White,
    errorContainer = ErrorRedContainer,
    onErrorContainer = ErrorRed,
    background = LightBackground,
    onBackground = LightInk,
    surface = LightSurface,
    onSurface = LightInk,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightInkMuted,
    outline = LightOutlineStrong,
    outlineVariant = LightOutline
)

private val FleetDarkColorScheme = darkColorScheme(
    primary = RouteCyan,
    onPrimary = Color.White,
    primaryContainer = DispatchNavy,
    onPrimaryContainer = RouteCyanContainer,
    secondary = Color(0xFF38BDF8),
    onSecondary = DarkBackground,
    secondaryContainer = Color(0xFF0C4A6E),
    onSecondaryContainer = RouteCyanContainer,
    tertiary = Color(0xFF22C55E),
    onTertiary = Color(0xFF052E16),
    tertiaryContainer = Color(0xFF14532D),
    onTertiaryContainer = DeliveredGreenContainer,
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = ErrorRedContainer,
    background = DarkBackground,
    onBackground = DarkInk,
    surface = DarkSurface,
    onSurface = DarkInk,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkInkMuted,
    outline = DarkOutline,
    outlineVariant = Color(0xFF1E293B)
)

val FleetShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp)
)

@Composable
fun FleetTrackTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) FleetDarkColorScheme else FleetLightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = FleetTypography,
        shapes = FleetShapes,
        content = content
    )
}
