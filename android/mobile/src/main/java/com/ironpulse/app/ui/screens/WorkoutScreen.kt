package com.ironpulse.app.ui.screens

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import com.ironpulse.app.data.TrainingInsights
import com.ironpulse.shared.LoggedSet
import androidx.compose.ui.platform.testTag
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ironpulse.app.IronPulseViewModel
import com.ironpulse.app.data.ProgressiveOverloadEngine
import com.ironpulse.app.data.RedditAllStarAnalytics
import com.ironpulse.app.ui.components.PlateCalculatorDialog
import com.ironpulse.app.ui.components.SwapExerciseDialog
import com.ironpulse.app.ui.theme.AmberSecondary
import com.ironpulse.app.ui.theme.BgDark
import com.ironpulse.app.ui.theme.CoralPrimary
import com.ironpulse.app.ui.theme.CyanAccent
import com.ironpulse.app.ui.theme.ElectricBlue
import com.ironpulse.app.ui.theme.EmeraldPr
import com.ironpulse.app.ui.theme.EmeraldWinGradient
import com.ironpulse.app.ui.theme.GoldPr
import com.ironpulse.app.ui.theme.HeroBlueGradient
import com.ironpulse.app.ui.theme.MagentaAccent
import com.ironpulse.app.ui.theme.PurpleAccent
import com.ironpulse.app.ui.theme.QuotePurpleGradient
import com.ironpulse.app.ui.theme.RestTimerGradient
import com.ironpulse.app.ui.theme.SunsetOrange
import com.ironpulse.app.ui.theme.SurfaceDark
import com.ironpulse.app.ui.theme.SurfaceElevated
import com.ironpulse.app.ui.theme.TextMuted
import com.ironpulse.app.ui.theme.TextPrimary
import com.ironpulse.app.ui.theme.muscleAccentColor
import com.ironpulse.shared.ActiveExerciseLog
import com.ironpulse.shared.CompletedWorkout
import com.ironpulse.shared.Exercise
import com.ironpulse.shared.OverloadRecommendation
import com.ironpulse.shared.SetType
import kotlinx.coroutines.delay

private sealed class WorkoutInspectMode {
    abstract val exercise: Exercise
    data class ActiveItem(override val exercise: Exercise, val workoutIndex: Int) : WorkoutInspectMode()
    data class SwapCandidate(override val exercise: Exercise, val targetWorkoutIndex: Int) : WorkoutInspectMode()
}

@Composable
fun WorkoutScreen(vm: IronPulseViewModel, onLogFood: () -> Unit = {}) {
    val context = LocalContext.current
    val workout by vm.workout.collectAsState()
    val settings by vm.settings.collectAsState()
    val history by vm.history.collectAsState()
    val allExercises by vm.allExercises.collectAsState()
    val summary by vm.lastFinishedSummary.collectAsState()
    val activePlan by vm.activePlan.collectAsState()
    val prBanner by vm.latestPrBanner.collectAsState()
    var confirmFinish by remember { mutableStateOf(false) }
    val swapBanner by vm.swapFeedbackBanner.collectAsState()

    var showAddExercise by remember { mutableStateOf(false) }
    var showRestPicker by remember { mutableStateOf(false) }
    var showDiscardConfirm by remember { mutableStateOf(false) }
    var plateCalcWeight by remember { mutableStateOf<Double?>(null) }
    var swapIndex by remember { mutableStateOf<Int?>(null) }
    var alsoUpdatePlanOnSwap by remember { mutableStateOf(false) }
    var inspectMode by remember { mutableStateOf<WorkoutInspectMode?>(null) }
    var progressFor by remember { mutableStateOf<Pair<String, String>?>(null) }
    val cardioIds by vm.cardioExerciseIds.collectAsState()
    var editNoteIndex by remember { mutableStateOf<Int?>(null) }
    var confirmRemoveIndex by remember { mutableStateOf<Int?>(null) }
    var holdTimerExerciseName by remember { mutableStateOf<String?>(null) }

    // Auto-dismiss live PR celebration banner after 7 seconds
    LaunchedEffect(prBanner) {
        if (prBanner != null) {
            delay(7000)
            vm.dismissPrBanner()
        }
    }

    // Auto-dismiss mid-workout swap confirmation banner after 4.5 seconds
    LaunchedEffect(swapBanner) {
        if (swapBanner != null) {
            delay(4500)
            vm.dismissSwapBanner()
        }
    }

    summary?.let { doneWk ->
        val fuelHint = remember(doneWk.id) { vm.postWorkoutFuelHint() }
        WorkoutSummaryDialog(
            completed = doneWk,
            weightUnit = settings.weightUnit,
            fuelHint = fuelHint,
            onOpenFood = {
                if (settings.foodSource == com.ironpulse.shared.FoodSource.MYFITNESSPAL && settings.healthConnectEnabled) {
                    com.ironpulse.app.ui.openMyFitnessPal(context)
                } else {
                    onLogFood()
                }
            },
            showOpenFood = true,
            openFoodLabel = if (settings.foodSource == com.ironpulse.shared.FoodSource.MYFITNESSPAL && settings.healthConnectEnabled) {
                "Log it in MyFitnessPal"
            } else {
                "Log it now"
            },
            onShare = {
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "IronPulse: ${doneWk.name}")
                    putExtra(Intent.EXTRA_TEXT, vm.buildWorkoutShareText(doneWk))
                }
                context.startActivity(Intent.createChooser(share, "Share Workout Recap"))
            },
            onShareCard = {
                com.ironpulse.app.ui.components.WorkoutShareCard.share(
                    context, doneWk, settings.weightUnit, vm.buildWorkoutShareText(doneWk),
                )
            },
            onSaveAsRoutine = { vm.convertWorkoutToRoutine(doneWk) },
            onDismiss = { vm.dismissFinishedSummary() },
        )
    }

    if (!workout.isActive) {
        val suggestedRoutine = remember(activePlan, history) { vm.nextSuggestedRoutine() }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(BgDark)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(8.dp))

            // RP Hypertrophy / JEFIT 1-Tap Mesocycle Deload Week Toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (settings.deloadModeEnabled) AmberSecondary.copy(alpha = 0.16f) else SurfaceDark)
                    .border(
                        1.dp,
                        if (settings.deloadModeEnabled) AmberSecondary else SurfaceElevated,
                        RoundedCornerShape(14.dp),
                    )
                    .clickable { vm.toggleDeloadMode() }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (settings.deloadModeEnabled) "⚡ Deload Week Mode ACTIVE (-20%)" else "Mesocycle Deload Mode (-20% Load)",
                        color = if (settings.deloadModeEnabled) AmberSecondary else TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = if (settings.deloadModeEnabled) "All recommended weights scaled to 80% for recovery"
                        else "Tap to drop working weights 20% for a recovery week",
                        color = TextMuted,
                        fontSize = 11.sp,
                    )
                }
                Box(
                    modifier = Modifier
                        .background(
                            if (settings.deloadModeEnabled) AmberSecondary else SurfaceElevated,
                            RoundedCornerShape(8.dp),
                        )
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = if (settings.deloadModeEnabled) "ON" else "OFF",
                        color = if (settings.deloadModeEnabled) Color.Black else TextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
            }

            // 1-Tap Launch Suggested Session right from Workout tab
            suggestedRoutine?.let { routine ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(HeroBlueGradient)
                        .border(1.dp, CyanAccent.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
                        .padding(18.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("NEXT SCHEDULED SESSION • ${routine.dayOfWeek}", color = CyanAccent, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                        Text(routine.name, color = TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                        Text(
                            "${routine.exercises.size} exercises • Smart progressive overload targets ready",
                            color = TextPrimary.copy(alpha = 0.8f),
                            fontSize = 12.sp,
                        )
                        Button(
                            onClick = { vm.startWorkoutFromRoutine(routine) },
                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldPr),
                            modifier = Modifier.fillMaxWidth().height(50.dp),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.Black)
                            Spacer(Modifier.width(6.dp))
                            Text("Start ${routine.name}", color = Color.Black, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                        }
                    }
                }
            }

            Button(
                onClick = { vm.startEmptyWorkout() },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(12.dp),
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Start Freestyle Workout", fontWeight = FontWeight.Bold)
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { plateCalcWeight = if (settings.weightUnit == "lb") 135.0 else 60.0 },
                    modifier = Modifier.weight(1f).height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Default.FitnessCenter, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Plate Calc", fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = { holdTimerExerciseName = "Isometric Hold / Plank" },
                    modifier = Modifier.weight(1f).height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Default.HourglassTop, contentDescription = null, tint = PurpleAccent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Hold Timer", fontSize = 12.sp)
                }
            }

            Spacer(Modifier.height(60.dp))
        }
    } else {
        Box(modifier = Modifier.fillMaxSize().background(BgDark)) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Vibrant Gradient Workout Header Bar
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(HeroBlueGradient)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    workout.workoutName,
                                    color = Color.White,
                                    fontSize = 19.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(
                                            if (settings.deloadModeEnabled) AmberSecondary
                                            else Color.White.copy(alpha = 0.16f),
                                        )
                                        .clickable { vm.toggleDeloadMode() }
                                        .padding(horizontal = 7.dp, vertical = 3.dp),
                                ) {
                                    Text(
                                        text = if (settings.deloadModeEnabled) "DELOAD -20%" else "Deload",
                                        color = if (settings.deloadModeEnabled) Color.Black else Color.White.copy(alpha = 0.9f),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                    )
                                }
                            }
                            Spacer(Modifier.height(3.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("⏱ ${formatClock(workout.elapsedSeconds)}", color = GoldPr, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Text("🏋️ ${workout.totalVolume.toInt()} ${settings.weightUnit}", color = Color.White.copy(alpha = 0.9f), fontSize = 12.sp)
                                Text("✅ ${workout.completedSetsCount} sets", color = EmeraldPr, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                workout.liveHeartRate?.let { hr ->
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.Favorite, contentDescription = null, tint = CoralPrimary, modifier = Modifier.size(14.dp))
                                        Text(" $hr", color = CoralPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            IconButton(onClick = {
                                plateCalcWeight = if (settings.weightUnit == "lb") 135.0 else 60.0
                            }) {
                                Icon(Icons.Default.FitnessCenter, contentDescription = "Plate calculator", tint = Color.White)
                            }
                            Button(
                                onClick = { confirmFinish = true },
                                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPr),
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Text("Finish", color = Color.Black, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }
                }

                if (confirmFinish) {
                    val pending = workout.exercises.sumOf { ex -> ex.sets.count { !it.completed } }
                    val done = workout.completedSetsCount
                    AlertDialog(
                        onDismissRequest = { confirmFinish = false },
                        title = { Text("Finish workout?") },
                        text = {
                            Text(
                                if (done == 0) "No sets are ticked yet — nothing will be saved to history."
                                else if (pending > 0) "$done sets done. $pending unticked set${if (pending == 1) "" else "s"} will be left out of your history."
                                else "All $done sets done. Nice work!",
                            )
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                confirmFinish = false
                                if (done == 0) vm.discardWorkout() else vm.finishAndSaveWorkout()
                            }) { Text(if (done == 0) "Discard" else "Finish") }
                        },
                        dismissButton = { TextButton(onClick = { confirmFinish = false }) { Text("Keep training") } },
                    )
                }

                // Instant Mid-Workout Live PR Celebration Banner (Hevy / Boostcamp / StrengthLog)
                prBanner?.let { bannerMsg ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(EmeraldWinGradient)
                            .border(1.5.dp, GoldPr, RoundedCornerShape(14.dp))
                            .clickable { vm.dismissPrBanner() }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Default.EmojiEvents, contentDescription = null, tint = GoldPr, modifier = Modifier.size(22.dp))
                            Text(
                                text = bannerMsg,
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                lineHeight = 16.sp,
                            )
                        }
                        IconButton(onClick = { vm.dismissPrBanner() }, modifier = Modifier.size(26.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Dismiss PR banner", tint = Color.White, modifier = Modifier.size(16.dp))
                        }
                    }
                }

                // Instant Mid-Workout Swap Confirmation Banner
                swapBanner?.let { swapMsg ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(SunsetOrange.copy(alpha = 0.2f))
                            .border(1.dp, SunsetOrange, RoundedCornerShape(12.dp))
                            .clickable { vm.dismissSwapBanner() }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = swapMsg,
                            color = TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = { vm.dismissSwapBanner() }, modifier = Modifier.size(24.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Dismiss", tint = SunsetOrange, modifier = Modifier.size(16.dp))
                        }
                    }
                }

                // Exercise Cards List
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(
                        start = 12.dp,
                        end = 12.dp,
                        top = 10.dp,
                        bottom = if (workout.restRemainingSeconds > 0) 168.dp else 96.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item(key = "mid_workout_tip") {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (workout.exercises.isNotEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(SunsetOrange.copy(alpha = 0.12f))
                                        .border(1.dp, SunsetOrange.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(Icons.Default.SwapHoriz, contentDescription = null, tint = SunsetOrange, modifier = Modifier.size(15.dp))
                                    Text(
                                        text = "Machine in use? Tap the orange Swap button on any exercise to switch mid-workout.",
                                        color = TextPrimary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                            }
                        }
                    }

                    itemsIndexed(
                        items = workout.exercises,
                        key = { idx, ex -> "${idx}_${ex.exerciseId}_${ex.sets.firstOrNull()?.id ?: "empty"}" },
                    ) { eIdx, exLog ->
                        val rec = remember(
                            exLog.exerciseId,
                            exLog.targetReps,
                            history,
                            settings.weightUnit,
                            settings.deloadModeEnabled,
                        ) {
                            vm.recommendationFor(exLog.exerciseId, exLog.targetReps)
                        }
                        val isCardio = exLog.exerciseId in cardioIds
                        val stall = remember(exLog.exerciseId, exLog.targetReps, history, isCardio, settings.stallSnoozedUntil) {
                            if (isCardio) null else vm.stallAdviceFor(exLog.exerciseId, exLog.exerciseName, exLog.targetReps)
                        }
                        ExerciseLogCard(
                            exerciseLog = exLog,
                            recommendation = rec,
                            weightUnit = settings.weightUnit,
                            isCardio = isCardio,
                            stallAdvice = stall,
                            onStallPick = { option ->
                                when (option.fix) {
                                    com.ironpulse.app.data.StallFix.ADD_SET -> {
                                        vm.addSet(eIdx)
                                        vm.snoozeStall(exLog.exerciseId)
                                    }
                                    // Opens the picker; the stalled exercise leaves the workout when one is chosen.
                                    com.ironpulse.app.data.StallFix.SWAP -> swapIndex = eIdx
                                    com.ironpulse.app.data.StallFix.REP_RANGE -> option.newRepRange?.let {
                                        vm.applyRepRangeToExercise(eIdx, it)
                                        vm.snoozeStall(exLog.exerciseId)
                                    }
                                }
                            },
                            onOpenProgress = { progressFor = exLog.exerciseId to exLog.exerciseName },
                            onCardioUpdate = { sIdx, seconds, meters -> vm.updateCardioSet(eIdx, sIdx, seconds, meters) },
                            canSupersetWithNext = eIdx < workout.exercises.lastIndex,
                            onInspectExercise = {
                                val resolved = vm.resolveExercise(exLog.exerciseId, exLog.exerciseName)
                                inspectMode = WorkoutInspectMode.ActiveItem(resolved, eIdx)
                            },
                            onApplyRecommendation = { vm.applyRecommendationToExercise(eIdx, rec) },
                            onAddWarmups = { vm.addWarmupRamp(eIdx) },
                            onOpenPlateCalc = { w -> plateCalcWeight = w },
                            onSwapExercise = { swapIndex = eIdx },
                            onToggleSuperset = { vm.toggleSupersetWithNext(eIdx) },
                            onCycleRest = { vm.cycleExerciseRestSeconds(eIdx) },
                            onOpenHoldTimer = { holdTimerExerciseName = exLog.exerciseName },
                            onToggleDumbbell = { vm.toggleDumbbellDoubled(eIdx) },
                            onEditNote = { editNoteIndex = eIdx },
                            onRemoveExercise = {
                                if (exLog.sets.any { it.completed }) confirmRemoveIndex = eIdx
                                else vm.removeExerciseFromWorkout(eIdx)
                            },
                            onSetUpdate = { sIdx, w, r, type -> vm.updateSet(eIdx, sIdx, w, r, type) },
                            onAdjustSet = { sIdx, wDelta, rDelta -> vm.adjustSetValue(eIdx, sIdx, wDelta, rDelta) },
                            onCycleRpe = { sIdx -> vm.cycleSetRpe(eIdx, sIdx) },
                            onToggleComplete = { sIdx -> vm.toggleSetCompleted(eIdx, sIdx) },
                            onRemoveSet = { sIdx -> vm.removeSet(eIdx, sIdx) },
                            onAddSet = { vm.addSet(eIdx) },
                        )
                    }

                    item(key = "workout_footer_actions") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Button(
                                onClick = { showAddExercise = true },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text("Add Exercise", fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = { showRestPicker = true },
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Icon(Icons.Default.Timer, contentDescription = null, tint = CyanAccent)
                                Spacer(Modifier.width(4.dp))
                                Text("Rest")
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        TextButton(
                            onClick = { showDiscardConfirm = true },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Discard Workout", color = CoralPrimary)
                        }
                    }
                }
            }

            // Vibrant Docked Live Rest Timer Banner with Hype Cue
            if (workout.restRemainingSeconds > 0) {
                val progress = if (workout.restTotalSeconds > 0) {
                    workout.restRemainingSeconds.toFloat() / workout.restTotalSeconds.toFloat()
                } else 0f
                val hype = "Recover for your next set"

                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(12.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(RestTimerGradient)
                        .border(1.5.dp, CyanAccent.copy(alpha = 0.75f), RoundedCornerShape(16.dp))
                        .padding(14.dp),
                ) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("REST TIMER • SYNCED TO WATCH", color = CyanAccent, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                                Text(
                                    text = formatClock(workout.restRemainingSeconds),
                                    color = Color.White,
                                    fontSize = 28.sp,
                                    fontWeight = FontWeight.Black,
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = { vm.adjustRestTimer(-15) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                ) { Text("-15s", color = Color.White, fontSize = 12.sp) }
                                OutlinedButton(
                                    onClick = { vm.adjustRestTimer(15) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                ) { Text("+15s", color = Color.White, fontSize = 12.sp) }
                                Button(
                                    onClick = { vm.skipRestTimer() },
                                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldPr),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                ) { Text("Skip", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 12.sp) }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(hype, color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp, fontStyle = FontStyle.Italic)
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                            color = EmeraldPr,
                            trackColor = Color.Black.copy(alpha = 0.35f),
                        )
                    }
                }
            }
        }
    }

    // Plate Calculator Dialog
    plateCalcWeight?.let { initW ->
        PlateCalculatorDialog(
            initialWeight = initW,
            weightUnit = settings.weightUnit,
            defaultBarWeight = vm.effectiveBarWeight(settings),
            onDismiss = { plateCalcWeight = null },
            platesOwned = settings.platesOwned,
            onPlatesOwnedChange = { vm.setPlatesOwned(it) },
        )
    }

    progressFor?.let { (id, name) ->
        ExerciseProgressDialog(vm = vm, exerciseId = id, exerciseName = name, onDismiss = { progressFor = null })
    }

    // Add Exercise Dialog
    if (showAddExercise) {
        Dialog(
            onDismissRequest = { showAddExercise = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            ExercisesScreen(
                vm = vm,
                onAddToWorkout = { ex ->
                    vm.addExerciseToActiveWorkout(ex)
                    showAddExercise = false
                },
            )
        }
    }

    // Rock-Solid Full-Screen Mid-Workout Swap Dialog!
    swapIndex?.let { idx ->
        val cur = workout.exercises.getOrNull(idx)
        if (cur != null) {
            val alternatives = remember(cur.exerciseId, cur.exerciseName, allExercises) {
                vm.alternativesFor(cur.exerciseId, cur.exerciseName)
            }
            SwapExerciseDialog(
                currentExerciseName = cur.exerciseName,
                alternatives = alternatives,
                allExercises = allExercises,
                headerTag = "⇄ SWAP MID-WORKOUT",
                subtitle = "Machine in use? Pick any alternative grouped by equipment — keeps all your other sets safe.",
                showUpdatePlanOption = workout.routineId != null,
                updatePlanChecked = alsoUpdatePlanOnSwap,
                onToggleUpdatePlan = { alsoUpdatePlanOnSwap = it },
                onInspect = { alt -> inspectMode = WorkoutInspectMode.SwapCandidate(alt, idx) },
                onSelectSwap = { replacement ->
                    vm.swapExerciseInWorkout(idx, replacement, alsoUpdatePlan = alsoUpdatePlanOnSwap)
                    alsoUpdatePlanOnSwap = false
                    swapIndex = null
                },
                onDismiss = {
                    alsoUpdatePlanOnSwap = false
                    swapIndex = null
                },
            )
        }
    }

    // Persistent Exercise Note Editor
    editNoteIndex?.let { idx ->
        val cur = workout.exercises.getOrNull(idx)
        if (cur != null) {
            var noteDraft by remember(cur.exerciseId) { mutableStateOf(cur.notes) }
            AlertDialog(
                onDismissRequest = { editNoteIndex = null },
                title = { Text("Cue / Note for ${cur.exerciseName}", fontSize = 16.sp, fontWeight = FontWeight.Bold) },
                text = {
                    OutlinedTextField(
                        value = noteDraft,
                        onValueChange = { noteDraft = it },
                        label = { Text("e.g. Seat pin #4, pause 1s at chest") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth(),
                    )
                },
                confirmButton = {
                    Button(onClick = {
                        vm.saveExerciseNote(idx, noteDraft)
                        editNoteIndex = null
                    }) { Text("Save Note") }
                },
                dismissButton = {
                    TextButton(onClick = { editNoteIndex = null }) { Text("Cancel") }
                },
            )
        }
    }

    // Mid-Workout How-To-Perform Form Guide Dialog (with 1-tap Swap button!)
    inspectMode?.let { mode ->
        val ex = mode.exercise
        ExerciseDetailDialog(
            exercise = ex,
            recommendation = vm.recommendationFor(ex.id),
            weightUnit = settings.weightUnit,
            serverUrl = settings.serverUrl,
            isFavorite = ex.id in settings.favoriteExerciseIds,
            onToggleFavorite = { vm.toggleFavoriteExercise(ex.id) },
            canAddToActiveWorkout = true,
            actionButtonLabel = when (mode) {
                is WorkoutInspectMode.ActiveItem -> "Swap This Exercise"
                is WorkoutInspectMode.SwapCandidate -> "Swap to This Exercise"
            },
            onAddToWorkout = {
                when (mode) {
                    is WorkoutInspectMode.ActiveItem -> {
                        inspectMode = null
                        swapIndex = mode.workoutIndex
                    }
                    is WorkoutInspectMode.SwapCandidate -> {
                        vm.swapExerciseInWorkout(mode.targetWorkoutIndex, mode.exercise, alsoUpdatePlan = alsoUpdatePlanOnSwap)
                        alsoUpdatePlanOnSwap = false
                        inspectMode = null
                        swapIndex = null
                    }
                }
            },
            onDismiss = { inspectMode = null },
        )
    }

    if (showRestPicker) {
        AlertDialog(
            onDismissRequest = { showRestPicker = false },
            title = { Text("Start Rest Timer") },
            text = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(45, 60, 90, 120, 180).forEach { sec ->
                        Button(
                            onClick = {
                                vm.startRestTimer(sec)
                                showRestPicker = false
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        ) { Text("${sec}s", fontSize = 12.sp) }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showRestPicker = false }) { Text("Cancel") }
            },
        )
    }

    confirmRemoveIndex?.let { idx ->
        val target = workout.exercises.getOrNull(idx)
        if (target == null) {
            confirmRemoveIndex = null
        } else {
            val doneSets = target.sets.count { it.completed }
            AlertDialog(
                onDismissRequest = { confirmRemoveIndex = null },
                title = { Text("Remove ${target.exerciseName}?") },
                text = { Text("You've logged $doneSets set${if (doneSets == 1) "" else "s"} of this exercise. Removing it deletes them from this workout.") },
                confirmButton = {
                    TextButton(onClick = {
                        vm.removeExerciseFromWorkout(idx)
                        confirmRemoveIndex = null
                    }) { Text("Remove", color = CoralPrimary) }
                },
                dismissButton = {
                    TextButton(onClick = { confirmRemoveIndex = null }) { Text("Keep") }
                },
            )
        }
    }

    if (showDiscardConfirm) {
        AlertDialog(
            onDismissRequest = { showDiscardConfirm = false },
            title = { Text("Discard Workout?") },
            text = { Text("Logged sets in this session will not be saved.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.discardWorkout()
                    showDiscardConfirm = false
                }) { Text("Discard", color = CoralPrimary) }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardConfirm = false }) { Text("Keep Training") }
            },
        )
    }

    // Hevy / Strong / JEFIT Isometric / Timed Hold Countdown Timer Dialog (Planks, Dead Hangs, Wall Sits)
    holdTimerExerciseName?.let { exName ->
        IsometricHoldTimerDialog(
            exerciseName = exName,
            soundEnabled = settings.soundAlertsEnabled,
            vibrationEnabled = settings.vibrationAlertsEnabled,
            onDismiss = { holdTimerExerciseName = null },
        )
    }
}

@Composable
private fun ExerciseLogCard(
    exerciseLog: ActiveExerciseLog,
    recommendation: OverloadRecommendation,
    weightUnit: String,
    canSupersetWithNext: Boolean,
    isCardio: Boolean = false,
    stallAdvice: com.ironpulse.app.data.StallAdvice? = null,
    onStallPick: (com.ironpulse.app.data.StallOption) -> Unit = {},
    onOpenProgress: () -> Unit = {},
    onCardioUpdate: (Int, Int?, Double?) -> Unit = { _, _, _ -> },
    onInspectExercise: () -> Unit,
    onApplyRecommendation: () -> Unit,
    onAddWarmups: () -> Unit,
    onOpenPlateCalc: (Double) -> Unit,
    onSwapExercise: () -> Unit,
    onToggleSuperset: () -> Unit,
    onCycleRest: () -> Unit,
    onOpenHoldTimer: () -> Unit,
    onToggleDumbbell: () -> Unit,
    onEditNote: () -> Unit,
    onRemoveExercise: () -> Unit,
    onSetUpdate: (Int, Double?, Int?, SetType?) -> Unit,
    onAdjustSet: (Int, Double, Int) -> Unit,
    onCycleRpe: (Int) -> Unit,
    onToggleComplete: (Int) -> Unit,
    onRemoveSet: (Int) -> Unit,
    onAddSet: () -> Unit,
) {
    val supersetGroup = exerciseLog.supersetGroup
    val muscleAccent = muscleAccentColor(exerciseLog.primaryMuscles.firstOrNull())
    val borderColor = if (supersetGroup != null) PurpleAccent else muscleAccent.copy(alpha = 0.4f)
    val eqLower = exerciseLog.equipment?.lowercase().orEmpty()
    val showDumbbellToggle = eqLower.contains("dumbbell") ||
        exerciseLog.exerciseName.contains("dumbbell", ignoreCase = true) ||
        exerciseLog.isDumbbellDoubled
    val weightStep = if (weightUnit.equals("lb", ignoreCase = true)) 5.0 else 2.5
    val firstUncompletedIdx = exerciseLog.sets.indexOfFirst { !it.completed }

    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceDark),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.2.dp, borderColor, RoundedCornerShape(16.dp)),
    ) {
        Column {
            // Colourful top muscle accent bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .background(if (supersetGroup != null) PurpleAccent else muscleAccent),
            )

            Column(modifier = Modifier.padding(12.dp)) {
                if (supersetGroup != null) {
                    Text(
                        text = "⚡ SUPERSET $supersetGroup",
                        color = PurpleAccent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Spacer(Modifier.height(2.dp))
                }

                // Tappable Exercise Header + Explicit Form & Swap Buttons!
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onInspectExercise() }
                            .padding(vertical = 2.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = exerciseLog.exerciseName,
                                color = TextPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                        }
                        Spacer(Modifier.height(3.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            val primaryM = exerciseLog.primaryMuscles.firstOrNull()?.replaceFirstChar { it.uppercase() }
                            if (primaryM != null) {
                                Box(
                                    modifier = Modifier
                                        .background(muscleAccent.copy(alpha = 0.18f), RoundedCornerShape(6.dp))
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                ) {
                                    Text(primaryM, color = muscleAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            if (exerciseLog.isDumbbellDoubled) {
                                Box(
                                    modifier = Modifier
                                        .background(GoldPr.copy(alpha = 0.22f), RoundedCornerShape(6.dp))
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                ) {
                                    Text("×2 DB VOL", color = GoldPr, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                                }
                            }
                            Text(
                                text = if (exerciseLog.notes.isNotBlank()) exerciseLog.notes else "Tap for How-To demo & diagram",
                                color = TextMuted,
                                fontSize = 11.sp,
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(SunsetOrange.copy(alpha = 0.22f))
                                .border(1.dp, SunsetOrange, RoundedCornerShape(10.dp))
                                .clickable { onSwapExercise() }
                                .padding(horizontal = 9.dp, vertical = 6.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    Icons.Default.SwapHoriz,
                                    contentDescription = "Swap exercise",
                                    tint = SunsetOrange,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "Swap",
                                    color = SunsetOrange,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                )
                            }
                        }
                        IconButton(onClick = onInspectExercise, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Info, contentDescription = "How to do exercise", tint = CyanAccent, modifier = Modifier.size(19.dp))
                        }
                        IconButton(onClick = onRemoveExercise, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Default.Delete, contentDescription = "Remove exercise", tint = TextMuted, modifier = Modifier.size(17.dp))
                        }
                    }
                }

                // Smart Progressive Overload Recommendation Banner
                val badgeColor = when {
                    recommendation.isDeload -> AmberSecondary
                    recommendation.hasHistory -> EmeraldPr
                    else -> CyanAccent
                }
                if (isCardio) {
                    Text(
                        "Cardio: log how long and how far, then tick it.",
                        color = TextMuted,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(vertical = 7.dp),
                    )
                } else Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 7.dp)
                        .background(badgeColor.copy(alpha = 0.14f), RoundedCornerShape(10.dp))
                        .border(1.dp, badgeColor.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(recommendation.badge.uppercase(), color = badgeColor, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                            if (recommendation.hasHistory) {
                                Text("Last: ${recommendation.lastSetSummary}", color = TextMuted, fontSize = 10.sp)
                            }
                        }
                        Text(
                            text = "Target: ${ProgressiveOverloadEngine.formatWeight(recommendation.recommendedWeight)} $weightUnit × ${recommendation.recommendedReps} reps",
                            color = TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(recommendation.reason, color = TextMuted, fontSize = 10.sp, lineHeight = 14.sp)
                    }
                    TextButton(
                        onClick = onApplyRecommendation,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text("Apply", color = badgeColor, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                    }
                }

                stallAdvice?.let { advice ->
                    StallCard(advice, modifier = Modifier.padding(bottom = 8.dp), onPick = onStallPick)
                }

                // Colourful Quick Action Pills (including Reddit All-Stars: Per-Ex Rest, Isometric Hold, DB ×2)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SmallActionChip("How To", Icons.Default.Info, CyanAccent, onInspectExercise)
                    SmallActionChip("Progress", Icons.Default.Timeline, ElectricBlue, onOpenProgress)
                    SmallActionChip("Swap", Icons.Default.SwapHoriz, SunsetOrange, onSwapExercise)
                    if (!isCardio) SmallActionChip("⏱ ${exerciseLog.restSeconds}s", Icons.Default.Timer, EmeraldPr, onCycleRest)
                    if (!isCardio) SmallActionChip("Hold", Icons.Default.HourglassTop, PurpleAccent, onOpenHoldTimer)
                    if (showDumbbellToggle && !isCardio) {
                        SmallActionChip(
                            label = if (exerciseLog.isDumbbellDoubled) "×2 DB ON" else "×2 DB",
                            icon = Icons.Default.FitnessCenter,
                            tint = if (exerciseLog.isDumbbellDoubled) GoldPr else TextMuted,
                            onClick = onToggleDumbbell,
                        )
                    }
                    if (!isCardio) SmallActionChip("Warm-up", Icons.Default.LocalFireDepartment, AmberSecondary, onAddWarmups)
                    if (!isCardio) SmallActionChip("Plates", Icons.Default.FitnessCenter, ElectricBlue) {
                        val w = exerciseLog.sets.firstOrNull { it.setType != SetType.WARMUP }?.weight
                            ?: recommendation.recommendedWeight
                        onOpenPlateCalc(w)
                    }
                    if (canSupersetWithNext) {
                        SmallActionChip(
                            if (supersetGroup != null) "Unlink SS" else "Superset",
                            Icons.Default.Link,
                            PurpleAccent,
                            onToggleSuperset,
                        )
                    }
                    SmallActionChip("Note", Icons.Default.Add, MagentaAccent, onEditNote)
                }

                // Set Table Header
                if (isCardio) Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("#", color = TextMuted, fontSize = 10.sp, modifier = Modifier.width(34.dp))
                    Text("TIME (MIN)", color = TextMuted, fontSize = 10.sp, modifier = Modifier.weight(1f))
                    Text(
                        "DISTANCE (${TrainingInsights.distanceUnit(weightUnit).uppercase()})",
                        color = TextMuted,
                        fontSize = 10.sp,
                        modifier = Modifier.weight(1f),
                    )
                    Text("✓", color = TextMuted, fontSize = 10.sp, modifier = Modifier.width(42.dp), textAlign = TextAlign.Center)
                } else Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("SET", color = TextMuted, fontSize = 10.sp, modifier = Modifier.width(34.dp))
                    Text("PREV", color = TextMuted, fontSize = 10.sp, modifier = Modifier.width(52.dp))
                    Text(
                        text = if (exerciseLog.isDumbbellDoubled) "${weightUnit.uppercase()} (EA)" else weightUnit.uppercase(),
                        color = if (exerciseLog.isDumbbellDoubled) GoldPr else TextMuted,
                        fontSize = 10.sp,
                        modifier = Modifier.weight(1f),
                    )
                    Text("REPS", color = TextMuted, fontSize = 10.sp, modifier = Modifier.weight(0.85f))
                    Text("RPE", color = TextMuted, fontSize = 10.sp, modifier = Modifier.width(38.dp), textAlign = TextAlign.Center)
                    Text("✓", color = TextMuted, fontSize = 10.sp, modifier = Modifier.width(42.dp), textAlign = TextAlign.Center)
                }
                Spacer(Modifier.height(4.dp))

                exerciseLog.sets.forEachIndexed { sIdx, set ->
                    if (isCardio) {
                        CardioSetRow(
                            set = set,
                            weightUnit = weightUnit,
                            onUpdate = { seconds, meters -> onCardioUpdate(sIdx, seconds, meters) },
                            onToggleComplete = { onToggleComplete(sIdx) },
                        )
                        return@forEachIndexed
                    }
                    // Text is keyed to the set only — keying it to the parsed value reset the field on
                    // every keystroke ("100+25" became "1025"). It re-syncs only when the value was
                    // changed from elsewhere (PREV tap, watch, overload fill).
                    var weightText by remember(set.id) {
                        mutableStateOf(if (set.weight == 0.0) "" else ProgressiveOverloadEngine.formatWeight(set.weight))
                    }
                    var repsText by remember(set.id) {
                        mutableStateOf(if (set.reps == 0) "" else set.reps.toString())
                    }
                    LaunchedEffect(set.weight) {
                        val typed = RedditAllStarAnalytics.evaluateMathExpression(weightText) ?: 0.0
                        if (typed != set.weight) {
                            weightText = if (set.weight == 0.0) "" else ProgressiveOverloadEngine.formatWeight(set.weight)
                        }
                    }
                    LaunchedEffect(set.reps) {
                        if ((repsText.toIntOrNull() ?: 0) != set.reps) {
                            repsText = if (set.reps == 0) "" else set.reps.toString()
                        }
                    }

                    val pw = set.previousWeight
                    val pr = set.previousReps
                    val prevText = if (pw != null && pr != null) {
                        "${ProgressiveOverloadEngine.formatWeight(pw)}×$pr"
                    } else "—"

                    val rowBg = if (set.completed) EmeraldPr.copy(alpha = 0.16f) else Color.Transparent
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(rowBg, RoundedCornerShape(8.dp))
                            .padding(vertical = 3.dp, horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .width(30.dp)
                                .height(34.dp)
                                .background(SurfaceElevated, RoundedCornerShape(8.dp))
                                .clickable { onSetUpdate(sIdx, null, null, set.setType.next()) },
                            contentAlignment = Alignment.Center,
                        ) {
                            val label = if (set.setType == SetType.NORMAL) "${set.setNumber}" else set.setType.shortLabel
                            val color = when (set.setType) {
                                SetType.WARMUP -> AmberSecondary
                                SetType.DROPSET -> CyanAccent
                                SetType.FAILURE -> CoralPrimary
                                SetType.NORMAL -> TextPrimary
                            }
                            Text(label, color = color, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }

                        Text(
                            text = prevText,
                            color = TextMuted,
                            fontSize = 11.sp,
                            modifier = Modifier
                                .width(48.dp)
                                .clickable(enabled = pw != null && pr != null) {
                                    if (pw != null && pr != null) onSetUpdate(sIdx, pw, pr, null)
                                },
                        )

                        OutlinedTextField(
                            value = weightText,
                            onValueChange = { txt ->
                                weightText = txt
                                RedditAllStarAnalytics.evaluateMathExpression(txt)
                                    ?.takeIf { it >= 0.0 }
                                    ?.let { onSetUpdate(sIdx, it, null, null) }
                            },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        )

                        OutlinedTextField(
                            value = repsText,
                            onValueChange = { txt ->
                                repsText = txt
                                txt.trim().toIntOrNull()?.takeIf { it in 0..999 }?.let { onSetUpdate(sIdx, null, it, null) }
                            },
                            modifier = Modifier.weight(0.8f),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        )

                        val rpeVal = set.rpe
                        Box(
                            modifier = Modifier
                                .width(34.dp)
                                .height(34.dp)
                                .background(
                                    if (rpeVal != null) PurpleAccent.copy(alpha = 0.25f) else SurfaceElevated,
                                    RoundedCornerShape(8.dp),
                                )
                                .clickable { onCycleRpe(sIdx) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (rpeVal != null) "@${ProgressiveOverloadEngine.formatWeight(rpeVal)}" else "—",
                                color = if (rpeVal != null) PurpleAccent else TextMuted,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }

                        Box(
                            modifier = Modifier
                                .width(38.dp)
                                .height(36.dp)
                                .background(
                                    if (set.completed) EmeraldPr else SurfaceElevated,
                                    RoundedCornerShape(8.dp),
                                )
                                .clickable { onToggleComplete(sIdx) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Default.Check,
                                contentDescription = "Complete set",
                                tint = if (set.completed) Color.Black else TextMuted,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    // Hevy / Strong 1-Handed Quick −/+ Stepper Bar on the active next working set!
                    if (sIdx == firstUncompletedIdx) {
                        val stepLabel = ProgressiveOverloadEngine.formatWeight(weightStep)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 34.dp, top = 2.dp, bottom = 5.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            QuickStepPill("−$stepLabel $weightUnit", CyanAccent) { onAdjustSet(sIdx, -weightStep, 0) }
                            QuickStepPill("+$stepLabel $weightUnit", CyanAccent) { onAdjustSet(sIdx, weightStep, 0) }
                            Spacer(Modifier.width(4.dp))
                            QuickStepPill("−1 rep", EmeraldPr) { onAdjustSet(sIdx, 0.0, -1) }
                            QuickStepPill("+1 rep", EmeraldPr) { onAdjustSet(sIdx, 0.0, 1) }
                        }
                    }

                    if (set.isPr) {
                        Text(
                            text = "🏆 NEW PERSONAL RECORD!",
                            color = GoldPr,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(start = 38.dp, bottom = 3.dp),
                        )
                    }
                }

                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    TextButton(onClick = onAddSet) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp), tint = CyanAccent)
                        Spacer(Modifier.width(4.dp))
                        Text(if (isCardio) "Add Interval" else "Add Set", color = CyanAccent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                    if (exerciseLog.sets.size > 1) {
                        TextButton(onClick = { onRemoveSet(exerciseLog.sets.lastIndex) }) {
                            Text("Remove Last", color = TextMuted, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

/** "25" or "25.5" minutes, or "25:30". Null when it isn't a time. */
internal fun parseCardioMinutes(text: String): Int? {
    val t = text.trim()
    if (t.isEmpty()) return 0
    if (':' in t) {
        val parts = t.split(':')
        if (parts.size != 2) return null
        val m = parts[0].toIntOrNull() ?: return null
        val s = parts[1].toIntOrNull() ?: return null
        if (m < 0 || s !in 0..59) return null
        return m * 60 + s
    }
    val minutes = t.replace(',', '.').toDoubleOrNull() ?: return null
    if (minutes < 0 || !minutes.isFinite()) return null
    return (minutes * 60).toInt()
}

internal fun cardioMinutesText(seconds: Int): String = when {
    seconds <= 0 -> ""
    seconds % 60 == 0 -> "${seconds / 60}"
    else -> "%d:%02d".format(seconds / 60, seconds % 60)
}

@Composable
private fun CardioSetRow(
    set: LoggedSet,
    weightUnit: String,
    onUpdate: (Int?, Double?) -> Unit,
    onToggleComplete: () -> Unit,
) {
    val perUnit = TrainingInsights.metersPerDistanceUnit(weightUnit)
    var timeText by remember(set.id) { mutableStateOf(cardioMinutesText(set.durationSeconds)) }
    var distanceText by remember(set.id) {
        mutableStateOf(if (set.distanceMeters <= 0.0) "" else ProgressiveOverloadEngine.formatWeight(set.distanceMeters / perUnit))
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(if (set.completed) EmeraldPr.copy(alpha = 0.16f) else Color.Transparent, RoundedCornerShape(8.dp))
                .padding(vertical = 3.dp, horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(
                modifier = Modifier.width(30.dp).height(34.dp).background(SurfaceElevated, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center,
            ) { Text("${set.setNumber}", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp) }

            OutlinedTextField(
                value = timeText,
                onValueChange = { txt ->
                    timeText = txt
                    parseCardioMinutes(txt)?.let { onUpdate(it, null) }
                },
                modifier = Modifier.weight(1f).testTag("cardio_time"),
                singleLine = true,
                placeholder = { Text("25", color = TextMuted) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
            )
            OutlinedTextField(
                value = distanceText,
                onValueChange = { txt ->
                    distanceText = txt
                    val v = if (txt.isBlank()) 0.0 else txt.trim().replace(',', '.').toDoubleOrNull()
                    if (v != null && v >= 0.0 && v.isFinite()) onUpdate(null, v * perUnit)
                },
                modifier = Modifier.weight(1f).testTag("cardio_distance"),
                singleLine = true,
                placeholder = { Text("5", color = TextMuted) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
            Box(
                modifier = Modifier
                    .width(38.dp)
                    .height(36.dp)
                    .background(if (set.completed) EmeraldPr else SurfaceElevated, RoundedCornerShape(8.dp))
                    // Nothing to record until a time or a distance has been entered.
                    .clickable(enabled = set.completed || set.durationSeconds > 0 || set.distanceMeters > 0.0) { onToggleComplete() }
                    .testTag("cardio_done"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Default.Check,
                    contentDescription = "Complete",
                    tint = if (set.completed) Color.Black else TextMuted,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        if (set.durationSeconds > 0 && set.distanceMeters > 0.0) {
            Text(
                TrainingInsights.cardioLabel(set, weightUnit),
                color = CyanAccent,
                fontSize = 11.sp,
                modifier = Modifier.padding(start = 38.dp, bottom = 3.dp),
            )
        }
    }
}

@Composable
private fun QuickStepPill(label: String, tint: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(tint.copy(alpha = 0.14f))
            .border(1.dp, tint.copy(alpha = 0.4f), RoundedCornerShape(7.dp))
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(label, color = tint, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SmallActionChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .background(tint.copy(alpha = 0.16f), RoundedCornerShape(10.dp))
            .border(1.dp, tint.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
            .clickable { onClick() }
            .padding(horizontal = 9.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(13.dp))
        Text(label, color = TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun IsometricHoldTimerDialog(
    exerciseName: String,
    soundEnabled: Boolean,
    vibrationEnabled: Boolean,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var totalSeconds by remember { mutableIntStateOf(60) }
    var remainingSeconds by remember { mutableIntStateOf(60) }
    var isRunning by remember { mutableStateOf(false) }
    var finished by remember { mutableStateOf(false) }

    LaunchedEffect(isRunning) {
        while (isRunning && remainingSeconds > 0) {
            delay(1000)
            remainingSeconds = (remainingSeconds - 1).coerceAtLeast(0)
            if (remainingSeconds == 0) {
                isRunning = false
                finished = true
                if (soundEnabled) {
                    runCatching {
                        val tg = ToneGenerator(AudioManager.STREAM_ALARM, 90)
                        tg.startTone(ToneGenerator.TONE_PROP_BEEP2, 500)
                    }
                }
                if (vibrationEnabled) {
                    runCatching {
                        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                            vm.defaultVibrator
                        } else {
                            @Suppress("DEPRECATION")
                            context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                        }
                        vibrator.vibrate(VibrationEffect.createOneShot(400, VibrationEffect.DEFAULT_AMPLITUDE))
                    }
                }
            }
        }
    }

    val progress = if (totalSeconds > 0) remainingSeconds.toFloat() / totalSeconds.toFloat() else 0f

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                Icons.Default.HourglassTop,
                contentDescription = null,
                tint = if (finished) EmeraldPr else PurpleAccent,
                modifier = Modifier.size(36.dp),
            )
        },
        title = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Isometric Hold Timer", fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
                Text(exerciseName, color = CyanAccent, fontSize = 13.sp, textAlign = TextAlign.Center)
            }
        },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = if (finished) "DONE! 🔥" else formatClock(remainingSeconds),
                    color = when {
                        finished -> EmeraldPr
                        remainingSeconds <= 5 && isRunning -> GoldPr
                        else -> TextPrimary
                    },
                    fontSize = 44.sp,
                    fontWeight = FontWeight.Black,
                )
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                    color = if (finished) EmeraldPr else PurpleAccent,
                    trackColor = SurfaceElevated,
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(30, 45, 60, 90, 120).forEach { sec ->
                        val active = totalSeconds == sec
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) PurpleAccent else SurfaceElevated)
                                .clickable {
                                    isRunning = false
                                    finished = false
                                    totalSeconds = sec
                                    remainingSeconds = sec
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Text(
                                "${sec}s",
                                color = if (active) Color.White else TextMuted,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            isRunning = false
                            finished = false
                            remainingSeconds = totalSeconds
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Reset")
                    }
                    Button(
                        onClick = {
                            if (remainingSeconds == 0) remainingSeconds = totalSeconds
                            finished = false
                            isRunning = !isRunning
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isRunning) AmberSecondary else EmeraldPr,
                        ),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            if (isRunning) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = Color.Black,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(if (isRunning) "Pause" else "Start", color = Color.Black, fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

@Composable
private fun WorkoutSummaryDialog(
    completed: CompletedWorkout,
    weightUnit: String,
    fuelHint: String? = null,
    onOpenFood: () -> Unit = {},
    showOpenFood: Boolean = false,
    openFoodLabel: String = "Log it now",
    onShare: () -> Unit,
    onShareCard: () -> Unit = {},
    onSaveAsRoutine: () -> Unit,
    onDismiss: () -> Unit,
) {
    val cheer = "Session saved to your training log."
    val estCalories = ((completed.durationSeconds / 60.0) * 6.5).toInt().coerceAtLeast(15)
    var savedRoutine by remember(completed.id) { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.EmojiEvents, contentDescription = null, tint = GoldPr, modifier = Modifier.size(44.dp)) },
        title = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Workout Complete!", fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
                Text(completed.name, color = CyanAccent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(cheer, color = TextPrimary, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    SummaryMetric("Time", formatClock(completed.durationSeconds), CyanAccent)
                    SummaryMetric("Volume", "${completed.totalVolume.toInt()} $weightUnit", EmeraldPr)
                    SummaryMetric("Sets", "${completed.completedSets}", PurpleAccent)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    SummaryMetric("PRs", "${completed.prCount}", GoldPr)
                    SummaryMetric("Est. Burn", "~$estCalories kcal", SunsetOrange)
                    completed.avgHeartRate?.let { SummaryMetric("Avg HR", "$it bpm", CoralPrimary) }
                }
                if (fuelHint != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(EmeraldPr.copy(alpha = 0.12f), RoundedCornerShape(10.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(fuelHint, color = TextPrimary, fontSize = 12.sp, lineHeight = 16.sp)
                        if (showOpenFood) {
                            TextButton(onClick = onOpenFood, contentPadding = PaddingValues(0.dp)) {
                                Text(openFoodLabel, color = EmeraldPr, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                OutlinedButton(
                    onClick = {
                        if (!savedRoutine) {
                            onSaveAsRoutine()
                            savedRoutine = true
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text(
                        text = if (savedRoutine) "✅ Saved to Active Plan Routines!" else "📌 Save Workout as Plan Routine",
                        color = if (savedRoutine) EmeraldPr else CyanAccent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPr),
            ) { Text("Awesome!", color = Color.Black, fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            OutlinedButton(onClick = onShareCard) { Text("Share card") }
            OutlinedButton(onClick = onShare) {
                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Share Recap")
            }
        },
    )
}

@Composable
private fun SummaryMetric(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = color, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
        Text(label, color = TextMuted, fontSize = 11.sp)
    }
}

fun formatClock(totalSeconds: Int): String {
    val hrs = totalSeconds / 3600
    val mins = (totalSeconds % 3600) / 60
    val secs = totalSeconds % 60
    return if (hrs > 0) "%d:%02d:%02d".format(hrs, mins, secs) else "%d:%02d".format(mins, secs)
}
