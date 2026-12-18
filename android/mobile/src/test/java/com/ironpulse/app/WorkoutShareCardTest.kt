package com.ironpulse.app

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.ironpulse.app.ui.components.WorkoutShareCard
import com.ironpulse.shared.ActiveExerciseLog
import com.ironpulse.shared.CompletedWorkout
import com.ironpulse.shared.LoggedSet
import com.ironpulse.shared.SetType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WorkoutShareCardTest {

    private lateinit var app: Application
    private lateinit var cardDir: File

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        cardDir = File(app.cacheDir, "share_cards")
        cardDir.deleteRecursively()
        // FileProvider remembers the cache folder of the first test's app; each test gets a new one.
        val cache = androidx.core.content.FileProvider::class.java.getDeclaredField("sCache")
        cache.isAccessible = true
        (cache.get(null) as MutableMap<*, *>).clear()
    }

    private fun set(n: Int, weight: Double, reps: Int, type: SetType = SetType.NORMAL, pr: Boolean = false, done: Boolean = true) =
        LoggedSet(id = "s$n-$weight-$reps", setNumber = n, setType = type, weight = weight, reps = reps, isPr = pr, completed = done)

    private fun workout(accessories: Int = 5) = CompletedWorkout(
        // Bench, Pull Up and Overhead Press have completed sets, "Skipped" has none, then the accessories.
        id = "wk1",
        name = "Push Day",
        startedAtEpochMs = Instant.parse("2026-03-14T08:55:00Z").toEpochMilli(),
        finishedAtEpochMs = Instant.parse("2026-03-14T10:00:00Z").toEpochMilli(),
        durationSeconds = 65 * 60,
        totalVolume = 12450.75,
        completedSets = 21,
        prCount = 2,
        exercises = listOf(
            ActiveExerciseLog(
                exerciseId = "bench", exerciseName = "Bench Press",
                sets = listOf(
                    set(1, 120.0, 10, type = SetType.WARMUP),
                    set(2, 100.0, 5, pr = true),
                    set(3, 90.0, 8),
                    set(4, 140.0, 1, done = false),
                ),
            ),
            ActiveExerciseLog(exerciseId = "pullup", exerciseName = "Pull Up", sets = listOf(set(1, 0.0, 8), set(2, 0.0, 12))),
            ActiveExerciseLog(exerciseId = "skipped", exerciseName = "Skipped", sets = listOf(set(1, 50.0, 10, done = false))),
            ActiveExerciseLog(exerciseId = "ohp", exerciseName = "Overhead Press", sets = listOf(set(1, 42.5, 6))),
        ) + (1..accessories).map {
            ActiveExerciseLog(exerciseId = "acc$it", exerciseName = "Accessory $it", sets = listOf(set(1, 20.0, 12)))
        },
    )

    @Test
    fun content_listsSixExercisesWithTheirBestSet_andTheHeadlineNumbers() {
        val content = WorkoutShareCard.content(workout(), "kg", zoneId = ZoneOffset.UTC, locale = Locale.US)

        assertEquals("Push Day", content.workoutName)
        assertEquals("Saturday, 14 March 2026", content.dateText)
        assertEquals("1h 05m", content.durationText)
        assertEquals("12,450 kg", content.volumeText)
        assertEquals("21", content.setsText)
        assertEquals("2", content.prText)

        // 8 exercises have completed sets ("Skipped" has none); 6 fit, 2 are counted as "more".
        assertEquals(WorkoutShareCard.MAX_EXERCISES, content.exercises.size)
        assertEquals(2, content.moreExercises)
        assertFalse(content.exercises.any { it.name == "Skipped" })

        // Best set by estimated 1RM: 100 × 5 beats 90 × 8; the heavier warm-up and the unticked single do not count.
        val bench = content.exercises[0]
        assertEquals("Bench Press", bench.name)
        assertEquals("100 kg × 5", bench.bestSet)
        assertTrue(bench.isPr)

        assertEquals("12 reps", content.exercises[1].bestSet)
        assertFalse(content.exercises[1].isPr)
        assertEquals("42.5 kg × 6", content.exercises[2].bestSet)

        val short = WorkoutShareCard.content(workout(accessories = 0).copy(durationSeconds = 45 * 60), "lb", ZoneOffset.UTC, Locale.US)
        assertEquals("45 min", short.durationText)
        assertEquals("12,450 lb", short.volumeText)
        assertEquals(3, short.exercises.size)
        assertEquals(0, short.moreExercises)
    }

    @Test
    fun content_showsCardioAsTimeAndDistanceInsteadOfReps() {
        val run = ActiveExerciseLog(
            exerciseId = "run", exerciseName = "Treadmill Run",
            sets = listOf(
                LoggedSet(id = "c1", setNumber = 1, completed = true, durationSeconds = 600, distanceMeters = 2000.0),
                LoggedSet(id = "c2", setNumber = 2, completed = true, durationSeconds = 1500, distanceMeters = 5000.0),
            ),
        )
        val wk = workout().copy(exercises = listOf(run))

        val km = WorkoutShareCard.content(wk, "kg", zoneId = ZoneOffset.UTC, locale = Locale.US).exercises.single()
        assertEquals("Treadmill Run", km.name)
        assertEquals("25 min · 5 km · 5:00 /km", km.bestSet)
        assertFalse(km.isPr)

        val miles = WorkoutShareCard.content(wk, "lb", zoneId = ZoneOffset.UTC, locale = Locale.US).exercises.single()
        assertTrue(miles.bestSet, miles.bestSet.startsWith("25 min · 3.11 mi"))
    }

    @Test
    fun render_drawsAPortraitCardOnTheDarkBackground() {
        val bitmap = WorkoutShareCard.render(workout(), "kg")

        assertEquals(1080, bitmap.width)
        assertEquals(1350, bitmap.height)
        assertEquals(Bitmap.Config.ARGB_8888, bitmap.config)
        // Bottom corner is plain background; the accent bar, a stat tile and the title text are not.
        assertEquals(WorkoutShareCard.COLOR_BACKGROUND, bitmap.getPixel(4, 1345))
        assertNotEquals(WorkoutShareCard.COLOR_BACKGROUND, bitmap.getPixel(540, 6))
        assertNotEquals(WorkoutShareCard.COLOR_BACKGROUND, bitmap.getPixel(120, 380))
        val titleBand = IntArray(936 * 70).also { bitmap.getPixels(it, 0, 936, 72, 172, 936, 70) }
        assertTrue("The workout name should be drawn", titleBand.any { it == 0xFFF8FAFC.toInt() })

        // A name too long for the card is cut short instead of running off the right edge.
        val long = WorkoutShareCard.render(workout().copy(name = "Push Day — Chest, Shoulders & Triceps Hypertrophy Block"), "kg")
        val rightMargin = IntArray(60 * 70).also { long.getPixels(it, 0, 60, 1014, 172, 60, 70) }
        assertFalse(rightMargin.any { it == 0xFFF8FAFC.toInt() })

        // An empty workout still renders.
        val empty = WorkoutShareCard.render(workout().copy(name = "", exercises = emptyList()), "")
        assertEquals(1080, empty.width)
        assertEquals(1350, empty.height)
    }

    @Test
    fun ellipsize_cutsTextToTheWidthItIsGiven() {
        val paint = Paint().apply { textSize = 36f }
        val name = "Incline Dumbbell Press with a very long descriptive name 💪💪💪💪💪💪💪💪"

        assertEquals("Bench Press", WorkoutShareCard.ellipsize("Bench Press", paint, 600f))
        for (width in listOf(600f, 601.5f, 640f, 700f, 1000f)) {
            val cut = WorkoutShareCard.ellipsize(name, paint, width)
            assertTrue(cut.endsWith("…"))
            assertTrue(cut.length < name.length)
            assertTrue("\"$cut\" should fit in $width", paint.measureText(cut) <= width)
            assertFalse("An emoji must not be cut in half", Character.isHighSurrogate(cut[cut.length - 2]))
        }
        assertEquals("", WorkoutShareCard.ellipsize(name, paint, 2f))
    }

    @Test
    fun save_writesAPngInTheShareFolder_andPrunesOlderCards() {
        val bitmap = WorkoutShareCard.render(workout(), "kg")

        val first = WorkoutShareCard.save(app, bitmap, nowMs = 1_000L)
        assertEquals(cardDir.canonicalPath, first.parentFile!!.canonicalPath)
        assertEquals("ironpulse-workout-1000.png", first.name)
        val header = first.inputStream().use { it.readNBytes(8) }
        assertEquals(
            listOf(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A),
            header.map { it.toInt() and 0xFF },
        )
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(first.path, bounds)
        assertEquals(1080, bounds.outWidth)
        assertEquals(1350, bounds.outHeight)

        // A stray old file and three more cards: only the newest two stay.
        File(cardDir, "leftover.png").apply { writeText("old"); setLastModified(1L) }
        first.setLastModified(1_000L)
        val second = WorkoutShareCard.save(app, bitmap, nowMs = 2_000L).also { it.setLastModified(2_000L) }
        val third = WorkoutShareCard.save(app, bitmap, nowMs = 3_000L).also { it.setLastModified(3_000L) }
        val fourth = WorkoutShareCard.save(app, bitmap, nowMs = 4_000L)

        assertEquals(
            setOf(third.name, fourth.name),
            cardDir.listFiles().orEmpty().map { it.name }.toSet(),
        )
        assertFalse(first.exists())
        assertFalse(second.exists())
        assertEquals(WorkoutShareCard.MAX_KEPT_FILES, cardDir.listFiles().orEmpty().size)
    }

    @Test
    fun shareIntent_sendsThePngThroughTheFileProviderWithTheTextAsCaption() {
        val intent = WorkoutShareCard.buildShareIntent(app, workout(), "kg", text = "💪 Push Day — IronPulse", nowMs = 5_000L)

        assertEquals(Intent.ACTION_SEND, intent.action)
        assertEquals("image/png", intent.type)
        assertEquals("💪 Push Day — IronPulse", intent.getStringExtra(Intent.EXTRA_TEXT))
        assertEquals("IronPulse: Push Day", intent.getStringExtra(Intent.EXTRA_SUBJECT))
        assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)

        @Suppress("DEPRECATION")
        val uri = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
        assertNotNull(uri)
        assertEquals("content", uri!!.scheme)
        assertEquals("${app.packageName}.fileprovider", uri.authority)
        assertEquals("/share_cards/ironpulse-workout-5000.png", uri.path)
        assertEquals(uri, intent.clipData?.getItemAt(0)?.uri)
        assertTrue(File(cardDir, "ironpulse-workout-5000.png").length() > 0L)

        // The receiving app reads the picture through the provider.
        val bytes = app.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
        assertEquals(File(cardDir, "ironpulse-workout-5000.png").length(), bytes.size.toLong())
    }
}
