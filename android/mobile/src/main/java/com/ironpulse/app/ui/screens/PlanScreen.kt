package com.ironpulse.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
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
import com.ironpulse.app.IronPulseViewModel
import com.ironpulse.app.ui.theme.BgDark
import com.ironpulse.app.ui.theme.ElectricBlue
import com.ironpulse.app.ui.theme.EmeraldPr
import com.ironpulse.app.ui.theme.SurfaceDark
import com.ironpulse.app.ui.theme.SurfaceElevated
import com.ironpulse.app.ui.theme.TextMuted
import com.ironpulse.app.ui.theme.TextPrimary
import com.ironpulse.shared.WorkoutRoutine

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlanScreen(
    vm: IronPulseViewModel,
    onStartRoutine: (WorkoutRoutine) -> Unit,
) {
    val activePlan by vm.activePlan.collectAsState()
    var showBuilder by remember { mutableStateOf(false) }

    var goal by remember { mutableStateOf(activePlan?.goal ?: "muscle_building") }
    var splitType by remember { mutableStateOf(activePlan?.splitType ?: "bro_split") }
    var equipment by remember { mutableStateOf("full_gym") }
    var selectedDays by remember {
        mutableStateOf(activePlan?.trainingDays ?: listOf("MON", "TUE", "WED", "THU", "FRI"))
    }

    val allDays = listOf("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgDark)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text("Workout Plan", color = TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text(
                    activePlan?.name ?: "Build your personalized split",
                    color = TextMuted,
                    fontSize = 13.sp,
                )
            }
            OutlinedButton(onClick = { showBuilder = !showBuilder }) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null)
                Spacer(Modifier.padding(3.dp))
                Text(if (showBuilder) "Hide Builder" else "Customize")
            }
        }

        if (showBuilder) {
            Spacer(Modifier.height(14.dp))
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("1. Primary Goal", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            "muscle_building" to "Muscle Building",
                            "strength" to "Strength",
                            "fat_loss" to "Fat Loss",
                            "athletic" to "Athletic",
                        ).forEach { (key, label) ->
                            FilterChip(
                                selected = goal == key,
                                onClick = { goal = key },
                                label = { Text(label) },
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Text("2. Training Split", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            "bro_split" to "Bro Split",
                            "ppl" to "Push / Pull / Legs",
                            "upper_lower" to "Upper / Lower",
                            "full_body" to "Full Body",
                            "auto" to "Auto Optimal",
                        ).forEach { (key, label) ->
                            FilterChip(
                                selected = splitType == key,
                                onClick = { splitType = key },
                                label = { Text(label) },
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Text(
                        "3. Days You Can Train (${selectedDays.size} days/week)",
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                    )
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        allDays.forEach { day ->
                            val isSelected = day in selectedDays
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    val next = if (isSelected) {
                                        if (selectedDays.size > 2) selectedDays - day else selectedDays
                                    } else {
                                        if (selectedDays.size < 6) {
                                            allDays.filter { it in selectedDays || it == day }
                                        } else selectedDays
                                    }
                                    selectedDays = next
                                },
                                label = { Text(day) },
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Text("4. Equipment", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            "full_gym" to "Full Gym",
                            "dumbbells_only" to "Dumbbells Only",
                            "bodyweight" to "Bodyweight",
                        ).forEach { (key, label) ->
                            FilterChip(
                                selected = equipment == key,
                                onClick = { equipment = key },
                                label = { Text(label) },
                            )
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = {
                            vm.generateAndSavePlan(
                                goal = goal,
                                splitType = splitType,
                                trainingDays = selectedDays,
                                equipmentProfile = equipment,
                            )
                            showBuilder = false
                        },
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text("Generate My Plan", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        activePlan?.routines?.forEach { routine ->
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = routine.dayOfWeek,
                                color = ElectricBlue,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = routine.name,
                                color = TextPrimary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Button(
                            onClick = { onStartRoutine(routine) },
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null)
                            Text("Start")
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    routine.exercises.forEach { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                                .background(SurfaceElevated, RoundedCornerShape(8.dp))
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = item.exerciseName,
                                color = TextPrimary,
                                fontSize = 13.sp,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "${item.targetSets}x${item.targetReps} • ${item.restSeconds}s",
                                color = EmeraldPr,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(80.dp))
    }
}
