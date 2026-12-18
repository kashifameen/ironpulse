package com.ironpulse.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.TextButton
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ironpulse.app.data.AppUpdateState
import com.ironpulse.app.ui.components.AppUpdateDialog
import com.ironpulse.app.ui.components.BarcodeScannerDialog
import com.ironpulse.app.ui.components.FeatureGuideDialog
import com.ironpulse.app.ui.screens.ExercisesScreen
import com.ironpulse.app.ui.screens.HistoryScreen
import com.ironpulse.app.ui.screens.HomeScreen
import com.ironpulse.app.ui.screens.MealsScreen
import com.ironpulse.app.ui.screens.OnboardingScreen
import com.ironpulse.app.ui.screens.PlanScreen
import com.ironpulse.app.ui.screens.SettingsScreen
import com.ironpulse.app.ui.screens.WidgetsAndRemindersScreen
import com.ironpulse.app.ui.screens.WorkoutScreen
import com.ironpulse.app.ui.theme.BgDark
import com.ironpulse.app.ui.theme.CyanAccent
import com.ironpulse.app.ui.theme.ElectricBlue
import com.ironpulse.app.ui.theme.EmeraldPr
import com.ironpulse.app.ui.theme.IronPulseTheme
import com.ironpulse.app.ui.theme.PurpleAccent
import com.ironpulse.app.ui.theme.SunsetOrange
import com.ironpulse.app.ui.theme.SurfaceDark
import com.ironpulse.app.ui.theme.SurfaceElevated
import com.ironpulse.app.ui.theme.TealBright
import com.ironpulse.app.ui.theme.TextMuted
import com.ironpulse.app.ui.theme.TextPrimary
import com.ironpulse.app.widget.IronPulseDeepLinks
import com.ironpulse.app.widget.IronPulseWidgetUpdater
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.atomic.AtomicLong

class MainActivity : ComponentActivity() {

    private val _pendingDeepLink = MutableStateFlow<Pair<Long, String>?>(null)
    private val deepLinkNonce = AtomicLong(0L)

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Notifications gracefully degrade if denied */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.ironpulse.app.data.CrashReporter.install(this)
        if (savedInstanceState == null) {
            consumeDeepLinkIntent(intent)
        }
        if (
            savedInstanceState == null &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            runCatching {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        setContent {
            IronPulseTheme {
                val pendingDeepLink by _pendingDeepLink.collectAsState()
                IronPulseApp(
                    pendingDeepLink = pendingDeepLink,
                    onConsumeDeepLink = { _pendingDeepLink.value = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeDeepLinkIntent(intent)
    }

    private fun consumeDeepLinkIntent(intent: Intent?) {
        val dest = intent?.getStringExtra(IronPulseDeepLinks.EXTRA_DEEP_LINK)?.takeIf { it.isNotBlank() } ?: return
        if (IronPulseDeepLinks.isReplayedStartLink(intent, dest)) return
        _pendingDeepLink.value = deepLinkNonce.incrementAndGet() to dest
        intent.removeExtra(IronPulseDeepLinks.EXTRA_DEEP_LINK)
    }
}

private data class NavTab(val label: String, val icon: ImageVector)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IronPulseApp(
    vm: IronPulseViewModel = viewModel(),
    pendingDeepLink: Pair<Long, String>? = null,
    onConsumeDeepLink: () -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val workout by vm.workout.collectAsState()
    val settings by vm.settings.collectAsState()
    val showFeatureGuide by vm.showFeatureGuide.collectAsState()
    val appUpdateState by vm.appUpdateState.collectAsState()
    val showUpdateDialog by vm.showUpdateDialog.collectAsState()

    // Reload external changes from widgets / background sync / Wear listener whenever the app resumes
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                vm.reloadExternalChanges()
                runCatching { IronPulseWidgetUpdater.refreshAll(context) }
            }
            // Plan and routine edits made in the app reach the training widget when the user leaves.
            if (event == Lifecycle.Event.ON_STOP) {
                runCatching { IronPulseWidgetUpdater.refreshTrainingWidgets(context) }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // First-launch profile & goal setup wizard
    if (!settings.hasCompletedOnboarding) {
        OnboardingScreen(vm = vm)
        return
    }

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var planSubTab by rememberSaveable { mutableIntStateOf(0) }
    var mealsSubTab by rememberSaveable { mutableIntStateOf(0) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showWidgetsStudio by rememberSaveable { mutableStateOf(false) }
    var showExercisesOverlay by rememberSaveable { mutableStateOf(false) }
    var showTopSubMenu by remember { mutableStateOf(false) }
    var scannerRequest by rememberSaveable { mutableStateOf<String?>(null) } // "mode:slot"
    // A start request that would replace an in-progress workout waits here for confirmation.
    var pendingWorkoutStart by remember { mutableStateOf<(() -> Unit)?>(null) }
    val guardedStart: (() -> Unit) -> Unit = { start ->
        if (vm.workout.value.isActive) pendingWorkoutStart = start else {
            start()
            selectedTab = 1
        }
    }

    // Handle widget deep links cleanly once onboarding is completed
    LaunchedEffect(pendingDeepLink, settings.hasCompletedOnboarding) {
        val (_, dest) = pendingDeepLink ?: return@LaunchedEffect
        if (!settings.hasCompletedOnboarding) return@LaunchedEffect
        when (dest) {
            IronPulseDeepLinks.DEST_WORKOUT -> {
                showSettings = false
                showWidgetsStudio = false
                showExercisesOverlay = false
                selectedTab = 1
            }
            IronPulseDeepLinks.DEST_MEALS,
            IronPulseDeepLinks.DEST_HYDRATION -> {
                showSettings = false
                showWidgetsStudio = false
                showExercisesOverlay = false
                mealsSubTab = 0
                selectedTab = 2
            }
            IronPulseDeepLinks.DEST_BARCODE_SCANNER -> {
                showSettings = false
                showWidgetsStudio = false
                showExercisesOverlay = false
                scannerRequest = "0:snacks"
            }
            IronPulseDeepLinks.DEST_WIDGETS_STUDIO -> {
                showSettings = false
                showExercisesOverlay = false
                showWidgetsStudio = true
            }
            IronPulseDeepLinks.DEST_BIOMETRICS -> {
                showSettings = false
                showWidgetsStudio = false
                showExercisesOverlay = false
                selectedTab = 0
                vm.syncAllBiometricsNow()
            }
            IronPulseDeepLinks.DEST_HOME -> {
                showSettings = false
                showWidgetsStudio = false
                showExercisesOverlay = false
                selectedTab = 0
            }
            else -> if (dest.startsWith(IronPulseDeepLinks.DEST_START_ROUTINE)) {
                // Training widget's Start button: begin that routine unless a workout is already running.
                showSettings = false
                showWidgetsStudio = false
                showExercisesOverlay = false
                IronPulseDeepLinks.routineToStart(dest, vm.activePlan.value, vm.workout.value.isActive)
                    ?.let { vm.startWorkoutFromRoutine(it) }
                selectedTab = 1
            }
        }
        onConsumeDeepLink()
    }

    val hasPendingUpdate = appUpdateState is AppUpdateState.Available ||
        appUpdateState is AppUpdateState.Downloading ||
        appUpdateState is AppUpdateState.ReadyToInstall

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
        NavTab("Workout", Icons.Default.FitnessCenter),
        NavTab("Meals", Icons.Default.Restaurant),
        NavTab("Plans", Icons.Default.CalendarMonth),
        NavTab("Progress", Icons.Default.Insights),
    )

    Box(modifier = Modifier.fillMaxSize()) {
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
                                    .clickable { selectedTab = 1 }
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                            ) {
                                Text("● LIVE", color = EmeraldPr, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { scannerRequest = "0:snacks" }) {
                        Icon(Icons.Default.QrCodeScanner, contentDescription = "Scan Food Barcode", tint = EmeraldPr)
                    }
                    IconButton(onClick = { showExercisesOverlay = true }) {
                        Icon(Icons.Default.Search, contentDescription = "876+ Exercises", tint = TextPrimary)
                    }
                    Box {
                        IconButton(onClick = { showTopSubMenu = true }) {
                            Icon(
                                Icons.Default.MoreVert,
                                contentDescription = "Menu & App Guide",
                                tint = if (hasPendingUpdate) SunsetOrange else CyanAccent,
                            )
                        }
                        DropdownMenu(
                            expanded = showTopSubMenu,
                            onDismissRequest = { showTopSubMenu = false },
                            modifier = Modifier.background(SurfaceElevated),
                        ) {
                            DropdownMenuItem(
                                text = { Text("Widgets & Reminders", color = TealBright, fontWeight = FontWeight.Bold) },
                                leadingIcon = {
                                    Icon(Icons.Default.Widgets, contentDescription = null, tint = TealBright)
                                },
                                onClick = {
                                    showTopSubMenu = false
                                    showWidgetsStudio = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("App Feature Guide", color = EmeraldPr, fontWeight = FontWeight.Bold) },
                                leadingIcon = {
                                    Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, tint = EmeraldPr)
                                },
                                onClick = {
                                    showTopSubMenu = false
                                    vm.openFeatureGuide()
                                },
                            )
                            DropdownMenuItem(
                                text = {
                                    val label = when (val st = appUpdateState) {
                                        is AppUpdateState.Available -> "Update Available (${st.info.tagName})"
                                        is AppUpdateState.Downloading -> "Downloading Update…"
                                        is AppUpdateState.ReadyToInstall -> "Install Update (${st.info.tagName})"
                                        else -> "Check for Updates (v${vm.installedVersionName})"
                                    }
                                    Text(
                                        text = label,
                                        color = if (hasPendingUpdate) SunsetOrange else TextPrimary,
                                        fontWeight = if (hasPendingUpdate) FontWeight.ExtraBold else FontWeight.Medium,
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Default.SystemUpdate,
                                        contentDescription = null,
                                        tint = if (hasPendingUpdate) SunsetOrange else CyanAccent,
                                    )
                                },
                                onClick = {
                                    showTopSubMenu = false
                                    vm.openUpdateDialog()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Settings & Profile", color = TextPrimary, fontWeight = FontWeight.Medium) },
                                leadingIcon = {
                                    Icon(Icons.Default.Settings, contentDescription = null, tint = CyanAccent)
                                },
                                onClick = {
                                    showTopSubMenu = false
                                    showSettings = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Re-run Welcome Setup", color = TextPrimary, fontWeight = FontWeight.Medium) },
                                leadingIcon = {
                                    Icon(Icons.Default.Refresh, contentDescription = null, tint = PurpleAccent)
                                },
                                onClick = {
                                    showTopSubMenu = false
                                    vm.resetOnboarding()
                                },
                            )
                        }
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
                    onStartRoutine = { routine -> guardedStart { vm.startWorkoutFromRoutine(routine) } },
                    onResumeActiveWorkout = { selectedTab = 1 },
                    onStartQuickWorkout = { guardedStart { vm.startEmptyWorkout() } },
                    onOpenDiscoverPrograms = {
                        planSubTab = 1
                        selectedTab = 3
                    },
                    onOpenMeals = { sub ->
                        mealsSubTab = sub
                        selectedTab = 2
                    },
                    onOpenBarcodeScanner = { scannerRequest = "0:snacks" },
                    onOpenWidgetsStudio = { showWidgetsStudio = true },
                    onOpenSettings = { showSettings = true },
                )
                1 -> WorkoutScreen(
                    vm = vm,
                    onLogFood = {
                        val slot = com.ironpulse.app.data.NutritionEngine.mealSlotForHour(java.time.LocalTime.now().hour)
                        scannerRequest = "1:$slot"
                    },
                )
                2 -> MealsScreen(
                    vm = vm,
                    initialSubTab = mealsSubTab,
                    onOpenScanner = { mode, slot, dateKey -> scannerRequest = "$mode:$slot:$dateKey" },
                )
                3 -> PlanScreen(
                    vm = vm,
                    initialSubTab = planSubTab,
                    onStartRoutine = { routine -> guardedStart { vm.startWorkoutFromRoutine(routine) } },
                )
                4 -> HistoryScreen(
                    vm = vm,
                    onRepeatWorkout = { wk -> guardedStart { vm.repeatCompletedWorkout(wk) } },
                )
            }
        }
    }

    pendingWorkoutStart?.let { start ->
        val active = vm.workout.value
        AlertDialog(
            onDismissRequest = { pendingWorkoutStart = null },
            title = { Text("Workout in progress") },
            text = {
                Text(
                    "\"${active.workoutName.ifBlank { "Workout" }}\" has ${active.completedSetsCount} logged sets. " +
                        "Starting a new workout will discard it.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingWorkoutStart = null
                    selectedTab = 1
                }) { Text("Resume current") }
            },
            dismissButton = {
                TextButton(onClick = {
                    vm.discardWorkout()
                    start()
                    pendingWorkoutStart = null
                    selectedTab = 1
                }) { Text("Discard & start new") }
            },
        )
    }

    // Instant 1-Tap Barcode Scanner & Food Logger from ANY tab
    scannerRequest?.let { req ->
        val parts = req.split(":")
        val mode = parts.getOrNull(0)?.toIntOrNull() ?: 0
        val slot = parts.getOrNull(1) ?: "snacks"
        // Optional third part: the diary day to log to (Meals screen while viewing a past day).
        val logDate = parts.getOrNull(2)?.takeIf { it.isNotBlank() }
        BarcodeScannerDialog(
            vm = vm,
            initialMode = mode,
            defaultMealSlot = slot,
            onDismiss = { scannerRequest = null },
            dateKey = logDate,
        )
    }

    // 1-Tap 876+ Exercise Library overlay from TopAppBar magnifying glass
    if (showExercisesOverlay) {
        Dialog(
            onDismissRequest = { showExercisesOverlay = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Column(modifier = Modifier.fillMaxSize().background(BgDark)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(SurfaceDark)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Exercise Library", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f))
                    IconButton(onClick = { showExercisesOverlay = false }) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = TextPrimary)
                    }
                }
                Box(modifier = Modifier.weight(1f)) {
                    ExercisesScreen(vm = vm)
                }
            }
        }
    }

    // Full-Screen Home Screen Widgets & Daily Reminders Studio
    if (showWidgetsStudio) {
        Dialog(
            onDismissRequest = { showWidgetsStudio = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            WidgetsAndRemindersScreen(
                vm = vm,
                onClose = { showWidgetsStudio = false },
            )
        }
    }

    if (showSettings) {
        Dialog(
            onDismissRequest = { showSettings = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            SettingsScreen(
                vm = vm,
                onClose = { showSettings = false },
                onOpenFeatureGuide = {
                    showSettings = false
                    vm.openFeatureGuide()
                },
                onOpenUpdateDialog = {
                    showSettings = false
                    vm.openUpdateDialog()
                },
                onOpenWidgetsStudio = {
                    showSettings = false
                    showWidgetsStudio = true
                },
            )
        }
    }

    // Full-Screen Interactive App Feature Guide (auto-shown after first-time setup/registration, re-openable anytime!)
    if (showFeatureGuide) {
        FeatureGuideDialog(
            isFirstTime = !settings.hasSeenFeatureGuide,
            onDismiss = { vm.dismissFeatureGuide() },
        )
    }

    // Built-In In-App Auto-Updater Dialog (downloads & installs new signed releases right inside IronPulse!)
    if (showUpdateDialog) {
        AppUpdateDialog(
            state = appUpdateState,
            installedVersion = vm.installedVersionName,
            installedCode = vm.installedVersionCode,
            certPrefix = vm.installedCertPrefix,
            onCheckAgain = { vm.checkForAppUpdate(silent = false) },
            onDownloadAndInstall = { info -> vm.downloadAndInstallUpdate(info) },
            onInstallNow = { vm.installDownloadedUpdate() },
            onDismiss = { vm.dismissUpdateDialog() },
        )
    }
    }
}
