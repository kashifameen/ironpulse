package com.ironpulse.app.ui.screens

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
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
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ironpulse.app.IronPulseViewModel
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
import com.ironpulse.app.ui.theme.SunsetOrange
import com.ironpulse.app.ui.theme.SurfaceDark
import com.ironpulse.app.ui.theme.SurfaceElevated
import androidx.compose.ui.platform.testTag
import com.ironpulse.app.ui.theme.TextMuted
import com.ironpulse.app.ui.theme.TextPrimary
import com.ironpulse.app.ui.theme.goalAccentColor
import com.ironpulse.app.ui.theme.muscleAccentColor
import com.ironpulse.shared.CommunityProgram
import com.ironpulse.shared.Exercise
import com.ironpulse.shared.WorkoutRoutine

private data class PlanSwapTarget(
    val routineId: String,
    val exerciseIndex: Int,
    val exerciseId: String,
    val exerciseName: String,
)

private sealed class PlanInspectMode {
    abstract val exercise: Exercise
    data class ReadOnly(override val exercise: Exercise) : PlanInspectMode()
    data class RoutineItem(override val exercise: Exercise, val target: PlanSwapTarget) : PlanInspectMode()
    data class SwapCandidate(override val exercise: Exercise, val target: PlanSwapTarget) : PlanInspectMode()
}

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
    val settings by vm.settings.collectAsState()
    val allExercises by vm.allExercises.collectAsState()

    var subTab by remember(initialSubTab) { mutableIntStateOf(initialSubTab) } // 0=My Plan, 1=Discover, 2=Custom Builder
    var editingRoutineId by remember { mutableStateOf<String?>(null) }
    var addingExerciseForRoutineId by remember { mutableStateOf<String?>(null) }
    var inspectMode by remember { mutableStateOf<PlanInspectMode?>(null) }
    var swapTarget by remember { mutableStateOf<PlanSwapTarget?>(null) }
    var previewProgram by remember { mutableStateOf<CommunityProgram?>(null) }
    var showImportDialog by remember { mutableStateOf(false) }
    var importText by remember { mutableStateOf("") }
    var importStatus by remember { mutableStateOf<String?>(null) }
    var editExercise by remember { mutableStateOf<Pair<String, Int>?>(null) } // routineId, exercise index
    var editRoutineId by remember { mutableStateOf<String?>(null) }
    var pendingReplace by remember { mutableStateOf<(() -> Unit)?>(null) }
    // A hand-edited plan is only replaced after the user confirms.
    val confirmReplace: (() -> Unit) -> Unit = { action ->
        if (activePlan?.customized == true) pendingReplace = action else action()
    }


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
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(
                "My Plan",
                "Discover (${communityPrograms.size})",
                "Build Custom",
                "Exercises (${allExercises.size})",
            ).forEachIndexed { idx, title ->
                FilterChip(
                    selected = subTab == idx,
                    onClick = { subTab = idx },
                    label = { Text(title, fontSize = 12.sp) },
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        if (subTab == 3) {
            Box(modifier = Modifier.fillMaxSize()) {
                ExercisesScreen(vm = vm)
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
            ) {
                when (subTab) {
                    0 -> {
                    // MY ACTIVE PLAN
                    activePlan?.let { plan ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(HeroBlueGradient)
                                .border(1.dp, CyanAccent.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                                .padding(14.dp),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("ACTIVE TRAINING PLAN", color = CyanAccent, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                                Text(plan.name, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
                                Text(
                                    "Source: ${plan.source} • ${plan.daysPerWeek} days/week (${plan.trainingDays.joinToString(", ")})",
                                    color = Color.White.copy(alpha = 0.85f),
                                    fontSize = 12.sp,
                                )
                                if (plan.progressionNote.isNotBlank()) {
                                    Text(
                                        "Progression: ${plan.progressionNote}",
                                        color = Color.White.copy(alpha = 0.72f),
                                        fontSize = 12.sp,
                                        lineHeight = 17.sp,
                                    )
                                }
                                Spacer(Modifier.height(2.dp))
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
                                        Icon(Icons.Default.Share, contentDescription = null, tint = Color.White)
                                        Spacer(Modifier.width(4.dp))
                                        Text("Export", fontSize = 12.sp, color = Color.White)
                                    }
                                    OutlinedButton(onClick = { showImportDialog = true }) {
                                        Icon(Icons.Default.Upload, contentDescription = null, tint = Color.White)
                                        Spacer(Modifier.width(4.dp))
                                        Text("Import JSON", fontSize = 12.sp, color = Color.White)
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(10.dp))

                        // Prominent Swap-in-Plans Callout Banner
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(SunsetOrange.copy(alpha = 0.14f))
                                .border(1.dp, SunsetOrange.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(Icons.Default.SwapHoriz, contentDescription = null, tint = SunsetOrange, modifier = Modifier.size(22.dp))
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    "Swap Exercises Right Inside Your Plan",
                                    color = SunsetOrange,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                )
                                Text(
                                    "Tap the orange Swap button on any exercise below to change equipment (Dumbbells, Barbells, Machines, Cables) — you can also swap mid-workout if a machine is taken.",
                                    color = TextPrimary.copy(alpha = 0.9f),
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp,
                                )
                            }
                        }

                        Spacer(Modifier.height(12.dp))

                        val history by vm.history.collectAsState()
                        val lowMuscles = remember(history, plan, allExercises) { vm.lowPlanMuscles() }
                        if (lowMuscles.isNotEmpty() && history.isNotEmpty()) {
                            Text(
                                "Under 10 hard sets in the last 7 days: " +
                                    lowMuscles.take(4).joinToString(", ") { it.replaceFirstChar { c -> c.uppercase() } } +
                                    ". Tap Edit on a day to add a set or two.",
                                color = SunsetOrange,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(bottom = 10.dp),
                            )
                        }

                        plan.routines.forEach { routine ->
                            val isEditing = editingRoutineId == routine.id
                            val firstExMuscle = routine.exercises.firstOrNull()?.let {
                                vm.resolveExercise(it.exerciseId, it.exerciseName).primaryMuscles.firstOrNull()
                            }
                            val routineAccent = muscleAccentColor(routine.targetMuscles.firstOrNull() ?: firstExMuscle)
                            Card(
                                colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 12.dp)
                                    .border(1.dp, routineAccent.copy(alpha = 0.4f), RoundedCornerShape(16.dp)),
                            ) {
                                Column {
                                    // Vibrant top accent bar per routine day
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(4.dp)
                                            .background(routineAccent),
                                    )
                                    Column(modifier = Modifier.padding(14.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(routine.dayOfWeek, color = routineAccent, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                                                Text(routine.name, color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                                            }
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                TextButton(onClick = {
                                                    editingRoutineId = if (isEditing) null else routine.id
                                                }) {
                                                    Text(if (isEditing) "Done" else "Edit", fontSize = 12.sp, color = CyanAccent)
                                                }
                                                Button(
                                                    onClick = { onStartRoutine(routine) },
                                                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldPr),
                                                    shape = RoundedCornerShape(10.dp),
                                                ) {
                                                    Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.Black)
                                                    Text("Start", color = Color.Black, fontWeight = FontWeight.ExtraBold)
                                                }
                                            }
                                        }

                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            if (isEditing) "Tap an exercise to change sets, reps & rest • arrows reorder"
                                            else "Tap any exercise or ⓘ for How-To guide • Tap Swap to replace in plan",
                                            color = if (isEditing) CyanAccent else TextMuted,
                                            fontSize = 11.sp,
                                        )
                                        if (isEditing) {
                                            TextButton(onClick = { editRoutineId = routine.id }) {
                                                Text("Rename / change day", color = CyanAccent, fontSize = 12.sp)
                                            }
                                        }
                                        Spacer(Modifier.height(4.dp))
                                        routine.exercises.forEachIndexed { idx, item ->
                                            val target = PlanSwapTarget(routine.id, idx, item.exerciseId, item.exerciseName)
                                            val resolvedEx = remember(item.exerciseId, item.exerciseName, allExercises) {
                                                vm.resolveExercise(item.exerciseId, item.exerciseName)
                                            }
                                            val itemAccent = muscleAccentColor(resolvedEx.primaryMuscles.firstOrNull())
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 3.dp)
                                                    .background(SurfaceElevated, RoundedCornerShape(10.dp))
                                                    .border(1.dp, itemAccent.copy(alpha = 0.25f), RoundedCornerShape(10.dp))
                                                    .clickable {
                                                        if (isEditing) editExercise = routine.id to idx
                                                        else inspectMode = PlanInspectMode.RoutineItem(resolvedEx, target)
                                                    }
                                                    .padding(start = 10.dp, end = 6.dp, top = 7.dp, bottom = 7.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = item.exerciseName,
                                                        color = TextPrimary,
                                                        fontSize = 13.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                    )
                                                    Row(
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                    ) {
                                                        val mLabel = resolvedEx.primaryMuscles.firstOrNull()?.replaceFirstChar { it.uppercase() }
                                                        if (mLabel != null) {
                                                            Text(mLabel, color = itemAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                                            Text("•", color = TextMuted, fontSize = 10.sp)
                                                        }
                                                        Text(
                                                            text = "${item.targetSets}×${item.targetReps} • ${item.restSeconds}s rest" +
                                                                (item.supersetGroup?.let { " • ⚡ superset $it" } ?: ""),
                                                            color = EmeraldPr,
                                                            fontSize = 11.sp,
                                                        )
                                                    }
                                                }
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                ) {
                                                    IconButton(
                                                        onClick = { inspectMode = PlanInspectMode.RoutineItem(resolvedEx, target) },
                                                        modifier = Modifier.size(30.dp),
                                                    ) {
                                                        Icon(
                                                            Icons.Default.Info,
                                                            contentDescription = "How to do",
                                                            tint = CyanAccent,
                                                            modifier = Modifier.size(18.dp),
                                                        )
                                                    }
                                                    Box(
                                                        modifier = Modifier
                                                            .clip(RoundedCornerShape(8.dp))
                                                            .background(SunsetOrange.copy(alpha = 0.2f))
                                                            .border(1.dp, SunsetOrange, RoundedCornerShape(8.dp))
                                                            .clickable { swapTarget = target }
                                                            .padding(horizontal = 8.dp, vertical = 5.dp),
                                                    ) {
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                                                        ) {
                                                            Icon(
                                                                Icons.Default.SwapHoriz,
                                                                contentDescription = "Swap exercise",
                                                                tint = SunsetOrange,
                                                                modifier = Modifier.size(14.dp),
                                                            )
                                                            Text(
                                                                text = "Swap",
                                                                color = SunsetOrange,
                                                                fontSize = 11.sp,
                                                                fontWeight = FontWeight.ExtraBold,
                                                            )
                                                        }
                                                    }
                                                    if (isEditing) {
                                                        IconButton(
                                                            onClick = { vm.moveRoutineExercise(routine.id, idx, idx - 1) },
                                                            enabled = idx > 0,
                                                            modifier = Modifier.size(28.dp),
                                                        ) {
                                                            Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Move up", tint = CyanAccent, modifier = Modifier.size(18.dp))
                                                        }
                                                        IconButton(
                                                            onClick = { vm.moveRoutineExercise(routine.id, idx, idx + 1) },
                                                            enabled = idx < routine.exercises.lastIndex,
                                                            modifier = Modifier.size(28.dp),
                                                        ) {
                                                            Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Move down", tint = CyanAccent, modifier = Modifier.size(18.dp))
                                                        }
                                                        IconButton(
                                                            onClick = { vm.removeExerciseFromRoutine(routine.id, idx) },
                                                            modifier = Modifier.size(30.dp),
                                                        ) {
                                                            Icon(
                                                                Icons.Default.Delete,
                                                                contentDescription = "Remove",
                                                                tint = CoralPrimary,
                                                                modifier = Modifier.size(17.dp),
                                                            )
                                                        }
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
                            Icon(Icons.Default.CloudDownload, contentDescription = null, tint = CyanAccent)
                            Spacer(Modifier.width(4.dp))
                            Text("Sync Server", color = CyanAccent)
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
                        val goalAccent = goalAccentColor(prog.goal)
                        Card(
                            colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 12.dp)
                                .border(1.dp, goalAccent.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                                .clickable { previewProgram = prog },
                        ) {
                            Column {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(4.dp)
                                        .background(goalAccent),
                                )
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .background(goalAccent.copy(alpha = 0.2f), RoundedCornerShape(6.dp))
                                                .padding(horizontal = 7.dp, vertical = 2.dp),
                                        ) {
                                            Text(
                                                prog.source.uppercase(),
                                                color = goalAccent,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                            )
                                        }
                                        Text(
                                            "${prog.daysPerWeek} days/wk • ${prog.difficulty}",
                                            color = EmeraldPr,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                    Text(prog.name, color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                                    Text("By ${prog.author} • ${prog.equipment}", color = CyanAccent, fontSize = 12.sp)
                                    Text(prog.description, color = TextMuted, fontSize = 13.sp, lineHeight = 18.sp)
                                    Spacer(Modifier.height(2.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End,
                                    ) {
                                        Button(
                                            onClick = { previewProgram = prog },
                                            colors = ButtonDefaults.buttonColors(containerColor = goalAccent),
                                            shape = RoundedCornerShape(10.dp),
                                        ) {
                                            Text("Preview & Adopt", color = Color.White, fontWeight = FontWeight.Bold)
                                        }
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
                                    confirmReplace {
                                        vm.generateAndSavePlan(
                                            goal = goal,
                                            splitType = splitType,
                                            trainingDays = selectedDays,
                                            equipmentProfile = equipment,
                                        )
                                        subTab = 0
                                    }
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
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            val exObj = vm.resolveExercise(ex.exerciseId, ex.exerciseName)
                                            inspectMode = PlanInspectMode.ReadOnly(exObj)
                                        }
                                        .padding(vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(ex.exerciseName, color = TextPrimary, fontSize = 12.sp, modifier = Modifier.weight(1f))
                                    Text("${ex.targetSets}×${ex.targetReps}", color = EmeraldPr, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }

                Text(
                    "⇄ You can swap any exercise inside My Plan after adopting, or midway through any workout.",
                    color = SunsetOrange,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )

                Button(
                    onClick = {
                        confirmReplace {
                            vm.adoptCommunityProgram(prog, chosenDays)
                            previewProgram = null
                            subTab = 0
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldPr),
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("Adopt Program as My Active Plan", color = Color.Black, fontWeight = FontWeight.ExtraBold)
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

    // Rock-Solid Full-Screen Swap Exercise Dialog!
    swapTarget?.let { target ->
        val alternatives = remember(target.exerciseId, target.exerciseName, allExercises) {
            vm.alternativesFor(target.exerciseId, target.exerciseName)
        }
        SwapExerciseDialog(
            currentExerciseName = target.exerciseName,
            alternatives = alternatives,
            allExercises = allExercises,
            headerTag = "⇄ SWAP PLAN EXERCISE",
            subtitle = "Customize your saved plan — filter by Dumbbells, Barbells, Machines, Cables & more.",
            onInspect = { alt -> inspectMode = PlanInspectMode.SwapCandidate(alt, target) },
            onSelectSwap = { replacement ->
                vm.swapExerciseInRoutine(target.routineId, target.exerciseIndex, replacement)
                swapTarget = null
            },
            onDismiss = { swapTarget = null },
        )
    }

    // Exercise Detail / How-To-Perform Dialog (with optional 1-tap Swap button)
    inspectMode?.let { mode ->
        val ex = mode.exercise
        ExerciseDetailDialog(
            exercise = ex,
            recommendation = vm.recommendationFor(ex.id),
            weightUnit = settings.weightUnit,
            serverUrl = settings.serverUrl,
            isFavorite = ex.id in settings.favoriteExerciseIds,
            onToggleFavorite = { vm.toggleFavoriteExercise(ex.id) },
            canAddToActiveWorkout = mode !is PlanInspectMode.ReadOnly,
            actionButtonLabel = when (mode) {
                is PlanInspectMode.RoutineItem -> "Swap This Exercise"
                is PlanInspectMode.SwapCandidate -> "Swap to This Exercise"
                is PlanInspectMode.ReadOnly -> ""
            },
            onAddToWorkout = {
                when (mode) {
                    is PlanInspectMode.RoutineItem -> {
                        inspectMode = null
                        swapTarget = mode.target
                    }
                    is PlanInspectMode.SwapCandidate -> {
                        vm.swapExerciseInRoutine(mode.target.routineId, mode.target.exerciseIndex, mode.exercise)
                        inspectMode = null
                        swapTarget = null
                    }
                    is PlanInspectMode.ReadOnly -> Unit
                }
            },
            onDismiss = { inspectMode = null },
        )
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
                    confirmReplace {
                        val res = vm.importPlanJson(importText)
                        res.onSuccess {
                            showImportDialog = false
                            importText = ""
                            importStatus = null
                        }.onFailure { err ->
                            importStatus = "Invalid JSON: ${err.message}"
                        }
                    }
                }) { Text("Import") }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) { Text("Cancel") }
            },
        )
    }

    pendingReplace?.let { action ->
        AlertDialog(
            onDismissRequest = { pendingReplace = null },
            title = { Text("Replace your edited plan?") },
            text = { Text("You've customised your current plan. The new plan replaces it, including your sets, reps and exercise changes. Tip: export it first from My Plan.") },
            confirmButton = {
                TextButton(onClick = { pendingReplace = null; action() }) { Text("Replace", color = CoralPrimary) }
            },
            dismissButton = { TextButton(onClick = { pendingReplace = null }) { Text("Keep my plan") } },
        )
    }

    editExercise?.let { (routineId, idx) ->
        val item = activePlan?.routines?.firstOrNull { it.id == routineId }?.exercises?.getOrNull(idx)
        if (item == null) {
            editExercise = null
        } else {
            val nextItem = activePlan?.routines?.firstOrNull { it.id == routineId }?.exercises?.getOrNull(idx + 1)
            RoutineExerciseEditDialog(
                item = item,
                nextExerciseName = nextItem?.exerciseName,
                supersetWithNext = item.supersetGroup != null && item.supersetGroup == nextItem?.supersetGroup,
                onToggleSuperset = { vm.toggleRoutineSupersetWithNext(routineId, idx) },
                onDismiss = { editExercise = null },
                onSave = { sets, reps, rest, notes ->
                    vm.updateRoutineExercise(routineId, idx, sets, reps, rest, notes)
                    editExercise = null
                },
            )
        }
    }

    editRoutineId?.let { rid ->
        val routine = activePlan?.routines?.firstOrNull { it.id == rid }
        if (routine == null) {
            editRoutineId = null
        } else {
            var name by remember(rid) { mutableStateOf(routine.name) }
            var day by remember(rid) { mutableStateOf(routine.dayOfWeek) }
            AlertDialog(
                onDismissRequest = { editRoutineId = null },
                title = { Text("Edit workout day") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            listOf("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN").forEach { d ->
                                FilterChip(selected = day == d, onClick = { day = d }, label = { Text(d, fontSize = 11.sp) })
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { vm.updateRoutineDetails(rid, name, day); editRoutineId = null }) { Text("Save") }
                },
                dismissButton = { TextButton(onClick = { editRoutineId = null }) { Text("Cancel") } },
            )
        }
    }
}

@Composable
private fun RoutineExerciseEditDialog(
    item: com.ironpulse.shared.RoutineExercise,
    onDismiss: () -> Unit,
    onSave: (sets: Int, reps: String, restSeconds: Int, notes: String) -> Unit,
    nextExerciseName: String? = null,
    supersetWithNext: Boolean = false,
    onToggleSuperset: () -> Unit = {},
) {
    // Keyed to the exercise, not the whole item: linking a superset must not wipe what's being typed.
    val editKey = item.exerciseId
    var sets by remember(editKey) { mutableIntStateOf(item.targetSets.coerceIn(1, 10)) }
    var reps by remember(editKey) { mutableStateOf(item.targetReps) }
    var rest by remember(editKey) { mutableIntStateOf(item.restSeconds.coerceIn(15, 600)) }
    var notes by remember(editKey) { mutableStateOf(item.notes) }
    val repsValid = Regex("""^\d{1,3}(\s*-\s*\d{1,3})?$""").matches(reps.trim())
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(item.exerciseName) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Stepper("Sets", "$sets", onMinus = { sets = (sets - 1).coerceAtLeast(1) }, onPlus = { sets = (sets + 1).coerceAtMost(10) })
                OutlinedTextField(
                    value = reps,
                    onValueChange = { reps = it.take(9) },
                    label = { Text("Reps (e.g. 5 or 8-12)") },
                    isError = !repsValid,
                    singleLine = true,
                )
                Stepper(
                    "Rest",
                    if (rest >= 60) "${rest / 60}:${(rest % 60).toString().padStart(2, '0')}" else "${rest}s",
                    onMinus = { rest = (rest - 15).coerceAtLeast(15) },
                    onPlus = { rest = (rest + 15).coerceAtMost(600) },
                )
                OutlinedTextField(value = notes, onValueChange = { notes = it.take(500) }, label = { Text("Notes") }, maxLines = 3)
                if (nextExerciseName != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Superset with next", color = TextPrimary)
                            Text(
                                "Do it back-to-back with $nextExerciseName, then rest.",
                                color = TextMuted,
                                fontSize = 11.sp,
                            )
                        }
                        androidx.compose.material3.Switch(
                            checked = supersetWithNext,
                            onCheckedChange = { onToggleSuperset() },
                            modifier = Modifier.testTag("routine_superset_switch"),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(sets, reps.replace(" ", ""), rest, notes) }, enabled = repsValid) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun Stepper(label: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, color = TextPrimary, modifier = Modifier.weight(1f))
        TextButton(onClick = onMinus) { Text("−", fontSize = 20.sp) }
        Text(value, color = TextPrimary, fontWeight = FontWeight.Bold, modifier = Modifier.width(56.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        TextButton(onClick = onPlus) { Text("+", fontSize = 20.sp) }
    }
}
