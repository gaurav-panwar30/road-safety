package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
    primary = BrandBlue,
    onPrimary = PureWhite,
    primaryContainer = BrandBlueContainer,
    onPrimaryContainer = BrandOnBlueContainer,
    secondary = DeepNavy,
    onSecondary = PureWhite,
    secondaryContainer = Slate100,
    onSecondaryContainer = Slate800,
    tertiary = RecommendedGreen,
    onTertiary = PureWhite,
    tertiaryContainer = RecommendedGreenContainer,
    onTertiaryContainer = RecommendedGreenOnContainer,
    error = HighPriorityRed,
    onError = PureWhite,
    errorContainer = HighPriorityRedContainer,
    onErrorContainer = HighPriorityRedOnContainer,
    background = Slate50,
    onBackground = DeepNavy,
    surface = PureWhite,
    onSurface = DeepNavy,
    surfaceVariant = Slate100,
    onSurfaceVariant = Slate700,
    outline = Slate200,
    outlineVariant = Slate200
)

private val DarkColorScheme = darkColorScheme(
    primary = BrandBlueLight,
    onPrimary = DeepNavy,
    primaryContainer = BrandOnBlueContainer,
    onPrimaryContainer = BrandBlueContainer,
    secondary = Slate400,
    onSecondary = DeepNavy,
    secondaryContainer = Slate800,
    onSecondaryContainer = Slate100,
    tertiary = RecommendedGreen,
    onTertiary = PureWhite,
    tertiaryContainer = RecommendedGreenOnContainer,
    onTertiaryContainer = RecommendedGreenContainer,
    error = HighPriorityRed,
    onError = PureWhite,
    errorContainer = HighPriorityRedOnContainer,
    onErrorContainer = HighPriorityRedContainer,
    background = Slate900,
    onBackground = Slate50,
    surface = Slate800,
    onSurface = Slate50,
    surfaceVariant = Slate700,
    onSurfaceVariant = Slate200,
    outline = Slate700,
    outlineVariant = Slate700
)

val SmartRoadShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun SmartRoadTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = SmartRoadTypography,
        shapes = SmartRoadShapes,
        content = content
    )
}
