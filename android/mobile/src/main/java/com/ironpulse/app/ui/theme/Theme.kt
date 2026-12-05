package com.ironpulse.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

val BgDark = Color(0xFF090D16)
val SurfaceDark = Color(0xFF131B2E)
val SurfaceElevated = Color(0xFF1D2842)
val BorderSubtle = Color(0xFF2D3E63)

// Vibrant athletic neon accent palette
val ElectricBlue = Color(0xFF3B82F6)
val CyanAccent = Color(0xFF06B6D4)
val TealBright = Color(0xFF14B8A6)
val PurpleAccent = Color(0xFFA855F7)
val MagentaAccent = Color(0xFFEC4899)
val EmeraldPr = Color(0xFF10B981)
val LimeGlow = Color(0xFF34D399)
val CoralPrimary = Color(0xFFFF5A5F)
val SunsetOrange = Color(0xFFFB923C)
val AmberSecondary = Color(0xFFF59E0B)
val GoldPr = Color(0xFFFBBF24)

val TextPrimary = Color(0xFFF8FAFC)
val TextMuted = Color(0xFF94A3B8)

// Signature gradients for hero cards & motivational banners
val HeroBlueGradient = Brush.linearGradient(listOf(Color(0xFF1D4ED8), Color(0xFF0E7490), Color(0xFF131B2E)))
val QuotePurpleGradient = Brush.linearGradient(listOf(Color(0xFF581C87), Color(0xFF9D174D), Color(0xFF1E1B4B)))
val FireStreakGradient = Brush.linearGradient(listOf(Color(0xFFEA580C), Color(0xFFDC2626)))
val EmeraldWinGradient = Brush.linearGradient(listOf(Color(0xFF059669), Color(0xFF0D9488)))
val RestTimerGradient = Brush.linearGradient(listOf(Color(0xFF1E3A8A), Color(0xFF164E63)))
val FitbitGradient = Brush.linearGradient(listOf(Color(0xFF0F766E), Color(0xFF1D4ED8)))

/** Returns a vibrant semantic accent colour for any muscle group. */
fun muscleAccentColor(muscle: String?): Color = when (muscle?.lowercase()?.trim()) {
    "chest" -> CoralPrimary
    "lats", "middle back", "lower back", "traps" -> CyanAccent
    "quadriceps", "hamstrings", "glutes", "calves", "adductors", "abductors" -> EmeraldPr
    "shoulders", "neck" -> SunsetOrange
    "biceps", "triceps", "forearms" -> PurpleAccent
    "abdominals" -> MagentaAccent
    else -> ElectricBlue
}

/** Returns a vibrant semantic colour for workout goals. */
fun goalAccentColor(goal: String?): Color = when (goal?.lowercase()) {
    "muscle_building" -> PurpleAccent
    "strength" -> SunsetOrange
    "fat_loss" -> CoralPrimary
    "athletic" -> CyanAccent
    else -> ElectricBlue
}

private val IronPulseDarkScheme = darkColorScheme(
    primary = ElectricBlue,
    onPrimary = Color.White,
    secondary = EmeraldPr,
    onSecondary = Color.Black,
    tertiary = MagentaAccent,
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
