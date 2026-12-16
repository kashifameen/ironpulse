package com.ironpulse.app.data

import com.ironpulse.shared.AppSettings
import com.ironpulse.shared.BodyMeasurement
import com.ironpulse.shared.DailyMacroTargets
import com.ironpulse.shared.FitbitAirSnapshot
import com.ironpulse.shared.NutritionLogEntry
import com.ironpulse.shared.WorkoutPlan
import java.time.LocalDate

/**
 * Today's calorie & macro targets, the same way everywhere (screens, widgets, notifications):
 * formula or custom target, the adaptive target when it's on, and training/rest days.
 */
object DailyTargets {
    fun compute(
        settings: AppSettings,
        measurements: List<BodyMeasurement>,
        nutritionLogs: List<NutritionLogEntry>,
        biometricsHistory: List<FitbitAirSnapshot>,
        plan: WorkoutPlan?,
        isTrainingDay: Boolean,
        biometrics: FitbitAirSnapshot?,
        today: LocalDate = LocalDate.now(),
    ): DailyMacroTargets {
        val adaptive = if (settings.adaptiveAutoUpdate) {
            RedditAllStarAnalytics.computeAdaptiveExpenditure(
                settings = settings,
                measurements = measurements,
                nutritionLogs = nutritionLogs,
                biometricsHistory = biometricsHistory,
                todayKey = today.toString(),
            ).takeIf { it.hasEnoughData }
        } else {
            null
        }
        return NutritionEngine.calculateTargets(
            settings = settings,
            latestMeasurement = measurements.firstOrNull { it.bodyWeight != null },
            isTrainingDay = isTrainingDay,
            biometrics = biometrics,
            todayDateKey = today.toString(),
            adaptiveCalories = adaptive?.suggestedCalories,
            trainingDaysPerWeek = plan?.trainingDays?.size ?: 0,
        )
    }

    /** True when the active plan has a routine on [today]'s weekday. */
    fun planTrainsOn(plan: WorkoutPlan?, today: LocalDate = LocalDate.now()): Boolean {
        val key = today.dayOfWeek.name.take(3)
        return plan?.routines?.any { it.dayOfWeek.equals(key, ignoreCase = true) } == true
    }
}
