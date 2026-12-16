package com.ironpulse.app.data

import android.content.Context
import com.ironpulse.shared.FoodSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate

data class NutritionSyncResult(
    val ok: Boolean,
    val added: Int = 0,
    val updated: Int = 0,
    val removed: Int = 0,
    val message: String,
)

/**
 * Pulls the food diary from Health Connect (MyFitnessPal by default) and mirrors it into the
 * local log. Independent of the biometrics toggle so food never silently stops syncing.
 */
object NutritionSync {
    private val mutex = Mutex()

    suspend fun sync(context: Context): NutritionSyncResult = withContext(Dispatchers.IO) {
        mutex.withLock {
            val appContext = context.applicationContext ?: context
            val store = LocalStore(appContext)
            val settings = store.loadSettings()
            if (!settings.healthConnectEnabled) {
                return@withLock NutritionSyncResult(false, message = "Health Connect is off")
            }
            if (settings.foodSource == FoodSource.IRONPULSE) {
                return@withLock NutritionSyncResult(false, message = "Food source is IronPulse — nothing to import")
            }
            val today = LocalDate.now()
            val windowDates = HealthConnectSyncManager.nutritionWindowDates(today)
            val fresh = HealthConnectSyncManager.readNutritionWindow(
                context = appContext,
                mfpOnly = settings.foodSource == FoodSource.MYFITNESSPAL,
                today = today,
            ).getOrElse { err ->
                // Read failed: keep everything as-is (never treat a failed read as "all deleted").
                return@withLock NutritionSyncResult(false, message = "Food sync failed: ${err.message}")
            }

            var result: NutritionImportMerger.Result? = null
            store.updateNutritionLogs { current ->
                NutritionImportMerger.merge(current, fresh, windowDates).also { result = it }.entries
            }
            val r = result!!
            if (r.changed) {
                StoreSyncBus.emit(StoreChange.NUTRITION)
                StoreSyncBus.requestWidgetRefreshAll(appContext)
            }
            val src = if (settings.foodSource == FoodSource.MYFITNESSPAL) "MyFitnessPal" else "Health Connect"
            NutritionSyncResult(
                ok = true,
                added = r.added,
                updated = r.updated,
                removed = r.removed,
                message = if (r.changed) "$src: +${r.added} new, ${r.updated} edited, ${r.removed} removed"
                else "$src food diary up to date",
            )
        }
    }
}
