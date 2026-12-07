package com.ironpulse.app.ui.components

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ironpulse.app.ui.theme.AmberSecondary
import com.ironpulse.app.ui.theme.BgDark
import com.ironpulse.app.ui.theme.BorderSubtle
import com.ironpulse.app.ui.theme.CoralPrimary
import com.ironpulse.app.ui.theme.CyanAccent
import com.ironpulse.app.ui.theme.EmeraldPr
import com.ironpulse.app.ui.theme.EmeraldWinGradient
import com.ironpulse.app.ui.theme.FireStreakGradient
import com.ironpulse.app.ui.theme.FitbitGradient
import com.ironpulse.app.ui.theme.GoldPr
import com.ironpulse.app.ui.theme.HeroBlueGradient
import com.ironpulse.app.ui.theme.PurpleAccent
import com.ironpulse.app.ui.theme.QuotePurpleGradient
import com.ironpulse.app.ui.theme.SunsetOrange
import com.ironpulse.app.ui.theme.SurfaceDark
import com.ironpulse.app.ui.theme.SurfaceElevated
import com.ironpulse.app.ui.theme.TextMuted
import com.ironpulse.app.ui.theme.TextPrimary

private data class GuideTip(
    val title: String,
    val detail: String,
)

private data class GuidePage(
    val shortTab: String,
    val badge: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val accent: Color,
    val gradient: Brush,
    val tips: List<GuideTip>,
    val proTip: String,
)

private val GUIDE_PAGES = listOf(
    GuidePage(
        shortTab = "Workouts",
        badge = "FEATURE 1 OF 6 • ACTIVE WORKOUTS",
        title = "Train Smarter & Swap Mid-Workout",
        subtitle = "Everything you need on the gym floor—built for fast, one-handed logging between sets.",
        icon = Icons.Default.FitnessCenter,
        accent = SunsetOrange,
        gradient = FireStreakGradient,
        tips = listOf(
            GuideTip(
                title = "⇄ Swap Any Exercise Mid-Workout",
                detail = "Machine taken? Tap the orange Swap button on any exercise card to instantly replace it with a Dumbbell, Barbell, Cable, Machine, or Bodyweight match—without losing your other logged sets. Choose \"today only\" or \"also update my plan.\"",
            ),
            GuideTip(
                title = "ⓘ Instant How-To Form Guides",
                detail = "Tap any exercise name or How To to view step-by-step instructions, animated form demos, and target muscle diagrams mid-set.",
            ),
            GuideTip(
                title = "Smart Progressive Overload & Live Tools",
                detail = "Auto-calculated weight & rep targets, 1-tap Warm-up ramps, Plate Calculator, Supersets, RPE tags, Isometric Hold Timer, and automatic Rest Timer with sound/vibration alerts.",
            ),
        ),
        proTip = "Tip: Use the −/+ quick stepper bar under your active set to adjust weight or reps one-handed!",
    ),
    GuidePage(
        shortTab = "Plans",
        badge = "FEATURE 2 OF 6 • PLANS & PROGRAMS",
        title = "Custom Splits & Easy Plan Swapping",
        subtitle = "Follow proven programs or tailor every exercise to the exact equipment in your gym.",
        icon = Icons.Default.CalendarMonth,
        accent = CyanAccent,
        gradient = HeroBlueGradient,
        tips = listOf(
            GuideTip(
                title = "⇄ Swap Exercises Inside Your Plan",
                detail = "Open Plans → My Plan and tap the orange Swap button on any exercise to permanently switch it using equipment filters (Free Weights, Dumbbells, Barbells, Machines, Cables, Kettlebells, Bodyweight).",
            ),
            GuideTip(
                title = "Discover Community Programs & Custom Builder",
                detail = "Browse ready-to-run splits in Discover (PPL, Upper/Lower, Arnold, StrongLifts & more) or generate a custom split matched to your days, equipment & goal in Build Custom.",
            ),
            GuideTip(
                title = "1-Tap Split Day Switcher & Deload Mode",
                detail = "On the Today tab, tap any day chip to swap which session you train today—or toggle Mesocycle Deload Mode (-20% load) on recovery weeks.",
            ),
        ),
        proTip = "Tip: Tap Edit on any routine day in My Plan to add or remove exercises, or Export/Import plans as JSON.",
    ),
    GuidePage(
        shortTab = "Scanner",
        badge = "FEATURE 3 OF 6 • MACROS & BARCODE SCANNER",
        title = "Pro Multi-Database Barcode Scanner",
        subtitle = "Log packaged foods in seconds and hit your daily calorie & protein goals effortlessly.",
        icon = Icons.Default.QrCodeScanner,
        accent = EmeraldPr,
        gradient = EmeraldWinGradient,
        tips = listOf(
            GuideTip(
                title = "Multi-Database Waterfall Lookup",
                detail = "Tap the 📷 Barcode icon in the top bar from any screen to scan UK/US/global barcodes across FatSecret (1.9M+), Open Food Facts (4M+), USDA FoodData Central, and UPCitemdb.",
            ),
            GuideTip(
                title = "On-Device Nutrition Label OCR & Offline Vault",
                detail = "Rare product not found? Snap the nutrition label with built-in OCR or save it once to your Personal Vault so it scans offline next time.",
            ),
            GuideTip(
                title = "Adaptive Macro Coach & Halal Checks",
                detail = "Auto-calculated daily Calories, Protein, Carbs, Fat & Water based on your height (ft/in), weight & goal, plus True Trend Weight, Halal ingredient flags, Copy Yesterday, and Custom Meals.",
            ),
        ),
        proTip = "Tip: You can tap the 📷 Barcode icon in the top bar at any time without leaving your current tab.",
    ),
    GuidePage(
        shortTab = "Recipes",
        badge = "FEATURE 4 OF 6 • 500 HALAL RECIPES",
        title = "500 High-Protein Halal Recipes",
        subtitle = "Built-in Clean Cooking kitchen synced straight into your daily macro tracker.",
        icon = Icons.Default.Restaurant,
        accent = AmberSecondary,
        gradient = FireStreakGradient,
        tips = listOf(
            GuideTip(
                title = "Sorted by Highest Protein First",
                detail = "Open Meals → Cooking Recipes to browse 500 macro-verified 100% Halal recipes across Breakfast, Lunch, Dinner, Snacks & Shakes—from Desi grills and Air Fryer mains to protein desserts.",
            ),
            GuideTip(
                title = "1-Tap Meal Logging & Batch Prep Planner",
                detail = "Log any recipe directly to your daily calorie & protein tracker, plan 3/5/7-day meal preps, and export combined grocery lists in one tap.",
            ),
            GuideTip(
                title = "Built-in BMR Calculator & Cooking Timers",
                detail = "Includes a ft/in BMR calculator and hands-free step timers so meal prep stays fast and consistent.",
            ),
        ),
        proTip = "Tip: Jump straight to the recipe library from Today → \"500 Recipes\" or Meals → Cooking Recipes.",
    ),
    GuidePage(
        shortTab = "Progress",
        badge = "FEATURE 5 OF 6 • ANALYTICS & WEARABLES",
        title = "PRs, Recovery Heatmap & Wear Sync",
        subtitle = "See every strength milestone, recovered muscle group, and body trend in one place.",
        icon = Icons.Default.Insights,
        accent = CyanAccent,
        gradient = FitbitGradient,
        tips = listOf(
            GuideTip(
                title = "Live PR Celebrations & 1RM Analytics",
                detail = "IronPulse automatically detects weight, rep, and estimated 1RM Personal Records mid-workout and plots your long-term progress under the Progress tab.",
            ),
            GuideTip(
                title = "Muscle Recovery Heatmap & Body Metrics",
                detail = "Visualise which muscle groups are fresh or fatigued, log daily readiness check-ins, track bodyweight trends, measurements, and progress photos.",
            ),
            GuideTip(
                title = "⌚ Smart Watch, Fitbit Air & Health Connect Sync",
                detail = "Connect Android Health Connect (Fitbit Air, Pixel Watch, Galaxy Watch), Wear OS live Heart Rate & Steps, or Fitbit Air MCP in Settings for 7-day biometric trends, readiness scores, and wearable-adjusted daily calories & hydration.",
            ),
        ),
        proTip = "Tip: Tap \"Repeat Workout\" on any past session in Progress to rerun it with updated progressive overload targets.",
    ),
    GuidePage(
        shortTab = "Widgets & Help",
        badge = "FEATURE 6 OF 6 • WIDGETS, DISCIPLINE & HELP",
        title = "Home Widgets, Reminders & Quotes",
        subtitle = "Pin instant home-screen trackers, stay locked in between sets—and revisit this guide anytime.",
        icon = Icons.Default.FormatQuote,
        accent = PurpleAccent,
        gradient = QuotePurpleGradient,
        tips = listOf(
            GuideTip(
                title = "🧩 Home Screen Widgets & Custom Reminders",
                detail = "Pin 4 live widgets right from the ⋮ menu → Widgets & Reminders (or Today → Widgets): +250ml/+500ml/+1L Water Tracker, Macros & Workout Today, tap-to-check Daily Reminders & Habits (with optional daily notifications), and live Watch & Fitbit Air Metrics.",
            ),
            GuideTip(
                title = "100 Authentic Physical Discipline Quotes",
                detail = "Tap any quote banner on Today, Workout, or Plans to shuffle 100 concise, primary-source quotes from Classical Stoics, Islamic Scholars & Strength Pioneers.",
            ),
            GuideTip(
                title = "Daily Gym Motivation Reminders",
                detail = "Turn on scheduled notifications in Settings to get a daily training reminder tailored to your split and streak.",
            ),
            GuideTip(
                title = "⬇️ Built-In In-App Auto-Updater",
                detail = "IronPulse automatically checks for new updates on launch and lets you download & install updates in 1 tap right inside the app from the Today banner or the ⋮ menu → Check for Updates.",
            ),
            GuideTip(
                title = "876+ Searchable Exercise Library",
                detail = "Tap the 🔍 Search icon in the top bar anytime to explore exercises by muscle or equipment, favourite your go-tos, or create custom exercises.",
            ),
        ),
        proTip = "You can always view this App Guide again later! Tap the ⋮ menu icon in the top-right corner → App Feature Guide (or open Settings → App Feature Guide).",
    ),
)

@Composable
fun FeatureGuideDialog(
    isFirstTime: Boolean,
    onDismiss: () -> Unit,
) {
    var pageIndex by remember { mutableIntStateOf(0) }
    val page = GUIDE_PAGES[pageIndex]
    val isLast = pageIndex == GUIDE_PAGES.lastIndex

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(BgDark)
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Top Bar: Brand + Skip / Close
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isFirstTime) "WELCOME TO IRONPULSE" else "IRONPULSE APP GUIDE",
                        color = CyanAccent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Text(
                        text = "Quick Feature Walkthrough",
                        color = TextPrimary,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
                if (isFirstTime) {
                    TextButton(onClick = onDismiss) {
                        Text("Skip Guide", color = TextMuted, fontSize = 12.sp)
                    }
                } else {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close Guide", tint = TextPrimary)
                    }
                }
            }

            // Progress Bar
            LinearProgressIndicator(
                progress = { (pageIndex + 1).toFloat() / GUIDE_PAGES.size.toFloat() },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = page.accent,
                trackColor = SurfaceElevated,
            )

            // Quick-Jump Feature Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                GUIDE_PAGES.forEachIndexed { idx, p ->
                    val selected = idx == pageIndex
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) p.accent.copy(alpha = 0.24f) else SurfaceDark)
                            .border(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) p.accent else BorderSubtle,
                                shape = RoundedCornerShape(10.dp),
                            )
                            .clickable { pageIndex = idx }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = "${idx + 1}. ${p.shortTab}",
                            color = if (selected) Color.White else TextMuted,
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium,
                        )
                    }
                }
            }

            // Main Scrollable Guide Content
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Hero Feature Card
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(page.gradient)
                        .border(1.dp, page.accent.copy(alpha = 0.65f), RoundedCornerShape(18.dp))
                        .padding(18.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.28f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(page.icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                            }
                            Text(
                                text = page.badge,
                                color = GoldPr,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                            )
                        }
                        Text(
                            text = page.title,
                            color = Color.White,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.ExtraBold,
                            lineHeight = 27.sp,
                        )
                        Text(
                            text = page.subtitle,
                            color = Color.White.copy(alpha = 0.88f),
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                        )
                    }
                }

                // Detailed Feature Breakdown Cards
                page.tips.forEach { tip ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(SurfaceDark)
                            .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp))
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = page.accent,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(18.dp),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = tip.title,
                                color = TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = tip.detail,
                                color = TextMuted,
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                            )
                        }
                    }
                }

                // Highlighted Pro Tip / Permanent Re-Open Reminder Box
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (isLast) EmeraldPr.copy(alpha = 0.16f) else page.accent.copy(alpha = 0.13f),
                        )
                        .border(
                            width = if (isLast) 1.5.dp else 1.dp,
                            color = if (isLast) EmeraldPr else page.accent.copy(alpha = 0.5f),
                            shape = RoundedCornerShape(14.dp),
                        )
                        .padding(14.dp),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        if (isLast) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = null,
                                tint = EmeraldPr,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (isLast) {
                                Text(
                                    text = "RE-OPEN THIS GUIDE ANYTIME",
                                    color = EmeraldPr,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                )
                            }
                            Text(
                                text = page.proTip,
                                color = TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Medium,
                                lineHeight = 18.sp,
                            )
                        }
                    }
                }

                if (!isLast) {
                    Text(
                        text = "You can always view this guide again later from the top-right ⋮ menu → App Feature Guide.",
                        color = TextMuted,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                    )
                }
            }

            // Bottom Navigation Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (pageIndex > 0) {
                    OutlinedButton(
                        onClick = { pageIndex-- },
                        modifier = Modifier.height(50.dp),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Back")
                    }
                }
                Button(
                    onClick = {
                        if (isLast) onDismiss() else pageIndex++
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isLast) EmeraldPr else page.accent,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text(
                        text = if (isLast) "Got It — Let's Train! 🚀" else "Next: ${GUIDE_PAGES[pageIndex + 1].shortTab}",
                        color = if (isLast || page.accent == AmberSecondary || page.accent == EmeraldPr || page.accent == SunsetOrange || page.accent == CyanAccent) Color.Black else Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 14.sp,
                    )
                    if (!isLast) {
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            tint = if (page.accent == AmberSecondary || page.accent == EmeraldPr || page.accent == SunsetOrange || page.accent == CyanAccent) Color.Black else Color.White,
                        )
                    }
                }
            }
        }
    }
}
