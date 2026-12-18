package com.ironpulse.app.data

import com.ironpulse.shared.AppSettings
import com.ironpulse.shared.BodyMeasurement
import com.ironpulse.shared.CompletedWorkout
import com.ironpulse.shared.FitbitAirSnapshot
import com.ironpulse.shared.NutritionLogEntry
import com.ironpulse.shared.SetType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.roundToInt

/** MacroFactor-inspired Exponentially Smoothed "True Weight Trend" point. */
data class WeightTrendPoint(
    val dateEpochMs: Long,
    val rawWeight: Double,
    val trendWeight: Double,
)

/** MacroFactor-inspired Adaptive Expenditure (Dynamic TDEE) Weekly Check-In insight. */
data class AdaptiveExpenditureInsight(
    val hasEnoughData: Boolean,
    val latestRawWeight: Double?,
    val trueTrendWeight: Double?,
    val weeklyWeightDelta: Double, // in user's unit (kg or lb per week)
    val estimatedRealTdee: Int,
    val formulaTdee: Int,
    val suggestedCalories: Int,
    val headline: String,
    val detail: String,
)

/** MyFitnessPal-inspired 5-Week Projection ("If every day were like today"). */
data class FiveWeekProjection(
    val projectedWeight: Double,
    val deltaWeight: Double,
    val dailyBalanceKcal: Int,
    val message: String,
)

/** Hevy / StrengthLevel-inspired Strength Standard Ranking + All-Time vs Annual PR. */
data class StrengthLevelStatus(
    val liftLabel: String,
    val allTimeBestE1Rm: Double,
    val annualBestE1Rm: Double,
    val bwRatio: Double,
    val tier: String, // Untrained, Novice, Intermediate, Advanced, Elite
    val nextTier: String?,
    val progressToNextTier: Float,
)

object RedditAllStarAnalytics {

    /**
     * MacroFactor's signature EMA "True Weight Trend" smoothing (alpha = 0.25).
     * Filters out daily water/glycogen/sodium scale noise so you see your real direction.
     * One point a day: the day's latest weigh-in wins, so a corrected typo does not count twice.
     */
    fun computeWeightTrend(
        measurements: List<BodyMeasurement>,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<WeightTrendPoint> {
        // The app keeps newest first, so of two weigh-ins saved in the same instant the one
        // listed first is the later one: sort it last.
        val chronological = measurements.withIndex()
            .filter { (_, m) -> (m.bodyWeight ?: 0.0) > 0.0 }
            .sortedWith(compareBy<IndexedValue<BodyMeasurement>> { it.value.dateEpochMs }.thenByDescending { it.index })
            .map { it.value }
        val daily = chronological.filterIndexed { i, m ->
            i == chronological.lastIndex ||
                dayOf(chronological[i + 1].dateEpochMs, zone) != dayOf(m.dateEpochMs, zone)
        }

        val alpha = 0.25
        val out = mutableListOf<WeightTrendPoint>()
        var ema = 0.0
        for (m in daily) {
            val w = m.bodyWeight ?: continue
            ema = if (out.isEmpty()) w else (alpha * w) + ((1.0 - alpha) * ema)
            val roundedEma = (ema * 100.0).roundToInt() / 100.0
            out.add(WeightTrendPoint(m.dateEpochMs, w, roundedEma))
        }
        return out
    }

    private fun dayOf(epochMs: Long, zone: ZoneId): LocalDate =
        Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate()

    // The same rule as the website (web/js/logic.js, adaptiveExpenditure). A day or two of scale
    // movement is mostly water and would swing the answer by hundreds of calories, so the weight
    // change is only read across one to four weeks, from a weigh-in in the last two weeks.
    private const val ADAPTIVE_MIN_SPAN_DAYS = 7L
    private const val ADAPTIVE_MAX_SPAN_DAYS = 28L
    private const val ADAPTIVE_STALE_DAYS = 14L

    /**
     * MacroFactor-inspired Dynamic TDEE / Adaptive Expenditure Check-in.
     * Adherence-neutral: never judges off-plan days — computes real expenditure from
     * logged intake + EMA weight trend delta and suggests updated calorie targets.
     *
     * Not enough data (the formula is used) unless there are three logged days besides today,
     * the latest weigh-in is no more than 14 days old, and there is a baseline weigh-in 7 to 28
     * days before it (the earliest in that range).
     */
    fun computeAdaptiveExpenditure(
        settings: AppSettings,
        measurements: List<BodyMeasurement>,
        nutritionLogs: List<NutritionLogEntry>,
        biometricsHistory: List<FitbitAirSnapshot> = emptyList(),
        todayKey: String = java.time.LocalDate.now().toString(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): AdaptiveExpenditureInsight {
        val baseTargets = NutritionEngine.calculateTargets(
            settings = settings,
            latestMeasurement = measurements.firstOrNull { it.bodyWeight != null },
        )
        val trend = computeWeightTrend(measurements, zone)
        val latestRaw = trend.lastOrNull()?.rawWeight
        val latestTrend = trend.lastOrNull()?.trendWeight

        // Today is still being logged: including it drags the average (and the TDEE) down.
        val dailyCalsByDate = nutritionLogs
            .filter { it.dateKey != todayKey }
            .groupBy { it.dateKey }
            .mapValues { (_, items) -> items.sumOf { it.calories } }
            .filterValues { it >= 500 }

        val newest = trend.lastOrNull()
        val newestDay = newest?.let { dayOf(it.dateEpochMs, zone) }
        val today = runCatching { LocalDate.parse(todayKey) }.getOrNull()
        val stale = newestDay != null && today != null &&
            ChronoUnit.DAYS.between(newestDay, today) > ADAPTIVE_STALE_DAYS
        // The earliest weigh-in one to four weeks before the latest one.
        val baseline = if (newestDay == null || trend.size < 2 || dailyCalsByDate.size < 3 || stale) {
            null
        } else {
            trend.firstOrNull {
                ChronoUnit.DAYS.between(dayOf(it.dateEpochMs, zone), newestDay) in
                    ADAPTIVE_MIN_SPAN_DAYS..ADAPTIVE_MAX_SPAN_DAYS
            }
        }

        if (newest == null || newestDay == null || baseline == null) {
            val weighIns = trend.size
            val days = dailyCalsByDate.size
            return AdaptiveExpenditureInsight(
                hasEnoughData = false,
                latestRawWeight = latestRaw,
                trueTrendWeight = latestTrend,
                weeklyWeightDelta = 0.0,
                estimatedRealTdee = baseTargets.tdee,
                formulaTdee = baseTargets.tdee,
                suggestedCalories = baseTargets.targetCalories,
                headline = "Adaptive Coach Learning Your Metabolism",
                detail = "Needs 3 full days of logged food and two weigh-ins one to four weeks apart, " +
                    "the latest in the last two weeks. So far: $weighIns weigh-in${if (weighIns == 1) "" else "s"}, " +
                    "$days day${if (days == 1) "" else "s"}. Until then the formula is used." +
                    wearableActivityNote(biometricsHistory),
            )
        }

        val baselineDay = dayOf(baseline.dateEpochMs, zone)
        val daysSpan = ChronoUnit.DAYS.between(baselineDay, newestDay).toDouble()
        val deltaUnit = newest.trendWeight - baseline.trendWeight
        val weeklyDeltaUnit = ((deltaUnit / daysSpan) * 7.0 * 100.0).roundToInt() / 100.0

        val isLb = settings.weightUnit.equals("lb", ignoreCase = true)
        val kcalPerUnit = if (isLb) 3500.0 else 7700.0
        // Use intake from the same days the weight change was measured over; fall back to the
        // 14 most recent complete days when too few logged days overlap that window.
        val fromKey = baselineDay.toString()
        val toKey = newestDay.toString()
        val aligned = dailyCalsByDate.filterKeys { it in fromKey..toKey }
        val intakeDays = if (aligned.size >= 3) aligned else dailyCalsByDate
        val avgDailyIntake = intakeDays.entries
            .sortedByDescending { it.key }
            .take(14)
            .map { it.value }
            .average()

        // Real TDEE = Average Intake - (Daily Weight Change * kcalPerUnit)
        val dailyEnergyDelta = (deltaUnit / daysSpan) * kcalPerUnit
        val rawRealTdee = (avgDailyIntake - dailyEnergyDelta).roundToInt()
        // Blend smoothly with formula TDEE to prevent noisy jumps on short windows
        val confidence = (dailyCalsByDate.size.coerceAtMost(14) / 14.0).coerceIn(0.25, 0.85)
        val estimatedTdee = ((rawRealTdee * confidence) + (baseTargets.tdee * (1.0 - confidence)))
            .roundToInt()
            .coerceIn(1400, 4800)

        val goalAdjustment = when (settings.fitnessGoal.lowercase()) {
            "muscle_building" -> 300
            "strength" -> 250
            "fat_loss" -> -500
            else -> 0
        }
        val suggestedCals = (estimatedTdee + goalAdjustment).coerceAtLeast(1400)
        val diffFromFormula = estimatedTdee - baseTargets.tdee
        val sign = if (weeklyDeltaUnit >= 0) "+" else ""
        val headline = when {
            diffFromFormula >= 100 -> "Real Expenditure +${diffFromFormula} kcal Higher!"
            diffFromFormula <= -100 -> "Real Expenditure ${diffFromFormula} kcal Lower"
            else -> "Metabolism Right on Target"
        }
        val detail = "True Trend: ${ProgressiveOverloadEngine.formatWeight(newest.trendWeight)} ${settings.weightUnit} " +
            "(${sign}${"%.2f".format(weeklyDeltaUnit)} ${settings.weightUnit}/wk) • Real TDEE ~$estimatedTdee kcal → " +
            "Recommended goal target: $suggestedCals kcal/day." +
            wearableActivityNote(biometricsHistory)

        return AdaptiveExpenditureInsight(
            hasEnoughData = true,
            latestRawWeight = latestRaw,
            trueTrendWeight = latestTrend,
            weeklyWeightDelta = weeklyDeltaUnit,
            estimatedRealTdee = estimatedTdee,
            formulaTdee = baseTargets.tdee,
            suggestedCalories = suggestedCals,
            headline = headline,
            detail = detail,
        )
    }

    /** Average steps / active kcal over the last 7 wearable days, as a sentence suffix ("" when no data). */
    private fun wearableActivityNote(history: List<FitbitAirSnapshot>): String {
        if (history.isEmpty()) return ""
        val recent = history.sortedByDescending { it.dateStr }.take(7)
        val steps = recent.mapNotNull { day ->
            listOfNotNull(day.steps, day.watchSteps).maxOrNull()?.takeIf { it > 0 }
        }
        val active = recent.mapNotNull { it.activeCaloriesBurned?.takeIf { kcal -> kcal > 0 } }
        if (steps.isEmpty() && active.isEmpty()) return ""
        val bits = mutableListOf<String>()
        if (steps.isNotEmpty()) bits += "${"%,d".format(java.util.Locale.US, steps.average().roundToInt())} steps/day"
        if (active.isNotEmpty()) bits += "${active.average().roundToInt()} active kcal/day"
        return " Wearable avg (${maxOf(steps.size, active.size)}d): ${bits.joinToString(" • ")}."
    }

    /**
     * MyFitnessPal's beloved 5-Week Projection ("If every day were like today...").
     */
    fun projectWeightIn5Weeks(
        currentWeight: Double?,
        todayCalories: Int,
        estimatedTdee: Int,
        weightUnit: String,
    ): FiveWeekProjection? {
        if (currentWeight == null || currentWeight <= 0.0 || todayCalories <= 0) return null
        val balance = todayCalories - estimatedTdee
        val kcalPerUnit = if (weightUnit.equals("lb", ignoreCase = true)) 3500.0 else 7700.0
        val delta35Days = ((balance * 35.0) / kcalPerUnit * 10.0).roundToInt() / 10.0
        val projected = ((currentWeight + delta35Days) * 10.0).roundToInt() / 10.0
        val sign = if (delta35Days > 0) "+" else ""
        val msg = if (abs(delta35Days) < 0.2) {
            "If every day were like today, you'd hold steady around ${ProgressiveOverloadEngine.formatWeight(projected)} $weightUnit in 5 weeks."
        } else {
            "If every day were like today, you'd weigh ${ProgressiveOverloadEngine.formatWeight(projected)} $weightUnit (${sign}${ProgressiveOverloadEngine.formatWeight(delta35Days)} $weightUnit) in 5 weeks."
        }
        return FiveWeekProjection(projected, delta35Days, balance, msg)
    }

    /**
     * Hevy & StrengthLevel.com-inspired Strength Standards + All-Time vs Annual (This Year) PRs!
     */
    fun evaluateStrengthLevels(
        history: List<CompletedWorkout>,
        bodyWeight: Double?,
        weightUnit: String,
        gender: String,
        currentYear: Int = LocalDate.now().year,
    ): List<StrengthLevelStatus> {
        val bwKg = when {
            bodyWeight == null || bodyWeight <= 0.0 -> 80.0
            weightUnit.equals("lb", ignoreCase = true) -> bodyWeight / 2.20462
            else -> bodyWeight
        }.coerceIn(40.0, 180.0)
        val femaleFactor = if (gender.equals("female", ignoreCase = true)) 0.68 else 1.0

        data class BenchmarkDef(
            val label: String,
            val keywords: List<String>,
            val exclude: List<String>,
            // BW ratio thresholds: Novice, Intermediate, Advanced, Elite (male baseline)
            val thresholds: List<Double>,
        )

        val defs = listOf(
            BenchmarkDef("Bench Press", listOf("bench press"), listOf("dumbbell", "incline", "decline", "close"), listOf(0.75, 1.0, 1.35, 1.75)),
            BenchmarkDef("Back Squat", listOf("squat"), listOf("goblet", "dumbbell", "bulgarian", "split", "bodyweight", "jump"), listOf(1.0, 1.4, 1.85, 2.3)),
            BenchmarkDef("Deadlift", listOf("deadlift"), listOf("romanian", "dumbbell", "stiff"), listOf(1.25, 1.75, 2.25, 2.75)),
            BenchmarkDef("Overhead Press", listOf("overhead press", "military press", "shoulder press"), listOf("dumbbell", "seated"), listOf(0.45, 0.65, 0.9, 1.15)),
            BenchmarkDef("Barbell Row", listOf("bent over barbell row", "barbell row", "pendlay row"), listOf("dumbbell", "cable"), listOf(0.65, 0.9, 1.2, 1.5)),
        )

        val out = mutableListOf<StrengthLevelStatus>()
        for (def in defs) {
            var allTimeE1Rm = 0.0
            var annualE1Rm = 0.0

            for (wk in history) {
                val wkYear = Instant.ofEpochMilli(wk.startedAtEpochMs).atZone(ZoneId.systemDefault()).year
                for (ex in wk.exercises) {
                    val lower = ex.exerciseName.lowercase()
                    val matched = def.keywords.any { lower.contains(it) } && def.exclude.none { lower.contains(it) }
                    if (!matched) continue
                    for (st in ex.sets) {
                        if (st.completed && st.setType != SetType.WARMUP && st.weight > 0.0 && st.reps > 0) {
                            val effWeight = if (ex.isDumbbellDoubled) st.weight * 2.0 else st.weight
                            val e1 = ProgressiveOverloadEngine.estimate1Rm(effWeight, st.reps)
                            if (e1 > allTimeE1Rm) allTimeE1Rm = e1
                            if (wkYear == currentYear && e1 > annualE1Rm) annualE1Rm = e1
                        }
                    }
                }
            }

            if (allTimeE1Rm > 0.0) {
                val e1Kg = if (weightUnit.equals("lb", ignoreCase = true)) allTimeE1Rm / 2.20462 else allTimeE1Rm
                val ratio = e1Kg / bwKg
                val scaled = def.thresholds.map { it * femaleFactor }
                val tierNames = listOf("Untrained", "Novice", "Intermediate", "Advanced", "Elite")
                val tierIdx = when {
                    ratio >= scaled[3] -> 4
                    ratio >= scaled[2] -> 3
                    ratio >= scaled[1] -> 2
                    ratio >= scaled[0] -> 1
                    else -> 0
                }
                val nextTier = if (tierIdx < 4) tierNames[tierIdx + 1] else null
                val progress = when (tierIdx) {
                    4 -> 1f
                    0 -> (ratio / scaled[0]).toFloat().coerceIn(0f, 1f)
                    else -> ((ratio - scaled[tierIdx - 1]) / (scaled[tierIdx] - scaled[tierIdx - 1])).toFloat().coerceIn(0f, 1f)
                }
                out.add(
                    StrengthLevelStatus(
                        liftLabel = def.label,
                        allTimeBestE1Rm = allTimeE1Rm,
                        annualBestE1Rm = annualE1Rm,
                        bwRatio = (ratio * 100.0).roundToInt() / 100.0,
                        tier = tierNames[tierIdx],
                        nextTier = nextTier,
                        progressToNextTier = progress,
                    )
                )
            }
        }
        return out
    }

    /**
     * Cronometer's highly upvoted "Math in Number Fields" parser.
     * Supports simple arithmetic like "150+75", "2*85", "400-50", "250/2".
     */
    fun evaluateMathExpression(raw: String): Double? {
        // Accept comma decimals ("102,5") typed on European keyboards.
        val cleaned = raw.trim().replace("×", "*").replace("÷", "/").replace(" ", "").replace(',', '.')
        if (cleaned.isEmpty()) return null
        cleaned.toDoubleOrNull()?.let { direct ->
            return direct.takeIf { it.isFinite() && abs(it) <= 1_000_000.0 }
        }

        // Split by + and - (preserving signs), then evaluate * and /
        return runCatching {
            val tokens = mutableListOf<String>()
            var cur = StringBuilder()
            for (i in cleaned.indices) {
                val ch = cleaned[i]
                if ((ch == '+' || ch == '-' || ch == '*' || ch == '/') && cur.isNotEmpty()) {
                    tokens.add(cur.toString())
                    tokens.add(ch.toString())
                    cur = StringBuilder()
                } else {
                    cur.append(ch)
                }
            }
            if (cur.isNotEmpty()) tokens.add(cur.toString())
            if (tokens.size < 3 || tokens.size % 2 == 0) return null

            // First pass: * and /
            val addSub = mutableListOf<String>()
            var acc = tokens[0].toDouble()
            if (!acc.isFinite()) return null
            var i = 1
            while (i < tokens.size) {
                val op = tokens[i]
                val rhs = tokens[i + 1].toDouble()
                if (!rhs.isFinite()) return null
                when (op) {
                    "*" -> acc *= rhs
                    "/" -> if (rhs == 0.0) return null else acc /= rhs
                    "+", "-" -> {
                        addSub.add(acc.toString())
                        addSub.add(op)
                        acc = rhs
                    }
                    else -> return null
                }
                if (!acc.isFinite()) return null
                i += 2
            }
            addSub.add(acc.toString())

            // Second pass: + and -
            var total = addSub[0].toDouble()
            if (!total.isFinite()) return null
            var j = 1
            while (j < addSub.size) {
                val op = addSub[j]
                val rhs = addSub[j + 1].toDouble()
                if (!rhs.isFinite()) return null
                total = if (op == "+") total + rhs else total - rhs
                if (!total.isFinite()) return null
                j += 2
            }
            if (!total.isFinite() || abs(total) > 1_000_000.0) {
                null
            } else {
                (total * 100.0).roundToInt() / 100.0
            }
        }.getOrNull()
    }
}
