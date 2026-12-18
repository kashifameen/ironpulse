package com.ironpulse.app.service

import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import com.ironpulse.app.data.ActiveWorkoutBadge
import com.ironpulse.app.data.ActiveWorkoutWidgetCache
import com.ironpulse.app.data.BiometricsMergeEngine
import com.ironpulse.app.data.LocalStore
import com.ironpulse.app.data.StoreChange
import com.ironpulse.app.data.StoreSyncBus
import com.ironpulse.app.data.WatchTelemetryCodec
import com.ironpulse.app.data.WatchWorkoutStarter
import com.ironpulse.app.data.WearDataPublisher
import com.ironpulse.app.widget.IronPulseWidgetUpdater
import com.ironpulse.shared.WatchBiometricsSnapshot
import com.ironpulse.shared.WearProtocol
import kotlinx.coroutines.runBlocking
import java.time.LocalDate

/**
 * Receives Wear OS biometrics even when the phone app is closed: persists them atomically into
 * [LocalStore], notifies the in-app [StoreSyncBus] and refreshes home-screen widgets.
 * Also starts a routine the watch asked for (see [WatchWorkoutStarter]).
 */
class PhoneWearListenerService : WearableListenerService() {

    override fun onMessageReceived(event: MessageEvent) {
        runCatching {
            val text = event.data.decodeToString()
            when (event.path) {
                WearProtocol.MSG_WATCH_TELEMETRY -> {
                    WatchTelemetryCodec.decode(text)?.let { handleTelemetry(it) }
                }
                WearProtocol.MSG_HEART_RATE -> {
                    // Workout HR pings arrive ~1 Hz; persist at most every 15 s.
                    val now = System.currentTimeMillis()
                    if (now - lastHeartRateHandledMs >= HEART_RATE_THROTTLE_MS) {
                        WatchTelemetryCodec.fromHeartRateText(text)?.let {
                            lastHeartRateHandledMs = now
                            handleTelemetry(it)
                        }
                    }
                }
                WearProtocol.MSG_START_ROUTINE -> {
                    text.trim().takeIf { it.isNotEmpty() }?.let { handleStartRoutine(it) }
                }
            }
        }
    }

    /**
     * App open: the ViewModel takes it. App closed: the workout is saved to disk and the watch is
     * sent the same snapshot the app would send. A workout already in progress is only re-sent.
     */
    private fun handleStartRoutine(routineId: String) {
        val snapshot = when (val outcome = WatchWorkoutStarter.start(applicationContext, routineId)) {
            is WatchWorkoutStarter.Outcome.Started -> {
                runCatching {
                    ActiveWorkoutWidgetCache.update(
                        ActiveWorkoutBadge(
                            isActive = true,
                            workoutName = outcome.state.workoutName.ifBlank { "Workout" },
                            completedSets = outcome.state.completedSetsCount,
                        )
                    )
                    IronPulseWidgetUpdater.refreshMacrosWidgets(applicationContext)
                    IronPulseWidgetUpdater.refreshTrainingWidgets(applicationContext)
                }
                // The watch's set buttons need the app open; say so on the phone.
                WatchStartNotifier.show(applicationContext, outcome.state.workoutName)
                outcome.snapshot
            }
            is WatchWorkoutStarter.Outcome.AlreadyActive -> outcome.snapshot
            WatchWorkoutStarter.Outcome.HandedToApp, WatchWorkoutStarter.Outcome.UnknownRoutine -> return
        }
        // Listener callbacks run on a background thread; wait so the push lands before the service is torn down.
        runBlocking { WearDataPublisher.putWorkoutSnapshot(applicationContext, snapshot) }
    }

    override fun onDataChanged(events: DataEventBuffer) {
        runCatching {
            for (event in events) {
                if (event.type != DataEvent.TYPE_CHANGED) continue
                if (event.dataItem.uri.path != WearProtocol.PATH_WATCH_TELEMETRY) continue
                WatchTelemetryCodec.decodeDataItem(event.dataItem)?.let { handleTelemetry(it) }
            }
        }
    }

    private fun handleTelemetry(watch: WatchBiometricsSnapshot) {
        val store = LocalStore(applicationContext)
        val today = watch.dateStr.ifBlank { LocalDate.now().toString() }
        val existingToday = store.loadBiometricHistory().firstOrNull { it.dateStr == today }
            ?: store.loadFitbitSnapshot()?.takeIf { it.dateStr == today }
        val snapshot = BiometricsMergeEngine.fromWatchTelemetry(watch, existingToday)
        store.saveBiometricSnapshotAtomic(snapshot)
        StoreSyncBus.emit(StoreChange.BIOMETRICS)
        StoreSyncBus.requestWidgetRefreshAll(applicationContext)
    }

    private companion object {
        const val HEART_RATE_THROTTLE_MS = 15_000L

        @Volatile
        var lastHeartRateHandledMs = 0L
    }
}
