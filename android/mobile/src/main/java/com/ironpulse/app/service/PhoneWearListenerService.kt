package com.ironpulse.app.service

import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import com.ironpulse.app.data.BiometricsMergeEngine
import com.ironpulse.app.data.LocalStore
import com.ironpulse.app.data.StoreChange
import com.ironpulse.app.data.StoreSyncBus
import com.ironpulse.app.data.WatchTelemetryCodec
import com.ironpulse.shared.WatchBiometricsSnapshot
import com.ironpulse.shared.WearProtocol
import java.time.LocalDate

/**
 * Receives Wear OS biometrics even when the phone app is closed: persists them atomically into
 * [LocalStore], notifies the in-app [StoreSyncBus] and refreshes home-screen widgets.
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
            }
        }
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
