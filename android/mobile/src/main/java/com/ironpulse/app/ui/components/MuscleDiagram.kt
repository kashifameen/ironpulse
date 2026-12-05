package com.ironpulse.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ironpulse.app.data.RecoveryState
import com.ironpulse.app.ui.theme.AmberSecondary
import com.ironpulse.app.ui.theme.CoralPrimary
import com.ironpulse.app.ui.theme.EmeraldPr
import com.ironpulse.app.ui.theme.SurfaceElevated
import com.ironpulse.app.ui.theme.TextMuted
import com.ironpulse.app.ui.theme.TextPrimary

@Composable
fun MuscleDiagram(
    primaryMuscles: List<String>,
    secondaryMuscles: List<String>,
    modifier: Modifier = Modifier,
) {
    val primary = primaryMuscles.map { it.lowercase() }.toSet()
    val secondary = secondaryMuscles.map { it.lowercase() }.toSet()

    fun muscleColor(vararg keys: String): Color {
        if (keys.any { it in primary }) return CoralPrimary
        if (keys.any { it in secondary }) return AmberSecondary
        return Color(0xFF30363D)
    }

    MuscleBodyCanvas(
        colorFor = { keys -> muscleColor(*keys) },
        legend = listOf(CoralPrimary to "Primary", AmberSecondary to "Secondary"),
        modifier = modifier,
    )
}

@Composable
fun MuscleRecoveryHeatmap(
    recoveryMap: Map<String, RecoveryState>,
    modifier: Modifier = Modifier,
) {
    fun colorFor(vararg keys: String): Color {
        val states = keys.mapNotNull { recoveryMap[it] }
        return when {
            RecoveryState.FATIGUED in states -> CoralPrimary
            RecoveryState.RECOVERING in states -> AmberSecondary
            else -> EmeraldPr.copy(alpha = 0.72f)
        }
    }

    MuscleBodyCanvas(
        colorFor = { keys -> colorFor(*keys) },
        legend = listOf(
            EmeraldPr to "Fresh",
            AmberSecondary to "Recovering (24-48h)",
            CoralPrimary to "Fatigued (<24h)",
        ),
        modifier = modifier,
    )
}

@Composable
private fun MuscleBodyCanvas(
    colorFor: (Array<out String>) -> Color,
    legend: List<Pair<Color, String>>,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(SurfaceElevated, RoundedCornerShape(14.dp))
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("FRONT", color = TextMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Canvas(modifier = Modifier.size(105.dp, 178.dp)) {
                    drawFrontBody(
                        shoulders = colorFor(arrayOf("shoulders")),
                        chest = colorFor(arrayOf("chest")),
                        biceps = colorFor(arrayOf("biceps")),
                        forearms = colorFor(arrayOf("forearms")),
                        abs = colorFor(arrayOf("abdominals")),
                        quads = colorFor(arrayOf("quadriceps", "adductors", "abductors")),
                        calves = colorFor(arrayOf("calves")),
                        neck = colorFor(arrayOf("neck")),
                    )
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("BACK", color = TextMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Canvas(modifier = Modifier.size(105.dp, 178.dp)) {
                    drawBackBody(
                        traps = colorFor(arrayOf("traps", "neck")),
                        shoulders = colorFor(arrayOf("shoulders")),
                        lats = colorFor(arrayOf("lats", "middle back")),
                        lowerBack = colorFor(arrayOf("lower back")),
                        triceps = colorFor(arrayOf("triceps")),
                        forearms = colorFor(arrayOf("forearms")),
                        glutes = colorFor(arrayOf("glutes")),
                        hamstrings = colorFor(arrayOf("hamstrings")),
                        calves = colorFor(arrayOf("calves")),
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            legend.forEach { (color, label) -> LegendDot(color, label) }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.size(9.dp).background(color, CircleShape))
        Spacer(Modifier.width(5.dp))
        Text(label, color = TextPrimary, fontSize = 11.sp)
    }
}

private fun DrawScope.drawFrontBody(
    shoulders: Color,
    chest: Color,
    biceps: Color,
    forearms: Color,
    abs: Color,
    quads: Color,
    calves: Color,
    neck: Color,
) {
    val w = size.width
    val h = size.height
    val cx = w / 2f
    val r = CornerRadius(10f, 10f)

    drawCircle(Color(0xFF484F58), radius = w * 0.11f, center = Offset(cx, h * 0.08f))
    drawRoundRect(neck, Offset(cx - w * 0.05f, h * 0.14f), Size(w * 0.10f, h * 0.05f), r)
    drawRoundRect(shoulders, Offset(cx - w * 0.36f, h * 0.19f), Size(w * 0.15f, h * 0.11f), r)
    drawRoundRect(shoulders, Offset(cx + w * 0.21f, h * 0.19f), Size(w * 0.15f, h * 0.11f), r)
    drawRoundRect(chest, Offset(cx - w * 0.20f, h * 0.20f), Size(w * 0.40f, h * 0.13f), r)
    drawRoundRect(biceps, Offset(cx - w * 0.37f, h * 0.31f), Size(w * 0.13f, h * 0.14f), r)
    drawRoundRect(biceps, Offset(cx + w * 0.24f, h * 0.31f), Size(w * 0.13f, h * 0.14f), r)
    drawRoundRect(forearms, Offset(cx - w * 0.39f, h * 0.46f), Size(w * 0.11f, h * 0.14f), r)
    drawRoundRect(forearms, Offset(cx + w * 0.28f, h * 0.46f), Size(w * 0.11f, h * 0.14f), r)
    drawRoundRect(abs, Offset(cx - w * 0.17f, h * 0.34f), Size(w * 0.34f, h * 0.19f), r)
    drawRoundRect(quads, Offset(cx - w * 0.21f, h * 0.55f), Size(w * 0.18f, h * 0.22f), r)
    drawRoundRect(quads, Offset(cx + w * 0.03f, h * 0.55f), Size(w * 0.18f, h * 0.22f), r)
    drawRoundRect(calves, Offset(cx - w * 0.19f, h * 0.79f), Size(w * 0.14f, h * 0.18f), r)
    drawRoundRect(calves, Offset(cx + w * 0.05f, h * 0.79f), Size(w * 0.14f, h * 0.18f), r)
}

private fun DrawScope.drawBackBody(
    traps: Color,
    shoulders: Color,
    lats: Color,
    lowerBack: Color,
    triceps: Color,
    forearms: Color,
    glutes: Color,
    hamstrings: Color,
    calves: Color,
) {
    val w = size.width
    val h = size.height
    val cx = w / 2f
    val r = CornerRadius(10f, 10f)

    drawCircle(Color(0xFF484F58), radius = w * 0.11f, center = Offset(cx, h * 0.08f))
    drawRoundRect(traps, Offset(cx - w * 0.16f, h * 0.15f), Size(w * 0.32f, h * 0.08f), r)
    drawRoundRect(shoulders, Offset(cx - w * 0.36f, h * 0.19f), Size(w * 0.15f, h * 0.11f), r)
    drawRoundRect(shoulders, Offset(cx + w * 0.21f, h * 0.19f), Size(w * 0.15f, h * 0.11f), r)
    drawRoundRect(lats, Offset(cx - w * 0.20f, h * 0.24f), Size(w * 0.40f, h * 0.16f), r)
    drawRoundRect(lowerBack, Offset(cx - w * 0.16f, h * 0.41f), Size(w * 0.32f, h * 0.10f), r)
    drawRoundRect(triceps, Offset(cx - w * 0.37f, h * 0.31f), Size(w * 0.13f, h * 0.14f), r)
    drawRoundRect(triceps, Offset(cx + w * 0.24f, h * 0.31f), Size(w * 0.13f, h * 0.14f), r)
    drawRoundRect(forearms, Offset(cx - w * 0.39f, h * 0.46f), Size(w * 0.11f, h * 0.14f), r)
    drawRoundRect(forearms, Offset(cx + w * 0.28f, h * 0.46f), Size(w * 0.11f, h * 0.14f), r)
    drawRoundRect(glutes, Offset(cx - w * 0.21f, h * 0.52f), Size(w * 0.42f, h * 0.10f), r)
    drawRoundRect(hamstrings, Offset(cx - w * 0.21f, h * 0.63f), Size(w * 0.18f, h * 0.15f), r)
    drawRoundRect(hamstrings, Offset(cx + w * 0.03f, h * 0.63f), Size(w * 0.18f, h * 0.15f), r)
    drawRoundRect(calves, Offset(cx - w * 0.19f, h * 0.79f), Size(w * 0.14f, h * 0.18f), r)
    drawRoundRect(calves, Offset(cx + w * 0.05f, h * 0.79f), Size(w * 0.14f, h * 0.18f), r)
}
