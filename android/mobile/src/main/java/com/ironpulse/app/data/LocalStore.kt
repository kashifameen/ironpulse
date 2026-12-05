package com.ironpulse.app.data

import android.content.Context
import com.ironpulse.shared.AppSettings
import com.ironpulse.shared.CompletedWorkout
import com.ironpulse.shared.WorkoutPlan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.time.Instant
import java.util.concurrent.TimeUnit

class LocalStore(private val context: Context) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = false
        encodeDefaults = true
    }

    private val http = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private fun file(name: String) = File(context.filesDir, name)

    fun loadSettings(): AppSettings {
        val f = file("settings.json")
        if (!f.exists()) return AppSettings()
        return runCatching { json.decodeFromString<AppSettings>(f.readText()) }
            .getOrDefault(AppSettings())
    }

    fun saveSettings(settings: AppSettings) {
        file("settings.json").writeText(json.encodeToString(settings))
    }

    fun loadActivePlan(): WorkoutPlan? {
        val f = file("active_plan.json")
        if (!f.exists()) return null
        return runCatching { json.decodeFromString<WorkoutPlan>(f.readText()) }.getOrNull()
    }

    fun saveActivePlan(plan: WorkoutPlan) {
        file("active_plan.json").writeText(json.encodeToString(plan))
    }

    fun loadHistory(): List<CompletedWorkout> {
        val f = file("workout_history.json")
        if (!f.exists()) return emptyList()
        return runCatching { json.decodeFromString<List<CompletedWorkout>>(f.readText()) }
            .getOrDefault(emptyList())
    }

    fun saveHistory(history: List<CompletedWorkout>) {
        file("workout_history.json").writeText(json.encodeToString(history))
    }

    /** Computes best estimated 1RM (Epley formula) per exercise from local history. */
    fun best1RmByExercise(history: List<CompletedWorkout>): Map<String, Double> {
        val map = mutableMapOf<String, Double>()
        for (wk in history) {
            for (ex in wk.exercises) {
                for (s in ex.sets) {
                    if (s.completed && s.weight > 0 && s.reps > 0) {
                        val est1Rm = s.weight * (1.0 + s.reps / 30.0)
                        val prev = map[ex.exerciseId] ?: 0.0
                        if (est1Rm > prev) map[ex.exerciseId] = est1Rm
                    }
                }
            }
        }
        return map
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
                """{"email":"$email","username":"$username","password":"$password"}"""
            } else {
                """{"email":"$email","password":"$password"}"""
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

    suspend fun syncWorkoutsToServer(
        settings: AppSettings,
        history: List<CompletedWorkout>,
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            if (settings.authToken.isBlank()) error("Sign in to your server first")
            var pushed = 0
            for (wk in history.take(20)) {
                val setsJson = wk.exercises.flatMap { ex ->
                    ex.sets.map { st ->
                        """{"id":"${st.id}","exercise_id":"${ex.exerciseId}","exercise_name":${json.encodeToString(ex.exerciseName)},"set_number":${st.setNumber},"set_type":"${st.setType.name.lowercase()}","weight":${st.weight},"reps":${st.reps},"rest_seconds":${st.restSeconds},"is_pr":${st.isPr},"completed":${st.completed}}"""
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
                    "sets":[$setsJson]
                }""".trimIndent()

                val req = Request.Builder()
                    .url("${settings.serverUrl.trimEnd('/')}/api/v1/workouts")
                    .header("Authorization", "Bearer ${settings.authToken}")
                    .post(bodyJson.toRequestBody("application/json".toMediaType()))
                    .build()
                http.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) pushed++
                }
            }
            pushed
        }
    }
}
