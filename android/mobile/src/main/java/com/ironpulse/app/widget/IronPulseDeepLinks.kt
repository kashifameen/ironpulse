package com.ironpulse.app.widget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.ironpulse.app.MainActivity
import com.ironpulse.shared.WorkoutPlan
import com.ironpulse.shared.WorkoutRoutine

/**
 * Shared deep-link contract between IronPulse home-screen widgets, notification actions,
 * and [MainActivity].
 */
object IronPulseDeepLinks {
    const val EXTRA_DEEP_LINK = "com.ironpulse.EXTRA_DEEP_LINK"
    const val DEST_HOME = "home"
    const val DEST_WORKOUT = "workout"
    const val DEST_MEALS = "meals"
    const val DEST_HYDRATION = "hydration"
    const val DEST_BARCODE_SCANNER = "barcode_scanner"
    const val DEST_WIDGETS_STUDIO = "widgets_studio"
    const val DEST_BIOMETRICS = "biometrics"

    /** Prefix of the training widget's Start link; the routine id follows after a colon. */
    const val DEST_START_ROUTINE = "start_routine"

    /** Destination that opens the workout screen and starts the routine with [routineId]. */
    fun startRoutineDestination(routineId: String): String = "$DEST_START_ROUTINE:$routineId"

    /** The routine id a Start link carries, or null for any other destination. */
    fun routineIdToStart(destination: String?): String? =
        destination
            ?.takeIf { it.startsWith("$DEST_START_ROUTINE:") }
            ?.substringAfter(':')
            ?.takeIf { it.isNotBlank() }

    /**
     * The routine a Start link should begin. Null when the link is not a Start link, a workout is
     * already running (the link then only opens it), or the routine has since left the plan.
     */
    fun routineToStart(destination: String?, plan: WorkoutPlan?, workoutActive: Boolean): WorkoutRoutine? {
        if (workoutActive) return null
        val routineId = routineIdToStart(destination) ?: return null
        return plan?.routines?.firstOrNull { it.id == routineId }
    }

    /**
     * True when a Start link arrives again because the app was reopened from Recents, which hands
     * the activity the intent it was first launched with. Opening the app that way must not start
     * another workout.
     */
    fun isReplayedStartLink(intent: Intent, destination: String): Boolean =
        destination.startsWith(DEST_START_ROUTINE) &&
            (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0

    fun createMainIntent(context: Context, destination: String): Intent =
        Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_DEEP_LINK, destination)
        }

    fun createActivityPendingIntent(
        context: Context,
        destination: String,
        requestCode: Int,
    ): PendingIntent = PendingIntent.getActivity(
        context,
        requestCode,
        createMainIntent(context, destination),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}
