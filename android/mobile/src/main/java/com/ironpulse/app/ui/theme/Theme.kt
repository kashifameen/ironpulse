package com.ironpulse.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val BgDark = Color(0xFF0B0F17)
val SurfaceDark = Color(0xFF141B26)
val SurfaceElevated = Color(0xFF1E293B)
val BorderSubtle = Color(0xFF283548)
val ElectricBlue = Color(0xFF3B82F6)
val CyanAccent = Color(0xFF06B6D4)
val PurpleAccent = Color(0xFFA855F7)
val EmeraldPr = Color(0xFF10B981)
val CoralPrimary = Color(0xFFEF4444)
val AmberSecondary = Color(0xFFF59E0B)
val TextPrimary = Color(0xFFF8FAFC)
val TextMuted = Color(0xFF94A3B8)

private val IronPulseDarkScheme = darkColorScheme(
    primary = ElectricBlue,
    onPrimary = Color.White,
    secondary = EmeraldPr,
    onSecondary = Color.Black,
    tertiary = PurpleAccent,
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
