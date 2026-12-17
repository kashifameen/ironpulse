package com.ironpulse.app.ui

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.health.connect.client.HealthConnectClient

/**
 * Opens Health Connect's own screens. Used when the in-app permission prompt doesn't appear
 * (Android stops showing it after it has been dismissed twice), so the user can still allow access.
 */
fun openHealthConnectPermissions(context: Context): Boolean {
    val candidates = buildList {
        if (Build.VERSION.SDK_INT >= 34) {
            // Straight to IronPulse's permission page on Android 14+.
            add(
                Intent("android.health.connect.action.MANAGE_HEALTH_PERMISSIONS")
                    .putExtra(Intent.EXTRA_PACKAGE_NAME, context.packageName),
            )
        }
        runCatching { add(HealthConnectClient.getHealthConnectManageDataIntent(context)) }
        add(Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS))
    }
    for (intent in candidates) {
        val opened = runCatching {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
        if (opened) return true
    }
    return false
}
