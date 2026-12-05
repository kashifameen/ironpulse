package com.ironpulse.app

import android.app.Application
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ironpulse.app.data.ExerciseRepository
import com.ironpulse.app.data.LocalStore
import com.ironpulse.app.data.PlanGenerator
import com.ironpulse.app.data.WearSyncBridge
import com.ironpulse.app.service.RestTimerService
import com.ironpulse.shared.ActiveExerciseLog
import com.ironpulse.shared.AppSettings
import com.ironpulse.shared.CompletedWorkout
import com.ironpulse.shared.Exercise
import com.ironpulse.shared.LoggedSet
import com.ironpulse.shared.SetType
import com.ironpulse.shared.WearWorkoutSnapshot
import com.ironpulse.shared.WorkoutPlan
import com.ironpulse.shared.WorkoutRoutine
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class ActiveWorkoutState(
    val isActive: Boolean = false,
    val routineId: String? = null,
    val workoutName: String = "",
    val startedAtEpochMs: Long = 0L,
    val elapsedSeconds: Int = 0,
    val exercises: List<ActiveExerciseLog> = emptyList(),
    val restRemainingSeconds: Int = 0,
    val restTotalSeconds: Int = 0,
    val restFinishedTrigger: Long = 0L,
    val liveHeartRate: Int? = null,
    val heartRateSamples: List<Int> = emptyList(),
) {
    val totalVolume: Double
        get() = exercises.sumOf { ex ->
            ex.sets.filter { it.completed && it.setType != SetType.WARMUP }
                .sumOf { it.weight * it.reps }
        }

    val completedSetsCount: Int
        get() = exercises.sumOf { ex -> ex.sets.count { it.completed } }
}

class IronPulseViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = ExerciseRepository(app)
    private val store = LocalStore(app)

    val allExercises: List<Exercise> = repo.loadAll()
    val muscleGroups: List<String> = repo.allMuscleGroups()
    val equipmentList: List<String> = repo.allEquipment()
    val categories: List<String> = repo.allCategories()

    private val _settings = MutableStateFlow(store.loadSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _activePlan = MutableStateFlow(
        store.loadActivePlan() ?: PlanGenerator.generate(
            allExercises = allExercises,
            goal = "muscle_building",
            splitType = "bro_split",
            trainingDays = listOf("MON", "TUE", "WED", "THU", "FRI"),
            equipmentProfile = "full_gym",
        ).also { store.saveActivePlan(it) }
    )
    val activePlan: StateFlow<WorkoutPlan?> = _activePlan.asStateFlow()

    private val _history = MutableStateFlow(store.loadHistory())
    val history: StateFlow<List<CompletedWorkout>> = _history.asStateFlow()

    private val _workout = MutableStateFlow(ActiveWorkoutState())
    val workout: StateFlow<ActiveWorkoutState> = _workout.asStateFlow()

    private val _connectedWatch = MutableStateFlow<String?>(null)
    val connectedWatch: StateFlow<String?> = _connectedWatch.asStateFlow()

    private val _syncMessage = MutableStateFlow<String?>(null)
    val syncMessage: StateFlow<String?> = _syncMessage.asStateFlow()

    private var elapsedJob: Job? = null
    private var restJob: Job? = null

    private val wearBridge = WearSyncBridge(
        context = app,
        scope = viewModelScope,
        onCompleteSetFromWatch = { weight, reps -> completeNextPendingSet(weight, reps) },
        onAdjustRestFromWatch = { delta -> adjustRestTimer(delta) },
        onSkipRestFromWatch = { skipRestTimer() },
        onHeartRateFromWatch = { bpm ->
            _workout.update {
                if (!it.isActive) it
                else it.copy(liveHeartRate = bpm, heartRateSamples = it.heartRateSamples + bpm)
            }
        },
    )

    init {
        wearBridge.startListening()
        refreshConnectedWatch()
    }

    fun refreshConnectedWatch() {
        viewModelScope.launch {
            _connectedWatch.value = wearBridge.checkConnectedWatchName()
        }
    }

    fun searchExercises(
        query: String,
        muscle: String?,
        equipment: String?,
        category: String?,
    ): List<Exercise> = repo.search(query, muscle, equipment, category)

    fun generateAndSavePlan(
        goal: String,
        splitType: String,
        trainingDays: List<String>,
        equipmentProfile: String,
        experienceLevel: String = "intermediate",
    ) {
        val plan = PlanGenerator.generate(
            allExercises = allExercises,
            goal = goal,
            splitType = splitType,
            trainingDays = trainingDays,
            equipmentProfile = equipmentProfile,
            experienceLevel = experienceLevel,
        )
        store.saveActivePlan(plan)
        _activePlan.value = plan
    }

    fun startWorkoutFromRoutine(routine: WorkoutRoutine) {
        val exerciseMap = allExercises.associateBy { it.id }
        val logs = routine.exercises.map { item ->
            val ex = exerciseMap[item.exerciseId]
            val defaultReps = item.targetReps.substringBefore("-").toIntOrNull() ?: 10
            val sets = (1..item.targetSets).map { idx ->
                LoggedSet(
                    id = UUID.randomUUID().toString(),
                    setNumber = idx,
                    weight = 20.0,
                    reps = defaultReps,
                    restSeconds = item.restSeconds,
                )
            }
            ActiveExerciseLog(
                exerciseId = item.exerciseId,
                exerciseName = item.exerciseName,
                primaryMuscles = ex?.primaryMuscles.orEmpty(),
                restSeconds = item.restSeconds,
                notes = item.notes,
                sets = sets,
            )
        }
        startWorkoutSession(routine.id, routine.name, logs)
    }

    fun startEmptyWorkout(name: String = "Quick Workout") {
        startWorkoutSession(null, name, emptyList())
    }

    private fun startWorkoutSession(
        routineId: String?,
        name: String,
        exercises: List<ActiveExerciseLog>,
    ) {
        _workout.value = ActiveWorkoutState(
            isActive = true,
            routineId = routineId,
            workoutName = name,
            startedAtEpochMs = System.currentTimeMillis(),
            exercises = exercises,
        )
        startElapsedClock()
        pushWearSnapshot()
    }

    fun addExerciseToActiveWorkout(exercise: Exercise) {
        val rest = _settings.value.defaultRestSeconds
        val newLog = ActiveExerciseLog(
            exerciseId = exercise.id,
            exerciseName = exercise.name,
            primaryMuscles = exercise.primaryMuscles,
            restSeconds = rest,
            sets = listOf(
                LoggedSet(UUID.randomUUID().toString(), 1, weight = 20.0, reps = 10, restSeconds = rest),
                LoggedSet(UUID.randomUUID().toString(), 2, weight = 20.0, reps = 10, restSeconds = rest),
                LoggedSet(UUID.randomUUID().toString(), 3, weight = 20.0, reps = 10, restSeconds = rest),
            ),
        )
        _workout.update { it.copy(exercises = it.exercises + newLog) }
        pushWearSnapshot()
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
                        )
                    )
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
                        )
                    }
                )
            }
            state.copy(exercises = updated)
        }
        pushWearSnapshot()
    }

    fun toggleSetCompleted(exerciseIndex: Int, setIndex: Int) {
        val best1RmMap = store.best1RmByExercise(_history.value)
        var triggerRestSeconds: Int? = null
        var nextExerciseName = ""

        _workout.update { state ->
            val updated = state.exercises.mapIndexed { eIdx, ex ->
                if (eIdx != exerciseIndex) ex
                else ex.copy(
                    sets = ex.sets.mapIndexed { sIdx, s ->
                        if (sIdx != setIndex) s
                        else {
                            val nowCompleted = !s.completed
                            val est1Rm = if (s.weight > 0 && s.reps > 0) s.weight * (1.0 + s.reps / 30.0) else 0.0
                            val prevBest = best1RmMap[ex.exerciseId] ?: 0.0
                            val isPr = nowCompleted && s.setType != SetType.WARMUP && est1Rm > 0 && est1Rm > prevBest
                            if (nowCompleted) {
                                triggerRestSeconds = ex.restSeconds
                                nextExerciseName = ex.exerciseName
                            }
                            s.copy(completed = nowCompleted, isPr = isPr)
                        }
                    }
                )
            }
            state.copy(exercises = updated)
        }

        triggerRestSeconds?.let { startRestTimer(it, nextExerciseName) }
        pushWearSnapshot()
    }

    private fun completeNextPendingSet(weightFromWatch: Double, repsFromWatch: Int) {
        val state = _workout.value
        if (!state.isActive) return
        for (eIdx in state.exercises.indices) {
            val sIdx = state.exercises[eIdx].sets.indexOfFirst { !it.completed }
            if (sIdx >= 0) {
                updateSet(eIdx, sIdx, weight = weightFromWatch, reps = repsFromWatch)
                toggleSetCompleted(eIdx, sIdx)
                return
            }
        }
    }

    fun startRestTimer(seconds: Int, exerciseName: String = "") {
        restJob?.cancel()
        _workout.update {
            it.copy(restRemainingSeconds = seconds, restTotalSeconds = seconds)
        }
        sendRestServiceAction(RestTimerService.ACTION_UPDATE, seconds, exerciseName)
        pushWearSnapshot()

        restJob = viewModelScope.launch {
            while (_workout.value.restRemainingSeconds > 0) {
                delay(1000)
                val next = (_workout.value.restRemainingSeconds - 1).coerceAtLeast(0)
                _workout.update { it.copy(restRemainingSeconds = next) }
                if (next > 0) {
                    sendRestServiceAction(RestTimerService.ACTION_UPDATE, next, exerciseName)
                    pushWearSnapshot()
                } else {
                    _workout.update {
                        it.copy(restFinishedTrigger = System.currentTimeMillis())
                    }
                    sendRestServiceAction(RestTimerService.ACTION_ALERT_DONE, 0, exerciseName)
                    pushWearSnapshot()
                }
            }
        }
    }

    fun adjustRestTimer(deltaSeconds: Int) {
        val cur = _workout.value.restRemainingSeconds
        val updated = (cur + deltaSeconds).coerceAtLeast(5)
        val total = maxOf(_workout.value.restTotalSeconds, updated)
        _workout.update { it.copy(restRemainingSeconds = updated, restTotalSeconds = total) }
        pushWearSnapshot()
    }

    fun skipRestTimer() {
        restJob?.cancel()
        _workout.update { it.copy(restRemainingSeconds = 0, restTotalSeconds = 0) }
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
            durationSeconds = cur.elapsedSeconds,
            totalVolume = cur.totalVolume,
            completedSets = cur.completedSetsCount,
            prCount = prCount,
            avgHeartRate = avgHr,
            exercises = cur.exercises,
        )
        val newHistory = listOf(completed) + _history.value
        store.saveHistory(newHistory)
        _history.value = newHistory
        _workout.value = ActiveWorkoutState()
        pushWearSnapshot()
    }

    fun discardWorkout() {
        elapsedJob?.cancel()
        restJob?.cancel()
        sendRestServiceAction(RestTimerService.ACTION_STOP, 0, "")
        _workout.value = ActiveWorkoutState()
        pushWearSnapshot()
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val updated = transform(_settings.value)
        store.saveSettings(updated)
        _settings.value = updated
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
            }.onFailure { err ->
                _syncMessage.value = "Auth failed: ${err.message}"
            }
        }
    }

    fun syncNow() {
        viewModelScope.launch {
            _syncMessage.value = "Syncing with self-hosted server..."
            val res = store.syncWorkoutsToServer(_settings.value, _history.value)
            res.onSuccess { count ->
                _syncMessage.value = "Synced $count workouts to your server."
            }.onFailure { err ->
                _syncMessage.value = "Sync failed: ${err.message}"
            }
        }
    }

    private fun startElapsedClock() {
        elapsedJob?.cancel()
        elapsedJob = viewModelScope.launch {
            while (_workout.value.isActive) {
                delay(1000)
                _workout.update { it.copy(elapsedSeconds = it.elapsedSeconds + 1) }
            }
        }
    }

    private fun pushWearSnapshot() {
        val cur = _workout.value
        val activeEx = cur.exercises.firstOrNull { ex -> ex.sets.any { !it.completed } }
            ?: cur.exercises.lastOrNull()
        val activeSet = activeEx?.sets?.firstOrNull { !it.completed } ?: activeEx?.sets?.lastOrNull()

        wearBridge.pushSnapshot(
            WearWorkoutSnapshot(
                isActive = cur.isActive,
                workoutName = cur.workoutName,
                elapsedSeconds = cur.elapsedSeconds,
                currentExerciseName = activeEx?.exerciseName ?: "Add an exercise",
                currentSetNumber = activeSet?.setNumber ?: 1,
                totalSetsForExercise = activeEx?.sets?.size ?: 0,
                targetWeight = activeSet?.weight ?: 0.0,
                targetReps = activeSet?.reps ?: 10,
                weightUnit = _settings.value.weightUnit,
                restRemainingSeconds = cur.restRemainingSeconds,
                restTotalSeconds = cur.restTotalSeconds,
                restFinishedTrigger = cur.restFinishedTrigger,
                completedSetsCount = cur.completedSetsCount,
                totalVolume = cur.totalVolume,
            )
        )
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
        wearBridge.stopListening()
    }
}
