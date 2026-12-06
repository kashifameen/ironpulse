package com.ironpulse.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ironpulse.app.IronPulseViewModel
import com.ironpulse.app.data.MotivationLibrary
import com.ironpulse.app.data.ProgressiveOverloadEngine
import com.ironpulse.app.ui.theme.BgDark
import com.ironpulse.app.ui.theme.BorderSubtle
import com.ironpulse.app.ui.theme.CyanAccent
import com.ironpulse.app.ui.theme.EmeraldPr
import com.ironpulse.app.ui.theme.GoldPr
import com.ironpulse.app.ui.theme.HeroBlueGradient
import com.ironpulse.app.ui.theme.MagentaAccent
import com.ironpulse.app.ui.theme.QuotePurpleGradient
import com.ironpulse.app.ui.theme.SurfaceDark
import com.ironpulse.app.ui.theme.SurfaceElevated
import com.ironpulse.app.ui.theme.TextMuted
import com.ironpulse.app.ui.theme.TextPrimary
import com.ironpulse.app.ui.theme.goalAccentColor

private data class GoalOption(
    val key: String,
    val emoji: String,
    val title: String,
    val subtitle: String,
)

private val GOAL_OPTIONS = listOf(
    GoalOption(
        key = "muscle_building",
        emoji = "💪",
        title = "Build Muscle (Hypertrophy)",
        subtitle = "8–12 rep hypertrophy progression, muscle volume & recovery tracking",
    ),
    GoalOption(
        key = "strength",
        emoji = "🏋️",
        title = "Build Raw Strength",
        subtitle = "Heavy compound lifts, 3–6 rep progression & estimated 1RM PRs",
    ),
    GoalOption(
        key = "fat_loss",
        emoji = "🔥",
        title = "Fat Loss & Conditioning",
        subtitle = "Higher rep density, shorter rest timers & bodyweight goal tracking",
    ),
    GoalOption(
        key = "athletic",
        emoji = "⚡",
        title = "Athletic Performance",
        subtitle = "Explosive power, balanced split & all-around fitness",
    ),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(vm: IronPulseViewModel) {
    val settings by vm.settings.collectAsState()
    val measurements by vm.measurements.collectAsState()
    val latestWeight = remember(measurements, settings.startingBodyWeight) {
        measurements.firstOrNull { it.bodyWeight != null }?.bodyWeight ?: settings.startingBodyWeight
    }

    var step by remember { mutableIntStateOf(0) } // 0 = Profile (Name, Age, Weight), 1 = Goals & Schedule

    var name by remember { mutableStateOf(settings.username) }
    var ageText by remember { mutableStateOf(settings.userAge?.toString().orEmpty()) }
    val initialCm = settings.userHeightCm ?: 176
    val initialHeightFtIn = remember(initialCm) {
        com.ironpulse.app.data.NutritionEngine.cmToFeetInches(initialCm)
    }
    var useFeetInchesHeight by remember { mutableStateOf(true) }
    var heightFeetText by remember { mutableStateOf(initialHeightFtIn.first.toString()) }
    var heightInchesText by remember { mutableStateOf(initialHeightFtIn.second.toString()) }
    var heightCmText by remember { mutableStateOf(initialCm.toString()) }
    val computedHeightCm = remember(useFeetInchesHeight, heightFeetText, heightInchesText, heightCmText) {
        if (useFeetInchesHeight) {
            val ft = heightFeetText.toIntOrNull()
            val inch = heightInchesText.toIntOrNull() ?: 0
            if (ft != null && ft in 3..8) {
                com.ironpulse.app.data.NutritionEngine.feetInchesToCm(ft, inch.coerceIn(0, 11))
            } else null
        } else {
            heightCmText.toIntOrNull()?.takeIf { it in 120..230 }
        }
    }
    var gender by remember { mutableStateOf(settings.userGender) }
    var weightUnit by remember { mutableStateOf(settings.weightUnit) }
    var weightText by remember {
        mutableStateOf(latestWeight?.let { ProgressiveOverloadEngine.formatWeight(it) }.orEmpty())
    }
    var goalWeightText by remember {
        mutableStateOf(settings.goalBodyWeight?.let { ProgressiveOverloadEngine.formatWeight(it) }.orEmpty())
    }

    var selectedGoal by remember { mutableStateOf(settings.fitnessGoal) }
    var daysPerWeek by remember { mutableIntStateOf(settings.weeklyWorkoutGoal.coerceIn(2, 6)) }
    var equipmentProfile by remember { mutableStateOf("full_gym") }
    var experienceLevel by remember { mutableStateOf(settings.experienceLevel) }
    var autoBuildPlan by remember { mutableStateOf(true) }

    val welcomeCurated = remember { MotivationLibrary.curatedQuoteForToday(0) }
    val welcomeQuote = welcomeCurated.text
    val welcomeAuthor = welcomeCurated.attribution

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgDark)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 22.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Brand & Step Indicator
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.FitnessCenter, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(6.dp))
                Text("IRON", color = CyanAccent, fontWeight = FontWeight.Black, fontSize = 20.sp)
                Text("PULSE", color = TextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
            }
            TextButton(onClick = { vm.skipOnboarding() }) {
                Text("Skip for now", color = TextMuted, fontSize = 12.sp)
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = if (step == 0) "STEP 1 OF 2 • ABOUT YOU" else "STEP 2 OF 2 • GOALS & FUEL",
                    color = CyanAccent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
                Text(
                    text = if (step == 0) "50%" else "100%",
                    color = EmeraldPr,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            LinearProgressIndicator(
                progress = { if (step == 0) 0.5f else 1f },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp)),
                color = EmeraldPr,
                trackColor = SurfaceElevated,
            )
        }

        // Hero Welcome Banner
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(HeroBlueGradient)
                .border(1.dp, CyanAccent.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
                .padding(18.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = if (step == 0) "Welcome! Let's build your profile" else "Training + Halal Meal Prep, Unified",
                    color = Color.White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
                Text(
                    text = if (step == 0) {
                        "Tell IronPulse your name, age, height & weight so we can tailor both your workouts AND your daily Halal calorie & protein targets."
                    } else {
                        "Pick your primary fitness goal and weekly schedule — IronPulse automatically builds your workout plan & daily macro targets."
                    },
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                )
            }
        }

        if (step == 0) {
            // STEP 1: Name, Age, Height, Gender, Weight Unit, Current & Goal Weight
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SurfaceDark, RoundedCornerShape(16.dp))
                    .border(1.dp, BorderSubtle, RoundedCornerShape(16.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Your Name") },
                    placeholder = { Text("e.g. Kashif") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                )

                OutlinedTextField(
                    value = ageText,
                    onValueChange = { txt -> ageText = txt.filter { it.isDigit() }.take(3) },
                    label = { Text("Age (years)") },
                    placeholder = { Text("28") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                )

                // Dedicated, Spacious Height Section — Feet & Inches by default!
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (useFeetInchesHeight) "Height (Feet & Inches)" else "Height (Centimetres)",
                            color = TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                                selected = useFeetInchesHeight,
                                onClick = {
                                    if (!useFeetInchesHeight) {
                                        val cm = heightCmText.toIntOrNull()?.coerceIn(120, 230) ?: 176
                                        val (f, i) = com.ironpulse.app.data.NutritionEngine.cmToFeetInches(cm)
                                        heightFeetText = f.toString()
                                        heightInchesText = i.toString()
                                        useFeetInchesHeight = true
                                    }
                                },
                                label = { Text("ft & in", fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                            )
                            FilterChip(
                                selected = !useFeetInchesHeight,
                                onClick = {
                                    if (useFeetInchesHeight) {
                                        val cm = computedHeightCm ?: 176
                                        heightCmText = cm.toString()
                                        useFeetInchesHeight = false
                                    }
                                },
                                label = { Text("cm", fontSize = 11.sp) },
                            )
                        }
                    }

                    if (useFeetInchesHeight) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = heightFeetText,
                                onValueChange = { txt ->
                                    heightFeetText = txt.filter { it.isDigit() }.take(1)
                                },
                                label = { Text("Feet") },
                                placeholder = { Text("5") },
                                suffix = { Text("ft", color = CyanAccent, fontWeight = FontWeight.Bold) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                            )
                            OutlinedTextField(
                                value = heightInchesText,
                                onValueChange = { txt ->
                                    val clean = txt.filter { it.isDigit() }.take(2)
                                    val num = clean.toIntOrNull()
                                    heightInchesText = if (num != null && num > 11) "11" else clean
                                },
                                label = { Text("Inches") },
                                placeholder = { Text("9") },
                                suffix = { Text("in", color = CyanAccent, fontWeight = FontWeight.Bold) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                            )
                        }
                    } else {
                        OutlinedTextField(
                            value = heightCmText,
                            onValueChange = { txt -> heightCmText = txt.filter { it.isDigit() }.take(3) },
                            label = { Text("Height") },
                            placeholder = { Text("176") },
                            suffix = { Text("cm", color = CyanAccent, fontWeight = FontWeight.Bold) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                        )
                    }

                    computedHeightCm?.let { cm ->
                        val (dispFt, dispIn) = com.ironpulse.app.data.NutritionEngine.cmToFeetInches(cm)
                        Text(
                            text = "Your height: $dispFt ft $dispIn in ($cm cm)",
                            color = CyanAccent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = gender == "male", onClick = { gender = "male" }, label = { Text("Male") })
                    FilterChip(selected = gender == "female", onClick = { gender = "female" }, label = { Text("Female") })
                    FilterChip(selected = weightUnit == "kg", onClick = { weightUnit = "kg" }, label = { Text("kg") })
                    FilterChip(selected = weightUnit == "lb", onClick = { weightUnit = "lb" }, label = { Text("lb") })
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = weightText,
                        onValueChange = { weightText = it },
                        label = { Text("Current Weight ($weightUnit)") },
                        placeholder = { Text(if (weightUnit == "kg") "80" else "176") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                    )
                    OutlinedTextField(
                        value = goalWeightText,
                        onValueChange = { goalWeightText = it },
                        label = { Text("Goal ($weightUnit, opt)") },
                        placeholder = { Text(if (weightUnit == "kg") "75" else "165") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                    )
                }
            }

            // Motivational Quote Card
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(QuotePurpleGradient)
                    .border(1.dp, MagentaAccent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                    .padding(14.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("${welcomeCurated.badge} • DAY ONE", color = GoldPr, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                    Text(
                        text = "\"$welcomeQuote\"",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontStyle = FontStyle.Italic,
                        lineHeight = 19.sp,
                    )
                    Text("— $welcomeAuthor", color = Color.White.copy(alpha = 0.75f), fontSize = 11.sp)
                }
            }

            Button(
                onClick = { step = 1 },
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPr),
                modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                Text("Next: Choose Your Goals", color = Color.Black, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                Spacer(Modifier.width(6.dp))
                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = Color.Black)
            }
        } else {
            // STEP 2: Primary Fitness Goal, Days/Week, Equipment, Experience
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("1. Primary Fitness Goal", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                GOAL_OPTIONS.forEach { opt ->
                    val isSelected = selectedGoal == opt.key
                    val accent = goalAccentColor(opt.key)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isSelected) accent.copy(alpha = 0.2f) else SurfaceDark)
                            .border(
                                width = if (isSelected) 2.dp else 1.dp,
                                color = if (isSelected) accent else BorderSubtle,
                                shape = RoundedCornerShape(14.dp),
                            )
                            .clickable { selectedGoal = opt.key }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = "${opt.emoji}  ${opt.title}",
                                color = if (isSelected) Color.White else TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = opt.subtitle,
                                color = if (isSelected) Color.White.copy(alpha = 0.85f) else TextMuted,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                            )
                        }
                        if (isSelected) {
                            Spacer(Modifier.width(8.dp))
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = accent, modifier = Modifier.size(24.dp))
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SurfaceDark, RoundedCornerShape(16.dp))
                    .border(1.dp, BorderSubtle, RoundedCornerShape(16.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("2. Training Days per Week ($daysPerWeek days)", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(2, 3, 4, 5, 6).forEach { d ->
                        FilterChip(
                            selected = daysPerWeek == d,
                            onClick = { daysPerWeek = d },
                            label = { Text("$d days", fontSize = 12.sp) },
                        )
                    }
                }

                Text("3. Equipment Access", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        "full_gym" to "Full Gym",
                        "dumbbells_only" to "Dumbbells Only",
                        "bodyweight" to "Bodyweight",
                    ).forEach { (key, label) ->
                        FilterChip(
                            selected = equipmentProfile == key,
                            onClick = { equipmentProfile = key },
                            label = { Text(label, fontSize = 12.sp) },
                        )
                    }
                }

                Text("4. Experience Level", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        "beginner" to "Beginner",
                        "intermediate" to "Intermediate",
                        "advanced" to "Advanced",
                    ).forEach { (key, label) ->
                        FilterChip(
                            selected = experienceLevel == key,
                            onClick = { experienceLevel = key },
                            label = { Text(label, fontSize = 12.sp) },
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Tailor my starter plan automatically", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text("Generates an optimal split matched to your goal & days", color = TextMuted, fontSize = 11.sp)
                    }
                    Switch(checked = autoBuildPlan, onCheckedChange = { autoBuildPlan = it })
                }
            }

            // Live Calculated Daily Macro Fuel Preview (synced to Clean Cooking & Macro Tracker!)
            val previewTargets = remember(weightText, computedHeightCm, ageText, gender, weightUnit, selectedGoal, daysPerWeek) {
                com.ironpulse.app.data.NutritionEngine.calculateTargets(
                    settings = settings.copy(
                        userAge = ageText.toIntOrNull() ?: 28,
                        userHeightCm = computedHeightCm ?: 176,
                        userGender = gender,
                        startingBodyWeight = weightText.toDoubleOrNull() ?: 80.0,
                        weightUnit = weightUnit,
                        fitnessGoal = selectedGoal,
                        weeklyWorkoutGoal = daysPerWeek,
                    ),
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(EmeraldPr.copy(alpha = 0.14f))
                    .border(1.dp, EmeraldPr.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                    .padding(12.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("🍳 YOUR DAILY NUTRITION TARGET (${previewTargets.goalLabel.uppercase()})", color = EmeraldPr, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                    Text(
                        "${previewTargets.targetCalories} kcal • ${previewTargets.targetProteinGrams}g Protein • ${previewTargets.targetCarbsGrams}g Carbs • ${previewTargets.targetFatGrams}g Fat",
                        color = TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text("Auto-synced with Clean Cooking's 500 Halal High-Protein recipes & Barcode Scanner", color = TextMuted, fontSize = 11.sp)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = { step = 0 },
                    modifier = Modifier.height(54.dp),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("Back")
                }
                Button(
                    onClick = {
                        vm.completeOnboarding(
                            name = name.trim(),
                            age = ageText.toIntOrNull()?.takeIf { it in 10..110 },
                            heightCm = computedHeightCm?.takeIf { it in 120..230 },
                            gender = gender,
                            weightUnit = weightUnit,
                            currentWeight = weightText.toDoubleOrNull()?.takeIf { it > 0.0 },
                            goalWeight = goalWeightText.toDoubleOrNull()?.takeIf { it > 0.0 },
                            fitnessGoal = selectedGoal,
                            daysPerWeek = daysPerWeek,
                            equipmentProfile = equipmentProfile,
                            experienceLevel = experienceLevel,
                            autoBuildPlan = autoBuildPlan,
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldPr),
                    modifier = Modifier.weight(1f).height(54.dp),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text("Finish & View App Guide 🚀", color = Color.Black, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                }
            }
        }

        Spacer(Modifier.height(24.dp))
    }
}
