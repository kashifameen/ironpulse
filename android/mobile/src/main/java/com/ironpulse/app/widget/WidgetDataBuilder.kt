package com.ironpulse.app.widget

import com.ironpulse.app.data.ActiveWorkoutBadge
import com.ironpulse.app.data.ActiveWorkoutWidgetCache
import com.ironpulse.app.data.LocalStore
import com.ironpulse.app.data.NutritionEngine
import com.ironpulse.app.data.ProgressiveOverloadEngine
import com.ironpulse.shared.AppSettings
import com.ironpulse.shared.BodyMeasurement
import com.ironpulse.shared.CompletedWorkout
import com.ironpulse.shared.CustomDailyReminder
import com.ironpulse.shared.FitbitAirSnapshot
import com.ironpulse.shared.NutritionLogEntry
import com.ironpulse.shared.WorkoutPlan
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt

data class WaterWidgetData(
    val currentMl: Int,
    val targetMl: Int,
    val remainingMl: Int,
    val progressPercent: Int,
    val rawPercent: Int,
    val goalReached: Boolean,
    val amountText: String,
    val percentText: String,
    val remainingText: String,
)

enum class WorkoutBadgeState { LIVE, DONE_TODAY, PLANNED, IDLE }

data class MacrosWorkoutWidgetData(
    val caloriesEaten: Int,
    val caloriesTarget: Int,
    val caloriesDelta: Int,
    val isOverCalories: Boolean,
    val caloriesProgressPercent: Int,
    val caloriesText: String,
    val caloriesDeltaText: String,
    val proteinText: String,
    val carbsText: String,
    val fatText: String,
    val workoutBadgeState: WorkoutBadgeState,
    val workoutBadgeText: String,
    val biometricsStripText: String,
)

data class HabitRowItem(
    val id: String,
    val title: String,
    val emoji: String,
    val completedToday: Boolean,
)

data class HabitsWidgetData(
    val visibleRows: List<HabitRowItem>,
    val completedCount: Int,
    val totalEnabledCount: Int,
    val overflowCount: Int,
    val counterText: String,
)

data class BiometricsWidgetData(
    val statusText: String,
    val steps: Int,
    val stepGoal: Int,
    val stepsPercent: Int,
    val stepsText: String,
    val stepsPercentText: String,
    val hrText: String,
    val hrLabel: String,
    val activeKcalText: String,
    val activeKcalLabel: String,
    val sleepText: String,
    val readinessText: String,
    val isSyncing: Boolean,
)

/**
 * Pure, deterministic view-model builders for all 4 IronPulse home-screen widgets.
 */
object WidgetDataBuilder {

    const val MAX_VISIBLE_HABITS = 6

    fun buildWaterWidgetData(
        store: LocalStore,
        today: LocalDate = LocalDate.now(),
    ): WaterWidgetData {
        val dateKey = today.toString()
        val settings = store.loadSettings()
        val latestMeasurement = store.loadMeasurements().firstOrNull { it.bodyWeight != null }
        val activePlan = store.loadActivePlan()
        val biometrics = loadSnapshotForDate(store, dateKey)
        return buildWaterWidgetData(
            settings = settings,
            latestMeasurement = latestMeasurement,
            activePlan = activePlan,
            biometrics = biometrics,
            activeWorkout = ActiveWorkoutWidgetCache.get(),
            today = today,
        )
    }

    fun buildWaterWidgetData(
        settings: AppSettings,
        latestMeasurement: BodyMeasurement? = null,
        activePlan: WorkoutPlan? = null,
        biometrics: FitbitAirSnapshot? = null,
        activeWorkout: ActiveWorkoutBadge? = ActiveWorkoutWidgetCache.get(),
        today: LocalDate = LocalDate.now(),
    ): WaterWidgetData {
        val dateKey = today.toString()
        val todayKey = ProgressiveOverloadEngine.dayKeyOf(today)
        val isTrainingDay = (activeWorkout?.isActive == true) ||
            activePlan?.routines?.any { it.dayOfWeek.equals(todayKey, ignoreCase = true) } == true
        val targets = NutritionEngine.calculateTargets(
            settings = settings,
            latestMeasurement = latestMeasurement,
            isTrainingDay = isTrainingDay,
            biometrics = biometrics,
            todayDateKey = dateKey,
        )
        val currentMl = (settings.dailyWaterMlByDate[dateKey] ?: 0).coerceAtLeast(0)
        val targetMl = targets.waterTargetMl.coerceAtLeast(1)
        val rawPercent = ((currentMl * 100.0) / targetMl).roundToInt().coerceAtLeast(0)
        val progressPercent = rawPercent.coerceIn(0, 100)
        val goalReached = currentMl >= targetMl
        val remainingMl = (targetMl - currentMl).coerceAtLeast(0)

        return WaterWidgetData(
            currentMl = currentMl,
            targetMl = targetMl,
            remainingMl = remainingMl,
            progressPercent = progressPercent,
            rawPercent = rawPercent,
            goalReached = goalReached,
            amountText = "${formatInt(currentMl)} / ${formatInt(targetMl)} ml",
            percentText = "$rawPercent%",
            remainingText = if (goalReached) "Goal hit!" else "${formatInt(remainingMl)} ml left",
        )
    }

    fun buildMacrosWorkoutWidgetData(
        store: LocalStore,
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): MacrosWorkoutWidgetData {
        val dateKey = today.toString()
        val settings = store.loadSettings()
        val latestMeasurement = store.loadMeasurements().firstOrNull { it.bodyWeight != null }
        val activePlan = store.loadActivePlan()
        val history = store.loadHistory()
        val nutritionLogs = store.loadNutritionLogs()
        val biometrics = loadSnapshotForDate(store, dateKey)
        return buildMacrosWorkoutWidgetData(
            settings = settings,
            nutritionLogs = nutritionLogs,
            history = history,
            activePlan = activePlan,
            latestMeasurement = latestMeasurement,
            biometrics = biometrics,
            activeWorkout = ActiveWorkoutWidgetCache.get(),
            today = today,
            zoneId = zoneId,
        )
    }

    fun buildMacrosWorkoutWidgetData(
        settings: AppSettings,
        nutritionLogs: List<NutritionLogEntry>,
        history: List<CompletedWorkout>,
        activePlan: WorkoutPlan? = null,
        latestMeasurement: BodyMeasurement? = null,
        biometrics: FitbitAirSnapshot? = null,
        activeWorkout: ActiveWorkoutBadge? = ActiveWorkoutWidgetCache.get(),
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): MacrosWorkoutWidgetData {
        val dateKey = today.toString()
        val todayKey = ProgressiveOverloadEngine.dayKeyOf(today)
        val todayRoutine = activePlan?.routines?.firstOrNull {
            it.dayOfWeek.equals(todayKey, ignoreCase = true)
        }
        val todayCompleted = history
            .filter {
                Instant.ofEpochMilli(it.finishedAtEpochMs).atZone(zoneId).toLocalDate() == today
            }
            .maxByOrNull { it.finishedAtEpochMs }

        val isTrainingDay = (activeWorkout?.isActive == true) ||
            todayCompleted != null ||
            todayRoutine != null

        val targets = NutritionEngine.calculateTargets(
            settings = settings,
            latestMeasurement = latestMeasurement,
            isTrainingDay = isTrainingDay,
            biometrics = biometrics,
            todayDateKey = dateKey,
        )
        val summary = NutritionEngine.summarizeDay(nutritionLogs, dateKey)
        val caloriesEaten = summary.calories.coerceAtLeast(0)
        val caloriesTarget = targets.targetCalories.coerceAtLeast(1)
        val caloriesDelta = caloriesTarget - caloriesEaten
        val isOverCalories = caloriesDelta < 0
        val caloriesProgressPercent = ((caloriesEaten * 100.0) / caloriesTarget)
            .roundToInt()
            .coerceIn(0, 100)

        val (badgeState, badgeText) = when {
            activeWorkout != null && activeWorkout.isActive -> {
                val name = activeWorkout.workoutName.ifBlank { "Workout" }
                val sets = activeWorkout.completedSets.coerceAtLeast(0)
                WorkoutBadgeState.LIVE to "● Live: $name ($sets ${pluralSets(sets)})"
            }
            todayCompleted != null -> {
                val name = todayCompleted.name.ifBlank { "Workout" }
                val sets = todayCompleted.completedSets.coerceAtLeast(0)
                WorkoutBadgeState.DONE_TODAY to "✓ Done Today: $name ($sets ${pluralSets(sets)})"
            }
            else -> {
                val nextRoutine = todayRoutine ?: activePlan?.routines?.takeIf { it.isNotEmpty() }?.let { routines ->
                    val lastRoutineId = history.maxByOrNull { it.finishedAtEpochMs }?.routineId
                    val lastIdx = routines.indexOfFirst { it.id == lastRoutineId }
                    if (lastIdx >= 0) routines[(lastIdx + 1) % routines.size] else routines.first()
                }
                if (nextRoutine != null) {
                    WorkoutBadgeState.PLANNED to "Next Up: ${nextRoutine.name}"
                } else {
                    WorkoutBadgeState.IDLE to "Tap to Start Workout"
                }
            }
        }

        val biometricsIsToday = biometrics != null &&
            (biometrics.dateStr.isBlank() || biometrics.dateStr == dateKey)
        val steps = if (biometricsIsToday) (biometrics?.steps ?: biometrics?.watchSteps) else null
        val hr = (if (biometricsIsToday) (biometrics?.liveHeartRate ?: biometrics?.watchHeartRate) else null)
            ?: biometrics?.restingHeartRate

        val stripParts = buildList {
            if (steps != null) add("👟 ${formatInt(steps)} steps")
            if (hr != null) add("❤️ $hr bpm")
        }
        val stripText = if (stripParts.isNotEmpty()) {
            stripParts.joinToString("  •  ")
        } else {
            "⌚ Tap to connect Watch & Health Connect"
        }

        return MacrosWorkoutWidgetData(
            caloriesEaten = caloriesEaten,
            caloriesTarget = caloriesTarget,
            caloriesDelta = caloriesDelta,
            isOverCalories = isOverCalories,
            caloriesProgressPercent = caloriesProgressPercent,
            caloriesText = "${formatInt(caloriesEaten)} / ${formatInt(caloriesTarget)} kcal",
            caloriesDeltaText = if (isOverCalories) {
                "${formatInt(-caloriesDelta)} over"
            } else {
                "${formatInt(caloriesDelta)} left"
            },
            proteinText = "${summary.proteinGrams.roundToInt()}g P",
            carbsText = "${summary.carbsGrams.roundToInt()}g C",
            fatText = "${summary.fatGrams.roundToInt()}g F",
            workoutBadgeState = badgeState,
            workoutBadgeText = badgeText,
            biometricsStripText = stripText,
        )
    }

    fun buildHabitsWidgetData(
        store: LocalStore,
        today: LocalDate = LocalDate.now(),
    ): HabitsWidgetData = buildHabitsWidgetData(
        reminders = store.loadDailyReminders(),
        today = today,
    )

    fun buildHabitsWidgetData(
        reminders: List<CustomDailyReminder>,
        today: LocalDate = LocalDate.now(),
    ): HabitsWidgetData {
        val dateKey = today.toString()
        val enabled = reminders
            .filter { it.enabled }
            .sortedWith(compareBy<CustomDailyReminder> { it.sortOrder }.thenBy { it.title.lowercase(Locale.US) })
        val completedCount = enabled.count { it.isCompletedOn(dateKey) }
        val totalEnabled = enabled.size
        val visible = enabled.take(MAX_VISIBLE_HABITS).map { r ->
            HabitRowItem(
                id = r.id,
                title = r.title,
                emoji = r.emoji.ifBlank { "✅" },
                completedToday = r.isCompletedOn(dateKey),
            )
        }
        val overflow = (totalEnabled - MAX_VISIBLE_HABITS).coerceAtLeast(0)

        return HabitsWidgetData(
            visibleRows = visible,
            completedCount = completedCount,
            totalEnabledCount = totalEnabled,
            overflowCount = overflow,
            counterText = "$completedCount / $totalEnabled done",
        )
    }

    fun buildBiometricsWidgetData(
        store: LocalStore,
        today: LocalDate = LocalDate.now(),
        nowEpochMs: Long = System.currentTimeMillis(),
        isSyncing: Boolean = false,
    ): BiometricsWidgetData {
        val dateKey = today.toString()
        val settings = store.loadSettings()
        val snapshot = loadSnapshotForDate(store, dateKey)
        return buildBiometricsWidgetData(
            settings = settings,
            snapshot = snapshot,
            today = today,
            nowEpochMs = nowEpochMs,
            isSyncing = isSyncing,
        )
    }

    fun buildBiometricsWidgetData(
        settings: AppSettings,
        snapshot: FitbitAirSnapshot?,
        today: LocalDate = LocalDate.now(),
        nowEpochMs: Long = System.currentTimeMillis(),
        isSyncing: Boolean = false,
    ): BiometricsWidgetData {
        val dateKey = today.toString()
        val stepGoal = settings.dailyStepGoal.coerceAtLeast(1_000)
        val isToday = snapshot != null && (snapshot.dateStr.isBlank() || snapshot.dateStr == dateKey)

        val stepsVal = if (isToday) (snapshot?.steps ?: snapshot?.watchSteps) else null
        val stepsDisplay = (stepsVal ?: 0).coerceAtLeast(0)
        val stepsPercent = ((stepsDisplay * 100.0) / stepGoal).roundToInt().coerceIn(0, 100)

        val liveHr = if (isToday) (snapshot?.liveHeartRate ?: snapshot?.watchHeartRate) else null
        val rhr = snapshot?.restingHeartRate
        val hrVal = liveHr ?: rhr
        val hrText = hrVal?.let { "$it bpm" } ?: "—"
        val hrLabel = when {
            liveHr != null -> "Heart Rate"
            rhr != null -> "Resting HR"
            else -> "Heart Rate"
        }

        val activeKcal = if (isToday) (snapshot?.activeCaloriesBurned ?: snapshot?.caloriesBurned) else null
        val activeKcalText = activeKcal?.let { "${formatInt(it)} kcal" } ?: "—"
        val activeKcalLabel = when {
            isToday && snapshot?.activeCaloriesBurned != null -> "Active"
            isToday && snapshot?.caloriesBurned != null -> "Burned"
            else -> "Active"
        }

        val sleepText = snapshot?.sleepHours?.let { String.format(Locale.US, "%.1fh", it) } ?: "—"
        val readinessText = snapshot?.readinessScore?.toString() ?: "—"

        val latestSyncMs = if (snapshot == null) 0L else maxOf(
            snapshot.syncedAtEpochMs,
            snapshot.watchSyncedAtEpochMs,
            snapshot.healthConnectSyncedAtEpochMs,
            snapshot.mcpSyncedAtEpochMs,
        )
        val hasAnyData = snapshot != null && (
            latestSyncMs > 0L ||
                stepsVal != null ||
                hrVal != null ||
                activeKcal != null ||
                snapshot.sleepHours != null ||
                snapshot.readinessScore != null
            )

        val statusText = when {
            isSyncing -> "Syncing…"
            !hasAnyData -> "Tap Sync to connect"
            else -> {
                val source = snapshot!!.sourceLabel
                    .ifBlank { snapshot.watchDeviceName ?: snapshot.deviceName }
                    .ifBlank { "Biometrics" }
                val rel = formatRelativeTime(latestSyncMs, nowEpochMs)
                if (rel != null) "$source • $rel" else source
            }
        }

        return BiometricsWidgetData(
            statusText = statusText,
            steps = stepsDisplay,
            stepGoal = stepGoal,
            stepsPercent = stepsPercent,
            stepsText = "👟 ${formatInt(stepsDisplay)} / ${formatInt(stepGoal)} steps",
            stepsPercentText = "$stepsPercent%",
            hrText = hrText,
            hrLabel = hrLabel,
            activeKcalText = activeKcalText,
            activeKcalLabel = activeKcalLabel,
            sleepText = sleepText,
            readinessText = readinessText,
            isSyncing = isSyncing,
        )
    }

    internal fun formatRelativeTime(epochMs: Long, nowEpochMs: Long): String? {
        if (epochMs <= 0L) return null
        val diffMs = (nowEpochMs - epochMs).coerceAtLeast(0L)
        return when {
            diffMs < 60_000L -> "just now"
            diffMs < 3_600_000L -> "${diffMs / 60_000L}m ago"
            diffMs < 86_400_000L -> "${diffMs / 3_600_000L}h ago"
            else -> "${diffMs / 86_400_000L}d ago"
        }
    }

    private fun loadSnapshotForDate(store: LocalStore, dateKey: String): FitbitAirSnapshot? =
        store.loadBiometricHistory().firstOrNull { it.dateStr == dateKey }
            ?: store.loadFitbitSnapshot()

    private fun formatInt(value: Int): String =
        NumberFormat.getIntegerInstance(Locale.US).format(value)

    private fun pluralSets(count: Int): String = if (count == 1) "set" else "sets"
}
