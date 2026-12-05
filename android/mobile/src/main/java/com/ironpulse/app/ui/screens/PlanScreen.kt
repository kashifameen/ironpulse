package com.ironpulse.app.ui.screens

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Upload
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ironpulse.app.IronPulseViewModel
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
import com.ironpulse.shared.CommunityProgram
import com.ironpulse.shared.WorkoutRoutine

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlanScreen(
    vm: IronPulseViewModel,
    initialSubTab: Int = 0,
    onStartRoutine: (WorkoutRoutine) -> Unit,
) {
    val context = LocalContext.current
    val activePlan by vm.activePlan.collectAsState()
    val communityPrograms by vm.communityPrograms.collectAsState()

    var subTab by remember(initialSubTab) { mutableIntStateOf(initialSubTab) } // 0=My Plan, 1=Discover, 2=Custom Builder
    var editingRoutineId by remember { mutableStateOf<String?>(null) }
    var addingExerciseForRoutineId by remember { mutableStateOf<String?>(null) }
    var previewProgram by remember { mutableStateOf<CommunityProgram?>(null) }
    var showImportDialog by remember { mutableStateOf(false) }
    var importText by remember { mutableStateOf("") }
    var importStatus by remember { mutableStateOf<String?>(null) }

    // Discover filters
    var discoverFilter by remember { mutableStateOf("all") }

    // Builder state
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
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text("Plans & Programs", color = TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))

        // Segmented Sub-Tab Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf("My Plan", "Discover (${communityPrograms.size})", "Build Custom").forEachIndexed { idx, title ->
                FilterChip(
                    selected = subTab == idx,
                    onClick = { subTab = idx },
                    label = { Text(title, fontSize = 12.sp) },
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            when (subTab) {
                0 -> {
                    // MY ACTIVE PLAN
                    activePlan?.let { plan ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = SurfaceElevated),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(plan.name, color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    "Source: ${plan.source} • ${plan.daysPerWeek} days/week (${plan.trainingDays.joinToString(", ")})",
                                    color = CyanAccent,
                                    fontSize = 12.sp,
                                )
                                if (plan.progressionNote.isNotBlank()) {
                                    Text(
                                        "Progression: ${plan.progressionNote}",
                                        color = TextMuted,
                                        fontSize = 12.sp,
                                        lineHeight = 17.sp,
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = {
                                        val json = vm.exportActivePlanJson() ?: return@OutlinedButton
                                        val share = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_SUBJECT, "IronPulse Plan: ${plan.name}")
                                            putExtra(Intent.EXTRA_TEXT, json)
                                        }
                                        context.startActivity(Intent.createChooser(share, "Share Plan JSON"))
                                    }) {
                                        Icon(Icons.Default.Share, contentDescription = null)
                                        Spacer(Modifier.width(4.dp))
                                        Text("Export", fontSize = 12.sp)
                                    }
                                    OutlinedButton(onClick = { showImportDialog = true }) {
                                        Icon(Icons.Default.Upload, contentDescription = null)
                                        Spacer(Modifier.width(4.dp))
                                        Text("Import JSON", fontSize = 12.sp)
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(12.dp))

                        plan.routines.forEach { routine ->
                            val isEditing = editingRoutineId == routine.id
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
                                            Text(routine.dayOfWeek, color = ElectricBlue, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                            Text(routine.name, color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            TextButton(onClick = {
                                                editingRoutineId = if (isEditing) null else routine.id
                                            }) {
                                                Text(if (isEditing) "Done" else "Edit", fontSize = 12.sp)
                                            }
                                            Button(
                                                onClick = { onStartRoutine(routine) },
                                                shape = RoundedCornerShape(10.dp),
                                            ) {
                                                Icon(Icons.Default.PlayArrow, contentDescription = null)
                                                Text("Start")
                                            }
                                        }
                                    }

                                    Spacer(Modifier.height(8.dp))
                                    routine.exercises.forEachIndexed { idx, item ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 3.dp)
                                                .background(SurfaceElevated, RoundedCornerShape(8.dp))
                                                .padding(horizontal = 10.dp, vertical = 7.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = item.exerciseName,
                                                color = TextPrimary,
                                                fontSize = 13.sp,
                                                modifier = Modifier.weight(1f),
                                            )
                                            Text(
                                                text = "${item.targetSets}×${item.targetReps} • ${item.restSeconds}s",
                                                color = EmeraldPr,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Medium,
                                            )
                                            if (isEditing) {
                                                IconButton(onClick = { vm.removeExerciseFromRoutine(routine.id, idx) }) {
                                                    Icon(Icons.Default.Delete, contentDescription = "Remove", tint = CoralPrimary)
                                                }
                                            }
                                        }
                                    }

                                    if (isEditing) {
                                        Spacer(Modifier.height(6.dp))
                                        OutlinedButton(
                                            onClick = { addingExerciseForRoutineId = routine.id },
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Icon(Icons.Default.Add, contentDescription = null)
                                            Spacer(Modifier.width(4.dp))
                                            Text("Add Exercise to ${routine.name}")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    // DISCOVER COMMUNITY PROGRAMS
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Proven Community Programs",
                            color = TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        TextButton(onClick = { vm.refreshRemotePrograms() }) {
                            Icon(Icons.Default.CloudDownload, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Sync Server")
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(
                            "all" to "All (${communityPrograms.size})",
                            "muscle_building" to "Muscle Building",
                            "strength" to "Strength",
                            "fat_loss" to "Fat Loss",
                            "home" to "Home / Bodyweight",
                        ).forEach { (key, label) ->
                            FilterChip(
                                selected = discoverFilter == key,
                                onClick = { discoverFilter = key },
                                label = { Text(label, fontSize = 12.sp) },
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    val filteredPrograms = remember(communityPrograms, discoverFilter) {
                        when (discoverFilter) {
                            "all" -> communityPrograms
                            "home" -> communityPrograms.filter {
                                it.equipment.contains("Dumbbell", ignoreCase = true) ||
                                    it.equipment.contains("Bodyweight", ignoreCase = true)
                            }
                            else -> communityPrograms.filter { it.goal == discoverFilter }
                        }
                    }

                    filteredPrograms.forEach { prog ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 12.dp)
                                .clickable { previewProgram = prog },
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        prog.source.uppercase(),
                                        color = PurpleAccent,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        "${prog.daysPerWeek} days/wk • ${prog.difficulty}",
                                        color = EmeraldPr,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                                Text(prog.name, color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                                Text("By ${prog.author} • ${prog.equipment}", color = CyanAccent, fontSize = 12.sp)
                                Text(prog.description, color = TextMuted, fontSize = 13.sp, lineHeight = 18.sp)
                                Spacer(Modifier.height(2.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End,
                                ) {
                                    Button(
                                        onClick = { previewProgram = prog },
                                        shape = RoundedCornerShape(10.dp),
                                    ) {
                                        Text("Preview & Adopt")
                                    }
                                }
                            }
                        }
                    }
                }

                2 -> {
                    // CUSTOM PLAN GENERATOR
                    Card(
                        colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = ElectricBlue)
                                Spacer(Modifier.width(8.dp))
                                Text("Smart Custom Plan Builder", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            }
                            Spacer(Modifier.height(12.dp))
                            Text("1. Primary Goal", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Spacer(Modifier.height(6.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(
                                    "muscle_building" to "Muscle Building",
                                    "strength" to "Strength",
                                    "fat_loss" to "Fat Loss",
                                    "athletic" to "Athletic",
                                ).forEach { (key, label) ->
                                    FilterChip(selected = goal == key, onClick = { goal = key }, label = { Text(label) })
                                }
                            }

                            Spacer(Modifier.height(12.dp))
                            Text("2. Training Split", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Spacer(Modifier.height(6.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(
                                    "bro_split" to "Bro Split",
                                    "ppl" to "Push / Pull / Legs",
                                    "upper_lower" to "Upper / Lower",
                                    "full_body" to "Full Body",
                                    "auto" to "Auto Optimal",
                                ).forEach { (key, label) ->
                                    FilterChip(selected = splitType == key, onClick = { splitType = key }, label = { Text(label) })
                                }
                            }

                            Spacer(Modifier.height(12.dp))
                            Text(
                                "3. Days You Can Train (${selectedDays.size} days/week)",
                                color = TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                            )
                            Spacer(Modifier.height(6.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                allDays.forEach { day ->
                                    val isSelected = day in selectedDays
                                    FilterChip(
                                        selected = isSelected,
                                        onClick = {
                                            selectedDays = if (isSelected) {
                                                if (selectedDays.size > 2) selectedDays - day else selectedDays
                                            } else {
                                                if (selectedDays.size < 6) {
                                                    allDays.filter { it in selectedDays || it == day }
                                                } else selectedDays
                                            }
                                        },
                                        label = { Text(day) },
                                    )
                                }
                            }

                            Spacer(Modifier.height(12.dp))
                            Text("4. Equipment", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Spacer(Modifier.height(6.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(
                                    "full_gym" to "Full Gym",
                                    "dumbbells_only" to "Dumbbells Only",
                                    "bodyweight" to "Bodyweight",
                                ).forEach { (key, label) ->
                                    FilterChip(selected = equipment == key, onClick = { equipment = key }, label = { Text(label) })
                                }
                            }

                            Spacer(Modifier.height(16.dp))
                            Button(
                                onClick = {
                                    vm.generateAndSavePlan(
                                        goal = goal,
                                        splitType = splitType,
                                        trainingDays = selectedDays,
                                        equipmentProfile = equipment,
                                    )
                                    subTab = 0
                                },
                                modifier = Modifier.fillMaxWidth().height(50.dp),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text("Generate & Activate My Plan", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(80.dp))
        }
    }

    // Preview & Adopt Community Program Dialog
    previewProgram?.let { prog ->
        var chosenDays by remember(prog.id) { mutableStateOf(prog.trainingDays) }
        Dialog(
            onDismissRequest = { previewProgram = null },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(BgDark)
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(prog.source.uppercase(), color = PurpleAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Text(prog.name, color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text("By ${prog.author} • ${prog.difficulty} • ${prog.equipment}", color = CyanAccent, fontSize = 12.sp)
                    }
                    IconButton(onClick = { previewProgram = null }) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = TextPrimary)
                    }
                }

                Text(prog.description, color = TextPrimary, fontSize = 14.sp, lineHeight = 20.sp)

                if (prog.progressionNote.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(AmberSecondary.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
                            .padding(12.dp),
                    ) {
                        Text(
                            "Progression Rule: ${prog.progressionNote}",
                            color = AmberSecondary,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                        )
                    }
                }

                Text(
                    "Map to Your Training Days (pick ${prog.routines.size} days):",
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    allDays.forEach { d ->
                        val sel = d in chosenDays
                        FilterChip(
                            selected = sel,
                            onClick = {
                                chosenDays = if (sel) {
                                    if (chosenDays.size > 1) chosenDays - d else chosenDays
                                } else {
                                    allDays.filter { it in chosenDays || it == d }.take(prog.routines.size)
                                }
                            },
                            label = { Text(d, fontSize = 11.sp) },
                        )
                    }
                }

                prog.routines.forEachIndexed { idx, r ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                "${chosenDays.getOrElse(idx) { r.dayOfWeek }} — ${r.name}",
                                color = ElectricBlue,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                            )
                            r.exercises.forEach { ex ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(ex.exerciseName, color = TextPrimary, fontSize = 12.sp, modifier = Modifier.weight(1f))
                                    Text("${ex.targetSets}×${ex.targetReps}", color = EmeraldPr, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }

                Button(
                    onClick = {
                        vm.adoptCommunityProgram(prog, chosenDays)
                        previewProgram = null
                        subTab = 0
                    },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("Adopt Program as My Active Plan", fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    // Add exercise to routine picker
    addingExerciseForRoutineId?.let { routineId ->
        Dialog(
            onDismissRequest = { addingExerciseForRoutineId = null },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            ExercisesScreen(
                vm = vm,
                onAddToWorkout = { ex ->
                    vm.addExerciseToRoutine(routineId, ex)
                    addingExerciseForRoutineId = null
                },
            )
        }
    }

    // Import JSON Plan Dialog
    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text("Import IronPulse Plan JSON") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = importText,
                        onValueChange = { importText = it },
                        label = { Text("Paste exported plan JSON here") },
                        minLines = 5,
                        maxLines = 8,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    importStatus?.let { Text(it, color = CoralPrimary, fontSize = 12.sp) }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val res = vm.importPlanJson(importText)
                    res.onSuccess {
                        showImportDialog = false
                        importText = ""
                        importStatus = null
                    }.onFailure { err ->
                        importStatus = "Invalid JSON: ${err.message}"
                    }
                }) { Text("Import") }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) { Text("Cancel") }
            },
        )
    }
}
