package com.ironpulse.app.ui

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import com.ironpulse.app.IronPulseViewModel
import com.ironpulse.app.data.HealthConnectSyncManager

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

/**
 * The action behind "Allow everything in Health Connect": asks for every permission in one sheet
 * (the sheet has its own "Allow all" switch; an app can't grant these itself). If the sheet
 * doesn't open, or closes with anything still off, Health Connect's page for IronPulse is opened
 * so the rest can be switched on there. [onNothingOpened] runs when neither screen could be shown.
 */
@Composable
fun rememberHealthConnectAllowAll(vm: IronPulseViewModel, onNothingOpened: () -> Unit = {}): () -> Unit {
    val context = LocalContext.current
    val contract = remember {
        runCatching { PermissionController.createRequestPermissionResultContract() }.getOrNull()
    }
    val launcher = if (contract != null) {
        rememberLauncherForActivityResult(contract) { granted ->
            vm.onHealthConnectPermissionsResult(granted, enableAll = true)
            val wanted = HealthConnectSyncManager.requestedPermissions(context)
            if (!granted.containsAll(wanted) && !openHealthConnectPermissions(context)) onNothingOpened()
        }
    } else null
    return {
        vm.beginHealthConnectAllowAll()
        val launched = launcher != null && runCatching {
            launcher.launch(HealthConnectSyncManager.requestedPermissions(context))
        }.isSuccess
        if (!launched && !openHealthConnectPermissions(context)) onNothingOpened()
    }
}
