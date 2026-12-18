package com.ironpulse.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.ironpulse.app.ui.theme.EmeraldPr
import com.ironpulse.app.ui.theme.GoldPr
import com.ironpulse.app.ui.theme.SurfaceElevated

/** A plain trend line (oldest value on the left) with an optional dashed goal line and overlay curve. */
@Composable
fun SimpleLineChart(
    values: List<Float>,
    lineColor: Color,
    goalLine: Float?,
    overlayValues: List<Float>? = null,
    overlayColor: Color = GoldPr,
) {
    if (values.isEmpty()) return
    val allVals = buildList {
        addAll(values)
        overlayValues?.let { addAll(it) }
        goalLine?.let { add(it) }
    }
    val minV = (allVals.minOrNull() ?: 0f) * 0.97f
    val maxV = ((allVals.maxOrNull() ?: 1f) * 1.03f).coerceAtLeast(minV + 1f)

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(140.dp)
            .background(SurfaceElevated, RoundedCornerShape(12.dp))
            .padding(14.dp),
    ) {
        val w = size.width
        val h = size.height

        fun yFor(v: Float): Float = h - ((v - minV) / (maxV - minV)).coerceIn(0f, 1f) * h

        // Optional dashed goal line
        goalLine?.let { g ->
            val gy = yFor(g)
            drawLine(
                color = EmeraldPr.copy(alpha = 0.7f),
                start = Offset(0f, gy),
                end = Offset(w, gy),
                strokeWidth = 3f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f),
            )
        }

        // Primary series (raw scale points or e1RM)
        if (values.size == 1) {
            drawCircle(lineColor, radius = 8f, center = Offset(w / 2f, yFor(values[0])))
        } else {
            val stepX = w / (values.size - 1).coerceAtLeast(1)
            val path = Path()
            values.forEachIndexed { idx, v ->
                val pt = Offset(idx * stepX, yFor(v))
                if (idx == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
            }
            drawPath(path, color = lineColor, style = Stroke(width = if (overlayValues != null) 3.5f else 6f))
            values.forEachIndexed { idx, v ->
                drawCircle(lineColor, radius = if (overlayValues != null) 5f else 7f, center = Offset(idx * stepX, yFor(v)))
            }
        }

        // Optional smooth overlay curve (e.g. MacroFactor EMA True Weight Trend!)
        if (!overlayValues.isNullOrEmpty() && overlayValues.size > 1) {
            val stepX = w / (overlayValues.size - 1).coerceAtLeast(1)
            val trendPath = Path()
            overlayValues.forEachIndexed { idx, v ->
                val pt = Offset(idx * stepX, yFor(v))
                if (idx == 0) trendPath.moveTo(pt.x, pt.y) else trendPath.lineTo(pt.x, pt.y)
            }
            drawPath(trendPath, color = overlayColor, style = Stroke(width = 6.5f))
        }
    }
}
