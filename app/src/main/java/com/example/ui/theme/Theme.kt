package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val ColorError = androidx.compose.ui.graphics.Color(0xFFFF5252)

private val LuchaColorScheme = darkColorScheme(
    primary = CrimsonStrike,
    onPrimary = TextPrimary,
    primaryContainer = CrimsonDark,
    onPrimaryContainer = TextPrimary,
    secondary = ElectricCyan,
    onSecondary = ObsidianVoid,
    secondaryContainer = CyanDark,
    onSecondaryContainer = TextPrimary,
    tertiary = ArcadeGold,
    onTertiary = ObsidianVoid,
    background = ObsidianVoid,
    onBackground = TextPrimary,
    surface = ArenaSurface,
    onSurface = TextPrimary,
    surfaceVariant = ArenaSurfaceHigh,
    onSurfaceVariant = TextSecondary,
    outline = PanelBorder,
    error = ColorError,
)

private val LuchaShapes = Shapes(
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(10.dp),
    large = RoundedCornerShape(14.dp),
    extraLarge = RoundedCornerShape(20.dp),
)

@Composable
fun LuchaDojoTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LuchaColorScheme,
        typography = AppTypography,
        shapes = LuchaShapes,
        content = content
    )
}
