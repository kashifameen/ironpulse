package com.ironpulse.app.data

import android.content.Context
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.ironpulse.shared.WearCompleteSetCommand
import com.ironpulse.shared.WearProtocol
import com.ironpulse.shared.WearWorkoutSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class WearSyncBridge(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onCompleteSetFromWatch: (Double, Int) -> Unit,
    private val onAdjustRestFromWatch: (Int) -> Unit,
    private val onSkipRestFromWatch: () -> Unit,
    private val onNextExerciseFromWatch: () -> Unit,
    private val onFinishWorkoutFromWatch: () -> Unit,
    private val onHeartRateFromWatch: (Int) -> Unit,
) : MessageClient.OnMessageReceivedListener {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun startListening() {
        runCatching {
            Wearable.getMessageClient(context).addListener(this)
        }
    }

    fun stopListening() {
        runCatching {
            Wearable.getMessageClient(context).removeListener(this)
        }
    }

    fun pushSnapshot(snapshot: WearWorkoutSnapshot) {
        scope.launch(Dispatchers.IO) {
            runCatching {
                val req = PutDataMapRequest.create(WearProtocol.PATH_WORKOUT_SNAPSHOT).apply {
                    dataMap.putString(WearProtocol.KEY_PAYLOAD, json.encodeToString(snapshot))
                    dataMap.putLong("ts", System.currentTimeMillis())
                }.asPutDataRequest().setUrgent()
                Wearable.getDataClient(context).putDataItem(req).await()
            }
        }
    }

    suspend fun checkConnectedWatchName(): String? {
        return runCatching {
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
                    onCompleteSetFromWatch(cmd.weight, cmd.reps)
                }
            }
            WearProtocol.MSG_ADJUST_REST -> {
                text.toIntOrNull()?.let { onAdjustRestFromWatch(it) }
            }
            WearProtocol.MSG_SKIP_REST -> onSkipRestFromWatch()
            WearProtocol.MSG_NEXT_EXERCISE -> onNextExerciseFromWatch()
            WearProtocol.MSG_FINISH_WORKOUT -> onFinishWorkoutFromWatch()
            WearProtocol.MSG_HEART_RATE -> {
                text.toIntOrNull()?.let { onHeartRateFromWatch(it) }
            }
        }
    }
}
