package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val BlaakSeekDarkColorScheme = darkColorScheme(
    primary = AccentBlue,
    onPrimary = TextPrimary,
    primaryContainer = AccentBlueContainer,
    onPrimaryContainer = TextPrimary,
    secondary = BullishGreen,
    onSecondary = TerminalBackground,
    secondaryContainer = BullishGreenContainer,
    onSecondaryContainer = BullishGreen,
    tertiary = WarningAmber,
    onTertiary = TerminalBackground,
    tertiaryContainer = WarningAmberContainer,
    onTertiaryContainer = WarningAmber,
    error = BearishRed,
    onError = TextPrimary,
    errorContainer = BearishRedContainer,
    onErrorContainer = BearishRed,
    background = TerminalBackground,
    onBackground = TextPrimary,
    surface = TerminalSurface,
    onSurface = TextPrimary,
    surfaceVariant = TerminalSurfaceElevated,
    onSurfaceVariant = TextSecondary,
    outline = TerminalBorder,
    outlineVariant = TerminalBorderSubtle
)

val BlaakSeekShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(10.dp),
    large = RoundedCornerShape(14.dp),
    extraLarge = RoundedCornerShape(18.dp)
)

@Composable
fun BlaakSeekTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = BlaakSeekDarkColorScheme,
        typography = BlaakSeekTypography,
        shapes = BlaakSeekShapes,
        content = content
    )
}
