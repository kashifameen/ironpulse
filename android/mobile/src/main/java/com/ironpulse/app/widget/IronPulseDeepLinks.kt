package com.ironpulse.app.widget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.ironpulse.app.MainActivity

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
