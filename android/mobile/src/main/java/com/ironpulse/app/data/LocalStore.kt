package com.ironpulse.app.data

import android.content.Context
import com.ironpulse.shared.AppSettings
import com.ironpulse.shared.BodyMeasurement
import com.ironpulse.shared.CommunityProgram
import com.ironpulse.shared.CompletedWorkout
import com.ironpulse.shared.CustomDailyReminder
import com.ironpulse.shared.DailyCheckIn
import com.ironpulse.shared.Exercise
import com.ironpulse.shared.FitbitAirSnapshot
import com.ironpulse.shared.NutritionLogEntry
import com.ironpulse.shared.ProgressPhotoEntry
import com.ironpulse.shared.SavedCustomMeal
import com.ironpulse.shared.ScannedFoodProduct
import com.ironpulse.shared.UserRecipe
import com.ironpulse.shared.WorkoutPlan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

class LocalStore(private val context: Context) {
    @PublishedApi
    internal val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        prettyPrint = false
        encodeDefaults = true
    }

    companion object {
        /** Process-wide lock so ViewModel, widgets, receivers and services never race on the same JSON files. */
        @PublishedApi
        internal val ioLock = Any()

        private const val DAILY_REMINDERS_FILE = "daily_reminders.json"
        private const val ACTIVE_WORKOUT_FILE = "active_workout.json"
        private const val BACKUP_FORMAT = "ironpulse-backup"
        const val KG_TO_LB = 2.2046226218

        /** The bar's weight (kept in the current unit) in [toUnit]: standard bars map to standard bars. */
        fun convertBarWeight(bar: Double, toUnit: String): Double {
            val pairs = listOf(20.0 to 45.0, 15.0 to 35.0, 10.0 to 25.0, 7.0 to 15.0)
            return if (toUnit.equals("lb", ignoreCase = true)) {
                pairs.firstOrNull { kotlin.math.abs(it.first - bar) < 0.01 }?.second ?: ((bar * KG_TO_LB) * 2).roundToInt() / 2.0
            } else {
                pairs.firstOrNull { kotlin.math.abs(it.second - bar) < 0.01 }?.first ?: ((bar / KG_TO_LB) * 2).roundToInt() / 2.0
            }
        }
        private val BACKUP_FILES = listOf(
            "settings.json", "active_plan.json", "workout_history.json", "custom_exercises.json",
            "body_measurements.json", "daily_checkins.json", "nutrition_logs.json", "recent_foods.json",
            "custom_barcoded_foods.json", "custom_meals.json", "progress_photos.json",
            "daily_reminders.json", "biometric_history.json",
            "favorite_foods.json", "user_recipes.json",
        )
        private const val BIOMETRIC_HISTORY_FILE = "biometric_history.json"
        private const val FITBIT_LATEST_FILE = "fitbit_air_latest.json"
        private const val MAX_BIOMETRIC_HISTORY_DAYS = 30
        private const val MAX_WATER_ML_PER_DAY = 10_000
        private const val MAX_WATER_DATE_KEYS = 30
        private const val MAX_COMPLETED_DATES = 30

        /** Files whose on-disk copy failed to decode; their `.bak` is protected from being overwritten. */
        @PublishedApi
        internal val quarantined: MutableSet<String> = java.util.Collections.synchronizedSet(mutableSetOf())

        @PublishedApi
        internal val corruptFilesFound: MutableSet<String> = java.util.Collections.synchronizedSet(mutableSetOf())
    }

    private val http = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    @PublishedApi
    internal fun file(name: String) = File(context.filesDir, name)

    private fun atomicWrite(fileName: String, content: String) {
        synchronized(ioLock) {
            runCatching {
                val target = file(fileName)
                target.parentFile?.mkdirs()
                val tmp = file("$fileName.tmp")
                tmp.outputStream().use { fos ->
                    fos.write(content.toByteArray(Charsets.UTF_8))
                    fos.flush()
                    runCatching { fos.fd.sync() }
                }
                // Keep the last known-good copy so a bad write or decode can always be recovered.
                if (target.exists() && target.length() > 0 && !quarantined.contains(fileName)) {
                    runCatching { target.copyTo(file("$fileName.bak"), overwrite = true) }
                }
                quarantined.remove(fileName)
                if (!tmp.renameTo(target)) {
                    tmp.copyTo(target, overwrite = true)
                    tmp.delete()
                }
            }
        }
    }

    /**
     * Decodes [fileName]. Never silently turns a damaged file into "no data":
     * - missing file -> null (first run)
     * - decode failure -> the file is copied to `<name>.corrupt-<epochMs>` (kept forever) and
     *   the rolling `.bak` copy is tried instead. Only if both fail is null returned, and the
     *   damaged original is still preserved on disk for recovery/export.
     */
    internal inline fun <reified T> loadJson(fileName: String): T? = synchronized(ioLock) {
        val f = file(fileName)
        if (!f.exists()) return@synchronized decodeBackup<T>(fileName)
        val raw = runCatching { f.readText() }.getOrNull()
        val decoded = raw?.let { text -> runCatching { json.decodeFromString<T>(text) }.getOrNull() }
        if (decoded != null) return@synchronized decoded
        if (raw.isNullOrBlank() && raw != null) return@synchronized decodeBackup<T>(fileName)
        quarantine(fileName)
        decodeBackup<T>(fileName)
    }

    @PublishedApi
    internal inline fun <reified T> decodeBackup(fileName: String): T? {
        val bak = file("$fileName.bak")
        if (!bak.exists()) return null
        return runCatching { json.decodeFromString<T>(bak.readText()) }.getOrNull()
    }

    @PublishedApi
    internal fun quarantine(fileName: String) {
        runCatching {
            val src = file(fileName)
            val dest = file("$fileName.corrupt-${System.currentTimeMillis()}")
            src.copyTo(dest, overwrite = false)
            // The .bak must not be replaced by the corrupt file on the next save.
            quarantined.add(fileName)
            corruptFilesFound.add(dest.name)
        }
    }

    /** Names of damaged data files preserved this process (surfaced in Settings). */
    fun corruptFiles(): List<String> = synchronized(ioLock) {
        context.filesDir.listFiles { f -> f.name.contains(".corrupt-") }?.map { it.name }?.sorted().orEmpty()
    }

    private inline fun <reified T> atomicSave(fileName: String, value: T) {
        runCatching { json.encodeToString(value) }
            .onSuccess { encoded -> atomicWrite(fileName, encoded) }
    }

    private fun readTextSafe(fileName: String): String? = synchronized(ioLock) {
        val f = file(fileName)
        if (!f.exists()) return null
        runCatching { f.readText() }.getOrNull()
    }

    fun loadSettings(): AppSettings {
        return (loadJson<AppSettings>("settings.json") ?: AppSettings())
    }

    fun saveSettings(settings: AppSettings) {
        atomicSave("settings.json", settings)
    }

    /**
     * Whether the saved settings file names [key]. Null when there is no readable settings file
     * (a fresh install). Lets an upgrade tell "the user chose this" from "an older version never
     * wrote this setting, so it is showing the new default".
     */
    fun savedSettingsHaveKey(key: String): Boolean? = synchronized(ioLock) {
        val raw = sequenceOf("settings.json", "settings.json.bak")
            .map { file(it) }
            .filter { it.exists() }
            .mapNotNull { f -> runCatching { json.parseToJsonElement(f.readText()) }.getOrNull() }
            .firstOrNull() as? kotlinx.serialization.json.JsonObject
        raw?.containsKey(key)
    }

    fun loadActivePlan(): WorkoutPlan? {
        return loadJson<WorkoutPlan>("active_plan.json")
    }

    fun saveActivePlan(plan: WorkoutPlan) {
        atomicSave("active_plan.json", plan)
    }

    /**
     * Full user-data backup as one JSON document. Secrets (auth tokens, API keys, passwords)
     * are stripped from settings so the file is safe to keep in Drive/email.
     */
    fun exportAllData(): String = synchronized(ioLock) {
        val files = buildMap<String, JsonElement> {
            for (name in BACKUP_FILES) {
                val raw = readTextSafe(name) ?: continue
                val element = runCatching { json.parseToJsonElement(raw) }.getOrNull() ?: continue
                put(name, if (name == "settings.json") stripSecrets(element) else element)
            }
        }
        val doc = JsonObject(
            mapOf(
                "format" to JsonPrimitive(BACKUP_FORMAT),
                "version" to JsonPrimitive(1),
                "exportedAt" to JsonPrimitive(Instant.now().toString()),
                "files" to JsonObject(files),
            ),
        )
        json.encodeToString(JsonElement.serializer(), doc)
    }

    /**
     * Restores a backup made by [exportAllData]. Every file is validated before anything is
     * written; current files are kept as `.bak`. Secrets already on this device are preserved.
     * Returns the number of files restored, or throws with a readable message.
     */
    fun importAllData(backupJson: String): Int = synchronized(ioLock) {
        val root = runCatching { json.parseToJsonElement(backupJson).jsonObject }
            .getOrElse { throw IllegalArgumentException("Not a valid IronPulse backup file") }
        require((root["format"] as? JsonPrimitive)?.contentOrNull == BACKUP_FORMAT) { "Not an IronPulse backup file" }
        val files = (root["files"] as? JsonObject) ?: throw IllegalArgumentException("Backup contains no data")
        val toWrite = linkedMapOf<String, String>()
        for ((name, element) in files) {
            if (name !in BACKUP_FILES) continue
            val text = if (name == "settings.json") {
                val currentSettings = loadSettings()
                val restored = json.decodeFromString<AppSettings>(element.toString())
                json.encodeToString(
                    restored.copy(
                        authToken = currentSettings.authToken,
                        fitbitMcpToken = currentSettings.fitbitMcpToken,
                        usdaApiKey = currentSettings.usdaApiKey,
                        fatSecretClientId = currentSettings.fatSecretClientId,
                        fatSecretClientSecret = currentSettings.fatSecretClientSecret,
                        nutritionixAppId = currentSettings.nutritionixAppId,
                        nutritionixAppKey = currentSettings.nutritionixAppKey,
                        edamamAppId = currentSettings.edamamAppId,
                        edamamAppKey = currentSettings.edamamAppKey,
                        upcItemDbApiKey = currentSettings.upcItemDbApiKey,
                    ),
                )
            } else element.toString()
            toWrite[name] = text
        }
        require(toWrite.isNotEmpty()) { "Backup contains no IronPulse data" }
        // Validate the important typed files decode before touching disk.
        toWrite["workout_history.json"]?.let { json.decodeFromString<List<CompletedWorkout>>(it) }
        toWrite["nutrition_logs.json"]?.let { json.decodeFromString<List<NutritionLogEntry>>(it) }
        toWrite["body_measurements.json"]?.let { json.decodeFromString<List<BodyMeasurement>>(it) }
        toWrite["active_plan.json"]?.let { json.decodeFromString<WorkoutPlan>(it) }
        toWrite.forEach { (name, text) -> atomicWrite(name, text) }
        toWrite.size
    }

    private fun stripSecrets(element: JsonElement): JsonElement {
        val obj = element as? JsonObject ?: return element
        return JsonObject(
            obj.filterKeys { key ->
                val k = key.lowercase()
                !(k.contains("token") || k.contains("secret") || k.contains("apikey") ||
                    k.contains("appkey") || k.contains("password") || k.endsWith("appid") || k.endsWith("clientid"))
            },
        )
    }

    /**
     * Switches kg <-> lb by converting every stored weight, instead of just relabelling numbers
     * (which turned 100 kg into "100 lb" and fed lb increments into kg history). Body/lifting
     * weights are kept to 0.01 precision so switching back and forth doesn't drift.
     */
    fun convertWeightUnit(toUnit: String): AppSettings = synchronized(ioLock) {
        val settings = loadSettings()
        val from = settings.weightUnit.lowercase()
        val to = toUnit.lowercase()
        if (from == to || to !in setOf("kg", "lb")) return@synchronized settings
        val f = if (to == "lb") KG_TO_LB else 1.0 / KG_TO_LB
        fun c(v: Double): Double = (v * f * 100.0).roundToInt() / 100.0
        fun c(v: Double?): Double? = v?.let { c(it) }

        saveHistory(
            loadHistory().map { wk ->
                wk.copy(
                    totalVolume = c(wk.totalVolume),
                    exercises = wk.exercises.map { ex ->
                        ex.copy(sets = ex.sets.map { st -> st.copy(weight = c(st.weight), previousWeight = c(st.previousWeight)) })
                    },
                )
            },
        )
        saveMeasurements(loadMeasurements().map { it.copy(bodyWeight = c(it.bodyWeight)) })
        saveCheckIns(loadCheckIns().map { it.copy(bodyWeight = c(it.bodyWeight)) })
        saveProgressPhotos(loadProgressPhotos().map { it.copy(bodyWeight = c(it.bodyWeight)) })
        val updated = settings.copy(
            weightUnit = to,
            startingBodyWeight = c(settings.startingBodyWeight),
            goalBodyWeight = c(settings.goalBodyWeight),
            // Plate sizes differ between kg and lb sets; start again from the full standard set.
            platesOwned = emptyList(),
            barWeightKg = convertBarWeight(settings.barWeightKg, to),
        )
        saveSettings(updated)
        updated
    }

    fun loadActiveWorkout(): com.ironpulse.app.ActiveWorkoutState? =
        loadJson<com.ironpulse.app.ActiveWorkoutState>(ACTIVE_WORKOUT_FILE)

    fun saveActiveWorkout(state: com.ironpulse.app.ActiveWorkoutState) {
        atomicSave(ACTIVE_WORKOUT_FILE, state)
    }

    fun clearActiveWorkout() {
        synchronized(ioLock) {
            runCatching { file(ACTIVE_WORKOUT_FILE).delete() }
            runCatching { file("$ACTIVE_WORKOUT_FILE.bak").delete() }
        }
    }

    fun loadHistory(): List<CompletedWorkout> {
        return (loadJson<List<CompletedWorkout>>("workout_history.json") ?: emptyList())
    }

    fun saveHistory(history: List<CompletedWorkout>) {
        atomicSave("workout_history.json", history)
    }

    fun loadCustomExercises(): List<Exercise> {
        return (loadJson<List<Exercise>>("custom_exercises.json") ?: emptyList())
    }

    fun saveCustomExercises(exercises: List<Exercise>) {
        atomicSave("custom_exercises.json", exercises)
    }

    fun loadMeasurements(): List<BodyMeasurement> {
        return (loadJson<List<BodyMeasurement>>("body_measurements.json") ?: emptyList())
    }

    fun saveMeasurements(measurements: List<BodyMeasurement>) {
        atomicSave("body_measurements.json", measurements)
    }

    fun loadCheckIns(): List<DailyCheckIn> {
        return (loadJson<List<DailyCheckIn>>("daily_checkins.json") ?: emptyList())
    }

    fun saveCheckIns(checkIns: List<DailyCheckIn>) {
        atomicSave("daily_checkins.json", checkIns)
    }

    fun loadNutritionLogs(): List<NutritionLogEntry> {
        return (loadJson<List<NutritionLogEntry>>("nutrition_logs.json") ?: emptyList())
    }

    fun saveNutritionLogs(entries: List<NutritionLogEntry>) {
        atomicSave("nutrition_logs.json", entries)
    }

    /**
     * Atomic read-modify-write of the food log. Always applies [transform] to what is on disk
     * (not a possibly stale in-memory copy) under the process-wide IO lock, so the UI, the
     * Health Connect/MyFitnessPal import worker and the recipe bridge can't overwrite each other.
     * There is deliberately no size cap: food history feeds adaptive targets and trends.
     */
    fun updateNutritionLogs(transform: (List<NutritionLogEntry>) -> List<NutritionLogEntry>): List<NutritionLogEntry> =
        synchronized(ioLock) {
            val next = transform(loadNutritionLogs())
            saveNutritionLogs(next)
            next
        }

    fun loadRecentFoods(): List<ScannedFoodProduct> {
        return (loadJson<List<ScannedFoodProduct>>("recent_foods.json") ?: emptyList())
    }

    fun saveRecentFoods(items: List<ScannedFoodProduct>) {
        atomicSave("recent_foods.json", items)
    }

    fun loadFavoriteFoods(): List<ScannedFoodProduct> {
        return (loadJson<List<ScannedFoodProduct>>("favorite_foods.json") ?: emptyList())
    }

    fun saveFavoriteFoods(items: List<ScannedFoodProduct>) {
        atomicSave("favorite_foods.json", items)
    }

    fun loadUserRecipes(): List<UserRecipe> {
        return (loadJson<List<UserRecipe>>("user_recipes.json") ?: emptyList())
    }

    fun saveUserRecipes(recipes: List<UserRecipe>) {
        atomicSave("user_recipes.json", recipes)
    }

    fun loadCustomBarcodedFoods(): List<ScannedFoodProduct> {
        return (loadJson<List<ScannedFoodProduct>>("custom_barcoded_foods.json") ?: emptyList())
    }

    fun saveCustomBarcodedFoods(items: List<ScannedFoodProduct>) {
        atomicSave("custom_barcoded_foods.json", items)
    }

    fun loadBarcodeCache(): List<ScannedFoodProduct> {
        return (loadJson<List<ScannedFoodProduct>>("barcode_cache.json") ?: emptyList())
    }

    fun saveBarcodeCache(items: List<ScannedFoodProduct>) {
        atomicSave("barcode_cache.json", items)
    }

    fun loadCustomMeals(): List<SavedCustomMeal> {
        return (loadJson<List<SavedCustomMeal>>("custom_meals.json") ?: emptyList())
    }

    fun saveCustomMeals(meals: List<SavedCustomMeal>) {
        atomicSave("custom_meals.json", meals)
    }

    fun loadProgressPhotos(): List<ProgressPhotoEntry> {
        return (loadJson<List<ProgressPhotoEntry>>("progress_photos.json") ?: emptyList())
    }

    fun saveProgressPhotos(photos: List<ProgressPhotoEntry>) {
        atomicSave("progress_photos.json", photos)
    }

    fun copyPhotoToInternal(uri: android.net.Uri): String? = runCatching {
        val dir = File(context.filesDir, "progress_photos").apply { mkdirs() }
        val target = File(dir, "photo_${System.currentTimeMillis()}.jpg")
        context.contentResolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        } ?: return null
        target.absolutePath
    }.getOrNull()

    fun best1RmByExercise(history: List<CompletedWorkout>): Map<String, Double> =
        ProgressiveOverloadEngine.bestE1RmByExercise(history)

    fun exportHistoryCsv(history: List<CompletedWorkout>, weightUnit: String): String {
        val sb = StringBuilder()
        sb.appendLine("Date,Workout,DurationSec,Exercise,SetNumber,SetType,Weight($weightUnit),Reps,RPE,IsPR,CardioSeconds,DistanceMeters")
        for (wk in history) {
            val date = Instant.ofEpochMilli(wk.startedAtEpochMs).toString()
            for (ex in wk.exercises) {
                for (st in ex.sets.filter { it.completed }) {
                    val safeWk = wk.name.replace(",", " ")
                    val safeEx = ex.exerciseName.replace(",", " ")
                    sb.appendLine("$date,$safeWk,${wk.durationSeconds},$safeEx,${st.setNumber},${st.setType.name},${st.weight},${st.reps},${st.rpe ?: ""},${st.isPr},${st.durationSeconds},${st.distanceMeters}")
                }
            }
        }
        return sb.toString()
    }

    suspend fun loginOrRegister(
        serverUrl: String,
        email: String,
        password: String,
        username: String,
        isRegister: Boolean,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val endpoint = if (isRegister) "/api/v1/auth/register" else "/api/v1/auth/login"
            val payload = if (isRegister) {
                """{"email":${json.encodeToString(email)},"username":${json.encodeToString(username)},"password":${json.encodeToString(password)}}"""
            } else {
                """{"email":${json.encodeToString(email)},"password":${json.encodeToString(password)}}"""
            }
            val req = Request.Builder()
                .url("${serverUrl.trimEnd('/')}$endpoint")
                .post(payload.toRequestBody("application/json".toMediaType()))
                .build()
            http.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("Server error ${resp.code}: $body")
                val obj = json.parseToJsonElement(body).jsonObject
                obj["access_token"].str() ?: error("Missing access_token")
            }
        }
    }

    suspend fun fetchRemotePrograms(serverUrl: String): Result<List<CommunityProgram>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url("${serverUrl.trimEnd('/')}/api/v1/programs")
                    .get()
                    .build()
                http.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    json.decodeFromString<List<CommunityProgram>>(body)
                }
            }
        }

    suspend fun syncAllToServer(
        settings: AppSettings,
        history: List<CompletedWorkout>,
        measurements: List<BodyMeasurement>,
    ): Result<Pair<Int, Int>> = withContext(Dispatchers.IO) {
        runCatching {
            if (settings.authToken.isBlank()) error("Sign in to your server first")
            var pushedWorkouts = 0
            for (wk in history.take(30)) {
                val setsJson = wk.exercises.flatMap { ex ->
                    ex.sets.map { st ->
                        """{"id":"${st.id}","exercise_id":"${ex.exerciseId}","exercise_name":${json.encodeToString(ex.exerciseName)},"set_number":${st.setNumber},"set_type":"${st.setType.name.lowercase()}","weight":${st.weight},"reps":${st.reps},"rpe":${st.rpe ?: "null"},"rest_seconds":${st.restSeconds},"is_pr":${st.isPr},"completed":${st.completed}}"""
                    }
                }.joinToString(",")

                val bodyJson = """{
                    "id":"${wk.id}",
                    "routine_id":${wk.routineId?.let { json.encodeToString(it) } ?: "null"},
                    "name":${json.encodeToString(wk.name)},
                    "started_at":"${Instant.ofEpochMilli(wk.startedAtEpochMs)}",
                    "finished_at":"${Instant.ofEpochMilli(wk.finishedAtEpochMs)}",
                    "duration_seconds":${wk.durationSeconds},
                    "avg_heart_rate":${wk.avgHeartRate ?: "null"},
                    "notes":${json.encodeToString(wk.notes)},
                    "sets":[$setsJson]
                }""".trimIndent()

                val req = Request.Builder()
                    .url("${settings.serverUrl.trimEnd('/')}/api/v1/workouts")
                    .header("Authorization", "Bearer ${settings.authToken}")
                    .post(bodyJson.toRequestBody("application/json".toMediaType()))
                    .build()
                http.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) pushedWorkouts++
                }
            }

            var pushedMeasurements = 0
            for (m in measurements.take(30)) {
                val mJson = """{
                    "id":"${m.id}",
                    "measured_at":"${Instant.ofEpochMilli(m.dateEpochMs)}",
                    "body_weight":${m.bodyWeight ?: "null"},
                    "body_fat_pct":${m.bodyFatPct ?: "null"},
                    "chest_cm":${m.chestCm ?: "null"},
                    "waist_cm":${m.waistCm ?: "null"},
                    "arms_cm":${m.armsCm ?: "null"},
                    "thighs_cm":${m.thighsCm ?: "null"},
                    "notes":${json.encodeToString(m.notes)}
                }""".trimIndent()
                val req = Request.Builder()
                    .url("${settings.serverUrl.trimEnd('/')}/api/v1/measurements")
                    .header("Authorization", "Bearer ${settings.authToken}")
                    .post(mJson.toRequestBody("application/json".toMediaType()))
                    .build()
                http.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) pushedMeasurements++
                }
            }
            pushedWorkouts to pushedMeasurements
        }
    }

    /**
     * Sends the phone's food for the last 30 days to the server (deletions included) and returns
     * the foods logged on the website in that window. See [FoodServerSync].
     */
    suspend fun syncFoodWithServer(
        settings: AppSettings,
        logs: List<NutritionLogEntry>,
        today: LocalDate = LocalDate.now(),
    ): Result<List<NutritionLogEntry>> = withContext(Dispatchers.IO) {
        runCatching {
            if (settings.authToken.isBlank()) error("Sign in to your server first")
            val base = settings.serverUrl.trimEnd('/')
            val up = Request.Builder()
                .url("$base/api/v1/nutrition/logs/sync")
                .header("Authorization", "Bearer ${settings.authToken}")
                .post(FoodServerSync.uploadBody(logs, today).toString().toRequestBody("application/json".toMediaType()))
                .build()
            http.newCall(up).execute().use { resp ->
                if (!resp.isSuccessful) error("Food upload failed (HTTP ${resp.code})")
            }
            val down = Request.Builder()
                .url("$base/api/v1/nutrition/logs?days=${FoodServerSync.DAYS + 1}")
                .header("Authorization", "Bearer ${settings.authToken}")
                .get()
                .build()
            http.newCall(down).execute().use { resp ->
                if (!resp.isSuccessful) error("Food download failed (HTTP ${resp.code})")
                val body = resp.body?.string().orEmpty()
                FoodServerSync.websiteEntries(json.parseToJsonElement(body), today)
            }
        }
    }

    // ==================== ATOMIC READ-MODIFY-WRITE HELPERS (widgets, services, ViewModel) ====================

    /** Reads settings, applies [transform] and writes them back while holding the process-wide lock. */
    fun updateSettingsAtomic(transform: (AppSettings) -> AppSettings): AppSettings =
        synchronized(ioLock) {
            val updated = transform(loadSettings())
            saveSettings(updated)
            updated
        }

    /**
     * Adds [deltaMl] (may be negative) to [dateKey]'s water total, clamped to 0..10000 ml,
     * pruning to the newest 30 date keys. Returns the updated settings and the day's new ml.
     */
    fun addWaterMlAtomic(
        deltaMl: Int,
        dateKey: String = LocalDate.now().toString(),
    ): Pair<AppSettings, Int> = synchronized(ioLock) {
        val current = loadSettings()
        val newMl = ((current.dailyWaterMlByDate[dateKey] ?: 0) + deltaMl)
            .coerceIn(0, MAX_WATER_ML_PER_DAY)
        val merged = current.dailyWaterMlByDate + (dateKey to newMl)
        val pruned = merged.entries
            .sortedByDescending { it.key }
            .take(MAX_WATER_DATE_KEYS)
            .associate { it.key to it.value }
        val updated = current.copy(dailyWaterMlByDate = pruned)
        saveSettings(updated)
        updated to newMl
    }

    // ==================== CUSTOM DAILY REMINDERS / HABITS ====================

    private fun starterReminders(): List<CustomDailyReminder> = listOf(
        CustomDailyReminder(id = "preset_water", title = "Water Goal", emoji = "💧", sortOrder = 0, presetKey = "water"),
        CustomDailyReminder(id = "preset_creatine", title = "Creatine 5g", emoji = "⚡", sortOrder = 1, presetKey = "creatine"),
        CustomDailyReminder(id = "preset_protein_shake", title = "Protein Shake", emoji = "🥤", sortOrder = 2, presetKey = "protein_shake"),
        CustomDailyReminder(id = "preset_post_workout_meal", title = "Post-Workout Meal", emoji = "🍗", sortOrder = 3, presetKey = "post_workout_meal"),
        CustomDailyReminder(id = "preset_steps", title = "10,000 Steps", emoji = "👟", sortOrder = 4, presetKey = "steps"),
    )

    private fun decodeReminders(raw: String): List<CustomDailyReminder> =
        runCatching { json.decodeFromString<List<CustomDailyReminder>>(raw) }
            .getOrDefault(emptyList())

    /**
     * Loads habits from `daily_reminders.json`. The 5 starter habits are seeded ONLY when the
     * file does not exist yet, so deliberately deleting every habit never re-seeds them.
     */
    fun loadDailyReminders(): List<CustomDailyReminder> = synchronized(ioLock) {
        val f = file(DAILY_REMINDERS_FILE)
        if (!f.exists()) {
            val seeded = starterReminders()
            atomicSave(DAILY_REMINDERS_FILE, seeded)
            return@synchronized seeded
        }
        val raw = readTextSafe(DAILY_REMINDERS_FILE) ?: return@synchronized emptyList()
        decodeReminders(raw)
    }

    fun saveDailyReminders(reminders: List<CustomDailyReminder>) {
        atomicSave(DAILY_REMINDERS_FILE, reminders)
    }

    private fun trimCompletedDates(dates: List<String>): List<String> =
        dates.distinct().sortedDescending().take(MAX_COMPLETED_DATES).sorted()

    /** Toggles [reminderId]'s completion for [dateKey] and persists. Returns the updated list. */
    fun toggleReminderCompletionAtomic(
        reminderId: String,
        dateKey: String = LocalDate.now().toString(),
    ): List<CustomDailyReminder> = synchronized(ioLock) {
        val current = loadDailyReminders()
        val updated = current.map { r ->
            if (r.id != reminderId) r else {
                val dates = if (r.isCompletedOn(dateKey)) r.completedDates - dateKey else r.completedDates + dateKey
                r.copy(completedDates = trimCompletedDates(dates))
            }
        }
        if (updated != current) saveDailyReminders(updated)
        updated
    }

    /** Marks [reminderId] done for [dateKey] (idempotent, never un-completes). */
    fun markReminderDoneAtomic(
        reminderId: String,
        dateKey: String = LocalDate.now().toString(),
    ): List<CustomDailyReminder> = synchronized(ioLock) {
        val current = loadDailyReminders()
        val updated = current.map { r ->
            if (r.id != reminderId || r.isCompletedOn(dateKey)) r
            else r.copy(completedDates = trimCompletedDates(r.completedDates + dateKey))
        }
        if (updated != current) saveDailyReminders(updated)
        updated
    }

    // ==================== BIOMETRICS (latest snapshot + 30-day history) ====================

    fun loadFitbitSnapshot(): FitbitAirSnapshot? {
        return loadJson<FitbitAirSnapshot>(FITBIT_LATEST_FILE)
    }

    fun saveFitbitSnapshot(snapshot: FitbitAirSnapshot) {
        atomicSave(FITBIT_LATEST_FILE, snapshot)
    }

    /** Daily biometric snapshots, newest first. */
    fun loadBiometricHistory(): List<FitbitAirSnapshot> {
        return (loadJson<List<FitbitAirSnapshot>>(BIOMETRIC_HISTORY_FILE) ?: emptyList())
            .sortedByDescending { it.dateStr }
    }

    /** Persists at most the newest 30 days (one entry per [FitbitAirSnapshot.dateStr]). */
    fun saveBiometricHistory(history: List<FitbitAirSnapshot>) {
        val capped = history
            .sortedByDescending { it.dateStr }
            .distinctBy { it.dateStr }
            .take(MAX_BIOMETRIC_HISTORY_DAYS)
        atomicSave(BIOMETRIC_HISTORY_FILE, capped)
    }

    /**
     * Merges [snapshot] with the stored snapshot for the same date via [BiometricsMergeEngine],
     * then writes both `fitbit_air_latest.json` and the upserted 30-day `biometric_history.json`.
     * Returns the merged snapshot and the full newest-first history.
     */
    fun saveBiometricSnapshotAtomic(
        snapshot: FitbitAirSnapshot,
    ): Pair<FitbitAirSnapshot, List<FitbitAirSnapshot>> = synchronized(ioLock) {
        val normalized = if (snapshot.dateStr.isBlank()) {
            snapshot.copy(dateStr = LocalDate.now().toString())
        } else snapshot

        val history = loadBiometricHistory()
        val latest = loadFitbitSnapshot()
        val existing = history.firstOrNull { it.dateStr == normalized.dateStr }
            ?: latest?.takeIf { it.dateStr == normalized.dateStr }

        val merged = BiometricsMergeEngine.merge(existing, normalized)
        val newHistory = (history.filterNot { it.dateStr == merged.dateStr } + merged)
            .sortedByDescending { it.dateStr }
            .take(MAX_BIOMETRIC_HISTORY_DAYS)

        // Never let a back-filled older day replace a newer "latest" snapshot.
        if (latest == null || latest.dateStr <= merged.dateStr) saveFitbitSnapshot(merged)
        saveBiometricHistory(newHistory)
        merged to newHistory
    }

    // ==================== FITBIT AIR MCP ====================

    private fun JsonElement?.str(): String? =
        (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull

    private fun JsonElement?.intVal(): Int? =
        (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.let { p ->
            p.intOrNull ?: p.doubleOrNull?.takeIf { it.isFinite() }?.roundToInt()
        }

    private fun JsonElement?.dblVal(): Double? =
        (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.doubleOrNull?.takeIf { it.isFinite() }

    private fun JsonObject.pick(vararg keys: String): JsonElement? {
        for (k in keys) {
            val v = this[k]
            if (v != null && v !is JsonNull) return v
        }
        return null
    }

    /** Descends into common wrapper keys (`data`, `summary`, ...) until a steps/sleep payload is found. */
    private fun unwrapMcpPayload(obj: JsonObject): JsonObject {
        var current = obj
        repeat(3) {
            val hasMetrics = current.pick("steps", "step_count", "sleep_hours", "resting_heart_rate", "calories_burned") != null
            if (hasMetrics) return current
            val nested = listOf("data", "summary", "daily_summary", "result", "structuredContent")
                .firstNotNullOfOrNull { key -> current[key] as? JsonObject }
                ?: return current
            current = nested
        }
        return current
    }

    private fun snapshotFromMcpJson(rawObj: JsonObject, defaultDevice: String): FitbitAirSnapshot {
        val obj = unwrapMcpPayload(rawObj)
        val now = System.currentTimeMillis()
        return FitbitAirSnapshot(
            dateStr = obj.pick("date_str", "date", "dateStr").str() ?: LocalDate.now().toString(),
            deviceName = obj.pick("device_name", "deviceName", "device").str() ?: defaultDevice,
            steps = obj.pick("steps", "step_count").intVal(),
            activeZoneMinutes = obj.pick("active_zone_minutes", "activeZoneMinutes").intVal(),
            caloriesBurned = obj.pick("calories_burned", "caloriesBurned", "calories").intVal(),
            restingHeartRate = obj.pick("resting_heart_rate", "restingHeartRate", "resting_hr").intVal(),
            hrvMs = obj.pick("hrv_ms", "hrvMs", "hrv").dblVal(),
            sleepHours = obj.pick("sleep_hours", "sleepHours").dblVal(),
            sleepScore = obj.pick("sleep_score", "sleepScore").intVal(),
            spo2Pct = obj.pick("spo2_pct", "spo2Pct", "spo2").dblVal(),
            weightKg = obj.pick("weight_kg", "weightKg", "weight").dblVal(),
            readinessScore = obj.pick("readiness_score", "readinessScore").intVal(),
            sourceLabel = obj.pick("source_label", "sourceLabel").str() ?: "Fitbit Air (MCP)",
            syncedAtEpochMs = now,
            mcpSyncedAtEpochMs = now,
        )
    }

    /**
     * Tests connection to your Fitbit Air MCP server.
     * Uses your IronPulse backend (/api/v1/integrations/fitbit-mcp/test) when signed in,
     * or connects directly via Streamable HTTP MCP JSON-RPC 2.0 when offline from backend.
     */
    suspend fun testFitbitMcpConnection(settings: AppSettings): Result<Pair<String, String>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val mcpUrl = settings.fitbitMcpUrl.trim()
                if (mcpUrl.isBlank()) error("Enter your Fitbit Air MCP server URL first")

                if (settings.authToken.isNotBlank()) {
                    val cfgJson = """{"mcp_server_url":${json.encodeToString(mcpUrl)},"mcp_auth_token":${json.encodeToString(settings.fitbitMcpToken)},"enabled":true}"""
                    val saveReq = Request.Builder()
                        .url("${settings.serverUrl.trimEnd('/')}/api/v1/integrations/fitbit-mcp")
                        .header("Authorization", "Bearer ${settings.authToken}")
                        .put(cfgJson.toRequestBody("application/json".toMediaType()))
                        .build()
                    http.newCall(saveReq).execute().close()

                    val testReq = Request.Builder()
                        .url("${settings.serverUrl.trimEnd('/')}/api/v1/integrations/fitbit-mcp/test")
                        .header("Authorization", "Bearer ${settings.authToken}")
                        .post(cfgJson.toRequestBody("application/json".toMediaType()))
                        .build()
                    http.newCall(testReq).execute().use { resp ->
                        val body = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) error("Backend HTTP ${resp.code}: $body")
                        val obj = json.parseToJsonElement(body).jsonObject
                        val ok = (obj["connected"] as? JsonPrimitive)?.booleanOrNull == true
                        if (!ok) error(obj["error"].str() ?: "Could not reach MCP server")
                        val device = obj["paired_device"].str() ?: "Fitbit Air"
                        val count = obj["tools_count"].intVal() ?: 0
                        val serverName = obj["server_name"].str() ?: "MCP"
                        return@runCatching device to "Connected to $serverName ($count tools) • Device: $device"
                    }
                } else {
                    // Direct Streamable HTTP MCP JSON-RPC 2.0 handshake from Android
                    mcpInitialize(settings)
                    return@runCatching "Fitbit Air" to "Connected directly to MCP endpoint!"
                }
            }
        }

    private fun mcpRequestBuilder(settings: AppSettings, sessionId: String?): Request.Builder =
        Request.Builder()
            .url(settings.fitbitMcpUrl.trim())
            .header("Accept", "application/json, text/event-stream")
            .apply {
                if (settings.fitbitMcpToken.isNotBlank()) {
                    header("Authorization", "Bearer ${settings.fitbitMcpToken}")
                }
                if (!sessionId.isNullOrBlank()) header("Mcp-Session-Id", sessionId)
            }

    /** Performs the MCP `initialize` handshake. Returns the optional `Mcp-Session-Id`. */
    private fun mcpInitialize(settings: AppSettings): String? {
        val initBody = """{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-03-26","capabilities":{},"clientInfo":{"name":"IronPulse-Android","version":"2.1.0"}}}"""
        val req = mcpRequestBuilder(settings, null)
            .post(initBody.toRequestBody("application/json".toMediaType()))
            .build()
        val sessionId = http.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error("Direct MCP HTTP ${resp.code}: $body")
            resp.header("Mcp-Session-Id") ?: resp.header("mcp-session-id")
        }
        // Spec-required follow-up notification; best effort (stateless servers may 202/404/ignore it).
        runCatching {
            val note = """{"jsonrpc":"2.0","method":"notifications/initialized"}"""
            val noteReq = mcpRequestBuilder(settings, sessionId)
                .post(note.toRequestBody("application/json".toMediaType()))
                .build()
            http.newCall(noteReq).execute().close()
        }
        return sessionId
    }

    /** Extracts the JSON-RPC response object from a plain JSON body or an SSE `data:` stream. */
    private fun parseMcpResponseBody(body: String): JsonObject? {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith("{")) {
            return runCatching { json.parseToJsonElement(trimmed) as? JsonObject }.getOrNull()
        }
        val candidates = trimmed.lineSequence()
            .map { it.trim() }
            .filter { it.startsWith("data:") }
            .map { it.removePrefix("data:").trim() }
            .filter { it.startsWith("{") }
            .mapNotNull { runCatching { json.parseToJsonElement(it) as? JsonObject }.getOrNull() }
            .toList()
        return candidates.lastOrNull { it["result"] != null || it["error"] != null } ?: candidates.lastOrNull()
    }

    /** Pulls the daily-summary payload out of a `tools/call` JSON-RPC response. */
    private fun extractToolPayload(rpc: JsonObject): JsonObject {
        (rpc["error"] as? JsonObject)?.let { err ->
            error("MCP error: ${err["message"].str() ?: err.toString()}")
        }
        val result = rpc["result"] as? JsonObject ?: rpc
        (result["isError"] as? JsonPrimitive)?.booleanOrNull?.let { if (it) error("MCP tool returned an error") }
        (result["structuredContent"] as? JsonObject)?.let { return it }
        val content = result["content"] as? JsonArray
        if (content != null) {
            for (item in content) {
                val text = (item as? JsonObject)?.get("text").str() ?: continue
                val parsed = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull()
                if (parsed != null) return parsed
            }
        }
        return result
    }

    private fun fetchViaDirectMcp(settings: AppSettings): FitbitAirSnapshot {
        val sessionId = mcpInitialize(settings)
        val callBody = """{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"google_health_daily_summary","arguments":{"date":"${LocalDate.now()}"}}}"""
        val req = mcpRequestBuilder(settings, sessionId)
            .post(callBody.toRequestBody("application/json".toMediaType()))
            .build()
        return http.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error("Direct MCP HTTP ${resp.code}: $body")
            val rpc = parseMcpResponseBody(body) ?: error("Empty or unparseable MCP response")
            snapshotFromMcpJson(extractToolPayload(rpc), settings.fitbitPairedDevice.ifBlank { "Fitbit Air" })
        }
    }

    private fun fetchViaBackend(settings: AppSettings): FitbitAirSnapshot {
        // Ensure backend has latest MCP URL saved (best effort)
        if (settings.fitbitMcpUrl.isNotBlank()) {
            runCatching {
                val cfgJson = """{"mcp_server_url":${json.encodeToString(settings.fitbitMcpUrl.trim())},"mcp_auth_token":${json.encodeToString(settings.fitbitMcpToken)},"enabled":true}"""
                val saveReq = Request.Builder()
                    .url("${settings.serverUrl.trimEnd('/')}/api/v1/integrations/fitbit-mcp")
                    .header("Authorization", "Bearer ${settings.authToken}")
                    .put(cfgJson.toRequestBody("application/json".toMediaType()))
                    .build()
                http.newCall(saveReq).execute().close()
            }
        }
        val syncReq = Request.Builder()
            .url("${settings.serverUrl.trimEnd('/')}/api/v1/integrations/fitbit-mcp/sync")
            .header("Authorization", "Bearer ${settings.authToken}")
            .post("{}".toRequestBody("application/json".toMediaType()))
            .build()
        return http.newCall(syncReq).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error("Sync error ${resp.code}: $body")
            val obj = json.parseToJsonElement(body) as? JsonObject ?: error("Unexpected backend sync response")
            snapshotFromMcpJson(obj, "Fitbit Air")
        }
    }

    /**
     * Fetches today's Fitbit Air data WITHOUT persisting it. Prefers the IronPulse backend when
     * signed in and falls back to a direct MCP JSON-RPC call when the backend fails.
     */
    suspend fun fetchFitbitAirSnapshot(settings: AppSettings): Result<FitbitAirSnapshot> =
        withContext(Dispatchers.IO) {
            runCatching {
                val hasBackend = settings.authToken.isNotBlank() && settings.serverUrl.isNotBlank()
                val hasDirect = settings.fitbitMcpUrl.isNotBlank()
                if (!hasBackend && !hasDirect) {
                    error("Set your Fitbit Air MCP URL (or sign in to your IronPulse server) in Settings to sync Fitbit Air.")
                }

                var backendFailure: Throwable? = null
                if (hasBackend) {
                    val backend = runCatching { fetchViaBackend(settings) }
                    if (backend.isSuccess) return@runCatching backend.getOrThrow()
                    backendFailure = backend.exceptionOrNull()
                    if (!hasDirect) throw backendFailure ?: IllegalStateException("Backend sync failed")
                }

                val direct = runCatching { fetchViaDirectMcp(settings) }
                if (direct.isSuccess) return@runCatching direct.getOrThrow()
                val directError = direct.exceptionOrNull()
                val detail = backendFailure?.let { "Backend: ${it.message}; direct MCP: ${directError?.message}" }
                    ?: (directError?.message ?: "Direct MCP sync failed")
                throw IllegalStateException(detail, directError)
            }
        }

    /** Fetches Fitbit Air data (backend, falling back to direct MCP) and persists the merged result. */
    suspend fun syncFitbitAirViaMcp(settings: AppSettings): Result<FitbitAirSnapshot> =
        withContext(Dispatchers.IO) {
            runCatching {
                val fetched = fetchFitbitAirSnapshot(settings).getOrThrow()
                saveBiometricSnapshotAtomic(fetched).first
            }
        }
}
