package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val ApniDukanLightColorScheme = lightColorScheme(
    primary = PrimaryYellow,
    onPrimary = PrimaryText,
    primaryContainer = SecondaryYellow,
    onPrimaryContainer = PrimaryText,
    secondary = SecondaryYellow,
    onSecondary = PrimaryText,
    secondaryContainer = SoftYellowTint,
    onSecondaryContainer = PrimaryText,
    tertiary = SuccessGreen,
    onTertiary = AppBackground,
    tertiaryContainer = SuccessContainer,
    onTertiaryContainer = SuccessGreen,
    background = AppBackground,
    onBackground = PrimaryText,
    surface = AppBackground,
    onSurface = PrimaryText,
    surfaceVariant = CardBackground,
    onSurfaceVariant = SecondaryText,
    surfaceContainerLowest = AppBackground,
    surfaceContainerLow = CardBackground,
    surfaceContainer = CardBackground,
    surfaceContainerHigh = SurfaceMuted,
    surfaceContainerHighest = SoftYellowTint,
    outline = WarmBorder,
    outlineVariant = WarmBorder,
    error = ErrorRed,
    onError = AppBackground,
    errorContainer = ErrorContainer,
    onErrorContainer = ErrorRed
)

val ApniDukanShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

/**
 * ApniDukan strictly uses the premium yellow-and-white LIGHT theme regardless of device settings.
 */
@Composable
fun ApniDukanTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ApniDukanLightColorScheme,
        typography = ApniDukanTypography,
        shapes = ApniDukanShapes,
        content = content
    )
}
