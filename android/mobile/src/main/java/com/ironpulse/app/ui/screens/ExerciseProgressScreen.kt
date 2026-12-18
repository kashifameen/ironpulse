package com.ironpulse.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ironpulse.app.IronPulseViewModel
import com.ironpulse.app.data.ProgressiveOverloadEngine
import com.ironpulse.app.data.StallAdvice
import com.ironpulse.app.data.TrainingInsights
import com.ironpulse.app.ui.components.SimpleLineChart
import com.ironpulse.app.ui.theme.AmberSecondary
import com.ironpulse.app.ui.theme.BgDark
import com.ironpulse.app.ui.theme.CyanAccent
import com.ironpulse.app.ui.theme.ElectricBlue
import com.ironpulse.app.ui.theme.EmeraldPr
import com.ironpulse.app.ui.theme.GoldPr
import com.ironpulse.app.ui.theme.SurfaceDark
import com.ironpulse.app.ui.theme.TextMuted
import com.ironpulse.app.ui.theme.TextPrimary
import com.ironpulse.shared.SetType
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val progressDateFormat = DateTimeFormatter.ofPattern("d MMM yyyy")

private fun progressDate(epochMs: Long): String =
    Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).toLocalDate().format(progressDateFormat)

/**
 * Everything about one exercise on one page: trend chart (estimated 1RM, top weight or volume),
 * best lifts at common rep counts, stall advice when it has stopped improving, and every session.
 */
@Composable
fun ExerciseProgressDialog(
    vm: IronPulseViewModel,
    exerciseId: String,
    exerciseName: String,
    onDismiss: () -> Unit,
) {
    val history by vm.history.collectAsState()
    val settings by vm.settings.collectAsState()
    val unit = settings.weightUnit
    val isCardio = remember(exerciseId) { vm.isCardioExercise(exerciseId) }
    val points = remember(exerciseId, history) { vm.exerciseHistoryPoints(exerciseId) }
    val records = remember(exerciseId, history) { vm.repMaxRecords(exerciseId) }
    val sessions = remember(exerciseId, history) { vm.exerciseSessions(exerciseId) }
    val stall = remember(exerciseId, history) { if (isCardio) null else vm.stallAdviceFor(exerciseId, exerciseName) }
    var metric by remember { mutableIntStateOf(0) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(BgDark)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("PROGRESS", color = CyanAccent, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                    Text(
                        exerciseName,
                        color = TextPrimary,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.testTag("exercise_progress_title"),
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.testTag("exercise_progress_close")) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = TextMuted)
                }
            }

            if (sessions.isEmpty()) {
                Text(
                    "Nothing logged for this exercise yet. Finish a workout that includes it and its progress shows here.",
                    color = TextMuted,
                    fontSize = 13.sp,
                    modifier = Modifier.testTag("exercise_progress_empty"),
                )
                return@Column
            }

            if (isCardio) {
                val chrono = sessions.reversed()
                val minutes = chrono.map { s -> s.sets.sumOf { it.durationSeconds } / 60f }
                val distance = chrono.map { s -> (s.sets.sumOf { it.distanceMeters } / TrainingInsights.metersPerDistanceUnit(unit)).toFloat() }
                ProgressCard("Trend") {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Minutes", "Distance (${TrainingInsights.distanceUnit(unit)})").forEachIndexed { i, label ->
                            FilterChip(selected = metric == i, onClick = { metric = i }, label = { Text(label, fontSize = 11.sp) })
                        }
                    }
                    SimpleLineChart(values = if (metric == 0) minutes else distance, lineColor = ElectricBlue, goalLine = null)
                    Text("${sessions.size} sessions", color = TextMuted, fontSize = 12.sp)
                }
            } else if (points.isNotEmpty()) {
                val labels = listOf("Est. 1RM", "Top weight", "Volume")
                val values = when (metric) {
                    1 -> points.map { it.maxWeight.toFloat() }
                    2 -> points.map { it.totalVolume.toFloat() }
                    else -> points.map { it.bestE1Rm.toFloat() }
                }
                ProgressCard("Trend") {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        labels.forEachIndexed { i, label ->
                            FilterChip(
                                selected = metric == i,
                                onClick = { metric = i },
                                label = { Text(label, fontSize = 11.sp) },
                                modifier = Modifier.testTag("progress_metric_$i"),
                            )
                        }
                    }
                    SimpleLineChart(values = values, lineColor = ElectricBlue, goalLine = null)
                    val best = points.maxBy { it.bestE1Rm }
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        ProgressStat("Best est. 1RM", "${ProgressiveOverloadEngine.formatWeight(best.bestE1Rm)} $unit", EmeraldPr)
                        ProgressStat("Heaviest", "${ProgressiveOverloadEngine.formatWeight(points.maxOf { it.maxWeight })} $unit", GoldPr)
                        ProgressStat("Sessions", "${points.size}", CyanAccent)
                    }
                }
            }

            stall?.let { StallCard(it) }

            if (records.isNotEmpty()) {
                ProgressCard("Best lifts") {
                    Text("The heaviest weight you've lifted for at least this many reps.", color = TextMuted, fontSize = 11.sp)
                    records.forEach { r ->
                        Row(
                            modifier = Modifier.fillMaxWidth().testTag("rep_record_${r.reps}"),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("${r.reps} rep${if (r.reps == 1) "" else "s"}", color = TextPrimary, fontSize = 13.sp, modifier = Modifier.width(70.dp))
                            Text(
                                "${ProgressiveOverloadEngine.formatWeight(r.weight)} $unit × ${r.actualReps}",
                                color = GoldPr,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(progressDate(r.dateEpochMs), color = TextMuted, fontSize = 12.sp)
                        }
                    }
                }
            }

            ProgressCard("Sessions") {
                sessions.take(40).forEach { s ->
                    Column(modifier = Modifier.fillMaxWidth().testTag("progress_session")) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(progressDate(s.dateEpochMs), color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text(s.workoutName, color = TextMuted, fontSize = 12.sp)
                        }
                        val line = s.sets.joinToString("  ·  ") { set ->
                            when {
                                TrainingInsights.isCardioSet(set) -> TrainingInsights.cardioLabel(set, unit)
                                else -> {
                                    val tag = if (set.setType == SetType.WARMUP) "W " else ""
                                    "$tag${ProgressiveOverloadEngine.formatWeight(set.weight)}×${set.reps}${if (set.isPr) " 🏆" else ""}"
                                }
                            }
                        }
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            Text(line, color = CyanAccent, fontSize = 12.sp)
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                }
                if (sessions.size > 40) Text("Showing the latest 40 of ${sessions.size}.", color = TextMuted, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun ProgressCard(title: String, content: @Composable () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceDark),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            content()
        }
    }
}

@Composable
private fun ProgressStat(label: String, value: String, color: androidx.compose.ui.graphics.Color) {
    Column {
        Text(value, color = color, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Text(label, color = TextMuted, fontSize = 11.sp)
    }
}

/** Shown wherever a stalled lift appears: what "stalled" means here and what to try, best first. */
@Composable
fun StallCard(advice: StallAdvice, modifier: Modifier = Modifier, onPick: ((com.ironpulse.app.data.StallOption) -> Unit)? = null) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(AmberSecondary.copy(alpha = 0.12f), RoundedCornerShape(10.dp))
            .border(1.dp, AmberSecondary.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
            .padding(10.dp)
            .testTag("stall_card"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            "STALLED · no improvement in ${advice.sessions} sessions, deload included",
            color = AmberSecondary,
            fontSize = 10.sp,
            fontWeight = FontWeight.ExtraBold,
        )
        advice.options.forEachIndexed { i, option ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(option.title, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text(option.detail, color = TextMuted, fontSize = 11.sp, lineHeight = 14.sp)
                }
                if (onPick != null) {
                    androidx.compose.material3.TextButton(
                        onClick = { onPick(option) },
                        modifier = Modifier.testTag("stall_option_$i"),
                    ) { Text("Do it", color = AmberSecondary, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp) }
                }
            }
        }
    }
}
