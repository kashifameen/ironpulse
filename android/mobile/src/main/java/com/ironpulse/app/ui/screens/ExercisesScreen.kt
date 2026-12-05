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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ironpulse.app.IronPulseViewModel
import com.ironpulse.app.ui.components.ExerciseMediaPlayer
import com.ironpulse.app.ui.components.MuscleDiagram
import com.ironpulse.app.ui.theme.BgDark
import com.ironpulse.app.ui.theme.ElectricBlue
import com.ironpulse.app.ui.theme.SurfaceDark
import com.ironpulse.app.ui.theme.SurfaceElevated
import com.ironpulse.app.ui.theme.TextMuted
import com.ironpulse.app.ui.theme.TextPrimary
import com.ironpulse.shared.Exercise

@Composable
fun ExercisesScreen(
    vm: IronPulseViewModel,
    onAddToWorkout: ((Exercise) -> Unit)? = null,
) {
    val settings by vm.settings.collectAsState()
    val workout by vm.workout.collectAsState()

    var query by remember { mutableStateOf("") }
    var selectedMuscle by remember { mutableStateOf<String?>(null) }
    var selectedEquipment by remember { mutableStateOf<String?>(null) }
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    var detailExercise by remember { mutableStateOf<Exercise?>(null) }

    val results = remember(query, selectedMuscle, selectedEquipment, selectedCategory) {
        vm.searchExercises(query, selectedMuscle, selectedEquipment, selectedCategory)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgDark)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(
            text = "Exercise Library (${results.size})",
            color = TextPrimary,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(10.dp))

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Search 870+ exercises, muscles, equipment...") },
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

        // Muscle group filter row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = selectedMuscle == null,
                onClick = { selectedMuscle = null },
                label = { Text("All Muscles") },
            )
            vm.muscleGroups.forEach { muscle ->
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
            vm.equipmentList.forEach { eq ->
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
            items(results.take(150), key = { it.id }) { ex ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { detailExercise = ex },
                    colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(ex.name, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(4.dp))
                        val muscles = ex.primaryMuscles.joinToString(", ") {
                            it.replaceFirstChar { c -> c.uppercase() }
                        }
                        val eqLabel = ex.equipment?.replaceFirstChar { it.uppercase() } ?: "Bodyweight"
                        Text(
                            text = "$muscles • $eqLabel • ${ex.category.replaceFirstChar { it.uppercase() }}",
                            color = TextMuted,
                            fontSize = 12.sp,
                        )
                    }
                }
            }
        }
    }

    detailExercise?.let { ex ->
        ExerciseDetailDialog(
            exercise = ex,
            serverUrl = settings.serverUrl,
            canAddToActiveWorkout = workout.isActive || onAddToWorkout != null,
            onAddToWorkout = {
                if (onAddToWorkout != null) onAddToWorkout(ex)
                else vm.addExerciseToActiveWorkout(ex)
                detailExercise = null
            },
            onDismiss = { detailExercise = null },
        )
    }
}

@Composable
fun ExerciseDetailDialog(
    exercise: Exercise,
    serverUrl: String,
    canAddToActiveWorkout: Boolean,
    onAddToWorkout: () -> Unit,
    onDismiss: () -> Unit,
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
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = TextPrimary)
                }
            }

            Spacer(Modifier.height(10.dp))
            ExerciseMediaPlayer(exercise = exercise, serverUrl = serverUrl)

            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                InfoPill("Equipment", exercise.equipment ?: "Body Only")
                InfoPill("Level", exercise.level ?: "All")
                InfoPill("Mechanic", exercise.mechanic ?: "General")
            }

            Spacer(Modifier.height(14.dp))
            Text("Target Muscles", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            MuscleDiagram(
                primaryMuscles = exercise.primaryMuscles,
                secondaryMuscles = exercise.secondaryMuscles,
            )

            Spacer(Modifier.height(14.dp))
            Text("How to Perform", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            exercise.instructions.forEachIndexed { idx, step ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .background(SurfaceDark, RoundedCornerShape(10.dp))
                        .padding(12.dp),
                ) {
                    Text(
                        text = "${idx + 1}. ",
                        color = ElectricBlue,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                    )
                    Text(
                        text = step,
                        color = TextPrimary,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                    )
                }
            }

            if (canAddToActiveWorkout) {
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = onAddToWorkout,
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("Add to Active Workout", fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun InfoPill(label: String, value: String) {
    Box(
        modifier = Modifier
            .background(SurfaceElevated, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Column {
            Text(label, color = TextMuted, fontSize = 10.sp)
            Text(
                value.replaceFirstChar { it.uppercase() },
                color = TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}
