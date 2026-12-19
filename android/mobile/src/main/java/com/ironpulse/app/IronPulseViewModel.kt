package com.ironpulse.app

import android.app.Application
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ironpulse.app.data.AchievementBadge
import com.ironpulse.app.data.ActiveWorkoutBadge
import com.ironpulse.app.data.ActiveWorkoutWidgetCache
import com.ironpulse.app.data.AdaptiveExpenditureInsight
import com.ironpulse.app.data.AppUpdateInfo
import com.ironpulse.app.data.AppUpdateState
import com.ironpulse.app.data.AppUpdater
import com.ironpulse.app.data.BarcodeNormalizer
import com.ironpulse.app.data.BiometricsMergeEngine
import com.ironpulse.app.data.BiometricsSyncCoordinator
import com.ironpulse.app.data.CommunityProgramRepository
import com.ironpulse.app.data.DailyMacroSummary
import com.ironpulse.app.data.ExerciseRepository
import com.ironpulse.app.data.ExerciseSessionPoint
import com.ironpulse.app.data.FiveWeekProjection
import com.ironpulse.app.data.HealthConnectAvailability
import com.ironpulse.app.data.FoodServerSync
import com.ironpulse.app.data.HealthConnectSyncManager
import com.ironpulse.app.data.InstallLaunchResult
import com.ironpulse.app.data.LocalStore
import java.io.File
import com.ironpulse.app.data.NutritionEngine
import com.ironpulse.app.data.NutritionSync
import com.ironpulse.app.data.OpenFoodFactsClient
import com.ironpulse.app.data.PlanGenerator
import com.ironpulse.app.data.ProgressiveOverloadEngine
import com.ironpulse.app.data.RecoveryState
import com.ironpulse.app.data.RedditAllStarAnalytics
import com.ironpulse.app.data.StoreChange
import com.ironpulse.app.data.StoreSyncBus
import com.ironpulse.app.data.TrainingInsights
import com.ironpulse.app.data.WatchWorkoutStarter
import com.ironpulse.app.data.StreakStats
import com.ironpulse.app.data.StrengthLevelStatus
import com.ironpulse.app.data.WearSyncBridge
import com.ironpulse.app.data.WorkoutFactory
import com.ironpulse.app.data.WeightTrendPoint
import com.ironpulse.app.service.BiometricsSyncScheduler
import com.ironpulse.app.service.CustomReminderScheduler
import com.ironpulse.app.service.NutritionSyncScheduler
import com.ironpulse.app.service.RestTimerService
import com.ironpulse.app.widget.IronPulseWidgetUpdater
import com.ironpulse.shared.ActiveExerciseLog
import com.ironpulse.shared.AppSettings
import com.ironpulse.shared.BodyMeasurement
import com.ironpulse.shared.CommunityProgram
import com.ironpulse.shared.CompletedWorkout
import com.ironpulse.shared.CustomDailyReminder
import com.ironpulse.shared.DailyCheckIn
import com.ironpulse.shared.DailyMacroTargets
import com.ironpulse.shared.Exercise
import com.ironpulse.shared.FitbitAirSnapshot
import com.ironpulse.shared.FoodSource
import com.ironpulse.shared.LoggedSet
import com.ironpulse.shared.NutritionLogEntry
import com.ironpulse.shared.OverloadRecommendation
import com.ironpulse.shared.ProgressPhotoEntry
import com.ironpulse.shared.RoutineExercise
import com.ironpulse.shared.SavedCustomMeal
import com.ironpulse.shared.ScannedFoodProduct
import com.ironpulse.shared.SetType
import com.ironpulse.shared.UserRecipe
import com.ironpulse.shared.WatchBiometricsSnapshot
import com.ironpulse.shared.WearRoutines
import com.ironpulse.shared.WorkoutPlan
import com.ironpulse.shared.WorkoutRoutine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.UUID
import kotlin.math.roundToInt

@kotlinx.serialization.Serializable
data class ActiveWorkoutState(
    val isActive: Boolean = false,
    val routineId: String? = null,
    val workoutName: String = "",
    val startedAtEpochMs: Long = 0L,
    val elapsedSeconds: Int = 0,
    val exercises: List<ActiveExerciseLog> = emptyList(),
    val focusedExerciseIndex: Int = 0,
    val restRemainingSeconds: Int = 0,
    val restTotalSeconds: Int = 0,
    /** Wall-clock end of the current rest; remaining time is derived from it so it never drifts. */
    val restEndsAtEpochMs: Long = 0L,
    val restFinishedTrigger: Long = 0L,
    val liveHeartRate: Int? = null,
    val heartRateSamples: List<Int> = emptyList(),
) {
    val totalVolume: Double
        get() = exercises.sumOf { ex ->
            val mult = if (ex.isDumbbellDoubled) 2.0 else 1.0
            ex.sets.filter { it.completed && it.setType != SetType.WARMUP }
                .sumOf { it.weight * mult * it.reps }
        }

    val completedSetsCount: Int
        get() = exercises.sumOf { ex -> ex.sets.count { it.completed } }
}

class IronPulseViewModel(app: Application) : AndroidViewModel(app) {
    /**
     * File writes run on one background thread, in the order they were requested, so the screen
     * never waits on disk. The scope outlives the ViewModel so a queued write still lands.
     */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val writeScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + Dispatchers.IO.limitedParallelism(1),
    )
    @Volatile private var lastWrite: kotlinx.coroutines.Job? = null

    private fun persist(block: () -> Unit) {
        lastWrite = writeScope.launch {
            runCatching(block).onFailure { android.util.Log.e("IronPulse", "Background save failed", it) }
        }
    }

    /** The quick-log widget reads favourites and usual meals from disk, so it is redrawn after the save lands. */
    private fun persistThenRefreshQuickLog(block: () -> Unit) {
        val app = getApplication<Application>()
        persist {
            block()
            runCatching { IronPulseWidgetUpdater.refreshQuickLogWidgets(app) }
        }
    }

    /** Waits for queued writes; for code that reads the files straight after (backup, unit switch, tests). */
    internal fun flushWrites() {
        val job = lastWrite ?: return
        if (!job.isCompleted) kotlinx.coroutines.runBlocking { job.join() }
    }


    private val repo = ExerciseRepository(app)
    private val programRepo = CommunityProgramRepository(app)
    private val store = LocalStore(app)
    private val foodClient = OpenFoodFactsClient()

    private val bundledExercises: List<Exercise> = repo.loadBundled()
    private val _customExercises = MutableStateFlow(store.loadCustomExercises())

    private val _allExercises = MutableStateFlow(
        (bundledExercises + _customExercises.value).sortedBy { it.name }
    )
    val allExercises: StateFlow<List<Exercise>> = _allExercises.asStateFlow()

    val cardioExerciseIds: StateFlow<Set<String>> = _allExercises
        .map { all -> all.filter { com.ironpulse.app.data.TrainingInsights.isCardio(it) }.map { it.id }.toSet() }
        .stateIn(
            viewModelScope,
            kotlinx.coroutines.flow.SharingStarted.Eagerly,
            _allExercises.value.filter { com.ironpulse.app.data.TrainingInsights.isCardio(it) }.map { it.id }.toSet(),
        )

    private val _communityPrograms = MutableStateFlow(programRepo.loadBundled())
    val communityPrograms: StateFlow<List<CommunityProgram>> = _communityPrograms.asStateFlow()

    private val _settings = MutableStateFlow(store.loadSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _activePlan = MutableStateFlow(
        store.loadActivePlan() ?: programRepo.adoptProgram(
            programRepo.loadBundled().firstOrNull { it.id == "classic_bro_split_5day" }
                ?: programRepo.loadBundled().first()
        ).also { plan -> persist { store.saveActivePlan(plan) } }
    )
    val activePlan: StateFlow<WorkoutPlan?> = _activePlan.asStateFlow()

    private val _history = MutableStateFlow(store.loadHistory())
    val history: StateFlow<List<CompletedWorkout>> = _history.asStateFlow()

    private val _measurements = MutableStateFlow(store.loadMeasurements())
    val measurements: StateFlow<List<BodyMeasurement>> = _measurements.asStateFlow()

    private val _checkIns = MutableStateFlow(store.loadCheckIns())
    val checkIns: StateFlow<List<DailyCheckIn>> = _checkIns.asStateFlow()

    private val _nutritionLogs = MutableStateFlow(store.loadNutritionLogs())
    val nutritionLogs: StateFlow<List<NutritionLogEntry>> = _nutritionLogs.asStateFlow()

    private val _recentFoods = MutableStateFlow(store.loadRecentFoods())
    val recentFoods: StateFlow<List<ScannedFoodProduct>> = _recentFoods.asStateFlow()

    private val _customBarcodedFoods = MutableStateFlow(store.loadCustomBarcodedFoods())
    val customBarcodedFoods: StateFlow<List<ScannedFoodProduct>> = _customBarcodedFoods.asStateFlow()

    private val _barcodeCache = MutableStateFlow(store.loadBarcodeCache())
    val barcodeCache: StateFlow<List<ScannedFoodProduct>> = _barcodeCache.asStateFlow()

    private val _barcodeApiStatus = MutableStateFlow<String?>(null)
    val barcodeApiStatus: StateFlow<String?> = _barcodeApiStatus.asStateFlow()

    private val _customMeals = MutableStateFlow(store.loadCustomMeals())
    val customMeals: StateFlow<List<SavedCustomMeal>> = _customMeals.asStateFlow()

    private val _favoriteFoods = MutableStateFlow(store.loadFavoriteFoods())
    val favoriteFoods: StateFlow<List<ScannedFoodProduct>> = _favoriteFoods.asStateFlow()

    private val _userRecipes = MutableStateFlow(store.loadUserRecipes())
    val userRecipes: StateFlow<List<UserRecipe>> = _userRecipes.asStateFlow()

    private val _progressPhotos = MutableStateFlow(store.loadProgressPhotos())
    val progressPhotos: StateFlow<List<ProgressPhotoEntry>> = _progressPhotos.asStateFlow()

    private val _latestPrBanner = MutableStateFlow<String?>(null)
    val latestPrBanner: StateFlow<String?> = _latestPrBanner.asStateFlow()

    private val _showFeatureGuide = MutableStateFlow(false)
    val showFeatureGuide: StateFlow<Boolean> = _showFeatureGuide.asStateFlow()

    private val _swapFeedbackBanner = MutableStateFlow<String?>(null)
    val swapFeedbackBanner: StateFlow<String?> = _swapFeedbackBanner.asStateFlow()

    private val _appUpdateState = MutableStateFlow<AppUpdateState>(AppUpdateState.Idle)
    val appUpdateState: StateFlow<AppUpdateState> = _appUpdateState.asStateFlow()

    private val _showUpdateDialog = MutableStateFlow(false)
    val showUpdateDialog: StateFlow<Boolean> = _showUpdateDialog.asStateFlow()

    val installedVersionName: String = AppUpdater.installedVersionName(app)
    val installedVersionCode: Long = AppUpdater.installedVersionCode(app)
    val installedCertPrefix: String = AppUpdater.installedCertShortSha256(app)

    private val _workout = MutableStateFlow(ActiveWorkoutState())
    val workout: StateFlow<ActiveWorkoutState> = _workout.asStateFlow()

    private val _lastFinishedSummary = MutableStateFlow<CompletedWorkout?>(null)
    val lastFinishedSummary: StateFlow<CompletedWorkout?> = _lastFinishedSummary.asStateFlow()

    private val _connectedWatch = MutableStateFlow<String?>(null)
    val connectedWatch: StateFlow<String?> = _connectedWatch.asStateFlow()

    private val _syncMessage = MutableStateFlow<String?>(null)
    val syncMessage: StateFlow<String?> = _syncMessage.asStateFlow()

    private val _fitbitSnapshot = MutableStateFlow(store.loadFitbitSnapshot())
    val fitbitSnapshot: StateFlow<FitbitAirSnapshot?> = _fitbitSnapshot.asStateFlow()

    private val _fitbitStatus = MutableStateFlow<String?>(null)
    val fitbitStatus: StateFlow<String?> = _fitbitStatus.asStateFlow()

    private val _dailyReminders = MutableStateFlow(store.loadDailyReminders())
    val dailyReminders: StateFlow<List<CustomDailyReminder>> = _dailyReminders.asStateFlow()

    private val _biometricHistory = MutableStateFlow(store.loadBiometricHistory())
    val biometricHistory: StateFlow<List<FitbitAirSnapshot>> = _biometricHistory.asStateFlow()

    private val _healthConnectAvailability = MutableStateFlow(HealthConnectSyncManager.checkAvailability(app))
    val healthConnectAvailability: StateFlow<HealthConnectAvailability> = _healthConnectAvailability.asStateFlow()

    private val _healthConnectGranted = MutableStateFlow(false)
    val healthConnectGranted: StateFlow<Boolean> = _healthConnectGranted.asStateFlow()

    /** Health Connect permissions that are still off, by name. Null until it has been checked. */
    private val _healthConnectMissing = MutableStateFlow<List<String>?>(null)
    val healthConnectMissing: StateFlow<List<String>?> = _healthConnectMissing.asStateFlow()

    // "Allow everything": for a while after the button is tapped, each of IronPulse's own Health
    // Connect switches is turned on once as soon as its permission is granted, including when the
    // user allows it on Health Connect's own page and comes back.
    private var allowAllUntilMs = 0L
    private val allowAllDone = mutableSetOf<String>()

    private val _biometricsSyncing = MutableStateFlow(false)
    val biometricsSyncing: StateFlow<Boolean> = _biometricsSyncing.asStateFlow()

    private val _biometricsSyncStatus = MutableStateFlow<String?>(null)
    val biometricsSyncStatus: StateFlow<String?> = _biometricsSyncStatus.asStateFlow()

    private var elapsedJob: Job? = null
    private var restJob: Job? = null
    private var updateDownloadJob: Job? = null
    private var barcodeApiTestJob: Job? = null
    private var biometricsSyncJob: Job? = null
    private var foodSyncJob: Job? = null

    private val _foodSyncStatus = MutableStateFlow<String?>(null)
    val foodSyncStatus: StateFlow<String?> = _foodSyncStatus.asStateFlow()

    @Volatile
    private var lastIdleHrPersistMs: Long = 0L

    @Volatile
    private var lastAutoBiometricsSyncMs: Long = 0L

    private val wearBridge = WearSyncBridge(
        context = app,
        scope = viewModelScope,
        onCompleteSetFromWatch = { weight, reps, setId -> completeSetFromWatch(weight, reps, setId) },
        onAdjustRestFromWatch = { delta -> adjustRestTimer(delta) },
        onSkipRestFromWatch = { skipRestTimer() },
        onNextExerciseFromWatch = { focusNextExercise() },
        onFinishWorkoutFromWatch = { finishAndSaveWorkout() },
        onHeartRateFromWatch = { bpm ->
            _workout.update {
                if (!it.isActive) it
                else it.copy(liveHeartRate = bpm, heartRateSamples = it.heartRateSamples + bpm)
            }
            val now = System.currentTimeMillis()
            if (bpm in 25..240 && now - lastIdleHrPersistMs >= 15_000L) {
                lastIdleHrPersistMs = now
                val watchSnap = WatchBiometricsSnapshot(
                    dateStr = todayDateKey(),
                    deviceName = _connectedWatch.value ?: "Wear OS Watch",
                    heartRateBpm = bpm,
                    syncedAtEpochMs = now,
                )
                persistWatchTelemetryAsync(watchSnap)
            }
        },
        onWatchTelemetry = { watch -> handleWatchTelemetry(watch) },
        onStartRoutineFromWatch = { routineId -> startRoutineFromWatch(routineId) },
    )

    /** While this ViewModel is alive, watch "start routine" commands that reach the background service come here. */
    private val watchStartHost = object : WatchWorkoutStarter.Host {
        override fun startRoutineFromWatch(routineId: String) = this@IronPulseViewModel.startRoutineFromWatch(routineId)
    }

    init {
        // Before the restore below: a start the background service is writing right now is then
        // either finished (and restored here) or routed to this ViewModel, never lost between the two.
        WatchWorkoutStarter.attachHost(watchStartHost)
        com.ironpulse.app.service.WatchStartNotifier.cancel(getApplication())
        restoreActiveWorkout()
        persistActiveWorkoutOnChange()
        // "+15s" / "Skip rest" on the rest-timer notification.
        viewModelScope.launch {
            com.ironpulse.app.service.RestTimerBus.commands.collect { command ->
                when (command) {
                    com.ironpulse.app.service.RestTimerCommand.ADD_15 -> adjustRestTimer(15)
                    com.ironpulse.app.service.RestTimerCommand.SKIP -> skipRestTimer()
                }
            }
        }
        wearBridge.startListening()
        publishRoutinesToWatchOnChange()
        refreshConnectedWatch()
        migrateFoodSourceOnce()
        val s = _settings.value

        runCatching { BiometricsSyncScheduler.schedulePeriodic(app, s.biometricsAutoSyncEnabled) }
        runCatching { NutritionSyncScheduler.schedulePeriodic(app, s.foodImportEnabled()) }
        runCatching { com.ironpulse.app.service.CoachNotificationsScheduler.schedule(app, s.coachNotificationsWanted()) }
        runCatching { CustomReminderScheduler.rescheduleAll(app, _dailyReminders.value) }
        refreshHealthConnectState()

        viewModelScope.launch {
            StoreSyncBus.changes.collect { change ->
                when (change) {
                    StoreChange.SETTINGS -> _settings.value = store.loadSettings()
                    StoreChange.REMINDERS -> _dailyReminders.value = store.loadDailyReminders()
                    StoreChange.BIOMETRICS -> {
                        _fitbitSnapshot.value = store.loadFitbitSnapshot()
                        _biometricHistory.value = store.loadBiometricHistory()
                    }
                    StoreChange.MEASUREMENTS -> _measurements.value = store.loadMeasurements()
                    StoreChange.NUTRITION -> _nutritionLogs.value = store.loadNutritionLogs()
                    StoreChange.WORKOUT -> _history.value = store.loadHistory()
                }
            }
        }

        // Automatically check GitHub Releases for newer signed versions on app launch
        checkForAppUpdate(silent = true)
        // Food logged on the website since last time, and anything not yet uploaded
        scheduleFoodServerSync(delayMs = 3_000L)
    }

    private fun handleWatchTelemetry(watch: WatchBiometricsSnapshot) {
        val bpm = watch.heartRateBpm?.takeIf { it in 25..240 }
        if (bpm != null) {
            lastIdleHrPersistMs = System.currentTimeMillis()
            _workout.update {
                if (!it.isActive) it
                else it.copy(liveHeartRate = bpm)
            }
        }
        persistWatchTelemetryAsync(watch)
    }

    private fun persistWatchTelemetryAsync(watch: WatchBiometricsSnapshot) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val merged = BiometricsMergeEngine.fromWatchTelemetry(watch, _fitbitSnapshot.value)
                val (saved, history) = store.saveBiometricSnapshotAtomic(merged)
                _fitbitSnapshot.value = saved
                _biometricHistory.value = history
                val app = getApplication<Application>()
                runCatching {
                    IronPulseWidgetUpdater.refreshBiometricsWidgets(app)
                    IronPulseWidgetUpdater.refreshMacrosWidgets(app)
                }
            }
        }
    }

    /**
     * Reloads store files that widgets, background WorkManager jobs or the Wear listener may have
     * updated while the app was backgrounded, refreshes Health Connect status, and triggers a
     * debounced biometrics auto-sync (at most once every 5 minutes).
     */
    fun reloadExternalChanges() {
        _settings.value = store.loadSettings()
        _dailyReminders.value = store.loadDailyReminders()
        _fitbitSnapshot.value = store.loadFitbitSnapshot()
        _biometricHistory.value = store.loadBiometricHistory()
        _measurements.value = store.loadMeasurements()
        _nutritionLogs.value = store.loadNutritionLogs()
        refreshHealthConnectState()

        val s = _settings.value
        if (s.foodImportEnabled()) syncFoodDiary(silent = true)
        val now = System.currentTimeMillis()
        if (s.biometricsAutoSyncEnabled && now - lastAutoBiometricsSyncMs >= AUTO_BIOMETRICS_SYNC_DEBOUNCE_MS) {
            lastAutoBiometricsSyncMs = now
            runBiometricsSync(triggerWatchPull = true, silent = true)
        }
    }

    fun openUpdateDialog() {
        _showUpdateDialog.value = true
        val cur = _appUpdateState.value
        if (cur is AppUpdateState.Idle || cur is AppUpdateState.Error || cur is AppUpdateState.UpToDate) {
            checkForAppUpdate(silent = false)
        }
    }

    fun dismissUpdateDialog() {
        _showUpdateDialog.value = false
    }

    fun checkForAppUpdate(silent: Boolean = false) {
        val current = _appUpdateState.value
        if (current is AppUpdateState.Downloading) return
        viewModelScope.launch {
            if (!silent) _appUpdateState.value = AppUpdateState.Checking
            val res = AppUpdater.checkForUpdate(installedVersionName)
            res.onSuccess { info ->
                if (info != null) {
                    _appUpdateState.value = AppUpdateState.Available(info)
                } else if (!silent) {
                    _appUpdateState.value = AppUpdateState.UpToDate(installedVersionName)
                }
            }.onFailure { err ->
                if (!silent) {
                    _appUpdateState.value = AppUpdateState.Error(err.message ?: "Update check failed")
                }
            }
        }
    }

    fun downloadAndInstallUpdate(info: AppUpdateInfo) {
        if (updateDownloadJob?.isActive == true) return
        updateDownloadJob = viewModelScope.launch {
            _appUpdateState.value = AppUpdateState.Downloading(info, 0L, info.apkSizeBytes)
            val res = AppUpdater.downloadApk(
                context = getApplication(),
                info = info,
                onProgress = { read, total ->
                    _appUpdateState.value = AppUpdateState.Downloading(info, read, total)
                },
            )
            res.onSuccess { file ->
                val launch = AppUpdater.launchApkInstaller(getApplication(), file)
                _appUpdateState.value = AppUpdateState.ReadyToInstall(
                    info = info,
                    apkFilePath = file.absolutePath,
                    needsUnknownSourcesPermission = launch == InstallLaunchResult.OPENED_PERMISSION_SETTINGS,
                )
                if (launch == InstallLaunchResult.FAILED) {
                    _appUpdateState.value = AppUpdateState.Error("Could not launch Android installer for downloaded update.")
                }
            }.onFailure { err ->
                _appUpdateState.value = AppUpdateState.Error(err.message ?: "Update download failed")
            }
        }
    }

    fun installDownloadedUpdate() {
        val cur = _appUpdateState.value as? AppUpdateState.ReadyToInstall ?: return
        val file = File(cur.apkFilePath)
        if (!file.exists()) {
            _appUpdateState.value = AppUpdateState.Available(cur.info)
            return
        }
        val launch = AppUpdater.launchApkInstaller(getApplication(), file)
        when (launch) {
            InstallLaunchResult.LAUNCHED_INSTALLER -> {
                _appUpdateState.value = cur.copy(needsUnknownSourcesPermission = false)
            }
            InstallLaunchResult.OPENED_PERMISSION_SETTINGS -> {
                _appUpdateState.value = cur.copy(needsUnknownSourcesPermission = true)
            }
            InstallLaunchResult.FAILED -> {
                _appUpdateState.value = AppUpdateState.Error("Could not open Android package installer.")
            }
        }
    }

    fun exerciseByIdMap(): Map<String, Exercise> = _allExercises.value.associateBy { it.id }

    fun muscleGroups(): List<String> = repo.allMuscleGroups(_allExercises.value)
    fun equipmentList(): List<String> = repo.allEquipment(_allExercises.value)
    fun categories(): List<String> = repo.allCategories(_allExercises.value)

    fun refreshConnectedWatch() {
        viewModelScope.launch {
            _connectedWatch.value = wearBridge.checkConnectedWatchName()
        }
    }

    /** Boostcamp-inspired: sort exercise library with most frequently used exercises at the top! */
    fun frequentlyUsedExerciseCounts(): Map<String, Int> =
        _history.value
            .flatMap { it.exercises }
            .groupingBy { it.exerciseId }
            .eachCount()

    fun searchExercises(
        query: String,
        muscle: String?,
        equipment: String?,
        category: String?,
        onlyFavorites: Boolean = false,
    ): List<Exercise> {
        val freq = frequentlyUsedExerciseCounts()
        return repo.search(
            allExercises = _allExercises.value,
            query = query,
            muscle = muscle,
            equipment = equipment,
            category = category,
            onlyFavorites = onlyFavorites,
            favoriteIds = _settings.value.favoriteExerciseIds.toSet(),
        ).sortedWith(compareByDescending<Exercise> { freq[it.id] ?: 0 }.thenBy { it.name })
    }

    fun resolveExercise(exerciseId: String, exerciseName: String = ""): Exercise {
        val all = _allExercises.value
        all.firstOrNull { it.id == exerciseId }?.let { return it }
        if (exerciseName.isNotBlank()) {
            all.firstOrNull { it.name.equals(exerciseName, ignoreCase = true) }?.let { return it }
            all.firstOrNull { it.name.contains(exerciseName, ignoreCase = true) }?.let { return it }
        }
        return Exercise(
            id = exerciseId,
            name = exerciseName.ifBlank { exerciseId.replace("_", " ") },
        )
    }

    fun alternativesFor(exerciseId: String, exerciseName: String = ""): List<Exercise> {
        val all = _allExercises.value
        val ex = all.firstOrNull { it.id == exerciseId }
            ?: if (exerciseName.isNotBlank()) all.firstOrNull { it.name.equals(exerciseName, ignoreCase = true) } else null
        return repo.alternativesFor(ex, all, limit = 200)
    }

    fun completeOnboarding(
        name: String,
        age: Int?,
        heightCm: Int? = null,
        gender: String = "male",
        weightUnit: String,
        currentWeight: Double?,
        goalWeight: Double?,
        fitnessGoal: String,
        daysPerWeek: Int,
        equipmentProfile: String,
        experienceLevel: String,
        autoBuildPlan: Boolean,
    ) {
        val safeDays = daysPerWeek.coerceIn(2, 6)
        // Re-running setup with the other unit must convert logged weights, not just relabel them.
        if (!_settings.value.weightUnit.equals(weightUnit, ignoreCase = true)) setWeightUnit(weightUnit)
        updateSettings { s ->
            s.copy(
                hasCompletedOnboarding = true,
                username = name.ifBlank { s.username },
                userAge = age,
                userHeightCm = heightCm ?: s.userHeightCm,
                userGender = gender,
                weightUnit = weightUnit,
                startingBodyWeight = currentWeight ?: s.startingBodyWeight,
                goalBodyWeight = goalWeight ?: s.goalBodyWeight,
                fitnessGoal = fitnessGoal,
                experienceLevel = experienceLevel,
                weeklyWorkoutGoal = safeDays,
                // Bar weight is kept in the current unit (the name predates lb support)
                barWeightKg = if (weightUnit == "lb") 45.0 else 20.0,
            )
        }
        if (currentWeight != null && currentWeight > 0.0) {
            logMeasurement(bodyWeight = currentWeight, notes = "Starting weight (profile setup)")
        }
        if (autoBuildPlan) {
            val trainingDays = when (safeDays) {
                2 -> listOf("TUE", "FRI")
                3 -> listOf("MON", "WED", "FRI")
                4 -> listOf("MON", "TUE", "THU", "FRI")
                5 -> listOf("MON", "TUE", "WED", "THU", "FRI")
                else -> listOf("MON", "TUE", "WED", "THU", "FRI", "SAT")
            }
            generateAndSavePlan(
                goal = fitnessGoal,
                splitType = "auto",
                trainingDays = trainingDays,
                equipmentProfile = equipmentProfile,
                experienceLevel = experienceLevel,
            )
        }
        // Automatically show the full App Feature Guide right after first-time registration/setup
        _showFeatureGuide.value = true
    }

    fun skipOnboarding() {
        updateSettings { it.copy(hasCompletedOnboarding = true) }
        if (!_settings.value.hasSeenFeatureGuide) {
            _showFeatureGuide.value = true
        }
    }

    fun resetOnboarding() {
        updateSettings { it.copy(hasCompletedOnboarding = false) }
    }

    fun openFeatureGuide() {
        _showFeatureGuide.value = true
    }

    fun dismissFeatureGuide() {
        _showFeatureGuide.value = false
        if (!_settings.value.hasSeenFeatureGuide) {
            updateSettings { it.copy(hasSeenFeatureGuide = true) }
        }
    }

    fun dismissSwapBanner() {
        _swapFeedbackBanner.value = null
    }

    // ==================== UNIFIED NUTRITION, BARCODE & REDDIT ALL-STARS ====================

    fun dailyMacroTargets(): DailyMacroTargets =
        com.ironpulse.app.data.DailyTargets.compute(
            settings = _settings.value,
            measurements = _measurements.value,
            nutritionLogs = _nutritionLogs.value,
            biometricsHistory = _biometricHistory.value,
            plan = _activePlan.value,
            isTrainingDay = _workout.value.isActive || todayRoutine() != null,
            biometrics = _fitbitSnapshot.value,
        )

    /** Hard sets per muscle over the last 7 days, lowest first. */
    fun muscleVolumes(): List<com.ironpulse.app.data.MuscleVolume> =
        com.ironpulse.app.data.TrainingInsights.setsPerMuscle(_history.value)

    /** Muscles the active plan trains that got under 10 hard sets this week. */
    fun lowPlanMuscles(): List<String> {
        val plan = _activePlan.value ?: return emptyList()
        val trained = plan.routines.flatMap { r ->
            r.exercises.flatMap { resolveExercise(it.exerciseId, it.exerciseName).primaryMuscles }
        }.map { it.trim().lowercase() }.toSet()
        val volumes = muscleVolumes().associateBy { it.muscle }
        return trained.filter { (volumes[it]?.sets ?: 0) < com.ironpulse.app.data.MuscleVolume.LOW_SETS }.sorted()
    }

    fun weeklyReview(): com.ironpulse.app.data.WeeklyReview {
        val t = dailyMacroTargets()
        return com.ironpulse.app.data.TrainingInsights.weeklyReview(
            history = _history.value,
            measurements = _measurements.value,
            nutritionLogs = _nutritionLogs.value,
            plan = _activePlan.value,
            targetCalories = t.targetCalories,
            targetProteinGrams = t.targetProteinGrams,
            fitnessGoal = _settings.value.fitnessGoal,
        )
    }

    /** The refuel prompt shown after a workout, or null when it's turned off. */
    fun postWorkoutFuelHint(): String? {
        if (!_settings.value.postWorkoutFuelEnabled) return null
        return com.ironpulse.app.data.CoachMessages.postWorkoutFuel(
            targetProtein = dailyMacroTargets().targetProteinGrams,
            proteinEatenToday = todayMacroSummary().proteinGrams,
        )
    }

    fun todayDateKey(): String = LocalDate.now().toString()

    /**
     * Food logging now lives in IronPulse by default. An install still set to MyFitnessPal whose
     * import never delivered a single meal is switched over once; a working import is left alone.
     */
    private fun migrateFoodSourceOnce() {
        val current = _settings.value
        if (current.foodSourceMigrated) return
        // Settings saved before the food-source setting existed don't name it, and those installs
        // were importing from MyFitnessPal: don't let the new default switch a working import off.
        val savedSource = if (store.savedSettingsHaveKey("foodSource") == false) FoodSource.MYFITNESSPAL else current.foodSource
        val source = chooseFoodSourceOnUpgrade(savedSource, _nutritionLogs.value)
        // Written straight away and merged into the saved file. A queued save of this snapshot
        // would overwrite any setting changed before the background writer got to it.
        _settings.value = store.updateSettingsAtomic { it.copy(foodSourceMigrated = true, foodSource = source) }
    }

    fun todayNutritionEntries(): List<NutritionLogEntry> {
        val key = todayDateKey()
        return _nutritionLogs.value.filter { it.dateKey == key }
    }

    fun todayMacroSummary(): DailyMacroSummary =
        NutritionEngine.summarizeDay(_nutritionLogs.value, todayDateKey())

    fun todayWaterMl(): Int = _settings.value.dailyWaterMlByDate[todayDateKey()] ?: 0

    fun nutritionEntriesFor(dateKey: String): List<NutritionLogEntry> =
        _nutritionLogs.value.filter { it.dateKey == dateKey }

    fun macroSummaryFor(dateKey: String): DailyMacroSummary =
        NutritionEngine.summarizeDay(_nutritionLogs.value, dateKey)

    fun waterMlFor(dateKey: String): Int = _settings.value.dailyWaterMlByDate[dateKey] ?: 0

    fun weeklyNutritionStats(endDateKey: String = todayDateKey()): com.ironpulse.app.data.WeeklyNutritionStats {
        val t = dailyMacroTargets()
        return NutritionEngine.weeklyStats(_nutritionLogs.value, endDateKey, t.targetCalories, t.targetProteinGrams)
    }

    fun addWaterMl(deltaMl: Int, dateKey: String = todayDateKey()) {
        val (updated, newMl) = store.addWaterMlAtomic(deltaMl, dateKey)
        _settings.value = updated
        runCatching { IronPulseWidgetUpdater.refreshWaterWidgets(getApplication()) }
        if (updated.writeFoodToHealthConnect) {
            val app = getApplication<Application>()
            // Stamped at tap time so a slower, older write can never replace a newer total.
            val version = System.currentTimeMillis()
            viewModelScope.launch(Dispatchers.IO) { HealthConnectSyncManager.writeWaterTotal(app, dateKey, newMl, version) }
        }
    }

    /** MacroFactor: EMA True Weight Trend points. */
    fun weightTrendPoints(): List<WeightTrendPoint> =
        RedditAllStarAnalytics.computeWeightTrend(_measurements.value)

    /** MacroFactor: Adaptive Expenditure (Dynamic TDEE) Weekly Diet Coach Check-In. */
    fun adaptiveExpenditure(): AdaptiveExpenditureInsight =
        RedditAllStarAnalytics.computeAdaptiveExpenditure(
            settings = _settings.value,
            measurements = _measurements.value,
            nutritionLogs = _nutritionLogs.value,
            biometricsHistory = _biometricHistory.value,
        )

    /** Apply the MacroFactor adaptive calorie target in 1 tap. */
    /** Turns on the adaptive target: it keeps following the weight trend instead of freezing [newCalories]. */
    @Suppress("UNUSED_PARAMETER")
    fun applyAdaptiveCalorieTarget(newCalories: Int) {
        updateSettings { it.copy(customCalorieTarget = null, adaptiveAutoUpdate = true) }
    }

    fun setAdaptiveAutoUpdate(enabled: Boolean) {
        updateSettings { it.copy(adaptiveAutoUpdate = enabled) }
    }

    fun setTrainingDayCarbCycling(enabled: Boolean) {
        updateSettings { it.copy(trainingDayCarbCycling = enabled) }
    }

    /** MyFitnessPal: 5-week projected weight ("If every day were like today..."). */
    fun fiveWeekProjection(): FiveWeekProjection? {
        val adaptive = adaptiveExpenditure()
        val weight = adaptive.trueTrendWeight
            ?: _measurements.value.firstOrNull { it.bodyWeight != null }?.bodyWeight
            ?: _settings.value.startingBodyWeight
        val todayCals = todayMacroSummary().calories
        return RedditAllStarAnalytics.projectWeightIn5Weeks(
            currentWeight = weight,
            todayCalories = todayCals,
            estimatedTdee = adaptive.estimatedRealTdee,
            weightUnit = _settings.value.weightUnit,
        )
    }

    /** Hevy / StrengthLevel: Strength tier rankings + All-Time vs Annual PRs. */
    fun strengthLevelStatuses(): List<StrengthLevelStatus> {
        val weight = _measurements.value.firstOrNull { it.bodyWeight != null }?.bodyWeight
            ?: _settings.value.startingBodyWeight
        return RedditAllStarAnalytics.evaluateStrengthLevels(
            history = _history.value,
            bodyWeight = weight,
            weightUnit = _settings.value.weightUnit,
            gender = _settings.value.userGender,
        )
    }

    /** MyFitnessPal / MacroFactor: Copy yesterday's logged meals into today in 1 tap! */
    fun copyYesterdaysMeals(slotFilter: String? = null, dateKey: String = todayDateKey()): Int {
        val today = dateKey
        val yesterday = (runCatching { LocalDate.parse(dateKey) }.getOrNull() ?: LocalDate.now()).minusDays(1).toString()
        val source = _nutritionLogs.value.filter {
            it.dateKey == yesterday && (slotFilter == null || it.mealSlot.equals(slotFilter, ignoreCase = true))
        }
        if (source.isEmpty()) return 0
        val copied = source.map { item ->
            item.copy(
                id = UUID.randomUUID().toString(),
                dateKey = today,
                loggedAtEpochMs = System.currentTimeMillis(),
            )
        }
        _nutritionLogs.value = store.updateNutritionLogs { current -> copied + current }
        afterFoodChange(added = copied)
        return copied.size
    }

    /** Cronometer / MFP: Save any today's meal slot as a 1-tap reusable Custom Meal ("My Usuals"). */
    fun saveSlotAsCustomMeal(name: String, slot: String, dateKey: String = todayDateKey()): Boolean {
        val items = nutritionEntriesFor(dateKey).filter { it.mealSlot.equals(slot, ignoreCase = true) }
        if (items.isEmpty()) return false
        val meal = SavedCustomMeal(
            id = UUID.randomUUID().toString(),
            name = name.trim().ifBlank { "My ${slot.replaceFirstChar { it.uppercase() }}" },
            items = items,
            createdAtEpochMs = System.currentTimeMillis(),
        )
        val next = (listOf(meal) + _customMeals.value).take(30)
        _customMeals.value = next
        persistThenRefreshQuickLog { store.saveCustomMeals(next) }
        return true
    }

    fun logCustomMeal(meal: SavedCustomMeal, targetSlot: String, dateKey: String = todayDateKey()) {
        val today = dateKey
        val entries = meal.items.map { item ->
            item.copy(
                id = UUID.randomUUID().toString(),
                dateKey = today,
                mealSlot = targetSlot.lowercase(),
                source = "custom_meal",
                loggedAtEpochMs = System.currentTimeMillis(),
            )
        }
        _nutritionLogs.value = store.updateNutritionLogs { current -> entries + current }
        afterFoodChange(added = entries)
    }

    fun deleteCustomMeal(mealId: String) {
        val next = _customMeals.value.filterNot { it.id == mealId }
        _customMeals.value = next
        persistThenRefreshQuickLog { store.saveCustomMeals(next) }
    }

    /** Hevy / LoseIt: Save a private timestamped Progress Photo inside Body Tracker. */
    fun addProgressPhoto(uri: android.net.Uri, note: String = "") {
        val path = store.copyPhotoToInternal(uri) ?: return
        val latestW = _measurements.value.firstOrNull { it.bodyWeight != null }?.bodyWeight
            ?: _settings.value.startingBodyWeight
        val entry = ProgressPhotoEntry(
            id = UUID.randomUUID().toString(),
            dateEpochMs = System.currentTimeMillis(),
            filePath = path,
            bodyWeight = latestW,
            note = note.trim(),
        )
        val next = (listOf(entry) + _progressPhotos.value).take(60)
        _progressPhotos.value = next
        persist { store.saveProgressPhotos(next) }
    }

    fun deleteProgressPhoto(photoId: String) {
        val removed = _progressPhotos.value.firstOrNull { it.id == photoId }
        removed?.let { runCatching { java.io.File(it.filePath).delete() } }
        val next = _progressPhotos.value.filterNot { it.id == photoId }
        _progressPhotos.value = next
        persist { store.saveProgressPhotos(next) }
    }

    suspend fun lookupFoodBarcode(
        barcode: String,
        onStageUpdate: ((String) -> Unit)? = null,
    ): Result<ScannedFoodProduct> {
        val res = foodClient.lookupBarcode(
            barcode = barcode,
            settings = _settings.value,
            personalVault = _customBarcodedFoods.value,
            localCache = _barcodeCache.value,
            onStageUpdate = onStageUpdate,
        )
        res.onSuccess { product ->
            if (!product.needsMacros && BarcodeNormalizer.cleanDigits(product.barcode).length >= 6) {
                cacheBarcodedProduct(product)
            }
        }
        return res
    }

    suspend fun searchFoodProducts(query: String): Result<List<ScannedFoodProduct>> =
        foodClient.searchFoods(
            query = query,
            settings = _settings.value,
            personalVault = _customBarcodedFoods.value,
        )

    private val _foodAddOns = MutableStateFlow(com.ironpulse.app.data.FoodAddOns())
    val foodAddOns: StateFlow<com.ironpulse.app.data.FoodAddOns> = _foodAddOns.asStateFlow()
    private var foodAddOnsCheckedAtMs = 0L

    /** Asks the server which FatSecret extras the keys allow; at most once every 10 minutes. */
    fun refreshFoodAddOns() {
        val now = System.currentTimeMillis()
        if (now - foodAddOnsCheckedAtMs < 10 * 60_000L) return
        foodAddOnsCheckedAtMs = now
        viewModelScope.launch {
            val found = foodClient.foodAddOns(_settings.value)
            _foodAddOns.value = found
            // Nothing offered may just mean offline or not signed in yet: ask again next time.
            if (!found.suggestions && !found.describe && !found.photo) foodAddOnsCheckedAtMs = 0L
        }
    }

    suspend fun autocompleteFoods(query: String): List<String> =
        foodClient.autocompleteFoods(query, _settings.value)

    suspend fun describeMeal(text: String): Result<List<Pair<ScannedFoodProduct, Double>>> =
        foodClient.describeMeal(text, _settings.value)

    suspend fun recogniseMealPhoto(imageB64: String): Result<List<Pair<ScannedFoodProduct, Double>>> =
        foodClient.recogniseMealPhoto(imageB64, _settings.value)

    private fun cacheBarcodedProduct(product: ScannedFoodProduct) {
        runCatching {
            val cleanProd = sanitizeProduct(product).copy(
                sourceDatabase = product.sourceDatabase.removePrefix("Cached • "),
            )
            val next = (listOf(cleanProd) + _barcodeCache.value.filterNot {
                BarcodeNormalizer.matchesSameGtin(it.barcode, cleanProd.barcode)
            }).take(300)
            _barcodeCache.value = next
            persist { store.saveBarcodeCache(_barcodeCache.value) }
        }
    }

    fun saveCustomBarcodedFood(product: ScannedFoodProduct) {
        val saved = sanitizeProduct(product).copy(
            sourceDatabase = "My Vault",
            needsMacros = false,
        )
        val savedDigits = BarcodeNormalizer.cleanDigits(saved.barcode)
        val next = (listOf(saved) + _customBarcodedFoods.value.filterNot {
            val existingDigits = BarcodeNormalizer.cleanDigits(it.barcode)
            if (savedDigits.length >= 6 && existingDigits.length >= 6) {
                BarcodeNormalizer.matchesSameGtin(it.barcode, saved.barcode)
            } else {
                it.name.equals(saved.name, ignoreCase = true) && it.brand.equals(saved.brand, ignoreCase = true)
            }
        }).take(250)
        _customBarcodedFoods.value = next
        persist { store.saveCustomBarcodedFoods(next) }
        if (savedDigits.length >= 6) {
            cacheBarcodedProduct(saved)
        }
    }

    fun deleteCustomBarcodedFood(barcodeOrName: String) {
        val (nextVault, nextCache) = evictFromVaultAndCache(
            barcodeOrName = barcodeOrName,
            vault = _customBarcodedFoods.value,
            cache = _barcodeCache.value,
        )
        _customBarcodedFoods.value = nextVault
        persist { store.saveCustomBarcodedFoods(nextVault) }
        if (nextCache.size != _barcodeCache.value.size) {
            _barcodeCache.value = nextCache
            persist { store.saveBarcodeCache(nextCache) }
        }
    }

    fun logScanBasket(
        items: List<Pair<ScannedFoodProduct, Double>>,
        mealSlot: String,
        dateKey: String = todayDateKey(),
        source: String = "barcode",
    ) {
        if (items.isEmpty()) return
        val today = dateKey
        val now = System.currentTimeMillis()
        val built = items.mapIndexed { idx, (prod, grams) ->
            buildScannedNutritionEntry(
                product = prod,
                grams = grams,
                mealSlot = mealSlot,
                source = source,
                dateKey = today,
                timestampMs = now + idx,
            )
        }
        val newEntries = built.map { it.first }.asReversed()
        _nutritionLogs.value = store.updateNutritionLogs { current -> newEntries + current }

        var nextRecent = _recentFoods.value
        for ((_, cleanProd) in built) {
            nextRecent = (listOf(cleanProd) + nextRecent.filterNot {
                it.barcode == cleanProd.barcode && it.name.equals(cleanProd.name, ignoreCase = true)
            }).take(25)
        }
        _recentFoods.value = nextRecent
        persist { store.saveRecentFoods(nextRecent) }
        afterFoodChange(added = newEntries)
    }

    fun testBarcodeApis() {
        if (barcodeApiTestJob?.isActive == true) return
        barcodeApiTestJob = viewModelScope.launch {
            _barcodeApiStatus.value = "Testing all connected barcode databases..."
            val result = try {
                foodClient.testProviders(_settings.value)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                "Barcode API check failed: ${t.message ?: "unexpected error"}"
            }
            _barcodeApiStatus.value = result
        }
    }

    fun logScannedFood(
        product: ScannedFoodProduct,
        grams: Double,
        mealSlot: String,
        source: String = "barcode",
        dateKey: String = todayDateKey(),
    ) {
        val (entry, cleanProd) = buildScannedNutritionEntry(
            product = product,
            grams = grams,
            mealSlot = mealSlot,
            source = source,
            dateKey = dateKey,
            timestampMs = System.currentTimeMillis(),
        )
        _nutritionLogs.value = store.updateNutritionLogs { current -> listOf(entry) + current }

        val nextRecent = (listOf(cleanProd) + _recentFoods.value.filterNot {
            it.barcode == cleanProd.barcode && it.name.equals(cleanProd.name, ignoreCase = true)
        }).take(25)
        _recentFoods.value = nextRecent
        persist { store.saveRecentFoods(nextRecent) }
        afterFoodChange(added = listOf(entry))
    }

    fun logQuickMacros(
        name: String,
        calories: Int,
        protein: Double,
        carbs: Double,
        fat: Double,
        mealSlot: String,
        fiber: Double = 0.0,
        dateKey: String = todayDateKey(),
    ) {
        val entry = NutritionLogEntry(
            id = UUID.randomUUID().toString(),
            dateKey = dateKey,
            mealSlot = mealSlot.lowercase().ifBlank { "snacks" },
            name = name.trim().ifBlank { "Quick Entry" },
            servingLabel = "1 serving",
            calories = calories.coerceIn(0, 100_000),
            proteinGrams = protein.safeFinite().coerceIn(0.0, 10_000.0),
            carbsGrams = carbs.safeFinite().coerceIn(0.0, 10_000.0),
            fatGrams = fat.safeFinite().coerceIn(0.0, 10_000.0),
            fiberGrams = fiber.safeFinite().coerceIn(0.0, 10_000.0),
            source = "quick_add",
            loggedAtEpochMs = System.currentTimeMillis(),
        )
        _nutritionLogs.value = store.updateNutritionLogs { current -> listOf(entry) + current }
        afterFoodChange(added = listOf(entry))
    }

    fun logRecipeFromCleanCooking(
        slot: String,
        recipeId: String?,
        title: String,
        scale: Double,
        calories: Int,
        protein: Double,
        carbs: Double,
        fat: Double,
        imageUrl: String?,
    ) {
        val safeScale = scale.safeFinite(1.0).coerceIn(0.1, 100.0)
        val entry = NutritionLogEntry(
            id = UUID.randomUUID().toString(),
            dateKey = todayDateKey(),
            mealSlot = slot.lowercase().ifBlank { "lunch" },
            name = title.ifBlank { "Clean Cooking Recipe" },
            brand = "Clean Cooking (100% Halal)",
            servings = safeScale,
            servingLabel = if (safeScale == 1.0) "1× serving" else "${ProgressiveOverloadEngine.formatWeight(safeScale)}× servings",
            calories = calories.coerceIn(0, 100_000),
            proteinGrams = protein.safeFinite().coerceIn(0.0, 10_000.0),
            carbsGrams = carbs.safeFinite().coerceIn(0.0, 10_000.0),
            fatGrams = fat.safeFinite().coerceIn(0.0, 10_000.0),
            source = "recipe",
            recipeId = recipeId,
            imageUrl = imageUrl,
            loggedAtEpochMs = System.currentTimeMillis(),
        )
        _nutritionLogs.value = store.updateNutritionLogs { current -> listOf(entry) + current }
        afterFoodChange(added = listOf(entry))
    }

    /** Pulls the MyFitnessPal / Health Connect food diary now (also runs every 30 min and on resume). */
    fun syncFoodDiary(silent: Boolean = false) {
        if (foodSyncJob?.isActive == true) return
        foodSyncJob = viewModelScope.launch {
            val result = NutritionSync.sync(getApplication())
            _nutritionLogs.value = store.loadNutritionLogs()
            if (!silent || result.added + result.updated + result.removed > 0) {
                _foodSyncStatus.value = result.message
            }
            runCatching { IronPulseWidgetUpdater.refreshMacrosWidgets(getApplication()) }
        }
    }

    fun deleteNutritionEntry(entryId: String) {
        // Imported meals belong to MyFitnessPal: deleting here would just come back on the next sync.
        if (entryId.startsWith(NutritionLogEntry.IMPORTED_ID_PREFIX)) {
            _foodSyncStatus.value = "This meal comes from MyFitnessPal — edit or delete it there."
            return
        }
        if (entryId.startsWith(NutritionLogEntry.WEBSITE_ID_PREFIX)) {
            _foodSyncStatus.value = "This food was logged on the IronPulse website — edit or delete it there."
            return
        }
        _nutritionLogs.value = store.updateNutritionLogs { current -> current.filterNot { it.id == entryId } }
        afterFoodChange(removedIds = listOf(entryId))
    }

    /**
     * Changes the amount and/or meal of a food already in the diary. [amountFactor] is
     * new amount / old amount. Imported (MyFitnessPal) entries are left alone.
     */
    fun updateNutritionEntry(entryId: String, amountFactor: Double = 1.0, mealSlot: String? = null): Boolean {
        if (entryId.startsWith(NutritionLogEntry.IMPORTED_ID_PREFIX) || entryId.startsWith(NutritionLogEntry.WEBSITE_ID_PREFIX)) return false
        var changed: NutritionLogEntry? = null
        _nutritionLogs.value = store.updateNutritionLogs { current ->
            current.map { e ->
                if (e.id != entryId) e else {
                    val slot = mealSlot?.lowercase()?.takeIf { it.isNotBlank() } ?: e.mealSlot
                    NutritionEngine.rescaleEntry(e, amountFactor).copy(mealSlot = slot).also { changed = it }
                }
            }
        }
        val updated = changed ?: return false
        afterFoodChange(added = listOf(updated))
        return true
    }

    /** Refreshes the widgets and, when the user asked for it, mirrors the change to Health Connect. */
    private fun afterFoodChange(
        added: List<NutritionLogEntry> = emptyList(),
        removedIds: List<String> = emptyList(),
    ) {
        val app = getApplication<Application>()
        runCatching { IronPulseWidgetUpdater.refreshMacrosWidgets(app) }
        runCatching { IronPulseWidgetUpdater.refreshQuickLogWidgets(app) }
        scheduleFoodServerSync()
        if (!_settings.value.writeFoodToHealthConnect) return
        viewModelScope.launch(Dispatchers.IO) {
            if (removedIds.isNotEmpty()) HealthConnectSyncManager.deleteNutritionEntries(app, removedIds)
            if (added.isNotEmpty()) HealthConnectSyncManager.writeNutritionEntries(app, added)
        }
    }

    // ---------------- Food diary on the server (website) ----------------

    private var foodServerSyncJob: Job? = null

    /**
     * Sends the food diary to the server a little after the last change (several quick edits
     * make one upload) and brings in food logged on the website. Only when signed in with
     * auto-sync on; failures are quiet and the next change or app start tries again.
     */
    private fun scheduleFoodServerSync(delayMs: Long = 15_000L) {
        val s = _settings.value
        if (!s.autoSyncEnabled || s.authToken.isBlank()) return
        foodServerSyncJob?.cancel()
        foodServerSyncJob = viewModelScope.launch {
            delay(delayMs)
            syncFoodWithServerNow()
        }
    }

    /** One food sync with the server; returns the number of website foods now in the diary, or null on failure. */
    private suspend fun syncFoodWithServerNow(): Int? {
        val today = LocalDate.now()
        return store.syncFoodWithServer(_settings.value, _nutritionLogs.value, today).fold(
            onSuccess = { web ->
                var changed = false
                val next = withContext(Dispatchers.IO) {
                    store.updateNutritionLogs { current ->
                        FoodServerSync.mergeWebsiteEntries(current, web, today)?.also { changed = true } ?: current
                    }
                }
                if (changed) {
                    _nutritionLogs.value = next
                    val app = getApplication<Application>()
                    runCatching { IronPulseWidgetUpdater.refreshMacrosWidgets(app) }
                }
                web.size
            },
            onFailure = { null },
        )
    }

    // ---------------- Favourite foods ----------------

    private fun sameFood(a: ScannedFoodProduct, b: ScannedFoodProduct): Boolean =
        if (a.barcode.isNotBlank() || b.barcode.isNotBlank()) a.barcode == b.barcode && a.name.equals(b.name, ignoreCase = true)
        else a.name.equals(b.name, ignoreCase = true) && a.brand.equals(b.brand, ignoreCase = true)

    fun isFavoriteFood(product: ScannedFoodProduct): Boolean =
        _favoriteFoods.value.any { sameFood(it, product) }

    /** Stars or un-stars a food. Returns true when it is now a favourite. */
    fun toggleFavoriteFood(product: ScannedFoodProduct): Boolean {
        val clean = sanitizeProduct(product)
        val wasFavorite = isFavoriteFood(clean)
        val next = if (wasFavorite) {
            _favoriteFoods.value.filterNot { sameFood(it, clean) }
        } else {
            (listOf(clean) + _favoriteFoods.value).take(100)
        }
        _favoriteFoods.value = next
        persistThenRefreshQuickLog { store.saveFavoriteFoods(next) }
        return !wasFavorite
    }

    // ---------------- Recipes built from ingredients ----------------

    fun saveUserRecipe(recipe: UserRecipe) {
        val clean = recipe.copy(
            id = recipe.id.ifBlank { UUID.randomUUID().toString() },
            name = recipe.name.trim().ifBlank { "My Recipe" }.take(80),
            portions = recipe.portions.safeFinite(1.0).coerceIn(0.25, 1000.0),
            ingredients = recipe.ingredients
                .filter { it.grams.isFinite() && it.grams > 0.0 }
                .map { it.copy(product = sanitizeProduct(it.product), grams = it.grams.coerceIn(1.0, 20_000.0)) }
                .take(60),
            createdAtEpochMs = recipe.createdAtEpochMs.takeIf { it > 0 } ?: System.currentTimeMillis(),
        )
        if (clean.ingredients.isEmpty()) return
        val next = (listOf(clean) + _userRecipes.value.filterNot { it.id == clean.id }).take(200)
        _userRecipes.value = next
        persist { store.saveUserRecipes(next) }
    }

    fun deleteUserRecipe(recipeId: String) {
        val next = _userRecipes.value.filterNot { it.id == recipeId }
        _userRecipes.value = next
        persist { store.saveUserRecipes(next) }
    }

    fun logUserRecipe(recipe: UserRecipe, portionsEaten: Double, mealSlot: String, dateKey: String = todayDateKey()) {
        val eaten = portionsEaten.safeFinite(1.0).coerceIn(0.05, 100.0)
        val m = NutritionEngine.recipePortionMacros(recipe, eaten)
        val entry = NutritionLogEntry(
            id = UUID.randomUUID().toString(),
            dateKey = dateKey,
            mealSlot = mealSlot.lowercase().ifBlank { "lunch" },
            name = recipe.name,
            brand = "My recipe",
            servings = eaten,
            servingLabel = "${NutritionEngine.formatAmount(eaten)} × serving",
            calories = m.calories,
            proteinGrams = m.proteinGrams,
            carbsGrams = m.carbsGrams,
            fatGrams = m.fatGrams,
            fiberGrams = m.fiberGrams,
            sugarGrams = m.sugarGrams,
            saturatedFatGrams = m.saturatedFatGrams,
            sodiumMg = m.sodiumMg.toDouble(),
            source = "recipe",
            recipeId = recipe.id,
            loggedAtEpochMs = System.currentTimeMillis(),
        )
        _nutritionLogs.value = store.updateNutritionLogs { current -> listOf(entry) + current }
        afterFoodChange(added = listOf(entry))
    }

    fun cleanCookingProfileJson(): String =
        NutritionEngine.buildCleanCookingProfileJson(
            settings = _settings.value,
            latestMeasurement = _measurements.value.firstOrNull { it.bodyWeight != null },
        )

    fun dismissPrBanner() {
        _latestPrBanner.value = null
    }

    fun toggleDeloadMode() {
        updateSettings { it.copy(deloadModeEnabled = !it.deloadModeEnabled) }
    }

    fun toggleFavoriteExercise(exerciseId: String) {
        updateSettings { s ->
            val current = s.favoriteExerciseIds.toMutableList()
            if (exerciseId in current) current.remove(exerciseId) else current.add(exerciseId)
            s.copy(favoriteExerciseIds = current)
        }
    }

    fun createCustomExercise(
        name: String,
        primaryMuscle: String,
        equipment: String,
        instructions: String,
    ): Exercise {
        val custom = Exercise(
            id = "custom_${UUID.randomUUID().toString().take(8)}",
            name = name.trim(),
            category = "strength",
            level = "intermediate",
            mechanic = "compound",
            equipment = equipment.lowercase(),
            primaryMuscles = listOf(primaryMuscle.lowercase()),
            instructions = instructions.lines().map { it.trim() }.filter { it.isNotEmpty() },
            isCustom = true,
        )
        val nextCustom = listOf(custom) + _customExercises.value
        _customExercises.value = nextCustom
        persist { store.saveCustomExercises(nextCustom) }
        _allExercises.value = (bundledExercises + nextCustom).sortedBy { it.name }
        return custom
    }

    fun recommendationFor(exerciseId: String, targetReps: String = "8-12"): OverloadRecommendation =
        WorkoutFactory.recommendationFor(
            exerciseId = exerciseId,
            targetReps = targetReps,
            exercise = exerciseByIdMap()[exerciseId],
            history = _history.value,
            settings = _settings.value,
        )

    fun exerciseHistoryPoints(exerciseId: String): List<ExerciseSessionPoint> =
        ProgressiveOverloadEngine.exerciseHistoryPoints(exerciseId, _history.value)

    // ---------------- Exercise progress, stalls, cardio ----------------

    fun repMaxRecords(exerciseId: String): List<com.ironpulse.app.data.RepMaxRecord> =
        com.ironpulse.app.data.TrainingInsights.repMaxRecords(exerciseId, _history.value)

    fun exerciseSessions(exerciseId: String): List<com.ironpulse.app.data.ExerciseSession> =
        com.ironpulse.app.data.TrainingInsights.exerciseSessions(exerciseId, _history.value)

    /** Ways past a stalled lift, or null when it is still improving (or is a cardio exercise). */
    fun stallAdviceFor(
        exerciseId: String,
        exerciseName: String = "",
        targetReps: String = "8-12",
    ): com.ironpulse.app.data.StallAdvice? {
        val snoozedUntil = _settings.value.stallSnoozedUntil[exerciseId] ?: 0L
        if (System.currentTimeMillis() < snoozedUntil) return null
        val points = exerciseHistoryPoints(exerciseId)
        if (!com.ironpulse.app.data.TrainingInsights.isStalled(points)) return null
        val muscle = resolveExercise(exerciseId, exerciseName).primaryMuscles.firstOrNull()?.trim()?.lowercase()
        val weeklySets = muscle?.let { m -> muscleVolumes().firstOrNull { it.muscle == m }?.sets ?: 0 }
        val inWorkout = _workout.value.exercises.map { it.exerciseId }.toSet()
        val loggedIds = _history.value.flatMap { w -> w.exercises.map { it.exerciseId } }.toSet()
        val alternatives = com.ironpulse.app.data.TrainingInsights
            .stallSwapCandidates(resolveExercise(exerciseId, exerciseName), _allExercises.value, loggedIds)
            .filterNot { it.id in inWorkout }
            .take(3)
        return com.ironpulse.app.data.TrainingInsights.stallAdvice(points, muscle, weeklySets, alternatives, targetReps)
    }

    /** A fix was picked: give it a few weeks before the stall card comes back for this exercise. */
    fun snoozeStall(exerciseId: String, nowMs: Long = System.currentTimeMillis()) {
        val until = nowMs + com.ironpulse.app.data.TrainingInsights.STALL_SNOOZE_DAYS * 24L * 3600L * 1000L
        updateSettings { s ->
            // Entries whose time has passed are dropped so the map stays small.
            s.copy(stallSnoozedUntil = s.stallSnoozedUntil.filterValues { it > nowMs } + (exerciseId to until))
        }
    }

    /** Changes the rep target for this exercise now, and in the routine the workout came from. */
    fun applyRepRangeToExercise(exerciseIndex: Int, repRange: String) {
        val state = _workout.value
        val ex = state.exercises.getOrNull(exerciseIndex) ?: return
        _workout.update { st ->
            st.copy(exercises = st.exercises.mapIndexed { i, e -> if (i == exerciseIndex) e.copy(targetReps = repRange) else e })
        }
        state.routineId?.let { routineId ->
            editRoutine(routineId) { r ->
                r.copy(exercises = r.exercises.map { if (it.exerciseId == ex.exerciseId) it.copy(targetReps = repRange) else it })
            }
        }
        pushWearSnapshot()
    }

    fun isCardioExercise(exerciseId: String): Boolean = exerciseId in cardioExerciseIds.value

    /** Cardio rows log time and distance instead of weight × reps. */
    fun updateCardioSet(exerciseIndex: Int, setIndex: Int, durationSeconds: Int? = null, distanceMeters: Double? = null) {
        _workout.update { state ->
            state.copy(
                exercises = state.exercises.mapIndexed { eIdx, ex ->
                    if (eIdx != exerciseIndex) ex
                    else ex.copy(
                        sets = ex.sets.mapIndexed { sIdx, s ->
                            if (sIdx != setIndex) s
                            else s.copy(
                                durationSeconds = (durationSeconds ?: s.durationSeconds).coerceIn(0, 24 * 3600),
                                distanceMeters = (distanceMeters ?: s.distanceMeters).coerceIn(0.0, 1_000_000.0),
                            )
                        },
                    )
                },
            )
        }
    }

    fun setPlatesOwned(plates: List<Double>) = updateSettings { it.copy(platesOwned = plates.distinct().sortedDescending()) }


    fun muscleRecoveryMap(): Map<String, RecoveryState> =
        ProgressiveOverloadEngine.muscleRecoveryMap(_history.value, exerciseByIdMap())

    fun weeklyMuscleSets(): Map<String, Int> =
        ProgressiveOverloadEngine.weeklyWorkingSetsByMuscle(_history.value, exerciseByIdMap())

    fun streakStats(): StreakStats =
        ProgressiveOverloadEngine.calculateStreaks(_history.value, _settings.value.weeklyWorkoutGoal)

    fun achievementBadges(): List<AchievementBadge> =
        ProgressiveOverloadEngine.evaluateBadges(
            _history.value,
            _measurements.value,
            _settings.value.weeklyWorkoutGoal,
        )

    fun todayRoutine(): WorkoutRoutine? {
        val plan = _activePlan.value ?: return null
        val todayKey = ProgressiveOverloadEngine.dayKeyOf()
        return plan.routines.firstOrNull { it.dayOfWeek.equals(todayKey, ignoreCase = true) }
    }

    fun nextSuggestedRoutine(): WorkoutRoutine? {
        val plan = _activePlan.value ?: return null
        if (plan.routines.isEmpty()) return null
        todayRoutine()?.let { return it }
        val lastRoutineId = _history.value.firstOrNull()?.routineId
        val lastIdx = plan.routines.indexOfFirst { it.id == lastRoutineId }
        return if (lastIdx >= 0) {
            plan.routines[(lastIdx + 1) % plan.routines.size]
        } else {
            plan.routines.first()
        }
    }

    fun todayCheckIn(): DailyCheckIn? {
        val key = LocalDate.now().toString()
        return _checkIns.value.firstOrNull { it.dateKey == key }
    }

    fun saveDailyCheckIn(energy: Int, sleep: Int, soreness: Int, bodyWeight: Double?) {
        val key = LocalDate.now().toString()
        val entry = DailyCheckIn(key, energy, sleep, soreness, bodyWeight)
        val updated = listOf(entry) + _checkIns.value.filterNot { it.dateKey == key }
        _checkIns.value = updated
        persist { store.saveCheckIns(updated) }
        if (bodyWeight != null && bodyWeight > 0.0) {
            logMeasurement(bodyWeight = bodyWeight, notes = "Daily check-in")
        }
    }

    fun logMeasurement(
        bodyWeight: Double? = null,
        bodyFatPct: Double? = null,
        chestCm: Double? = null,
        waistCm: Double? = null,
        armsCm: Double? = null,
        thighsCm: Double? = null,
        notes: String = "",
    ) {
        val entry = BodyMeasurement(
            id = UUID.randomUUID().toString(),
            dateEpochMs = System.currentTimeMillis(),
            bodyWeight = bodyWeight,
            bodyFatPct = bodyFatPct,
            chestCm = chestCm,
            waistCm = waistCm,
            armsCm = armsCm,
            thighsCm = thighsCm,
            notes = notes,
        )
        val updated = listOf(entry) + _measurements.value
        _measurements.value = updated
        persist { store.saveMeasurements(updated) }
        if (_settings.value.autoSyncEnabled && _settings.value.authToken.isNotBlank()) {
            syncNow(silent = true)
        }
    }

    fun generateAndSavePlan(
        goal: String,
        splitType: String,
        trainingDays: List<String>,
        equipmentProfile: String,
        experienceLevel: String = "intermediate",
    ) {
        val plan = PlanGenerator.generate(
            allExercises = _allExercises.value,
            goal = goal,
            splitType = splitType,
            trainingDays = trainingDays,
            equipmentProfile = equipmentProfile,
            experienceLevel = experienceLevel,
        )
        persist { store.saveActivePlan(plan) }
        _activePlan.value = plan
        updateSettings { it.copy(weeklyWorkoutGoal = plan.daysPerWeek) }
    }

    fun adoptCommunityProgram(program: CommunityProgram, customDays: List<String>? = null) {
        val plan = programRepo.adoptProgram(program, customDays)
        persist { store.saveActivePlan(plan) }
        _activePlan.value = plan
        updateSettings { it.copy(weeklyWorkoutGoal = plan.daysPerWeek) }
    }

    fun refreshRemotePrograms() {
        viewModelScope.launch {
            val res = store.fetchRemotePrograms(_settings.value.serverUrl)
            res.onSuccess { remote ->
                if (remote.isNotEmpty()) {
                    val bundled = programRepo.loadBundled()
                    val merged = (remote + bundled).distinctBy { it.id }
                    _communityPrograms.value = merged
                    _syncMessage.value = "Loaded ${remote.size} community plans from your server."
                }
            }.onFailure { err ->
                _syncMessage.value = "Using offline library (${err.message})"
            }
        }
    }

    fun exportActivePlanJson(): String? = _activePlan.value?.let { programRepo.exportPlanJson(it) }

    fun importPlanJson(rawJson: String): Result<WorkoutPlan> {
        val res = programRepo.importPlanJson(rawJson)
        res.onSuccess { plan ->
            persist { store.saveActivePlan(plan) }
            _activePlan.value = plan
        }
        return res
    }

    /** Applies [transform] to one routine of the active plan, marks the plan as hand-edited and saves it. */
    private fun editRoutine(routineId: String, transform: (WorkoutRoutine) -> WorkoutRoutine) {
        val plan = _activePlan.value ?: return
        val routines = plan.routines.map { r -> if (r.id == routineId) transform(r) else r }
        val weekOrder = listOf("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN")
        val days = routines.map { it.dayOfWeek }.filter { it in weekOrder }.distinct().sortedBy { weekOrder.indexOf(it) }
        val updated = plan.copy(
            customized = true,
            routines = routines,
            trainingDays = days.ifEmpty { plan.trainingDays },
            daysPerWeek = if (days.isEmpty()) plan.daysPerWeek else days.size,
        )
        _activePlan.value = updated
        persist { store.saveActivePlan(updated) }
    }

    fun addExerciseToRoutine(routineId: String, exercise: Exercise) = editRoutine(routineId) { r ->
        r.copy(
            exercises = r.exercises + RoutineExercise(
                exerciseId = exercise.id,
                exerciseName = exercise.name,
                targetSets = 3,
                targetReps = "8-12",
                restSeconds = _settings.value.defaultRestSeconds,
            ),
        )
    }

    fun swapExerciseInRoutine(routineId: String, exerciseIndex: Int, replacement: Exercise) = editRoutine(routineId) { r ->
        r.copy(
            exercises = r.exercises.mapIndexed { idx, old ->
                if (idx != exerciseIndex) old
                else old.copy(
                    exerciseId = replacement.id,
                    exerciseName = replacement.name,
                    notes = _settings.value.exerciseNotes[replacement.id].orEmpty(),
                )
            },
        )
    }

    fun removeExerciseFromRoutine(routineId: String, exerciseIndex: Int) = editRoutine(routineId) { r ->
        r.copy(exercises = com.ironpulse.app.data.TrainingInsights.normalizeSupersets(r.exercises.filterIndexed { i, _ -> i != exerciseIndex }))
    }

    /** Plan editor: do this exercise back-to-back with the next one (or stop doing so). */
    fun toggleRoutineSupersetWithNext(routineId: String, exerciseIndex: Int) = editRoutine(routineId) { r ->
        r.copy(exercises = com.ironpulse.app.data.TrainingInsights.toggleSupersetWithNext(r.exercises, exerciseIndex))
    }

    /** Sets, reps, rest and notes for one exercise in a routine, clamped to sane ranges. */
    fun updateRoutineExercise(
        routineId: String,
        exerciseIndex: Int,
        sets: Int,
        reps: String,
        restSeconds: Int,
        notes: String,
    ) = editRoutine(routineId) { r ->
        r.copy(
            exercises = r.exercises.mapIndexed { idx, old ->
                if (idx != exerciseIndex) old
                else old.copy(
                    targetSets = sets.coerceIn(1, 10),
                    targetReps = reps.trim().ifBlank { old.targetReps }.take(12),
                    restSeconds = restSeconds.coerceIn(15, 600),
                    notes = notes.take(500),
                )
            },
        )
    }

    fun moveRoutineExercise(routineId: String, from: Int, to: Int) = editRoutine(routineId) { r ->
        if (from !in r.exercises.indices || to !in r.exercises.indices || from == to) r
        else r.copy(
            exercises = com.ironpulse.app.data.TrainingInsights.normalizeSupersets(
                r.exercises.toMutableList().apply { add(to, removeAt(from)) },
            ),
        )
    }

    fun updateRoutineDetails(routineId: String, name: String, dayOfWeek: String) = editRoutine(routineId) { r ->
        r.copy(name = name.trim().ifBlank { r.name }.take(60), dayOfWeek = dayOfWeek)
    }

    /** Starts a routine and auto-populates EVERY set with previous history + smart progressive overload targets! */
    fun startWorkoutFromRoutine(routine: WorkoutRoutine) {
        startWorkoutSession(
            WorkoutFactory.buildFromRoutine(
                routine = routine,
                exercisesById = exerciseByIdMap(),
                history = _history.value,
                settings = _settings.value,
            )
        )
    }

    /**
     * The watch asked to start a routine. A workout that is already running is never replaced:
     * the watch just gets the current state again. Safe to call from any thread, and twice for
     * one tap (the in-app listener and the background service can both deliver the message).
     */
    internal fun startRoutineFromWatch(routineId: String) {
        viewModelScope.launch {
            if (_workout.value.isActive) {
                pushWearSnapshot()
                return@launch
            }
            val routine = _activePlan.value?.routines?.firstOrNull { it.id == routineId } ?: return@launch
            startWorkoutFromRoutine(routine)
        }
    }

    fun repeatCompletedWorkout(completed: CompletedWorkout) {
        val fakeRoutine = WorkoutRoutine(
            id = completed.routineId ?: UUID.randomUUID().toString(),
            name = completed.name,
            dayOfWeek = ProgressiveOverloadEngine.dayKeyOf(),
            exercises = completed.exercises.map { ex ->
                RoutineExercise(
                    exerciseId = ex.exerciseId,
                    exerciseName = ex.exerciseName,
                    targetSets = ex.sets.count { it.setType != SetType.WARMUP }.coerceAtLeast(3),
                    targetReps = ex.targetReps,
                    restSeconds = ex.restSeconds,
                    notes = ex.notes,
                    supersetGroup = ex.supersetGroup,
                )
            },
        )
        startWorkoutFromRoutine(fakeRoutine)
    }

    fun startEmptyWorkout(name: String = "Quick Workout") {
        startWorkoutSession(
            ActiveWorkoutState(
                isActive = true,
                routineId = null,
                workoutName = name,
                startedAtEpochMs = System.currentTimeMillis(),
                exercises = emptyList(),
                focusedExerciseIndex = 0,
            )
        )
    }

    private fun startWorkoutSession(state: ActiveWorkoutState) {
        _workout.value = state
        startElapsedClock()
        pushWearSnapshot()
        syncActiveWorkoutWidgetCache()
    }

    fun addExerciseToActiveWorkout(exercise: Exercise) {
        val rest = _settings.value.defaultRestSeconds
        val rec = recommendationFor(exercise.id, "8-12")
        val prevSets = ProgressiveOverloadEngine.lastSessionWorkingSets(exercise.id, _history.value)
        val savedNote = _settings.value.exerciseNotes[exercise.id].orEmpty()
        val sets = (1..3).map { idx ->
            val prev = prevSets.getOrNull(idx - 1) ?: prevSets.lastOrNull()
            LoggedSet(
                id = UUID.randomUUID().toString(),
                setNumber = idx,
                weight = rec.recommendedWeight,
                reps = rec.recommendedReps,
                restSeconds = rest,
                previousWeight = prev?.weight,
                previousReps = prev?.reps,
            )
        }
        val newLog = ActiveExerciseLog(
            exerciseId = exercise.id,
            exerciseName = exercise.name,
            primaryMuscles = exercise.primaryMuscles,
            equipment = exercise.equipment,
            targetReps = "8-12",
            restSeconds = rest,
            notes = savedNote,
            sets = sets,
        )
        _workout.update { it.copy(exercises = it.exercises + newLog) }
        pushWearSnapshot()
    }

    fun swapExerciseInWorkout(
        exerciseIndex: Int,
        replacement: Exercise,
        alsoUpdatePlan: Boolean = false,
    ) {
        val stateBefore = _workout.value
        val cur = stateBefore.exercises.getOrNull(exerciseIndex) ?: return
        val rec = recommendationFor(replacement.id, cur.targetReps)
        val prevSets = ProgressiveOverloadEngine.lastSessionWorkingSets(replacement.id, _history.value)
        // Sets already ticked off stay with the exercise they were done on; only the rest move.
        val doneSets = cur.sets.filter { it.completed }
        val workingCount = if (doneSets.isEmpty()) {
            cur.sets.count { it.setType != SetType.WARMUP }.coerceAtLeast(3)
        } else {
            cur.sets.count { !it.completed && it.setType != SetType.WARMUP }.coerceAtLeast(1)
        }
        val newSets = (1..workingCount).map { idx ->
            val prev = prevSets.getOrNull(idx - 1) ?: prevSets.lastOrNull()
            LoggedSet(
                id = UUID.randomUUID().toString(),
                setNumber = idx,
                weight = rec.recommendedWeight,
                reps = rec.recommendedReps,
                restSeconds = cur.restSeconds,
                previousWeight = prev?.weight,
                previousReps = prev?.reps,
            )
        }
        val replaced = ActiveExerciseLog(
            exerciseId = replacement.id,
            exerciseName = replacement.name,
            primaryMuscles = replacement.primaryMuscles,
            equipment = replacement.equipment,
            targetReps = cur.targetReps,
            restSeconds = cur.restSeconds,
            notes = _settings.value.exerciseNotes[replacement.id].orEmpty(),
            supersetGroup = cur.supersetGroup,
            sets = newSets,
        )
        _workout.update { state ->
            if (doneSets.isEmpty()) {
                state.copy(exercises = state.exercises.mapIndexed { idx, ex -> if (idx == exerciseIndex) replaced else ex })
            } else {
                // The finished part leaves any superset; the replacement takes its place in it.
                val kept = cur.copy(sets = doneSets.mapIndexed { i, s -> s.copy(setNumber = i + 1) }, supersetGroup = null)
                val list = state.exercises.toMutableList()
                if (exerciseIndex in list.indices) {
                    list[exerciseIndex] = kept
                    list.add(exerciseIndex + 1, replaced)
                }
                val groups = TrainingInsights.normalizeGroups(list.map { it.supersetGroup })
                state.copy(exercises = list.mapIndexed { i, ex -> ex.copy(supersetGroup = groups[i]) })
            }
        }
        var updatedPlan = false
        val routineId = stateBefore.routineId
        if (alsoUpdatePlan && routineId != null) {
            // By id only: the workout's position means nothing in a routine edited since it started.
            val routine = _activePlan.value?.routines?.firstOrNull { it.id == routineId }
            val planIdx = routine?.exercises?.indexOfFirst { it.exerciseId == cur.exerciseId }?.takeIf { it >= 0 }
            if (planIdx != null) {
                swapExerciseInRoutine(routineId, planIdx, replacement)
                updatedPlan = true
            }
        }
        val keptNote = if (doneSets.isNotEmpty()) " Your ${doneSets.size} finished set${if (doneSets.size == 1) "" else "s"} of ${cur.exerciseName} are kept." else ""
        _swapFeedbackBanner.value = if (updatedPlan) {
            "⇄ Swapped to ${replacement.name} (workout & plan updated).$keptNote"
        } else if (alsoUpdatePlan && routineId != null) {
            "⇄ Swapped to ${replacement.name} for today. ${cur.exerciseName} isn't in this routine, so the plan is unchanged.$keptNote"
        } else {
            "⇄ Swapped to ${replacement.name} for today's workout.$keptNote"
        }
        pushWearSnapshot()
    }

    fun removeExerciseFromWorkout(exerciseIndex: Int) {
        _workout.update { state ->
            val left = state.exercises.filterIndexed { i, _ -> i != exerciseIndex }
            val groups = TrainingInsights.normalizeGroups(left.map { it.supersetGroup })
            state.copy(exercises = left.mapIndexed { i, ex -> ex.copy(supersetGroup = groups[i]) })
        }
        pushWearSnapshot()
    }

    fun saveExerciseNote(exerciseIndex: Int, note: String) {
        val ex = _workout.value.exercises.getOrNull(exerciseIndex) ?: return
        _workout.update { state ->
            state.copy(
                exercises = state.exercises.mapIndexed { idx, item ->
                    if (idx == exerciseIndex) item.copy(notes = note) else item
                }
            )
        }
        updateSettings { s ->
            s.copy(exerciseNotes = s.exerciseNotes + (ex.exerciseId to note))
        }
    }

    fun applyRecommendationToExercise(exerciseIndex: Int, rec: OverloadRecommendation) {
        _workout.update { state ->
            state.copy(
                exercises = state.exercises.mapIndexed { idx, ex ->
                    if (idx != exerciseIndex) ex
                    else ex.copy(
                        sets = ex.sets.map { s ->
                            if (!s.completed && s.setType != SetType.WARMUP) {
                                s.copy(weight = rec.recommendedWeight, reps = rec.recommendedReps)
                            } else s
                        }
                    )
                }
            )
        }
        pushWearSnapshot()
    }

    /**
     * The bar weight in the current unit. Setup used to store 45 for lb users and a later switch
     * to kg kept it, so a kg value above 30 is that old lb bar: use 20 kg.
     */
    fun effectiveBarWeight(s: AppSettings = _settings.value): Double {
        val lb = s.weightUnit.equals("lb", ignoreCase = true)
        val bar = s.barWeightKg
        return when {
            bar <= 0.0 -> if (lb) 45.0 else 20.0
            !lb && bar > 30.0 -> 20.0
            else -> bar
        }
    }

    fun addWarmupRamp(exerciseIndex: Int) {
        _workout.update { state ->
            val updated = state.exercises.mapIndexed { idx, ex ->
                if (idx != exerciseIndex) ex
                else {
                    val lb = _settings.value.weightUnit == "lb"
                    val eq = ex.equipment?.lowercase().orEmpty()
                    val barbell = eq == "barbell" || eq == "e-z curl bar"
                    val bar = if (barbell) effectiveBarWeight(_settings.value) else 0.0
                    val step = when {
                        barbell -> if (lb) 5.0 else 2.5
                        eq == "dumbbell" || eq == "kettlebells" -> if (lb) 5.0 else 2.0
                        else -> if (lb) 5.0 else 2.5
                    }
                    val workingWeight = ex.sets.firstOrNull { it.setType != SetType.WARMUP }?.weight?.takeIf { it > 0.0 }
                        ?: if (barbell) bar else 0.0
                    val warmups = ProgressiveOverloadEngine.generateWarmupSets(workingWeight, bar, step)
                    if (warmups.isEmpty()) {
                        ex
                    } else {
                        val combined = (warmups + ex.sets).mapIndexed { i, s -> s.copy(setNumber = i + 1) }
                        ex.copy(sets = combined)
                    }
                }
            }
            state.copy(exercises = updated)
        }
        pushWearSnapshot()
    }

    fun toggleSupersetWithNext(exerciseIndex: Int) {
        _workout.update { state ->
            val list = state.exercises
            if (exerciseIndex < 0 || exerciseIndex >= list.lastIndex) return@update state
            // Same rule as the plan editor: chains of three or more, and unlinking splits the chain.
            val groups = TrainingInsights.toggleGroupWithNext(list.map { it.supersetGroup }, exerciseIndex)
            state.copy(exercises = list.mapIndexed { i, ex -> ex.copy(supersetGroup = groups[i]) })
        }
    }

    fun addSet(exerciseIndex: Int) {
        _workout.update { state ->
            val updated = state.exercises.mapIndexed { idx, ex ->
                if (idx != exerciseIndex) ex
                else {
                    val last = ex.sets.lastOrNull()
                    val nextNum = ex.sets.size + 1
                    ex.copy(
                        sets = ex.sets + LoggedSet(
                            id = UUID.randomUUID().toString(),
                            setNumber = nextNum,
                            weight = last?.weight ?: 20.0,
                            reps = last?.reps ?: 10,
                            restSeconds = ex.restSeconds,
                            previousWeight = last?.previousWeight,
                            previousReps = last?.previousReps,
                        )
                    )
                }
            }
            state.copy(exercises = updated)
        }
        pushWearSnapshot()
    }

    fun removeSet(exerciseIndex: Int, setIndex: Int) {
        _workout.update { state ->
            val updated = state.exercises.mapIndexed { idx, ex ->
                if (idx != exerciseIndex) ex
                else {
                    val remaining = ex.sets.filterIndexed { i, _ -> i != setIndex }
                        .mapIndexed { i, s -> s.copy(setNumber = i + 1) }
                    // The removed set may have held the record flag: score the rest again.
                    ex.copy(sets = ProgressiveOverloadEngine.markPrs(remaining, bestE1RmFor(ex.exerciseId)))
                }
            }
            state.copy(exercises = updated)
        }
        pushWearSnapshot()
    }

    fun updateSet(
        exerciseIndex: Int,
        setIndex: Int,
        weight: Double? = null,
        reps: Int? = null,
        setType: SetType? = null,
        rpe: Double? = null,
        clearRpe: Boolean = false,
    ) {
        _workout.update { state ->
            val updated = state.exercises.mapIndexed { eIdx, ex ->
                if (eIdx != exerciseIndex) ex
                else ex.copy(
                    sets = ex.sets.mapIndexed { sIdx, s ->
                        if (sIdx != setIndex) s
                        else s.copy(
                            weight = weight ?: s.weight,
                            reps = reps ?: s.reps,
                            setType = setType ?: s.setType,
                            rpe = if (clearRpe) null else (rpe ?: s.rpe),
                        )
                    }
                ).let { edited ->
                    // Editing an already-ticked set must re-score PRs (a typo fix can un-PR a set).
                    if (edited.sets.none { it.completed }) edited
                    else edited.copy(sets = ProgressiveOverloadEngine.markPrs(edited.sets, bestE1RmFor(ex.exerciseId)))
                }
            }
            state.copy(exercises = updated)
        }
        pushWearSnapshot()
    }

    private fun bestE1RmFor(exerciseId: String): Double? =
        ProgressiveOverloadEngine.bestE1RmByExercise(_history.value)[exerciseId]

    fun cycleSetRpe(exerciseIndex: Int, setIndex: Int) {
        val current = _workout.value.exercises.getOrNull(exerciseIndex)?.sets?.getOrNull(setIndex)?.rpe
        val steps = listOf(7.0, 7.5, 8.0, 8.5, 9.0, 9.5, 10.0)
        if (current == null) {
            updateSet(exerciseIndex, setIndex, rpe = 8.0)
        } else {
            val idx = steps.indexOfFirst { it == current }
            if (idx == -1 || idx == steps.lastIndex) {
                updateSet(exerciseIndex, setIndex, clearRpe = true)
            } else {
                updateSet(exerciseIndex, setIndex, rpe = steps[idx + 1])
            }
        }
    }

    fun toggleDumbbellDoubled(exerciseIndex: Int) {
        _workout.update { state ->
            state.copy(
                exercises = state.exercises.mapIndexed { idx, ex ->
                    if (idx == exerciseIndex) ex.copy(isDumbbellDoubled = !ex.isDumbbellDoubled) else ex
                }
            )
        }
        pushWearSnapshot()
    }

    fun cycleExerciseRestSeconds(exerciseIndex: Int) {
        val presets = listOf(45, 60, 90, 120, 180)
        _workout.update { state ->
            state.copy(
                exercises = state.exercises.mapIndexed { idx, ex ->
                    if (idx != exerciseIndex) ex
                    else {
                        val curIdx = presets.indexOf(ex.restSeconds)
                        val nextRest = presets[(curIdx + 1) % presets.size]
                        ex.copy(restSeconds = nextRest)
                    }
                }
            )
        }
    }

    fun adjustSetValue(exerciseIndex: Int, setIndex: Int, weightDelta: Double = 0.0, repsDelta: Int = 0) {
        _workout.update { state ->
            state.copy(
                exercises = state.exercises.mapIndexed { eIdx, ex ->
                    if (eIdx != exerciseIndex) ex
                    else ex.copy(
                        sets = ex.sets.mapIndexed { sIdx, s ->
                            if (sIdx != setIndex) s
                            else s.copy(
                                weight = (s.weight + weightDelta).coerceAtLeast(0.0),
                                reps = (s.reps + repsDelta).coerceAtLeast(0),
                            )
                        }
                    )
                }
            )
        }
        pushWearSnapshot()
    }

    /** Boostcamp-inspired: convert any completed workout into a saved Routine inside your Active Plan! */
    fun convertWorkoutToRoutine(completed: CompletedWorkout) {
        val plan = _activePlan.value ?: return
        val newRoutine = WorkoutRoutine(
            id = "custom_${UUID.randomUUID().toString().take(8)}",
            name = completed.name,
            dayOfWeek = ProgressiveOverloadEngine.dayKeyOf(),
            targetMuscles = completed.exercises.flatMap { it.primaryMuscles }.distinct(),
            exercises = completed.exercises.map { ex ->
                RoutineExercise(
                    exerciseId = ex.exerciseId,
                    exerciseName = ex.exerciseName,
                    targetSets = ex.sets.count { it.setType != SetType.WARMUP }.coerceAtLeast(3),
                    targetReps = ex.targetReps,
                    restSeconds = ex.restSeconds,
                    notes = ex.notes,
                    supersetGroup = ex.supersetGroup,
                )
            },
        )
        val updated = plan.copy(routines = plan.routines + newRoutine)
        persist { store.saveActivePlan(updated) }
        _activePlan.value = updated
    }

    fun toggleSetCompleted(exerciseIndex: Int, setIndex: Int) {
        val best1RmMap = store.best1RmByExercise(_history.value)
        var triggerRestSeconds: Int? = null
        var nextExerciseName = ""
        var prBannerText: String? = null

        _workout.update { state ->
            val curEx = state.exercises.getOrNull(exerciseIndex)
            val nextEx = state.exercises.getOrNull(exerciseIndex + 1)
            val isFirstOfSuperset = curEx?.supersetGroup != null && curEx.supersetGroup == nextEx?.supersetGroup

            val updated = state.exercises.mapIndexed { eIdx, ex ->
                if (eIdx != exerciseIndex) ex
                else ex.copy(
                    sets = ex.sets.mapIndexed { sIdx, s ->
                        if (sIdx != setIndex) s
                        else {
                            val nowCompleted = !s.completed
                            // Cardio has no rest between "sets": ticking it just records it.
                            if (nowCompleted && !isCardioExercise(ex.exerciseId)) {
                                // In a superset, transition quickly to partner exercise; rest full duration after partner!
                                triggerRestSeconds = if (isFirstOfSuperset) 15 else ex.restSeconds
                                nextExerciseName = if (isFirstOfSuperset && nextEx != null) {
                                    "Superset → ${nextEx.exerciseName}"
                                } else ex.exerciseName
                            }
                            // A cardio row is time and distance only: the weight × reps a routine
                            // pre-filled must not count towards volume, PRs or estimated 1RM.
                            if (isCardioExercise(ex.exerciseId)) s.copy(completed = nowCompleted, weight = 0.0, reps = 0)
                            else s.copy(completed = nowCompleted)
                        }
                    }
                ).let { toggled ->
                    val wasPr = ex.sets.getOrNull(setIndex)?.isPr == true
                    val flagged = toggled.copy(sets = ProgressiveOverloadEngine.markPrs(toggled.sets, best1RmMap[ex.exerciseId]))
                    val set = flagged.sets.getOrNull(setIndex)
                    if (set != null && set.isPr && !wasPr) {
                        val u = _settings.value.weightUnit
                        val each = if (ex.isDumbbellDoubled) " each" else ""
                        prBannerText = "🏆 NEW PR on ${ex.exerciseName}! ${ProgressiveOverloadEngine.formatWeight(set.weight)} $u$each × ${set.reps} " +
                            "(e1RM ${ProgressiveOverloadEngine.formatWeight(ProgressiveOverloadEngine.estimate1Rm(set.weight, set.reps))} $u)"
                    }
                    flagged
                }
            }
            state.copy(exercises = updated, focusedExerciseIndex = exerciseIndex)
        }

        if (prBannerText != null) {
            _latestPrBanner.value = prBannerText
        }
        triggerRestSeconds?.let { startRestTimer(it, nextExerciseName) }
        pushWearSnapshot()
        syncActiveWorkoutWidgetCache()
    }

    private fun completeSetFromWatch(weightFromWatch: Double, repsFromWatch: Int, setId: String) {
        val state = _workout.value
        if (!state.isActive) return
        if (setId.isNotBlank()) {
            // Complete exactly the set the watch displayed. If it's already done (double tap or a
            // stale screen) do nothing rather than ticking some other exercise's set.
            state.exercises.forEachIndexed { eIdx, ex ->
                val sIdx = ex.sets.indexOfFirst { it.id == setId }
                if (sIdx >= 0) {
                    if (!ex.sets[sIdx].completed) {
                        updateSet(eIdx, sIdx, weight = weightFromWatch, reps = repsFromWatch)
                        toggleSetCompleted(eIdx, sIdx)
                    } else pushWearSnapshot()
                    return
                }
            }
            pushWearSnapshot() // set no longer exists: resend current state
            return
        }
        completeNextPendingSet(weightFromWatch, repsFromWatch)
    }

    /** Legacy watch builds that don't send a set id. */
    private fun completeNextPendingSet(weightFromWatch: Double, repsFromWatch: Int) {
        val state = _workout.value
        if (!state.isActive) return
        val startIdx = state.focusedExerciseIndex.coerceIn(0, (state.exercises.size - 1).coerceAtLeast(0))
        val order = (startIdx until state.exercises.size) + (0 until startIdx)
        for (eIdx in order) {
            val sIdx = state.exercises[eIdx].sets.indexOfFirst { !it.completed }
            if (sIdx >= 0) {
                updateSet(eIdx, sIdx, weight = weightFromWatch, reps = repsFromWatch)
                toggleSetCompleted(eIdx, sIdx)
                return
            }
        }
    }

    private fun focusNextExercise() {
        _workout.update { state ->
            if (state.exercises.isEmpty()) state
            else state.copy(focusedExerciseIndex = (state.focusedExerciseIndex + 1) % state.exercises.size)
        }
        pushWearSnapshot()
    }

    fun startRestTimer(seconds: Int, exerciseName: String = "") {
        restJob?.cancel()
        val endsAt = System.currentTimeMillis() + seconds.coerceAtLeast(1) * 1000L
        _workout.update {
            it.copy(restRemainingSeconds = seconds, restTotalSeconds = seconds, restEndsAtEpochMs = endsAt)
        }
        restExerciseName = exerciseName
        sendRestServiceAction(RestTimerService.ACTION_UPDATE, seconds, exerciseName)
        pushWearSnapshot()
        runRestCountdown()
    }

    private var restExerciseName: String = ""

    /** Ticks the rest countdown from the stored end time (correct even if a tick was delayed). */
    private fun runRestCountdown() {
        restJob?.cancel()
        restJob = viewModelScope.launch {
            while (true) {
                val endsAt = _workout.value.restEndsAtEpochMs
                if (endsAt <= 0L) break
                val msLeft = endsAt - System.currentTimeMillis()
                val next = if (msLeft <= 0L) 0 else ((msLeft + 999L) / 1000L).toInt()
                if (next != _workout.value.restRemainingSeconds) {
                    _workout.update { it.copy(restRemainingSeconds = next) }
                    if (next > 0) {
                        sendRestServiceAction(RestTimerService.ACTION_UPDATE, next, restExerciseName)
                        pushWearSnapshot()
                    }
                }
                if (next <= 0) {
                    _workout.update {
                        it.copy(restRemainingSeconds = 0, restEndsAtEpochMs = 0L, restFinishedTrigger = System.currentTimeMillis())
                    }
                    sendRestServiceAction(RestTimerService.ACTION_ALERT_DONE, 0, restExerciseName)
                    pushWearSnapshot()
                    break
                }
                delay((msLeft % 1000L).let { if (it <= 0L) 1000L else it }.coerceIn(50L, 1000L))
            }
        }
    }

    fun adjustRestTimer(deltaSeconds: Int) {
        val cur = _workout.value
        if (cur.restEndsAtEpochMs <= 0L || cur.restRemainingSeconds <= 0) {
            // Rest already over (e.g. "+15s" pressed on the watch afterwards): start a fresh rest.
            if (deltaSeconds > 0) startRestTimer(deltaSeconds, restExerciseName)
            return
        }
        val now = System.currentTimeMillis()
        val newEnd = (cur.restEndsAtEpochMs + deltaSeconds * 1000L).coerceAtLeast(now + 5_000L)
        val remaining = ((newEnd - now + 999L) / 1000L).toInt()
        _workout.update {
            it.copy(
                restEndsAtEpochMs = newEnd,
                restRemainingSeconds = remaining,
                restTotalSeconds = maxOf(it.restTotalSeconds, remaining),
            )
        }
        sendRestServiceAction(RestTimerService.ACTION_UPDATE, remaining, restExerciseName)
        pushWearSnapshot()
        if (restJob?.isActive != true) runRestCountdown()
    }

    fun skipRestTimer() {
        restJob?.cancel()
        _workout.update { it.copy(restRemainingSeconds = 0, restTotalSeconds = 0, restEndsAtEpochMs = 0L) }
        sendRestServiceAction(RestTimerService.ACTION_STOP, 0, "")
        pushWearSnapshot()
    }

    fun finishAndSaveWorkout() {
        val cur = _workout.value
        if (!cur.isActive) return
        elapsedJob?.cancel()
        restJob?.cancel()
        sendRestServiceAction(RestTimerService.ACTION_STOP, 0, "")

        val avgHr = cur.heartRateSamples.takeIf { it.isNotEmpty() }?.average()?.toInt()
        val prCount = cur.exercises.sumOf { ex -> ex.sets.count { it.completed && it.isPr } }
        val completed = CompletedWorkout(
            id = UUID.randomUUID().toString(),
            routineId = cur.routineId,
            name = cur.workoutName.ifBlank { "Workout" },
            startedAtEpochMs = cur.startedAtEpochMs,
            finishedAtEpochMs = System.currentTimeMillis(),
            durationSeconds = elapsedSecondsSince(cur.startedAtEpochMs),
            totalVolume = cur.totalVolume,
            completedSets = cur.completedSetsCount,
            prCount = prCount,
            avgHeartRate = avgHr,
            // Only what was actually lifted goes into history; unticked sets would otherwise show
            // up as phantom sets in history, exports and sync.
            exercises = cur.exercises
                .map { ex -> ex.copy(sets = ex.sets.filter { it.completed }) }
                .filter { ex -> ex.sets.isNotEmpty() },
        )
        val newHistory = listOf(completed) + _history.value
        persist { store.saveHistory(newHistory) }
        persist { store.clearActiveWorkout() }
        _history.value = newHistory
        _lastFinishedSummary.value = completed
        exportWorkoutToHealthConnect(completed)
        _workout.value = ActiveWorkoutState()
        pushWearSnapshot()
        syncActiveWorkoutWidgetCache()

        if (_settings.value.autoSyncEnabled && _settings.value.authToken.isNotBlank()) {
            syncNow(silent = true)
        }
    }

    /** Sends the session to Health Connect so MyFitnessPal credits the lifting calories. */
    private fun exportWorkoutToHealthConnect(wk: CompletedWorkout) {
        val s = _settings.value
        if (!s.healthConnectEnabled || !s.exportWorkoutsToHealthConnect) return
        val raw = (_measurements.value.maxByOrNull { it.dateEpochMs }?.bodyWeight ?: s.startingBodyWeight ?: 80.0)
        val bodyKg = if (s.weightUnit.equals("lb", ignoreCase = true)) raw / 2.20462 else raw
        viewModelScope.launch {
            HealthConnectSyncManager.writeStrengthWorkout(
                context = getApplication(),
                workoutId = wk.id,
                title = wk.name,
                startEpochMs = wk.startedAtEpochMs,
                endEpochMs = wk.finishedAtEpochMs,
                bodyWeightKg = bodyKg,
                exerciseType = HealthConnectSyncManager.exerciseTypeFor(
                    exerciseNames = wk.exercises.map { it.exerciseName },
                    allCardio = wk.exercises.isNotEmpty() && wk.exercises.all { isCardioExercise(it.exerciseId) },
                ),
            ).onSuccess { kcal ->
                _foodSyncStatus.value = "Workout sent to Health Connect (~$kcal kcal) for MyFitnessPal"
            }
        }
    }

    fun dismissFinishedSummary() {
        _lastFinishedSummary.value = null
    }

    fun discardWorkout() {
        elapsedJob?.cancel()
        restJob?.cancel()
        sendRestServiceAction(RestTimerService.ACTION_STOP, 0, "")
        _workout.value = ActiveWorkoutState()
        persist { store.clearActiveWorkout() }
        pushWearSnapshot()
        syncActiveWorkoutWidgetCache()
    }

    fun buildWorkoutShareText(wk: CompletedWorkout): String {
        val unit = _settings.value.weightUnit
        val sb = StringBuilder()
        sb.appendLine("💪 ${wk.name} — IronPulse")
        sb.appendLine("⏱ ${wk.durationSeconds / 60} min • 🏋️ ${wk.totalVolume.toInt()} $unit • ✅ ${wk.completedSets} sets" +
            if (wk.prCount > 0) " • 🏆 ${wk.prCount} PRs!" else "")
        wk.avgHeartRate?.let { sb.appendLine("❤️ Avg HR: $it bpm") }
        sb.appendLine()
        for (ex in wk.exercises) {
            val done = ex.sets.filter { it.completed }
            if (done.isEmpty()) continue
            val setsStr = done.joinToString(", ") {
                if (com.ironpulse.app.data.TrainingInsights.isCardioSet(it)) com.ironpulse.app.data.TrainingInsights.cardioLabel(it, unit)
                else "${ProgressiveOverloadEngine.formatWeight(it.weight)}$unit×${it.reps}" + if (it.isPr) "★" else ""
            }
            sb.appendLine("• ${ex.exerciseName}: $setsStr")
        }
        return sb.toString().trim()
    }

    /** Removes a logged workout (mistakes, duplicates). PRs and targets recompute from what's left. */
    fun deleteCompletedWorkout(workoutId: String) {
        val next = _history.value.filterNot { it.id == workoutId }
        if (next.size == _history.value.size) return
        persist { store.saveHistory(next) }
        _history.value = next
        runCatching { IronPulseWidgetUpdater.refreshMacrosWidgets(getApplication()) }
    }

    /** Changes kg/lb and converts all stored and in-progress weights to the new unit. */
    fun setWeightUnit(unit: String) {
        val before = _settings.value.weightUnit
        if (before.equals(unit, ignoreCase = true)) return
        flushWrites()
        val updated = store.convertWeightUnit(unit)
        val f = if (updated.weightUnit == "lb") LocalStore.KG_TO_LB else 1.0 / LocalStore.KG_TO_LB
        fun c(v: Double): Double = (v * f * 100.0).roundToInt() / 100.0
        _workout.update { st ->
            st.copy(exercises = st.exercises.map { ex ->
                ex.copy(sets = ex.sets.map { it.copy(weight = c(it.weight), previousWeight = it.previousWeight?.let(::c)) })
            })
        }
        _settings.value = updated
        _history.value = store.loadHistory()
        _measurements.value = store.loadMeasurements()
        _checkIns.value = store.loadCheckIns()
        _progressPhotos.value = store.loadProgressPhotos()
        pushWearSnapshot()
        runCatching { IronPulseWidgetUpdater.refreshAll(getApplication()) }
    }

    /** Full JSON backup of all user data (secrets stripped). */
    fun exportBackupJson(): String {
        flushWrites()
        return store.exportAllData()
    }

    /** Restores a JSON backup and reloads every screen's state. */
    fun importBackupJson(text: String): Result<Int> = runCatching {
        flushWrites()
        val count = store.importAllData(text)
        _settings.value = store.loadSettings()
        store.loadActivePlan()?.let { _activePlan.value = it }
        _history.value = store.loadHistory()
        _measurements.value = store.loadMeasurements()
        _checkIns.value = store.loadCheckIns()
        _nutritionLogs.value = store.loadNutritionLogs()
        _recentFoods.value = store.loadRecentFoods()
        _customBarcodedFoods.value = store.loadCustomBarcodedFoods()
        _customMeals.value = store.loadCustomMeals()
        _favoriteFoods.value = store.loadFavoriteFoods()
        _userRecipes.value = store.loadUserRecipes()
        _progressPhotos.value = store.loadProgressPhotos()
        _dailyReminders.value = store.loadDailyReminders()
        _biometricHistory.value = store.loadBiometricHistory()
        runCatching { IronPulseWidgetUpdater.refreshMacrosWidgets(getApplication()) }
        count
    }

    /** Damaged data files that were preserved instead of being overwritten. */
    fun corruptDataFiles(): List<String> = store.corruptFiles()

    fun exportHistoryCsv(): String =
        store.exportHistoryCsv(_history.value, _settings.value.weightUnit)

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        var prev = _settings.value
        val updated = store.updateSettingsAtomic { current ->
            prev = current
            transform(current)
        }
        _settings.value = updated
        val ctx = getApplication<Application>()

        if (updated.biometricsAutoSyncEnabled != prev.biometricsAutoSyncEnabled) {
            runCatching { BiometricsSyncScheduler.schedulePeriodic(ctx, updated.biometricsAutoSyncEnabled) }
        }
        if (updated.coachNotificationsWanted() != prev.coachNotificationsWanted()) {
            runCatching { com.ironpulse.app.service.CoachNotificationsScheduler.schedule(ctx, updated.coachNotificationsWanted()) }
        }
        if (updated.foodImportEnabled() != prev.foodImportEnabled() || updated.foodSource != prev.foodSource) {
            runCatching { NutritionSyncScheduler.schedulePeriodic(ctx, updated.foodImportEnabled()) }
            if (updated.foodImportEnabled()) syncFoodDiary(silent = false)
        }

        val widgetRelevantChanged =
            updated.waterGoalMl != prev.waterGoalMl ||
                updated.dailyWaterMlByDate != prev.dailyWaterMlByDate ||
                updated.dailyStepGoal != prev.dailyStepGoal ||
                updated.useWearableActivityInTdee != prev.useWearableActivityInTdee ||
                updated.customCalorieTarget != prev.customCalorieTarget ||
                updated.fitnessGoal != prev.fitnessGoal ||
                updated.weeklyWorkoutGoal != prev.weeklyWorkoutGoal ||
                updated.weightUnit != prev.weightUnit
        if (widgetRelevantChanged) {
            runCatching { IronPulseWidgetUpdater.refreshAll(ctx) }
        }
    }

    // ==================== CUSTOM DAILY REMINDERS & HABITS ====================

    fun toggleDailyReminder(id: String) {
        val updated = store.toggleReminderCompletionAtomic(id, todayDateKey())
        _dailyReminders.value = updated
        runCatching { IronPulseWidgetUpdater.refreshHabitsWidgets(getApplication()) }
    }

    fun addCustomReminder(
        title: String,
        emoji: String = "✅",
        notifyEnabled: Boolean = false,
        notifyHour: Int = 9,
        notifyMinute: Int = 0,
        presetKey: String? = null,
    ) {
        val cleanTitle = title.trim()
        if (cleanTitle.isBlank()) return
        val current = store.loadDailyReminders()
        if (presetKey != null && current.any { it.presetKey == presetKey }) return
        val nextSort = (current.maxOfOrNull { it.sortOrder } ?: -1) + 1
        val reminder = CustomDailyReminder(
            id = UUID.randomUUID().toString(),
            title = cleanTitle,
            emoji = emoji.trim().ifBlank { "✅" },
            enabled = true,
            notifyEnabled = notifyEnabled,
            notifyHour = notifyHour.coerceIn(0, 23),
            notifyMinute = notifyMinute.coerceIn(0, 59),
            sortOrder = nextSort,
            presetKey = presetKey,
        )
        val updated = current + reminder
        persist { store.saveDailyReminders(updated) }
        _dailyReminders.value = updated
        val app = getApplication<Application>()
        if (reminder.enabled && reminder.notifyEnabled) {
            runCatching { CustomReminderScheduler.schedule(app, reminder) }
        }
        runCatching { IronPulseWidgetUpdater.refreshHabitsWidgets(app) }
    }

    fun updateCustomReminder(updated: CustomDailyReminder) {
        val current = store.loadDailyReminders()
        val normalized = updated.copy(
            title = updated.title.trim().ifBlank { "Daily Habit" },
            emoji = updated.emoji.trim().ifBlank { "✅" },
            notifyHour = updated.notifyHour.coerceIn(0, 23),
            notifyMinute = updated.notifyMinute.coerceIn(0, 59),
        )
        val next = current.map { if (it.id == normalized.id) normalized else it }
        persist { store.saveDailyReminders(next) }
        _dailyReminders.value = next
        val app = getApplication<Application>()
        if (normalized.enabled && normalized.notifyEnabled) {
            runCatching { CustomReminderScheduler.schedule(app, normalized) }
        } else {
            runCatching { CustomReminderScheduler.cancel(app, normalized.id) }
        }
        runCatching { IronPulseWidgetUpdater.refreshHabitsWidgets(app) }
    }

    fun deleteCustomReminder(id: String) {
        val current = store.loadDailyReminders()
        val next = current.filterNot { it.id == id }
            .sortedBy { it.sortOrder }
            .mapIndexed { idx, item -> item.copy(sortOrder = idx) }
        persist { store.saveDailyReminders(next) }
        _dailyReminders.value = next
        val app = getApplication<Application>()
        runCatching { CustomReminderScheduler.cancel(app, id) }
        runCatching { IronPulseWidgetUpdater.refreshHabitsWidgets(app) }
    }

    fun moveCustomReminder(id: String, moveUp: Boolean) {
        val sorted = store.loadDailyReminders().sortedBy { it.sortOrder }.toMutableList()
        val idx = sorted.indexOfFirst { it.id == id }
        if (idx < 0) return
        val targetIdx = if (moveUp) idx - 1 else idx + 1
        if (targetIdx !in sorted.indices) return
        val item = sorted.removeAt(idx)
        sorted.add(targetIdx, item)
        val reindexed = sorted.mapIndexed { i, r -> r.copy(sortOrder = i) }
        persist { store.saveDailyReminders(reindexed) }
        _dailyReminders.value = reindexed
        runCatching { IronPulseWidgetUpdater.refreshHabitsWidgets(getApplication()) }
    }

    // ==================== UNIFIED BIOMETRICS & HEALTH CONNECT ====================

    fun refreshHealthConnectState() {
        val app = getApplication<Application>()
        _healthConnectAvailability.value = HealthConnectSyncManager.checkAvailability(app)
        viewModelScope.launch {
            val granted = withContext(Dispatchers.IO) { HealthConnectSyncManager.grantedPermissions(app) }
            val wanted = withContext(Dispatchers.IO) { HealthConnectSyncManager.requestedPermissions(app) }
            _healthConnectGranted.value = withContext(Dispatchers.IO) { HealthConnectSyncManager.hasCorePermissions(app) }
            // When Health Connect can't be asked, keep what the permission sheet last reported.
            if (granted != null) {
                _healthConnectMissing.value = HealthConnectSyncManager.missingLabels(granted, wanted)
                applyAllowAll(granted)
            }
        }
    }

    /** The "Allow everything in Health Connect" button was tapped. */
    fun beginHealthConnectAllowAll(nowMs: Long = System.currentTimeMillis()) {
        allowAllUntilMs = nowMs + ALLOW_ALL_WINDOW_MS
        allowAllDone.clear()
    }

    /** Turns on "send workouts" and "send food and water" once each, when their permissions are in [granted]. */
    private fun applyAllowAll(granted: Set<String>, nowMs: Long = System.currentTimeMillis()) {
        if (nowMs > allowAllUntilMs) return
        if (granted.containsAll(HealthConnectSyncManager.WRITE_PERMISSIONS) && allowAllDone.add("workouts")) {
            if (!_settings.value.exportWorkoutsToHealthConnect) updateSettings { it.copy(exportWorkoutsToHealthConnect = true) }
        }
        if (granted.containsAll(HealthConnectSyncManager.FOOD_WRITE_PERMISSIONS) && allowAllDone.add("food")) {
            if (!_settings.value.writeFoodToHealthConnect) setWriteFoodToHealthConnect(true)
        }
        if (granted.any { it in HealthConnectSyncManager.REQUIRED_READ_PERMISSIONS } && allowAllDone.add("read")) {
            if (!_settings.value.healthConnectEnabled) updateSettings { it.copy(healthConnectEnabled = true) }
        }
    }

    /** Turns the food/water mirror on or off. Turning it on also sends the last week once permission exists. */
    fun setWriteFoodToHealthConnect(enabled: Boolean) {
        updateSettings { it.copy(writeFoodToHealthConnect = enabled) }
        if (enabled) backfillFoodToHealthConnect()
    }

    private fun backfillFoodToHealthConnect() {
        if (!_settings.value.writeFoodToHealthConnect) return
        val app = getApplication<Application>()
        val cutoff = LocalDate.now().minusDays(6).toString()
        val recent = _nutritionLogs.value.filter { !it.isImported && it.dateKey >= cutoff }
        val water = _settings.value.dailyWaterMlByDate.filterKeys { it >= cutoff }
        viewModelScope.launch(Dispatchers.IO) {
            if (!HealthConnectSyncManager.hasFoodWritePermission(app)) return@launch
            HealthConnectSyncManager.writeNutritionEntries(app, recent)
            water.forEach { (day, ml) -> HealthConnectSyncManager.writeWaterTotal(app, day, ml) }
        }
    }

    /**
     * [granted] is what the permission sheet reports as allowed. With [enableAll] (the "Allow
     * everything" button) IronPulse's own Health Connect switches are turned on to match.
     */
    fun onHealthConnectPermissionsResult(granted: Set<String>, enableAll: Boolean = false) {
        if (enableAll) {
            if (System.currentTimeMillis() > allowAllUntilMs) beginHealthConnectAllowAll()
            applyAllowAll(granted)
        }
        backfillFoodToHealthConnect()
        viewModelScope.launch {
            val app = getApplication<Application>()
            // "Send food to Health Connect" can't stay on without the permission: it would silently do nothing.
            if (_settings.value.writeFoodToHealthConnect) {
                val canWrite = granted.containsAll(HealthConnectSyncManager.FOOD_WRITE_PERMISSIONS) ||
                    withContext(Dispatchers.IO) { HealthConnectSyncManager.hasFoodWritePermission(app) }
                if (!canWrite) {
                    updateSettings { it.copy(writeFoodToHealthConnect = false) }
                    _foodSyncStatus.value = "Allow Nutrition and Hydration (write) in Health Connect to send food there."
                }
            }
            val coreGranted = withContext(Dispatchers.IO) {
                HealthConnectSyncManager.hasCorePermissions(app)
            } || granted.any { it.endsWith(".READ_STEPS") || it.endsWith(".READ_HEART_RATE") }
            _healthConnectGranted.value = coreGranted
            val nowGranted = withContext(Dispatchers.IO) { HealthConnectSyncManager.grantedPermissions(app) } ?: granted
            val wanted = withContext(Dispatchers.IO) { HealthConnectSyncManager.requestedPermissions(app) }
            _healthConnectMissing.value = HealthConnectSyncManager.missingLabels(nowGranted, wanted)
            if (coreGranted) {
                updateSettings { it.copy(healthConnectEnabled = true) }
                syncAllBiometricsNow(triggerWatchPull = true)
            } else if (granted.isNotEmpty()) {
                _biometricsSyncStatus.value = "Please allow at least Steps or Heart Rate in Health Connect."
            } else {
                _biometricsSyncStatus.value = "Health Connect permissions were not granted."
            }
        }
    }

    fun syncAllBiometricsNow(triggerWatchPull: Boolean = true) {
        runBiometricsSync(triggerWatchPull = triggerWatchPull, silent = false)
    }

    private fun runBiometricsSync(triggerWatchPull: Boolean, silent: Boolean) {
        if (biometricsSyncJob?.isActive == true) return
        biometricsSyncJob = viewModelScope.launch {
            _biometricsSyncing.value = true
            if (!silent) {
                _biometricsSyncStatus.value = "Syncing Watch, Health Connect & Fitbit Air..."
            }
            try {
                val app = getApplication<Application>()
                val result = BiometricsSyncCoordinator.syncAll(app, triggerWatchPull = triggerWatchPull)
                lastAutoBiometricsSyncMs = System.currentTimeMillis()
                result.snapshot?.let { _fitbitSnapshot.value = it }
                _biometricHistory.value = store.loadBiometricHistory()
                _measurements.value = store.loadMeasurements()
                if (!silent || result.syncedSources.isNotEmpty()) {
                    _biometricsSyncStatus.value = result.summaryMessage
                    _fitbitStatus.value = result.summaryMessage
                }
                pushWearSnapshot()
                runCatching { IronPulseWidgetUpdater.refreshAll(app) }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                if (!silent) {
                    val err = "Biometrics sync failed: ${t.message ?: "unexpected error"}"
                    _biometricsSyncStatus.value = err
                    _fitbitStatus.value = err
                }
            } finally {
                _biometricsSyncing.value = false
            }
        }
    }



    fun authenticateServer(email: String, password: String, username: String, isRegister: Boolean) {
        viewModelScope.launch {
            _syncMessage.value = if (isRegister) "Creating account..." else "Signing in..."
            val res = store.loginOrRegister(
                serverUrl = _settings.value.serverUrl,
                email = email,
                password = password,
                username = username,
                isRegister = isRegister,
            )
            res.onSuccess { token ->
                updateSettings {
                    it.copy(authToken = token, userEmail = email, username = username.ifBlank { email })
                }
                _syncMessage.value = "Connected to server!"
                if (isRegister && !_settings.value.hasSeenFeatureGuide) {
                    _showFeatureGuide.value = true
                }
            }.onFailure { err ->
                _syncMessage.value = "Auth failed: ${err.message}"
            }
        }
    }

    fun syncNow(silent: Boolean = false) {
        viewModelScope.launch {
            if (!silent) _syncMessage.value = "Syncing workouts, body metrics & food..."
            val res = store.syncAllToServer(_settings.value, _history.value, _measurements.value)
            res.onSuccess { (wCount, mCount) ->
                foodServerSyncJob?.cancel()
                val web = syncFoodWithServerNow()
                val food = when (web) {
                    null -> " Food sync failed; it will try again."
                    0 -> " Food diary sent."
                    else -> " Food diary sent; $web food${if (web == 1) "" else "s"} from the website."
                }
                _syncMessage.value = "Synced $wCount workouts & $mCount body logs to server.$food"
            }.onFailure { err ->
                if (!silent) _syncMessage.value = "Sync failed: ${err.message}"
            }
        }
    }

    fun testFitbitMcpConnection() {
        viewModelScope.launch {
            _fitbitStatus.value = "Testing Fitbit Air MCP connection..."
            val res = store.testFitbitMcpConnection(_settings.value)
            res.onSuccess { (device, msg) ->
                updateSettings { it.copy(fitbitMcpEnabled = true, fitbitPairedDevice = device) }
                _fitbitStatus.value = msg
            }.onFailure { err ->
                _fitbitStatus.value = "MCP test failed: ${err.message}"
            }
        }
    }

    fun syncFitbitAirNow() {
        val cur = _settings.value
        if (!cur.fitbitMcpEnabled && (cur.fitbitMcpUrl.isNotBlank() || cur.authToken.isNotBlank())) {
            updateSettings { it.copy(fitbitMcpEnabled = true) }
        }
        syncAllBiometricsNow(triggerWatchPull = true)
    }

    private fun syncActiveWorkoutWidgetCache() {
        val cur = _workout.value
        if (cur.isActive) {
            ActiveWorkoutWidgetCache.update(
                ActiveWorkoutBadge(
                    isActive = true,
                    workoutName = cur.workoutName.ifBlank { "Workout" },
                    completedSets = cur.completedSetsCount,
                )
            )
        } else {
            ActiveWorkoutWidgetCache.update(null)
        }
        runCatching { IronPulseWidgetUpdater.refreshMacrosWidgets(getApplication()) }
        // The training widget reads history from disk, so it is redrawn once the queued saves have landed.
        persist { runCatching { IronPulseWidgetUpdater.refreshTrainingWidgets(getApplication()) } }
    }

    private fun startElapsedClock() {
        elapsedJob?.cancel()
        elapsedJob = viewModelScope.launch {
            while (_workout.value.isActive) {
                // Derived from the wall clock so time spent asleep/killed is never lost.
                _workout.update {
                    it.copy(elapsedSeconds = elapsedSecondsSince(it.startedAtEpochMs))
                }
                delay(1000)
            }
        }
    }

    private fun elapsedSecondsSince(startedAtEpochMs: Long): Int =
        ((System.currentTimeMillis() - startedAtEpochMs) / 1000L).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()

    /** Brings back a workout that was in progress when the process was killed. */
    private fun restoreActiveWorkout() {
        val saved = runCatching { store.loadActiveWorkout() }.getOrNull() ?: return
        if (!saved.isActive || saved.startedAtEpochMs <= 0L) {
            persist { store.clearActiveWorkout() }
            return
        }
        _workout.value = saved.copy(
            elapsedSeconds = elapsedSecondsSince(saved.startedAtEpochMs),
            restRemainingSeconds = 0,
            restTotalSeconds = 0,
            restEndsAtEpochMs = 0L,
            liveHeartRate = null,
        )
        startElapsedClock()
        pushWearSnapshot()
        syncActiveWorkoutWidgetCache()
    }

    /**
     * Writes the active workout to disk shortly after every meaningful change (sets, weights,
     * exercises) so an Android process kill mid-session never loses logged sets. Ticking fields
     * (elapsed clock, rest countdown, live HR) are ignored so we don't write every second.
     */
    @OptIn(kotlinx.coroutines.FlowPreview::class)
    private fun persistActiveWorkoutOnChange() {
        viewModelScope.launch(Dispatchers.IO) {
            _workout
                .map { it.copy(elapsedSeconds = 0, restRemainingSeconds = 0, restTotalSeconds = 0, restEndsAtEpochMs = 0L, restFinishedTrigger = 0L, liveHeartRate = null) }
                .distinctUntilChanged()
                .debounce(400)
                .collect { snapshot ->
                    if (snapshot.isActive) store.saveActiveWorkout(snapshot) else store.clearActiveWorkout()
                }
        }
    }

    private var badgeCacheKey: String? = null
    private var badgeCacheValue: String = ""

    /**
     * The watch snapshot is pushed every second during rest; recomputing the overload
     * recommendation over the full history each time is wasted work, so cache it until the
     * exercise, history or relevant settings change.
     */
    private fun cachedRecommendationBadge(exerciseId: String, targetReps: String): String {
        val s = _settings.value
        val key = "$exerciseId|$targetReps|${System.identityHashCode(_history.value)}|${s.weightUnit}|${s.deloadModeEnabled}"
        if (key != badgeCacheKey) {
            badgeCacheValue = recommendationFor(exerciseId, targetReps).badge
            badgeCacheKey = key
        }
        return badgeCacheValue
    }

    private fun pushWearSnapshot() {
        wearBridge.pushSnapshot(
            WorkoutFactory.wearSnapshot(
                state = _workout.value,
                weightUnit = _settings.value.weightUnit,
                fitbit = _fitbitSnapshot.value,
                badgeFor = ::cachedRecommendationBadge,
            )
        )
    }

    /** Keeps the watch's routine list in step with the active plan (also sends it once on app start). */
    private fun publishRoutinesToWatchOnChange() {
        viewModelScope.launch {
            _activePlan.collect { plan ->
                wearBridge.publishRoutines(
                    WearRoutines.build(plan?.routines.orEmpty(), ProgressiveOverloadEngine.dayKeyOf())
                )
            }
        }
    }

    private fun sendRestServiceAction(action: String, remaining: Int, exerciseName: String) {
        val ctx = getApplication<Application>()
        val intent = Intent(ctx, RestTimerService::class.java).apply {
            this.action = action
            putExtra(RestTimerService.EXTRA_REMAINING, remaining)
            putExtra(RestTimerService.EXTRA_EXERCISE, exerciseName)
            putExtra(RestTimerService.EXTRA_VIBRATE, _settings.value.vibrationAlertsEnabled)
            putExtra(RestTimerService.EXTRA_SOUND, _settings.value.soundAlertsEnabled)
        }
        runCatching {
            if (action == RestTimerService.ACTION_UPDATE && remaining > 0) {
                ContextCompat.startForegroundService(ctx, intent)
            } else {
                ctx.startService(intent)
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        WatchWorkoutStarter.detachHost(watchStartHost)
        wearBridge.stopListening()
    }

    companion object {
        private const val AUTO_BIOMETRICS_SYNC_DEBOUNCE_MS = 5 * 60_000L
        private const val ALLOW_ALL_WINDOW_MS = 10 * 60_000L
        internal fun sanitizeProduct(product: ScannedFoodProduct): ScannedFoodProduct {
            val safeServingGrams = product.servingGrams.safeFinite(100.0).coerceIn(NutritionEngine.MIN_SERVING_GRAMS, 5000.0)
            return product.copy(
                barcode = product.barcode.trim(),
                name = product.name.trim().ifBlank { "Food Item" },
                brand = product.brand.trim(),
                servingSizeLabel = product.servingSizeLabel.trim().ifBlank { "${safeServingGrams.roundToInt()}g" },
                servingGrams = safeServingGrams,
                caloriesPer100g = product.caloriesPer100g.safeFinite().coerceIn(0.0, 10_000.0),
                proteinPer100g = product.proteinPer100g.safeFinite().coerceIn(0.0, 1_000.0),
                carbsPer100g = product.carbsPer100g.safeFinite().coerceIn(0.0, 1_000.0),
                fatPer100g = product.fatPer100g.safeFinite().coerceIn(0.0, 1_000.0),
                fiberPer100g = product.fiberPer100g.safeFinite().coerceIn(0.0, 1_000.0),
                sugarPer100g = product.sugarPer100g.safeFinite().coerceIn(0.0, 1_000.0),
                saturatedFatPer100g = product.saturatedFatPer100g.safeFinite().coerceIn(0.0, 1_000.0),
                sodiumMgPer100g = product.sodiumMgPer100g.safeFinite().coerceIn(0.0, 100_000.0),
            )
        }

        internal fun evictFromVaultAndCache(
            barcodeOrName: String,
            vault: List<ScannedFoodProduct>,
            cache: List<ScannedFoodProduct>,
        ): Pair<List<ScannedFoodProduct>, List<ScannedFoodProduct>> {
            val target = barcodeOrName.trim()
            if (target.isEmpty()) return vault to cache
            val targetDigits = BarcodeNormalizer.cleanDigits(target)
            fun matchesTarget(item: ScannedFoodProduct): Boolean {
                val matchesGtin = target.length >= 6 && targetDigits.length >= 6 &&
                    BarcodeNormalizer.matchesSameGtin(item.barcode, target)
                val matchesExactBarcode = target.length >= 6 && item.barcode == target
                val matchesName = item.name == target
                return matchesGtin || matchesExactBarcode || matchesName
            }

            val removed = vault.filter(::matchesTarget)
            val nextVault = vault.filterNot(::matchesTarget)
            val nextCache = cache.filterNot { cached ->
                matchesTarget(cached) || removed.any { rem ->
                    val remDigits = BarcodeNormalizer.cleanDigits(rem.barcode)
                    remDigits.length >= 6 && BarcodeNormalizer.matchesSameGtin(cached.barcode, rem.barcode)
                }
            }
            return nextVault to nextCache
        }

        internal fun chooseFoodSourceOnUpgrade(currentSource: String, logs: List<NutritionLogEntry>): String =
            if (currentSource == FoodSource.MYFITNESSPAL && logs.none { it.isImported }) FoodSource.IRONPULSE
            else currentSource

        internal fun buildScannedNutritionEntry(
            product: ScannedFoodProduct,
            grams: Double,
            mealSlot: String,
            source: String,
            dateKey: String,
            timestampMs: Long,
        ): Pair<NutritionLogEntry, ScannedFoodProduct> {
            val cleanProd = sanitizeProduct(product)
            val safeGrams = grams.takeIf { it.isFinite() }?.coerceIn(1.0, 5000.0)
                ?: cleanProd.servingGrams.takeIf { it.isFinite() }?.coerceIn(1.0, 5000.0)
                ?: 100.0
            val scaled = NutritionEngine.scaleProductByGrams(cleanProd, safeGrams)
            val safeServings = (safeGrams / cleanProd.servingGrams.coerceAtLeast(1.0))
                .safeFinite(1.0)
                .coerceIn(0.01, 1000.0)
            val entry = NutritionLogEntry(
                id = UUID.randomUUID().toString(),
                dateKey = dateKey,
                mealSlot = mealSlot.lowercase().ifBlank { "snacks" },
                name = cleanProd.name,
                brand = cleanProd.brand,
                barcode = cleanProd.barcode.ifBlank { null },
                servings = safeServings,
                servingLabel = "${safeGrams.roundToInt()}g",
                calories = scaled.calories,
                proteinGrams = scaled.proteinGrams,
                carbsGrams = scaled.carbsGrams,
                fatGrams = scaled.fatGrams,
                fiberGrams = scaled.fiberGrams,
                sugarGrams = scaled.sugarGrams,
                saturatedFatGrams = scaled.saturatedFatGrams,
                sodiumMg = scaled.sodiumMg.toDouble(),
                source = source,
                imageUrl = cleanProd.imageUrl,
                loggedAtEpochMs = timestampMs,
            )
            return entry to cleanProd
        }
    }
}

private fun Double.safeFinite(default: Double = 0.0): Double =
    if (isFinite()) this else default

/** Food diary import from Health Connect is on when HC is enabled and IronPulse isn't the sole food log. */
/** The hourly coaching worker only needs to run when one of its notifications is on. */
fun AppSettings.coachNotificationsWanted(): Boolean = proteinNudgeEnabled || weeklyReviewEnabled

fun AppSettings.foodImportEnabled(): Boolean = healthConnectEnabled && foodSource != FoodSource.IRONPULSE
