package com.ironpulse.app.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.ironpulse.app.IronPulseViewModel
import com.ironpulse.app.data.ProgressiveOverloadEngine
import com.ironpulse.app.data.RedditAllStarAnalytics
import com.ironpulse.app.data.StrengthLevelStatus
import com.ironpulse.app.ui.theme.AmberSecondary
import com.ironpulse.app.ui.theme.BgDark
import com.ironpulse.app.ui.theme.BorderSubtle
import com.ironpulse.app.ui.theme.CoralPrimary
import com.ironpulse.app.ui.theme.CyanAccent
import com.ironpulse.app.ui.theme.ElectricBlue
import com.ironpulse.app.ui.theme.EmeraldPr
import com.ironpulse.app.ui.theme.GoldPr
import com.ironpulse.app.ui.theme.MagentaAccent
import com.ironpulse.app.ui.theme.PurpleAccent
import com.ironpulse.app.ui.theme.SunsetOrange
import com.ironpulse.app.ui.theme.SurfaceDark
import com.ironpulse.app.ui.theme.SurfaceElevated
import com.ironpulse.app.ui.theme.TealBright
import com.ironpulse.app.ui.theme.TextMuted
import com.ironpulse.app.ui.theme.TextPrimary
import com.ironpulse.app.ui.theme.muscleAccentColor
import com.ironpulse.shared.CompletedWorkout
import com.ironpulse.shared.FitbitAirSnapshot
import com.ironpulse.shared.ProgressPhotoEntry
import java.io.File
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle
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
    val nutritionLogs by vm.nutritionLogs.collectAsState()
    val progressPhotos by vm.progressPhotos.collectAsState()
    val settings by vm.settings.collectAsState()
    val biometricHistory by vm.biometricHistory.collectAsState()
    val dateFmt = remember { SimpleDateFormat("EEE, MMM d • HH:mm", Locale.getDefault()) }
    val shortDateFmt = remember { SimpleDateFormat("MMM d", Locale.getDefault()) }

    var subTab by remember { mutableIntStateOf(0) } // 0=Analytics, 1=Body, 2=History
    var detailWorkout by remember { mutableStateOf<CompletedWorkout?>(null) }
    var showLogBodyDialog by remember { mutableStateOf(false) }
    var calendarMonthOffset by remember { mutableIntStateOf(0) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri != null) {
            vm.addProgressPhoto(uri)
        }
    }

    val streaks = remember(history, settings.weeklyWorkoutGoal) { vm.streakStats() }
    val badges = remember(history, measurements, settings.weeklyWorkoutGoal) { vm.achievementBadges() }
    val weeklyMuscles = remember(history) { vm.weeklyMuscleSets() }
    val strengthLevels = remember(history, measurements, settings.weightUnit, settings.userGender) {
        vm.strengthLevelStatuses()
    }
    val trendPoints = remember(measurements) { vm.weightTrendPoints() }
    val adaptive = remember(settings, measurements, nutritionLogs, biometricHistory) { vm.adaptiveExpenditure() }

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

                    // 7-Day Watch & Fitbit Air Biometrics Trends Card
                    if (biometricHistory.isNotEmpty()) {
                        BiometricTrendsCard(
                            history = biometricHistory.take(7),
                            dailyStepGoal = settings.dailyStepGoal,
                        )
                    }

                    // Hevy / Strong Color-Coded Monthly Workout Calendar Grid
                    MonthlyWorkoutCalendarCard(
                        history = history,
                        monthOffset = calendarMonthOffset,
                        onPrevMonth = { calendarMonthOffset -= 1 },
                        onNextMonth = { if (calendarMonthOffset < 0) calendarMonthOffset += 1 },
                        onSelectWorkout = { wk -> detailWorkout = wk },
                    )

                    // Hevy / StrengthLevel Strength Standards + All-Time vs Annual PRs
                    StrengthLevelsCard(
                        levels = strengthLevels,
                        weightUnit = settings.weightUnit,
                    )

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
                // BODY TRACKER (MacroFactor EMA True Weight Trend + Private Progress Photos)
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

                    // MacroFactor EMA True Trend Weight vs Raw Scale Chart
                    if (trendPoints.isNotEmpty()) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, GoldPr.copy(alpha = 0.4f), RoundedCornerShape(14.dp)),
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                val latestRaw = trendPoints.last().rawWeight
                                val latestTrend = trendPoints.last().trendWeight
                                val goalW = settings.goalBodyWeight
                                val weeklyDelta = adaptive.weeklyWeightDelta
                                val deltaSign = if (weeklyDelta >= 0) "+" else ""

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column {
                                        Text("EMA TRUE WEIGHT TREND", color = GoldPr, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                                        Text("Scale vs Smoothed Trend", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                    }
                                    if (adaptive.hasEnoughData) {
                                        Box(
                                            modifier = Modifier
                                                .background(SurfaceElevated, RoundedCornerShape(8.dp))
                                                .padding(horizontal = 8.dp, vertical = 4.dp),
                                        ) {
                                            Text(
                                                text = "$deltaSign${"%.2f".format(weeklyDelta)} ${settings.weightUnit}/wk",
                                                color = CyanAccent,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                            )
                                        }
                                    }
                                }

                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    StatCard(
                                        label = "Scale Weight",
                                        value = "${ProgressiveOverloadEngine.formatWeight(latestRaw)} ${settings.weightUnit}",
                                        accent = CyanAccent,
                                        modifier = Modifier.weight(1f),
                                    )
                                    StatCard(
                                        label = "True Trend",
                                        value = "${ProgressiveOverloadEngine.formatWeight(latestTrend)} ${settings.weightUnit}",
                                        accent = GoldPr,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (adaptive.hasEnoughData) {
                                        StatCard(
                                            label = "Real TDEE",
                                            value = "${adaptive.estimatedRealTdee}",
                                            accent = EmeraldPr,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }

                                if (goalW != null) {
                                    val diff = latestTrend - goalW
                                    Text(
                                        "Goal: ${ProgressiveOverloadEngine.formatWeight(goalW)} ${settings.weightUnit} (${if (diff >= 0) "+" else ""}${"%.1f".format(diff)} ${settings.weightUnit} from true trend)",
                                        color = EmeraldPr,
                                        fontSize = 12.sp,
                                    )
                                }

                                SimpleLineChart(
                                    values = trendPoints.map { it.rawWeight.toFloat() },
                                    lineColor = CyanAccent.copy(alpha = 0.6f),
                                    goalLine = goalW?.toFloat(),
                                    overlayValues = trendPoints.map { it.trendWeight.toFloat() },
                                    overlayColor = GoldPr,
                                )

                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text("● Scale (raw)", color = CyanAccent, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                                    Text("━ EMA True Trend", color = GoldPr, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    if (goalW != null) {
                                        Text("┅ Goal", color = EmeraldPr, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }

                    // Hevy / LoseIt Private Local Progress Photos Card (Before vs Latest + Timeline)
                    ProgressPhotosCard(
                        photos = progressPhotos,
                        weightUnit = settings.weightUnit,
                        shortDateFmt = shortDateFmt,
                        onAddPhoto = { photoPickerLauncher.launch("image/*") },
                        onDeletePhoto = { id -> vm.deleteProgressPhoto(id) },
                    )

                    if (measurements.isEmpty()) {
                        Text("No body logs yet. Track your morning weight & tape measurements to unlock EMA True Weight Trend & dynamic TDEE.", color = TextMuted, fontSize = 13.sp)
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

    // Workout Detail Dialog (with Boostcamp "Save as Plan Routine" 1-tap converter!)
    detailWorkout?.let { wk ->
        var savedAsRoutine by remember(wk.id) { mutableStateOf(false) }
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
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(ex.exerciseName, color = ElectricBlue, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f))
                                if (ex.isDumbbellDoubled) {
                                    Text("×2 DB", color = GoldPr, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                                }
                            }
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

                // Boostcamp 1-Tap Save Completed Workout as Active Plan Routine
                OutlinedButton(
                    onClick = {
                        if (!savedAsRoutine) {
                            vm.convertWorkoutToRoutine(wk)
                            savedAsRoutine = true
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(
                        Icons.Default.BookmarkAdd,
                        contentDescription = null,
                        tint = if (savedAsRoutine) EmeraldPr else PurpleAccent,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (savedAsRoutine) "✅ Saved to Active Plan Routines!" else "Save as Plan Routine",
                        color = if (savedAsRoutine) EmeraldPr else TextPrimary,
                        fontWeight = FontWeight.Bold,
                    )
                }

                // Same recap as a picture; the plain-text share stays below.
                OutlinedButton(
                    onClick = {
                        com.ironpulse.app.ui.components.WorkoutShareCard.share(
                            context, wk, settings.weightUnit, vm.buildWorkoutShareText(wk),
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Share card", fontWeight = FontWeight.Bold)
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
                var confirmDelete by remember(wk.id) { mutableStateOf(false) }
                TextButton(
                    onClick = {
                        if (!confirmDelete) confirmDelete = true
                        else {
                            vm.deleteCompletedWorkout(wk.id)
                            detailWorkout = null
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        if (confirmDelete) "Tap again to permanently delete this workout" else "Delete workout",
                        color = Color(0xFFFF6B6B),
                    )
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    // Log Bodyweight & Measurements Dialog (with math expression support!)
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
                        bodyWeight = RedditAllStarAnalytics.evaluateMathExpression(bw),
                        bodyFatPct = RedditAllStarAnalytics.evaluateMathExpression(bf),
                        chestCm = RedditAllStarAnalytics.evaluateMathExpression(chest),
                        waistCm = RedditAllStarAnalytics.evaluateMathExpression(waist),
                        armsCm = RedditAllStarAnalytics.evaluateMathExpression(arms),
                        thighsCm = RedditAllStarAnalytics.evaluateMathExpression(thighs),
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

/**
 * Hevy / Strong-inspired Color-Coded Monthly Workout Calendar Grid.
 * Colors each trained day by its primary muscle accent; tap any highlighted day to open that workout!
 */
@Composable
private fun MonthlyWorkoutCalendarCard(
    history: List<CompletedWorkout>,
    monthOffset: Int,
    onPrevMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onSelectWorkout: (CompletedWorkout) -> Unit,
) {
    val targetMonth = remember(monthOffset) { YearMonth.now().plusMonths(monthOffset.toLong()) }
    val today = remember { LocalDate.now() }
    val zone = remember { ZoneId.systemDefault() }

    val workoutsByDay = remember(history, targetMonth) {
        history.mapNotNull { wk ->
            val d = Instant.ofEpochMilli(wk.startedAtEpochMs).atZone(zone).toLocalDate()
            if (YearMonth.from(d) == targetMonth) d.dayOfMonth to wk else null
        }.groupBy({ it.first }, { it.second })
    }

    val monthTitle = remember(targetMonth) {
        "${targetMonth.month.getDisplayName(TextStyle.FULL, Locale.getDefault())} ${targetMonth.year}"
    }
    val firstDayOfWeekIdx = targetMonth.atDay(1).dayOfWeek.value - 1 // Mon=0 .. Sun=6
    val daysInMonth = targetMonth.lengthOfMonth()
    val totalCells = firstDayOfWeekIdx + daysInMonth
    val rows = (totalCells + 6) / 7

    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceDark),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp)),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text("WORKOUT CALENDAR", color = CyanAccent, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                    Text(monthTitle, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "${workoutsByDay.size} active days",
                        color = EmeraldPr,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    IconButton(onClick = onPrevMonth, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Default.ChevronLeft, contentDescription = "Previous month", tint = TextPrimary)
                    }
                    IconButton(onClick = onNextMonth, enabled = monthOffset < 0, modifier = Modifier.size(30.dp)) {
                        Icon(
                            Icons.Default.ChevronRight,
                            contentDescription = "Next month",
                            tint = if (monthOffset < 0) TextPrimary else TextMuted.copy(alpha = 0.4f),
                        )
                    }
                }
            }

            // Weekday Header (Mon..Sun)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("M", "T", "W", "T", "F", "S", "S").forEach { dLabel ->
                    Text(
                        text = dLabel,
                        color = TextMuted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // Calendar Days Grid
            for (r in 0 until rows) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (c in 0 until 7) {
                        val cellIndex = r * 7 + c
                        val dayNum = cellIndex - firstDayOfWeekIdx + 1
                        if (dayNum in 1..daysInMonth) {
                            val dayWorkouts = workoutsByDay[dayNum].orEmpty()
                            val firstWk = dayWorkouts.firstOrNull()
                            val isToday = targetMonth == YearMonth.from(today) && dayNum == today.dayOfMonth
                            val primaryMuscle = firstWk?.exercises?.firstOrNull()?.primaryMuscles?.firstOrNull()
                            val accent = if (firstWk != null) muscleAccentColor(primaryMuscle) else Color.Transparent

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        when {
                                            firstWk != null -> accent.copy(alpha = 0.30f)
                                            isToday -> SurfaceElevated
                                            else -> BgDark.copy(alpha = 0.55f)
                                        }
                                    )
                                    .border(
                                        width = if (isToday || firstWk != null) 1.2.dp else 0.dp,
                                        color = when {
                                            firstWk != null -> accent
                                            isToday -> CyanAccent
                                            else -> Color.Transparent
                                        },
                                        shape = RoundedCornerShape(8.dp),
                                    )
                                    .clickable(enabled = firstWk != null) {
                                        if (firstWk != null) onSelectWorkout(firstWk)
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = "$dayNum",
                                        color = if (firstWk != null) Color.White else if (isToday) CyanAccent else TextMuted,
                                        fontSize = 11.sp,
                                        fontWeight = if (firstWk != null || isToday) FontWeight.ExtraBold else FontWeight.Normal,
                                    )
                                    if (firstWk != null) {
                                        Box(
                                            modifier = Modifier
                                                .size(4.dp)
                                                .clip(CircleShape)
                                                .background(if (firstWk.prCount > 0) GoldPr else accent),
                                        )
                                    }
                                }
                            }
                        } else {
                            Spacer(modifier = Modifier.weight(1f).aspectRatio(1f))
                        }
                    }
                }
            }
            Text(
                text = "Days are color-coded by trained muscle group (gold dot = PR set!). Tap any highlighted day to inspect.",
                color = TextMuted,
                fontSize = 10.sp,
            )
        }
    }
}

/**
 * Hevy / StrengthLevel.com-inspired Strength Standards + All-Time vs Annual PR Rankings.
 */
@Composable
private fun StrengthLevelsCard(
    levels: List<StrengthLevelStatus>,
    weightUnit: String,
) {
    val currentYear = remember { LocalDate.now().year }
    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceDark),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, PurpleAccent.copy(alpha = 0.4f), RoundedCornerShape(14.dp)),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text("STRENGTH LEVEL STANDARDS", color = GoldPr, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                    Text("All-Time vs $currentYear PR Rankings", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
                Icon(Icons.Default.EmojiEvents, contentDescription = null, tint = GoldPr, modifier = Modifier.size(22.dp))
            }

            if (levels.isEmpty()) {
                Text(
                    "Log Bench Press, Back Squat, Deadlift, Overhead Press, or Barbell Row to unlock Bodyweight Ratio Standards (Novice → Elite) and Annual PR tracking.",
                    color = TextMuted,
                    fontSize = 12.sp,
                )
            } else {
                levels.forEach { st ->
                    val tierColor = when (st.tier) {
                        "Elite" -> GoldPr
                        "Advanced" -> PurpleAccent
                        "Intermediate" -> ElectricBlue
                        "Novice" -> CyanAccent
                        else -> TextMuted
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(SurfaceElevated, RoundedCornerShape(10.dp))
                            .border(1.dp, tierColor.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(st.liftLabel, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("${"%.2f".format(st.bwRatio)}× BW", color = TextMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                Box(
                                    modifier = Modifier
                                        .background(tierColor.copy(alpha = 0.2f), RoundedCornerShape(6.dp))
                                        .padding(horizontal = 7.dp, vertical = 2.dp),
                                ) {
                                    Text(st.tier.uppercase(), color = tierColor, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                "All-Time e1RM: ${ProgressiveOverloadEngine.formatWeight(st.allTimeBestE1Rm)} $weightUnit",
                                color = EmeraldPr,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                "$currentYear PR: ${if (st.annualBestE1Rm > 0) "${ProgressiveOverloadEngine.formatWeight(st.annualBestE1Rm)} $weightUnit" else "—"}",
                                color = CyanAccent,
                                fontSize = 11.sp,
                            )
                        }
                        LinearProgressIndicator(
                            progress = { st.progressToNextTier },
                            modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                            color = tierColor,
                            trackColor = BgDark,
                        )
                        st.nextTier?.let { nxt ->
                            Text(
                                "${(st.progressToNextTier * 100).toInt()}% toward $nxt",
                                color = TextMuted,
                                fontSize = 10.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Hevy / LoseIt-inspired Private Local Progress Photos Card (Before vs Latest side-by-side + gallery).
 */
@Composable
private fun ProgressPhotosCard(
    photos: List<ProgressPhotoEntry>,
    weightUnit: String,
    shortDateFmt: SimpleDateFormat,
    onAddPhoto: () -> Unit,
    onDeletePhoto: (String) -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceDark),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MagentaAccent.copy(alpha = 0.4f), RoundedCornerShape(14.dp)),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("PRIVATE PROGRESS PHOTOS", color = MagentaAccent, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Stored 100% locally on your phone", color = TextMuted, fontSize = 11.sp)
                }
                Button(
                    onClick = onAddPhoto,
                    colors = ButtonDefaults.buttonColors(containerColor = MagentaAccent),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Icon(Icons.Default.AddAPhoto, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Add Photo", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            if (photos.isEmpty()) {
                Text(
                    "Add private check-in photos to unlock side-by-side Before & After comparisons with automatic weight stamps.",
                    color = TextMuted,
                    fontSize = 12.sp,
                )
            } else {
                // Before vs Latest Side-by-Side Comparison when 2+ photos exist!
                if (photos.size >= 2) {
                    val before = photos.last()
                    val latest = photos.first()
                    Text("BEFORE vs LATEST COMPARISON", color = CyanAccent, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ComparisonPhotoTile(
                            label = "BEFORE",
                            photo = before,
                            weightUnit = weightUnit,
                            shortDateFmt = shortDateFmt,
                            accent = SunsetOrange,
                            modifier = Modifier.weight(1f),
                        )
                        ComparisonPhotoTile(
                            label = "LATEST",
                            photo = latest,
                            weightUnit = weightUnit,
                            shortDateFmt = shortDateFmt,
                            accent = EmeraldPr,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                // Scrollable Photo Timeline
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    photos.forEach { photo ->
                        Box(
                            modifier = Modifier
                                .width(110.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(SurfaceElevated)
                                .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp)),
                        ) {
                            Column {
                                AsyncImage(
                                    model = File(photo.filePath),
                                    contentDescription = "Progress photo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxWidth().height(120.dp),
                                )
                                Column(modifier = Modifier.padding(6.dp)) {
                                    Text(shortDateFmt.format(Date(photo.dateEpochMs)), color = TextPrimary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    val wt = photo.bodyWeight
                                    if (wt != null) {
                                        Text("${ProgressiveOverloadEngine.formatWeight(wt)} $weightUnit", color = CyanAccent, fontSize = 10.sp)
                                    }
                                }
                            }
                            IconButton(
                                onClick = { onDeletePhoto(photo.id) },
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(4.dp)
                                    .size(22.dp)
                                    .background(BgDark.copy(alpha = 0.75f), CircleShape),
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Delete photo", tint = Color.White, modifier = Modifier.size(13.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ComparisonPhotoTile(
    label: String,
    photo: ProgressPhotoEntry,
    weightUnit: String,
    shortDateFmt: SimpleDateFormat,
    accent: Color,
    modifier: Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceElevated)
            .border(1.2.dp, accent.copy(alpha = 0.6f), RoundedCornerShape(12.dp)),
    ) {
        Box {
            AsyncImage(
                model = File(photo.filePath),
                contentDescription = label,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().height(170.dp),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .background(BgDark.copy(alpha = 0.8f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(label, color = accent, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
        Column(modifier = Modifier.padding(8.dp)) {
            Text(shortDateFmt.format(Date(photo.dateEpochMs)), color = TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            val wt = photo.bodyWeight
            if (wt != null) {
                Text("${ProgressiveOverloadEngine.formatWeight(wt)} $weightUnit", color = accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun SimpleLineChart(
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

@Composable
private fun BiometricTrendsCard(
    history: List<FitbitAirSnapshot>,
    dailyStepGoal: Int,
) {
    val goal = dailyStepGoal.coerceAtLeast(1000)
    val stepsList = history.mapNotNull { snap ->
        listOfNotNull(snap.steps, snap.watchSteps).maxOrNull()?.takeIf { it > 0 }
    }
    val avgSteps = stepsList.takeIf { it.isNotEmpty() }?.average()?.toInt()
    val avgSleep = history.mapNotNull { it.sleepHours }.takeIf { it.isNotEmpty() }?.average()
    val avgRhr = history.mapNotNull { it.restingHeartRate }.takeIf { it.isNotEmpty() }?.average()?.toInt()
    val avgHrv = history.mapNotNull { it.hrvMs }.takeIf { it.isNotEmpty() }?.average()?.toInt()
    val avgReadiness = history.mapNotNull { it.readinessScore }.takeIf { it.isNotEmpty() }?.average()?.toInt()

    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceDark),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, TealBright.copy(alpha = 0.45f), RoundedCornerShape(14.dp)),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "7-Day Watch & Fitbit Air Trends",
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                    )
                    Text(
                        "Goal: ${String.format(Locale.US, "%,d", goal)} steps/day • ${history.size} synced day${if (history.size == 1) "" else "s"}",
                        color = TextMuted,
                        fontSize = 11.sp,
                    )
                }
                avgReadiness?.let { r ->
                    val rColor = when {
                        r >= 78 -> EmeraldPr
                        r >= 60 -> AmberSecondary
                        else -> CoralPrimary
                    }
                    Box(
                        modifier = Modifier
                            .background(rColor.copy(alpha = 0.16f), RoundedCornerShape(8.dp))
                            .border(1.dp, rColor.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text("Avg Ready $r", color = rColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Summary strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SurfaceElevated, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        avgSteps?.let { String.format(Locale.US, "%,d", it) } ?: "—",
                        color = CyanAccent,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 13.sp,
                    )
                    Text("Avg Steps", color = TextMuted, fontSize = 10.sp)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        avgSleep?.let { "${"%.1f".format(it)}h" } ?: "—",
                        color = ElectricBlue,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 13.sp,
                    )
                    Text("Avg Sleep", color = TextMuted, fontSize = 10.sp)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        avgRhr?.let { "$it bpm" } ?: "—",
                        color = CoralPrimary,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 13.sp,
                    )
                    Text("Avg RHR", color = TextMuted, fontSize = 10.sp)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        avgHrv?.let { "${it}ms" } ?: "—",
                        color = EmeraldPr,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 13.sp,
                    )
                    Text("Avg HRV", color = TextMuted, fontSize = 10.sp)
                }
            }

            // Per-day rows
            history.forEach { snap ->
                val dayLabel = runCatching {
                    val d = LocalDate.parse(snap.dateStr)
                    val dow = d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())
                    val mon = d.month.getDisplayName(TextStyle.SHORT, Locale.getDefault())
                    "$dow, $mon ${d.dayOfMonth}"
                }.getOrElse { snap.dateStr.ifBlank { "Today" } }

                val steps = listOfNotNull(snap.steps, snap.watchSteps).maxOrNull()
                val progress = ((steps ?: 0).toFloat() / goal.toFloat()).coerceIn(0f, 1f)
                val barColor = if (steps != null && steps >= goal) EmeraldPr else CyanAccent

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(SurfaceElevated.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(dayLabel, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Text(
                            text = steps?.let { "${String.format(Locale.US, "%,d", it)} steps" } ?: "No steps",
                            color = barColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = barColor,
                        trackColor = BgDark,
                    )
                    val detailParts = listOfNotNull(
                        snap.sleepHours?.let { "Sleep ${"%.1f".format(it)}h" },
                        snap.restingHeartRate?.let { "RHR $it" },
                        snap.hrvMs?.let { "HRV ${it.toInt()}ms" },
                        snap.readinessScore?.let { "Ready $it/100" },
                        (snap.activeCaloriesBurned ?: snap.caloriesBurned)?.let { "$it kcal" },
                    )
                    if (detailParts.isNotEmpty()) {
                        Text(
                            text = detailParts.joinToString(" • "),
                            color = TextMuted,
                            fontSize = 11.sp,
                        )
                    }
                }
            }
        }
    }
}

