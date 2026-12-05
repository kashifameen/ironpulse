package com.ironpulse.app.ui.screens

import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ironpulse.app.IronPulseViewModel
import com.ironpulse.app.data.ProgressiveOverloadEngine
import com.ironpulse.app.ui.theme.AmberSecondary
import com.ironpulse.app.ui.theme.BgDark
import com.ironpulse.app.ui.theme.CoralPrimary
import com.ironpulse.app.ui.theme.CyanAccent
import com.ironpulse.app.ui.theme.ElectricBlue
import com.ironpulse.app.ui.theme.EmeraldPr
import com.ironpulse.app.ui.theme.PurpleAccent
import com.ironpulse.app.ui.theme.SurfaceDark
import com.ironpulse.app.ui.theme.SurfaceElevated
import com.ironpulse.app.ui.theme.TextMuted
import com.ironpulse.app.ui.theme.TextPrimary
import com.ironpulse.shared.CompletedWorkout
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HistoryScreen(
    vm: IronPulseViewModel,
    onRepeatWorkout: (CompletedWorkout) -> Unit,
) {
    val context = LocalContext.current
    val history by vm.history.collectAsState()
    val measurements by vm.measurements.collectAsState()
    val settings by vm.settings.collectAsState()
    val dateFmt = remember { SimpleDateFormat("EEE, MMM d • HH:mm", Locale.getDefault()) }
    val shortDateFmt = remember { SimpleDateFormat("MMM d", Locale.getDefault()) }

    var subTab by remember { mutableIntStateOf(0) } // 0=Analytics, 1=Body, 2=History
    var detailWorkout by remember { mutableStateOf<CompletedWorkout?>(null) }
    var showLogBodyDialog by remember { mutableStateOf(false) }

    val streaks = remember(history, settings.weeklyWorkoutGoal) { vm.streakStats() }
    val badges = remember(history, measurements, settings.weeklyWorkoutGoal) { vm.achievementBadges() }
    val weeklyMuscles = remember(history) { vm.weeklyMuscleSets() }

    val loggedExercises = remember(history) {
        history.flatMap { wk -> wk.exercises.map { it.exerciseId to it.exerciseName } }
            .distinctBy { it.first }
    }
    var selectedExId by remember(loggedExercises) {
        mutableStateOf(loggedExercises.firstOrNull()?.first)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgDark)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text("Progress & Analytics", color = TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Analytics", "Body Tracker", "History (${history.size})").forEachIndexed { idx, label ->
                FilterChip(
                    selected = subTab == idx,
                    onClick = { subTab = idx },
                    label = { Text(label, fontSize = 12.sp) },
                )
            }
        }
        Spacer(Modifier.height(10.dp))

        when (subTab) {
            0 -> {
                // ANALYTICS & CHARTS
                Column(
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    val totalVolume = history.sumOf { it.totalVolume }.toInt()
                    val totalPrs = history.sumOf { it.prCount }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatCard("Workouts", "${history.size}", ElectricBlue, Modifier.weight(1f))
                        StatCard("Volume", "$totalVolume ${settings.weightUnit}", EmeraldPr, Modifier.weight(1f))
                        StatCard("PRs", "$totalPrs", AmberSecondary, Modifier.weight(1f))
                        StatCard("Streak", "${streaks.weekStreak}w", PurpleAccent, Modifier.weight(1f))
                    }

                    // Per-Exercise e1RM Strength Progression Chart
                    Card(
                        colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Exercise Strength Trend (Est. 1RM)", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            if (loggedExercises.isEmpty()) {
                                Text("Complete a workout to unlock per-exercise 1RM charts.", color = TextMuted, fontSize = 12.sp)
                            } else {
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    loggedExercises.take(15).forEach { (id, name) ->
                                        FilterChip(
                                            selected = selectedExId == id,
                                            onClick = { selectedExId = id },
                                            label = { Text(name, fontSize = 11.sp) },
                                        )
                                    }
                                }
                                val points = remember(selectedExId, history) {
                                    selectedExId?.let { vm.exerciseHistoryPoints(it) }.orEmpty()
                                }
                                if (points.isNotEmpty()) {
                                    val latest = points.last()
                                    val best = points.maxBy { it.bestE1Rm }
                                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                        Text(
                                            "Best e1RM: ${ProgressiveOverloadEngine.formatWeight(best.bestE1Rm)} ${settings.weightUnit}",
                                            color = EmeraldPr,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Text(
                                            "Latest: ${latest.bestSetLabel}",
                                            color = CyanAccent,
                                            fontSize = 12.sp,
                                        )
                                    }
                                    SimpleLineChart(
                                        values = points.map { it.bestE1Rm.toFloat() },
                                        lineColor = ElectricBlue,
                                        goalLine = null,
                                    )
                                }
                            }
                        }
                    }

                    // Weekly Muscle Volume Breakdown (Target 10-20 sets/week)
                    Card(
                        colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Weekly Sets per Muscle (7-Day)", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text("Hypertrophy sweet spot: 10–20 working sets/week", color = TextMuted, fontSize = 11.sp)
                            if (weeklyMuscles.isEmpty()) {
                                Text("No working sets logged in the last 7 days yet.", color = TextMuted, fontSize = 12.sp)
                            } else {
                                weeklyMuscles.entries.take(8).forEach { (muscle, sets) ->
                                    val barColor = when {
                                        sets >= 10 -> EmeraldPr
                                        sets >= 6 -> ElectricBlue
                                        else -> AmberSecondary
                                    }
                                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text(muscle.replaceFirstChar { it.uppercase() }, color = TextPrimary, fontSize = 12.sp)
                                            Text("$sets / 16 sets", color = barColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                        LinearProgressIndicator(
                                            progress = { (sets / 16f).coerceIn(0f, 1f) },
                                            modifier = Modifier.fillMaxWidth().height(6.dp),
                                            color = barColor,
                                            trackColor = SurfaceElevated,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Achievements & Badges
                    Card(
                        colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Milestones & Badges", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            badges.forEach { b ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            if (b.unlocked) AmberSecondary.copy(alpha = 0.14f) else SurfaceElevated,
                                            RoundedCornerShape(10.dp),
                                        )
                                        .border(
                                            1.dp,
                                            if (b.unlocked) AmberSecondary.copy(alpha = 0.5f) else Color.Transparent,
                                            RoundedCornerShape(10.dp),
                                        )
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                        Icon(
                                            Icons.Default.EmojiEvents,
                                            contentDescription = null,
                                            tint = if (b.unlocked) AmberSecondary else TextMuted,
                                            modifier = Modifier.size(22.dp),
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Column {
                                            Text(b.title, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                            Text(b.subtitle, color = TextMuted, fontSize = 11.sp)
                                        }
                                    }
                                    Text(
                                        text = if (b.unlocked) "UNLOCKED" else b.progressText,
                                        color = if (b.unlocked) EmeraldPr else TextMuted,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(80.dp))
                }
            }

            1 -> {
                // BODY TRACKER
                Column(
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Button(
                        onClick = { showLogBodyDialog = true },
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Log Bodyweight & Measurements", fontWeight = FontWeight.Bold)
                    }

                    val weightPoints = measurements.mapNotNull { it.bodyWeight }.reversed()
                    if (weightPoints.isNotEmpty()) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                val latestW = weightPoints.last()
                                val goalW = settings.goalBodyWeight
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Bodyweight Trend", color = TextPrimary, fontWeight = FontWeight.Bold)
                                    Text(
                                        "${ProgressiveOverloadEngine.formatWeight(latestW)} ${settings.weightUnit}",
                                        color = CyanAccent,
                                        fontWeight = FontWeight.ExtraBold,
                                    )
                                }
                                if (goalW != null) {
                                    val diff = latestW - goalW
                                    Text(
                                        "Goal: ${ProgressiveOverloadEngine.formatWeight(goalW)} ${settings.weightUnit} (${if (diff >= 0) "+" else ""}${"%.1f".format(diff)} ${settings.weightUnit} away)",
                                        color = EmeraldPr,
                                        fontSize = 12.sp,
                                    )
                                }
                                SimpleLineChart(
                                    values = weightPoints.map { it.toFloat() },
                                    lineColor = CyanAccent,
                                    goalLine = goalW?.toFloat(),
                                )
                            }
                        }
                    }

                    if (measurements.isEmpty()) {
                        Text("No body logs yet. Track your morning weight & tape measurements to watch your transformation.", color = TextMuted, fontSize = 13.sp)
                    } else {
                        measurements.forEach { m ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(shortDateFmt.format(Date(m.dateEpochMs)), color = TextMuted, fontSize = 11.sp)
                                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        m.bodyWeight?.let {
                                            Text("Weight: ${ProgressiveOverloadEngine.formatWeight(it)} ${settings.weightUnit}", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                        }
                                        m.bodyFatPct?.let { Text("BF: ${"%.1f".format(it)}%", color = CyanAccent, fontSize = 13.sp) }
                                    }
                                    val tape = listOfNotNull(
                                        m.chestCm?.let { "Chest ${it}cm" },
                                        m.waistCm?.let { "Waist ${it}cm" },
                                        m.armsCm?.let { "Arms ${it}cm" },
                                        m.thighsCm?.let { "Thighs ${it}cm" },
                                    ).joinToString(" • ")
                                    if (tape.isNotBlank()) Text(tape, color = TextMuted, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(80.dp))
                }
            }

            2 -> {
                // FULL WORKOUT HISTORY
                Column(modifier = Modifier.fillMaxSize()) {
                    if (history.isNotEmpty()) {
                        OutlinedButton(
                            onClick = {
                                val csv = vm.exportHistoryCsv()
                                val share = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/csv"
                                    putExtra(Intent.EXTRA_SUBJECT, "IronPulse Workout History Export")
                                    putExtra(Intent.EXTRA_TEXT, csv)
                                }
                                context.startActivity(Intent.createChooser(share, "Export History CSV"))
                            },
                            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                        ) {
                            Icon(Icons.Default.FileDownload, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Export All Workouts as CSV")
                        }
                    }

                    if (history.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("No completed workouts yet. Finish a session to see your log!", color = TextMuted)
                        }
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(bottom = 80.dp),
                        ) {
                            items(history, key = { it.id }) { wk ->
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth().clickable { detailWorkout = wk },
                                ) {
                                    Column(modifier = Modifier.padding(14.dp)) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text(wk.name, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                            Text(formatClock(wk.durationSeconds), color = ElectricBlue, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                        Text(dateFmt.format(Date(wk.startedAtEpochMs)), color = TextMuted, fontSize = 12.sp)
                                        Spacer(Modifier.height(6.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                            Text("${wk.totalVolume.toInt()} ${settings.weightUnit}", color = EmeraldPr, fontSize = 13.sp)
                                            Text("${wk.completedSets} sets", color = TextPrimary, fontSize = 13.sp)
                                            if (wk.prCount > 0) {
                                                Text("★ ${wk.prCount} PRs", color = AmberSecondary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                            }
                                            wk.avgHeartRate?.let { Text("♥ $it bpm", color = CoralPrimary, fontSize = 13.sp) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Workout Detail Dialog
    detailWorkout?.let { wk ->
        Dialog(
            onDismissRequest = { detailWorkout = null },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(BgDark)
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(wk.name, color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text(dateFmt.format(Date(wk.startedAtEpochMs)), color = TextMuted, fontSize = 12.sp)
                    }
                    IconButton(onClick = { detailWorkout = null }) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = TextPrimary)
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    StatCard("Time", formatClock(wk.durationSeconds), ElectricBlue, Modifier.weight(1f))
                    StatCard("Volume", "${wk.totalVolume.toInt()} ${settings.weightUnit}", EmeraldPr, Modifier.weight(1f))
                    StatCard("PRs", "${wk.prCount}", AmberSecondary, Modifier.weight(1f))
                }

                wk.exercises.forEach { ex ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(ex.exerciseName, color = ElectricBlue, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            ex.sets.filter { it.completed }.forEach { st ->
                                val rpeTxt = st.rpe?.let { " @RPE ${ProgressiveOverloadEngine.formatWeight(it)}" } ?: ""
                                val prTxt = if (st.isPr) " ★ PR" else ""
                                Text(
                                    "Set ${st.setNumber} (${st.setType.shortLabel}): ${ProgressiveOverloadEngine.formatWeight(st.weight)} ${settings.weightUnit} × ${st.reps}$rpeTxt$prTxt",
                                    color = if (st.isPr) AmberSecondary else TextPrimary,
                                    fontSize = 13.sp,
                                )
                            }
                        }
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            val share = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "IronPulse: ${wk.name}")
                                putExtra(Intent.EXTRA_TEXT, vm.buildWorkoutShareText(wk))
                            }
                            context.startActivity(Intent.createChooser(share, "Share Workout"))
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Share")
                    }
                    Button(
                        onClick = {
                            detailWorkout = null
                            onRepeatWorkout(wk)
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Default.Replay, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Repeat Workout")
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    // Log Bodyweight & Measurements Dialog
    if (showLogBodyDialog) {
        var bw by remember { mutableStateOf("") }
        var bf by remember { mutableStateOf("") }
        var chest by remember { mutableStateOf("") }
        var waist by remember { mutableStateOf("") }
        var arms by remember { mutableStateOf("") }
        var thighs by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showLogBodyDialog = false },
            title = { Text("Log Body Metrics", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                    OutlinedTextField(
                        value = bw,
                        onValueChange = { bw = it },
                        label = { Text("Bodyweight (${settings.weightUnit})") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = bf,
                        onValueChange = { bf = it },
                        label = { Text("Body Fat % (optional)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = chest,
                            onValueChange = { chest = it },
                            label = { Text("Chest (cm)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = waist,
                            onValueChange = { waist = it },
                            label = { Text("Waist (cm)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = arms,
                            onValueChange = { arms = it },
                            label = { Text("Arms (cm)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = thighs,
                            onValueChange = { thighs = it },
                            label = { Text("Thighs (cm)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.logMeasurement(
                        bodyWeight = bw.toDoubleOrNull(),
                        bodyFatPct = bf.toDoubleOrNull(),
                        chestCm = chest.toDoubleOrNull(),
                        waistCm = waist.toDoubleOrNull(),
                        armsCm = arms.toDoubleOrNull(),
                        thighsCm = thighs.toDoubleOrNull(),
                    )
                    showLogBodyDialog = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showLogBodyDialog = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun SimpleLineChart(
    values: List<Float>,
    lineColor: Color,
    goalLine: Float?,
) {
    if (values.isEmpty()) return
    val allVals = if (goalLine != null) values + goalLine else values
    val minV = (allVals.minOrNull() ?: 0f) * 0.95f
    val maxV = ((allVals.maxOrNull() ?: 1f) * 1.05f).coerceAtLeast(minV + 1f)

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(130.dp)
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

        if (values.size == 1) {
            drawCircle(lineColor, radius = 8f, center = Offset(w / 2f, yFor(values[0])))
        } else {
            val stepX = w / (values.size - 1).coerceAtLeast(1)
            val path = Path()
            values.forEachIndexed { idx, v ->
                val pt = Offset(idx * stepX, yFor(v))
                if (idx == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
            }
            drawPath(path, color = lineColor, style = Stroke(width = 6f))
            values.forEachIndexed { idx, v ->
                drawCircle(lineColor, radius = 7f, center = Offset(idx * stepX, yFor(v)))
            }
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, accent: Color, modifier: Modifier) {
    Column(
        modifier = modifier
            .background(SurfaceElevated, RoundedCornerShape(12.dp))
            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
            .padding(10.dp),
    ) {
        Text(label.uppercase(), color = accent.copy(alpha = 0.85f), fontSize = 9.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(3.dp))
        Text(value, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
    }
}
