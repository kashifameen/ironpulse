package com.ironpulse.app.data

import android.content.Context
import com.ironpulse.shared.AppSettings
import com.ironpulse.shared.BodyMeasurement
import com.ironpulse.shared.CommunityProgram
import com.ironpulse.shared.CompletedWorkout
import com.ironpulse.shared.DailyCheckIn
import com.ironpulse.shared.Exercise
import com.ironpulse.shared.FitbitAirSnapshot
import com.ironpulse.shared.NutritionLogEntry
import com.ironpulse.shared.ProgressPhotoEntry
import com.ironpulse.shared.SavedCustomMeal
import com.ironpulse.shared.ScannedFoodProduct
import com.ironpulse.shared.WorkoutPlan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.util.concurrent.TimeUnit

class LocalStore(private val context: Context) {
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        prettyPrint = false
        encodeDefaults = true
    }

    private val ioLock = Any()

    private val http = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private fun file(name: String) = File(context.filesDir, name)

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
                if (!tmp.renameTo(target)) {
                    tmp.copyTo(target, overwrite = true)
                    tmp.delete()
                }
            }
        }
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
        val raw = readTextSafe("settings.json") ?: return AppSettings()
        return runCatching { json.decodeFromString<AppSettings>(raw) }
            .getOrDefault(AppSettings())
    }

    fun saveSettings(settings: AppSettings) {
        atomicSave("settings.json", settings)
    }

    fun loadActivePlan(): WorkoutPlan? {
        val raw = readTextSafe("active_plan.json") ?: return null
        return runCatching { json.decodeFromString<WorkoutPlan>(raw) }.getOrNull()
    }

    fun saveActivePlan(plan: WorkoutPlan) {
        atomicSave("active_plan.json", plan)
    }

    fun loadHistory(): List<CompletedWorkout> {
        val raw = readTextSafe("workout_history.json") ?: return emptyList()
        return runCatching { json.decodeFromString<List<CompletedWorkout>>(raw) }
            .getOrDefault(emptyList())
    }

    fun saveHistory(history: List<CompletedWorkout>) {
        atomicSave("workout_history.json", history)
    }

    fun loadCustomExercises(): List<Exercise> {
        val raw = readTextSafe("custom_exercises.json") ?: return emptyList()
        return runCatching { json.decodeFromString<List<Exercise>>(raw) }
            .getOrDefault(emptyList())
    }

    fun saveCustomExercises(exercises: List<Exercise>) {
        atomicSave("custom_exercises.json", exercises)
    }

    fun loadMeasurements(): List<BodyMeasurement> {
        val raw = readTextSafe("body_measurements.json") ?: return emptyList()
        return runCatching { json.decodeFromString<List<BodyMeasurement>>(raw) }
            .getOrDefault(emptyList())
    }

    fun saveMeasurements(measurements: List<BodyMeasurement>) {
        atomicSave("body_measurements.json", measurements)
    }

    fun loadCheckIns(): List<DailyCheckIn> {
        val raw = readTextSafe("daily_checkins.json") ?: return emptyList()
        return runCatching { json.decodeFromString<List<DailyCheckIn>>(raw) }
            .getOrDefault(emptyList())
    }

    fun saveCheckIns(checkIns: List<DailyCheckIn>) {
        atomicSave("daily_checkins.json", checkIns)
    }

    fun loadNutritionLogs(): List<NutritionLogEntry> {
        val raw = readTextSafe("nutrition_logs.json") ?: return emptyList()
        return runCatching { json.decodeFromString<List<NutritionLogEntry>>(raw) }
            .getOrDefault(emptyList())
    }

    fun saveNutritionLogs(entries: List<NutritionLogEntry>) {
        atomicSave("nutrition_logs.json", entries)
    }

    fun loadRecentFoods(): List<ScannedFoodProduct> {
        val raw = readTextSafe("recent_foods.json") ?: return emptyList()
        return runCatching { json.decodeFromString<List<ScannedFoodProduct>>(raw) }
            .getOrDefault(emptyList())
    }

    fun saveRecentFoods(items: List<ScannedFoodProduct>) {
        atomicSave("recent_foods.json", items)
    }

    fun loadCustomBarcodedFoods(): List<ScannedFoodProduct> {
        val raw = readTextSafe("custom_barcoded_foods.json") ?: return emptyList()
        return runCatching { json.decodeFromString<List<ScannedFoodProduct>>(raw) }
            .getOrDefault(emptyList())
    }

    fun saveCustomBarcodedFoods(items: List<ScannedFoodProduct>) {
        atomicSave("custom_barcoded_foods.json", items)
    }

    fun loadBarcodeCache(): List<ScannedFoodProduct> {
        val raw = readTextSafe("barcode_cache.json") ?: return emptyList()
        return runCatching { json.decodeFromString<List<ScannedFoodProduct>>(raw) }
            .getOrDefault(emptyList())
    }

    fun saveBarcodeCache(items: List<ScannedFoodProduct>) {
        atomicSave("barcode_cache.json", items)
    }

    fun loadCustomMeals(): List<SavedCustomMeal> {
        val raw = readTextSafe("custom_meals.json") ?: return emptyList()
        return runCatching { json.decodeFromString<List<SavedCustomMeal>>(raw) }
            .getOrDefault(emptyList())
    }

    fun saveCustomMeals(meals: List<SavedCustomMeal>) {
        atomicSave("custom_meals.json", meals)
    }

    fun loadProgressPhotos(): List<ProgressPhotoEntry> {
        val raw = readTextSafe("progress_photos.json") ?: return emptyList()
        return runCatching { json.decodeFromString<List<ProgressPhotoEntry>>(raw) }
            .getOrDefault(emptyList())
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

    fun best1RmByExercise(history: List<CompletedWorkout>): Map<String, Double> {
        val map = mutableMapOf<String, Double>()
        for (wk in history) {
            for (ex in wk.exercises) {
                for (s in ex.sets) {
                    if (s.completed && s.weight > 0 && s.reps > 0) {
                        val est1Rm = ProgressiveOverloadEngine.estimate1Rm(s.weight, s.reps)
                        val prev = map[ex.exerciseId] ?: 0.0
                        if (est1Rm > prev) map[ex.exerciseId] = est1Rm
                    }
                }
            }
        }
        return map
    }

    fun exportHistoryCsv(history: List<CompletedWorkout>, weightUnit: String): String {
        val sb = StringBuilder()
        sb.appendLine("Date,Workout,DurationSec,Exercise,SetNumber,SetType,Weight($weightUnit),Reps,RPE,IsPR")
        for (wk in history) {
            val date = Instant.ofEpochMilli(wk.startedAtEpochMs).toString()
            for (ex in wk.exercises) {
                for (st in ex.sets.filter { it.completed }) {
                    val safeWk = wk.name.replace(",", " ")
                    val safeEx = ex.exerciseName.replace(",", " ")
                    sb.appendLine("$date,$safeWk,${wk.durationSeconds},$safeEx,${st.setNumber},${st.setType.name},${st.weight},${st.reps},${st.rpe ?: ""},${st.isPr}")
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
                obj["access_token"]?.jsonPrimitive?.content ?: error("Missing access_token")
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

    fun loadFitbitSnapshot(): FitbitAirSnapshot? {
        val raw = readTextSafe("fitbit_air_latest.json") ?: return null
        return runCatching { json.decodeFromString<FitbitAirSnapshot>(raw) }.getOrNull()
    }

    fun saveFitbitSnapshot(snapshot: FitbitAirSnapshot) {
        atomicSave("fitbit_air_latest.json", snapshot)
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
                        val ok = obj["connected"]?.jsonPrimitive?.booleanOrNull == true
                        if (!ok) error(obj["error"]?.jsonPrimitive?.content ?: "Could not reach MCP server")
                        val device = obj["paired_device"]?.jsonPrimitive?.content ?: "Fitbit Air"
                        val count = obj["tools_count"]?.jsonPrimitive?.intOrNull ?: 0
                        val serverName = obj["server_name"]?.jsonPrimitive?.content ?: "MCP"
                        return@runCatching device to "Connected to $serverName ($count tools) • Device: $device"
                    }
                } else {
                    // Direct Streamable HTTP MCP JSON-RPC 2.0 handshake from Android
                    val initBody = """{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-03-26","capabilities":{},"clientInfo":{"name":"IronPulse-Android","version":"2.1.0"}}}"""
                    val req = Request.Builder()
                        .url(mcpUrl)
                        .header("Accept", "application/json, text/event-stream")
                        .apply {
                            if (settings.fitbitMcpToken.isNotBlank()) {
                                header("Authorization", "Bearer ${settings.fitbitMcpToken}")
                            }
                        }
                        .post(initBody.toRequestBody("application/json".toMediaType()))
                        .build()
                    http.newCall(req).execute().use { resp ->
                        val body = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) error("Direct MCP HTTP ${resp.code}: $body")
                        return@runCatching "Fitbit Air" to "Connected directly to MCP endpoint!"
                    }
                }
            }
        }

    suspend fun syncFitbitAirViaMcp(settings: AppSettings): Result<FitbitAirSnapshot> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (settings.authToken.isBlank()) {
                    error("Sign in to your IronPulse VPS/Proxmox server in Settings to sync Fitbit Air via MCP.")
                }
                // Ensure backend has latest MCP URL saved
                val cfgJson = """{"mcp_server_url":${json.encodeToString(settings.fitbitMcpUrl.trim())},"mcp_auth_token":${json.encodeToString(settings.fitbitMcpToken)},"enabled":true}"""
                val saveReq = Request.Builder()
                    .url("${settings.serverUrl.trimEnd('/')}/api/v1/integrations/fitbit-mcp")
                    .header("Authorization", "Bearer ${settings.authToken}")
                    .put(cfgJson.toRequestBody("application/json".toMediaType()))
                    .build()
                http.newCall(saveReq).execute().close()

                val syncReq = Request.Builder()
                    .url("${settings.serverUrl.trimEnd('/')}/api/v1/integrations/fitbit-mcp/sync")
                    .header("Authorization", "Bearer ${settings.authToken}")
                    .post("{}".toRequestBody("application/json".toMediaType()))
                    .build()
                http.newCall(syncReq).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) error("Sync error ${resp.code}: $body")
                    val obj = json.parseToJsonElement(body).jsonObject
                    val snap = FitbitAirSnapshot(
                        dateStr = obj["date_str"]?.jsonPrimitive?.content ?: LocalDate.now().toString(),
                        deviceName = obj["device_name"]?.jsonPrimitive?.content ?: "Fitbit Air",
                        steps = obj["steps"]?.jsonPrimitive?.intOrNull,
                        activeZoneMinutes = obj["active_zone_minutes"]?.jsonPrimitive?.intOrNull,
                        caloriesBurned = obj["calories_burned"]?.jsonPrimitive?.intOrNull,
                        restingHeartRate = obj["resting_heart_rate"]?.jsonPrimitive?.intOrNull,
                        hrvMs = obj["hrv_ms"]?.jsonPrimitive?.doubleOrNull,
                        sleepHours = obj["sleep_hours"]?.jsonPrimitive?.doubleOrNull,
                        sleepScore = obj["sleep_score"]?.jsonPrimitive?.intOrNull,
                        spo2Pct = obj["spo2_pct"]?.jsonPrimitive?.doubleOrNull,
                        weightKg = obj["weight_kg"]?.jsonPrimitive?.doubleOrNull,
                        readinessScore = obj["readiness_score"]?.jsonPrimitive?.intOrNull,
                        sourceLabel = obj["source_label"]?.jsonPrimitive?.content ?: "Fitbit Air (MCP)",
                        syncedAtEpochMs = System.currentTimeMillis(),
                    )
                    saveFitbitSnapshot(snap)
                    snap
                }
            }
        }
}
