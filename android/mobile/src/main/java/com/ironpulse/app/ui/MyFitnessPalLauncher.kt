package com.ironpulse.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.ironpulse.app.data.HealthConnectSyncManager

/** Opens MyFitnessPal's diary, or its Play Store page if it isn't installed. */
fun openMyFitnessPal(context: Context) {
    val pkg = HealthConnectSyncManager.MYFITNESSPAL_PACKAGE
    val launch = context.packageManager.getLaunchIntentForPackage(pkg)
        ?: Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg"))
    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(launch) }
}
