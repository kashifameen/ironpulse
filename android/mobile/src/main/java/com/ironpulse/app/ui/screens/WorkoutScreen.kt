package com.ironpulse.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ironpulse.app.IronPulseViewModel
import com.ironpulse.app.ui.theme.AmberSecondary
import com.ironpulse.app.ui.theme.BgDark
import com.ironpulse.app.ui.theme.CoralPrimary
import com.ironpulse.app.ui.theme.ElectricBlue
import com.ironpulse.app.ui.theme.EmeraldPr
import com.ironpulse.app.ui.theme.SurfaceDark
import com.ironpulse.app.ui.theme.SurfaceElevated
import com.ironpulse.app.ui.theme.TextMuted
import com.ironpulse.app.ui.theme.TextPrimary
import com.ironpulse.shared.ActiveExerciseLog
import com.ironpulse.shared.SetType

@Composable
fun WorkoutScreen(vm: IronPulseViewModel) {
    val workout by vm.workout.collectAsState()
    val settings by vm.settings.collectAsState()
    var showAddExercise by remember { mutableStateOf(false) }
    var showRestPicker by remember { mutableStateOf(false) }
    var showDiscardConfirm by remember { mutableStateOf(false) }

    if (!workout.isActive) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(BgDark)
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Ready to Train?", color = TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text(
                "Start a quick empty workout or launch today's split from the Plan tab.",
                color = TextMuted,
                fontSize = 14.sp,
            )
            Spacer(Modifier.height(20.dp))
            Button(
                onClick = { vm.startEmptyWorkout() },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(12.dp),
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Start Empty Workout", fontWeight = FontWeight.Bold)
            }
        }
        return
    }

    Box(modifier = Modifier.fillMaxSize().background(BgDark)) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Workout Header Bar
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SurfaceDark)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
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
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(formatClock(workout.elapsedSeconds), color = ElectricBlue, fontWeight = FontWeight.SemiBold)
                            Text("${workout.totalVolume.toInt()} ${settings.weightUnit}", color = TextMuted, fontSize = 13.sp)
                            Text("${workout.completedSetsCount} sets", color = TextMuted, fontSize = 13.sp)
                            workout.liveHeartRate?.let { hr ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Favorite, contentDescription = null, tint = CoralPrimary)
                                    Text(" $hr bpm", color = CoralPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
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

            // Exercise Cards List
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(
                    start = 14.dp,
                    end = 14.dp,
                    top = 12.dp,
                    bottom = if (workout.restRemainingSeconds > 0) 140.dp else 90.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                itemsIndexed(workout.exercises) { eIdx, exLog ->
                    ExerciseLogCard(
                        exerciseLog = exLog,
                        weightUnit = settings.weightUnit,
                        onSetUpdate = { sIdx, w, r, type -> vm.updateSet(eIdx, sIdx, w, r, type) },
                        onToggleComplete = { sIdx -> vm.toggleSetCompleted(eIdx, sIdx) },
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
                    Spacer(Modifier.height(8.dp))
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
                    .padding(12.dp),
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
                            Text("REST TIMER", color = TextMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Text(
                                text = formatClock(workout.restRemainingSeconds),
                                color = ElectricBlue,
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
                    )
                }
            }
        }
    }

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

    if (showRestPicker) {
        AlertDialog(
            onDismissRequest = { showRestPicker = false },
            title = { Text("Start Rest Timer") },
            text = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(60, 90, 120, 180).forEach { sec ->
                        Button(onClick = {
                            vm.startRestTimer(sec)
                            showRestPicker = false
                        }) {
                            Text("${sec}s")
                        }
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
    weightUnit: String,
    onSetUpdate: (Int, Double?, Int?, SetType?) -> Unit,
    onToggleComplete: (Int) -> Unit,
    onAddSet: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceDark),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(exerciseLog.exerciseName, color = ElectricBlue, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            if (exerciseLog.notes.isNotBlank()) {
                Text(exerciseLog.notes, color = TextMuted, fontSize = 12.sp)
            }
            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("SET", color = TextMuted, fontSize = 11.sp, modifier = Modifier.width(44.dp))
                Text(weightUnit.uppercase(), color = TextMuted, fontSize = 11.sp, modifier = Modifier.weight(1f))
                Text("REPS", color = TextMuted, fontSize = 11.sp, modifier = Modifier.weight(1f))
                Text("DONE", color = TextMuted, fontSize = 11.sp, modifier = Modifier.width(48.dp))
            }
            Spacer(Modifier.height(4.dp))

            exerciseLog.sets.forEachIndexed { sIdx, set ->
                var weightText by remember(set.id, set.weight) {
                    mutableStateOf(if (set.weight == 0.0) "" else set.weight.toString().removeSuffix(".0"))
                }
                var repsText by remember(set.id, set.reps) {
                    mutableStateOf(if (set.reps == 0) "" else set.reps.toString())
                }

                val rowBg = if (set.completed) EmeraldPr.copy(alpha = 0.14f) else Color.Transparent
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(rowBg, RoundedCornerShape(8.dp))
                        .padding(vertical = 4.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Set number / type pill (tap to cycle Normal/Warmup/Dropset/Failure)
                    Box(
                        modifier = Modifier
                            .width(38.dp)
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
                        Text(label, color = color, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }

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
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )

                    Box(
                        modifier = Modifier
                            .width(44.dp)
                            .height(38.dp)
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
                        )
                    }
                }
                if (set.isPr) {
                    Text(
                        text = "★ NEW PERSONAL RECORD!",
                        color = AmberSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 46.dp, bottom = 4.dp),
                    )
                }
            }

            Spacer(Modifier.height(6.dp))
            TextButton(onClick = onAddSet, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Add, contentDescription = null)
                Text("Add Set")
            }
        }
    }
}

fun formatClock(totalSeconds: Int): String {
    val hrs = totalSeconds / 3600
    val mins = (totalSeconds % 3600) / 60
    val secs = totalSeconds % 60
    return if (hrs > 0) "%d:%02d:%02d".format(hrs, mins, secs) else "%d:%02d".format(mins, secs)
}
