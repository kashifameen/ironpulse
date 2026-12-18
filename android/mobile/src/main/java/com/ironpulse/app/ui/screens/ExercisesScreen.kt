package com.ironpulse.app.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ironpulse.app.IronPulseViewModel
import com.ironpulse.app.data.ProgressiveOverloadEngine
import com.ironpulse.app.ui.components.ExerciseMediaPlayer
import com.ironpulse.app.ui.components.MuscleDiagram
import com.ironpulse.app.ui.theme.AmberSecondary
import com.ironpulse.app.ui.theme.BgDark
import com.ironpulse.app.ui.theme.ElectricBlue
import com.ironpulse.app.ui.theme.EmeraldPr
import com.ironpulse.app.ui.theme.SurfaceDark
import com.ironpulse.app.ui.theme.SurfaceElevated
import com.ironpulse.app.ui.theme.TextMuted
import com.ironpulse.app.ui.theme.TextPrimary
import com.ironpulse.shared.Exercise
import com.ironpulse.shared.OverloadRecommendation

@Composable
fun ExercisesScreen(
    vm: IronPulseViewModel,
    onAddToWorkout: ((Exercise) -> Unit)? = null,
) {
    val settings by vm.settings.collectAsState()
    val workout by vm.workout.collectAsState()
    val allExercises by vm.allExercises.collectAsState()

    var query by remember { mutableStateOf("") }
    var selectedMuscle by remember { mutableStateOf<String?>(null) }
    var selectedEquipment by remember { mutableStateOf<String?>(null) }
    var onlyFavorites by remember { mutableStateOf(false) }
    var detailExercise by remember { mutableStateOf<Exercise?>(null) }
    var progressExercise by remember { mutableStateOf<Exercise?>(null) }
    var showCreateCustom by remember { mutableStateOf(false) }

    val muscleGroups = remember(allExercises) { vm.muscleGroups() }
    val equipmentList = remember(allExercises) { vm.equipmentList() }

    val results = remember(query, selectedMuscle, selectedEquipment, onlyFavorites, allExercises, settings.favoriteExerciseIds) {
        vm.searchExercises(query, selectedMuscle, selectedEquipment, null, onlyFavorites)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgDark)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Exercises (${results.size})",
                color = TextPrimary,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
            )
            OutlinedButton(onClick = { showCreateCustom = true }) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("Custom", fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(10.dp))

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Search 876+ exercises, muscles, equipment...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) {
                        Icon(Icons.Default.Close, contentDescription = "Clear")
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
        )

        Spacer(Modifier.height(8.dp))

        // Favorites + Muscle group filter row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = onlyFavorites,
                onClick = { onlyFavorites = !onlyFavorites },
                label = { Text("★ Favorites") },
            )
            FilterChip(
                selected = selectedMuscle == null,
                onClick = { selectedMuscle = null },
                label = { Text("All Muscles") },
            )
            muscleGroups.forEach { muscle ->
                FilterChip(
                    selected = selectedMuscle == muscle,
                    onClick = { selectedMuscle = if (selectedMuscle == muscle) null else muscle },
                    label = { Text(muscle.replaceFirstChar { it.uppercase() }) },
                )
            }
        }

        // Equipment filter row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = selectedEquipment == null,
                onClick = { selectedEquipment = null },
                label = { Text("All Equipment") },
            )
            equipmentList.forEach { eq ->
                FilterChip(
                    selected = selectedEquipment == eq,
                    onClick = { selectedEquipment = if (selectedEquipment == eq) null else eq },
                    label = { Text(eq.replaceFirstChar { it.uppercase() }) },
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 80.dp),
        ) {
            items(results.take(200), key = { it.id }) { ex ->
                val isFav = ex.id in settings.favoriteExerciseIds
                val accent = com.ironpulse.app.ui.theme.muscleAccentColor(ex.primaryMuscles.firstOrNull())
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { detailExercise = ex },
                    colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = ex.name + if (ex.isCustom) " (Custom)" else "",
                                color = TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(Modifier.height(4.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                val firstMuscle = ex.primaryMuscles.firstOrNull()?.replaceFirstChar { it.uppercase() } ?: "General"
                                Box(
                                    modifier = Modifier
                                        .background(accent.copy(alpha = 0.2f), RoundedCornerShape(6.dp))
                                        .padding(horizontal = 7.dp, vertical = 2.dp),
                                ) {
                                    Text(firstMuscle, color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                                val eqLabel = ex.equipment?.replaceFirstChar { it.uppercase() } ?: "Bodyweight"
                                Text(
                                    text = "$eqLabel • ${ex.category.replaceFirstChar { it.uppercase() }}",
                                    color = TextMuted,
                                    fontSize = 11.sp,
                                )
                            }
                        }
                        IconButton(onClick = { vm.toggleFavoriteExercise(ex.id) }) {
                            Icon(
                                imageVector = if (isFav) Icons.Default.Star else Icons.Outlined.StarOutline,
                                contentDescription = "Favorite",
                                tint = if (isFav) AmberSecondary else TextMuted,
                            )
                        }
                    }
                }
            }
        }
    }

    detailExercise?.let { ex ->
        ExerciseDetailDialog(
            exercise = ex,
            recommendation = vm.recommendationFor(ex.id),
            weightUnit = settings.weightUnit,
            serverUrl = settings.serverUrl,
            isFavorite = ex.id in settings.favoriteExerciseIds,
            onToggleFavorite = { vm.toggleFavoriteExercise(ex.id) },
            canAddToActiveWorkout = workout.isActive || onAddToWorkout != null,
            onAddToWorkout = {
                if (onAddToWorkout != null) onAddToWorkout(ex)
                else vm.addExerciseToActiveWorkout(ex)
                detailExercise = null
            },
            onDismiss = { detailExercise = null },
            onOpenProgress = { progressExercise = ex },
        )
    }

    progressExercise?.let { ex ->
        ExerciseProgressDialog(vm = vm, exerciseId = ex.id, exerciseName = ex.name, onDismiss = { progressExercise = null })
    }

    if (showCreateCustom) {
        CreateCustomExerciseDialog(
            muscleGroups = muscleGroups.ifEmpty { listOf("chest", "lats", "shoulders", "biceps", "triceps", "quadriceps", "hamstrings", "abdominals") },
            onCreate = { name, muscle, eq, instr ->
                val created = vm.createCustomExercise(name, muscle, eq, instr)
                showCreateCustom = false
                if (onAddToWorkout != null) onAddToWorkout(created)
            },
            onDismiss = { showCreateCustom = false },
        )
    }
}

@Composable
fun ExerciseDetailDialog(
    exercise: Exercise,
    recommendation: OverloadRecommendation,
    weightUnit: String,
    serverUrl: String,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    canAddToActiveWorkout: Boolean,
    onAddToWorkout: () -> Unit,
    onDismiss: () -> Unit,
    actionButtonLabel: String = "Add Exercise",
    onOpenProgress: (() -> Unit)? = null,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(BgDark)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = exercise.name,
                    color = TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onToggleFavorite) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Default.Star else Icons.Outlined.StarOutline,
                        contentDescription = "Favorite",
                        tint = if (isFavorite) AmberSecondary else TextMuted,
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = TextPrimary)
                }
            }

            val muscleAccent = com.ironpulse.app.ui.theme.muscleAccentColor(exercise.primaryMuscles.firstOrNull())
            Spacer(Modifier.height(10.dp))
            ExerciseMediaPlayer(exercise = exercise, serverUrl = serverUrl)

            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                InfoPill("Muscle", exercise.primaryMuscles.firstOrNull() ?: "Full Body", muscleAccent)
                InfoPill("Equipment", exercise.equipment ?: "Body Only", com.ironpulse.app.ui.theme.CyanAccent)
                InfoPill("Level", exercise.level ?: "All", com.ironpulse.app.ui.theme.PurpleAccent)
            }

            // Personal Strength Stats & Next Target
            Spacer(Modifier.height(12.dp))
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceElevated),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("YOUR STRENGTH RECORD & NEXT TARGET", color = EmeraldPr, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                        if (onOpenProgress != null) {
                            androidx.compose.material3.TextButton(
                                onClick = onOpenProgress,
                                modifier = Modifier.testTag("open_exercise_progress"),
                            ) { Text("Full progress", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                        }
                    }
                    if (recommendation.hasHistory) {
                        Text(
                            "Last: ${recommendation.lastSetSummary} • Best e1RM: ${ProgressiveOverloadEngine.formatWeight(recommendation.bestEstimated1Rm)} $weightUnit",
                            color = TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            "Next Target (${recommendation.badge}): ${ProgressiveOverloadEngine.formatWeight(recommendation.recommendedWeight)} $weightUnit × ${recommendation.recommendedReps} reps",
                            color = AmberSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    } else {
                        Text("Not logged yet — log this exercise in a workout to unlock auto-progression!", color = TextMuted, fontSize = 12.sp)
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Text("Target Muscles", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            MuscleDiagram(
                primaryMuscles = exercise.primaryMuscles,
                secondaryMuscles = exercise.secondaryMuscles,
            )

            Spacer(Modifier.height(14.dp))
            Text("How to Perform", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            if (exercise.instructions.isEmpty()) {
                Text("Perform with controlled form and full range of motion.", color = TextMuted, fontSize = 13.sp)
            } else {
                exercise.instructions.forEachIndexed { idx, step ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .background(SurfaceDark, RoundedCornerShape(10.dp))
                            .padding(12.dp),
                    ) {
                        Text("${idx + 1}. ", color = muscleAccent, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                        Text(step, color = TextPrimary, fontSize = 14.sp, lineHeight = 20.sp)
                    }
                }
            }

            if (canAddToActiveWorkout) {
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = onAddToWorkout,
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = if (actionButtonLabel.contains("Swap", ignoreCase = true)) {
                            com.ironpulse.app.ui.theme.SunsetOrange
                        } else {
                            EmeraldPr
                        },
                    ),
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text(
                        actionButtonLabel,
                        color = androidx.compose.ui.graphics.Color.Black,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 15.sp,
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun CreateCustomExerciseDialog(
    muscleGroups: List<String>,
    onCreate: (String, String, String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var selectedMuscle by remember { mutableStateOf(muscleGroups.firstOrNull() ?: "chest") }
    var equipment by remember { mutableStateOf("machine") }
    var instructions by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Custom Exercise", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Exercise Name (e.g. Pendulum Squat)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Primary Muscle", color = TextMuted, fontSize = 12.sp)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    muscleGroups.take(14).forEach { m ->
                        FilterChip(
                            selected = selectedMuscle == m,
                            onClick = { selectedMuscle = m },
                            label = { Text(m.replaceFirstChar { it.uppercase() }, fontSize = 11.sp) },
                        )
                    }
                }
                Text("Equipment", color = TextMuted, fontSize = 12.sp)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf("barbell", "dumbbell", "cable", "machine", "body only", "kettlebells").forEach { eq ->
                        FilterChip(
                            selected = equipment == eq,
                            onClick = { equipment = eq },
                            label = { Text(eq.replaceFirstChar { it.uppercase() }, fontSize = 11.sp) },
                        )
                    }
                }
                OutlinedTextField(
                    value = instructions,
                    onValueChange = { instructions = it },
                    label = { Text("Form cues / steps (one per line)") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                enabled = name.trim().length >= 2,
                onClick = { onCreate(name, selectedMuscle, equipment, instructions) },
            ) { Text("Create") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun InfoPill(label: String, value: String, accent: androidx.compose.ui.graphics.Color = ElectricBlue) {
    Box(
        modifier = Modifier
            .background(accent.copy(alpha = 0.16f), RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Column {
            Text(label.uppercase(), color = accent, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold)
            Text(
                value.replaceFirstChar { it.uppercase() },
                color = TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}
