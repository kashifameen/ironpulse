package com.ironpulse.app.data

import com.ironpulse.app.ActiveWorkoutState
import com.ironpulse.shared.ActiveExerciseLog
import com.ironpulse.shared.AppSettings
import com.ironpulse.shared.CompletedWorkout
import com.ironpulse.shared.Exercise
import com.ironpulse.shared.FitbitAirSnapshot
import com.ironpulse.shared.LoggedSet
import com.ironpulse.shared.OverloadRecommendation
import com.ironpulse.shared.WearWorkoutSnapshot
import com.ironpulse.shared.WorkoutRoutine
import java.util.UUID

/**
 * Builds a live workout from a routine. Pure (no Android, no disk) so the ViewModel and the
 * background Wear listener produce exactly the same workout for the same inputs.
 */
object WorkoutFactory {

    /** Progressive-overload target for one exercise, with Deload Mode applied when it is on. */
    fun recommendationFor(
        exerciseId: String,
        targetReps: String,
        exercise: Exercise?,
        history: List<CompletedWorkout>,
        settings: AppSettings,
    ): OverloadRecommendation {
        val base = ProgressiveOverloadEngine.recommend(
            exerciseId = exerciseId,
            exercise = exercise,
            targetRepRange = targetReps,
            history = history,
            weightUnit = settings.weightUnit,
        )
        if (!settings.deloadModeEnabled) return base
        // Nothing to take off bodyweight work, a first session with no load yet, or a session the
        // engine already deloads (stacking would give 0.9 × 0.8 = 72%).
        if (base.recommendedWeight <= 0.0 || base.isDeload) return base
        val step = ProgressiveOverloadEngine.loadIncrement(exercise, settings.weightUnit)
        val deloadWeight = ProgressiveOverloadEngine.roundToIncrement(base.recommendedWeight * 0.8, step)
            .coerceAtLeast(step)
            .coerceAtMost(base.recommendedWeight)
        return base.copy(
            recommendedWeight = deloadWeight,
            badge = "Deload Week (-20%)",
            reason = "Deload Mode active: focus on crisp technique & recovery at 80% load.",
            isDeload = true,
        )
    }

    /** A started workout for [routine]: every set pre-filled with last session's numbers and the overload target. */
    fun buildFromRoutine(
        routine: WorkoutRoutine,
        exercisesById: Map<String, Exercise>,
        history: List<CompletedWorkout>,
        settings: AppSettings,
        startedAtEpochMs: Long = System.currentTimeMillis(),
        newId: () -> String = { UUID.randomUUID().toString() },
    ): ActiveWorkoutState {
        val notesMap = settings.exerciseNotes
        val logs = routine.exercises.map { item ->
            val ex = exercisesById[item.exerciseId]
            val rec = recommendationFor(item.exerciseId, item.targetReps, ex, history, settings)
            val prevSets = ProgressiveOverloadEngine.lastSessionWorkingSets(item.exerciseId, history)
            val sets = (1..item.targetSets).map { idx ->
                val prev = prevSets.getOrNull(idx - 1) ?: prevSets.lastOrNull()
                LoggedSet(
                    id = newId(),
                    setNumber = idx,
                    weight = rec.recommendedWeight,
                    reps = rec.recommendedReps,
                    restSeconds = item.restSeconds,
                    previousWeight = prev?.weight,
                    previousReps = prev?.reps,
                )
            }
            val savedNote = notesMap[item.exerciseId].orEmpty()
            ActiveExerciseLog(
                exerciseId = item.exerciseId,
                exerciseName = item.exerciseName,
                primaryMuscles = ex?.primaryMuscles.orEmpty(),
                equipment = ex?.equipment,
                targetReps = item.targetReps,
                restSeconds = item.restSeconds,
                notes = savedNote.ifBlank { item.notes },
                supersetGroup = item.supersetGroup,
                sets = sets,
            )
        }
        return ActiveWorkoutState(
            isActive = true,
            routineId = routine.id,
            workoutName = routine.name,
            startedAtEpochMs = startedAtEpochMs,
            exercises = logs,
            focusedExerciseIndex = 0,
        )
    }

    /** What the watch shows for [state]; [badgeFor] gives the overload badge for (exerciseId, targetReps). */
    fun wearSnapshot(
        state: ActiveWorkoutState,
        weightUnit: String,
        fitbit: FitbitAirSnapshot?,
        badgeFor: (String, String) -> String,
    ): WearWorkoutSnapshot {
        val focused = state.exercises.getOrNull(state.focusedExerciseIndex)
            ?.takeIf { ex -> ex.sets.any { !it.completed } }
        val activeEx = focused
            ?: state.exercises.firstOrNull { ex -> ex.sets.any { !it.completed } }
            ?: state.exercises.lastOrNull()
        val activeIdx = if (activeEx != null) state.exercises.indexOf(activeEx) else -1
        val nextEx = state.exercises.getOrNull(activeIdx + 1)
        val activeSet = activeEx?.sets?.firstOrNull { !it.completed } ?: activeEx?.sets?.lastOrNull()

        val pw = activeSet?.previousWeight
        val pr = activeSet?.previousReps
        val prevHint = if (pw != null && pr != null) {
            "Prev: ${ProgressiveOverloadEngine.formatWeight(pw)}×$pr"
        } else ""
        val recBadge = activeEx?.let { badgeFor(it.exerciseId, it.targetReps) }.orEmpty()

        return WearWorkoutSnapshot(
            isActive = state.isActive,
            workoutName = state.workoutName,
            elapsedSeconds = state.elapsedSeconds,
            currentExerciseName = activeEx?.exerciseName ?: "Add an exercise",
            nextExerciseName = nextEx?.exerciseName ?: "",
            currentSetNumber = activeSet?.setNumber ?: 1,
            totalSetsForExercise = activeEx?.sets?.size ?: 0,
            targetWeight = activeSet?.weight ?: 0.0,
            targetReps = activeSet?.reps ?: 10,
            prevHint = prevHint,
            overloadBadge = recBadge,
            weightUnit = weightUnit,
            restRemainingSeconds = state.restRemainingSeconds,
            restTotalSeconds = state.restTotalSeconds,
            restFinishedTrigger = state.restFinishedTrigger,
            completedSetsCount = state.completedSetsCount,
            currentSetId = activeSet?.takeIf { !it.completed }?.id.orEmpty(),
            totalVolume = state.totalVolume,
            fitbitReadinessScore = fitbit?.readinessScore,
            fitbitRestingHr = fitbit?.restingHeartRate,
        )
    }
}
