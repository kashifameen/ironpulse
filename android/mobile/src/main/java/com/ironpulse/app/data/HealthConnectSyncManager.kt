package com.ironpulse.app.data

import android.content.Context
import android.os.Build
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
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
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.units.Energy
import androidx.health.connect.client.units.Mass
import androidx.health.connect.client.units.Volume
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

    /** Lets MyFitnessPal (and Google Fit etc.) see lifting sessions and credit exercise calories. */
    val WRITE_PERMISSIONS: Set<String> = setOf(
        HealthPermission.getWritePermission(ExerciseSessionRecord::class),
        HealthPermission.getWritePermission(ActiveCaloriesBurnedRecord::class),
    )

    /** Lets Google Health and other apps see food and water logged in IronPulse. */
    val FOOD_WRITE_PERMISSIONS: Set<String> = setOf(
        HealthPermission.getWritePermission(NutritionRecord::class),
        HealthPermission.getWritePermission(HydrationRecord::class),
    )

    /** Everything IronPulse asks for in one Health Connect permission sheet. */
    val REQUESTED_PERMISSIONS: Set<String> get() = REQUIRED_READ_PERMISSIONS + WRITE_PERMISSIONS + FOOD_WRITE_PERMISSIONS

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

    /**
     * Everything to ask for in one go: [REQUESTED_PERMISSIONS] plus background reading where this
     * phone's Health Connect offers it (asking for it elsewhere could stop the sheet from opening).
     */
    fun requestedPermissions(context: Context): Set<String> =
        if (backgroundReadAvailable(context)) REQUESTED_PERMISSIONS + BACKGROUND_READ_PERMISSION else REQUESTED_PERMISSIONS

    private fun backgroundReadAvailable(context: Context): Boolean = runCatching {
        val client = clientOrNull(context) ?: return@runCatching false
        client.features.getFeatureStatus(HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_IN_BACKGROUND) ==
            HealthConnectFeatures.FEATURE_STATUS_AVAILABLE
    }.getOrDefault(false)

    /** What Health Connect currently allows IronPulse, or null when it can't be asked. */
    suspend fun grantedPermissions(context: Context): Set<String>? = runCatching {
        clientOrNull(context)?.permissionController?.getGrantedPermissions()
    }.getOrNull()

    private val PERMISSION_LABELS = linkedMapOf(
        "READ_STEPS" to "Steps",
        "READ_HEART_RATE" to "Heart rate",
        "READ_RESTING_HEART_RATE" to "Resting heart rate",
        "READ_HEART_RATE_VARIABILITY" to "Heart rate variability",
        "READ_ACTIVE_CALORIES_BURNED" to "Active calories",
        "READ_TOTAL_CALORIES_BURNED" to "Total calories",
        "READ_SLEEP" to "Sleep",
        "READ_OXYGEN_SATURATION" to "Oxygen saturation",
        "READ_WEIGHT" to "Weight",
        "READ_NUTRITION" to "Food",
        "READ_HYDRATION" to "Water",
        "WRITE_EXERCISE" to "Workouts (write)",
        "WRITE_ACTIVE_CALORIES_BURNED" to "Active calories (write)",
        "WRITE_NUTRITION" to "Food (write)",
        "WRITE_HYDRATION" to "Water (write)",
        "READ_HEALTH_DATA_IN_BACKGROUND" to "Background reading",
    )

    /** "android.permission.health.READ_SLEEP" → "Sleep", as Health Connect's own screen names it. */
    fun permissionLabel(permission: String): String {
        val key = permission.substringAfterLast('.')
        return PERMISSION_LABELS[key] ?: key.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }
    }

    /** Names of the [requested] permissions that are not in [granted], in the order the app lists them. */
    fun missingLabels(granted: Set<String>, requested: Set<String>): List<String> {
        val order = PERMISSION_LABELS.keys.toList()
        return (requested - granted)
            .sortedBy { p -> order.indexOf(p.substringAfterLast('.')).let { if (it < 0) Int.MAX_VALUE else it } }
            .map { permissionLabel(it) }
    }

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
            // Only a weigh-in from this day counts: the snapshot's weight is auto-logged as this
            // day's bodyweight, so an older reading must not be re-dated to today.
            val weightRange = dayRange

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
    const val MYFITNESSPAL_PACKAGE = "com.myfitnesspal.android"

    /**
     * Calories for a resistance-training session: MET 5.0 (Compendium "resistance training,
     * multiple exercises, 8-15 reps", vigorous-ish incl. rest) × bodyweight × hours.
     * Rest periods are part of the session, so this intentionally stays conservative.
     */
    fun estimateStrengthKcal(durationSeconds: Int, bodyWeightKg: Double): Int {
        val hours = durationSeconds.coerceIn(0, 6 * 3600) / 3600.0
        val kg = bodyWeightKg.takeIf { it.isFinite() && it in 30.0..300.0 } ?: 80.0
        return (5.0 * kg * hours).roundToInt()
    }

    /**
     * Writes a finished lifting workout to Health Connect as a strength-training session plus its
     * active calories. Uses a stable clientRecordId so re-sending the same workout updates rather
     * than duplicates. Returns the kcal written.
     */
    suspend fun writeStrengthWorkout(
        context: Context,
        workoutId: String,
        title: String,
        startEpochMs: Long,
        endEpochMs: Long,
        bodyWeightKg: Double,
        exerciseType: Int = ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING,
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val client = clientOrNull(context) ?: error("Health Connect is not available")
            val granted = client.permissionController.getGrantedPermissions()
            require(WRITE_PERMISSIONS.all { it in granted }) { "Health Connect write permission not granted" }
            val start = Instant.ofEpochMilli(startEpochMs)
            val end = Instant.ofEpochMilli(maxOf(endEpochMs, startEpochMs + 60_000L))
            val offset = ZoneId.systemDefault().rules.getOffset(start)
            val kcal = estimateStrengthKcal(((end.toEpochMilli() - start.toEpochMilli()) / 1000L).toInt(), bodyWeightKg)
            val version = endEpochMs
            client.insertRecords(
                listOf(
                    ExerciseSessionRecord(
                        startTime = start,
                        startZoneOffset = offset,
                        endTime = end,
                        endZoneOffset = offset,
                        metadata = Metadata.manualEntry("ironpulse_session_$workoutId", version),
                        exerciseType = exerciseType,
                        title = title.take(100),
                    ),
                    ActiveCaloriesBurnedRecord(
                        startTime = start,
                        startZoneOffset = offset,
                        endTime = end,
                        endZoneOffset = offset,
                        energy = Energy.kilocalories(kcal.toDouble()),
                        metadata = Metadata.manualEntry("ironpulse_kcal_$workoutId", version),
                    ),
                ),
            )
            kcal
        }
    }
    // ---------------- Food and water written by IronPulse ----------------

    private fun foodClientId(entryId: String) = "ironpulse_food_$entryId"

    suspend fun hasFoodWritePermission(context: Context): Boolean = runCatching {
        val client = clientOrNull(context) ?: return@runCatching false
        client.permissionController.getGrantedPermissions().containsAll(FOOD_WRITE_PERMISSIONS)
    }.getOrDefault(false)

    /**
     * When a logged food happened, for Health Connect: the moment it was logged if that falls on
     * its diary day, otherwise a typical time for its meal on that day (food added to a past day).
     */
    fun foodRecordStart(entry: NutritionLogEntry, zone: ZoneId = ZoneId.systemDefault()): Instant {
        val day = runCatching { LocalDate.parse(entry.dateKey) }.getOrNull() ?: LocalDate.now(zone)
        val logged = Instant.ofEpochMilli(entry.loggedAtEpochMs)
        if (entry.loggedAtEpochMs > 0 && logged.atZone(zone).toLocalDate() == day) return logged
        val hour = when (entry.mealSlot.lowercase()) {
            "breakfast" -> 8
            "lunch" -> 13
            "dinner" -> 19
            else -> 16
        }
        return day.atTime(hour, 0).atZone(zone).toInstant()
    }

    /**
     * Mirrors foods logged in IronPulse to Health Connect. A stable clientRecordId per entry means
     * an edited entry replaces its earlier record. Imported entries are never written back.
     */
    suspend fun writeNutritionEntries(context: Context, entries: List<NutritionLogEntry>): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                // Imported foods are never written back; website foods change on the website, so they stay out too.
                val own = entries.filterNot { it.isReadOnly }
                if (own.isEmpty()) return@runCatching 0
                val client = clientOrNull(context) ?: error("Health Connect is not available")
                val granted = client.permissionController.getGrantedPermissions()
                require(HealthPermission.getWritePermission(NutritionRecord::class) in granted) {
                    "Health Connect nutrition write permission not granted"
                }
                val zone = ZoneId.systemDefault()
                val version = System.currentTimeMillis()
                val records = own.map { e ->
                    val start = foodRecordStart(e, zone)
                    val offset = zone.rules.getOffset(start)
                    NutritionRecord(
                        startTime = start,
                        startZoneOffset = offset,
                        endTime = start.plusSeconds(15 * 60),
                        endZoneOffset = offset,
                        metadata = Metadata.manualEntry(foodClientId(e.id), version),
                        name = e.name.take(100),
                        mealType = when (e.mealSlot.lowercase()) {
                            "breakfast" -> MealType.MEAL_TYPE_BREAKFAST
                            "lunch" -> MealType.MEAL_TYPE_LUNCH
                            "dinner" -> MealType.MEAL_TYPE_DINNER
                            else -> MealType.MEAL_TYPE_SNACK
                        },
                        energy = Energy.kilocalories(boundedAmount(e.calories.toDouble(), 100_000.0)),
                        protein = Mass.grams(boundedAmount(e.proteinGrams, 100_000.0)),
                        totalCarbohydrate = Mass.grams(boundedAmount(e.carbsGrams, 100_000.0)),
                        totalFat = Mass.grams(boundedAmount(e.fatGrams, 100_000.0)),
                        dietaryFiber = Mass.grams(boundedAmount(e.fiberGrams, 100_000.0)),
                        sugar = Mass.grams(boundedAmount(e.sugarGrams, 100_000.0)),
                        saturatedFat = Mass.grams(boundedAmount(e.saturatedFatGrams, 100_000.0)),
                        // Health Connect refuses more than 100 g of sodium, and one refused record fails the batch.
                        sodium = Mass.milligrams(boundedAmount(e.sodiumMg, 100_000.0)),
                    )
                }
                client.insertRecords(records)
                records.size
            }
        }

    suspend fun deleteNutritionEntries(context: Context, entryIds: List<String>): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val ids = entryIds.filterNot { it.startsWith(NutritionLogEntry.IMPORTED_ID_PREFIX) }
                if (ids.isEmpty()) return@runCatching
                val client = clientOrNull(context) ?: error("Health Connect is not available")
                client.deleteRecords(
                    recordType = NutritionRecord::class,
                    recordIdsList = emptyList(),
                    clientRecordIdsList = ids.map(::foodClientId),
                )
            }
        }

    /**
     * A session of lifting (or lifting plus some cardio) is strength training. A cardio-only
     * session is filed under the activity its first exercise names, so other apps show it properly.
     */
    fun exerciseTypeFor(exerciseNames: List<String>, allCardio: Boolean): Int {
        if (!allCardio) return ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING
        val name = exerciseNames.firstOrNull().orEmpty().lowercase()
        return when {
            // Whole word, so "Prowler Sprint" is not rowing.
            Regex("\\brow(ing|er)?\\b").containsMatchIn(name) -> ExerciseSessionRecord.EXERCISE_TYPE_ROWING_MACHINE
            "walk" in name -> ExerciseSessionRecord.EXERCISE_TYPE_WALKING
            "treadmill" in name -> ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL
            "run" in name || "jog" in name || "sprint" in name -> ExerciseSessionRecord.EXERCISE_TYPE_RUNNING
            "stationary" in name || "recumbent" in name || "spin" in name -> ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY
            "bik" in name || "cycl" in name -> ExerciseSessionRecord.EXERCISE_TYPE_BIKING
            "elliptical" in name -> ExerciseSessionRecord.EXERCISE_TYPE_ELLIPTICAL
            "stair" in name || "step mill" in name -> ExerciseSessionRecord.EXERCISE_TYPE_STAIR_CLIMBING
            "walk" in name -> ExerciseSessionRecord.EXERCISE_TYPE_WALKING
            "swim" in name -> ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL
            else -> ExerciseSessionRecord.EXERCISE_TYPE_OTHER_WORKOUT
        }
    }

    /** Keeps a nutrient inside what Health Connect accepts; anything unusable counts as 0. */
    fun boundedAmount(value: Double, max: Double): Double =
        if (value.isNaN() || value.isInfinite()) 0.0 else value.coerceIn(0.0, max)

    /**
     * One hydration record per day holding the day's total, replaced whenever the total changes.
     * [version] is when the total was reached: Health Connect keeps the highest version, so a write
     * that arrives late can't replace a newer total.
     */
    suspend fun writeWaterTotal(
        context: Context,
        dateKey: String,
        totalMl: Int,
        version: Long = System.currentTimeMillis(),
    ): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val client = clientOrNull(context) ?: error("Health Connect is not available")
                val granted = client.permissionController.getGrantedPermissions()
                require(HealthPermission.getWritePermission(HydrationRecord::class) in granted) {
                    "Health Connect hydration write permission not granted"
                }
                val clientId = "ironpulse_water_$dateKey"
                if (totalMl <= 0) {
                    client.deleteRecords(HydrationRecord::class, emptyList(), listOf(clientId))
                    return@runCatching
                }
                val zone = ZoneId.systemDefault()
                val day = LocalDate.parse(dateKey)
                val start = day.atStartOfDay(zone).toInstant()
                val dayEnd = day.plusDays(1).atStartOfDay(zone).toInstant().minusSeconds(1)
                val end = minOf(dayEnd, maxOf(Instant.now(), start.plusSeconds(60)))
                client.insertRecords(
                    listOf(
                        HydrationRecord(
                            startTime = start,
                            startZoneOffset = zone.rules.getOffset(start),
                            endTime = end,
                            endZoneOffset = zone.rules.getOffset(end),
                            volume = Volume.milliliters(totalMl.toDouble()),
                            metadata = Metadata.manualEntry(clientId, version),
                        ),
                    ),
                )
            }
        }

    /** Records IronPulse wrote itself must never be imported back as someone else's meal. */
    fun isOwnRecord(originPackage: String, ownPackage: String): Boolean =
        originPackage.equals(ownPackage, ignoreCase = true)

    const val NUTRITION_WINDOW_DAYS = 7

    /** The days (YYYY-MM-DD) a nutrition sync covers, newest first. */
    fun nutritionWindowDates(today: LocalDate = LocalDate.now(), days: Int = NUTRITION_WINDOW_DAYS): Set<String> =
        (0 until days).map { today.minusDays(it.toLong()).toString() }.toCollection(LinkedHashSet())

    /**
     * Reads every Health Connect meal for the last [days] days (default 7, so late MFP logging and
     * edits to earlier days are picked up). With [mfpOnly] only MyFitnessPal's records are read, so
     * apps that mirror MFP (Samsung Health, Fitbit…) can't double count.
     *
     * Returns a FAILURE (never an empty success) when Health Connect is unavailable or nutrition
     * permission is missing — callers mirror deletes, so "couldn't read" must not look like
     * "user deleted everything".
     */
    suspend fun readNutritionWindow(
        context: Context,
        mfpOnly: Boolean,
        today: LocalDate = LocalDate.now(),
        days: Int = NUTRITION_WINDOW_DAYS,
    ): Result<List<NutritionLogEntry>> = withContext(Dispatchers.IO) {
        runCatching {
            val client = clientOrNull(context) ?: error("Health Connect is not available")
            val granted = client.permissionController.getGrantedPermissions()
            if (HealthPermission.getReadPermission(NutritionRecord::class) !in granted) {
                error("Nutrition permission not granted in Health Connect")
            }
            val zone = ZoneId.systemDefault()
            val windowDates = nutritionWindowDates(today, days)
            // Read a day wider on each side; records are bucketed by their own local date below.
            val start = today.minusDays(days.toLong()).atStartOfDay(zone).toInstant()
            val end = today.plusDays(2).atStartOfDay(zone).toInstant()
            val origins = if (mfpOnly) setOf(DataOrigin(MYFITNESSPAL_PACKAGE)) else emptySet()

            val records = mutableListOf<NutritionRecord>()
            var pageToken: String? = null
            do {
                val response = client.readRecords(
                    ReadRecordsRequest(
                        recordType = NutritionRecord::class,
                        timeRangeFilter = TimeRangeFilter.between(start, end),
                        dataOriginFilter = origins,
                        ascendingOrder = true,
                        pageSize = 500,
                        pageToken = pageToken,
                    ),
                )
                records += response.records
                pageToken = response.pageToken
            } while (!pageToken.isNullOrBlank() && records.size < 10_000)

            val ownPackage = context.packageName
            records.filterNot { isOwnRecord(it.metadata.dataOrigin.packageName, ownPackage) }.mapNotNull { rec ->
                val localDate = rec.startTime.atZone(rec.startZoneOffset ?: zone.rules.getOffset(rec.startTime)).toLocalDate()
                toLogEntry(
                    HcMeal(
                        recordId = rec.metadata.id,
                        originPackage = rec.metadata.dataOrigin.packageName,
                        dateKey = localDate.toString(),
                        startEpochMs = rec.startTime.toEpochMilli(),
                        mealType = rec.mealType,
                        name = rec.name,
                        kcal = rec.energy?.inKilocalories,
                        proteinG = rec.protein?.inGrams,
                        carbsG = rec.totalCarbohydrate?.inGrams,
                        fatG = rec.totalFat?.inGrams,
                        fiberG = rec.dietaryFiber?.inGrams,
                        sugarG = rec.sugar?.inGrams,
                        saturatedFatG = rec.saturatedFat?.inGrams,
                        sodiumMg = rec.sodium?.inMilligrams,
                    ),
                )
            }.filter { it.dateKey in windowDates }
        }
    }

    /** Plain-data view of a NutritionRecord so the mapping is unit-testable without Health Connect. */
    data class HcMeal(
        val recordId: String,
        val originPackage: String,
        val dateKey: String,
        val startEpochMs: Long,
        val mealType: Int,
        val name: String?,
        val kcal: Double?,
        val proteinG: Double?,
        val carbsG: Double?,
        val fatG: Double?,
        val fiberG: Double? = null,
        val sugarG: Double? = null,
        val saturatedFatG: Double? = null,
        val sodiumMg: Double? = null,
    )

    fun toLogEntry(meal: HcMeal): NutritionLogEntry? {
        fun clean(v: Double?): Double = v?.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
        fun r1(v: Double): Double = (v * 10.0).roundToInt() / 10.0
        val kcal = clean(meal.kcal).roundToInt()
        val pro = clean(meal.proteinG)
        val carbs = clean(meal.carbsG)
        val fat = clean(meal.fatG)
        if (kcal <= 0 && pro <= 0.0 && carbs <= 0.0 && fat <= 0.0) return null

        val isMfp = meal.originPackage.equals(MYFITNESSPAL_PACKAGE, ignoreCase = true) ||
            meal.originPackage.lowercase().contains("myfitnesspal")
        val mealSlot = when (meal.mealType) {
            MealType.MEAL_TYPE_BREAKFAST -> "breakfast"
            MealType.MEAL_TYPE_LUNCH -> "lunch"
            MealType.MEAL_TYPE_DINNER -> "dinner"
            else -> "snacks"
        }
        val slotLabel = mealSlot.replaceFirstChar { it.uppercase() }
        val rawName = meal.name?.trim().orEmpty()
        return NutritionLogEntry(
            id = NutritionLogEntry.IMPORTED_ID_PREFIX + meal.recordId,
            dateKey = meal.dateKey,
            mealSlot = mealSlot,
            name = rawName.ifBlank { if (isMfp) "MyFitnessPal $slotLabel" else "Health Connect $slotLabel" },
            brand = if (isMfp) "MyFitnessPal" else "Health Connect",
            calories = kcal,
            proteinGrams = r1(pro),
            carbsGrams = r1(carbs),
            fatGrams = r1(fat),
            fiberGrams = r1(clean(meal.fiberG)),
            sugarGrams = r1(clean(meal.sugarG)),
            saturatedFatGrams = r1(clean(meal.saturatedFatG)),
            sodiumMg = clean(meal.sodiumMg).roundToInt().toDouble(),
            source = if (isMfp) "myfitnesspal_hc" else "health_connect",
            loggedAtEpochMs = meal.startEpochMs,
        )
    }
}
