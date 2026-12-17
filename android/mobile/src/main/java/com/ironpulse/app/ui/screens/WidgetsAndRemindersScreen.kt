package com.ironpulse.app.ui.screens

import android.appwidget.AppWidgetProvider
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ironpulse.app.IronPulseViewModel
import com.ironpulse.app.ui.theme.AmberSecondary
import com.ironpulse.app.ui.theme.BgDark
import com.ironpulse.app.ui.theme.BorderSubtle
import com.ironpulse.app.ui.theme.CoralPrimary
import com.ironpulse.app.ui.theme.CyanAccent
import com.ironpulse.app.ui.theme.ElectricBlue
import com.ironpulse.app.ui.theme.EmeraldPr
import com.ironpulse.app.ui.theme.FitbitGradient
import com.ironpulse.app.ui.theme.PurpleAccent
import com.ironpulse.app.ui.theme.SunsetOrange
import com.ironpulse.app.ui.theme.SurfaceDark
import com.ironpulse.app.ui.theme.SurfaceElevated
import com.ironpulse.app.ui.theme.TealBright
import com.ironpulse.app.ui.theme.TextMuted
import com.ironpulse.app.ui.theme.TextPrimary
import com.ironpulse.app.widget.BiometricsWidgetProvider
import com.ironpulse.app.widget.HabitsWidgetProvider
import com.ironpulse.app.widget.IronPulseWidgetUpdater
import com.ironpulse.app.widget.MacrosWorkoutWidgetProvider
import com.ironpulse.app.widget.PinWidgetResult
import com.ironpulse.app.widget.QuickLogWidgetProvider
import com.ironpulse.app.widget.TrainingWidgetDataBuilder
import com.ironpulse.app.widget.TrainingWidgetProvider
import com.ironpulse.app.widget.WaterWidgetProvider
import com.ironpulse.shared.CustomDailyReminder
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt

private data class ReminderPreset(
    val key: String,
    val emoji: String,
    val title: String,
)

private val QUICK_ADD_REMINDER_PRESETS = listOf(
    ReminderPreset(key = "water", emoji = "💧", title = "Drink Water"),
    ReminderPreset(key = "creatine", emoji = "⚡", title = "Creatine 5g"),
    ReminderPreset(key = "protein_shake", emoji = "🥤", title = "Protein Shake"),
    ReminderPreset(key = "post_workout_meal", emoji = "🍗", title = "Post-Workout Meal"),
    ReminderPreset(key = "steps", emoji = "👟", title = "10,000 Steps"),
    ReminderPreset(key = "evening_walk", emoji = "🌙", title = "Evening Walk"),
    ReminderPreset(key = "vitamins", emoji = "💊", title = "Vitamins / Magnesium"),
    ReminderPreset(key = "stretch", emoji = "🧘", title = "Stretch 10 min"),
)

private val CUSTOM_REMINDER_EMOJIS = listOf(
    "✅", "💧", "⚡", "🥤", "🍗", "👟", "💊", "🏋️", "🌙", "🧘", "🕌",
)

private val WATER_GOAL_OPTIONS = listOf(
    2500 to "2.5L",
    3000 to "3L",
    3500 to "3.5L",
    4000 to "4L",
)

private val STEP_GOAL_OPTIONS = listOf(
    8_000 to "8k",
    10_000 to "10k",
    12_000 to "12k",
    15_000 to "15k",
)

private enum class FeedbackTone {
    SUCCESS,
    INFO,
    ERROR,
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WidgetsAndRemindersScreen(
    vm: IronPulseViewModel,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // Collect all reactive ViewModel flows so widget previews & reminder rows recompose live
    val settings by vm.settings.collectAsState()
    val fitbitSnapshot by vm.fitbitSnapshot.collectAsState()
    val dailyReminders by vm.dailyReminders.collectAsState()
    val biometricsSyncing by vm.biometricsSyncing.collectAsState()
    val biometricsSyncStatus by vm.biometricsSyncStatus.collectAsState()
    val workout by vm.workout.collectAsState()
    val history by vm.history.collectAsState()
    val nutritionLogs by vm.nutritionLogs.collectAsState()
    val measurements by vm.measurements.collectAsState()
    val activePlan by vm.activePlan.collectAsState()

    var pinRefreshTick by remember { mutableIntStateOf(0) }
    var waterPinnedCount by remember { mutableIntStateOf(safePinnedCount(context, WaterWidgetProvider::class.java)) }
    var quickLogPinnedCount by remember { mutableIntStateOf(safePinnedCount(context, QuickLogWidgetProvider::class.java)) }
    var macrosPinnedCount by remember { mutableIntStateOf(safePinnedCount(context, MacrosWorkoutWidgetProvider::class.java)) }
    var trainingPinnedCount by remember { mutableIntStateOf(safePinnedCount(context, TrainingWidgetProvider::class.java)) }
    var habitsPinnedCount by remember { mutableIntStateOf(safePinnedCount(context, HabitsWidgetProvider::class.java)) }
    var biometricsPinnedCount by remember { mutableIntStateOf(safePinnedCount(context, BiometricsWidgetProvider::class.java)) }

    var feedbackBanner by remember { mutableStateOf<Pair<String, FeedbackTone>?>(null) }

    // Custom reminder creator state (shown inline by default)
    var showCreator by remember { mutableStateOf(true) }
    var draftEmoji by remember { mutableStateOf("✅") }
    var draftTitle by remember { mutableStateOf("") }
    var draftNotifyEnabled by remember { mutableStateOf(false) }
    var draftNotifyHour by remember { mutableIntStateOf(9) }
    var draftNotifyMinute by remember { mutableIntStateOf(0) }

    val isPinSupported = remember(context) {
        runCatching { IronPulseWidgetUpdater.isPinSupported(context) }.getOrDefault(false)
    }

    // Recompute pinned widget counts whenever user returns from launcher dialog or triggers refresh
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                pinRefreshTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(pinRefreshTick) {
        waterPinnedCount = safePinnedCount(context, WaterWidgetProvider::class.java)
        quickLogPinnedCount = safePinnedCount(context, QuickLogWidgetProvider::class.java)
        macrosPinnedCount = safePinnedCount(context, MacrosWorkoutWidgetProvider::class.java)
        trainingPinnedCount = safePinnedCount(context, TrainingWidgetProvider::class.java)
        habitsPinnedCount = safePinnedCount(context, HabitsWidgetProvider::class.java)
        biometricsPinnedCount = safePinnedCount(context, BiometricsWidgetProvider::class.java)
    }

    val todayDate = remember(pinRefreshTick) { LocalDate.now() }
    val todayDateStr = todayDate.toString()

    val macroTargets = remember(settings, measurements, workout.isActive, activePlan, history, fitbitSnapshot) {
        vm.dailyMacroTargets()
    }
    val todayMacros = remember(nutritionLogs) { vm.todayMacroSummary() }
    val todayWaterMl = remember(settings.dailyWaterMlByDate) { vm.todayWaterMl() }

    val todayCompletedWorkout = remember(history, todayDate) {
        val zone = ZoneId.systemDefault()
        history
            .filter { wk ->
                wk.finishedAtEpochMs > 0L &&
                    Instant.ofEpochMilli(wk.finishedAtEpochMs).atZone(zone).toLocalDate() == todayDate
            }
            .maxByOrNull { it.finishedAtEpochMs }
    }

    val sortedReminders = remember(dailyReminders) {
        dailyReminders.sortedBy { it.sortOrder }
    }
    val enabledReminders = remember(sortedReminders) {
        sortedReminders.filter { it.enabled }
    }
    val doneRemindersCount = remember(enabledReminders, todayDateStr) {
        enabledReminders.count { it.isCompletedOn(todayDateStr) }
    }
    val existingPresetKeys = remember(dailyReminders) {
        dailyReminders.mapNotNull { it.presetKey }.toSet()
    }

    fun requestPin(providerClass: Class<out AppWidgetProvider>, widgetTitle: String) {
        val result = runCatching {
            IronPulseWidgetUpdater.requestPinWidget(context, providerClass)
        }.getOrElse { err ->
            PinWidgetResult.Error(err.message ?: "Unable to request widget pin")
        }
        val (message, tone) = when (result) {
            is PinWidgetResult.Requested ->
                "Confirm \"$widgetTitle\" in launcher dialog to place it on your home screen." to FeedbackTone.SUCCESS
            is PinWidgetResult.UnsupportedLauncher ->
                "Your launcher doesn't support 1-tap pinning. Long-press your home screen → Widgets → IronPulse to add \"$widgetTitle\"." to FeedbackTone.INFO
            is PinWidgetResult.Error ->
                result.message.ifBlank { "Could not add widget." } to FeedbackTone.ERROR
        }
        feedbackBanner = message to tone
        runCatching {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
        pinRefreshTick++
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgDark)
            .testTag("widgets_studio_screen"),
    ) {
        // Sticky Top Banner
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(SurfaceDark)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "HOME SCREEN WIDGETS & REMINDERS",
                    color = CyanAccent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "Pin live tiles & build your daily habit checklist",
                    color = TextMuted,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            OutlinedButton(
                onClick = {
                    runCatching { IronPulseWidgetUpdater.refreshAll(context) }
                    pinRefreshTick++
                    feedbackBanner = "Refreshed all pinned IronPulse home screen widgets." to FeedbackTone.SUCCESS
                },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.height(34.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = null,
                    tint = CyanAccent,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "Refresh All",
                    color = TextPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.width(4.dp))
            IconButton(
                onClick = onClose,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close",
                    tint = TextPrimary,
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(BorderSubtle),
        )

        // Scrollable Studio Body
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Launcher 1-tap pinning support hint
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (isPinSupported) EmeraldPr.copy(alpha = 0.12f)
                        else AmberSecondary.copy(alpha = 0.12f),
                    )
                    .border(
                        width = 1.dp,
                        color = if (isPinSupported) EmeraldPr.copy(alpha = 0.45f)
                        else AmberSecondary.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(12.dp),
                    )
                    .padding(horizontal = 12.dp, vertical = 9.dp),
            ) {
                Text(
                    text = if (isPinSupported) {
                        "✓ Launcher supports 1-tap pinning — tap \"+ Add Widget\" on any card below."
                    } else {
                        "Tip: Long-press your home screen → Widgets → IronPulse to add any widget below."
                    },
                    color = if (isPinSupported) EmeraldPr else AmberSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 17.sp,
                )
            }

            // Pin / Refresh Result Feedback Banner
            feedbackBanner?.let { (message, tone) ->
                val bannerColor = when (tone) {
                    FeedbackTone.SUCCESS -> EmeraldPr
                    FeedbackTone.INFO -> AmberSecondary
                    FeedbackTone.ERROR -> CoralPrimary
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(bannerColor.copy(alpha = 0.16f))
                        .border(1.dp, bannerColor.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = message,
                        color = TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        lineHeight = 17.sp,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = { feedbackBanner = null },
                        modifier = Modifier.size(28.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Dismiss message",
                            tint = bannerColor,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }

            // ==================== SECTION 1: 4 INTERACTIVE WIDGET CARDS ====================
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "SECTION 1 • INTERACTIVE HOME SCREEN WIDGETS",
                    color = CyanAccent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.6.sp,
                )
                Text(
                    text = "Live preview from your IronPulse data",
                    color = TextMuted,
                    fontSize = 12.sp,
                )
            }

            // 0. Quick Log Food Widget Card
            WidgetStudioCard(
                title = "⚡ Quick Log Food Widget",
                subtitle = "Log a starred food or usual meal with one tap, with undo",
                accentColor = EmeraldPr,
                pinnedCount = quickLogPinnedCount,
                addButtonTag = "pin_quick_log_widget_btn",
                onAddWidget = { requestPin(QuickLogWidgetProvider::class.java, "Quick Log Food") },
            ) {
                Text(
                    text = "Shows your first four starred foods and usual meals. Star foods from the food search to fill it.",
                    color = TextMuted,
                    fontSize = 12.sp,
                )
            }

            // 1. Water Intake Widget Card
            val waterTargetMl = macroTargets.waterTargetMl.coerceAtLeast(1)
            val waterPct = ((todayWaterMl.toFloat() / waterTargetMl.toFloat()) * 100f).roundToInt()
            val waterProgress = (todayWaterMl.toFloat() / waterTargetMl.toFloat()).coerceIn(0f, 1f)
            WidgetStudioCard(
                title = "💧 Water Intake Widget",
                subtitle = "Log +250ml, +500ml, or +1L directly from your home screen",
                accentColor = CyanAccent,
                pinnedCount = waterPinnedCount,
                addButtonTag = "pin_water_widget_btn",
                onAddWidget = { requestPin(WaterWidgetProvider::class.java, "Water Intake") },
            ) {
                // Live dark widget preview box
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(SurfaceElevated)
                        .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${formatNumber(todayWaterMl)} / ${formatNumber(waterTargetMl)} ml",
                            color = TextPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                        Text(
                            text = "$waterPct%",
                            color = if (waterPct >= 100) EmeraldPr else CyanAccent,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                    }
                    LinearProgressIndicator(
                        progress = { waterProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = if (waterPct >= 100) EmeraldPr else CyanAccent,
                        trackColor = BgDark,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf("+250ml", "+500ml", "+1L").forEach { label ->
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(CyanAccent.copy(alpha = 0.16f))
                                    .border(1.dp, CyanAccent.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                                    .padding(vertical = 6.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = label,
                                    color = CyanAccent,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                )
                            }
                        }
                    }
                }

                // Quick Water Goal chips
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Daily Water Goal (${formatLiters(settings.waterGoalMl)})",
                        color = TextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        WATER_GOAL_OPTIONS.forEach { (goalMl, label) ->
                            val selected = settings.waterGoalMl == goalMl
                            FilterChip(
                                selected = selected,
                                onClick = { vm.updateSettings { it.copy(waterGoalMl = goalMl) } },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = CyanAccent.copy(alpha = 0.25f),
                                    selectedLabelColor = Color.White,
                                ),
                                label = {
                                    Text(
                                        text = label,
                                        fontSize = 12.sp,
                                        fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium,
                                    )
                                },
                            )
                        }
                    }
                }
            }

            // 2. Macros & Workout Today Widget Card
            val calTarget = macroTargets.targetCalories.coerceAtLeast(1)
            val calProgress = (todayMacros.calories.toFloat() / calTarget.toFloat()).coerceIn(0f, 1f)
            val calDelta = calTarget - todayMacros.calories
            val workoutStatusText = when {
                workout.isActive ->
                    "● Live: ${workout.workoutName.ifBlank { "Active Workout" }} (${workout.completedSetsCount} sets)"
                todayCompletedWorkout != null ->
                    "✓ Workout Done Today: ${todayCompletedWorkout.name} (${todayCompletedWorkout.completedSets} sets)"
                else ->
                    "○ No workout completed yet today"
            }
            val workoutStatusColor = if (workout.isActive || todayCompletedWorkout != null) EmeraldPr else TextMuted

            WidgetStudioCard(
                title = "🔥 Macros & Workout Today",
                subtitle = "Calories, P/C/F targets, today's workout badge & 1-tap barcode scan",
                accentColor = SunsetOrange,
                pinnedCount = macrosPinnedCount,
                addButtonTag = "pin_macros_widget_btn",
                onAddWidget = { requestPin(MacrosWorkoutWidgetProvider::class.java, "Macros & Workout Today") },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(SurfaceElevated)
                        .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${formatNumber(todayMacros.calories)} / ${formatNumber(calTarget)} kcal",
                            color = TextPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                        Text(
                            text = if (calDelta >= 0) "${formatNumber(calDelta)} left" else "${formatNumber(-calDelta)} over",
                            color = if (calDelta >= 0) SunsetOrange else CoralPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    LinearProgressIndicator(
                        progress = { calProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = SunsetOrange,
                        trackColor = BgDark,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        WidgetMiniMetric(
                            label = "Protein",
                            value = "${todayMacros.proteinGrams.roundToInt()} / ${macroTargets.targetProteinGrams}g",
                            color = EmeraldPr,
                        )
                        WidgetMiniMetric(
                            label = "Carbs",
                            value = "${todayMacros.carbsGrams.roundToInt()} / ${macroTargets.targetCarbsGrams}g",
                            color = CyanAccent,
                        )
                        WidgetMiniMetric(
                            label = "Fat",
                            value = "${todayMacros.fatGrams.roundToInt()} / ${macroTargets.targetFatGrams}g",
                            color = AmberSecondary,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(BgDark.copy(alpha = 0.7f))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = workoutStatusText,
                            color = workoutStatusColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf("📷 Scan", "🏋 Workout", "↻ Refresh").forEach { label ->
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(SunsetOrange.copy(alpha = 0.14f))
                                    .border(1.dp, SunsetOrange.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                                    .padding(vertical = 5.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = label,
                                    color = SunsetOrange,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            }

            // Training Today Widget Card
            val trainingData = remember(history, settings.weeklyWorkoutGoal, activePlan, workout.isActive, workout.workoutName, workout.completedSetsCount, todayDate) {
                TrainingWidgetDataBuilder.build(
                    history = history,
                    weeklyGoal = settings.weeklyWorkoutGoal,
                    activePlan = activePlan,
                    activeWorkout = if (workout.isActive) {
                        com.ironpulse.app.data.ActiveWorkoutBadge(true, workout.workoutName, workout.completedSetsCount)
                    } else null,
                    today = todayDate,
                )
            }
            WidgetStudioCard(
                title = "🏋 Training Today Widget",
                subtitle = "Week streak, workouts this week, today's routine and a Start button",
                accentColor = CyanAccent,
                pinnedCount = trainingPinnedCount,
                addButtonTag = "pin_training_widget_btn",
                onAddWidget = { requestPin(TrainingWidgetProvider::class.java, "Training Today") },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(SurfaceElevated)
                        .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = trainingData.weekText,
                            color = if (trainingData.weekGoalReached) EmeraldPr else TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                        Text(
                            text = trainingData.streakText,
                            color = if (trainingData.hasStreak) SunsetOrange else TextMuted,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    LinearProgressIndicator(
                        progress = { trainingData.weekProgressPercent / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = EmeraldPr,
                        trackColor = BgDark,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = trainingData.headlineText,
                                color = TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = trainingData.detailText,
                                color = TextMuted,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(CyanAccent.copy(alpha = 0.14f))
                                .border(1.dp, CyanAccent.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 14.dp, vertical = 5.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = trainingData.buttonText,
                                color = CyanAccent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }

            // 3. Daily Reminders & Habits Widget Card
            val habitsProgress = if (enabledReminders.isEmpty()) 0f
            else (doneRemindersCount.toFloat() / enabledReminders.size.toFloat()).coerceIn(0f, 1f)

            WidgetStudioCard(
                title = "✅ Daily Reminders & Habits",
                subtitle = "Tap any habit directly on your home screen to check it off",
                accentColor = EmeraldPr,
                pinnedCount = habitsPinnedCount,
                addButtonTag = "pin_habits_widget_btn",
                onAddWidget = { requestPin(HabitsWidgetProvider::class.java, "Daily Reminders & Habits") },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(SurfaceElevated)
                        .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "$doneRemindersCount / ${enabledReminders.size} done",
                            color = if (enabledReminders.isNotEmpty() && doneRemindersCount == enabledReminders.size) EmeraldPr else TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                        Text(
                            text = "Today • $todayDateStr",
                            color = TextMuted,
                            fontSize = 11.sp,
                        )
                    }
                    LinearProgressIndicator(
                        progress = { habitsProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = EmeraldPr,
                        trackColor = BgDark,
                    )
                    if (enabledReminders.isEmpty()) {
                        Text(
                            text = "No enabled reminders yet — add presets or custom habits below.",
                            color = TextMuted,
                            fontSize = 12.sp,
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            enabledReminders.take(4).forEach { r ->
                                val done = r.isCompletedOn(todayDateStr)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = if (done) "☑" else "☐",
                                        color = if (done) EmeraldPr else TextMuted,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = "${r.emoji} ${r.title}",
                                        color = if (done) TextMuted else TextPrimary,
                                        fontSize = 12.sp,
                                        textDecoration = if (done) TextDecoration.LineThrough else TextDecoration.None,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (enabledReminders.size > 4) {
                                Text(
                                    text = "+${enabledReminders.size - 4} more active habits",
                                    color = CyanAccent,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            }

            // 4. Watch & Fitbit Air Metrics Widget Card
            val effectiveSteps = listOfNotNull(fitbitSnapshot?.steps, fitbitSnapshot?.watchSteps).maxOrNull()
            val effectiveHr = fitbitSnapshot?.liveHeartRate
                ?: fitbitSnapshot?.watchHeartRate
                ?: fitbitSnapshot?.restingHeartRate
            val activeCalBurned = fitbitSnapshot?.activeCaloriesBurned ?: fitbitSnapshot?.caloriesBurned
            val sleepHours = fitbitSnapshot?.sleepHours
            val readinessScore = fitbitSnapshot?.readinessScore
            val stepGoal = settings.dailyStepGoal.coerceAtLeast(1)
            val stepsProgress = ((effectiveSteps ?: 0).toFloat() / stepGoal.toFloat()).coerceIn(0f, 1f)

            WidgetStudioCard(
                title = "❤️ Watch & Fitbit Air Metrics",
                subtitle = "Live Steps, Heart Rate, Active kcal, Sleep & Readiness with 1-tap Sync",
                accentColor = TealBright,
                topBarBrush = FitbitGradient,
                pinnedCount = biometricsPinnedCount,
                addButtonTag = "pin_biometrics_widget_btn",
                onAddWidget = { requestPin(BiometricsWidgetProvider::class.java, "Watch & Fitbit Air Metrics") },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(SurfaceElevated)
                        .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${effectiveSteps?.let { formatNumber(it) } ?: "—"} / ${formatNumber(stepGoal)} steps",
                                color = TextPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.ExtraBold,
                            )
                            Text(
                                text = fitbitSnapshot?.sourceLabel?.takeIf { it.isNotBlank() }
                                    ?: "Connect Watch, Health Connect, or Fitbit Air",
                                color = TealBright,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(
                            onClick = { vm.syncAllBiometricsNow() },
                            enabled = !biometricsSyncing,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.height(34.dp),
                        ) {
                            if (biometricsSyncing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                    color = TealBright,
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Syncing…", color = TealBright, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            } else {
                                Text("↻ Sync", color = TealBright, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }

                    LinearProgressIndicator(
                        progress = { stepsProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = if (stepsProgress >= 1f) EmeraldPr else TealBright,
                        trackColor = BgDark,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        WidgetMiniMetric(
                            label = "HR",
                            value = effectiveHr?.let { "$it bpm" } ?: "—",
                            color = CoralPrimary,
                        )
                        WidgetMiniMetric(
                            label = "Active",
                            value = activeCalBurned?.let { "${formatNumber(it)} kcal" } ?: "—",
                            color = SunsetOrange,
                        )
                        WidgetMiniMetric(
                            label = "Sleep",
                            value = sleepHours?.let { "${"%.1f".format(Locale.US, it)}h" } ?: "—",
                            color = ElectricBlue,
                        )
                        WidgetMiniMetric(
                            label = "Readiness",
                            value = readinessScore?.let { "$it/100" } ?: "—",
                            color = when {
                                readinessScore == null -> TextMuted
                                readinessScore >= 78 -> EmeraldPr
                                readinessScore >= 60 -> AmberSecondary
                                else -> CoralPrimary
                            },
                        )
                    }

                    biometricsSyncStatus?.takeIf { it.isNotBlank() }?.let { status ->
                        Text(
                            text = status,
                            color = CyanAccent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }

                // Quick Step Goal chips
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Daily Step Goal (${formatNumber(settings.dailyStepGoal)} steps)",
                        color = TextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        STEP_GOAL_OPTIONS.forEach { (goalSteps, label) ->
                            val selected = settings.dailyStepGoal == goalSteps
                            FilterChip(
                                selected = selected,
                                onClick = { vm.updateSettings { it.copy(dailyStepGoal = goalSteps) } },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = TealBright.copy(alpha = 0.25f),
                                    selectedLabelColor = Color.White,
                                ),
                                label = {
                                    Text(
                                        text = label,
                                        fontSize = 12.sp,
                                        fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium,
                                    )
                                },
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(4.dp))

            // ==================== SECTION 2: CREATE & MANAGE YOUR REMINDERS ====================
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "SECTION 2 • CREATE & MANAGE YOUR REMINDERS",
                    color = PurpleAccent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.6.sp,
                )
                Text(
                    text = "Changes immediately sync with your Home Screen Habits Widget",
                    color = TextMuted,
                    fontSize = 12.sp,
                )
            }

            // Quick Add Presets horizontal LazyRow
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Quick Add Presets",
                    color = TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    items(QUICK_ADD_REMINDER_PRESETS, key = { it.key }) { preset ->
                        val alreadyAdded = preset.key in existingPresetKeys
                        FilterChip(
                            selected = alreadyAdded,
                            onClick = {
                                if (!alreadyAdded) {
                                    vm.addCustomReminder(
                                        title = preset.title,
                                        emoji = preset.emoji,
                                        notifyEnabled = false,
                                        notifyHour = 9,
                                        notifyMinute = 0,
                                        presetKey = preset.key,
                                    )
                                }
                            },
                            modifier = Modifier.alpha(if (alreadyAdded) 0.55f else 1f),
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = SurfaceDark,
                                labelColor = TextPrimary,
                                selectedContainerColor = SurfaceElevated,
                                selectedLabelColor = TextMuted,
                            ),
                            label = {
                                Text(
                                    text = if (alreadyAdded) "✓ ${preset.emoji} ${preset.title}" else "${preset.emoji} ${preset.title}",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            },
                        )
                    }
                }
            }

            // "+ Create Custom Reminder" toggle button
            Button(
                onClick = { showCreator = !showCreator },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (showCreator) SurfaceElevated else PurpleAccent,
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp),
            ) {
                if (showCreator) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    text = if (showCreator) "Hide Custom Reminder Form" else "+ Create Custom Reminder",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }

            // Inline Custom Reminder Creator Card
            if (showCreator) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, PurpleAccent.copy(alpha = 0.55f), RoundedCornerShape(16.dp)),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "New Custom Daily Reminder",
                            color = PurpleAccent,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )

                        // Emoji picker chips
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Choose Icon",
                                color = TextMuted,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                CUSTOM_REMINDER_EMOJIS.forEach { emoji ->
                                    val isSelected = draftEmoji == emoji
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(
                                                if (isSelected) PurpleAccent.copy(alpha = 0.3f)
                                                else SurfaceElevated,
                                            )
                                            .border(
                                                width = if (isSelected) 1.5.dp else 1.dp,
                                                color = if (isSelected) PurpleAccent else BorderSubtle,
                                                shape = RoundedCornerShape(10.dp),
                                            )
                                            .clickable { draftEmoji = emoji },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(text = emoji, fontSize = 18.sp)
                                    }
                                }
                            }
                        }

                        // Title input
                        OutlinedTextField(
                            value = draftTitle,
                            onValueChange = { draftTitle = it },
                            label = { Text("Reminder title") },
                            placeholder = { Text("e.g., Take Omega-3, 15 min mobility") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("custom_reminder_title_input"),
                        )

                        // Optional Daily Notification Switch + Hour/Minute steppers
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Daily Notification",
                                    color = TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = if (draftNotifyEnabled) {
                                        "Alert daily at ${formatHourMinute(draftNotifyHour, draftNotifyMinute)} (skipped if already done)"
                                    } else {
                                        "Show on widget checklist without notification"
                                    },
                                    color = if (draftNotifyEnabled) CyanAccent else TextMuted,
                                    fontSize = 11.sp,
                                )
                            }
                            Switch(
                                checked = draftNotifyEnabled,
                                onCheckedChange = { draftNotifyEnabled = it },
                            )
                        }

                        if (draftNotifyEnabled) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                TimeStepperBox(
                                    label = "Hour",
                                    valueText = "%02d".format(Locale.US, draftNotifyHour),
                                    onDecrement = { draftNotifyHour = (draftNotifyHour + 23) % 24 },
                                    onIncrement = { draftNotifyHour = (draftNotifyHour + 1) % 24 },
                                    modifier = Modifier.weight(1f),
                                )
                                TimeStepperBox(
                                    label = "Minute",
                                    valueText = "%02d".format(Locale.US, draftNotifyMinute),
                                    onDecrement = { draftNotifyMinute = (draftNotifyMinute + 55) % 60 },
                                    onIncrement = { draftNotifyMinute = (draftNotifyMinute + 5) % 60 },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }

                        // Save Button
                        Button(
                            onClick = {
                                val trimmed = draftTitle.trim()
                                if (trimmed.isNotBlank()) {
                                    vm.addCustomReminder(
                                        title = trimmed,
                                        emoji = draftEmoji,
                                        notifyEnabled = draftNotifyEnabled,
                                        notifyHour = draftNotifyHour,
                                        notifyMinute = draftNotifyMinute,
                                    )
                                    draftTitle = ""
                                    draftEmoji = "✅"
                                    draftNotifyEnabled = false
                                    draftNotifyHour = 9
                                    draftNotifyMinute = 0
                                }
                            },
                            enabled = draftTitle.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldPr),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                                .testTag("add_custom_reminder_btn"),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                tint = Color.Black,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Save Reminder",
                                color = Color.Black,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                            )
                        }
                    }
                }
            }

            // Active Reminders List
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Active Reminders (${sortedReminders.size})",
                    color = TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )
                if (enabledReminders.isNotEmpty()) {
                    Text(
                        text = "$doneRemindersCount / ${enabledReminders.size} done today",
                        color = EmeraldPr,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            if (sortedReminders.isEmpty()) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp)),
                ) {
                    Text(
                        text = "No daily reminders yet. Tap any Quick Add preset above or click \"+ Create Custom Reminder\" to build your checklist!",
                        color = TextMuted,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    sortedReminders.forEachIndexed { index, reminder ->
                        ActiveReminderRow(
                            reminder = reminder,
                            isDoneToday = reminder.isCompletedOn(todayDateStr),
                            canMoveUp = index > 0,
                            canMoveDown = index < sortedReminders.lastIndex,
                            onToggleDone = { vm.toggleDailyReminder(reminder.id) },
                            onToggleNotify = {
                                vm.updateCustomReminder(reminder.copy(notifyEnabled = !reminder.notifyEnabled))
                            },
                            onMoveUp = { vm.moveCustomReminder(reminder.id, moveUp = true) },
                            onMoveDown = { vm.moveCustomReminder(reminder.id, moveUp = false) },
                            onDelete = { vm.deleteCustomReminder(reminder.id) },
                        )
                    }
                }
            }

            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun WidgetStudioCard(
    title: String,
    subtitle: String,
    accentColor: Color,
    pinnedCount: Int,
    addButtonTag: String,
    onAddWidget: () -> Unit,
    topBarBrush: Brush? = null,
    content: @Composable () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceDark),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, accentColor.copy(alpha = 0.5f), RoundedCornerShape(16.dp)),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .then(
                        if (topBarBrush != null) Modifier.background(topBarBrush)
                        else Modifier.background(accentColor),
                    ),
            )
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            text = title,
                            color = TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                        Text(
                            text = subtitle,
                            color = TextMuted,
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (pinnedCount > 0) EmeraldPr.copy(alpha = 0.2f)
                                else SurfaceElevated,
                            )
                            .border(
                                width = 1.dp,
                                color = if (pinnedCount > 0) EmeraldPr.copy(alpha = 0.65f) else BorderSubtle,
                                shape = RoundedCornerShape(10.dp),
                            )
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = "Pinned ($pinnedCount)",
                            color = if (pinnedCount > 0) EmeraldPr else TextMuted,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                    }
                }

                content()

                Button(
                    onClick = onAddWidget,
                    colors = ButtonDefaults.buttonColors(containerColor = accentColor),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .testTag(addButtonTag),
                ) {
                    Text(
                        text = "+ Add Widget",
                        color = Color.Black,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun WidgetMiniMetric(
    label: String,
    value: String,
    color: Color,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            color = color,
            fontSize = 12.sp,
            fontWeight = FontWeight.ExtraBold,
        )
        Text(
            text = label,
            color = TextMuted,
            fontSize = 10.sp,
        )
    }
}

@Composable
private fun TimeStepperBox(
    label: String,
    valueText: String,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceElevated)
            .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = label,
            color = TextMuted,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            IconButton(
                onClick = onDecrement,
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(BgDark),
            ) {
                Icon(
                    imageVector = Icons.Default.Remove,
                    contentDescription = "Decrease $label",
                    tint = TextPrimary,
                    modifier = Modifier.size(16.dp),
                )
            }
            Text(
                text = valueText,
                color = CyanAccent,
                fontSize = 18.sp,
                fontWeight = FontWeight.ExtraBold,
            )
            IconButton(
                onClick = onIncrement,
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(BgDark),
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = "Increase $label",
                    tint = TextPrimary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun ActiveReminderRow(
    reminder: CustomDailyReminder,
    isDoneToday: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onToggleDone: () -> Unit,
    onToggleNotify: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceDark),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = if (isDoneToday) EmeraldPr.copy(alpha = 0.55f) else BorderSubtle,
                shape = RoundedCornerShape(14.dp),
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Checkbox circle + emoji & title (tap to toggle today's completion)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onToggleDone)
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(if (isDoneToday) EmeraldPr else BgDark)
                        .border(
                            width = 1.5.dp,
                            color = if (isDoneToday) EmeraldPr else BorderSubtle,
                            shape = CircleShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isDoneToday) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Completed",
                            tint = Color.Black,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${reminder.emoji} ${reminder.title}",
                        color = if (isDoneToday) TextMuted else TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        textDecoration = if (isDoneToday) TextDecoration.LineThrough else TextDecoration.None,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (reminder.notifyEnabled) {
                        Text(
                            text = formatHourMinute(reminder.notifyHour, reminder.notifyMinute),
                            color = CyanAccent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }

            // Notification toggle bell
            IconButton(
                onClick = onToggleNotify,
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    imageVector = if (reminder.notifyEnabled) Icons.Default.NotificationsActive else Icons.Default.NotificationsOff,
                    contentDescription = if (reminder.notifyEnabled) "Disable daily notification" else "Enable daily notification",
                    tint = if (reminder.notifyEnabled) CyanAccent else TextMuted,
                    modifier = Modifier.size(18.dp),
                )
            }

            // Reorder up
            IconButton(
                onClick = onMoveUp,
                enabled = canMoveUp,
                modifier = Modifier.size(28.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.KeyboardArrowUp,
                    contentDescription = "Move reminder up",
                    tint = if (canMoveUp) TextPrimary else TextMuted.copy(alpha = 0.35f),
                    modifier = Modifier.size(20.dp),
                )
            }

            // Reorder down
            IconButton(
                onClick = onMoveDown,
                enabled = canMoveDown,
                modifier = Modifier.size(28.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = "Move reminder down",
                    tint = if (canMoveDown) TextPrimary else TextMuted.copy(alpha = 0.35f),
                    modifier = Modifier.size(20.dp),
                )
            }

            // Delete reminder
            IconButton(
                onClick = onDelete,
                modifier = Modifier.size(30.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Delete reminder",
                    tint = CoralPrimary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

private fun safePinnedCount(context: Context, providerClass: Class<out AppWidgetProvider>): Int =
    runCatching { IronPulseWidgetUpdater.pinnedCount(context, providerClass) }.getOrDefault(0)

private fun formatNumber(value: Int): String =
    String.format(Locale.US, "%,d", value)

private fun formatLiters(ml: Int): String =
    if (ml % 1000 == 0) "${ml / 1000}L" else "${"%.1f".format(Locale.US, ml / 1000.0)}L"

private fun formatHourMinute(hour: Int, minute: Int): String =
    "%02d:%02d".format(Locale.US, hour.coerceIn(0, 23), minute.coerceIn(0, 59))
