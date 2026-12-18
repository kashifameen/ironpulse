package com.ironpulse.app.data

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.util.concurrent.atomic.AtomicReference

/** Which on-disk store changed (emitted from widgets, services and the ViewModel). */
enum class StoreChange { SETTINGS, REMINDERS, BIOMETRICS, NUTRITION, WORKOUT, MEASUREMENTS }

/**
 * Lightweight process-wide event bus so the in-app ViewModel can reload after widgets,
 * background services or the Wear listener mutate [LocalStore] files.
 */
object StoreSyncBus {
    private val _changes = MutableSharedFlow<StoreChange>(extraBufferCapacity = 64)
    val changes: SharedFlow<StoreChange> = _changes.asSharedFlow()

    fun emit(change: StoreChange) {
        _changes.tryEmit(change)
    }

    private val WIDGET_PROVIDER_CLASS_NAMES = listOf(
        "com.ironpulse.app.widget.WaterWidgetProvider",
        "com.ironpulse.app.widget.MacrosWorkoutWidgetProvider",
        "com.ironpulse.app.widget.HabitsWidgetProvider",
        "com.ironpulse.app.widget.BiometricsWidgetProvider",
        "com.ironpulse.app.widget.QuickLogWidgetProvider",
        "com.ironpulse.app.widget.TrainingWidgetProvider",
    )

    /**
     * Asks every IronPulse home-screen widget provider to redraw. Safe when a provider is not
     * registered / not pinned (silently skipped).
     */
    fun requestWidgetRefreshAll(context: Context) {
        val appContext = context.applicationContext ?: context
        for (className in WIDGET_PROVIDER_CLASS_NAMES) {
            runCatching {
                val component = ComponentName(appContext.packageName, className)
                val ids = AppWidgetManager.getInstance(appContext).getAppWidgetIds(component)
                if (ids != null && ids.isNotEmpty()) {
                    val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE).apply {
                        this.component = component
                        putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                    }
                    appContext.sendBroadcast(intent)
                }
            }
        }
    }
}

/** Compact live-workout state mirrored for the Macros + Workout home-screen widget. */
data class ActiveWorkoutBadge(
    val isActive: Boolean,
    val workoutName: String,
    val completedSets: Int,
)

/**
 * Process-scoped cache so a widget can never show a phantom live workout after process death
 * (live workouts are in-memory only).
 */
object ActiveWorkoutWidgetCache {
    private val ref = AtomicReference<ActiveWorkoutBadge?>(null)

    fun update(badge: ActiveWorkoutBadge?) {
        ref.set(badge)
    }

    fun get(): ActiveWorkoutBadge? = ref.get()
}
