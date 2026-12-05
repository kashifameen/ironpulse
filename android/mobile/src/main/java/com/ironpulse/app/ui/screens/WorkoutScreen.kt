package com.ironpulse.app.ui.screens

import android.content.Intent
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LocalFireDepartment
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
import com.ironpulse.app.data.MotivationLibrary
import com.ironpulse.app.data.ProgressiveOverloadEngine
import com.ironpulse.app.ui.components.PlateCalculatorDialog
import com.ironpulse.app.ui.components.SwapExerciseDialog
import com.ironpulse.app.ui.theme.AmberSecondary
import com.ironpulse.app.ui.theme.BgDark
import com.ironpulse.app.ui.theme.CoralPrimary
import com.ironpulse.app.ui.theme.CyanAccent
import com.ironpulse.app.ui.theme.ElectricBlue
import com.ironpulse.app.ui.theme.EmeraldPr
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

private sealed class WorkoutInspectMode {
    abstract val exercise: Exercise
    data class ActiveItem(override val exercise: Exercise, val workoutIndex: Int) : WorkoutInspectMode()
    data class SwapCandidate(override val exercise: Exercise, val targetWorkoutIndex: Int) : WorkoutInspectMode()
}

@Composable
fun WorkoutScreen(vm: IronPulseViewModel) {
    val context = LocalContext.current
    val workout by vm.workout.collectAsState()
    val settings by vm.settings.collectAsState()
    val history by vm.history.collectAsState()
    val allExercises by vm.allExercises.collectAsState()
    val summary by vm.lastFinishedSummary.collectAsState()
    val activePlan by vm.activePlan.collectAsState()

    var showAddExercise by remember { mutableStateOf(false) }
    var showRestPicker by remember { mutableStateOf(false) }
    var showDiscardConfirm by remember { mutableStateOf(false) }
    var plateCalcWeight by remember { mutableStateOf<Double?>(null) }
    var swapIndex by remember { mutableStateOf<Int?>(null) }
    var inspectMode by remember { mutableStateOf<WorkoutInspectMode?>(null) }
    var editNoteIndex by remember { mutableStateOf<Int?>(null) }
    var quoteOffset by remember { mutableIntStateOf(0) }

    val (quote, quoteAuthor) = remember(quoteOffset) { MotivationLibrary.quoteForToday(quoteOffset + 7) }

    summary?.let { doneWk ->
        WorkoutSummaryDialog(
            completed = doneWk,
            weightUnit = settings.weightUnit,
            onShare = {
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "IronPulse: ${doneWk.name}")
                    putExtra(Intent.EXTRA_TEXT, vm.buildWorkoutShareText(doneWk))
                }
                context.startActivity(Intent.createChooser(share, "Share Workout Recap"))
            },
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

            // Vibrant Pre-Workout Quote Banner
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(QuotePurpleGradient)
                    .border(1.dp, MagentaAccent.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                    .clickable { quoteOffset++ }
                    .padding(18.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("⚡ PRE-WORKOUT FUEL", color = GoldPr, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                        Icon(Icons.Default.Refresh, contentDescription = "Next quote", tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(16.dp))
                    }
                    Text(
                        text = "\"$quote\"",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontStyle = FontStyle.Italic,
                        lineHeight = 22.sp,
                    )
                    Text("— $quoteAuthor", color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp, fontWeight = FontWeight.Medium)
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

            OutlinedButton(
                onClick = { plateCalcWeight = if (settings.weightUnit == "lb") 135.0 else 60.0 },
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(12.dp),
            ) {
                Icon(Icons.Default.FitnessCenter, contentDescription = null, tint = CyanAccent)
                Spacer(Modifier.width(8.dp))
                Text("Open Barbell Plate Calculator")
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
                            Text(
                                workout.workoutName,
                                color = Color.White,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.ExtraBold,
                            )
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
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            IconButton(onClick = {
                                plateCalcWeight = if (settings.weightUnit == "lb") 135.0 else 60.0
                            }) {
                                Icon(Icons.Default.FitnessCenter, contentDescription = "Plate calculator", tint = Color.White)
                            }
                            Button(
                                onClick = { vm.finishAndSaveWorkout() },
                                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPr),
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Text("Finish", color = Color.Black, fontWeight = FontWeight.ExtraBold)
                            }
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
                    // Mid-workout motivation quote banner (tap to shuffle!)
                    item(key = "mid_workout_quote") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(QuotePurpleGradient)
                                .border(1.dp, PurpleAccent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                .clickable { quoteOffset++ }
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "\"$quote\"",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontStyle = FontStyle.Italic,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    text = "— $quoteAuthor (tap for more fuel)",
                                    color = Color.White.copy(alpha = 0.7f),
                                    fontSize = 10.sp,
                                )
                            }
                            Icon(Icons.Default.Refresh, contentDescription = "Next quote", tint = GoldPr, modifier = Modifier.size(16.dp))
                        }
                    }

                    itemsIndexed(
                        items = workout.exercises,
                        key = { idx, ex -> "${idx}_${ex.exerciseId}_${ex.sets.firstOrNull()?.id ?: "empty"}" },
                    ) { eIdx, exLog ->
                        val rec = remember(exLog.exerciseId, exLog.targetReps, history, settings.weightUnit) {
                            vm.recommendationFor(exLog.exerciseId, exLog.targetReps)
                        }
                        ExerciseLogCard(
                            exerciseLog = exLog,
                            recommendation = rec,
                            weightUnit = settings.weightUnit,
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
                            onEditNote = { editNoteIndex = eIdx },
                            onRemoveExercise = { vm.removeExerciseFromWorkout(eIdx) },
                            onSetUpdate = { sIdx, w, r, type -> vm.updateSet(eIdx, sIdx, w, r, type) },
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
                val hype = remember(workout.restTotalSeconds, workout.completedSetsCount) {
                    MotivationLibrary.restHypeFor(workout.completedSetsCount)
                }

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
            defaultBarWeight = settings.barWeightKg,
            onDismiss = { plateCalcWeight = null },
        )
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
                onInspect = { alt -> inspectMode = WorkoutInspectMode.SwapCandidate(alt, idx) },
                onSelectSwap = { replacement ->
                    vm.swapExerciseInWorkout(idx, replacement)
                    swapIndex = null
                },
                onDismiss = { swapIndex = null },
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
                        vm.swapExerciseInWorkout(mode.targetWorkoutIndex, mode.exercise)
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
}

@Composable
private fun ExerciseLogCard(
    exerciseLog: ActiveExerciseLog,
    recommendation: OverloadRecommendation,
    weightUnit: String,
    canSupersetWithNext: Boolean,
    onInspectExercise: () -> Unit,
    onApplyRecommendation: () -> Unit,
    onAddWarmups: () -> Unit,
    onOpenPlateCalc: (Double) -> Unit,
    onSwapExercise: () -> Unit,
    onToggleSuperset: () -> Unit,
    onEditNote: () -> Unit,
    onRemoveExercise: () -> Unit,
    onSetUpdate: (Int, Double?, Int?, SetType?) -> Unit,
    onCycleRpe: (Int) -> Unit,
    onToggleComplete: (Int) -> Unit,
    onRemoveSet: (Int) -> Unit,
    onAddSet: () -> Unit,
) {
    val supersetGroup = exerciseLog.supersetGroup
    val muscleAccent = muscleAccentColor(exerciseLog.primaryMuscles.firstOrNull())
    val borderColor = if (supersetGroup != null) PurpleAccent else muscleAccent.copy(alpha = 0.4f)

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
                            Text(
                                text = if (exerciseLog.notes.isNotBlank()) exerciseLog.notes else "Tap for How-To demo & diagram",
                                color = TextMuted,
                                fontSize = 11.sp,
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        IconButton(onClick = onInspectExercise, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Default.Info, contentDescription = "How to do exercise", tint = CyanAccent, modifier = Modifier.size(20.dp))
                        }
                        IconButton(onClick = onSwapExercise, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Default.SwapHoriz, contentDescription = "Swap exercise", tint = SunsetOrange, modifier = Modifier.size(21.dp))
                        }
                        IconButton(onClick = onRemoveExercise, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Delete, contentDescription = "Remove exercise", tint = TextMuted, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                // Smart Progressive Overload Recommendation Banner
                val badgeColor = when {
                    recommendation.isDeload -> AmberSecondary
                    recommendation.hasHistory -> EmeraldPr
                    else -> CyanAccent
                }
                Row(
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

                // Colourful Quick Action Pills
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SmallActionChip("How To", Icons.Default.Info, CyanAccent, onInspectExercise)
                    SmallActionChip("Swap", Icons.Default.SwapHoriz, SunsetOrange, onSwapExercise)
                    SmallActionChip("Warm-up", Icons.Default.LocalFireDepartment, AmberSecondary, onAddWarmups)
                    SmallActionChip("Plates", Icons.Default.FitnessCenter, ElectricBlue) {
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
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("SET", color = TextMuted, fontSize = 10.sp, modifier = Modifier.width(34.dp))
                    Text("PREV", color = TextMuted, fontSize = 10.sp, modifier = Modifier.width(52.dp))
                    Text(weightUnit.uppercase(), color = TextMuted, fontSize = 10.sp, modifier = Modifier.weight(1f))
                    Text("REPS", color = TextMuted, fontSize = 10.sp, modifier = Modifier.weight(0.85f))
                    Text("RPE", color = TextMuted, fontSize = 10.sp, modifier = Modifier.width(38.dp), textAlign = TextAlign.Center)
                    Text("✓", color = TextMuted, fontSize = 10.sp, modifier = Modifier.width(42.dp), textAlign = TextAlign.Center)
                }
                Spacer(Modifier.height(4.dp))

                exerciseLog.sets.forEachIndexed { sIdx, set ->
                    var weightText by remember(set.id, set.weight) {
                        mutableStateOf(if (set.weight == 0.0) "" else ProgressiveOverloadEngine.formatWeight(set.weight))
                    }
                    var repsText by remember(set.id, set.reps) {
                        mutableStateOf(if (set.reps == 0) "" else set.reps.toString())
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
                                txt.toDoubleOrNull()?.let { onSetUpdate(sIdx, it, null, null) }
                            },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        )

                        OutlinedTextField(
                            value = repsText,
                            onValueChange = { txt ->
                                repsText = txt
                                txt.toIntOrNull()?.let { onSetUpdate(sIdx, null, it, null) }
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
                        Text("Add Set", color = CyanAccent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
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
private fun WorkoutSummaryDialog(
    completed: CompletedWorkout,
    weightUnit: String,
    onShare: () -> Unit,
    onDismiss: () -> Unit,
) {
    val cheer = remember(completed.id) { MotivationLibrary.randomFinishCheer() }
    val estCalories = ((completed.durationSeconds / 60.0) * 6.5).toInt().coerceAtLeast(15)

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
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPr),
            ) { Text("Awesome!", color = Color.Black, fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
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
