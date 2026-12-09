package com.ironpulse.app.data

import android.content.Context
import android.os.Build
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.HeartRateVariabilityRmssdRecord
import androidx.health.connect.client.records.HydrationRecord
import androidx.health.connect.client.records.MealType
import androidx.health.connect.client.records.NutritionRecord
import androidx.health.connect.client.records.OxygenSaturationRecord
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import com.ironpulse.shared.FitbitAirSnapshot
import com.ironpulse.shared.NutritionLogEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

enum class HealthConnectAvailability { AVAILABLE, NOT_INSTALLED, NOT_SUPPORTED }

/**
 * Thin, defensive wrapper over Health Connect. Every query is individually guarded so a
 * partially-granted permission set still yields a useful (partial) snapshot.
 */
object HealthConnectSyncManager {

    val REQUIRED_READ_PERMISSIONS: Set<String> = setOf(
        HealthPermission.getReadPermission(StepsRecord::class),
        HealthPermission.getReadPermission(HeartRateRecord::class),
        HealthPermission.getReadPermission(RestingHeartRateRecord::class),
        HealthPermission.getReadPermission(HeartRateVariabilityRmssdRecord::class),
        HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class),
        HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class),
        HealthPermission.getReadPermission(SleepSessionRecord::class),
        HealthPermission.getReadPermission(OxygenSaturationRecord::class),
        HealthPermission.getReadPermission(WeightRecord::class),
        HealthPermission.getReadPermission(NutritionRecord::class),
        HealthPermission.getReadPermission(HydrationRecord::class),
    )

    val BACKGROUND_READ_PERMISSION: String = HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND

    const val SOURCE_LABEL = "Health Connect"

    fun checkAvailability(context: Context): HealthConnectAvailability = runCatching {
        when (HealthConnectClient.getSdkStatus(context)) {
            HealthConnectClient.SDK_AVAILABLE -> HealthConnectAvailability.AVAILABLE
            HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> HealthConnectAvailability.NOT_INSTALLED
            // Before Android 14 Health Connect is a separate Play Store app the user can install.
            else -> if (Build.VERSION.SDK_INT < 34) {
                HealthConnectAvailability.NOT_INSTALLED
            } else {
                HealthConnectAvailability.NOT_SUPPORTED
            }
        }
    }.getOrDefault(HealthConnectAvailability.NOT_SUPPORTED)

    private fun clientOrNull(context: Context): HealthConnectClient? {
        if (checkAvailability(context) != HealthConnectAvailability.AVAILABLE) return null
        return runCatching { HealthConnectClient.getOrCreate(context) }.getOrNull()
    }

    /** True when at least Steps, Heart Rate, OR Nutrition read access has been granted. */
    suspend fun hasCorePermissions(context: Context): Boolean = runCatching {
        val client = clientOrNull(context) ?: return@runCatching false
        val granted = client.permissionController.getGrantedPermissions()
        HealthPermission.getReadPermission(StepsRecord::class) in granted ||
            HealthPermission.getReadPermission(HeartRateRecord::class) in granted ||
            HealthPermission.getReadPermission(NutritionRecord::class) in granted
    }.getOrDefault(false)

    /** True when the app may read Health Connect data while in the background (Android 14+/HC 1.1). */
    suspend fun hasBackgroundPermission(context: Context): Boolean = runCatching {
        val client = clientOrNull(context) ?: return@runCatching false
        BACKGROUND_READ_PERMISSION in client.permissionController.getGrantedPermissions()
    }.getOrDefault(false)

    suspend fun readTodaySnapshot(
        context: Context,
        date: LocalDate = LocalDate.now(),
    ): Result<FitbitAirSnapshot> = withContext(Dispatchers.IO) {
        runCatching {
            val client = clientOrNull(context)
                ?: error("Health Connect is not available on this device")
            val granted = client.permissionController.getGrantedPermissions()
            if (granted.none { it in REQUIRED_READ_PERMISSIONS }) {
                error("Health Connect permissions not granted yet")
            }

            val zone = ZoneId.systemDefault()
            val dayStart = date.atStartOfDay(zone).toInstant()
            val now = Instant.now()
            val dayEnd = if (date == LocalDate.now()) maxOf(now, dayStart.plusSeconds(1)) else date.plusDays(1).atStartOfDay(zone).toInstant()
            val dayRange = TimeRangeFilter.between(dayStart, dayEnd)
            val recentRange = TimeRangeFilter.between(dayEnd.minus(Duration.ofHours(36)), dayEnd)
            val sleepRange = TimeRangeFilter.between(dayStart.minus(Duration.ofHours(6)), dayEnd)
            val weightRange = TimeRangeFilter.between(dayEnd.minus(Duration.ofDays(30)), dayEnd)

            // ---- Aggregates (each individually guarded) ----
            val steps: Int? = runCatching {
                client.aggregate(AggregateRequest(setOf(StepsRecord.COUNT_TOTAL), dayRange))[StepsRecord.COUNT_TOTAL]
                    ?.toInt()?.coerceAtLeast(0)
            }.getOrNull()

            val activeKcal: Int? = runCatching {
                client.aggregate(
                    AggregateRequest(setOf(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL), dayRange),
                )[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]?.inKilocalories?.roundToInt()?.coerceAtLeast(0)
            }.getOrNull()

            val totalKcal: Int? = runCatching {
                client.aggregate(
                    AggregateRequest(setOf(TotalCaloriesBurnedRecord.ENERGY_TOTAL), dayRange),
                )[TotalCaloriesBurnedRecord.ENERGY_TOTAL]?.inKilocalories?.roundToInt()?.coerceAtLeast(0)
            }.getOrNull()

            val sleepHours: Double? = runCatching {
                client.aggregate(
                    AggregateRequest(setOf(SleepSessionRecord.SLEEP_DURATION_TOTAL), sleepRange),
                )[SleepSessionRecord.SLEEP_DURATION_TOTAL]
                    ?.let { (it.seconds / 360.0).roundToInt() / 10.0 } // hours, 1 decimal
                    ?.takeIf { it > 0.0 }
            }.getOrNull()

            // ---- Latest point-in-time readings ----
            val liveHr: Int? = runCatching {
                client.readRecords(
                    ReadRecordsRequest(
                        recordType = HeartRateRecord::class,
                        timeRangeFilter = recentRange,
                        ascendingOrder = false,
                        pageSize = 5,
                    ),
                ).records
                    .flatMap { it.samples }
                    .maxByOrNull { it.time }
                    ?.beatsPerMinute?.toInt()
                    ?.takeIf { it in 25..240 }
            }.getOrNull()

            val restingHr: Int? = runCatching {
                client.readRecords(
                    ReadRecordsRequest(
                        recordType = RestingHeartRateRecord::class,
                        timeRangeFilter = recentRange,
                        ascendingOrder = false,
                        pageSize = 1,
                    ),
                ).records.firstOrNull()?.beatsPerMinute?.toInt()?.takeIf { it in 25..200 }
            }.getOrNull()

            val hrv: Double? = runCatching {
                client.readRecords(
                    ReadRecordsRequest(
                        recordType = HeartRateVariabilityRmssdRecord::class,
                        timeRangeFilter = recentRange,
                        ascendingOrder = false,
                        pageSize = 1,
                    ),
                ).records.firstOrNull()?.heartRateVariabilityMillis?.takeIf { it.isFinite() && it > 0.0 }
            }.getOrNull()

            val spo2: Double? = runCatching {
                client.readRecords(
                    ReadRecordsRequest(
                        recordType = OxygenSaturationRecord::class,
                        timeRangeFilter = recentRange,
                        ascendingOrder = false,
                        pageSize = 1,
                    ),
                ).records.firstOrNull()?.percentage?.value?.takeIf { it in 50.0..100.0 }
            }.getOrNull()

            val weightKg: Double? = runCatching {
                client.readRecords(
                    ReadRecordsRequest(
                        recordType = WeightRecord::class,
                        timeRangeFilter = weightRange,
                        ascendingOrder = false,
                        pageSize = 1,
                    ),
                ).records.firstOrNull()?.weight?.inKilograms?.takeIf { it in 20.0..400.0 }
            }.getOrNull()

            val hasAny = listOf<Any?>(steps, activeKcal, totalKcal, sleepHours, liveHr, restingHr, hrv, spo2, weightKg)
                .any { it != null }
            if (!hasAny) error("Health Connect returned no data for $date (check permissions & data sources)")

            val syncedAt = System.currentTimeMillis()
            FitbitAirSnapshot(
                dateStr = date.toString(),
                deviceName = SOURCE_LABEL,
                steps = steps,
                caloriesBurned = totalKcal,
                restingHeartRate = restingHr,
                hrvMs = hrv,
                sleepHours = sleepHours,
                spo2Pct = spo2,
                weightKg = weightKg,
                sourceLabel = SOURCE_LABEL,
                syncedAtEpochMs = syncedAt,
                liveHeartRate = liveHr,
                activeCaloriesBurned = activeKcal,
                healthConnectSyncedAtEpochMs = syncedAt,
            )
        }
    }

    /**
     * Reads today's NutritionRecord entries from Health Connect (e.g. written by MyFitnessPal,
     * Cronometer, Samsung Health, or Fitbit) and converts them into IronPulse NutritionLogEntry items.
     */
    suspend fun readTodayNutritionRecords(
        context: Context,
        date: LocalDate = LocalDate.now(),
    ): Result<List<NutritionLogEntry>> = withContext(Dispatchers.IO) {
        runCatching {
            val client = clientOrNull(context) ?: return@runCatching emptyList()
            val granted = client.permissionController.getGrantedPermissions()
            if (HealthPermission.getReadPermission(NutritionRecord::class) !in granted) {
                return@runCatching emptyList()
            }
            val zone = ZoneId.systemDefault()
            val dayStart = date.atStartOfDay(zone).toInstant()
            val dayEnd = date.plusDays(1).atStartOfDay(zone).toInstant()
            val records = client.readRecords(
                ReadRecordsRequest(
                    recordType = NutritionRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(dayStart, dayEnd),
                    ascendingOrder = true,
                    pageSize = 200,
                ),
            ).records

            val dateKey = date.toString()
            records.mapNotNull { rec ->
                val kcal = rec.energy?.inKilocalories?.roundToInt()?.coerceAtLeast(0) ?: 0
                val pro = rec.protein?.inGrams?.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
                val carbs = rec.totalCarbohydrate?.inGrams?.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
                val fat = rec.totalFat?.inGrams?.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
                val fiber = rec.dietaryFiber?.inGrams?.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
                val sugar = rec.sugar?.inGrams?.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
                if (kcal <= 0 && pro <= 0.0 && carbs <= 0.0 && fat <= 0.0) return@mapNotNull null

                val originPkg = rec.metadata.dataOrigin.packageName.lowercase()
                val isMfp = originPkg.contains("myfitnesspal")
                val mealSlot = when (rec.mealType) {
                    MealType.MEAL_TYPE_BREAKFAST -> "breakfast"
                    MealType.MEAL_TYPE_LUNCH -> "lunch"
                    MealType.MEAL_TYPE_DINNER -> "dinner"
                    else -> "snacks"
                }
                val slotLabel = mealSlot.replaceFirstChar { it.uppercase() }
                val rawName = rec.name?.trim().orEmpty()
                val displayName = when {
                    rawName.isNotBlank() -> rawName
                    isMfp -> "MyFitnessPal $slotLabel"
                    else -> "Health Connect $slotLabel"
                }
                NutritionLogEntry(
                    id = "hc_nut_${rec.metadata.id}",
                    dateKey = dateKey,
                    mealSlot = mealSlot,
                    name = displayName,
                    brand = if (isMfp) "MyFitnessPal" else "Health Connect",
                    calories = kcal,
                    proteinGrams = (pro * 10.0).roundToInt() / 10.0,
                    carbsGrams = (carbs * 10.0).roundToInt() / 10.0,
                    fatGrams = (fat * 10.0).roundToInt() / 10.0,
                    fiberGrams = (fiber * 10.0).roundToInt() / 10.0,
                    sugarGrams = (sugar * 10.0).roundToInt() / 10.0,
                    source = if (isMfp) "myfitnesspal_hc" else "health_connect",
                    loggedAtEpochMs = rec.startTime.toEpochMilli(),
                )
            }
        }
    }
}
