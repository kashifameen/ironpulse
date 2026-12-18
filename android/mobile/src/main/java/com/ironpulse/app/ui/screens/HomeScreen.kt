package com.ironpulse.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ironpulse.app.IronPulseViewModel
import com.ironpulse.app.data.AppUpdateState
import com.ironpulse.app.data.AppUpdater
import com.ironpulse.app.data.ProgressiveOverloadEngine
import com.ironpulse.app.ui.components.MuscleRecoveryHeatmap
import com.ironpulse.app.ui.theme.AmberSecondary
import com.ironpulse.app.ui.theme.BgDark
import com.ironpulse.app.ui.theme.BorderSubtle
import com.ironpulse.app.ui.theme.CoralPrimary
import com.ironpulse.app.ui.theme.CyanAccent
import com.ironpulse.app.ui.theme.ElectricBlue
import com.ironpulse.app.ui.theme.EmeraldPr
import com.ironpulse.app.ui.theme.FireStreakGradient
import com.ironpulse.app.ui.theme.FitbitGradient
import com.ironpulse.app.ui.theme.GoldPr
import com.ironpulse.app.ui.theme.HeroBlueGradient
import com.ironpulse.app.ui.theme.MagentaAccent
import com.ironpulse.app.ui.theme.PurpleAccent
import com.ironpulse.app.ui.theme.QuotePurpleGradient
import com.ironpulse.app.ui.theme.SunsetOrange
import com.ironpulse.app.ui.theme.SurfaceDark
import com.ironpulse.app.ui.theme.SurfaceElevated
import com.ironpulse.app.ui.theme.TealBright
import com.ironpulse.app.ui.theme.TextMuted
import com.ironpulse.app.ui.theme.TextPrimary
import com.ironpulse.app.ui.theme.muscleAccentColor
import com.ironpulse.shared.Exercise
import com.ironpulse.shared.WorkoutRoutine
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

@Composable
fun HomeScreen(
    vm: IronPulseViewModel,
    onStartRoutine: (WorkoutRoutine) -> Unit,
    onResumeActiveWorkout: () -> Unit,
    onStartQuickWorkout: () -> Unit,
    onOpenDiscoverPrograms: () -> Unit,
    onOpenMeals: (Int) -> Unit = {},
    onOpenBarcodeScanner: () -> Unit = {},
    onOpenWidgetsStudio: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
) {
    val activePlan by vm.activePlan.collectAsState()
    val workout by vm.workout.collectAsState()
    val history by vm.history.collectAsState()
    val settings by vm.settings.collectAsState()
    val checkIns by vm.checkIns.collectAsState()
    val fitbit by vm.fitbitSnapshot.collectAsState()
    val fitbitStatus by vm.fitbitStatus.collectAsState()
    val biometricHistory by vm.biometricHistory.collectAsState()
    val dailyReminders by vm.dailyReminders.collectAsState()
    val connectedWatch by vm.connectedWatch.collectAsState()
    val healthConnectGranted by vm.healthConnectGranted.collectAsState()
    val healthConnectAvailability by vm.healthConnectAvailability.collectAsState()
    val allowAllInHealthConnect = com.ironpulse.app.ui.rememberHealthConnectAllowAll(vm) { onOpenSettings() }
    val biometricsSyncing by vm.biometricsSyncing.collectAsState()
    val biometricsSyncStatus by vm.biometricsSyncStatus.collectAsState()
    val nutritionLogs by vm.nutritionLogs.collectAsState()
    val measurements by vm.measurements.collectAsState()
    val appUpdateState by vm.appUpdateState.collectAsState()
    var inspectExercise by remember { mutableStateOf<Exercise?>(null) }

    val macroTargets = remember(settings, measurements, workout.isActive, activePlan, fitbit) { vm.dailyMacroTargets() }
    val todayMacros = remember(nutritionLogs) { vm.todayMacroSummary() }
    val todayWater = remember(settings.dailyWaterMlByDate) { vm.todayWaterMl() }

    val streaks = remember(history, settings.weeklyWorkoutGoal) { vm.streakStats() }
    val recoveryMap = remember(history) { vm.muscleRecoveryMap() }
    val todayKey = remember { ProgressiveOverloadEngine.dayKeyOf() }
    val todayDateKey = remember { LocalDate.now().toString() }
    val todayRoutine = remember(activePlan, history) { vm.todayRoutine() }
    val nextRoutine = remember(activePlan, history) { vm.nextSuggestedRoutine() }
    val existingCheckIn = remember(checkIns) { vm.todayCheckIn() }



    var showCheckInForm by remember { mutableStateOf(false) }
    var energy by remember(existingCheckIn) { mutableIntStateOf(existingCheckIn?.energy ?: 4) }
    var sleep by remember(existingCheckIn) { mutableIntStateOf(existingCheckIn?.sleep ?: 4) }
    var soreness by remember(existingCheckIn) { mutableIntStateOf(existingCheckIn?.soreness ?: 2) }
    var weightInput by remember(existingCheckIn) {
        mutableStateOf(existingCheckIn?.bodyWeight?.let { ProgressiveOverloadEngine.formatWeight(it) } ?: "")
    }

    val greeting = remember {
        val hr = LocalTime.now().hour
        when {
            hr < 12 -> "Good morning"
            hr < 17 -> "Good afternoon"
            else -> "Good evening"
        }
    }

    val allDays = listOf("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN")
    val scheduledDays = activePlan?.trainingDays?.toSet().orEmpty()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgDark)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Greeting + Streak Pill
        val goalLabel = when (settings.fitnessGoal) {
            "strength" -> "🏋️ Strength"
            "fat_loss" -> "🔥 Fat Loss"
            "athletic" -> "⚡ Athletic"
            else -> "💪 Build Muscle"
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (settings.username.isNotBlank()) "$greeting, ${settings.username}" else "$greeting, Athlete",
                    color = TextPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "$goalLabel • ${activePlan?.name ?: "Build your training habit"}",
                    color = CyanAccent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            Row(
                modifier = Modifier
                    .background(FireStreakGradient, RoundedCornerShape(20.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.LocalFireDepartment, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("${streaks.weekStreak}w", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
            }
        }

        // Automatic In-App Update Banner (shows automatically whenever a new IronPulse version is published!)
        when (val upd = appUpdateState) {
            is AppUpdateState.Available,
            is AppUpdateState.Downloading,
            is AppUpdateState.ReadyToInstall -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(SunsetOrange.copy(alpha = 0.16f))
                        .border(1.2.dp, SunsetOrange, RoundedCornerShape(14.dp))
                        .clickable { vm.openUpdateDialog() }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Default.SystemUpdate, contentDescription = null, tint = SunsetOrange, modifier = Modifier.size(22.dp))
                        Column {
                            Text(
                                text = when (upd) {
                                    is AppUpdateState.Available -> "IronPulse ${upd.info.tagName} Available!"
                                    is AppUpdateState.Downloading -> "Downloading ${upd.info.tagName}… ${(upd.progressFraction * 100f).toInt()}%"
                                    is AppUpdateState.ReadyToInstall -> "${upd.info.tagName} Ready to Install"
                                    else -> ""
                                },
                                color = SunsetOrange,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                            )
                            Text(
                                text = when (upd) {
                                    is AppUpdateState.Available -> "Tap to update right inside the app — no browser needed"
                                    is AppUpdateState.Downloading -> "${AppUpdater.formatBytesMb(upd.bytesDownloaded)} / ${AppUpdater.formatBytesMb(upd.totalBytes)}"
                                    is AppUpdateState.ReadyToInstall -> "Tap Install to apply update in-place"
                                    else -> ""
                                },
                                color = TextPrimary,
                                fontSize = 11.sp,
                            )
                        }
                    }
                    Button(
                        onClick = {
                            when (upd) {
                                is AppUpdateState.Available -> vm.openUpdateDialog()
                                is AppUpdateState.Downloading -> vm.openUpdateDialog()
                                is AppUpdateState.ReadyToInstall -> vm.installDownloadedUpdate()
                                else -> vm.openUpdateDialog()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = SunsetOrange),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text(
                            text = if (upd is AppUpdateState.ReadyToInstall) "Install" else "Update",
                            color = Color.Black,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 12.sp,
                        )
                    }
                }
            }
            else -> Unit
        }

        // Active Workout Resume Banner
        if (workout.isActive) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onResumeActiveWorkout() },
                colors = CardDefaults.cardColors(containerColor = EmeraldPr.copy(alpha = 0.18f)),
                shape = RoundedCornerShape(14.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, EmeraldPr, RoundedCornerShape(14.dp))
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("WORKOUT IN PROGRESS", color = EmeraldPr, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Text(workout.workoutName, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text(
                            "${formatClock(workout.elapsedSeconds)} • ${workout.completedSetsCount} sets logged",
                            color = TextMuted,
                            fontSize = 12.sp,
                        )
                    }
                    Button(
                        onClick = onResumeActiveWorkout,
                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldPr),
                    ) {
                        Text("Resume", color = Color.Black, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Weekly Consistency Strip + Goal Progress
        Card(
            colors = CardDefaults.cardColors(containerColor = SurfaceDark),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, BorderSubtle, RoundedCornerShape(16.dp)),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("This Week's Consistency", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(
                        "${streaks.currentWeekCount} / ${streaks.weeklyGoal} workouts",
                        color = if (streaks.currentWeekCount >= streaks.weeklyGoal) EmeraldPr else CyanAccent,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                    )
                }

                LinearProgressIndicator(
                    progress = { (streaks.currentWeekCount.toFloat() / streaks.weeklyGoal.toFloat()).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)),
                    color = if (streaks.currentWeekCount >= streaks.weeklyGoal) EmeraldPr else CyanAccent,
                    trackColor = SurfaceElevated,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    allDays.forEach { day ->
                        val done = day in streaks.completedDayKeysThisWeek
                        val isToday = day == todayKey
                        val isScheduled = day in scheduledDays
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .background(
                                        when {
                                            done -> EmeraldPr
                                            isToday -> CyanAccent.copy(alpha = 0.25f)
                                            isScheduled -> SurfaceElevated
                                            else -> BgDark
                                        },
                                        CircleShape,
                                    )
                                    .border(
                                        width = if (isToday) 2.dp else 1.dp,
                                        color = when {
                                            done -> EmeraldPr
                                            isToday -> CyanAccent
                                            isScheduled -> BorderSubtle
                                            else -> Color.Transparent
                                        },
                                        shape = CircleShape,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (done) {
                                    Icon(Icons.Default.Check, contentDescription = null, tint = Color.Black, modifier = Modifier.size(18.dp))
                                } else {
                                    Text(
                                        text = day.take(1),
                                        color = if (isToday) CyanAccent else if (isScheduled) TextPrimary else TextMuted,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = day,
                                color = if (isToday) CyanAccent else TextMuted,
                                fontSize = 9.sp,
                                fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                            )
                        }
                    }
                }
            }
        }

        // Today's Workout / Rest Day Hero Card (with Boostcamp-style 1-Tap Split Day Switcher!)
        var selectedHeroRoutineId by remember(activePlan) { mutableStateOf<String?>(null) }
        val defaultHero = todayRoutine ?: nextRoutine
        val heroRoutine = activePlan?.routines?.firstOrNull { it.id == selectedHeroRoutineId } ?: defaultHero
        val adaptiveCoach = remember(settings, measurements, nutritionLogs, biometricHistory) { vm.adaptiveExpenditure() }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(HeroBlueGradient)
                .border(1.dp, CyanAccent.copy(alpha = 0.55f), RoundedCornerShape(18.dp))
                .padding(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (selectedHeroRoutineId != null && heroRoutine != null) {
                            "SWITCHED SPLIT DAY • ${heroRoutine.dayOfWeek}"
                        } else if (todayRoutine != null) {
                            "TODAY'S SESSION • $todayKey"
                        } else {
                            "REST DAY • NEXT UP"
                        },
                        color = CyanAccent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    if (settings.deloadModeEnabled) {
                        Box(
                            modifier = Modifier
                                .background(AmberSecondary.copy(alpha = 0.25f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                        ) {
                            Text("DELOAD -20%", color = AmberSecondary, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    } else if (todayRoutine == null) {
                        Icon(Icons.Default.SelfImprovement, contentDescription = null, tint = EmeraldPr)
                    } else {
                        Icon(Icons.Default.Bolt, contentDescription = null, tint = GoldPr)
                    }
                }

                // Boostcamp #1 Reddit Request: 1-tap swap to ANY training day in your split!
                val planRoutines = activePlan?.routines.orEmpty()
                if (planRoutines.size > 1) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        planRoutines.forEach { r ->
                            val isSel = heroRoutine?.id == r.id
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isSel) EmeraldPr else BgDark.copy(alpha = 0.55f))
                                    .border(1.dp, if (isSel) EmeraldPr else CyanAccent.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                                    .clickable { selectedHeroRoutineId = r.id }
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                            ) {
                                Text(
                                    text = "${r.dayOfWeek} · ${r.name.take(12)}",
                                    color = if (isSel) Color.Black else Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }

                if (heroRoutine != null) {
                    Text(heroRoutine.name, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                    Text(
                        text = "${heroRoutine.exercises.size} exercises • Est. ${heroRoutine.exercises.size * 9} min • Tap any exercise for form guide",
                        color = Color.White.copy(alpha = 0.8f),
                        fontSize = 12.sp,
                    )

                    // Show top 3 exercises with live Progressive Overload preview!
                    heroRoutine.exercises.take(3).forEach { exItem ->
                        val rec = remember(exItem.exerciseId, history, settings.weightUnit, settings.deloadModeEnabled) {
                            vm.recommendationFor(exItem.exerciseId, exItem.targetReps)
                        }
                        val resolved = remember(exItem.exerciseId, exItem.exerciseName) {
                            vm.resolveExercise(exItem.exerciseId, exItem.exerciseName)
                        }
                        val accent = muscleAccentColor(resolved.primaryMuscles.firstOrNull())
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(BgDark.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                                .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                                .clickable { inspectExercise = resolved }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .background(accent, CircleShape),
                                )
                                Text(
                                    text = exItem.exerciseName,
                                    color = TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                            Text(
                                text = if (rec.hasHistory) {
                                    "Target ${ProgressiveOverloadEngine.formatWeight(rec.recommendedWeight)}${settings.weightUnit}×${rec.recommendedReps}"
                                } else {
                                    "${exItem.targetSets}×${exItem.targetReps}"
                                },
                                color = if (rec.isDeload) AmberSecondary else EmeraldPr,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = { onStartRoutine(heroRoutine) },
                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldPr),
                            modifier = Modifier.weight(1f).height(48.dp),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.Black)
                            Spacer(Modifier.width(4.dp))
                            Text(
                                if (todayRoutine != null || selectedHeroRoutineId != null) "Start ${heroRoutine.name.take(16)}" else "Train Early",
                                color = Color.Black,
                                fontWeight = FontWeight.ExtraBold,
                            )
                        }
                        OutlinedButton(
                            onClick = onStartQuickWorkout,
                            modifier = Modifier.height(48.dp),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text("Quick", color = Color.White)
                        }
                    }
                } else {
                    Text("No active plan yet", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Button(onClick = onOpenDiscoverPrograms, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Explore, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Explore Proven Programs")
                    }
                }
            }
        }

        // Daily Nutrition & Halal Meal Prep Fuel Card
        val calPct = (todayMacros.calories.toFloat() / macroTargets.targetCalories.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
        val proPct = (todayMacros.proteinGrams.toFloat() / macroTargets.targetProteinGrams.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
        Card(
            colors = CardDefaults.cardColors(containerColor = SurfaceDark),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, SunsetOrange.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                .clickable { onOpenMeals(0) },
        ) {
            Column {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .background(SunsetOrange),
                )
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "DAILY FUEL • ${macroTargets.goalLabel.uppercase()}",
                                color = SunsetOrange,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                            )
                            Text(
                                text = "${todayMacros.calories} / ${macroTargets.targetCalories} kcal",
                                color = TextPrimary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.ExtraBold,
                            )
                            adaptiveCoach.trueTrendWeight?.let { tw ->
                                Text(
                                    text = "True Trend Weight: ${ProgressiveOverloadEngine.formatWeight(tw)} ${settings.weightUnit} • Real TDEE ~${adaptiveCoach.estimatedRealTdee} kcal",
                                    color = CyanAccent,
                                    fontSize = 11.sp,
                                )
                            }
                        }
                        Text(
                            text = "💧 ${todayWater}ml",
                            color = CyanAccent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("Calories", color = TextMuted, fontSize = 10.sp)
                            LinearProgressIndicator(
                                progress = { calPct },
                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                                color = SunsetOrange,
                                trackColor = SurfaceElevated,
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                "Protein ${todayMacros.proteinGrams.toInt()}g / ${macroTargets.targetProteinGrams}g",
                                color = EmeraldPr,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            LinearProgressIndicator(
                                progress = { proPct },
                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                                color = EmeraldPr,
                                trackColor = SurfaceElevated,
                            )
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onOpenBarcodeScanner,
                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldPr),
                            modifier = Modifier.weight(1f).height(42.dp),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Icon(Icons.Default.QrCodeScanner, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Scan Barcode", color = Color.Black, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = { onOpenMeals(1) },
                            modifier = Modifier.weight(1.1f).height(42.dp),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Icon(Icons.Default.Restaurant, contentDescription = null, tint = SunsetOrange, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("500 Recipes", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // Compact Daily Reminders & Home Screen Widgets Card
        val enabledReminders = remember(dailyReminders) {
            dailyReminders.filter { it.enabled }.sortedBy { it.sortOrder }
        }
        val completedRemindersCount = remember(enabledReminders, todayDateKey) {
            enabledReminders.count { it.isCompletedOn(todayDateKey) }
        }
        Card(
            colors = CardDefaults.cardColors(containerColor = SurfaceDark),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, EmeraldPr.copy(alpha = 0.45f), RoundedCornerShape(16.dp)),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            Icons.Default.Widgets,
                            contentDescription = null,
                            tint = EmeraldPr,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Column {
                            Text(
                                text = "DAILY REMINDERS & WIDGETS",
                                color = EmeraldPr,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                            )
                            Text(
                                text = if (enabledReminders.isEmpty()) {
                                    "Add daily habits & home screen widgets"
                                } else {
                                    "$completedRemindersCount / ${enabledReminders.size} done today"
                                },
                                color = TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = onOpenWidgetsStudio,
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text("Widgets →", color = CyanAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }

                if (enabledReminders.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        enabledReminders.take(4).forEach { rem ->
                            val isDone = rem.isCompletedOn(todayDateKey)
                            FilterChip(
                                selected = isDone,
                                onClick = { vm.toggleDailyReminder(rem.id) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = EmeraldPr.copy(alpha = 0.24f),
                                    selectedLabelColor = Color.White,
                                    containerColor = SurfaceElevated,
                                    labelColor = TextPrimary,
                                ),
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (isDone) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                        contentDescription = null,
                                        tint = if (isDone) EmeraldPr else TextMuted,
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                                label = {
                                    Text(
                                        text = "${rem.emoji} ${rem.title}",
                                        fontSize = 12.sp,
                                        fontWeight = if (isDone) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }

        // Unified Smart Watch & Fitbit Air Biometrics Card (always visible)
        val fbSnap = fitbit
        val displaySteps = remember(fbSnap) {
            val s1 = fbSnap?.steps
            val s2 = fbSnap?.watchSteps
            when {
                s1 != null && s2 != null -> maxOf(s1, s2)
                else -> s1 ?: s2
            }
        }
        val liveHr = fbSnap?.liveHeartRate ?: fbSnap?.watchHeartRate
        val activeBurnKcal = fbSnap?.activeCaloriesBurned ?: fbSnap?.caloriesBurned
        val stepGoal = settings.dailyStepGoal.coerceAtLeast(1000)
        val stepsProgress = ((displaySteps ?: 0).toFloat() / stepGoal.toFloat()).coerceIn(0f, 1f)
        val hasAnyBiometrics = fbSnap != null && (
            displaySteps != null ||
                liveHr != null ||
                fbSnap.restingHeartRate != null ||
                fbSnap.hrvMs != null ||
                fbSnap.sleepHours != null ||
                fbSnap.readinessScore != null ||
                activeBurnKcal != null
            )

        Card(
            colors = CardDefaults.cardColors(containerColor = SurfaceDark),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, TealBright.copy(alpha = 0.55f), RoundedCornerShape(16.dp)),
        ) {
            Column {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .background(FitbitGradient),
                )
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Default.Watch, contentDescription = null, tint = TealBright, modifier = Modifier.size(14.dp))
                                Text(
                                    text = "SMART WATCH & FITBIT AIR",
                                    color = TealBright,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                )
                            }
                            val sourceBadge = buildList {
                                fbSnap?.sourceLabel?.takeIf { it.isNotBlank() }?.let { add(it) }
                                connectedWatch?.let { add("⌚ $it") }
                                if (healthConnectGranted && fbSnap?.sourceLabel?.contains("Health Connect", ignoreCase = true) != true) {
                                    add("Health Connect")
                                }
                            }.distinct().joinToString(" • ")
                            if (sourceBadge.isNotBlank()) {
                                Text(
                                    text = sourceBadge,
                                    color = TextMuted,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            val rScore = fbSnap?.readinessScore
                            Text(
                                text = when {
                                    rScore != null -> "Recovery Readiness: $rScore / 100"
                                    liveHr != null -> "Live Heart Rate: $liveHr bpm"
                                    hasAnyBiometrics -> "Today's Wearable Activity"
                                    else -> "Connect Watch or Fitbit Air"
                                },
                                color = when {
                                    rScore == null -> TextPrimary
                                    rScore >= 78 -> EmeraldPr
                                    rScore >= 60 -> AmberSecondary
                                    else -> CoralPrimary
                                },
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        OutlinedButton(
                            onClick = { vm.syncAllBiometricsNow(triggerWatchPull = true) },
                            enabled = !biometricsSyncing,
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (biometricsSyncing) "Syncing..." else "↻ Sync Now", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    if (hasAnyBiometrics) {
                        // Steps vs dailyStepGoal progress bar + Live HR pill
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = if (displaySteps != null) {
                                        "Steps: ${String.format(Locale.US, "%,d", displaySteps)} / ${String.format(Locale.US, "%,d", stepGoal)}"
                                    } else {
                                        "Steps Goal: ${String.format(Locale.US, "%,d", stepGoal)}"
                                    },
                                    color = CyanAccent,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                if (liveHr != null) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .background(CoralPrimary.copy(alpha = 0.16f), RoundedCornerShape(8.dp))
                                            .padding(horizontal = 8.dp, vertical = 2.dp),
                                    ) {
                                        Icon(Icons.Default.Favorite, contentDescription = null, tint = CoralPrimary, modifier = Modifier.size(12.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("$liveHr bpm", color = CoralPrimary, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                                    }
                                }
                            }
                            LinearProgressIndicator(
                                progress = { stepsProgress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                color = if (stepsProgress >= 1f) EmeraldPr else CyanAccent,
                                trackColor = SurfaceElevated,
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            val sl = fbSnap.sleepHours
                            val hrv = fbSnap.hrvMs
                            val rhr = fbSnap.restingHeartRate
                            FitbitMiniStat("Active", activeBurnKcal?.let { "$it kcal" } ?: "—", SunsetOrange)
                            FitbitMiniStat("RHR", rhr?.let { "$it bpm" } ?: "—", CoralPrimary)
                            FitbitMiniStat("HRV", hrv?.let { "${it.toInt()}ms" } ?: "—", EmeraldPr)
                            FitbitMiniStat("Sleep", sl?.let { "${"%.1f".format(it)}h" } ?: "—", ElectricBlue)
                        }

                        val extras = listOfNotNull(
                            fbSnap.activeZoneMinutes?.let { "AZM: ${it}m" },
                            fbSnap.spo2Pct?.let { "SpO₂: ${"%.1f".format(it)}%" },
                            fbSnap.readinessScore?.let { "Readiness: $it/100" },
                        ).joinToString(" • ")
                        if (extras.isNotBlank()) {
                            Text(extras, color = TextMuted, fontSize = 11.sp)
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(SurfaceElevated, RoundedCornerShape(12.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "Sync live Heart Rate, Steps, Active Calories, Sleep & Readiness automatically from Health Connect (Fitbit / Galaxy / Pixel Watch), Fitbit Air MCP, or your Wear OS Watch.",
                                color = TextMuted,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                            )
                            val hcOnPhone = healthConnectAvailability == com.ironpulse.app.data.HealthConnectAvailability.AVAILABLE
                            Button(
                                // One tap asks Health Connect for everything; without it on the phone, setup is in Settings.
                                onClick = if (hcOnPhone) allowAllInHealthConnect else onOpenSettings,
                                colors = ButtonDefaults.buttonColors(containerColor = TealBright),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth().testTag("home_hc_allow_all_btn"),
                            ) {
                                Text(
                                    if (hcOnPhone) "Allow everything in Health Connect" else "Connect Health Connect / Watch in Settings",
                                    color = Color.Black,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 12.sp,
                                )
                            }
                            if (hcOnPhone) {
                                OutlinedButton(
                                    onClick = onOpenSettings,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text("Watch & Fitbit setup in Settings", fontSize = 12.sp)
                                }
                            }
                        }
                    }

                    (biometricsSyncStatus ?: fitbitStatus)?.let { msg ->
                        Text(msg, color = CyanAccent, fontSize = 11.sp)
                    }
                }
            }
        }

        // Coach Insight Card (Watch + Fitbit Air + Training Aware!)
        val insightText = remember(history, streaks, existingCheckIn, fitbit, settings.dailyStepGoal) {
            val recentPrs = history.take(3).sumOf { it.prCount }
            val fbReady = fitbit?.readinessScore
            val fbSleep = fitbit?.sleepHours
            val fbHrv = fitbit?.hrvMs
            val stepsToday = listOfNotNull(fitbit?.steps, fitbit?.watchSteps).maxOrNull()
            val curLiveHr = fitbit?.liveHeartRate ?: fitbit?.watchHeartRate
            val rhr = fitbit?.restingHeartRate
            val goalSteps = settings.dailyStepGoal.coerceAtLeast(1000)
            when {
                fbReady != null && fbReady < 62 ->
                    "Your wearable shows lower recovery ($fbReady/100" +
                        (fbSleep?.let { ", ${"%.1f".format(it)}h sleep" } ?: "") +
                        "). Focus on clean technique or drop 10% load today."
                fbReady != null && fbReady >= 82 ->
                    "Recovery looks dialed in ($fbReady/100 readiness" +
                        (fbHrv?.let { ", HRV ${it.toInt()} ms" } ?: "") +
                        ")! Great day to chase PRs and hit your overload targets."
                curLiveHr != null && rhr != null && curLiveHr >= rhr + 28 ->
                    "Elevated heart rate detected ($curLiveHr bpm vs $rhr bpm RHR). Take an extra 30–60s between heavy sets and stay hydrated."
                stepsToday != null && stepsToday >= goalSteps ->
                    "Crushing daily movement with ${String.format(Locale.US, "%,d", stepsToday)} steps today! Keep hydration and carbs topped up for recovery."
                stepsToday != null && stepsToday in 1 until (goalSteps / 3) && LocalTime.now().hour >= 15 ->
                    "You're at ${String.format(Locale.US, "%,d", stepsToday)} / ${String.format(Locale.US, "%,d", goalSteps)} steps today — a brisk 15-min walk after training boosts recovery and daily burn."
                existingCheckIn != null && existingCheckIn.energy <= 2 ->
                    "Low energy logged today (${existingCheckIn.energy}/5). Keep compound form sharp and trim 1 accessory set if needed — showing up still wins!"
                recentPrs > 0 ->
                    "You smashed $recentPrs Personal Record${if (recentPrs > 1) "s" else ""} across your last 3 workouts! Your progressive overload is paying off."
                (streaks.daysSinceLastWorkout ?: 0) >= 3 ->
                    "It's been ${streaks.daysSinceLastWorkout} days since your last session. Your muscles are fully recovered — even a 30-min session restarts momentum."
                history.isEmpty() ->
                    "Log your first session today so IronPulse can learn your strength levels and auto-recommend weights & reps next visit."
                else ->
                    "Consistency is your superpower: ${streaks.currentWeekCount}/${streaks.weeklyGoal} workouts logged this week. Keep building the chain!"
            }
        }
        Card(
            colors = CardDefaults.cardColors(containerColor = SurfaceElevated),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, PurpleAccent.copy(alpha = 0.4f), RoundedCornerShape(14.dp)),
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text("IRONPULSE COACH INSIGHT", color = PurpleAccent, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                Spacer(Modifier.height(4.dp))
                Text(insightText, color = TextPrimary, fontSize = 13.sp, lineHeight = 19.sp)
            }
        }

        // Daily Readiness & Bodyweight Check-In
        Card(
            colors = CardDefaults.cardColors(containerColor = SurfaceDark),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text("Daily Readiness Check-In", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text(
                            text = if (existingCheckIn != null) {
                                "Logged today • Energy ${existingCheckIn.energy}/5 • Sleep ${existingCheckIn.sleep}/5"
                            } else "Track energy, sleep & morning weight",
                            color = if (existingCheckIn != null) EmeraldPr else TextMuted,
                            fontSize = 12.sp,
                        )
                    }
                    OutlinedButton(onClick = { showCheckInForm = !showCheckInForm }) {
                        Text(if (showCheckInForm) "Hide" else if (existingCheckIn != null) "Edit" else "Check In")
                    }
                }

                if (showCheckInForm) {
                    Text("Energy Level ($energy/5)", color = TextMuted, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        (1..5).forEach { v ->
                            FilterChip(selected = energy == v, onClick = { energy = v }, label = { Text("$v") })
                        }
                    }
                    Text("Sleep Quality ($sleep/5)", color = TextMuted, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        (1..5).forEach { v ->
                            FilterChip(selected = sleep == v, onClick = { sleep = v }, label = { Text("$v") })
                        }
                    }
                    OutlinedTextField(
                        value = weightInput,
                        onValueChange = { weightInput = it },
                        label = { Text("Today's Bodyweight (${settings.weightUnit}, optional)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = {
                            vm.saveDailyCheckIn(energy, sleep, soreness, weightInput.toDoubleOrNull())
                            showCheckInForm = false
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Save Check-In", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Weekly review + hard sets per muscle
        val weekReview = remember(history, nutritionLogs, measurements, settings, activePlan) { vm.weeklyReview() }
        WeeklyReviewCard(weekReview, settings.weightUnit)
        val volumes = remember(history) { vm.muscleVolumes() }
        MuscleVolumeCard(volumes)

        // Muscle Recovery Heatmap
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Muscle Recovery Status", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text(
                "Live recovery readiness computed from your completed sessions",
                color = TextMuted,
                fontSize = 12.sp,
            )
            MuscleRecoveryHeatmap(recoveryMap = recoveryMap)
        }

        // Quick Discover Community Programs CTA
        OutlinedButton(
            onClick = onOpenDiscoverPrograms,
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(12.dp),
        ) {
            Icon(Icons.Default.Explore, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Browse 14 Proven Community Programs (PPL, PHUL, 5×5...)")
        }

        Spacer(Modifier.height(72.dp))
    }

    inspectExercise?.let { ex ->
        ExerciseDetailDialog(
            exercise = ex,
            recommendation = vm.recommendationFor(ex.id),
            weightUnit = settings.weightUnit,
            serverUrl = settings.serverUrl,
            isFavorite = ex.id in settings.favoriteExerciseIds,
            onToggleFavorite = { vm.toggleFavoriteExercise(ex.id) },
            canAddToActiveWorkout = false,
            onAddToWorkout = {},
            onDismiss = { inspectExercise = null },
        )
    }
}

@Composable
private fun FitbitMiniStat(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = color, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
        Text(label, color = TextMuted, fontSize = 10.sp)
    }
}

@Composable
private fun WeeklyReviewCard(review: com.ironpulse.app.data.WeeklyReview, weightUnit: String) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceDark),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().border(1.dp, GoldPr.copy(alpha = 0.45f), RoundedCornerShape(16.dp)),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("THIS WEEK", color = GoldPr, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
            val workouts = if (review.workoutsPlanned > 0) "${review.workoutsDone}/${review.workoutsPlanned}" else "${review.workoutsDone}"
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                ReviewStat("Workouts", workouts)
                ReviewStat("PRs", "${review.prCount}")
                ReviewStat("Avg kcal", if (review.daysFoodLogged > 0) "${review.avgCalories}" else "–")
                ReviewStat("Protein", if (review.daysFoodLogged > 0) "${review.avgProteinGrams}g" else "–")
            }
            review.weightChange?.let { d ->
                val sign = if (d > 0) "+" else ""
                Text("Weight trend: $sign$d $weightUnit this week", color = TextMuted, fontSize = 12.sp)
            }
            review.topLift?.let { lift ->
                Text(
                    "Best gain: ${lift.exerciseName} (est. 1RM ${lift.fromE1Rm.toInt()} → ${lift.toE1Rm.toInt()} $weightUnit)",
                    color = EmeraldPr,
                    fontSize = 12.sp,
                )
            }
            if (review.cardioMinutes > 0) {
                Text("Cardio: ${review.cardioMinutes} min this week", color = TextMuted, fontSize = 12.sp)
            }
            if (review.stalledLifts.isNotEmpty()) {
                Text(
                    "Stalled: ${review.stalledLifts.take(3).joinToString(", ")}",
                    color = AmberSecondary,
                    fontSize = 12.sp,
                )
            }
            Text(review.suggestion, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, lineHeight = 17.sp)
        }
    }
}

@Composable
private fun ReviewStat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = TextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
        Text(label, color = TextMuted, fontSize = 10.sp)
    }
}

@Composable
private fun MuscleVolumeCard(volumes: List<com.ironpulse.app.data.MuscleVolume>) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceDark),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().border(1.dp, CyanAccent.copy(alpha = 0.35f), RoundedCornerShape(16.dp)),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("HARD SETS PER MUSCLE • LAST 7 DAYS", color = CyanAccent, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
            if (volumes.isEmpty()) {
                Text("Finish a workout to see how many hard sets each muscle got.", color = TextMuted, fontSize = 12.sp)
            } else {
                Text("Most people grow best on 10-20 hard sets per muscle a week.", color = TextMuted, fontSize = 11.sp)
                volumes.sortedByDescending { it.sets }.take(10).forEach { v ->
                    val color = when (v.status) {
                        "low" -> SunsetOrange
                        "high" -> CoralPrimary
                        else -> EmeraldPr
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            v.muscle.replaceFirstChar { it.uppercase() },
                            color = TextPrimary,
                            fontSize = 12.sp,
                            modifier = Modifier.width(96.dp),
                        )
                        LinearProgressIndicator(
                            progress = { (v.sets / 20f).coerceIn(0f, 1f) },
                            modifier = Modifier.weight(1f).height(7.dp).clip(RoundedCornerShape(4.dp)),
                            color = color,
                            trackColor = SurfaceElevated,
                        )
                        Text("${v.sets}", color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(26.dp))
                    }
                }
            }
        }
    }
}

