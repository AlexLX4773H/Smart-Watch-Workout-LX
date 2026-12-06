package com.reppulse.wear.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme

object RepPulseColors {
    val PureBlack = Color(0xFF000000)
    val SurfaceDark = Color(0xFF141816)
    val SurfaceElevated = Color(0xFF1E2421)
    val VoltLime = Color(0xFFC6FF00)
    val ElectricCyan = Color(0xFF2CE6D8)
    val AmberAccent = Color(0xFFFFB74D)
    val CoralError = Color(0xFFFF5252)
    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xFFA9B7B0)
    val OutlineDim = Color(0xFF39443E)
}

private val RepPulseColorScheme = ColorScheme(
    primary = RepPulseColors.VoltLime,
    onPrimary = Color(0xFF0B1200),
    primaryContainer = Color(0xFF283A00),
    onPrimaryContainer = RepPulseColors.VoltLime,
    secondary = RepPulseColors.ElectricCyan,
    onSecondary = Color(0xFF00201E),
    secondaryContainer = Color(0xFF0A3835),
    onSecondaryContainer = RepPulseColors.ElectricCyan,
    tertiary = RepPulseColors.AmberAccent,
    onTertiary = Color(0xFF291800),
    background = RepPulseColors.PureBlack,
    onBackground = RepPulseColors.TextPrimary,
    surfaceContainerLow = Color(0xFF0D100F),
    surfaceContainer = RepPulseColors.SurfaceDark,
    surfaceContainerHigh = RepPulseColors.SurfaceElevated,
    onSurface = RepPulseColors.TextPrimary,
    onSurfaceVariant = RepPulseColors.TextSecondary,
    outline = RepPulseColors.OutlineDim,
    outlineVariant = Color(0xFF262E2A),
    error = RepPulseColors.CoralError,
    onError = Color(0xFF2B0000),
)

@Composable
fun RepPulseTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = RepPulseColorScheme,
        content = content,
    )
}
