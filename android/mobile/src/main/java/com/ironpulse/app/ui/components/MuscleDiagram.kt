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
import com.ironpulse.app.ui.theme.AmberSecondary
import com.ironpulse.app.ui.theme.CoralPrimary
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
                Canvas(modifier = Modifier.size(110.dp, 190.dp)) {
                    drawFrontBody(
                        shoulders = muscleColor("shoulders"),
                        chest = muscleColor("chest"),
                        biceps = muscleColor("biceps"),
                        forearms = muscleColor("forearms"),
                        abs = muscleColor("abdominals"),
                        quads = muscleColor("quadriceps", "adductors", "abductors"),
                        calves = muscleColor("calves"),
                        neck = muscleColor("neck"),
                    )
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("BACK", color = TextMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Canvas(modifier = Modifier.size(110.dp, 190.dp)) {
                    drawBackBody(
                        traps = muscleColor("traps", "neck"),
                        shoulders = muscleColor("shoulders"),
                        lats = muscleColor("lats", "middle back"),
                        lowerBack = muscleColor("lower back"),
                        triceps = muscleColor("triceps"),
                        forearms = muscleColor("forearms"),
                        glutes = muscleColor("glutes"),
                        hamstrings = muscleColor("hamstrings"),
                        calves = muscleColor("calves"),
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LegendDot(CoralPrimary, "Primary")
            LegendDot(AmberSecondary, "Secondary")
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.size(10.dp).background(color, CircleShape))
        Spacer(Modifier.width(6.dp))
        Text(label, color = TextPrimary, fontSize = 12.sp)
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

    // Head
    drawCircle(Color(0xFF484F58), radius = w * 0.11f, center = Offset(cx, h * 0.08f))
    // Neck
    drawRoundRect(neck, Offset(cx - w * 0.05f, h * 0.14f), Size(w * 0.10f, h * 0.05f), r)
    // Shoulders
    drawRoundRect(shoulders, Offset(cx - w * 0.36f, h * 0.19f), Size(w * 0.15f, h * 0.11f), r)
    drawRoundRect(shoulders, Offset(cx + w * 0.21f, h * 0.19f), Size(w * 0.15f, h * 0.11f), r)
    // Chest
    drawRoundRect(chest, Offset(cx - w * 0.20f, h * 0.20f), Size(w * 0.40f, h * 0.13f), r)
    // Biceps
    drawRoundRect(biceps, Offset(cx - w * 0.37f, h * 0.31f), Size(w * 0.13f, h * 0.14f), r)
    drawRoundRect(biceps, Offset(cx + w * 0.24f, h * 0.31f), Size(w * 0.13f, h * 0.14f), r)
    // Forearms
    drawRoundRect(forearms, Offset(cx - w * 0.39f, h * 0.46f), Size(w * 0.11f, h * 0.14f), r)
    drawRoundRect(forearms, Offset(cx + w * 0.28f, h * 0.46f), Size(w * 0.11f, h * 0.14f), r)
    // Abs
    drawRoundRect(abs, Offset(cx - w * 0.17f, h * 0.34f), Size(w * 0.34f, h * 0.19f), r)
    // Quads
    drawRoundRect(quads, Offset(cx - w * 0.21f, h * 0.55f), Size(w * 0.18f, h * 0.22f), r)
    drawRoundRect(quads, Offset(cx + w * 0.03f, h * 0.55f), Size(w * 0.18f, h * 0.22f), r)
    // Calves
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

    // Head
    drawCircle(Color(0xFF484F58), radius = w * 0.11f, center = Offset(cx, h * 0.08f))
    // Traps
    drawRoundRect(traps, Offset(cx - w * 0.16f, h * 0.15f), Size(w * 0.32f, h * 0.08f), r)
    // Rear delts
    drawRoundRect(shoulders, Offset(cx - w * 0.36f, h * 0.19f), Size(w * 0.15f, h * 0.11f), r)
    drawRoundRect(shoulders, Offset(cx + w * 0.21f, h * 0.19f), Size(w * 0.15f, h * 0.11f), r)
    // Lats & mid back
    drawRoundRect(lats, Offset(cx - w * 0.20f, h * 0.24f), Size(w * 0.40f, h * 0.16f), r)
    // Lower back
    drawRoundRect(lowerBack, Offset(cx - w * 0.16f, h * 0.41f), Size(w * 0.32f, h * 0.10f), r)
    // Triceps
    drawRoundRect(triceps, Offset(cx - w * 0.37f, h * 0.31f), Size(w * 0.13f, h * 0.14f), r)
    drawRoundRect(triceps, Offset(cx + w * 0.24f, h * 0.31f), Size(w * 0.13f, h * 0.14f), r)
    // Forearms
    drawRoundRect(forearms, Offset(cx - w * 0.39f, h * 0.46f), Size(w * 0.11f, h * 0.14f), r)
    drawRoundRect(forearms, Offset(cx + w * 0.28f, h * 0.46f), Size(w * 0.11f, h * 0.14f), r)
    // Glutes
    drawRoundRect(glutes, Offset(cx - w * 0.21f, h * 0.52f), Size(w * 0.42f, h * 0.10f), r)
    // Hamstrings
    drawRoundRect(hamstrings, Offset(cx - w * 0.21f, h * 0.63f), Size(w * 0.18f, h * 0.15f), r)
    drawRoundRect(hamstrings, Offset(cx + w * 0.03f, h * 0.63f), Size(w * 0.18f, h * 0.15f), r)
    // Calves
    drawRoundRect(calves, Offset(cx - w * 0.19f, h * 0.79f), Size(w * 0.14f, h * 0.18f), r)
    drawRoundRect(calves, Offset(cx + w * 0.05f, h * 0.79f), Size(w * 0.14f, h * 0.18f), r)
}
