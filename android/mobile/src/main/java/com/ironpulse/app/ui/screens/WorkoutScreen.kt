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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LocalFireDepartment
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
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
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
import com.ironpulse.shared.ActiveExerciseLog
import com.ironpulse.shared.CompletedWorkout
import com.ironpulse.shared.Exercise
import com.ironpulse.shared.OverloadRecommendation
import com.ironpulse.shared.SetType

@Composable
fun WorkoutScreen(vm: IronPulseViewModel) {
    val context = LocalContext.current
    val workout by vm.workout.collectAsState()
    val settings by vm.settings.collectAsState()
    val history by vm.history.collectAsState()
    val summary by vm.lastFinishedSummary.collectAsState()

    var showAddExercise by remember { mutableStateOf(false) }
    var showRestPicker by remember { mutableStateOf(false) }
    var showDiscardConfirm by remember { mutableStateOf(false) }
    var plateCalcWeight by remember { mutableStateOf<Double?>(null) }
    var swapIndex by remember { mutableStateOf<Int?>(null) }
    var inspectExercise by remember { mutableStateOf<Exercise?>(null) }
    var editNoteIndex by remember { mutableStateOf<Int?>(null) }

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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(BgDark)
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(Icons.Default.FitnessCenter, contentDescription = null, tint = ElectricBlue, modifier = Modifier.size(56.dp))
            Spacer(Modifier.height(14.dp))
            Text("Ready to Train?", color = TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text(
                "Launch today's scheduled split from the Today or Plans tab with automatic weight & rep recommendations, or start a freestyle session below.",
                color = TextMuted,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(22.dp))
            Button(
                onClick = { vm.startEmptyWorkout() },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(12.dp),
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Start Freestyle Workout", fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = { plateCalcWeight = if (settings.weightUnit == "lb") 135.0 else 60.0 },
                modifier = Modifier.fillMaxWidth().height(46.dp),
                shape = RoundedCornerShape(12.dp),
            ) {
                Text("Open Barbell Plate Calculator")
            }
        }
    } else {
        Box(modifier = Modifier.fillMaxSize().background(BgDark)) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Top Workout Header Bar
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(SurfaceDark)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                workout.workoutName,
                                color = TextPrimary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(formatClock(workout.elapsedSeconds), color = ElectricBlue, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                Text("${workout.totalVolume.toInt()} ${settings.weightUnit}", color = TextMuted, fontSize = 12.sp)
                                Text("${workout.completedSetsCount} sets", color = TextMuted, fontSize = 12.sp)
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
                                Icon(Icons.Default.FitnessCenter, contentDescription = "Plate calculator", tint = CyanAccent)
                            }
                            Button(
                                onClick = { vm.finishAndSaveWorkout() },
                                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPr),
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Text("Finish", color = Color.Black, fontWeight = FontWeight.Bold)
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
                        top = 12.dp,
                        bottom = if (workout.restRemainingSeconds > 0) 150.dp else 96.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    itemsIndexed(workout.exercises) { eIdx, exLog ->
                        val rec = remember(exLog.exerciseId, exLog.targetReps, history, settings.weightUnit) {
                            vm.recommendationFor(exLog.exerciseId, exLog.targetReps)
                        }
                        ExerciseLogCard(
                            exerciseLog = exLog,
                            recommendation = rec,
                            weightUnit = settings.weightUnit,
                            canSupersetWithNext = eIdx < workout.exercises.lastIndex,
                            onInspectExercise = {
                                inspectExercise = vm.exerciseByIdMap()[exLog.exerciseId]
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

                    item {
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
                                Text("Add Exercise")
                            }
                            OutlinedButton(
                                onClick = { showRestPicker = true },
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Icon(Icons.Default.Timer, contentDescription = null)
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

            // Docked Live Rest Timer Banner
            if (workout.restRemainingSeconds > 0) {
                val progress = if (workout.restTotalSeconds > 0) {
                    workout.restRemainingSeconds.toFloat() / workout.restTotalSeconds.toFloat()
                } else 0f

                Card(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(12.dp)
                        .border(1.dp, ElectricBlue.copy(alpha = 0.6f), RoundedCornerShape(16.dp)),
                    colors = CardDefaults.cardColors(containerColor = SurfaceElevated),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text("REST TIMER • SYNCED TO WATCH", color = CyanAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    text = formatClock(workout.restRemainingSeconds),
                                    color = TextPrimary,
                                    fontSize = 26.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(onClick = { vm.adjustRestTimer(-15) }) { Text("-15s") }
                                OutlinedButton(onClick = { vm.adjustRestTimer(15) }) { Text("+15s") }
                                Button(onClick = { vm.skipRestTimer() }) { Text("Skip") }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth().height(6.dp),
                            color = ElectricBlue,
                            trackColor = BgDark,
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

    // Smart Mid-Workout Swap Dialog
    var browseAllSwapIdx by remember { mutableStateOf<Int?>(null) }
    swapIndex?.let { idx ->
        val cur = workout.exercises.getOrNull(idx)
        if (cur != null) {
            val alternatives = remember(cur.exerciseId) { vm.alternativesFor(cur.exerciseId) }
            AlertDialog(
                onDismissRequest = { swapIndex = null },
                title = { Text("Swap ${cur.exerciseName}", fontSize = 17.sp, fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Same-muscle alternatives (tap to swap, ⓘ for form):", color = TextMuted, fontSize = 12.sp)
                        LazyColumn(
                            modifier = Modifier.height(300.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            itemsIndexed(alternatives) { _, alt ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(SurfaceElevated, RoundedCornerShape(10.dp))
                                        .clickable {
                                            vm.swapExerciseInWorkout(idx, alt)
                                            swapIndex = null
                                        }
                                        .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(alt.name, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                        Text(
                                            "${alt.equipment ?: "Bodyweight"} • ${alt.primaryMuscles.joinToString(", ")}",
                                            color = TextMuted,
                                            fontSize = 11.sp,
                                        )
                                    }
                                    IconButton(
                                        onClick = { inspectExercise = alt },
                                        modifier = Modifier.size(32.dp),
                                    ) {
                                        Icon(Icons.Default.Info, contentDescription = "How to do", tint = ElectricBlue, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                browseAllSwapIdx = idx
                                swapIndex = null
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Browse All Exercises")
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { swapIndex = null }) { Text("Cancel") }
                },
            )
        }
    }

    browseAllSwapIdx?.let { idx ->
        Dialog(
            onDismissRequest = { browseAllSwapIdx = null },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            ExercisesScreen(
                vm = vm,
                onAddToWorkout = { ex ->
                    vm.swapExerciseInWorkout(idx, ex)
                    browseAllSwapIdx = null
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

    // Mid-workout Form Preview Dialog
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
    val borderMod = if (supersetGroup != null) {
        Modifier.border(1.5.dp, PurpleAccent, RoundedCornerShape(14.dp))
    } else Modifier

    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceDark),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().then(borderMod),
    ) {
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

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f).clickable { onInspectExercise() }) {
                    Text(exerciseLog.exerciseName, color = ElectricBlue, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text(
                        text = if (exerciseLog.notes.isNotBlank()) exerciseLog.notes else "Tap title for demo & muscle guide • Target ${exerciseLog.targetReps} reps",
                        color = TextMuted,
                        fontSize = 11.sp,
                    )
                }
                IconButton(onClick = onRemoveExercise) {
                    Icon(Icons.Default.Delete, contentDescription = "Remove exercise", tint = TextMuted, modifier = Modifier.size(18.dp))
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
                    .padding(vertical = 6.dp)
                    .background(badgeColor.copy(alpha = 0.12f), RoundedCornerShape(10.dp))
                    .border(1.dp, badgeColor.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(recommendation.badge.uppercase(), color = badgeColor, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                        if (recommendation.hasHistory) {
                            Text(
                                "Last: ${recommendation.lastSetSummary}",
                                color = TextMuted,
                                fontSize = 10.sp,
                            )
                        }
                    }
                    Text(
                        text = "Coach Target: ${ProgressiveOverloadEngine.formatWeight(recommendation.recommendedWeight)} $weightUnit × ${recommendation.recommendedReps} reps",
                        color = TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(recommendation.reason, color = TextMuted, fontSize = 10.sp, lineHeight = 14.sp)
                }
                TextButton(
                    onClick = onApplyRecommendation,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text("Apply", color = badgeColor, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }

            // Quick Action Chips (Warm-up, Plates, Swap, Superset, Note)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SmallActionChip("Warm-up", Icons.Default.LocalFireDepartment, AmberSecondary, onAddWarmups)
                SmallActionChip("Plates", Icons.Default.FitnessCenter, CyanAccent) {
                    val w = exerciseLog.sets.firstOrNull { it.setType != SetType.WARMUP }?.weight
                        ?: recommendation.recommendedWeight
                    onOpenPlateCalc(w)
                }
                SmallActionChip("Swap", Icons.Default.SwapHoriz, ElectricBlue, onSwapExercise)
                if (canSupersetWithNext) {
                    SmallActionChip(
                        if (supersetGroup != null) "Unlink SS" else "Superset",
                        Icons.Default.Link,
                        PurpleAccent,
                        onToggleSuperset,
                    )
                }
                SmallActionChip("Note", Icons.Default.Add, TextMuted, onEditNote)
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

                val rowBg = if (set.completed) EmeraldPr.copy(alpha = 0.14f) else Color.Transparent
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(rowBg, RoundedCornerShape(8.dp))
                        .padding(vertical = 3.dp, horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    // Set type pill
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
                            SetType.DROPSET -> ElectricBlue
                            SetType.FAILURE -> CoralPrimary
                            SetType.NORMAL -> TextPrimary
                        }
                        Text(label, color = color, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }

                    // Previous performance column (tap to copy previous values!)
                    Text(
                        text = prevText,
                        color = TextMuted,
                        fontSize = 11.sp,
                        modifier = Modifier
                            .width(48.dp)
                            .clickable(enabled = pw != null && pr != null) {
                                if (pw != null && pr != null) {
                                    onSetUpdate(sIdx, pw, pr, null)
                                }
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

                    // RPE Cycle Chip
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

                    // Complete checkbox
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
                        text = "★ NEW PERSONAL RECORD!",
                        color = AmberSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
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
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add Set", fontSize = 13.sp)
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

@Composable
private fun SmallActionChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .background(SurfaceElevated, RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(13.dp))
        Text(label, color = TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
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
        icon = { Icon(Icons.Default.EmojiEvents, contentDescription = null, tint = AmberSecondary, modifier = Modifier.size(40.dp)) },
        title = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Workout Complete!", fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
                Text(completed.name, color = ElectricBlue, fontSize = 14.sp)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(cheer, color = TextPrimary, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    SummaryMetric("Time", formatClock(completed.durationSeconds), ElectricBlue)
                    SummaryMetric("Volume", "${completed.totalVolume.toInt()} $weightUnit", EmeraldPr)
                    SummaryMetric("Sets", "${completed.completedSets}", CyanAccent)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    SummaryMetric("PRs", "${completed.prCount}", AmberSecondary)
                    SummaryMetric("Est. Burn", "~$estCalories kcal", CoralPrimary)
                    completed.avgHeartRate?.let { SummaryMetric("Avg HR", "$it bpm", CoralPrimary) }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text("Awesome!") }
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
