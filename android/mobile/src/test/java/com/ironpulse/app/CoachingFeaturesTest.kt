package com.ironpulse.app

import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.ironpulse.app.data.CoachMessages
import com.ironpulse.app.data.LocalStore
import com.ironpulse.app.data.TrainingInsights
import com.ironpulse.app.service.CoachNotificationsWorker
import com.ironpulse.shared.ActiveExerciseLog
import com.ironpulse.shared.AppSettings
import com.ironpulse.shared.CompletedWorkout
import com.ironpulse.shared.LoggedSet
import com.ironpulse.shared.NutritionLogEntry
import com.ironpulse.shared.SetType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CoachingFeaturesTest {

    private lateinit var app: Application
    private val zone: ZoneId = ZoneId.of("UTC")

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        app.filesDir.listFiles()?.forEach { it.deleteRecursively() }
        app.getSharedPreferences("ironpulse_coach", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun at(date: String): Long = LocalDate.parse(date).atTime(18, 0).atZone(zone).toInstant().toEpochMilli()

    private fun set(weight: Double, reps: Int, type: SetType = SetType.NORMAL, done: Boolean = true) =
        LoggedSet(id = "s${weight}_$reps$type$done", setNumber = 1, setType = type, weight = weight, reps = reps, completed = done)

    private fun workout(id: String, date: String, vararg ex: ActiveExerciseLog, prs: Int = 0) = CompletedWorkout(
        id = id, name = "W", startedAtEpochMs = at(date) - 3_600_000, finishedAtEpochMs = at(date),
        durationSeconds = 3600, totalVolume = 1000.0, completedSets = 3, prCount = prs, exercises = ex.toList(),
    )

    private fun bench(vararg sets: LoggedSet) =
        ActiveExerciseLog("bench", "Bench Press", primaryMuscles = listOf("chest"), sets = sets.toList())

    private fun row(vararg sets: LoggedSet) =
        ActiveExerciseLog("row", "Barbell Row", primaryMuscles = listOf("Middle Back", "lats"), sets = sets.toList())

    @Test
    fun setsPerMuscleCountsOnlyCompletedWorkingSetsInTheLastSevenDays() {
        val history = listOf(
            workout(
                "a", "2026-12-16",
                bench(set(40.0, 10, SetType.WARMUP), set(80.0, 8), set(80.0, 8), set(80.0, 6, done = false)),
                row(set(70.0, 10), set(70.0, 10, SetType.DROPSET)),
            ),
            workout("b", "2026-12-10", bench(set(80.0, 8), set(80.0, 8), set(80.0, 8))),
            workout("old", "2026-12-09", bench(set(80.0, 8))), // 8 days back
        )
        val v = TrainingInsights.setsPerMuscle(history, LocalDate.parse("2026-12-16"), 7, zone).associate { it.muscle to it.sets }
        assertEquals(5, v["chest"]) // 2 today + 3 on the 10th; warm-up, unticked and old excluded
        assertEquals(2, v["middle back"])
        assertEquals(2, v["lats"])
        assertEquals("low", TrainingInsights.setsPerMuscle(history, LocalDate.parse("2026-12-16"), 7, zone).first().status)
    }

    @Test
    fun topLiftGainComparesThisWeekWithLastWeek() {
        val history = listOf(
            workout("now", "2026-12-15", bench(set(100.0, 5)), row(set(70.0, 8))),
            workout("before", "2026-12-08", bench(set(95.0, 5)), row(set(72.5, 8))),
        )
        val gain = TrainingInsights.topLiftGain(history, LocalDate.parse("2026-12-16"), zone)
        assertNotNull(gain)
        assertEquals("Bench Press", gain!!.exerciseName)
        assertTrue(gain.toE1Rm > gain.fromE1Rm)
    }

    @Test
    fun suggestionsPutTheMostImportantFixFirst() {
        assertTrue(TrainingInsights.suggest("fat_loss", -0.5, 2, 150, 160, 4, 4, emptyList()).startsWith("Log food"))
        assertTrue(TrainingInsights.suggest("fat_loss", -0.5, 6, 150, 160, 2, 4, emptyList()).startsWith("You trained 2 of 4"))
        assertTrue(TrainingInsights.suggest("fat_loss", -0.5, 6, 100, 160, 4, 4, emptyList()).startsWith("Protein averaged"))
        assertTrue(TrainingInsights.suggest("fat_loss", 0.2, 6, 160, 160, 4, 4, emptyList()).contains("Trim"))
        assertTrue(TrainingInsights.suggest("muscle_building", -0.1, 6, 160, 160, 4, 4, emptyList()).contains("Add about 150"))
        assertTrue(TrainingInsights.suggest("muscle_building", 0.2, 6, 160, 160, 4, 4, listOf("hamstrings")).startsWith("Hamstrings"))
        assertEquals("Solid week. Keep the plan as it is.", TrainingInsights.suggest("muscle_building", 0.2, 6, 160, 160, 4, 4, emptyList()))
    }

    @Test
    fun proteinNudgeOnlyWhenUsefully() {
        assertNull(CoachMessages.proteinNudge(0.0, 160, entriesToday = 0)) // nothing synced yet
        assertNull(CoachMessages.proteinNudge(150.0, 160, entriesToday = 3)) // within 90%
        val msg = CoachMessages.proteinNudge(100.0, 160, entriesToday = 3)
        assertNotNull(msg)
        assertTrue(msg!!.startsWith("60g protein left"))
    }

    @Test
    fun postWorkoutProteinIsAQuarterOfTheDayWithinLimits() {
        assertEquals(40, CoachMessages.postWorkoutProteinGrams(160))
        assertEquals(25, CoachMessages.postWorkoutProteinGrams(60))
        assertEquals(50, CoachMessages.postWorkoutProteinGrams(300))
        assertTrue(CoachMessages.postWorkoutFuel(160, 170.0).contains("already hit"))
    }

    @Test
    fun workerSendsProteinNudgeOnceAfterTheChosenHour() = runBlocking {
        val store = LocalStore(app)
        store.saveSettings(AppSettings(proteinNudgeHour = 19, startingBodyWeight = 80.0, weeklyReviewEnabled = false))
        store.saveNutritionLogs(
            listOf(
                NutritionLogEntry(id = "x", dateKey = "2026-12-16", name = "Toast", calories = 300, proteinGrams = 10.0),
            ),
        )
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        CoachNotificationsWorker.run(app, LocalDateTime.parse("2026-12-16T17:30"))
        assertEquals(0, shadowOf(nm).allNotifications.size) // before 19:00

        CoachNotificationsWorker.run(app, LocalDateTime.parse("2026-12-16T19:05"))
        assertEquals(1, shadowOf(nm).allNotifications.size)

        CoachNotificationsWorker.run(app, LocalDateTime.parse("2026-12-16T20:05"))
        assertEquals(1, shadowOf(nm).allNotifications.size) // once a day
    }

    @Test
    fun workerSendsWeeklyReviewOnSundayEvening() = runBlocking {
        val store = LocalStore(app)
        store.saveSettings(AppSettings(proteinNudgeEnabled = false, startingBodyWeight = 80.0))
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        CoachNotificationsWorker.run(app, LocalDateTime.parse("2026-12-19T18:30")) // Saturday
        assertEquals(0, shadowOf(nm).allNotifications.size)
        CoachNotificationsWorker.run(app, LocalDateTime.parse("2026-12-20T18:30")) // Sunday
        assertEquals(1, shadowOf(nm).allNotifications.size)
    }
}
