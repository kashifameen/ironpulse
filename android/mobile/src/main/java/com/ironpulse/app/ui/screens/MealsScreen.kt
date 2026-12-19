package com.ironpulse.app.ui.screens

import android.annotation.SuppressLint
import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.RestaurantMenu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.webkit.WebViewAssetLoader
import com.ironpulse.app.IronPulseViewModel
import com.ironpulse.shared.FoodSource
import com.ironpulse.app.MainActivity
import com.ironpulse.app.R
import com.ironpulse.app.service.CookingTimerService
import com.ironpulse.app.ui.theme.BgDark
import com.ironpulse.app.ui.theme.BorderSubtle
import com.ironpulse.app.ui.theme.CoralPrimary
import com.ironpulse.app.ui.theme.CyanAccent
import com.ironpulse.app.ui.theme.ElectricBlue
import com.ironpulse.app.ui.theme.EmeraldPr
import com.ironpulse.app.ui.theme.GoldPr
import com.ironpulse.app.ui.theme.HeroBlueGradient
import com.ironpulse.app.ui.theme.MagentaAccent
import com.ironpulse.app.ui.theme.PurpleAccent
import com.ironpulse.app.ui.theme.QuotePurpleGradient
import com.ironpulse.app.ui.theme.SunsetOrange
import com.ironpulse.app.ui.theme.SurfaceDark
import com.ironpulse.app.ui.theme.SurfaceElevated
import com.ironpulse.app.ui.theme.TealBright
import com.ironpulse.app.ui.theme.TextMuted
import com.ironpulse.app.ui.theme.TextPrimary
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

@Composable
fun MealsScreen(
    vm: IronPulseViewModel,
    initialSubTab: Int = 0, // 0 = Macro Tracker & Barcode Scan, 1 = Clean Cooking (500 High-Protein Halal Recipes)
    onOpenScanner: (mode: Int, slot: String, dateKey: String) -> Unit,
) {
    val settings by vm.settings.collectAsState()
    val nutritionLogs by vm.nutritionLogs.collectAsState()
    val recentFoods by vm.recentFoods.collectAsState()
    val customMeals by vm.customMeals.collectAsState()
    val favoriteFoods by vm.favoriteFoods.collectAsState()
    val userRecipes by vm.userRecipes.collectAsState()
    val measurements by vm.measurements.collectAsState()
    val workout by vm.workout.collectAsState()
    val activePlan by vm.activePlan.collectAsState()
    val fitbit by vm.fitbitSnapshot.collectAsState()
    val biometricHistory by vm.biometricHistory.collectAsState()
    val foodSyncStatus by vm.foodSyncStatus.collectAsState()
    val mfpIsSource = settings.foodSource == FoodSource.MYFITNESSPAL && settings.healthConnectEnabled
    val mealsContext = LocalContext.current

    var subTab by remember(initialSubTab) { mutableIntStateOf(initialSubTab) }
    var copyBannerMsg by remember { mutableStateOf<String?>(null) }
    var saveMealSlotDialog by remember { mutableStateOf<String?>(null) }
    var saveMealNameDraft by remember { mutableStateOf("") }
    var editingEntry by remember { mutableStateOf<com.ironpulse.shared.NutritionLogEntry?>(null) }
    var pendingMeal by remember { mutableStateOf<com.ironpulse.shared.SavedCustomMeal?>(null) }
    var pendingFood by remember { mutableStateOf<com.ironpulse.shared.ScannedFoodProduct?>(null) }
    var pendingRecipe by remember { mutableStateOf<com.ironpulse.shared.UserRecipe?>(null) }
    var recipeBuilderOpen by remember { mutableStateOf(false) }
    var recipeBeingEdited by remember { mutableStateOf<com.ironpulse.shared.UserRecipe?>(null) }

    val targets = remember(settings, measurements, workout.isActive, activePlan, fitbit) { vm.dailyMacroTargets() }
    var realTodayKey by remember { mutableStateOf(vm.todayDateKey()) }
    var selectedDateKey by remember { mutableStateOf(realTodayKey) }
    var currentHour by remember { mutableStateOf(java.time.LocalTime.now().hour) }
    // The screen can stay open past midnight: "today" moves on, and so does the selected day if it
    // was today, so a late snack isn't filed under yesterday.
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(30_000)
            currentHour = java.time.LocalTime.now().hour
            val now = vm.todayDateKey()
            if (now != realTodayKey) {
                if (selectedDateKey == realTodayKey) selectedDateKey = now
                realTodayKey = now
            }
        }
    }
    val isToday = selectedDateKey == realTodayKey
    val defaultSlot = remember(currentHour) { com.ironpulse.app.data.NutritionEngine.mealSlotForHour(currentHour) }
    // "today*" names below mean "the selected day"; food and water are added to that day.
    val todaySummary = remember(nutritionLogs, selectedDateKey) { vm.macroSummaryFor(selectedDateKey) }
    val todayEntries = remember(nutritionLogs, selectedDateKey) { vm.nutritionEntriesFor(selectedDateKey) }
    val todayWater = remember(settings.dailyWaterMlByDate, selectedDateKey) { vm.waterMlFor(selectedDateKey) }
    val weekStats = remember(nutritionLogs, settings, measurements, selectedDateKey) { vm.weeklyNutritionStats(selectedDateKey) }
    val adaptive = remember(settings, measurements, nutritionLogs, biometricHistory) { vm.adaptiveExpenditure() }
    val fiveWeekProj = remember(settings, measurements, nutritionLogs, biometricHistory) { vm.fiveWeekProjection() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgDark),
    ) {
        // Unified Nutrition & Clean Cooking Segmented Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(SurfaceDark)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(
                selected = subTab == 0,
                onClick = { subTab = 0 },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = EmeraldPr.copy(alpha = 0.25f),
                    selectedLabelColor = Color.White,
                ),
                label = { Text("📊 Macro Tracker", fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                modifier = Modifier.weight(1f),
            )
            // Clean Cooking lives in Labs; a deep link straight to it still works.
            if (settings.labsEnabled || subTab == 1) FilterChip(
                selected = subTab == 1,
                onClick = { subTab = 1 },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = SunsetOrange.copy(alpha = 0.25f),
                    selectedLabelColor = Color.White,
                ),
                label = { Text("🍳 Clean Cooking (500)", fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                modifier = Modifier.weight(1.25f),
            )
        }

        if (subTab == 0) {
            // NATIVE MACRO TRACKER, BARCODE SCANNER, WATER & TODAY'S MEAL LOG
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                DayNavigator(
                    dateKey = selectedDateKey,
                    isToday = isToday,
                    onPrev = { selectedDateKey = java.time.LocalDate.parse(selectedDateKey).minusDays(1).toString() },
                    onNext = {
                        val next = java.time.LocalDate.parse(selectedDateKey).plusDays(1).toString()
                        if (next <= realTodayKey) selectedDateKey = next
                    },
                    onToday = { selectedDateKey = realTodayKey },
                )
                WeeklyFoodCard(weekStats, targets.targetCalories, targets.targetProteinGrams)
                if (!isToday) {
                    Text(
                        "Viewing a past day. Anything you add or change here goes on this day.",
                        color = TextMuted,
                        fontSize = 11.sp,
                    )
                }
                // MyFitnessPal is the source but nothing has arrived for days: offer to log here instead.
                val recentImport = remember(nutritionLogs) {
                    val cutoff = java.time.LocalDate.now().minusDays(3).toString()
                    nutritionLogs.any { it.isImported && it.dateKey >= cutoff }
                }
                if (mfpIsSource && !recentImport) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().border(1.dp, GoldPr.copy(alpha = 0.5f), RoundedCornerShape(14.dp)),
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("No food has arrived from MyFitnessPal", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text(
                                "Nothing has come through in the last few days. You can log food here in IronPulse instead: search, barcode scan and favourites.",
                                color = TextMuted,
                                fontSize = 11.sp,
                            )
                            Button(
                                onClick = { vm.updateSettings { it.copy(foodSource = FoodSource.IRONPULSE) } },
                                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPr),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.testTag("switch_to_ironpulse_food"),
                            ) { Text("Log food in IronPulse", color = Color.Black, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp) }
                        }
                    }
                }
                // Hero Daily Calories & Macro Progress Card
                val calPct = (todaySummary.calories.toFloat() / targets.targetCalories.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
                val remainingCals = targets.targetCalories - todaySummary.calories
                val proteinPctOfCals = if (todaySummary.calories > 0) ((todaySummary.proteinGrams * 4.0 / todaySummary.calories) * 100).toInt() else 0
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(HeroBlueGradient)
                        .border(1.dp, CyanAccent.copy(alpha = 0.55f), RoundedCornerShape(18.dp))
                        .padding(16.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "DAILY FUEL • ${targets.goalLabel.uppercase()}" + when (targets.dayType) {
                                        "training" -> " • TRAINING DAY"
                                        "rest" -> " • REST DAY"
                                        else -> ""
                                    },
                                    color = CyanAccent,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                )
                                Text(
                                    text = "${todaySummary.calories} / ${targets.targetCalories} kcal",
                                    color = Color.White,
                                    fontSize = 23.sp,
                                    fontWeight = FontWeight.Black,
                                )
                                if (targets.wearableActivityBonusKcal != 0) {
                                    val bonus = targets.wearableActivityBonusKcal
                                    val sign = if (bonus > 0) "+" else ""
                                    Spacer(Modifier.height(4.dp))
                                    Box(
                                        modifier = Modifier
                                            .background(BgDark.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                                            .border(1.dp, TealBright.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                                            .padding(horizontal = 8.dp, vertical = 3.dp),
                                    ) {
                                        Text(
                                            text = "⌚ $sign$bonus kcal active bonus",
                                            color = TealBright,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .background(BgDark.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = if (remainingCals >= 0) "$remainingCals left" else "${-remainingCals} over",
                                    color = if (remainingCals >= 0) EmeraldPr else GoldPr,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                )
                            }
                        }

                        LinearProgressIndicator(
                            progress = { calPct },
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                            color = EmeraldPr,
                            trackColor = Color.Black.copy(alpha = 0.35f),
                        )

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MacroBarTile("Protein", todaySummary.proteinGrams.toInt(), targets.targetProteinGrams, EmeraldPr, Modifier.weight(1f))
                            MacroBarTile("Carbs", todaySummary.carbsGrams.toInt(), targets.targetCarbsGrams, CyanAccent, Modifier.weight(1f))
                            MacroBarTile("Fat", todaySummary.fatGrams.toInt(), targets.targetFatGrams, PurpleAccent, Modifier.weight(1f))
                        }

                        // Cronometer-style Fiber & Protein Density strip
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("Fiber: ${todaySummary.fiberGrams.toInt()}g / ${targets.targetFiberGrams}g", color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            Text("Protein Ratio: $proteinPctOfCals% of kcal", color = GoldPr, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }

                        if (mfpIsSource) {
                            // MyFitnessPal owns the diary: log there, IronPulse mirrors it via Health Connect.
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { com.ironpulse.app.ui.openMyFitnessPal(mealsContext) },
                                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldPr),
                                    modifier = Modifier.weight(1f).height(46.dp),
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Text("Log in MyFitnessPal", color = Color.Black, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                                }
                                OutlinedButton(
                                    onClick = { vm.syncFoodDiary() },
                                    modifier = Modifier.height(46.dp),
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Text("Sync", color = Color.White, fontSize = 12.sp)
                                }
                            }
                            foodSyncStatus?.let { Text(it, color = CyanAccent, fontSize = 11.sp) }
                        } else
                        // Action Buttons Row: Barcode Scan, Search Food, Copy Yesterday, Quick Add
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { onOpenScanner(0, defaultSlot, selectedDateKey) },
                                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPr),
                                modifier = Modifier.weight(1f).height(46.dp),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Icon(Icons.Default.QrCodeScanner, contentDescription = null, tint = Color.Black, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Scan Barcode", color = Color.Black, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                            }
                            OutlinedButton(
                                onClick = { onOpenScanner(1, defaultSlot, selectedDateKey) },
                                modifier = Modifier.height(46.dp),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Icon(Icons.Default.Search, contentDescription = null, tint = Color.White, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Search", color = Color.White, fontSize = 12.sp)
                            }
                            OutlinedButton(
                                onClick = {
                                    val count = vm.copyYesterdaysMeals(dateKey = selectedDateKey)
                                    copyBannerMsg = if (count > 0) "Copied $count items from the day before." else "Nothing was logged the day before."
                                },
                                modifier = Modifier.height(46.dp),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = "Copy the day before", tint = GoldPr, modifier = Modifier.size(17.dp))
                            }
                        }
                        copyBannerMsg?.let {
                            Text(it, color = GoldPr, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                // MyFitnessPal's Most-Loved Feature: 5-Week Weight Forecast!
                fiveWeekProj?.let { proj ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(QuotePurpleGradient)
                            .border(1.dp, MagentaAccent.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                            .padding(12.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("🔮 5-WEEK PROJECTION", color = GoldPr, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                            Text(proj.message, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, lineHeight = 18.sp)
                        }
                    }
                }

                // MacroFactor's #1 Beloved Feature: Adaptive Expenditure / Dynamic TDEE Coach!
                Card(
                    colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().border(1.dp, PurpleAccent.copy(alpha = 0.45f), RoundedCornerShape(14.dp)),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("ADAPTIVE DIET COACH (DYNAMIC TDEE)", color = PurpleAccent, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                            Text("Est. TDEE ${adaptive.estimatedRealTdee}", color = CyanAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        Text(adaptive.headline, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text(adaptive.detail, color = TextMuted, fontSize = 12.sp, lineHeight = 17.sp)
                        if (settings.adaptiveAutoUpdate) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    if (targets.adaptiveApplied) "Adaptive target on: your calories follow your weight trend."
                                    else "Adaptive target on: it starts once you have 3 full days of food and weigh-ins one to four weeks apart, the latest in the last two weeks.",
                                    color = PurpleAccent,
                                    fontSize = 12.sp,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = { vm.setAdaptiveAutoUpdate(false) }) { Text("Turn off", fontSize = 12.sp) }
                            }
                        } else if (adaptive.hasEnoughData && adaptive.suggestedCalories != targets.targetCalories) {
                            Button(
                                onClick = { vm.applyAdaptiveCalorieTarget(adaptive.suggestedCalories) },
                                colors = ButtonDefaults.buttonColors(containerColor = PurpleAccent),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    "Use Adaptive Target (${adaptive.suggestedCalories} kcal/day, keeps updating)",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                )
                            }
                        }
                    }
                }

                // 1-Tap Jump to Clean Cooking 500 High-Protein Halal Recipes
                if (settings.labsEnabled) Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(SunsetOrange.copy(alpha = 0.16f))
                        .border(1.dp, SunsetOrange.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                        .clickable { subTab = 1 }
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.RestaurantMenu, contentDescription = null, tint = SunsetOrange, modifier = Modifier.size(26.dp))
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("500 Halal High-Protein Recipes", color = TextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                            Text("Instant Pot guides, Chef Voice TTS, Air Fryer & Batch Prep — logged recipes auto-sync here!", color = TextMuted, fontSize = 11.sp)
                        }
                    }
                    Text("Open →", color = SunsetOrange, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                }

                // Saved Custom Meals ("My Usuals" — top request on r/Cronometer & r/MyFitnessPal!)
                if (customMeals.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("⭐ My Usuals (1-Tap Saved Meals)", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            customMeals.forEach { meal ->
                                Column(
                                    modifier = Modifier
                                        .width(170.dp)
                                        .background(SurfaceDark, RoundedCornerShape(12.dp))
                                        .border(1.dp, GoldPr.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                        .clickable { pendingMeal = meal }
                                        .padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(meal.name, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.weight(1f))
                                        Icon(
                                            Icons.Default.Delete,
                                            contentDescription = "Delete",
                                            tint = TextMuted,
                                            modifier = Modifier.size(15.dp).clickable { vm.deleteCustomMeal(meal.id) },
                                        )
                                    }
                                    Text("${meal.totalCalories} kcal • ${meal.totalProtein.toInt()}g P", color = EmeraldPr, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    Text("${meal.items.size} items • Tap to log", color = GoldPr, fontSize = 10.sp)
                                }
                            }
                        }
                    }
                }

                // Daily Hydration Tracker Card
                val waterPct = (todayWater.toFloat() / targets.waterTargetMl.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
                Card(
                    colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().border(1.dp, TealBright.copy(alpha = 0.45f), RoundedCornerShape(14.dp)),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.WaterDrop, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Hydration", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            }
                            Text("$todayWater / ${targets.waterTargetMl} ml", color = CyanAccent, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                        }
                        LinearProgressIndicator(
                            progress = { waterPct },
                            modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)),
                            color = CyanAccent,
                            trackColor = SurfaceElevated,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = { vm.addWaterMl(250, selectedDateKey) },
                                modifier = Modifier.weight(1f),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                            ) { Text("+250 ml", fontSize = 11.sp, maxLines = 1) }
                            OutlinedButton(
                                onClick = { vm.addWaterMl(500, selectedDateKey) },
                                modifier = Modifier.weight(1f),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                            ) { Text("+500 ml", fontSize = 11.sp, maxLines = 1) }
                            OutlinedButton(
                                onClick = { vm.addWaterMl(1000, selectedDateKey) },
                                modifier = Modifier.weight(0.9f),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                            ) { Text("+1L", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = CyanAccent, maxLines = 1) }
                            OutlinedButton(
                                onClick = { vm.addWaterMl(-250, selectedDateKey) },
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            ) { Text("-250", fontSize = 11.sp, color = TextMuted, maxLines = 1) }
                        }
                    }
                }

                if (!mfpIsSource || settings.labsEnabled) {
                    RecipesRow(
                        recipes = userRecipes,
                        onNew = { recipeBeingEdited = null; recipeBuilderOpen = true },
                        onLog = { pendingRecipe = it },
                        onEdit = { recipeBeingEdited = it; recipeBuilderOpen = true },
                        onDelete = { vm.deleteUserRecipe(it.id) },
                    )
                }

                if (favoriteFoods.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("★ Favourite Foods", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            favoriteFoods.take(20).forEach { prod ->
                                val oneServing = com.ironpulse.app.data.NutritionEngine.scaleProductByGrams(prod, prod.servingGrams)
                                Column(
                                    modifier = Modifier
                                        .width(155.dp)
                                        .background(SurfaceDark, RoundedCornerShape(12.dp))
                                        .border(1.dp, GoldPr.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                        .clickable { pendingFood = prod }
                                        .padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(prod.name, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.weight(1f))
                                        Text(
                                            "★",
                                            color = GoldPr,
                                            fontSize = 15.sp,
                                            modifier = Modifier.clickable { vm.toggleFavoriteFood(prod) }.padding(start = 6.dp),
                                        )
                                    }
                                    Text("${oneServing.calories} kcal • ${oneServing.proteinGrams.toInt()}g P", color = EmeraldPr, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    Text("+ Tap to log ${prod.servingGrams.toInt()}g", color = CyanAccent, fontSize = 10.sp)
                                }
                            }
                        }
                    }
                }

                // Recent Scanned Foods (1-tap quick re-log!)
                if (recentFoods.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Quick Re-Log Recent Foods", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            recentFoods.take(10).forEach { prod ->
                                val oneServing = com.ironpulse.app.data.NutritionEngine.scaleProductByGrams(prod, prod.servingGrams)
                                Column(
                                    modifier = Modifier
                                        .width(155.dp)
                                        .background(SurfaceDark, RoundedCornerShape(12.dp))
                                        .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                                        .clickable { pendingFood = prod }
                                        .padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    val starred = favoriteFoods.any { it.barcode == prod.barcode && it.name.equals(prod.name, ignoreCase = true) }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(prod.name, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.weight(1f))
                                        Text(
                                            if (starred) "★" else "☆",
                                            color = GoldPr,
                                            fontSize = 15.sp,
                                            modifier = Modifier.clickable { vm.toggleFavoriteFood(prod) }.padding(start = 6.dp),
                                        )
                                    }
                                    Text("${oneServing.calories} kcal • ${oneServing.proteinGrams.toInt()}g P", color = EmeraldPr, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    Text("+ Tap to log ${prod.servingGrams.toInt()}g", color = CyanAccent, fontSize = 10.sp)
                                }
                            }
                        }
                    }
                }

                // Today's Meal Slots (with 1-tap Save as Custom Meal!)
                listOf(
                    "breakfast" to ("🌅 Breakfast" to SunsetOrange),
                    "lunch" to ("☀️ Lunch" to EmeraldPr),
                    "dinner" to ("🌙 Dinner" to ElectricBlue),
                    "snacks" to ("🍎 Snacks & Shakes" to PurpleAccent),
                ).forEach { (slotKey, meta) ->
                    val (slotTitle, slotAccent) = meta
                    val slotEntries = todayEntries.filter { it.mealSlot.equals(slotKey, ignoreCase = true) }
                    val slotCals = slotEntries.sumOf { it.calories }
                    val slotPro = slotEntries.sumOf { it.proteinGrams }.toInt()

                    Card(
                        colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().border(1.dp, slotAccent.copy(alpha = 0.35f), RoundedCornerShape(14.dp)),
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column {
                                    Text(slotTitle, color = slotAccent, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                                    Text("$slotCals kcal • ${slotPro}g protein", color = TextMuted, fontSize = 11.sp)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    if (slotEntries.isNotEmpty()) {
                                        IconButton(
                                            onClick = {
                                                saveMealNameDraft = "My ${slotKey.replaceFirstChar { it.uppercase() }}"
                                                saveMealSlotDialog = slotKey
                                            },
                                            modifier = Modifier.size(34.dp),
                                        ) {
                                            Icon(Icons.Default.BookmarkAdd, contentDescription = "Save as Custom Meal", tint = GoldPr, modifier = Modifier.size(19.dp))
                                        }
                                    }
                                    if (!mfpIsSource || settings.labsEnabled) {
                                        if (slotEntries.isEmpty()) {
                                            IconButton(
                                                onClick = {
                                                    val count = vm.copyYesterdaysMeals(slotKey, selectedDateKey)
                                                    copyBannerMsg = if (count > 0) "Copied $count items from the day before." else "Nothing in this meal the day before."
                                                },
                                                modifier = Modifier.size(34.dp),
                                            ) {
                                                Icon(Icons.Default.ContentCopy, contentDescription = "Copy this meal from the day before", tint = GoldPr, modifier = Modifier.size(17.dp))
                                            }
                                        }
                                        IconButton(onClick = { onOpenScanner(0, slotKey, selectedDateKey) }, modifier = Modifier.size(34.dp)) {
                                            Icon(Icons.Default.QrCodeScanner, contentDescription = "Scan", tint = CyanAccent, modifier = Modifier.size(19.dp))
                                        }
                                        IconButton(onClick = { onOpenScanner(1, slotKey, selectedDateKey) }, modifier = Modifier.size(34.dp)) {
                                            Icon(Icons.Default.Add, contentDescription = "Add", tint = EmeraldPr, modifier = Modifier.size(20.dp))
                                        }
                                    }
                                }
                            }

                            if (slotEntries.isEmpty()) {
                                Text("Nothing logged yet. Search, scan a barcode, or copy this meal from the day before.", color = TextMuted, fontSize = 11.sp)
                            } else {
                                slotEntries.forEach { item ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(SurfaceElevated, RoundedCornerShape(10.dp))
                                            .clickable(enabled = !item.isReadOnly) { editingEntry = item }
                                            .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(item.name, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                            Text(
                                                "${item.servingLabel} • ${item.calories} kcal • ${item.proteinGrams.toInt()}g P • ${item.carbsGrams.toInt()}g C • ${item.fatGrams.toInt()}g F",
                                                color = EmeraldPr,
                                                fontSize = 11.sp,
                                            )
                                        }
                                        if (item.isReadOnly) {
                                            Text(
                                                when {
                                                    item.isFromWebsite -> "WEB"
                                                    item.source == "myfitnesspal_hc" -> "MFP"
                                                    else -> "HC"
                                                },
                                                color = CyanAccent,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 8.dp),
                                            )
                                        } else {
                                            IconButton(onClick = { vm.deleteNutritionEntry(item.id) }, modifier = Modifier.size(30.dp)) {
                                                Icon(Icons.Default.Delete, contentDescription = "Delete", tint = CoralPrimary, modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(72.dp))
            }
        } else {
            // FULL EMBEDDED CLEAN COOKING ENGINE (500 High-Protein Halal Recipes, Instant Pot, Chef TTS, Mealie Sync!)
            CleanCookingWebView(
                vm = vm,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }

    // Save Custom Meal Dialog
    saveMealSlotDialog?.let { slot ->
        AlertDialog(
            onDismissRequest = { saveMealSlotDialog = null },
            title = { Text("Save as My Usual Meal", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = saveMealNameDraft,
                    onValueChange = { saveMealNameDraft = it },
                    label = { Text("Meal Name (e.g. Post-Workout Shake & Oats)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(onClick = {
                    vm.saveSlotAsCustomMeal(saveMealNameDraft, slot, selectedDateKey)
                    saveMealSlotDialog = null
                }) { Text("Save Meal") }
            },
            dismissButton = {
                TextButton(onClick = { saveMealSlotDialog = null }) { Text("Cancel") }
            },
        )
    }

    editingEntry?.let { entry ->
        EditFoodEntryDialog(
            entry = entry,
            onDismiss = { editingEntry = null },
            onSave = { factor, slot ->
                vm.updateNutritionEntry(entry.id, factor, slot)
                editingEntry = null
            },
            onDelete = {
                vm.deleteNutritionEntry(entry.id)
                editingEntry = null
            },
        )
    }
    pendingMeal?.let { meal ->
        LogToMealDialog(
            title = meal.name,
            detail = "${meal.items.size} items • ${meal.totalCalories} kcal • ${meal.totalProtein.toInt()}g protein",
            onDismiss = { pendingMeal = null },
            onLog = { slot, _ ->
                vm.logCustomMeal(meal, slot, selectedDateKey)
                pendingMeal = null
            },
        )
    }
    pendingFood?.let { prod ->
        val one = com.ironpulse.app.data.NutritionEngine.scaleProductByGrams(prod, prod.servingGrams)
        LogToMealDialog(
            title = prod.name,
            detail = "${prod.servingGrams.toInt()}g • ${one.calories} kcal • ${one.proteinGrams.toInt()}g protein",
            portionsLabel = "× ${prod.servingGrams.toInt()}g",
            onDismiss = { pendingFood = null },
            onLog = { slot, portions ->
                vm.logScannedFood(prod, prod.servingGrams * portions, slot, "favorite", selectedDateKey)
                pendingFood = null
            },
        )
    }
    pendingRecipe?.let { recipe ->
        val one = com.ironpulse.app.data.NutritionEngine.recipePortionMacros(recipe, 1.0)
        LogToMealDialog(
            title = recipe.name,
            detail = "Per portion: ${one.calories} kcal • ${one.proteinGrams.toInt()}g protein",
            portionsLabel = "portions",
            onDismiss = { pendingRecipe = null },
            onLog = { slot, portions ->
                vm.logUserRecipe(recipe, portions, slot, selectedDateKey)
                pendingRecipe = null
            },
        )
    }
    if (recipeBuilderOpen) {
        RecipeBuilderDialog(
            initial = recipeBeingEdited,
            quickPicks = (favoriteFoods + recentFoods).distinctBy { it.barcode + "|" + it.name.lowercase() },
            onSearch = { vm.searchFoodProducts(it) },
            onDismiss = { recipeBuilderOpen = false },
            onSave = { recipe ->
                vm.saveUserRecipe(recipe)
                recipeBuilderOpen = false
            },
        )
    }
}

@Composable
private fun MacroBarTile(label: String, current: Int, target: Int, color: Color, modifier: Modifier) {
    val pct = (current.toFloat() / target.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
    Column(
        modifier = modifier
            .background(BgDark.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(label.uppercase(), color = color, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold)
        Text("${current}g / ${target}g", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        LinearProgressIndicator(
            progress = { pct },
            modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
            color = color,
            trackColor = Color.Black.copy(alpha = 0.4f),
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun CleanCookingWebView(
    vm: IronPulseViewModel,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val settings by vm.settings.collectAsState()
    val measurements by vm.measurements.collectAsState()
    val profileJson = remember(settings, measurements) { vm.cleanCookingProfileJson() }

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    val bridge = remember(context, vm) { IronPulseCleanCookingBridge(context, vm) }

    DisposableEffect(bridge) {
        onDispose {
            bridge.shutdown()
        }
    }

    // Live-sync IronPulse onboarding/profile updates into Clean Cooking's TDEE calculator!
    LaunchedEffect(profileJson, webViewRef) {
        val wv = webViewRef ?: return@LaunchedEffect
        val escaped = JSONObject.quote(profileJson)
        wv.evaluateJavascript("if (window.applyIronPulseProfile) { window.applyIronPulseProfile($escaped); }", null)
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            val assetLoader = WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(ctx))
                .build()

            WebView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                setBackgroundColor(android.graphics.Color.parseColor("#090D16"))
                this.settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    allowFileAccess = true
                    mediaPlaybackRequiresUserGesture = false
                    mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    cacheMode = WebSettings.LOAD_DEFAULT
                    useWideViewPort = true
                    loadWithOverviewMode = false
                    textZoom = 100
                    setSupportZoom(false)
                }
                addJavascriptInterface(bridge, "AndroidMealieBridge")
                webChromeClient = WebChromeClient()
                webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(
                        view: WebView,
                        request: WebResourceRequest,
                    ): WebResourceResponse? = assetLoader.shouldInterceptRequest(request.url)

                    override fun onPageFinished(view: WebView, url: String?) {
                        super.onPageFinished(view, url)
                        val escaped = JSONObject.quote(vm.cleanCookingProfileJson())
                        view.evaluateJavascript(
                            "setTimeout(function(){ if (window.applyIronPulseProfile) { window.applyIronPulseProfile($escaped); } }, 400);",
                            null,
                        )
                    }

                    override fun shouldOverrideUrlLoading(
                        view: WebView,
                        request: WebResourceRequest,
                    ): Boolean {
                        val url = request.url.toString()
                        if (url.startsWith("https://appassets.androidplatform.net/")) return false
                        return runCatching {
                            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                            true
                        }.getOrDefault(false)
                    }
                }
                loadUrl("https://appassets.androidplatform.net/assets/www/index.html")
                webViewRef = this
            }
        },
    )
}

/**
 * Full 2-way Android <-> Clean Cooking WebView bridge supporting:
 * - Fast local asset loading (500 high-protein Halal recipes in <5ms)
 * - Mealie VPS & GitHub live sync fetch proxy
 * - Natural Google Neural TTS Chef Voice reading steps aloud
 * - Native background CookingTimerService countdown & alerts
 * - Auto-logging Clean Cooking meal plan entries straight into IronPulse's native Macro Tracker!
 */
private class IronPulseCleanCookingBridge(
    private val context: Context,
    private val vm: IronPulseViewModel,
) : TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private val json = Json { ignoreUnknownKeys = true }
    private val timerChannelId = "ironpulse_cooking_timers"

    init {
        val googleTtsPkg = "com.google.android.tts"
        val hasGoogleTts = runCatching {
            context.packageManager.getPackageInfo(googleTtsPkg, 0)
            true
        }.getOrDefault(false)
        tts = if (hasGoogleTts) TextToSpeech(context, this, googleTtsPkg) else TextToSpeech(context, this)
        createTimerChannel()
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.let { engine ->
                engine.language = Locale.UK
                selectBestVoice(engine)
                engine.setSpeechRate(0.95f)
                engine.setPitch(1.0f)
                ttsReady = true
            }
        }
    }

    private fun selectBestVoice(engine: TextToSpeech) {
        runCatching {
            val voices = engine.voices ?: return
            val candidates = voices.filter { it.locale.language.equals("en", ignoreCase = true) }
            val best = candidates.maxByOrNull { v ->
                var score = 0
                val n = v.name.lowercase(Locale.US)
                if (v.quality >= Voice.QUALITY_VERY_HIGH) score += 50
                else if (v.quality >= Voice.QUALITY_HIGH) score += 35
                else if (v.quality >= Voice.QUALITY_NORMAL) score += 15
                if (n.contains("network") || n.contains("neural") || n.contains("wavenet")) score += 25
                if (n.contains("en-gb") || v.locale == Locale.UK) score += 12
                if (v.features.contains("notInstalled")) score -= 100
                score
            }
            if (best != null) engine.voice = best
        }
    }

    private fun formatChefSpeech(raw: String): String = raw
        .replace(Regex("""(\d+)\s*[-–]\s*(\d+)\s*mins?\b""", RegexOption.IGNORE_CASE), "$1 to $2 minutes")
        .replace(Regex("""(\d+)\s*mins?\b""", RegexOption.IGNORE_CASE), "$1 minutes")
        .replace(Regex("""(\d+)\s*secs?\b""", RegexOption.IGNORE_CASE), "$1 seconds")
        .replace(Regex("""(\d+)\s*°?\s*C\b"""), "$1 degrees Celsius")
        .replace(Regex("""(\d+)\s*g\b"""), "$1 grams")
        .replace(Regex("""(\d+)\s*ml\b"""), "$1 millilitres")
        .replace("•", ". ")
        .replace("&", " and ")
        .replace(Regex("""\s+"""), " ")
        .trim()

    private fun createTimerChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(timerChannelId, "Cooking & Preheat Timers", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Alerts when oven preheat or recipe cooking timers finish"
                enableVibration(true)
            }
            nm.createNotificationChannel(channel)
        }
    }

    fun shutdown() {
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
    }

    @JavascriptInterface
    fun isIronPulseHost(): Boolean = true

    @JavascriptInterface
    fun onRecipeLogged(entryJson: String) {
        runCatching {
            val obj = json.parseToJsonElement(entryJson).jsonObject
            val slot = obj["slot"]?.jsonPrimitive?.content ?: "lunch"
            val recipeId = obj["recipeId"]?.jsonPrimitive?.content
            val title = obj["title"]?.jsonPrimitive?.content ?: "Halal Meal"
            val scale = obj["scale"]?.jsonPrimitive?.doubleOrNull ?: 1.0
            val img = obj["image"]?.jsonPrimitive?.content
            val nut = obj["nutrition"]?.jsonObject
            val cals = nut?.get("calories")?.jsonPrimitive?.intOrNull ?: 0
            val pro = nut?.get("protein")?.jsonPrimitive?.doubleOrNull ?: 0.0
            val carbs = nut?.get("carbs")?.jsonPrimitive?.doubleOrNull ?: 0.0
            val fat = nut?.get("fat")?.jsonPrimitive?.doubleOrNull ?: 0.0
            vm.logRecipeFromCleanCooking(slot, recipeId, title, scale, cals, pro, carbs, fat, img)
        }
    }

    @JavascriptInterface
    fun fetchJson(urlString: String, bearerToken: String): String {
        return try {
            val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15000
                readTimeout = 15000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "IronPulse-CleanCooking/3.0")
                if (bearerToken.isNotBlank()) {
                    setRequestProperty("Authorization", "Bearer $bearerToken")
                }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() } } ?: ""
            conn.disconnect()
            """{"status":$code,"ok":${code in 200..299},"body":${JSONObject.quote(body)}}"""
        } catch (e: Exception) {
            """{"status":0,"ok":false,"error":${JSONObject.quote(e.message ?: "Network error")}}"""
        }
    }

    @JavascriptInterface
    fun readAsset(relativePath: String): String {
        return try {
            val clean = relativePath.trimStart('/')
            context.assets.open("www/$clean").bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (_: Exception) {
            ""
        }
    }

    @JavascriptInterface
    fun setKeepScreenOn(enabled: Boolean) {
        (context as? Activity)?.runOnUiThread {
            if (enabled) context.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            else context.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    @JavascriptInterface
    fun speak(text: String) {
        (context as? Activity)?.runOnUiThread {
            if (ttsReady && text.isNotBlank()) {
                tts?.speak(formatChefSpeech(text), TextToSpeech.QUEUE_FLUSH, null, "ironpulse_chef_step")
            }
        }
    }

    @JavascriptInterface
    fun startNativeTimer(seconds: Int, title: String, message: String) {
        runCatching {
            val intent = Intent(context, CookingTimerService::class.java).apply {
                action = CookingTimerService.ACTION_START
                putExtra(CookingTimerService.EXTRA_SECONDS, seconds)
                putExtra(CookingTimerService.EXTRA_TITLE, title)
                putExtra(CookingTimerService.EXTRA_MESSAGE, message)
            }
            ContextCompat.startForegroundService(context, intent)
        }
    }

    @JavascriptInterface
    fun stopNativeTimer() {
        runCatching {
            val intent = Intent(context, CookingTimerService::class.java).apply {
                action = CookingTimerService.ACTION_STOP
            }
            context.startService(intent)
        }
    }

    @JavascriptInterface
    fun notifyTimerComplete(title: String, message: String) {
        runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                3005,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val notif = NotificationCompat.Builder(context, timerChannelId)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(message)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setSound(soundUri)
                .setContentIntent(pendingIntent)
                .build()
            nm.notify((System.currentTimeMillis() % 100000).toInt(), notif)
        }
    }
}


@Composable
private fun DayNavigator(dateKey: String, isToday: Boolean, onPrev: () -> Unit, onNext: () -> Unit, onToday: () -> Unit) {
    val date = runCatching { java.time.LocalDate.parse(dateKey) }.getOrElse { java.time.LocalDate.now() }
    val label = when {
        isToday -> "Today"
        date == java.time.LocalDate.now().minusDays(1) -> "Yesterday"
        else -> date.format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", java.util.Locale.getDefault()))
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        TextButton(onClick = onPrev) { Text("‹", fontSize = 22.sp, color = CyanAccent) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(label, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            if (!isToday) TextButton(onClick = onToday) { Text("Today", color = CyanAccent, fontSize = 12.sp) }
        }
        TextButton(onClick = onNext, enabled = !isToday) { Text("›", fontSize = 22.sp, color = if (isToday) TextMuted else CyanAccent) }
    }
}

@Composable
private fun WeeklyFoodCard(stats: com.ironpulse.app.data.WeeklyNutritionStats, targetCalories: Int, targetProtein: Int) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceDark),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().border(1.dp, CyanAccent.copy(alpha = 0.35f), RoundedCornerShape(14.dp)),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("LAST 7 DAYS", color = CyanAccent, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
            if (stats.daysLogged == 0) {
                Text("No food logged in this week yet.", color = TextMuted, fontSize = 12.sp)
            } else {
                Text(
                    "Avg ${stats.avgCalories} / $targetCalories kcal • ${stats.avgProteinGrams} / ${targetProtein}g protein",
                    color = TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "${stats.daysLogged}/7 days logged • ${stats.daysOnCalorieTarget} on calorie target • ${stats.daysProteinHit} hit protein",
                    color = TextMuted,
                    fontSize = 11.sp,
                )
            }
        }
    }
}

