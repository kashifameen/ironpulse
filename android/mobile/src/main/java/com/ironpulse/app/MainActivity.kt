package com.ironpulse.app

import android.Manifest
import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ironpulse.app.ui.screens.ExercisesScreen
import com.ironpulse.app.ui.screens.HistoryScreen
import com.ironpulse.app.ui.screens.HomeScreen
import com.ironpulse.app.ui.screens.OnboardingScreen
import com.ironpulse.app.ui.screens.PlanScreen
import com.ironpulse.app.ui.screens.SettingsScreen
import com.ironpulse.app.ui.screens.WorkoutScreen
import com.ironpulse.app.ui.theme.BgDark
import com.ironpulse.app.ui.theme.CyanAccent
import com.ironpulse.app.ui.theme.ElectricBlue
import com.ironpulse.app.ui.theme.EmeraldPr
import com.ironpulse.app.ui.theme.IronPulseTheme
import com.ironpulse.app.ui.theme.SurfaceDark
import com.ironpulse.app.ui.theme.TextMuted
import com.ironpulse.app.ui.theme.TextPrimary

class MainActivity : ComponentActivity() {

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Notifications gracefully degrade if denied */ }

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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IronPulseApp(vm: IronPulseViewModel = viewModel()) {
    val context = LocalContext.current
    val workout by vm.workout.collectAsState()
    val settings by vm.settings.collectAsState()

    // First-launch profile & goal setup wizard
    if (!settings.hasCompletedOnboarding) {
        OnboardingScreen(vm = vm)
        return
    }

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var planSubTab by rememberSaveable { mutableIntStateOf(0) }
    var showSettings by rememberSaveable { mutableStateOf(false) }

    // Keep screen awake during active workouts when enabled
    val keepAwake = workout.isActive && settings.keepScreenAwake
    DisposableEffect(keepAwake) {
        val window = (context as? Activity)?.window
        if (keepAwake) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    val tabs = listOf(
        NavTab("Today", Icons.Default.Home),
        NavTab("Plans", Icons.Default.CalendarMonth),
        NavTab("Workout", Icons.Default.FitnessCenter),
        NavTab("Exercises", Icons.Default.Search),
        NavTab("Progress", Icons.Default.Insights),
    )

    Scaffold(
        containerColor = BgDark,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = SurfaceDark),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("IRON", color = CyanAccent, fontWeight = FontWeight.Black, fontSize = 19.sp)
                        Text("PULSE", color = TextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 19.sp)
                        if (workout.isActive) {
                            Spacer(Modifier.width(10.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(EmeraldPr.copy(alpha = 0.2f))
                                    .border(1.dp, EmeraldPr, RoundedCornerShape(12.dp))
                                    .clickable { selectedTab = 2 }
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                            ) {
                                Text("● LIVE", color = EmeraldPr, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { showSettings = true }) {
                        Icon(Icons.Default.Settings, contentDescription = "Settings", tint = CyanAccent)
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar(containerColor = SurfaceDark) {
                tabs.forEachIndexed { idx, tab ->
                    NavigationBarItem(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label, fontSize = 11.sp, fontWeight = if (selectedTab == idx) FontWeight.Bold else FontWeight.Normal) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = CyanAccent,
                            selectedTextColor = CyanAccent,
                            indicatorColor = ElectricBlue.copy(alpha = 0.22f),
                            unselectedIconColor = TextMuted,
                            unselectedTextColor = TextMuted,
                        ),
                    )
                }
            }
        },
    ) { padding ->
        Box(modifier = Modifier.padding(padding)) {
            when (selectedTab) {
                0 -> HomeScreen(
                    vm = vm,
                    onStartRoutine = { routine ->
                        vm.startWorkoutFromRoutine(routine)
                        selectedTab = 2
                    },
                    onResumeActiveWorkout = { selectedTab = 2 },
                    onStartQuickWorkout = {
                        vm.startEmptyWorkout()
                        selectedTab = 2
                    },
                    onOpenDiscoverPrograms = {
                        planSubTab = 1
                        selectedTab = 1
                    },
                )
                1 -> PlanScreen(
                    vm = vm,
                    initialSubTab = planSubTab,
                    onStartRoutine = { routine ->
                        vm.startWorkoutFromRoutine(routine)
                        selectedTab = 2
                    },
                )
                2 -> WorkoutScreen(vm = vm)
                3 -> ExercisesScreen(vm = vm)
                4 -> HistoryScreen(
                    vm = vm,
                    onRepeatWorkout = { wk ->
                        vm.repeatCompletedWorkout(wk)
                        selectedTab = 2
                    },
                )
            }
        }
    }

    if (showSettings) {
        Dialog(
            onDismissRequest = { showSettings = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            SettingsScreen(vm = vm, onClose = { showSettings = false })
        }
    }
}
