package com.ironpulse.app.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ironpulse.app.data.TrainingInsights
import com.ironpulse.app.ui.theme.EmeraldPr
import com.ironpulse.app.ui.theme.PurpleAccent
import com.ironpulse.app.ui.theme.SurfaceDark
import com.ironpulse.app.ui.theme.TextMuted
import com.ironpulse.app.ui.theme.TextPrimary
import com.ironpulse.shared.BodyMeasurement
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Waist, chest, arms, thighs and body fat over time. Hidden until one of them has been logged. */
@Composable
fun MeasurementTrendCard(measurements: List<BodyMeasurement>) {
    val available = remember(measurements) {
        TrainingInsights.MEASUREMENT_METRICS.filter { TrainingInsights.measurementSeries(measurements, it).isNotEmpty() }
    }
    if (available.isEmpty()) return
    var picked by remember { mutableStateOf(available.first()) }
    val metric = if (picked in available) picked else available.first()
    val series = remember(measurements, metric) { TrainingInsights.measurementSeries(measurements, metric) }
    val unit = TrainingInsights.measurementUnit(metric)

    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceDark),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().testTag("measurement_trend_card"),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Measurements over time", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                available.forEach { m ->
                    FilterChip(
                        selected = m == metric,
                        onClick = { picked = m },
                        label = { Text(m, fontSize = 11.sp) },
                        modifier = Modifier.testTag("measurement_chip_$m"),
                    )
                }
            }
            SimpleLineChart(values = series.map { it.second.toFloat() }, lineColor = PurpleAccent, goalLine = null)
            val first = series.first()
            val last = series.last()
            val fmt = DateTimeFormatter.ofPattern("d MMM yyyy")
            fun day(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate().format(fmt)
            val summary = if (series.size < 2) {
                "$metric: ${"%.1f".format(last.second)} $unit on ${day(last.first)}. Log it again to see the trend."
            } else {
                val change = last.second - first.second
                "$metric: ${"%.1f".format(last.second)} $unit, ${if (change >= 0) "+" else "−"}${"%.1f".format(kotlin.math.abs(change))} $unit since ${day(first.first)}"
            }
            Text(summary, color = if (series.size < 2) TextMuted else EmeraldPr, fontSize = 12.sp, modifier = Modifier.testTag("measurement_summary"))
        }
    }
}
