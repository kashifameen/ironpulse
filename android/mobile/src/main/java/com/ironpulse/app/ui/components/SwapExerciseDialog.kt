package com.ironpulse.app.ui.components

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ironpulse.app.data.EquipmentFilter
import com.ironpulse.app.data.EquipmentGroup
import com.ironpulse.app.data.EquipmentGrouping
import com.ironpulse.app.ui.theme.BgDark
import com.ironpulse.app.ui.theme.CyanAccent
import com.ironpulse.app.ui.theme.ElectricBlue
import com.ironpulse.app.ui.theme.EmeraldPr
import com.ironpulse.app.ui.theme.GoldPr
import com.ironpulse.app.ui.theme.HeroBlueGradient
import com.ironpulse.app.ui.theme.MagentaAccent
import com.ironpulse.app.ui.theme.PurpleAccent
import com.ironpulse.app.ui.theme.SunsetOrange
import com.ironpulse.app.ui.theme.SurfaceDark
import com.ironpulse.app.ui.theme.SurfaceElevated
import com.ironpulse.app.ui.theme.TextMuted
import com.ironpulse.app.ui.theme.TextPrimary
import com.ironpulse.app.ui.theme.muscleAccentColor
import com.ironpulse.shared.Exercise

private fun equipmentGroupColor(group: EquipmentGroup): Color = when (group) {
    EquipmentGroup.DUMBBELL -> SunsetOrange
    EquipmentGroup.BARBELL -> CyanAccent
    EquipmentGroup.KETTLEBELLS -> GoldPr
    EquipmentGroup.MACHINES -> PurpleAccent
    EquipmentGroup.CABLES -> ElectricBlue
    EquipmentGroup.BODYWEIGHT -> EmeraldPr
    EquipmentGroup.BANDS_OTHER -> MagentaAccent
}

private fun equipmentFilterColor(filter: EquipmentFilter): Color = when (filter) {
    EquipmentFilter.ALL -> CyanAccent
    EquipmentFilter.FREE_WEIGHTS -> SunsetOrange
    EquipmentFilter.DUMBBELL -> SunsetOrange
    EquipmentFilter.BARBELL -> CyanAccent
    EquipmentFilter.MACHINES -> PurpleAccent
    EquipmentFilter.CABLES -> ElectricBlue
    EquipmentFilter.KETTLEBELLS -> GoldPr
    EquipmentFilter.BODYWEIGHT -> EmeraldPr
    EquipmentFilter.BANDS_OTHER -> MagentaAccent
}

/**
 * Full-screen, rock-solid Swap Exercise Dialog used in both Active Workouts and Workout Plans.
 * Features instant search across all 876+ exercises, Same-Muscle vs All Exercises scope,
 * Equipment Filters (Free Weights, Dumbbell, Barbell, Machines, Cables, Kettlebells, Bodyweight, Bands),
 * collapsible "Group by Equipment" sections, and 1-tap How-To-Perform preview before swapping!
 */
@Composable
fun SwapExerciseDialog(
    currentExerciseName: String,
    alternatives: List<Exercise>,
    allExercises: List<Exercise>,
    onInspect: (Exercise) -> Unit,
    onSelectSwap: (Exercise) -> Unit,
    onDismiss: () -> Unit,
    headerTag: String = "⇄ SWAP EXERCISE",
    subtitle: String? = null,
    showUpdatePlanOption: Boolean = false,
    updatePlanChecked: Boolean = false,
    onToggleUpdatePlan: ((Boolean) -> Unit)? = null,
) {
    var query by remember { mutableStateOf("") }
    var showAll by remember { mutableStateOf(alternatives.isEmpty()) }
    var selectedEquipment by remember { mutableStateOf(EquipmentFilter.ALL) }
    var groupByEquipment by remember { mutableStateOf(true) }
    var collapsedGroups by remember { mutableStateOf(emptySet<EquipmentGroup>()) }

    // Step 1: Scope + search query (used for live filter counts)
    val scopedAndSearched = remember(query, showAll, alternatives, allExercises) {
        val base = if (showAll || query.isNotBlank()) allExercises else alternatives
        val q = query.trim().lowercase()
        if (q.isEmpty()) base
        else base.filter { ex ->
            ex.name.lowercase().contains(q) ||
                ex.primaryMuscles.any { it.lowercase().contains(q) } ||
                (ex.equipment?.lowercase()?.contains(q) == true) ||
                EquipmentGrouping.groupOf(ex.equipment).label.lowercase().contains(q)
        }
    }

    val filterCounts = remember(scopedAndSearched) {
        EquipmentGrouping.countsByFilter(scopedAndSearched)
    }

    // Step 2: Apply chosen Equipment filter
    val displayed = remember(scopedAndSearched, selectedEquipment) {
        EquipmentGrouping.filter(scopedAndSearched, selectedEquipment).take(220)
    }

    // Step 3: Optionally group by Equipment category
    val groupedSections = remember(displayed, groupByEquipment) {
        if (groupByEquipment) EquipmentGrouping.grouped(displayed) else emptyList()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(BgDark)
                .padding(16.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(HeroBlueGradient)
                    .border(1.dp, CyanAccent.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(headerTag, color = CyanAccent, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                        Text(
                            text = currentExerciseName,
                            color = Color.White,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                    }
                }
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                    )
                }
                if (showUpdatePlanOption && onToggleUpdatePlan != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilterChip(
                            selected = !updatePlanChecked,
                            onClick = { onToggleUpdatePlan(false) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = EmeraldPr.copy(alpha = 0.25f),
                                selectedLabelColor = Color.White,
                            ),
                            label = { Text("Today Only", fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                        )
                        FilterChip(
                            selected = updatePlanChecked,
                            onClick = { onToggleUpdatePlan(true) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SunsetOrange.copy(alpha = 0.28f),
                                selectedLabelColor = Color.White,
                            ),
                            label = { Text("Also Update My Plan", fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Search ${allExercises.size} exercises, muscles, or equipment...") },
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

            // Scope + Group-by-Equipment Toggle Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = !showAll && query.isBlank(),
                    onClick = {
                        showAll = false
                        query = ""
                    },
                    label = { Text("Same Muscle (${alternatives.size})", fontSize = 12.sp) },
                )
                FilterChip(
                    selected = showAll || query.isNotBlank(),
                    onClick = { showAll = true },
                    label = { Text("All (${allExercises.size})", fontSize = 12.sp) },
                )
                FilterChip(
                    selected = groupByEquipment,
                    onClick = { groupByEquipment = !groupByEquipment },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = PurpleAccent.copy(alpha = 0.28f),
                        selectedLabelColor = Color.White,
                    ),
                    label = {
                        Text(
                            if (groupByEquipment) "▦ Grouped ✓" else "▦ Group by Equipment",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    },
                )
            }

            // Equipment Category Filter Chips (Free Weights, Dumbbell, Barbell, Machines, Cables, etc.)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                EquipmentFilter.entries.forEach { eqFilter ->
                    val count = filterCounts[eqFilter] ?: 0
                    if (eqFilter == EquipmentFilter.ALL || count > 0 || selectedEquipment == eqFilter) {
                        val chipColor = equipmentFilterColor(eqFilter)
                        FilterChip(
                            selected = selectedEquipment == eqFilter,
                            onClick = {
                                selectedEquipment = if (selectedEquipment == eqFilter) EquipmentFilter.ALL else eqFilter
                                collapsedGroups = emptySet()
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = chipColor.copy(alpha = 0.25f),
                                selectedLabelColor = Color.White,
                            ),
                            label = {
                                Text(
                                    text = "${eqFilter.emoji} ${eqFilter.label} ($count)",
                                    fontSize = 11.sp,
                                    fontWeight = if (selectedEquipment == eqFilter) FontWeight.Bold else FontWeight.Medium,
                                )
                            },
                        )
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            Text(
                "Tap any exercise to swap immediately, or tap ⓘ to view its form guide first.",
                color = TextMuted,
                fontSize = 11.sp,
            )

            Spacer(Modifier.height(8.dp))

            if (displayed.isEmpty()) {
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "No exercises match ${selectedEquipment.label} in this view.",
                            color = TextMuted,
                            fontSize = 14.sp,
                        )
                        if (!showAll) {
                            FilterChip(
                                selected = false,
                                onClick = { showAll = true },
                                label = { Text("Search All ${allExercises.size} Exercises") },
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    if (groupByEquipment) {
                        groupedSections.forEach { (group, groupItems) ->
                            val grpColor = equipmentGroupColor(group)
                            val isCollapsed = group in collapsedGroups
                            item(key = "header_${group.name}") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 4.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(grpColor.copy(alpha = 0.16f))
                                        .border(1.dp, grpColor.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                                        .clickable {
                                            collapsedGroups = if (isCollapsed) {
                                                collapsedGroups - group
                                            } else {
                                                collapsedGroups + group
                                            }
                                        }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            text = "${group.emoji} ${group.label.uppercase()}",
                                            color = grpColor,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                        )
                                        if (group.isFreeWeight) {
                                            Box(
                                                modifier = Modifier
                                                    .background(SurfaceElevated, RoundedCornerShape(6.dp))
                                                    .padding(horizontal = 6.dp, vertical = 1.dp),
                                            ) {
                                                Text("FREE WEIGHTS", color = TextMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("${groupItems.size}", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        Icon(
                                            imageVector = if (isCollapsed) Icons.Default.ExpandMore else Icons.Default.ExpandLess,
                                            contentDescription = null,
                                            tint = grpColor,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                            if (!isCollapsed) {
                                items(groupItems, key = { "${group.name}_${it.id}" }) { ex ->
                                    SwapExerciseRow(
                                        ex = ex,
                                        onInspect = { onInspect(ex) },
                                        onSelectSwap = { onSelectSwap(ex) },
                                    )
                                }
                            }
                        }
                    } else {
                        items(displayed, key = { it.id }) { ex ->
                            SwapExerciseRow(
                                ex = ex,
                                onInspect = { onInspect(ex) },
                                onSelectSwap = { onSelectSwap(ex) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SwapExerciseRow(
    ex: Exercise,
    onInspect: () -> Unit,
    onSelectSwap: () -> Unit,
) {
    val accent = muscleAccentColor(ex.primaryMuscles.firstOrNull())
    val eqGroup = EquipmentGrouping.groupOf(ex.equipment)
    val eqColor = equipmentGroupColor(eqGroup)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(SurfaceDark, RoundedCornerShape(12.dp))
            .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            .clickable { onSelectSwap() }
            .padding(start = 12.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(ex.name, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                val m = ex.primaryMuscles.firstOrNull()?.replaceFirstChar { it.uppercase() } ?: "General"
                Box(
                    modifier = Modifier
                        .background(accent.copy(alpha = 0.18f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(m, color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
                Box(
                    modifier = Modifier
                        .background(eqColor.copy(alpha = 0.15f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "${eqGroup.emoji} ${ex.equipment?.replaceFirstChar { it.uppercase() } ?: "Bodyweight"}",
                        color = eqColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            IconButton(
                onClick = onInspect,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(Icons.Default.Info, contentDescription = "How to do", tint = CyanAccent, modifier = Modifier.size(20.dp))
            }
            Box(
                modifier = Modifier
                    .background(EmeraldPr.copy(alpha = 0.2f), RoundedCornerShape(8.dp))
                    .border(1.dp, EmeraldPr.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                    .clickable { onSelectSwap() }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.SwapHoriz, contentDescription = null, tint = EmeraldPr, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("Swap", color = EmeraldPr, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
