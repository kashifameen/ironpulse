package com.ironpulse.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val BgDark = Color(0xFF0E1117)
val SurfaceDark = Color(0xFF161B22)
val SurfaceElevated = Color(0xFF21262D)
val ElectricBlue = Color(0xFF3B82F6)
val EmeraldPr = Color(0xFF10B981)
val CoralPrimary = Color(0xFFEF4444)
val AmberSecondary = Color(0xFFF59E0B)
val TextPrimary = Color(0xFFF0F6FC)
val TextMuted = Color(0xFF8B949E)

private val IronPulseDarkScheme = darkColorScheme(
    primary = ElectricBlue,
    onPrimary = Color.White,
    secondary = EmeraldPr,
    onSecondary = Color.Black,
    tertiary = AmberSecondary,
    background = BgDark,
    onBackground = TextPrimary,
    surface = SurfaceDark,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceElevated,
    onSurfaceVariant = TextMuted,
    error = CoralPrimary,
)

@Composable
fun IronPulseTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = IronPulseDarkScheme,
        content = content,
    )
}
