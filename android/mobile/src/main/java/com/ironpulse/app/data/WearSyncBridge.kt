package com.ironpulse.app.data

import android.content.Context
import android.net.Uri
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataItem
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.PutDataRequest
import com.google.android.gms.wearable.Wearable
import com.ironpulse.shared.WatchBiometricsSnapshot
import com.ironpulse.shared.WearCompleteSetCommand
import com.ironpulse.shared.WearProtocol
import com.ironpulse.shared.WearRoutines
import com.ironpulse.shared.WearRoutinesPayload
import com.ironpulse.shared.WearWorkoutSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Shared decoding of Wear OS biometrics packets (used by the in-app bridge and the background listener service). */
object WatchTelemetryCodec {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; encodeDefaults = true }

    /** Decodes a JSON [WatchBiometricsSnapshot] payload; returns null if malformed. */
    fun decode(text: String): WatchBiometricsSnapshot? =
        runCatching { json.decodeFromString<WatchBiometricsSnapshot>(text) }.getOrNull()

    /** Decodes a [DataItem] written by the watch at [WearProtocol.PATH_WATCH_TELEMETRY]. */
    fun decodeDataItem(item: DataItem): WatchBiometricsSnapshot? = runCatching {
        val payload = DataMapItem.fromDataItem(item).dataMap.getString(WearProtocol.KEY_PAYLOAD)
        payload?.let { decode(it) }
    }.getOrNull()

    /** Heart-rate-only message (`MSG_HEART_RATE`) as a minimal snapshot. */
    fun fromHeartRateText(text: String): WatchBiometricsSnapshot? {
        val bpm = text.trim().toIntOrNull()?.takeIf { it in 25..240 } ?: return null
        return WatchBiometricsSnapshot(heartRateBpm = bpm, syncedAtEpochMs = System.currentTimeMillis())
    }
}

/**
 * Writes the phone -> watch DataItems. Shared by the in-app bridge and the background listener
 * service so both publish the workout state in exactly the same shape. Never throws.
 */
object WearDataPublisher {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    /** Pushes the live-workout state the watch renders. True if the Data Layer accepted it. */
    suspend fun putWorkoutSnapshot(context: Context, snapshot: WearWorkoutSnapshot): Boolean =
        withTimeoutOrNull(3_000L) {
            runCatching {
                val req = PutDataMapRequest.create(WearProtocol.PATH_WORKOUT_SNAPSHOT).apply {
                    dataMap.putString(WearProtocol.KEY_PAYLOAD, json.encodeToString(snapshot))
                    dataMap.putLong("ts", System.currentTimeMillis())
                }.asPutDataRequest().setUrgent()
                Wearable.getDataClient(context).putDataItem(req).await()
            }.isSuccess
        } ?: false

    /** Publishes the routines the watch can start. An unchanged list is a no-op for the Data Layer. */
    suspend fun putRoutines(context: Context, payload: WearRoutinesPayload): Boolean =
        withTimeoutOrNull(3_000L) {
            runCatching {
                val req = PutDataMapRequest.create(WearProtocol.PATH_ROUTINES).apply {
                    dataMap.putString(WearProtocol.KEY_PAYLOAD, WearRoutines.encode(payload))
                }.asPutDataRequest().setUrgent()
                Wearable.getDataClient(context).putDataItem(req).await()
            }.isSuccess
        } ?: false
}

class WearSyncBridge(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onCompleteSetFromWatch: (Double, Int, String) -> Unit,
    private val onAdjustRestFromWatch: (Int) -> Unit,
    private val onSkipRestFromWatch: () -> Unit,
    private val onNextExerciseFromWatch: () -> Unit,
    private val onFinishWorkoutFromWatch: () -> Unit,
    private val onHeartRateFromWatch: (Int) -> Unit,
    private val onWatchTelemetry: (WatchBiometricsSnapshot) -> Unit = {},
    private val onStartRoutineFromWatch: (String) -> Unit = {},
) : MessageClient.OnMessageReceivedListener, DataClient.OnDataChangedListener {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Volatile
    private var lastHeartRateTelemetryMs = 0L

    fun startListening() {
        runCatching {
            Wearable.getMessageClient(context).addListener(this)
        }
        runCatching {
            Wearable.getDataClient(context).addListener(this)
        }
    }

    fun stopListening() {
        runCatching {
            Wearable.getMessageClient(context).removeListener(this)
        }
        runCatching {
            Wearable.getDataClient(context).removeListener(this)
        }
    }

    /** Asks every connected watch to push fresh biometrics now. True if at least one node accepted. */
    suspend fun requestWatchTelemetry(): Boolean = withTimeoutOrNull(2_500L) {
        runCatching {
            val nodes = Wearable.getNodeClient(context).connectedNodes.await()
            var sent = false
            for (node in nodes) {
                val ok = runCatching {
                    Wearable.getMessageClient(context)
                        .sendMessage(node.id, WearProtocol.MSG_REQUEST_TELEMETRY, ByteArray(0))
                        .await()
                }.isSuccess
                if (ok) sent = true
            }
            sent
        }.getOrDefault(false)
    } ?: false

    /** Reads the newest biometrics DataItem the watch has written (works even if the phone app was closed). */
    suspend fun readLatestWatchTelemetry(): WatchBiometricsSnapshot? = withTimeoutOrNull(2_500L) {
        runCatching {
            val uri = Uri.Builder()
                .scheme(PutDataRequest.WEAR_URI_SCHEME)
                .path(WearProtocol.PATH_WATCH_TELEMETRY)
                .build()
            val buffer = Wearable.getDataClient(context).getDataItems(uri).await()
            try {
                buffer.mapNotNull { WatchTelemetryCodec.decodeDataItem(it) }
                    .maxByOrNull { it.syncedAtEpochMs }
            } finally {
                buffer.release()
            }
        }.getOrNull()
    }

    override fun onDataChanged(events: DataEventBuffer) {
        for (event in events) {
            if (event.type != DataEvent.TYPE_CHANGED) continue
            if (event.dataItem.uri.path != WearProtocol.PATH_WATCH_TELEMETRY) continue
            WatchTelemetryCodec.decodeDataItem(event.dataItem)?.let { snapshot ->
                runCatching { onWatchTelemetry(snapshot) }
            }
        }
    }

    fun pushSnapshot(snapshot: WearWorkoutSnapshot) {
        scope.launch(Dispatchers.IO) {
            WearDataPublisher.putWorkoutSnapshot(context, snapshot)
        }
    }

    /** Publishes the routines the watch lists on its idle screen. */
    fun publishRoutines(payload: WearRoutinesPayload) {
        scope.launch(Dispatchers.IO) {
            WearDataPublisher.putRoutines(context, payload)
        }
    }

    suspend fun checkConnectedWatchName(): String? = withTimeoutOrNull(2_500L) {
        runCatching {
            val nodes = Wearable.getNodeClient(context).connectedNodes.await()
            nodes.firstOrNull()?.displayName
        }.getOrNull()
    }

    override fun onMessageReceived(event: MessageEvent) {
        val text = event.data.decodeToString()
        when (event.path) {
            WearProtocol.MSG_COMPLETE_SET -> {
                runCatching {
                    val cmd = json.decodeFromString<WearCompleteSetCommand>(text)
                    onCompleteSetFromWatch(cmd.weight, cmd.reps, cmd.setId)
                }
            }
            WearProtocol.MSG_ADJUST_REST -> {
                text.toIntOrNull()?.let { onAdjustRestFromWatch(it) }
            }
            WearProtocol.MSG_SKIP_REST -> onSkipRestFromWatch()
            WearProtocol.MSG_NEXT_EXERCISE -> onNextExerciseFromWatch()
            WearProtocol.MSG_FINISH_WORKOUT -> onFinishWorkoutFromWatch()
            WearProtocol.MSG_START_ROUTINE -> {
                text.trim().takeIf { it.isNotEmpty() }?.let { onStartRoutineFromWatch(it) }
            }
            WearProtocol.MSG_HEART_RATE -> {
                text.toIntOrNull()?.let { onHeartRateFromWatch(it) }
                // Throttled so 1 Hz workout heart-rate pings don't hammer disk persistence.
                val now = System.currentTimeMillis()
                if (now - lastHeartRateTelemetryMs >= 15_000L) {
                    WatchTelemetryCodec.fromHeartRateText(text)?.let { snapshot ->
                        lastHeartRateTelemetryMs = now
                        runCatching { onWatchTelemetry(snapshot) }
                    }
                }
            }
            WearProtocol.MSG_WATCH_TELEMETRY -> {
                WatchTelemetryCodec.decode(text)?.let { snapshot ->
                    runCatching { onWatchTelemetry(snapshot) }
                }
            }
        }
    }
}
