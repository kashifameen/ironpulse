package com.ironpulse.app.ui.components

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.text.TextPaint
import android.widget.Toast
import androidx.core.content.FileProvider
import com.ironpulse.app.data.ProgressiveOverloadEngine
import com.ironpulse.app.data.TrainingInsights
import com.ironpulse.shared.ActiveExerciseLog
import com.ironpulse.shared.CompletedWorkout
import com.ironpulse.shared.SetType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

data class ShareCardExercise(val name: String, val bestSet: String, val isPr: Boolean)

/** The words on a share card, worked out before any drawing so they can be checked on their own. */
data class ShareCardContent(
    val workoutName: String,
    val dateText: String,
    val durationText: String,
    val volumeText: String,
    val setsText: String,
    val prText: String,
    val exercises: List<ShareCardExercise>,
    /** Exercises left off the card because only [WorkoutShareCard.MAX_EXERCISES] fit. */
    val moreExercises: Int,
)

/** Draws a finished workout as a picture and hands it to the Android share sheet. */
object WorkoutShareCard {
    const val WIDTH = 1080
    const val HEIGHT = 1350
    const val MAX_EXERCISES = 6
    const val DIR = "share_cards"
    /** The card just made plus the one before it, in case another app is still reading that one. */
    const val MAX_KEPT_FILES = 2

    const val COLOR_BACKGROUND = 0xFF090D16.toInt()
    private const val COLOR_GLOW = 0xFF10203F.toInt()
    private const val COLOR_SURFACE = 0xFF131B2E.toInt()
    private const val COLOR_BORDER = 0xFF2D3E63.toInt()
    private const val COLOR_BLUE = 0xFF3B82F6.toInt()
    private const val COLOR_CYAN = 0xFF06B6D4.toInt()
    private const val COLOR_EMERALD = 0xFF10B981.toInt()
    private const val COLOR_PURPLE = 0xFFA855F7.toInt()
    private const val COLOR_GOLD = 0xFFFBBF24.toInt()
    private const val COLOR_TEXT = 0xFFF8FAFC.toInt()
    private const val COLOR_MUTED = 0xFF94A3B8.toInt()

    private const val MARGIN = 72f

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val busy = AtomicBoolean(false)

    fun content(
        workout: CompletedWorkout,
        weightUnit: String,
        zoneId: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.getDefault(),
    ): ShareCardContent {
        val unit = weightUnit.ifBlank { "kg" }
        val listed = workout.exercises.mapNotNull { exerciseLine(it, unit) }
        val minutes = (workout.durationSeconds / 60).coerceAtLeast(0)
        val volume = workout.totalVolume.takeIf { it.isFinite() }?.toLong()?.coerceAtLeast(0L) ?: 0L
        return ShareCardContent(
            workoutName = workout.name.ifBlank { "Workout" },
            dateText = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", locale)
                .format(Instant.ofEpochMilli(workout.finishedAtEpochMs).atZone(zoneId)),
            durationText = if (minutes >= 60) "%dh %02dm".format(Locale.US, minutes / 60, minutes % 60) else "$minutes min",
            volumeText = "${NumberFormat.getIntegerInstance(Locale.US).format(volume)} $unit",
            setsText = workout.completedSets.coerceAtLeast(0).toString(),
            prText = workout.prCount.coerceAtLeast(0).toString(),
            exercises = listed.take(MAX_EXERCISES),
            moreExercises = (listed.size - MAX_EXERCISES).coerceAtLeast(0),
        )
    }

    /** One exercise with its best set: the heaviest estimated one-rep max, warm-ups counted only if that is all there is. */
    private fun exerciseLine(exercise: ActiveExerciseLog, unit: String): ShareCardExercise? {
        val done = exercise.sets.filter { it.completed }
        if (done.isEmpty()) return null
        // Cardio is logged as time and distance; the longest effort is its "best set".
        val cardio = done.filter { TrainingInsights.isCardioSet(it) }
        if (cardio.isNotEmpty()) {
            val longest = cardio.maxWith(compareBy({ it.durationSeconds }, { it.distanceMeters }))
            return ShareCardExercise(
                name = exercise.exerciseName.ifBlank { "Exercise" },
                bestSet = TrainingInsights.cardioLabel(longest, unit),
                isPr = false,
            )
        }
        val candidates = done.filter { it.setType != SetType.WARMUP }.ifEmpty { done }
        val best = candidates.maxWith(
            compareBy({ ProgressiveOverloadEngine.estimate1Rm(it.weight, it.reps) }, { it.weight }, { it.reps }),
        )
        val bestText = if (best.weight > 0.0) {
            "${ProgressiveOverloadEngine.formatWeight(best.weight)} $unit × ${best.reps}"
        } else {
            "${best.reps} reps"
        }
        return ShareCardExercise(
            name = exercise.exerciseName.ifBlank { "Exercise" },
            bestSet = bestText,
            isPr = done.any { it.isPr },
        )
    }

    fun render(
        workout: CompletedWorkout,
        weightUnit: String,
        zoneId: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.getDefault(),
    ): Bitmap = render(content(workout, weightUnit, zoneId, locale))

    fun render(content: ShareCardContent): Bitmap {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val contentWidth = WIDTH - 2 * MARGIN
        val bold = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)

        // Background: flat dark with a soft blue glow fading out from the top.
        canvas.drawColor(COLOR_BACKGROUND)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        fill.shader = LinearGradient(0f, 0f, 0f, 460f, COLOR_GLOW, COLOR_BACKGROUND, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), 460f, fill)
        fill.shader = LinearGradient(
            0f, 0f, WIDTH.toFloat(), 0f,
            intArrayOf(COLOR_BLUE, COLOR_CYAN, COLOR_EMERALD), null, Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), 14f, fill)
        fill.shader = null

        val text = TextPaint(Paint.ANTI_ALIAS_FLAG)

        // App name
        text.typeface = bold
        text.textSize = 40f
        text.letterSpacing = 0.16f
        text.color = COLOR_CYAN
        canvas.drawText("IRONPULSE", MARGIN, 118f, text)
        text.letterSpacing = 0f

        // Workout name, shrunk to fit and cut with an ellipsis if it still does not.
        text.color = COLOR_TEXT
        text.textSize = 84f
        while (text.textSize > 56f && text.measureText(content.workoutName) > contentWidth) text.textSize -= 4f
        canvas.drawText(ellipsize(content.workoutName, text, contentWidth), MARGIN, 236f, text)

        text.typeface = Typeface.DEFAULT
        text.textSize = 36f
        text.color = COLOR_MUTED
        canvas.drawText(ellipsize(content.dateText, text, contentWidth), MARGIN, 300f, text)

        // Four stat tiles, two by two.
        val gap = 24f
        val tileW = (contentWidth - gap) / 2f
        val tileH = 150f
        val tiles = listOf(
            Triple("DURATION", content.durationText, COLOR_CYAN),
            Triple("VOLUME", content.volumeText, COLOR_EMERALD),
            Triple("SETS", content.setsText, COLOR_PURPLE),
            Triple("PRs", content.prText, COLOR_GOLD),
        )
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = COLOR_BORDER
        }
        tiles.forEachIndexed { i, (label, value, color) ->
            val left = MARGIN + (i % 2) * (tileW + gap)
            val top = 356f + (i / 2) * (tileH + gap)
            val rect = RectF(left, top, left + tileW, top + tileH)
            fill.color = COLOR_SURFACE
            canvas.drawRoundRect(rect, 28f, 28f, fill)
            canvas.drawRoundRect(rect, 28f, 28f, stroke)
            text.typeface = bold
            text.textSize = 60f
            text.color = color
            while (text.textSize > 40f && text.measureText(value) > tileW - 64f) text.textSize -= 4f
            canvas.drawText(ellipsize(value, text, tileW - 64f), left + 32f, top + 80f, text)
            text.typeface = Typeface.DEFAULT
            text.textSize = 28f
            text.letterSpacing = 0.1f
            text.color = COLOR_MUTED
            canvas.drawText(label, left + 32f, top + 124f, text)
            text.letterSpacing = 0f
        }

        // Exercises with their best set.
        if (content.exercises.isNotEmpty()) {
            text.typeface = bold
            text.textSize = 28f
            text.letterSpacing = 0.1f
            text.color = COLOR_MUTED
            canvas.drawText("EXERCISES · BEST SET", MARGIN, 752f, text)
            text.letterSpacing = 0f

            val rowH = 70f
            content.exercises.forEachIndexed { i, exercise ->
                val top = 776f + i * rowH
                val baseline = top + 46f
                text.typeface = bold
                text.textSize = 36f
                text.color = if (exercise.isPr) COLOR_GOLD else COLOR_CYAN
                val bestSet = if (exercise.isPr) "★ ${exercise.bestSet}" else exercise.bestSet
                val bestWidth = text.measureText(bestSet)
                canvas.drawText(bestSet, WIDTH - MARGIN - bestWidth, baseline, text)

                text.typeface = Typeface.DEFAULT
                text.color = COLOR_TEXT
                canvas.drawText(ellipsize(exercise.name, text, contentWidth - bestWidth - 32f), MARGIN, baseline, text)

                canvas.drawLine(MARGIN, top + rowH - 1f, WIDTH - MARGIN, top + rowH - 1f, stroke)
            }
            if (content.moreExercises > 0) {
                text.typeface = Typeface.DEFAULT
                text.textSize = 30f
                text.color = COLOR_MUTED
                val more = if (content.moreExercises == 1) "+ 1 more exercise" else "+ ${content.moreExercises} more exercises"
                canvas.drawText(more, MARGIN, 776f + content.exercises.size * rowH + 48f, text)
            }
        }

        text.typeface = Typeface.DEFAULT
        text.textSize = 28f
        text.color = COLOR_MUTED
        val footer = "Tracked with IronPulse"
        canvas.drawText(footer, (WIDTH - text.measureText(footer)) / 2f, 1304f, text)

        return bitmap
    }

    /** [value] cut to fit [maxWidth] at the paint's current size, ending in an ellipsis when cut. */
    internal fun ellipsize(value: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(value) <= maxWidth) return value
        val ellipsis = "…"
        val room = maxWidth - paint.measureText(ellipsis)
        if (room <= 0f) return ""
        var count = paint.breakText(value, true, room, null)
        // Never cut between the two halves of an emoji or other surrogate pair.
        if (count in 1 until value.length && Character.isHighSurrogate(value[count - 1])) count--
        return value.take(count).trimEnd() + ellipsis
    }

    /** Writes the card as a PNG under the cache folder shared through the FileProvider and removes older cards. */
    fun save(context: Context, bitmap: Bitmap, nowMs: Long = System.currentTimeMillis()): File {
        val dir = File(context.cacheDir, DIR)
        if (!dir.isDirectory && !dir.mkdirs()) error("Could not create ${dir.path}")
        val file = File(dir, "ironpulse-workout-$nowMs.png")
        try {
            FileOutputStream(file).use { out ->
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) { "Could not encode the share card" }
            }
        } catch (t: Throwable) {
            file.delete()
            throw t
        }
        prune(dir, file)
        return file
    }

    private fun prune(dir: File, newest: File) {
        val older = dir.listFiles().orEmpty()
            .filter { it.isFile && it != newest }
            .sortedWith(compareByDescending<File> { it.lastModified() }.thenByDescending { it.name })
        older.drop(MAX_KEPT_FILES - 1).forEach { it.delete() }
    }

    fun uriFor(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

    /** Renders and saves the card, then builds the intent that shares it with [text] as the caption. */
    fun buildShareIntent(
        context: Context,
        workout: CompletedWorkout,
        weightUnit: String,
        text: String,
        nowMs: Long = System.currentTimeMillis(),
    ): Intent {
        val bitmap = render(workout, weightUnit)
        val file = try {
            save(context, bitmap, nowMs)
        } finally {
            bitmap.recycle()
        }
        val uri = uriFor(context, file)
        return Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "IronPulse: ${workout.name}")
            putExtra(Intent.EXTRA_TEXT, text)
            // The share sheet reads its preview through the clip, which also carries the read grant.
            clipData = ClipData.newRawUri("IronPulse workout card", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    /**
     * Makes the card off the main thread and opens the share sheet. [context] should be the
     * activity, as it is for the plain-text share.
     */
    fun share(context: Context, workout: CompletedWorkout, weightUnit: String, text: String) {
        if (!busy.compareAndSet(false, true)) return
        val appContext = context.applicationContext ?: context
        scope.launch {
            val intent = runCatching { buildShareIntent(appContext, workout, weightUnit, text) }.getOrNull()
            withContext(Dispatchers.Main) {
                busy.set(false)
                val opened = intent != null && runCatching {
                    context.startActivity(Intent.createChooser(intent, "Share workout card"))
                }.isSuccess
                if (!opened) {
                    runCatching { Toast.makeText(appContext, "Couldn't create the share card", Toast.LENGTH_SHORT).show() }
                }
            }
        }
    }
}
