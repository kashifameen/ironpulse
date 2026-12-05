package com.ironpulse.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.FilterChip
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
import com.ironpulse.app.ui.theme.BgDark
import com.ironpulse.app.ui.theme.CyanAccent
import com.ironpulse.app.ui.theme.ElectricBlue
import com.ironpulse.app.ui.theme.EmeraldPr
import com.ironpulse.app.ui.theme.HeroBlueGradient
import com.ironpulse.app.ui.theme.SurfaceDark
import com.ironpulse.app.ui.theme.TextMuted
import com.ironpulse.app.ui.theme.TextPrimary
import com.ironpulse.app.ui.theme.muscleAccentColor
import com.ironpulse.shared.Exercise

/**
 * Full-screen, rock-solid Swap Exercise Dialog used in both Active Workouts and Workout Plans.
 * Avoids AlertDialog + LazyColumn measurement bugs, includes instant search across all 876+
 * exercises, Recommended Same-Muscle tab, and 1-tap How-To-Perform preview before swapping!
 */
@Composable
fun SwapExerciseDialog(
    currentExerciseName: String,
    alternatives: List<Exercise>,
    allExercises: List<Exercise>,
    onInspect: (Exercise) -> Unit,
    onSelectSwap: (Exercise) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var showAll by remember { mutableStateOf(alternatives.isEmpty()) }

    val displayed = remember(query, showAll, alternatives, allExercises) {
        val base = if (showAll || query.isNotBlank()) allExercises else alternatives
        val q = query.trim().lowercase()
        if (q.isEmpty()) base.take(150)
        else base.filter { ex ->
            ex.name.lowercase().contains(q) ||
                ex.primaryMuscles.any { it.lowercase().contains(q) } ||
                (ex.equipment?.lowercase()?.contains(q) == true)
        }.take(150)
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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(HeroBlueGradient)
                    .border(1.dp, CyanAccent.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("⇄ SWAP EXERCISE", color = CyanAccent, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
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

            Spacer(Modifier.height(10.dp))

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Search any of ${allExercises.size} exercises...") },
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

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                    label = { Text("All Exercises (${allExercises.size})", fontSize = 12.sp) },
                )
            }

            Spacer(Modifier.height(8.dp))

            Text(
                "Tap any exercise to swap immediately, or tap ⓘ to see how to do it first.",
                color = TextMuted,
                fontSize = 12.sp,
            )

            Spacer(Modifier.height(8.dp))

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                items(displayed, key = { it.id }) { ex ->
                    val accent = muscleAccentColor(ex.primaryMuscles.firstOrNull())
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(SurfaceDark, RoundedCornerShape(12.dp))
                            .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                            .clickable { onSelectSwap(ex) }
                            .padding(start = 12.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(ex.name, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(3.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                val m = ex.primaryMuscles.firstOrNull()?.replaceFirstChar { it.uppercase() } ?: "General"
                                Box(
                                    modifier = Modifier
                                        .background(accent.copy(alpha = 0.18f), RoundedCornerShape(6.dp))
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                ) {
                                    Text(m, color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                                Text(
                                    text = ex.equipment?.replaceFirstChar { it.uppercase() } ?: "Bodyweight",
                                    color = TextMuted,
                                    fontSize = 11.sp,
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            IconButton(
                                onClick = { onInspect(ex) },
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(Icons.Default.Info, contentDescription = "How to do", tint = ElectricBlue, modifier = Modifier.size(20.dp))
                            }
                            Box(
                                modifier = Modifier
                                    .background(EmeraldPr.copy(alpha = 0.2f), RoundedCornerShape(8.dp))
                                    .border(1.dp, EmeraldPr.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                                    .clickable { onSelectSwap(ex) }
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
            }
        }
    }
}
