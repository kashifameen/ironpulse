package com.ironpulse.shared

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.LocalDate

object WearProtocol {
    const val PATH_WORKOUT_SNAPSHOT = "/ironpulse/workout_snapshot"
    const val KEY_PAYLOAD = "payload"

    const val MSG_COMPLETE_SET = "/ironpulse/cmd/complete_set"
    const val MSG_ADJUST_REST = "/ironpulse/cmd/adjust_rest"
    const val MSG_SKIP_REST = "/ironpulse/cmd/skip_rest"
    const val MSG_NEXT_EXERCISE = "/ironpulse/cmd/next_exercise"
    const val MSG_FINISH_WORKOUT = "/ironpulse/cmd/finish_workout"
    const val MSG_HEART_RATE = "/ironpulse/telemetry/heart_rate"
    const val MSG_PING = "/ironpulse/ping"

    const val PATH_WATCH_TELEMETRY = "/ironpulse/watch_telemetry"
    const val MSG_WATCH_TELEMETRY = "/ironpulse/telemetry/biometrics"
    const val MSG_REQUEST_TELEMETRY = "/ironpulse/cmd/request_telemetry"

    /** DataItem the phone keeps up to date with the active plan's routines ([WearRoutinesPayload]). */
    const val PATH_ROUTINES = "/ironpulse/routines"
    /** Watch -> phone: start the routine whose id is the message body. */
    const val MSG_START_ROUTINE = "/ironpulse/cmd/start_routine"
}

/** One routine of the active plan, as listed on the watch's idle screen. */
@Serializable
data class WearRoutineSummary(
    val routineId: String,
    val name: String,
    val dayOfWeek: String = "",
    val exerciseCount: Int = 0,
)

/** Routines the watch can start: today's first, then the days that follow. Names only, so the DataItem stays small. */
@Serializable
data class WearRoutinesPayload(
    val routines: List<WearRoutineSummary> = emptyList(),
    /** Id of the routine scheduled for [dayKey]; blank on a rest day. */
    val todayRoutineId: String = "",
    /** Weekday (MON..SUN) the phone computed [todayRoutineId] for. */
    val dayKey: String = "",
)

object WearRoutines {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; encodeDefaults = true }

    fun dayKeyOf(date: LocalDate = LocalDate.now()): String = when (date.dayOfWeek.value) {
        1 -> "MON"
        2 -> "TUE"
        3 -> "WED"
        4 -> "THU"
        5 -> "FRI"
        6 -> "SAT"
        else -> "SUN"
    }

    /** Builds the payload for a plan's [routines]: the one scheduled for [dayKey] first, then the next days in order. */
    fun build(routines: List<WorkoutRoutine>, dayKey: String = dayKeyOf()): WearRoutinesPayload {
        val summaries = routines.distinctBy { it.id }.map {
            WearRoutineSummary(
                routineId = it.id,
                name = it.name.take(MAX_NAME_LENGTH),
                dayOfWeek = it.dayOfWeek,
                exerciseCount = it.exercises.size,
            )
        }
        return forDay(WearRoutinesPayload(routines = summaries), dayKey)
    }

    fun encode(payload: WearRoutinesPayload): String = json.encodeToString(WearRoutinesPayload.serializer(), payload)

    /** Returns null for a malformed payload. */
    fun decode(text: String): WearRoutinesPayload? =
        runCatching { json.decodeFromString(WearRoutinesPayload.serializer(), text) }.getOrNull()

    /**
     * The payload as it should be shown on [dayKey]. The phone only republishes when the plan
     * changes or the app starts, so a list published yesterday is re-sorted for today here.
     */
    fun forDay(payload: WearRoutinesPayload, dayKey: String = dayKeyOf()): WearRoutinesPayload {
        if (payload.dayKey == dayKey) return payload
        val today = WEEK.indexOf(dayKey.uppercase())
        // Stable sort by "days from today"; routines without a weekday keep their place at the end.
        val ordered = if (today < 0) payload.routines else payload.routines.sortedBy { routine ->
            val day = WEEK.indexOf(routine.dayOfWeek.uppercase())
            if (day < 0) WEEK.size else (day - today + WEEK.size) % WEEK.size
        }
        val todayId = ordered.firstOrNull()?.takeIf { it.dayOfWeek.equals(dayKey, ignoreCase = true) }?.routineId.orEmpty()
        return payload.copy(routines = ordered, todayRoutineId = todayId, dayKey = dayKey)
    }

    private val WEEK = listOf("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN")
    private const val MAX_NAME_LENGTH = 60
}

@Serializable
data class WatchBiometricsSnapshot(
    val dateStr: String = "",
    val deviceName: String = "Wear OS Watch",
    val heartRateBpm: Int? = null,
    val stepsToday: Int? = null,
    val activeCaloriesEst: Int? = null,
    val syncedAtEpochMs: Long = 0L,
)

@Serializable
data class CustomDailyReminder(
    val id: String,
    val title: String,
    val emoji: String = "✅",
    val enabled: Boolean = true,
    val notifyEnabled: Boolean = false,
    val notifyHour: Int = 9,
    val notifyMinute: Int = 0,
    val sortOrder: Int = 0,
    val presetKey: String? = null,
    val completedDates: List<String> = emptyList(),
) {
    fun isCompletedOn(dateKey: String): Boolean = dateKey in completedDates
}

@Serializable
data class Exercise(
    val id: String,
    val name: String,
    val category: String = "strength",
    val force: String? = null,
    val level: String? = null,
    val mechanic: String? = null,
    val equipment: String? = null,
    @SerialName("primaryMuscles") val primaryMuscles: List<String> = emptyList(),
    @SerialName("secondaryMuscles") val secondaryMuscles: List<String> = emptyList(),
    val instructions: List<String> = emptyList(),
    val images: List<String> = emptyList(),
    val customMediaUrl: String? = null,
    val isCustom: Boolean = false,
) {
    fun resolvedImageUrls(baseUrl: String = DEFAULT_IMAGE_BASE): List<String> =
        images.map { img ->
            if (img.startsWith("http://") || img.startsWith("https://")) img
            else "${baseUrl.trimEnd('/')}/$img"
        }

    companion object {
        const val DEFAULT_IMAGE_BASE =
            "https://raw.githubusercontent.com/yuhonas/free-exercise-db/main/exercises"
    }
}

@Serializable
enum class SetType(val shortLabel: String) {
    NORMAL("N"),
    WARMUP("W"),
    DROPSET("D"),
    FAILURE("F");

    fun next(): SetType {
        val values = entries
        return values[(ordinal + 1) % values.size]
    }
}

@Serializable
data class RoutineExercise(
    val exerciseId: String,
    val exerciseName: String,
    val targetSets: Int = 3,
    val targetReps: String = "8-12",
    val restSeconds: Int = 90,
    val notes: String = "",
    val supersetGroup: String? = null,
)

@Serializable
data class WorkoutRoutine(
    val id: String,
    val name: String,
    val dayOfWeek: String, // MON, TUE, WED, THU, FRI, SAT, SUN
    val targetMuscles: List<String> = emptyList(),
    val exercises: List<RoutineExercise> = emptyList(),
)

@Serializable
data class WorkoutPlan(
    val id: String,
    val name: String,
    val goal: String,       // muscle_building, strength, fat_loss, athletic
    val splitType: String,  // bro_split, ppl, upper_lower, full_body, custom
    val daysPerWeek: Int,
    val trainingDays: List<String>,
    val routines: List<WorkoutRoutine> = emptyList(),
    val source: String = "Custom",
    val progressionNote: String = "",
    /** True once the user has edited the plan by hand; replacing it then needs a confirmation. */
    val customized: Boolean = false,
)

@Serializable
data class CommunityProgram(
    val id: String,
    val name: String,
    val author: String = "Community",
    val source: String = "Community",
    val goal: String = "muscle_building",
    val splitType: String = "custom",
    val difficulty: String = "Intermediate",
    val equipment: String = "Full Gym",
    val daysPerWeek: Int = 4,
    val trainingDays: List<String> = emptyList(),
    val description: String = "",
    val progressionNote: String = "",
    val routines: List<WorkoutRoutine> = emptyList(),
)

@Serializable
data class LoggedSet(
    val id: String,
    val setNumber: Int,
    val setType: SetType = SetType.NORMAL,
    val weight: Double = 0.0,
    val reps: Int = 0,
    val rpe: Double? = null,
    val restSeconds: Int = 90,
    val isPr: Boolean = false,
    val completed: Boolean = false,
    val previousWeight: Double? = null,
    val previousReps: Int? = null,
    /** Cardio: how long and how far. Both stay 0 for lifting sets. */
    val durationSeconds: Int = 0,
    val distanceMeters: Double = 0.0,
)

@Serializable
data class ActiveExerciseLog(
    val exerciseId: String,
    val exerciseName: String,
    val primaryMuscles: List<String> = emptyList(),
    val equipment: String? = null,
    val targetReps: String = "8-12",
    val restSeconds: Int = 90,
    val notes: String = "",
    val supersetGroup: String? = null,
    val isDumbbellDoubled: Boolean = false,
    val sets: List<LoggedSet> = emptyList(),
)

@Serializable
data class CompletedWorkout(
    val id: String,
    val routineId: String? = null,
    val name: String,
    val startedAtEpochMs: Long,
    val finishedAtEpochMs: Long,
    val durationSeconds: Int,
    val totalVolume: Double,
    val completedSets: Int,
    val prCount: Int,
    val avgHeartRate: Int? = null,
    val notes: String = "",
    val exercises: List<ActiveExerciseLog> = emptyList(),
)

@Serializable
data class BodyMeasurement(
    val id: String,
    val dateEpochMs: Long,
    val bodyWeight: Double? = null,
    val bodyFatPct: Double? = null,
    val chestCm: Double? = null,
    val waistCm: Double? = null,
    val armsCm: Double? = null,
    val thighsCm: Double? = null,
    val notes: String = "",
)

@Serializable
data class DailyCheckIn(
    val dateKey: String, // YYYY-MM-DD
    val energy: Int = 4, // 1..5
    val sleep: Int = 4,  // 1..5
    val soreness: Int = 2, // 1..5 (1=fresh, 5=very sore)
    val bodyWeight: Double? = null,
)

@Serializable
data class OverloadRecommendation(
    val exerciseId: String,
    val hasHistory: Boolean,
    val lastWeight: Double? = null,
    val lastReps: Int? = null,
    val lastSetSummary: String = "First time",
    val recommendedWeight: Double = 20.0,
    val recommendedReps: Int = 10,
    val targetRepRange: String = "8-12",
    val badge: String = "Baseline",
    val reason: String = "Choose a challenging weight where the last 2 reps feel tough.",
    val isDeload: Boolean = false,
    val bestEstimated1Rm: Double = 0.0,
    val sessionsCount: Int = 0,
)

@Serializable
data class FitbitAirSnapshot(
    val dateStr: String = "",
    val deviceName: String = "Fitbit Air",
    val steps: Int? = null,
    val activeZoneMinutes: Int? = null,
    val caloriesBurned: Int? = null,
    val restingHeartRate: Int? = null,
    val hrvMs: Double? = null,
    val sleepHours: Double? = null,
    val sleepScore: Int? = null,
    val spo2Pct: Double? = null,
    val weightKg: Double? = null,
    val readinessScore: Int? = null,
    val sourceLabel: String = "Fitbit Air (MCP)",
    val syncedAtEpochMs: Long = 0L,
    val liveHeartRate: Int? = null,
    val activeCaloriesBurned: Int? = null,
    val watchDeviceName: String? = null,
    val watchSteps: Int? = null,
    val watchHeartRate: Int? = null,
    val watchSyncedAtEpochMs: Long = 0L,
    val healthConnectSyncedAtEpochMs: Long = 0L,
    val mcpSyncedAtEpochMs: Long = 0L,
)

@Serializable
data class WearWorkoutSnapshot(
    val isActive: Boolean = false,
    val workoutName: String = "",
    val elapsedSeconds: Int = 0,
    val currentExerciseName: String = "",
    val nextExerciseName: String = "",
    val currentSetNumber: Int = 1,
    val totalSetsForExercise: Int = 3,
    val targetWeight: Double = 0.0,
    val targetReps: Int = 10,
    val prevHint: String = "",
    val overloadBadge: String = "",
    val weightUnit: String = "kg",
    val restRemainingSeconds: Int = 0,
    val restTotalSeconds: Int = 0,
    val restFinishedTrigger: Long = 0L,
    val completedSetsCount: Int = 0,
    /** Id of the set the watch is showing, echoed back so the phone completes exactly that set. */
    val currentSetId: String = "",
    val totalVolume: Double = 0.0,
    val fitbitReadinessScore: Int? = null,
    val fitbitRestingHr: Int? = null,
)

@Serializable
data class WearCompleteSetCommand(
    val weight: Double,
    val reps: Int,
    val setId: String = "",
)

@Serializable
data class NutritionLogEntry(
    val id: String,
    val dateKey: String, // YYYY-MM-DD
    val mealSlot: String = "snacks", // breakfast, lunch, dinner, snacks
    val name: String,
    val brand: String = "",
    val barcode: String? = null,
    val servings: Double = 1.0,
    val servingLabel: String = "1 serving",
    val calories: Int = 0,
    val proteinGrams: Double = 0.0,
    val carbsGrams: Double = 0.0,
    val fatGrams: Double = 0.0,
    val fiberGrams: Double = 0.0,
    val sugarGrams: Double = 0.0,
    val saturatedFatGrams: Double = 0.0,
    val sodiumMg: Double = 0.0,
    val source: String = "manual", // barcode, recipe, search, quick_add, custom_meal, manual, myfitnesspal_hc, health_connect
    val recipeId: String? = null,
    val imageUrl: String? = null,
    val loggedAtEpochMs: Long = 0L,
    /** The amount and nutrients as first logged, unrounded, so repeated amount edits never drift. */
    val base: NutritionBase? = null,
) {
    /** Mirrored from Health Connect (MyFitnessPal etc.) — edit/delete it in the source app. */
    val isImported: Boolean get() = id.startsWith(IMPORTED_ID_PREFIX)

    /** Logged on the IronPulse website and read from the server — edit/delete it there. */
    val isFromWebsite: Boolean get() = id.startsWith(WEBSITE_ID_PREFIX)

    /** Kept in step with another app or the website: not edited or deleted here. */
    val isReadOnly: Boolean get() = isImported || isFromWebsite

    companion object {
        const val IMPORTED_ID_PREFIX = "hc_nut_"
        const val WEBSITE_ID_PREFIX = "web_"
    }
}

/** What a food entry held when first logged; [amount] is its grams/ml, or servings when it has no grams. */
@Serializable
data class NutritionBase(
    val amount: Double,
    val servings: Double,
    val calories: Double,
    val proteinGrams: Double,
    val carbsGrams: Double,
    val fatGrams: Double,
    val fiberGrams: Double = 0.0,
    val sugarGrams: Double = 0.0,
    val saturatedFatGrams: Double = 0.0,
    val sodiumMg: Double = 0.0,
)

@Serializable
data class SavedCustomMeal(
    val id: String,
    val name: String,
    val items: List<NutritionLogEntry> = emptyList(),
    val createdAtEpochMs: Long = 0L,
) {
    val totalCalories: Int get() = items.sumOf { it.calories }
    val totalProtein: Double get() = items.sumOf { it.proteinGrams }
    val totalCarbs: Double get() = items.sumOf { it.carbsGrams }
    val totalFat: Double get() = items.sumOf { it.fatGrams }
    val totalFiber: Double get() = items.sumOf { it.fiberGrams }
}

@Serializable
data class ProgressPhotoEntry(
    val id: String,
    val dateEpochMs: Long,
    val filePath: String,
    val bodyWeight: Double? = null,
    val note: String = "",
)

@Serializable
data class ScannedFoodProduct(
    val barcode: String,
    val name: String,
    val brand: String = "",
    val imageUrl: String? = null,
    val servingSizeLabel: String = "100g",
    val servingGrams: Double = 100.0,
    val caloriesPer100g: Double = 0.0,
    val proteinPer100g: Double = 0.0,
    val carbsPer100g: Double = 0.0,
    val fatPer100g: Double = 0.0,
    val fiberPer100g: Double = 0.0,
    val sugarPer100g: Double = 0.0,
    val saturatedFatPer100g: Double = 0.0,
    val sodiumMgPer100g: Double = 0.0,
    val nutriScore: String? = null,
    val novaGroup: Int? = null,
    val ingredientsText: String = "",
    val halalBadge: String? = null,
    val halalWarning: String? = null,
    val sourceDatabase: String = "Open Food Facts",
    val needsMacros: Boolean = false,
    /** Named portions from the food database ("1 slice", "1 cup"); empty when only grams are known. */
    val servings: List<FoodServing> = emptyList(),
)

/** One named portion of a food and how much it weighs (grams, or ml for drinks). */
@Serializable
data class FoodServing(
    val label: String,
    val grams: Double,
)

@Serializable
data class RecipeIngredient(
    val product: ScannedFoodProduct,
    val grams: Double,
)

/** A recipe the user built from ingredients; logged one portion at a time. */
@Serializable
data class UserRecipe(
    val id: String,
    val name: String,
    val portions: Double = 1.0,
    val ingredients: List<RecipeIngredient> = emptyList(),
    val createdAtEpochMs: Long = 0L,
)

@Serializable
data class DailyMacroTargets(
    val bmr: Int,
    val tdee: Int,
    val targetCalories: Int,
    val targetProteinGrams: Int,
    val targetCarbsGrams: Int,
    val targetFatGrams: Int,
    val waterTargetMl: Int,
    val goalLabel: String,
    val isTrainingDayBoost: Boolean = false,
    val wearableActivityBonusKcal: Int = 0,
    val wearableStepsToday: Int? = null,
    val wearableActiveCalories: Int? = null,
    /** "training", "rest", or "" when training/rest-day targets are off. */
    val dayType: String = "",
    /** The calorie target came from the adaptive (weight-trend) estimate. */
    val adaptiveApplied: Boolean = false,
    /** 14 g of fibre per 1000 kcal, kept between 20 and 45 g. */
    val targetFiberGrams: Int = 30,
)

@Serializable
data class AppSettings(
    val hasCompletedOnboarding: Boolean = false,
    val hasSeenFeatureGuide: Boolean = false,
    val userAge: Int? = null,
    val userHeightCm: Int? = null,
    val userGender: String = "male", // male, female
    val activityLevel: Double = 1.55,
    val startingBodyWeight: Double? = null,
    val fitnessGoal: String = "muscle_building",
    val experienceLevel: String = "intermediate",
    val deloadModeEnabled: Boolean = false,
    val customCalorieTarget: Int? = null,
    val customProteinTarget: Int? = null,
    val waterGoalMl: Int = 3000,
    val dailyWaterMlByDate: Map<String, Int> = emptyMap(),
    val serverUrl: String = "https://ironpulse.kashjelly.vip",
    val authToken: String = "",
    val userEmail: String = "",
    val username: String = "",
    val weightUnit: String = "kg",
    val defaultRestSeconds: Int = 90,
    val soundAlertsEnabled: Boolean = true,
    val vibrationAlertsEnabled: Boolean = true,
    val dailyMotivationEnabled: Boolean = true,
    val motivationHour: Int = 7,
    val motivationMinute: Int = 30,
    val keepScreenAwake: Boolean = true,
    val autoSyncEnabled: Boolean = true,
    val weeklyWorkoutGoal: Int = 4,
    val barWeightKg: Double = 20.0,
    val goalBodyWeight: Double? = null,
    val favoriteExerciseIds: List<String> = emptyList(),
    val exerciseNotes: Map<String, String> = emptyMap(),
    val fitbitMcpEnabled: Boolean = false,
    val fitbitMcpUrl: String = "http://fitbit-mcp:3000/mcp",
    val fitbitMcpToken: String = "",
    val fitbitPairedDevice: String = "Fitbit Air",
    // Multi-Database Barcode & Food API Keys (all optional — Open Food Facts, USDA Demo & UPCitemdb work out of the box!)
    val usdaApiKey: String = "",
    val nutritionixAppId: String = "",
    val nutritionixAppKey: String = "",
    val edamamAppId: String = "",
    val edamamAppKey: String = "",
    val fatSecretClientId: String = "",
    val fatSecretClientSecret: String = "",
    val fatSecretRegion: String = "GB",
    val upcItemDbApiKey: String = "",
    val barcodeBeepEnabled: Boolean = true,
    val barcodeVibrateEnabled: Boolean = true,
    val useServerBarcodeProxy: Boolean = true,
    val dailyStepGoal: Int = 10_000,
    val healthConnectEnabled: Boolean = false,
    val useWearableActivityInTdee: Boolean = true,
    val biometricsAutoSyncEnabled: Boolean = true,
    /**
     * Who owns the food diary:
     * - "myfitnesspal": MFP is the source of truth; its Health Connect meals are mirrored (edits/deletes included)
     * - "any": mirror meals from every Health Connect app
     * - "ironpulse": no Health Connect food import; log inside IronPulse only
     */
    val foodSource: String = FoodSource.IRONPULSE,
    /** One-time switch of installs whose MyFitnessPal import never delivered anything. */
    val foodSourceMigrated: Boolean = false,
    /** Mirror food and water logged in IronPulse to Health Connect (Google Health etc.). */
    val writeFoodToHealthConnect: Boolean = false,
    /** Plate sizes the user's gym has, in their weight unit. Empty means every standard plate. */
    val platesOwned: List<Double> = emptyList(),
    /** Exercise id → time (epoch ms) until which its stall card stays hidden, set when a fix is picked. */
    val stallSnoozedUntil: Map<String, Long> = emptyMap(),
    /** Write finished lifting sessions + calories burned to Health Connect so MyFitnessPal credits them. */
    val exportWorkoutsToHealthConnect: Boolean = true,
    /** More calories (as carbs) on training days, fewer on rest days; the weekly total is unchanged. */
    val trainingDayCarbCycling: Boolean = false,
    /** Keep the calorie target following the adaptive weight-trend estimate instead of a fixed number. */
    val adaptiveAutoUpdate: Boolean = false,
    /** Show extras that aren't part of the core food + training flow. */
    val labsEnabled: Boolean = false,
    /** Evening reminder when today's protein is short of target. */
    val proteinNudgeEnabled: Boolean = true,
    val proteinNudgeHour: Int = 19,
    /** Sunday weekly-review notification. */
    val weeklyReviewEnabled: Boolean = true,
    /** Post-workout prompt to get protein in. */
    val postWorkoutFuelEnabled: Boolean = true,
)

object FoodSource {
    const val MYFITNESSPAL = "myfitnesspal"
    const val ANY = "any"
    const val IRONPULSE = "ironpulse"
}
