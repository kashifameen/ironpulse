package com.ironpulse.app.data

import android.content.Context
import com.ironpulse.shared.FitbitAirSnapshot
import com.ironpulse.shared.WatchBiometricsSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

data class BiometricsSyncResult(
    val snapshot: FitbitAirSnapshot?,
    val syncedSources: List<String>,
    val summaryMessage: String,
    val errorMessages: List<String>,
)

/**
 * Orchestrates Wear OS Watch + Health Connect + Fitbit Air MCP into one merged daily
 * [FitbitAirSnapshot], persists it atomically, then notifies the in-app bus and widgets.
 * Used by the app, home-screen widget "Sync Now" button and [com.ironpulse.app.service.BiometricsSyncWorker].
 */
object BiometricsSyncCoordinator {

    const val SOURCE_WATCH = "Wear OS Watch"
    const val SOURCE_HEALTH_CONNECT = "Health Connect"
    const val SOURCE_MCP = "Fitbit Air MCP"

    private const val WATCH_RESPONSE_WAIT_MS = 1_500L

    private sealed interface SourceOutcome {
        val name: String
        data class Success(override val name: String, val snapshot: FitbitAirSnapshot) : SourceOutcome
        data class Skipped(override val name: String) : SourceOutcome
        data class Failed(override val name: String, val message: String) : SourceOutcome
    }

    suspend fun syncAll(context: Context, triggerWatchPull: Boolean = true): BiometricsSyncResult =
        withContext(Dispatchers.IO) {
            val appContext = context.applicationContext ?: context
            val store = LocalStore(appContext)
            val settings = store.loadSettings()
            val today = LocalDate.now().toString()

            val outcomes: List<SourceOutcome> = coroutineScope {
                val watch = async { syncWatch(appContext, store, today, triggerWatchPull) }
                val healthConnect = async { syncHealthConnect(appContext, settings.healthConnectEnabled) }
                val mcp = async { syncMcp(store, settings) }
                listOf(watch.await(), healthConnect.await(), mcp.await())
            }

            val errors = outcomes.filterIsInstance<SourceOutcome.Failed>()
                .map { "${it.name}: ${it.message}" }
            val successes = outcomes.filterIsInstance<SourceOutcome.Success>()

            var latestMerged: FitbitAirSnapshot? = null
            for (ok in successes) {
                // Per-source atomic merge (by dateStr) keeps different-day payloads from clobbering today.
                latestMerged = runCatching { store.saveBiometricSnapshotAtomic(ok.snapshot).first }
                    .getOrElse { err ->
                        return@withContext failureResult(store, today, errors + "Save failed: ${err.message}")
                    }
            }

            val finalSnapshot = store.loadBiometricHistory().firstOrNull { it.dateStr == today }
                ?: latestMerged
                ?: store.loadFitbitSnapshot()

            // Auto weight log (Health Connect / MCP only), never overriding manual entries.
            var weightLogged = false
            val incomingWeightKg = successes
                .filter { it.name == SOURCE_HEALTH_CONNECT || it.name == SOURCE_MCP }
                .mapNotNull { it.snapshot.weightKg }
                .lastOrNull()
            if (incomingWeightKg != null) {
                weightLogged = runCatching {
                    val updated = BiometricsMergeEngine.mergeAutoWeightMeasurement(
                        existing = store.loadMeasurements(),
                        weightKg = incomingWeightKg,
                        dateKey = today,
                        sourceNote = "Auto-synced from ${successes.filter { it.snapshot.weightKg != null }.joinToString(" + ") { it.name }}",
                        weightUnit = settings.weightUnit,
                    )
                    if (updated != null) {
                        store.saveMeasurements(updated)
                        true
                    } else false
                }.getOrDefault(false)
            }

            var nutritionImported = 0
            if (settings.healthConnectEnabled) {
                val hcMeals = HealthConnectSyncManager.readTodayNutritionRecords(appContext).getOrDefault(emptyList())
                if (hcMeals.isNotEmpty()) {
                    val existing = store.loadNutritionLogs().toMutableList()
                    val byId = existing.associateBy { it.id }.toMutableMap()
                    hcMeals.forEach { meal ->
                        if (byId[meal.id] != meal) {
                            byId[meal.id] = meal
                            nutritionImported += 1
                        }
                    }
                    if (nutritionImported > 0) {
                        store.saveNutritionLogs(byId.values.sortedByDescending { it.loggedAtEpochMs })
                    }
                }
            }

            if (successes.isNotEmpty() || nutritionImported > 0) {
                if (successes.isNotEmpty()) StoreSyncBus.emit(StoreChange.BIOMETRICS)
                if (weightLogged) StoreSyncBus.emit(StoreChange.MEASUREMENTS)
                StoreSyncBus.emit(StoreChange.NUTRITION) // wearable activity & HC/MFP meals update macros & water targets
            }
            // Always redraw so "Syncing…" states and stale timestamps clear.
            StoreSyncBus.requestWidgetRefreshAll(appContext)

            val syncedNames = successes.map { it.name }
            BiometricsSyncResult(
                snapshot = finalSnapshot,
                syncedSources = syncedNames,
                summaryMessage = buildSummary(syncedNames, finalSnapshot, errors, weightLogged) +
                    if (nutritionImported > 0) " • $nutritionImported MFP/HC meal${if (nutritionImported == 1) "" else "s"} synced" else "",
                errorMessages = errors,
            )
        }

    private fun failureResult(store: LocalStore, today: String, errors: List<String>): BiometricsSyncResult {
        val snap = store.loadBiometricHistory().firstOrNull { it.dateStr == today } ?: store.loadFitbitSnapshot()
        return BiometricsSyncResult(
            snapshot = snap,
            syncedSources = emptyList(),
            summaryMessage = "Biometrics sync failed",
            errorMessages = errors,
        )
    }

    private fun buildSummary(
        sources: List<String>,
        snapshot: FitbitAirSnapshot?,
        errors: List<String>,
        weightLogged: Boolean,
    ): String {
        if (sources.isEmpty()) {
            return if (errors.isNotEmpty()) "Sync failed — ${errors.first()}"
            else "No biometric sources connected yet — enable Health Connect, pair your watch or set up Fitbit Air MCP."
        }
        val parts = mutableListOf("Synced ${sources.joinToString(" + ")}")
        val steps = snapshot?.let { maxOf(it.steps ?: 0, it.watchSteps ?: 0) }?.takeIf { it > 0 }
        if (steps != null) parts += String.format(Locale.US, "%,d steps", steps)
        (snapshot?.liveHeartRate ?: snapshot?.watchHeartRate ?: snapshot?.restingHeartRate)?.let { parts += "$it bpm" }
        snapshot?.readinessScore?.let { parts += "Readiness $it/100" }
        if (weightLogged) parts += "weight logged"
        if (errors.isNotEmpty()) parts += "${errors.size} source${if (errors.size == 1) "" else "s"} failed"
        return parts.joinToString(" • ")
    }

    // ---------------------------------------------------------------- sources

    private suspend fun syncWatch(
        context: Context,
        store: LocalStore,
        today: String,
        triggerPull: Boolean,
    ): SourceOutcome {
        return try {
            val bridge = WearSyncBridge(
                context = context,
                scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
                onCompleteSetFromWatch = { _, _ -> },
                onAdjustRestFromWatch = {},
                onSkipRestFromWatch = {},
                onNextExerciseFromWatch = {},
                onFinishWorkoutFromWatch = {},
                onHeartRateFromWatch = {},
            )
            if (triggerPull && bridge.requestWatchTelemetry()) delay(WATCH_RESPONSE_WAIT_MS)
            val telemetry = bridge.readLatestWatchTelemetry()
                ?: return SourceOutcome.Skipped(SOURCE_WATCH)
            if (!isFromToday(telemetry, today)) return SourceOutcome.Skipped(SOURCE_WATCH)
            val existingToday = store.loadBiometricHistory().firstOrNull { it.dateStr == today }
                ?: store.loadFitbitSnapshot()?.takeIf { it.dateStr == today }
            SourceOutcome.Success(SOURCE_WATCH, BiometricsMergeEngine.fromWatchTelemetry(telemetry, existingToday))
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            SourceOutcome.Failed(SOURCE_WATCH, t.message ?: t.javaClass.simpleName)
        }
    }

    private fun isFromToday(watch: WatchBiometricsSnapshot, today: String): Boolean {
        if (watch.dateStr.isNotBlank()) return watch.dateStr == today
        val startOfToday = LocalDate.parse(today).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        return watch.syncedAtEpochMs >= startOfToday
    }

    private suspend fun syncHealthConnect(context: Context, enabled: Boolean): SourceOutcome {
        if (!enabled) return SourceOutcome.Skipped(SOURCE_HEALTH_CONNECT)
        return try {
            when (HealthConnectSyncManager.checkAvailability(context)) {
                HealthConnectAvailability.AVAILABLE -> Unit
                HealthConnectAvailability.NOT_INSTALLED ->
                    return SourceOutcome.Failed(SOURCE_HEALTH_CONNECT, "Health Connect is not installed")
                HealthConnectAvailability.NOT_SUPPORTED ->
                    return SourceOutcome.Failed(SOURCE_HEALTH_CONNECT, "Health Connect is not supported on this device")
            }
            if (!HealthConnectSyncManager.hasCorePermissions(context)) {
                return SourceOutcome.Failed(SOURCE_HEALTH_CONNECT, "permission not granted — open Settings to allow access")
            }
            HealthConnectSyncManager.readTodaySnapshot(context).fold(
                onSuccess = { SourceOutcome.Success(SOURCE_HEALTH_CONNECT, it) },
                onFailure = { SourceOutcome.Failed(SOURCE_HEALTH_CONNECT, it.message ?: "read failed") },
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            SourceOutcome.Failed(SOURCE_HEALTH_CONNECT, t.message ?: t.javaClass.simpleName)
        }
    }

    private suspend fun syncMcp(store: LocalStore, settings: com.ironpulse.shared.AppSettings): SourceOutcome {
        if (!settings.fitbitMcpEnabled) return SourceOutcome.Skipped(SOURCE_MCP)
        return try {
            store.fetchFitbitAirSnapshot(settings).fold(
                onSuccess = { SourceOutcome.Success(SOURCE_MCP, it) },
                onFailure = { SourceOutcome.Failed(SOURCE_MCP, it.message ?: "sync failed") },
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            SourceOutcome.Failed(SOURCE_MCP, t.message ?: t.javaClass.simpleName)
        }
    }
}
