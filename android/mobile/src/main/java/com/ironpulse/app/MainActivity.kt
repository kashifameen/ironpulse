package com.ironpulse.app

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ironpulse.app.ui.screens.ExercisesScreen
import com.ironpulse.app.ui.screens.HistoryScreen
import com.ironpulse.app.ui.screens.PlanScreen
import com.ironpulse.app.ui.screens.SettingsScreen
import com.ironpulse.app.ui.screens.WorkoutScreen
import com.ironpulse.app.ui.theme.BgDark
import com.ironpulse.app.ui.theme.IronPulseTheme
import com.ironpulse.app.ui.theme.SurfaceDark

class MainActivity : ComponentActivity() {

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* RestTimerService works silently if denied */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent {
            IronPulseTheme {
                IronPulseApp()
            }
        }
    }
}

private data class NavTab(val label: String, val icon: ImageVector)

@Composable
private fun IronPulseApp(vm: IronPulseViewModel = viewModel()) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val tabs = listOf(
        NavTab("Plan", Icons.Default.CalendarMonth),
        NavTab("Workout", Icons.Default.FitnessCenter),
        NavTab("Exercises", Icons.Default.Search),
        NavTab("History", Icons.Default.History),
        NavTab("Settings", Icons.Default.Settings),
    )

    Scaffold(
        containerColor = BgDark,
        bottomBar = {
            NavigationBar(containerColor = SurfaceDark) {
                tabs.forEachIndexed { idx, tab ->
                    NavigationBarItem(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) },
                    )
                }
            }
        },
    ) { padding ->
        Box(modifier = Modifier.padding(padding)) {
            when (selectedTab) {
                0 -> PlanScreen(
                    vm = vm,
                    onStartRoutine = { routine ->
                        vm.startWorkoutFromRoutine(routine)
                        selectedTab = 1
                    },
                )
                1 -> WorkoutScreen(vm = vm)
                2 -> ExercisesScreen(vm = vm)
                3 -> HistoryScreen(vm = vm)
                4 -> SettingsScreen(vm = vm)
            }
        }
    }
}
