package com.ironpulse.wear

import android.content.Context
import android.os.Build
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import com.ironpulse.shared.WatchBiometricsSnapshot
import com.ironpulse.shared.WearProtocol
import com.ironpulse.shared.WearRoutines
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val telemetryJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

/**
 * Pushes a [WatchBiometricsSnapshot] to the phone via DataClient (persistent) and MessageClient
 * (immediate). When [targetNodeId] is null the message goes to all connected nodes.
 * Never throws.
 */
internal suspend fun pushWatchSnapshot(
    context: Context,
    snapshot: WatchBiometricsSnapshot,
    targetNodeId: String? = null,
) {
    val appContext = context.applicationContext
    val payload = runCatching { telemetryJson.encodeToString(snapshot) }.getOrNull() ?: return

    withTimeoutOrNull(3_000L) {
        runCatching {
            val request = PutDataMapRequest.create(WearProtocol.PATH_WATCH_TELEMETRY).apply {
                dataMap.putString(WearProtocol.KEY_PAYLOAD, payload)
                // Guarantees the item always differs so the phone's onDataChanged fires.
                dataMap.putLong("syncedAt", snapshot.syncedAtEpochMs)
            }.asPutDataRequest().setUrgent()
            Wearable.getDataClient(appContext).putDataItem(request).await()
        }
    }

    withTimeoutOrNull(3_000L) {
        runCatching {
            val bytes = payload.encodeToByteArray()
            val messageClient = Wearable.getMessageClient(appContext)
            val nodeIds = if (targetNodeId != null) {
                listOf(targetNodeId)
            } else {
                Wearable.getNodeClient(appContext).connectedNodes.await().map { it.id }
            }
            nodeIds.forEach { id ->
                runCatching {
                    messageClient.sendMessage(id, WearProtocol.MSG_WATCH_TELEMETRY, bytes).await()
                }
            }
        }
    }

    WatchStepTracker(appContext).markSynced(snapshot.syncedAtEpochMs)
}

/**
 * Answers phone pull requests for watch telemetry even when the watch UI is closed, and keeps the
 * cached routine list (shown by the tile) in step with the phone.
 */
class WearCommandListenerService : WearableListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onMessageReceived(event: MessageEvent) {
        if (event.path != WearProtocol.MSG_REQUEST_TELEMETRY) {
            super.onMessageReceived(event)
            return
        }
        val sourceNodeId = event.sourceNodeId
        val appContext = applicationContext
        scope.launch {
            runCatching {
                val snapshot = WatchStepTracker(appContext).buildSnapshot(deviceName = Build.MODEL)
                pushWatchSnapshot(appContext, snapshot, sourceNodeId)
            }
        }
    }

    override fun onDataChanged(events: DataEventBuffer) {
        runCatching {
            for (event in events) {
                if (event.type != DataEvent.TYPE_CHANGED) continue
                if (event.dataItem.uri.path != WearProtocol.PATH_ROUTINES) continue
                DataMapItem.fromDataItem(event.dataItem).dataMap.getString(WearProtocol.KEY_PAYLOAD)
                    ?.let { WearRoutines.decode(it) }
                    ?.let { WatchRoutineCache.save(applicationContext, it) }
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
