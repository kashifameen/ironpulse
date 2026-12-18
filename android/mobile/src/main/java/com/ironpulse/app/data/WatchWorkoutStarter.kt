package com.ironpulse.app.data

import android.content.Context
import com.ironpulse.app.ActiveWorkoutState
import com.ironpulse.shared.WearWorkoutSnapshot

/**
 * Starts a routine the watch asked for when the message reaches the background listener service.
 *
 * While the app is open its ViewModel owns the live workout and registers itself as [Host], so the
 * request is simply handed over. With the app closed the workout is built from the files on disk
 * and saved as the active workout; the app restores it on its next launch.
 */
object WatchWorkoutStarter {

    /** The in-app owner of the live workout. */
    interface Host {
        /** Must not replace a running workout, and must tolerate being called twice for one tap. */
        fun startRoutineFromWatch(routineId: String)
    }

    sealed interface Outcome {
        /** The app is open: its ViewModel starts the workout and updates the watch itself. */
        data object HandedToApp : Outcome

        /** Saved to disk as the active workout; [snapshot] is what the watch should now show. */
        data class Started(val state: ActiveWorkoutState, val snapshot: WearWorkoutSnapshot) : Outcome

        /** A workout was already in progress and was left untouched; [snapshot] is its current state. */
        data class AlreadyActive(val state: ActiveWorkoutState, val snapshot: WearWorkoutSnapshot) : Outcome

        /** No routine with that id in the active plan (or no plan): nothing was changed. */
        data object UnknownRoutine : Outcome
    }

    private val lock = Any()
    private var host: Host? = null

    fun attachHost(newHost: Host) {
        synchronized(lock) { host = newHost }
    }

    fun detachHost(oldHost: Host) {
        synchronized(lock) { if (host === oldHost) host = null }
    }

    /** Tests create ViewModels that are never cleared; this puts the process back to "app closed". */
    internal fun detachAllHostsForTest() {
        synchronized(lock) { host = null }
    }

    fun start(context: Context, routineId: String, nowMs: Long = System.currentTimeMillis()): Outcome {
        // The disk path runs under the lock, so a ViewModel being created at the same moment
        // attaches (and then reads the saved workout) only after the save has finished.
        val liveHost = synchronized(lock) {
            host ?: return startOnDisk(context.applicationContext ?: context, routineId, nowMs)
        }
        liveHost.startRoutineFromWatch(routineId)
        return Outcome.HandedToApp
    }

    private fun startOnDisk(context: Context, routineId: String, nowMs: Long): Outcome {
        val store = LocalStore(context)
        val settings = store.loadSettings()
        val history = store.loadHistory()
        val exercisesById by lazy {
            (ExerciseRepository(context).loadBundled() + store.loadCustomExercises()).associateBy { it.id }
        }

        fun snapshotOf(state: ActiveWorkoutState): WearWorkoutSnapshot = WorkoutFactory.wearSnapshot(
            state = state,
            weightUnit = settings.weightUnit,
            fitbit = runCatching { store.loadFitbitSnapshot() }.getOrNull(),
            badgeFor = { exerciseId, targetReps ->
                WorkoutFactory.recommendationFor(exerciseId, targetReps, exercisesById[exerciseId], history, settings).badge
            },
        )

        val saved = runCatching { store.loadActiveWorkout() }.getOrNull()
        if (saved != null && saved.isActive && saved.startedAtEpochMs > 0L) {
            // Same view of a saved workout as the app's own restore: the clock comes from the start
            // time and any rest countdown is over.
            val current = saved.copy(
                elapsedSeconds = ((nowMs - saved.startedAtEpochMs) / 1000L).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
                restRemainingSeconds = 0,
                restTotalSeconds = 0,
                restEndsAtEpochMs = 0L,
                liveHeartRate = null,
            )
            return Outcome.AlreadyActive(current, snapshotOf(current))
        }

        val routine = store.loadActivePlan()?.routines?.firstOrNull { it.id == routineId }
            ?: return Outcome.UnknownRoutine
        val state = WorkoutFactory.buildFromRoutine(
            routine = routine,
            exercisesById = exercisesById,
            history = history,
            settings = settings,
            startedAtEpochMs = nowMs,
        )
        store.saveActiveWorkout(state)
        return Outcome.Started(state, snapshotOf(state))
    }
}
