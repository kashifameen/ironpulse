package com.ironpulse.app.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ironpulse.app.IronPulseViewModel
import com.ironpulse.app.ui.theme.AmberSecondary
import com.ironpulse.app.ui.theme.BgDark
import com.ironpulse.app.ui.theme.ElectricBlue
import com.ironpulse.app.ui.theme.EmeraldPr
import com.ironpulse.app.ui.theme.SurfaceDark
import com.ironpulse.app.ui.theme.SurfaceElevated
import com.ironpulse.app.ui.theme.TextMuted
import com.ironpulse.app.ui.theme.TextPrimary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HistoryScreen(vm: IronPulseViewModel) {
    val history by vm.history.collectAsState()
    val settings by vm.settings.collectAsState()
    val dateFmt = SimpleDateFormat("EEE, MMM d • HH:mm", Locale.getDefault())

    val totalWorkouts = history.size
    val totalVolume = history.sumOf { it.totalVolume }.toInt()
    val totalPrs = history.sumOf { it.prCount }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgDark)
            .padding(16.dp),
    ) {
        Text("Progress & History", color = TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StatCard("Workouts", "$totalWorkouts", ElectricBlue, Modifier.weight(1f))
            StatCard("Volume", "$totalVolume ${settings.weightUnit}", EmeraldPr, Modifier.weight(1f))
            StatCard("PRs", "$totalPrs", AmberSecondary, Modifier.weight(1f))
        }

        Spacer(Modifier.height(14.dp))

        // Mini Volume Bar Chart (last 7 workouts)
        val recent = history.take(7).reversed()
        if (recent.isNotEmpty()) {
            val maxVol = recent.maxOf { it.totalVolume }.coerceAtLeast(1.0)
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Recent Session Volume", color = TextMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().height(90.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        recent.forEach { wk ->
                            val frac = (wk.totalVolume / maxVol).toFloat().coerceIn(0.1f, 1f)
                            Column(
                                modifier = Modifier.weight(1f),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Bottom,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height((70 * frac).dp)
                                        .background(ElectricBlue, RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
        }

        if (history.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No completed workouts yet. Finish a session to see your stats!", color = TextMuted)
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 80.dp),
            ) {
                items(history, key = { it.id }) { wk ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(wk.name, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    formatClock(wk.durationSeconds),
                                    color = ElectricBlue,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Text(
                                dateFmt.format(Date(wk.startedAtEpochMs)),
                                color = TextMuted,
                                fontSize = 12.sp,
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                Text("${wk.totalVolume.toInt()} ${settings.weightUnit}", color = EmeraldPr, fontSize = 13.sp)
                                Text("${wk.completedSets} sets", color = TextPrimary, fontSize = 13.sp)
                                if (wk.prCount > 0) {
                                    Text("★ ${wk.prCount} PRs", color = AmberSecondary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                }
                                wk.avgHeartRate?.let { hr ->
                                    Text("♥ $hr bpm", color = TextMuted, fontSize = 13.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, accent: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    Column(
        modifier = modifier
            .background(SurfaceElevated, RoundedCornerShape(12.dp))
            .padding(12.dp),
    ) {
        Text(label, color = TextMuted, fontSize = 11.sp)
        Spacer(Modifier.height(4.dp))
        Text(value, color = accent, fontSize = 18.sp, fontWeight = FontWeight.Bold)
    }
}
