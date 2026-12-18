package com.ironpulse.app.widget

import com.ironpulse.app.data.ActiveWorkoutBadge
import com.ironpulse.app.data.ActiveWorkoutWidgetCache
import com.ironpulse.app.data.LocalStore
import com.ironpulse.app.data.ProgressiveOverloadEngine
import com.ironpulse.shared.CompletedWorkout
import com.ironpulse.shared.WorkoutPlan
import com.ironpulse.shared.WorkoutRoutine
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

enum class TrainingWidgetState { ACTIVE, TRAINING_DAY, DONE_TODAY, REST_DAY, NO_PLAN }

/** Everything the Training widget shows, already formatted. */
data class TrainingWidgetData(
    val state: TrainingWidgetState,
    val streakText: String,
    val hasStreak: Boolean,
    val weekText: String,
    val weekProgressPercent: Int,
    val weekGoalReached: Boolean,
    val headlineText: String,
    val detailText: String,
    val buttonText: String,
    /** The routine the button starts. Null means the button only opens the workout screen. */
    val startRoutineId: String?,
)

object TrainingWidgetDataBuilder {

    private val DAY_LABELS = mapOf(
        "MON" to "Mon", "TUE" to "Tue", "WED" to "Wed", "THU" to "Thu",
        "FRI" to "Fri", "SAT" to "Sat", "SUN" to "Sun",
    )

    fun build(
        store: LocalStore,
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): TrainingWidgetData = build(
        history = store.loadHistory(),
        weeklyGoal = store.loadSettings().weeklyWorkoutGoal,
        activePlan = store.loadActivePlan(),
        activeWorkout = activeWorkout(store),
        today = today,
        zoneId = zoneId,
    )

    /**
     * The workout in progress: the live one while the app is running, otherwise the one saved on
     * disk, which the app brings back the next time it opens.
     */
    private fun activeWorkout(store: LocalStore): ActiveWorkoutBadge? {
        ActiveWorkoutWidgetCache.get()?.takeIf { it.isActive }?.let { return it }
        val saved = runCatching { store.loadActiveWorkout() }.getOrNull() ?: return null
        if (!saved.isActive || saved.startedAtEpochMs <= 0L) return null
        return ActiveWorkoutBadge(isActive = true, workoutName = saved.workoutName, completedSets = saved.completedSetsCount)
    }

    fun build(
        history: List<CompletedWorkout>,
        weeklyGoal: Int,
        activePlan: WorkoutPlan?,
        activeWorkout: ActiveWorkoutBadge? = null,
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): TrainingWidgetData {
        val streaks = ProgressiveOverloadEngine.calculateStreaks(history, weeklyGoal)
        val weeks = streaks.weekStreak
        val streakText = when {
            weeks <= 0 -> "No streak yet"
            weeks == 1 -> "🔥 1 week streak"
            else -> "🔥 $weeks week streak"
        }
        val weekText = "${streaks.currentWeekCount} / ${streaks.weeklyGoal} workouts this week"
        val weekPercent = ((streaks.currentWeekCount * 100.0) / streaks.weeklyGoal).roundToInt().coerceIn(0, 100)

        fun data(
            state: TrainingWidgetState,
            headline: String,
            detail: String,
            button: String,
            startRoutineId: String?,
        ) = TrainingWidgetData(
            state = state,
            streakText = streakText,
            hasStreak = weeks > 0,
            weekText = weekText,
            weekProgressPercent = weekPercent,
            weekGoalReached = streaks.currentWeekCount >= streaks.weeklyGoal,
            headlineText = headline,
            detailText = detail,
            buttonText = button,
            startRoutineId = startRoutineId,
        )

        if (activeWorkout != null && activeWorkout.isActive) {
            val sets = activeWorkout.completedSets.coerceAtLeast(0)
            return data(
                state = TrainingWidgetState.ACTIVE,
                headline = activeWorkout.workoutName.ifBlank { "Workout" },
                detail = "In progress · $sets ${if (sets == 1) "set" else "sets"} done",
                button = "Resume",
                startRoutineId = null,
            )
        }

        val routines = activePlan?.routines.orEmpty()
        if (routines.isEmpty()) {
            return data(
                state = TrainingWidgetState.NO_PLAN,
                headline = "No plan yet",
                detail = "Open IronPulse to pick a program",
                button = "Open",
                startRoutineId = null,
            )
        }

        val todayKey = ProgressiveOverloadEngine.dayKeyOf(today)
        val todayRoutine = routines.firstOrNull { it.dayOfWeek.equals(todayKey, ignoreCase = true) }
        val doneToday = history
            .filter { Instant.ofEpochMilli(it.finishedAtEpochMs).atZone(zoneId).toLocalDate() == today }
            .maxByOrNull { it.finishedAtEpochMs }

        if (todayRoutine != null && doneToday == null) {
            return data(
                state = TrainingWidgetState.TRAINING_DAY,
                headline = todayRoutine.name.ifBlank { "Today's workout" },
                detail = "Today · ${exerciseCount(todayRoutine)}",
                button = "Start",
                startRoutineId = todayRoutine.id,
            )
        }

        val (next, nextDay) = nextRoutine(routines, history, today)
        if (doneToday == null && nextDay == null) {
            // No routine is tied to a weekday, so there are no rest days: the next one in line is up.
            return data(
                state = TrainingWidgetState.TRAINING_DAY,
                headline = next.name.ifBlank { "Workout" },
                detail = "Up next · ${exerciseCount(next)}",
                button = "Start",
                startRoutineId = next.id,
            )
        }
        val nextText = buildString {
            append("Next: ").append(next.name.ifBlank { "Workout" })
            if (nextDay != null) append(" · ").append(nextDay)
            append(" · ").append(exerciseCount(next))
        }
        return if (doneToday != null) {
            data(
                state = TrainingWidgetState.DONE_TODAY,
                headline = "✓ ${doneToday.name.ifBlank { "Workout" }} done",
                detail = nextText,
                button = "Start",
                startRoutineId = next.id,
            )
        } else {
            data(
                state = TrainingWidgetState.REST_DAY,
                headline = "Rest day",
                detail = nextText,
                button = "Start",
                startRoutineId = next.id,
            )
        }
    }

    /**
     * The next routine after today and the day it falls on. When no routine has a weekday the plan
     * is treated as a rotation: the one after the routine trained last, with no day.
     */
    private fun nextRoutine(
        routines: List<WorkoutRoutine>,
        history: List<CompletedWorkout>,
        today: LocalDate,
    ): Pair<WorkoutRoutine, String?> {
        for (offset in 1L..7L) {
            val key = ProgressiveOverloadEngine.dayKeyOf(today.plusDays(offset))
            val routine = routines.firstOrNull { it.dayOfWeek.equals(key, ignoreCase = true) } ?: continue
            return routine to DAY_LABELS.getValue(key)
        }
        val lastRoutineId = history.maxByOrNull { it.finishedAtEpochMs }?.routineId
        val lastIdx = routines.indexOfFirst { it.id == lastRoutineId }
        val routine = if (lastIdx >= 0) routines[(lastIdx + 1) % routines.size] else routines.first()
        return routine to null
    }

    private fun exerciseCount(routine: WorkoutRoutine): String {
        val n = routine.exercises.size
        return if (n == 1) "1 exercise" else "$n exercises"
    }
}
