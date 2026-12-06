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
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material.icons.filled.SystemUpdate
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
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ironpulse.app.IronPulseViewModel
import com.ironpulse.app.data.AppUpdateState
import com.ironpulse.app.data.AppUpdater
import com.ironpulse.app.data.MotivationLibrary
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
import java.time.LocalTime

@Composable
fun HomeScreen(
    vm: IronPulseViewModel,
    onStartRoutine: (WorkoutRoutine) -> Unit,
    onResumeActiveWorkout: () -> Unit,
    onStartQuickWorkout: () -> Unit,
    onOpenDiscoverPrograms: () -> Unit,
    onOpenMeals: (Int) -> Unit = {},
    onOpenBarcodeScanner: () -> Unit = {},
) {
    val activePlan by vm.activePlan.collectAsState()
    val workout by vm.workout.collectAsState()
    val history by vm.history.collectAsState()
    val settings by vm.settings.collectAsState()
    val checkIns by vm.checkIns.collectAsState()
    val fitbit by vm.fitbitSnapshot.collectAsState()
    val fitbitStatus by vm.fitbitStatus.collectAsState()
    val nutritionLogs by vm.nutritionLogs.collectAsState()
    val measurements by vm.measurements.collectAsState()
    val appUpdateState by vm.appUpdateState.collectAsState()
    var inspectExercise by remember { mutableStateOf<Exercise?>(null) }

    val macroTargets = remember(settings, measurements, workout.isActive, activePlan) { vm.dailyMacroTargets() }
    val todayMacros = remember(nutritionLogs) { vm.todayMacroSummary() }
    val todayWater = remember(settings.dailyWaterMlByDate) { vm.todayWaterMl() }

    val streaks = remember(history, settings.weeklyWorkoutGoal) { vm.streakStats() }
    val recoveryMap = remember(history) { vm.muscleRecoveryMap() }
    val todayKey = remember { ProgressiveOverloadEngine.dayKeyOf() }
    val todayRoutine = remember(activePlan, history) { vm.todayRoutine() }
    val nextRoutine = remember(activePlan, history) { vm.nextSuggestedRoutine() }
    val existingCheckIn = remember(checkIns) { vm.todayCheckIn() }

    var quoteOffset by remember { mutableIntStateOf(0) }
    val homeCurated = remember(quoteOffset) { MotivationLibrary.curatedQuoteForToday(quoteOffset) }
    val quote = homeCurated.text
    val quoteTag = homeCurated.attribution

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
        val adaptiveCoach = remember(settings, measurements, nutritionLogs) { vm.adaptiveExpenditure() }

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

        // Vibrant Daily Islamic Gym Motivation Quote Card (tap to shuffle 50+ quotes!)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(QuotePurpleGradient)
                .border(1.dp, MagentaAccent.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                .clickable { quoteOffset++ }
                .padding(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${homeCurated.badge} • DAILY DISCIPLINE",
                        color = GoldPr,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Spacer(Modifier.height(5.dp))
                    Text(
                        text = "\"$quote\"",
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontStyle = FontStyle.Italic,
                        lineHeight = 21.sp,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "— $quoteTag",
                        color = Color.White.copy(alpha = 0.78f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                IconButton(onClick = { quoteOffset++ }) {
                    Icon(Icons.Default.Refresh, contentDescription = "Next quote", tint = GoldPr)
                }
            }
        }

        // Fitbit Air (via MCP) Recovery & Telemetry Card
        val fbSnap = fitbit
        if (fbSnap != null || settings.fitbitMcpEnabled) {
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
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${fbSnap?.deviceName ?: settings.fitbitPairedDevice} • MCP LIVE",
                                    color = TealBright,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                )
                                val rScore = fbSnap?.readinessScore
                                Text(
                                    text = if (rScore != null) "Recovery Readiness: $rScore / 100" else "Tap Sync to pull Fitbit Air metrics",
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
                            OutlinedButton(onClick = { vm.syncFitbitAirNow() }) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Sync", fontSize = 12.sp)
                            }
                        }

                        if (fbSnap != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                val sl = fbSnap.sleepHours
                                val hrv = fbSnap.hrvMs
                                val rhr = fbSnap.restingHeartRate
                                val st = fbSnap.steps
                                FitbitMiniStat("Sleep", if (sl != null) "${"%.1f".format(sl)}h" else "—", ElectricBlue)
                                FitbitMiniStat("HRV", if (hrv != null) "${hrv.toInt()}ms" else "—", EmeraldPr)
                                FitbitMiniStat("RHR", if (rhr != null) "$rhr bpm" else "—", CoralPrimary)
                                FitbitMiniStat("Steps", if (st != null) "$st" else "—", CyanAccent)
                            }
                            val azm = fbSnap.activeZoneMinutes
                            val spo2 = fbSnap.spo2Pct
                            val extras = listOfNotNull(
                                azm?.let { "AZM: ${it}m" },
                                spo2?.let { "SpO₂: ${"%.1f".format(it)}%" },
                                fbSnap.caloriesBurned?.let { "$it kcal" },
                            ).joinToString(" • ")
                            if (extras.isNotBlank()) {
                                Text(extras, color = TextMuted, fontSize = 11.sp)
                            }
                        }

                        fitbitStatus?.let { msg ->
                            Text(msg, color = CyanAccent, fontSize = 11.sp)
                        }
                    }
                }
            }
        }

        // Coach Insight Card (Fitbit Air + Training Aware!)
        val insightText = remember(history, streaks, existingCheckIn, fitbit) {
            val recentPrs = history.take(3).sumOf { it.prCount }
            val fbReady = fitbit?.readinessScore
            val fbSleep = fitbit?.sleepHours
            val fbHrv = fitbit?.hrvMs
            when {
                fbReady != null && fbReady < 62 ->
                    "Fitbit Air shows lower recovery ($fbReady/100" +
                        (fbSleep?.let { ", ${"%.1f".format(it)}h sleep" } ?: "") +
                        "). Focus on clean technique or drop 10% load today."
                fbReady != null && fbReady >= 82 ->
                    "Fitbit Air green-lights a big session ($fbReady/100 readiness" +
                        (fbHrv?.let { ", HRV ${it.toInt()} ms" } ?: "") +
                        ")! Great day to chase PRs and hit your overload targets."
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
