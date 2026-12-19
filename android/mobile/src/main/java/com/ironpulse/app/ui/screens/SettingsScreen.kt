package com.ironpulse.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.health.connect.client.PermissionController
import com.ironpulse.app.IronPulseViewModel
import com.ironpulse.app.data.AppUpdateState
import com.ironpulse.app.data.AppUpdater
import com.ironpulse.app.data.HealthConnectAvailability
import com.ironpulse.app.data.HealthConnectSyncManager
import com.ironpulse.app.data.ProgressiveOverloadEngine
import com.ironpulse.app.ui.theme.BgDark
import com.ironpulse.app.ui.theme.CyanAccent
import com.ironpulse.app.ui.theme.ElectricBlue
import com.ironpulse.app.ui.theme.EmeraldPr
import com.ironpulse.app.ui.theme.GoldPr
import com.ironpulse.app.ui.theme.PurpleAccent
import com.ironpulse.app.ui.theme.SunsetOrange
import com.ironpulse.app.ui.theme.SurfaceDark
import com.ironpulse.app.ui.theme.TealBright
import com.ironpulse.app.ui.theme.TextMuted
import com.ironpulse.app.ui.theme.TextPrimary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    vm: IronPulseViewModel,
    onClose: (() -> Unit)? = null,
    onOpenFeatureGuide: (() -> Unit)? = null,
    onOpenUpdateDialog: (() -> Unit)? = null,
    onOpenWidgetsStudio: () -> Unit = {},
) {
    val context = LocalContext.current
    val settings by vm.settings.collectAsState()
    val connectedWatch by vm.connectedWatch.collectAsState()
    val syncMessage by vm.syncMessage.collectAsState()
    val fitbitStatus by vm.fitbitStatus.collectAsState()
    val fitbitSnapshot by vm.fitbitSnapshot.collectAsState()
    val healthConnectAvailability by vm.healthConnectAvailability.collectAsState()
    val healthConnectGranted by vm.healthConnectGranted.collectAsState()
    val biometricsSyncing by vm.biometricsSyncing.collectAsState()
    val biometricsSyncStatus by vm.biometricsSyncStatus.collectAsState()
    val dailyReminders by vm.dailyReminders.collectAsState()
    val barcodeApiStatus by vm.barcodeApiStatus.collectAsState()
    val appUpdateState by vm.appUpdateState.collectAsState()
    val vaultCount = vm.customBarcodedFoods.collectAsState().value.size
    val cacheCount = vm.barcodeCache.collectAsState().value.size

    val hcContract = remember {
        runCatching { PermissionController.createRequestPermissionResultContract() }.getOrNull()
    }
    var hcPromptGaveNothing by remember { mutableStateOf(false) }
    val hcPermissionLauncher = if (hcContract != null) {
        rememberLauncherForActivityResult(contract = hcContract) { granted ->
            hcPromptGaveNothing = granted.isEmpty()
            vm.onHealthConnectPermissionsResult(granted)
        }
    } else null
    val healthConnectMissing by vm.healthConnectMissing.collectAsState()
    val allowAllInHealthConnect = com.ironpulse.app.ui.rememberHealthConnectAllowAll(vm) { hcPromptGaveNothing = true }

    val backupScope = rememberCoroutineScope()
    var backupStatus by remember { mutableStateOf<String?>(null) }
    val corruptFiles = remember { vm.corruptDataFiles() }
    val backupExportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        backupScope.launch {
            backupStatus = withContext(Dispatchers.IO) {
                runCatching {
                    val data = vm.exportBackupJson()
                    context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(data.toByteArray(Charsets.UTF_8)) }
                        ?: error("Could not open file")
                    "✅ Backup saved (${data.length / 1024} KB)"
                }.getOrElse { "❌ Backup failed: ${it.message}" }
            }
        }
    }
    val backupImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        backupScope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull()
            }
            backupStatus = if (text == null) "❌ Could not read file" else {
                vm.importBackupJson(text).fold(
                    onSuccess = { "✅ Restored $it data files" },
                    onFailure = { "❌ Restore failed: ${it.message}" },
                )
            }
        }
    }

    var serverUrl by remember(settings.serverUrl) { mutableStateOf(settings.serverUrl) }
    var fitbitMcpUrl by remember(settings.fitbitMcpUrl) { mutableStateOf(settings.fitbitMcpUrl) }
    var fitbitMcpToken by remember(settings.fitbitMcpToken) { mutableStateOf(settings.fitbitMcpToken) }
    var usdaApiKey by remember(settings.usdaApiKey) { mutableStateOf(settings.usdaApiKey) }
    var fatSecretClientId by remember(settings.fatSecretClientId) { mutableStateOf(settings.fatSecretClientId) }
    var fatSecretClientSecret by remember(settings.fatSecretClientSecret) { mutableStateOf(settings.fatSecretClientSecret) }
    var nutritionixAppId by remember(settings.nutritionixAppId) { mutableStateOf(settings.nutritionixAppId) }
    var nutritionixAppKey by remember(settings.nutritionixAppKey) { mutableStateOf(settings.nutritionixAppKey) }
    var edamamAppId by remember(settings.edamamAppId) { mutableStateOf(settings.edamamAppId) }
    var edamamAppKey by remember(settings.edamamAppKey) { mutableStateOf(settings.edamamAppKey) }
    var upcItemDbApiKey by remember(settings.upcItemDbApiKey) { mutableStateOf(settings.upcItemDbApiKey) }
    var email by remember(settings.userEmail) { mutableStateOf(settings.userEmail) }
    var username by remember(settings.username) { mutableStateOf(settings.username) }
    var ageText by remember(settings.userAge) { mutableStateOf(settings.userAge?.toString().orEmpty()) }
    val initCm = settings.userHeightCm ?: 176
    val initFtIn = remember(initCm) {
        com.ironpulse.app.data.NutritionEngine.cmToFeetInches(initCm)
    }
    var useFeetInchesHeight by remember { mutableStateOf(true) }
    var heightFeetText by remember { mutableStateOf(initFtIn.first.toString()) }
    var heightInchesText by remember { mutableStateOf(initFtIn.second.toString()) }
    var heightCmText by remember { mutableStateOf(initCm.toString()) }
    var password by remember { mutableStateOf("") }
    var goalWeightText by remember(settings.goalBodyWeight) {
        mutableStateOf(settings.goalBodyWeight?.let { ProgressiveOverloadEngine.formatWeight(it) } ?: "")
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgDark)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Settings & Sync", color = TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            if (onClose != null) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = TextPrimary)
                }
            }
        }

        // Help, App Feature Guide & Built-In Auto-Updater Card
        val isPermKey = vm.installedCertPrefix.equals(AppUpdater.EXPECTED_PERMANENT_CERT_PREFIX, ignoreCase = true)
        val hasUpdate = appUpdateState is AppUpdateState.Available || appUpdateState is AppUpdateState.ReadyToInstall
        Card(
            colors = CardDefaults.cardColors(containerColor = SurfaceDark),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, EmeraldPr.copy(alpha = 0.55f), RoundedCornerShape(14.dp)),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("App Guide & Built-In Auto-Updater", color = EmeraldPr, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                Text(
                    text = "Installed: v${vm.installedVersionName} (Build ${vm.installedVersionCode}) • " +
                        if (isPermKey) "Key ${vm.installedCertPrefix}… ✓ Permanent" else "Key ${vm.installedCertPrefix}…",
                    color = CyanAccent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "Re-open the walkthrough anytime or download & install new releases directly inside IronPulse without using a browser.",
                    color = TextMuted,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            onClose?.invoke()
                            if (onOpenFeatureGuide != null) onOpenFeatureGuide() else vm.openFeatureGuide()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldPr),
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, tint = Color.Black)
                        Spacer(Modifier.width(5.dp))
                        Text("App Guide", color = Color.Black, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                    }
                    Button(
                        onClick = {
                            onClose?.invoke()
                            if (onOpenUpdateDialog != null) onOpenUpdateDialog() else vm.openUpdateDialog()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (hasUpdate) SunsetOrange else CyanAccent,
                        ),
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(Icons.Default.SystemUpdate, contentDescription = null, tint = Color.Black)
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = if (hasUpdate) "Update Now!" else "Check Updates",
                            color = Color.Black,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 12.sp,
                        )
                    }
                }
            }
        }

        // Athlete Profile Card (Name, Age, Height ft/in, Goal & Re-run Setup)
        Card(
            colors = CardDefaults.cardColors(containerColor = SurfaceDark),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, CyanAccent.copy(alpha = 0.4f), RoundedCornerShape(14.dp)),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Athlete Profile & Macro Baseline", color = CyanAccent, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                OutlinedTextField(
                    value = username,
                    onValueChange = {
                        username = it
                        vm.updateSettings { s -> s.copy(username = it) }
                    },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = ageText,
                    onValueChange = { txt ->
                        val clean = txt.filter { it.isDigit() }.take(3)
                        ageText = clean
                        vm.updateSettings { s -> s.copy(userAge = clean.toIntOrNull()) }
                    },
                    label = { Text("Age (years)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                // Dedicated Spacious Height (Feet & Inches / cm) Controls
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
                                    val cm = heightCmText.toIntOrNull()?.coerceIn(120, 230) ?: (settings.userHeightCm ?: 176)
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
                                    heightCmText = (settings.userHeightCm ?: 176).toString()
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
                                val clean = txt.filter { it.isDigit() }.take(1)
                                heightFeetText = clean
                                val ft = clean.toIntOrNull()
                                if (ft != null && ft in 3..8) {
                                    val inch = (heightInchesText.toIntOrNull() ?: 0).coerceIn(0, 11)
                                    val cm = com.ironpulse.app.data.NutritionEngine.feetInchesToCm(ft, inch)
                                    heightCmText = cm.toString()
                                    vm.updateSettings { s -> s.copy(userHeightCm = cm) }
                                }
                            },
                            label = { Text("Feet") },
                            placeholder = { Text("5") },
                            suffix = { Text("ft", color = CyanAccent, fontWeight = FontWeight.Bold) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = heightInchesText,
                            onValueChange = { txt ->
                                val raw = txt.filter { it.isDigit() }.take(2)
                                val num = raw.toIntOrNull()
                                val clean = if (num != null && num > 11) "11" else raw
                                heightInchesText = clean
                                val ft = heightFeetText.toIntOrNull()
                                if (ft != null && ft in 3..8) {
                                    val inch = (clean.toIntOrNull() ?: 0).coerceIn(0, 11)
                                    val cm = com.ironpulse.app.data.NutritionEngine.feetInchesToCm(ft, inch)
                                    heightCmText = cm.toString()
                                    vm.updateSettings { s -> s.copy(userHeightCm = cm) }
                                }
                            },
                            label = { Text("Inches") },
                            placeholder = { Text("9") },
                            suffix = { Text("in", color = CyanAccent, fontWeight = FontWeight.Bold) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                } else {
                    OutlinedTextField(
                        value = heightCmText,
                        onValueChange = { txt ->
                            val clean = txt.filter { it.isDigit() }.take(3)
                            heightCmText = clean
                            clean.toIntOrNull()?.takeIf { it in 120..230 }?.let { cm ->
                                val (f, i) = com.ironpulse.app.data.NutritionEngine.cmToFeetInches(cm)
                                heightFeetText = f.toString()
                                heightInchesText = i.toString()
                                vm.updateSettings { s -> s.copy(userHeightCm = cm) }
                            }
                        },
                        label = { Text("Height") },
                        placeholder = { Text("176") },
                        suffix = { Text("cm", color = CyanAccent, fontWeight = FontWeight.Bold) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                settings.userHeightCm?.let { cm ->
                    val (dispFt, dispIn) = com.ironpulse.app.data.NutritionEngine.cmToFeetInches(cm)
                    Text(
                        text = "Saved height: $dispFt ft $dispIn in ($cm cm)",
                        color = CyanAccent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                Text("Primary Fitness Goal", color = TextMuted, fontSize = 12.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        "muscle_building" to "💪 Build Muscle",
                        "strength" to "🏋️ Strength",
                        "fat_loss" to "🔥 Fat Loss",
                        "athletic" to "⚡ Athletic",
                    ).forEach { (key, label) ->
                        FilterChip(
                            selected = settings.fitnessGoal == key,
                            onClick = { vm.updateSettings { it.copy(fitnessGoal = key) } },
                            label = { Text(label, fontSize = 11.sp) },
                        )
                    }
                }

                OutlinedButton(
                    onClick = {
                        onClose?.invoke()
                        vm.resetOnboarding()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Re-run Welcome Profile & Goal Setup", color = PurpleAccent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Pro Barcode Scanner & Multi-Database Food APIs Card (a Labs extra while MyFitnessPal owns the diary)
        val foodApisVisible = settings.labsEnabled || settings.foodSource != com.ironpulse.shared.FoodSource.MYFITNESSPAL
        if (foodApisVisible) Card(
            colors = CardDefaults.cardColors(containerColor = SurfaceDark),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, EmeraldPr.copy(alpha = 0.45f), RoundedCornerShape(14.dp)),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Barcode Scanner & Food Databases", color = EmeraldPr, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                Text(
                    "Active Offline: $vaultCount Personal Vault foods • $cacheCount Cached barcodes.\n" +
                        "Live Free DBs: Open Food Facts (4M+), USDA FDC (Demo/Key) & UPCitemdb (100/day). Add free API keys below to unlock even more UK/US & restaurant barcodes!",
                    color = TextMuted,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Beep Sound on Barcode Lock", color = TextPrimary, fontSize = 13.sp)
                    Switch(
                        checked = settings.barcodeBeepEnabled,
                        onCheckedChange = { on -> vm.updateSettings { it.copy(barcodeBeepEnabled = on) } },
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Haptic Vibrate on Scan", color = TextPrimary, fontSize = 13.sp)
                    Switch(
                        checked = settings.barcodeVibrateEnabled,
                        onCheckedChange = { on -> vm.updateSettings { it.copy(barcodeVibrateEnabled = on) } },
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Use VPS Proxy for FatSecret", color = TextPrimary, fontSize = 13.sp)
                        Text("Routes FatSecret via ${settings.serverUrl} (static IP whitelist)", color = TextMuted, fontSize = 11.sp)
                    }
                    Switch(
                        checked = settings.useServerBarcodeProxy,
                        onCheckedChange = { on -> vm.updateSettings { it.copy(useServerBarcodeProxy = on) } },
                    )
                }

                // 1. USDA FoodData Central (Free personal key = 1,000 req/hr!)
                Text("1. USDA FoodData Central (fdc.nal.usda.gov — Free 1,000/hr)", color = CyanAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = usdaApiKey,
                    onValueChange = {
                        usdaApiKey = it
                        vm.updateSettings { s -> s.copy(usdaApiKey = it) }
                    },
                    label = { Text("USDA FDC API Key (blank = free DEMO_KEY)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                // 2. FatSecret Platform API (1.9M+ UK/Global Supermarket Barcodes!)
                Text("2. FatSecret Platform (platform.fatsecret.com — 1.9M+ UK/Global)", color = CyanAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("GB" to "🇬🇧 UK (GB)", "US" to "🇺🇸 US", "CA" to "🇨🇦 CA", "AU" to "🇦🇺 AU", "FR" to "🇫🇷 EU").forEach { (code, label) ->
                        FilterChip(
                            selected = settings.fatSecretRegion.equals(code, ignoreCase = true),
                            onClick = { vm.updateSettings { it.copy(fatSecretRegion = code) } },
                            label = { Text(label, fontSize = 11.sp) },
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = fatSecretClientId,
                        onValueChange = {
                            fatSecretClientId = it
                            vm.updateSettings { s -> s.copy(fatSecretClientId = it) }
                        },
                        label = { Text("FatSecret Client ID") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = fatSecretClientSecret,
                        onValueChange = {
                            fatSecretClientSecret = it
                            vm.updateSettings { s -> s.copy(fatSecretClientSecret = it) }
                        },
                        label = { Text("Client Secret") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }

                // 3. Nutritionix API v2 (800K+ Branded & Restaurants)
                Text("3. Nutritionix API (developer.nutritionix.com — Branded/Menus)", color = CyanAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = nutritionixAppId,
                        onValueChange = {
                            nutritionixAppId = it
                            vm.updateSettings { s -> s.copy(nutritionixAppId = it) }
                        },
                        label = { Text("Nutritionix App ID") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = nutritionixAppKey,
                        onValueChange = {
                            nutritionixAppKey = it
                            vm.updateSettings { s -> s.copy(nutritionixAppKey = it) }
                        },
                        label = { Text("App Key") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }

                // 4. Edamam Food Database API v2 (900K+ Foods)
                Text("4. Edamam Food Database (developer.edamam.com — 900K+ Foods)", color = CyanAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = edamamAppId,
                        onValueChange = {
                            edamamAppId = it
                            vm.updateSettings { s -> s.copy(edamamAppId = it) }
                        },
                        label = { Text("Edamam App ID") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = edamamAppKey,
                        onValueChange = {
                            edamamAppKey = it
                            vm.updateSettings { s -> s.copy(edamamAppKey = it) }
                        },
                        label = { Text("App Key") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }

                // 5. UPCitemdb (Optional Paid Key; free 100/day works automatically)
                OutlinedTextField(
                    value = upcItemDbApiKey,
                    onValueChange = {
                        upcItemDbApiKey = it
                        vm.updateSettings { s -> s.copy(upcItemDbApiKey = it) }
                    },
                    label = { Text("UPCitemdb Key (optional — 100/day free built in)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Button(
                    onClick = { vm.testBarcodeApis() },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("Test All Connected Food APIs", fontWeight = FontWeight.Bold)
                }
                barcodeApiStatus?.let { status ->
                    Text(status, color = CyanAccent, fontSize = 12.sp, lineHeight = 17.sp)
                }
            }
        }

        // Home Screen Widgets & Daily Reminders Studio Entry Card
        Card(
            colors = CardDefaults.cardColors(containerColor = SurfaceDark),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, EmeraldPr.copy(alpha = 0.45f), RoundedCornerShape(14.dp)),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Home Screen Widgets & Daily Reminders", color = TextPrimary, fontWeight = FontWeight.Bold)
                        Text(
                            text = "Pin Water (+500ml/+1L), Macros & Workout, Daily Habits (${dailyReminders.count { it.enabled }} active) & Biometrics widgets",
                            color = TextMuted,
                            fontSize = 12.sp,
                        )
                    }
                }
                Button(
                    onClick = onOpenWidgetsStudio,
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldPr),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Default.Widgets, contentDescription = null, tint = Color.Black)
                    Spacer(Modifier.width(6.dp))
                    Text("Open Widgets & Reminders Studio", color = Color.Black, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                }
            }
        }

        // Wear OS Companion Status & Live Telemetry Pull
        Card(
            colors = CardDefaults.cardColors(containerColor = SurfaceDark),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Wear OS Companion", color = TextPrimary, fontWeight = FontWeight.Bold)
                        Text(
                            text = connectedWatch?.let { "Connected: $it" }
                                ?: "No paired watch detected (install IronPulse Watch APK)",
                            color = if (connectedWatch != null) EmeraldPr else TextMuted,
                            fontSize = 12.sp,
                        )
                    }
                    OutlinedButton(onClick = { vm.refreshConnectedWatch() }) {
                        Text("Refresh")
                    }
                }
                OutlinedButton(
                    onClick = { vm.syncAllBiometricsNow(triggerWatchPull = true) },
                    enabled = !biometricsSyncing,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text(
                        text = if (biometricsSyncing) "Syncing Watch HR & Steps..." else "Pull Watch HR & Steps Now",
                        color = CyanAccent,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                    )
                }
            }
        }

        // Android Health Connect (Fitbit Air / Pixel Watch / Galaxy Watch)
        Card(
            colors = CardDefaults.cardColors(containerColor = SurfaceDark),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, TealBright.copy(alpha = 0.45f), RoundedCornerShape(14.dp)),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val availabilityLabel = when (healthConnectAvailability) {
                    HealthConnectAvailability.AVAILABLE -> if (healthConnectGranted) "Connected & Granted" else "Available (Not Connected)"
                    HealthConnectAvailability.NOT_INSTALLED -> "Install Health Connect from Play Store"
                    HealthConnectAvailability.NOT_SUPPORTED -> "Unsupported on this device"
                }
                val availabilityColor = when {
                    healthConnectAvailability == HealthConnectAvailability.AVAILABLE && healthConnectGranted -> EmeraldPr
                    healthConnectAvailability == HealthConnectAvailability.AVAILABLE -> CyanAccent
                    else -> SunsetOrange
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        "Android Health Connect (MyFitnessPal / Fitbit Air / Watch)",
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Status: $availabilityLabel",
                        color = availabilityColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Reads MyFitnessPal Meals & Macros, Hydration, Steps, Heart Rate, HRV, Sleep, Active Burn, SpO₂ & Weight straight from Health Connect.",
                        color = TextMuted,
                        fontSize = 11.sp,
                    )
                }

                when (healthConnectAvailability) {
                    HealthConnectAvailability.AVAILABLE -> {
                        val missing = healthConnectMissing
                        val everythingAllowed = missing != null && missing.isEmpty()
                        Button(
                            onClick = allowAllInHealthConnect,
                            colors = ButtonDefaults.buttonColors(containerColor = if (everythingAllowed) SurfaceDark else TealBright),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().testTag("hc_allow_all_btn"),
                        ) {
                            Text(
                                if (everythingAllowed) "Everything allowed · review permissions" else "Allow everything in Health Connect",
                                color = if (everythingAllowed) TextPrimary else Color.Black,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 12.sp,
                            )
                        }
                        if (missing != null) {
                            Text(
                                text = if (missing.isEmpty()) {
                                    "Everything is allowed. Workouts, food and water are sent to Health Connect."
                                } else {
                                    "Still off: " + missing.take(6).joinToString(", ") +
                                        (if (missing.size > 6) " and ${missing.size - 6} more" else "") +
                                        ". Tap the button, then Allow all on Android's screen."
                                },
                                color = if (missing.isEmpty()) EmeraldPr else SunsetOrange,
                                fontSize = 11.sp,
                                modifier = Modifier.testTag("hc_missing_text"),
                            )
                        } else if (!healthConnectGranted) {
                            Text(
                                "One tap opens Android's permission screen with everything IronPulse uses. Tap Allow all there; Android doesn't let an app switch these on by itself.",
                                color = TextMuted,
                                fontSize = 11.sp,
                            )
                        }
                        Button(
                            onClick = { vm.syncAllBiometricsNow(triggerWatchPull = true) },
                            enabled = !biometricsSyncing,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                if (biometricsSyncing) "Syncing..." else "Sync Watch & Fitbit Now",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                            )
                        }
                        if (hcPromptGaveNothing && !healthConnectGranted) {
                            Text(
                                "Nothing was allowed. If the permission screen didn't appear, open Health Connect below and allow IronPulse there.",
                                color = SunsetOrange,
                                fontSize = 11.sp,
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                if (!com.ironpulse.app.ui.openHealthConnectPermissions(context)) {
                                    hcPromptGaveNothing = true
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().testTag("open_hc_permissions_btn"),
                        ) {
                            Text("Open Health Connect permissions", fontSize = 12.sp)
                        }
                        Text(
                            "Health Connect is part of Android's settings, not a separate app. \"Not allowed\" there means a permission is still switched off.",
                            color = TextMuted,
                            fontSize = 11.sp,
                        )
                    }
                    HealthConnectAvailability.NOT_INSTALLED -> {
                        Button(
                            onClick = {
                                val marketUri = Uri.parse("market://details?id=com.google.android.apps.healthdata")
                                val webUri = Uri.parse("https://play.google.com/store/apps/details?id=com.google.android.apps.healthdata")
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, marketUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                }.onFailure {
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, webUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = SunsetOrange),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Install Health Connect (Play Store)", color = Color.Black, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                        }
                    }
                    HealthConnectAvailability.NOT_SUPPORTED -> {
                        Text(
                            "Health Connect requires Android 8+ with Google Play Services. You can still use Wear OS or Fitbit Air MCP below.",
                            color = TextMuted,
                            fontSize = 11.sp,
                        )
                    }
                }

                // Food diary ownership (logged in IronPulse by default)
                Text("Food diary source", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        com.ironpulse.shared.FoodSource.IRONPULSE to "In IronPulse",
                        com.ironpulse.shared.FoodSource.MYFITNESSPAL to "MyFitnessPal",
                        com.ironpulse.shared.FoodSource.ANY to "Any HC app",
                    ).forEach { (key, label) ->
                        FilterChip(
                            selected = settings.foodSource == key,
                            onClick = { vm.updateSettings { it.copy(foodSource = key) } },
                            label = { Text(label, fontSize = 11.sp) },
                        )
                    }
                }
                Text(
                    when (settings.foodSource) {
                        com.ironpulse.shared.FoodSource.MYFITNESSPAL ->
                            "Log food in MyFitnessPal. IronPulse mirrors the last 7 days every 30 min (edits & deletes included) and ignores other apps so nothing is counted twice."
                        com.ironpulse.shared.FoodSource.ANY -> "Mirrors meals from every app writing nutrition to Health Connect."
                        else -> "Log food here: search, barcode scan, favourites, recipes and usual meals. Nothing is imported."
                    },
                    color = TextMuted,
                    fontSize = 11.sp,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Send workouts to Health Connect", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text("MyFitnessPal then adds your lifting calories as exercise", color = TextMuted, fontSize = 11.sp)
                    }
                    Switch(
                        checked = settings.exportWorkoutsToHealthConnect,
                        onCheckedChange = { on -> vm.updateSettings { it.copy(exportWorkoutsToHealthConnect = on) } },
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Send food and water to Health Connect", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text("Google Health and other apps then see what you log in IronPulse", color = TextMuted, fontSize = 11.sp)
                    }
                    Switch(
                        checked = settings.writeFoodToHealthConnect,
                        onCheckedChange = { on ->
                            vm.setWriteFoodToHealthConnect(on)
                            if (on) {
                                runCatching { hcPermissionLauncher?.launch(HealthConnectSyncManager.REQUESTED_PERMISSIONS) }
                            }
                        },
                        modifier = Modifier.testTag("write_food_hc_switch"),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Adjust Daily Calories & Water from Wearable Activity", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text("Adds bounded active-burn calories & extra hydration on high-step days", color = TextMuted, fontSize = 11.sp)
                    }
                    Switch(
                        checked = settings.useWearableActivityInTdee,
                        onCheckedChange = { on -> vm.updateSettings { it.copy(useWearableActivityInTdee = on) } },
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Auto-Sync Every 30 min", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text("Keeps widgets, steps & readiness fresh in the background", color = TextMuted, fontSize = 11.sp)
                    }
                    Switch(
                        checked = settings.biometricsAutoSyncEnabled,
                        onCheckedChange = { on -> vm.updateSettings { it.copy(biometricsAutoSyncEnabled = on) } },
                    )
                }

                Text("Daily Step Goal (${settings.dailyStepGoal / 1000}k steps)", color = TextMuted, fontSize = 12.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        "8k" to 8_000,
                        "10k" to 10_000,
                        "12k" to 12_000,
                        "15k" to 15_000,
                    ).forEach { (label, goal) ->
                        FilterChip(
                            selected = settings.dailyStepGoal == goal,
                            onClick = { vm.updateSettings { it.copy(dailyStepGoal = goal) } },
                            label = { Text(label, fontSize = 12.sp) },
                        )
                    }
                }

                Text("Daily Water Goal (${"%.1f".format(settings.waterGoalMl / 1000.0)}L)", color = TextMuted, fontSize = 12.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        "2.5L" to 2500,
                        "3L" to 3000,
                        "3.5L" to 3500,
                        "4L" to 4000,
                    ).forEach { (label, goalMl) ->
                        FilterChip(
                            selected = settings.waterGoalMl == goalMl,
                            onClick = { vm.updateSettings { it.copy(waterGoalMl = goalMl) } },
                            label = { Text(label, fontSize = 12.sp) },
                        )
                    }
                }

                biometricsSyncStatus?.let { status ->
                    Text(status, color = CyanAccent, fontSize = 12.sp)
                }
            }
        }

        // Fitbit Air via MCP (Google Health Fitbit MCP) — a Labs extra
        if (settings.labsEnabled) Card(
            colors = CardDefaults.cardColors(containerColor = SurfaceDark),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Fitbit Air (via MCP)", color = TextPrimary, fontWeight = FontWeight.Bold)
                        Text(
                            text = if (fitbitSnapshot != null) {
                                "Synced: ${fitbitSnapshot?.deviceName} • Readiness ${fitbitSnapshot?.readinessScore ?: "—"}/100"
                            } else "Connect google-health-fitbit-mcp for Sleep, HRV, RHR, Steps & Weight",
                            color = if (fitbitSnapshot != null) EmeraldPr else TextMuted,
                            fontSize = 12.sp,
                        )
                    }
                    Switch(
                        checked = settings.fitbitMcpEnabled,
                        onCheckedChange = { on -> vm.updateSettings { it.copy(fitbitMcpEnabled = on) } },
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        "Docker Sidecar" to "http://fitbit-mcp:3000/mcp",
                        "VPS MCP" to "http://192.255.232.91:3005/mcp",
                        "Proxmox MCP" to "http://192.168.1.111:3005/mcp",
                    ).forEach { (label, url) ->
                        FilterChip(
                            selected = fitbitMcpUrl == url,
                            onClick = {
                                fitbitMcpUrl = url
                                vm.updateSettings { it.copy(fitbitMcpUrl = url) }
                            },
                            label = { Text(label, fontSize = 11.sp) },
                        )
                    }
                }

                OutlinedTextField(
                    value = fitbitMcpUrl,
                    onValueChange = {
                        fitbitMcpUrl = it
                        vm.updateSettings { s -> s.copy(fitbitMcpUrl = it) }
                    },
                    label = { Text("Fitbit Air MCP Server URL (/mcp)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                OutlinedTextField(
                    value = fitbitMcpToken,
                    onValueChange = {
                        fitbitMcpToken = it
                        vm.updateSettings { s -> s.copy(fitbitMcpToken = it) }
                    },
                    label = { Text("MCP Bearer Token (optional)") },
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { vm.testFitbitMcpConnection() },
                        modifier = Modifier.weight(1f),
                    ) { Text("Test MCP") }
                    Button(
                        onClick = { vm.syncFitbitAirNow() },
                        modifier = Modifier.weight(1f),
                    ) { Text("Sync Fitbit Air", fontWeight = FontWeight.Bold) }
                }

                fitbitStatus?.let {
                    Text(it, color = CyanAccent, fontSize = 12.sp)
                }

                Text(
                    "IronPulse also exposes its own MCP server at ${settings.serverUrl.trimEnd('/')}/mcp for Claude, Cursor & Antigravity.",
                    color = TextMuted,
                    fontSize = 11.sp,
                )
            }
        }

        // Coaching: targets and notifications
        Card(
            colors = CardDefaults.cardColors(containerColor = SurfaceDark),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().border(1.dp, GoldPr.copy(alpha = 0.4f), RoundedCornerShape(14.dp)),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Coaching", color = TextPrimary, fontWeight = FontWeight.Bold)
                CoachSwitch(
                    title = "Training & rest day targets",
                    detail = "More carbs on training days, fewer on rest days. Your weekly total stays the same.",
                    checked = settings.trainingDayCarbCycling,
                    onChange = { on -> vm.setTrainingDayCarbCycling(on) },
                )
                CoachSwitch(
                    title = "Adaptive calorie target",
                    detail = "Calories follow your real weight trend. Needs 3 full days of logged food and two weigh-ins one to four weeks apart, the latest in the last two weeks.",
                    checked = settings.adaptiveAutoUpdate,
                    onChange = { on -> vm.setAdaptiveAutoUpdate(on) },
                )
                CoachSwitch(
                    title = "Evening protein check",
                    detail = "A notification if you're short on protein, using your MyFitnessPal food.",
                    checked = settings.proteinNudgeEnabled,
                    onChange = { on -> vm.updateSettings { it.copy(proteinNudgeEnabled = on) } },
                )
                if (settings.proteinNudgeEnabled) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(18, 19, 20, 21).forEach { h ->
                            FilterChip(
                                selected = settings.proteinNudgeHour == h,
                                onClick = { vm.updateSettings { it.copy(proteinNudgeHour = h) } },
                                label = { Text("${h}:00", fontSize = 12.sp) },
                            )
                        }
                    }
                }
                CoachSwitch(
                    title = "Sunday weekly review",
                    detail = "Workouts, PRs, food averages, weight trend and one suggestion, Sundays at 6pm.",
                    checked = settings.weeklyReviewEnabled,
                    onChange = { on -> vm.updateSettings { it.copy(weeklyReviewEnabled = on) } },
                )
                CoachSwitch(
                    title = "Post-workout protein prompt",
                    detail = "After a workout, how much protein to aim for in your next meal.",
                    checked = settings.postWorkoutFuelEnabled,
                    onChange = { on -> vm.updateSettings { it.copy(postWorkoutFuelEnabled = on) } },
                )
                CoachSwitch(
                    title = "Labs",
                    detail = "Show extras: in-app food search & scanner settings while MyFitnessPal is your food source, Clean Cooking recipes, and Fitbit MCP.",
                    checked = settings.labsEnabled,
                    onChange = { on -> vm.updateSettings { it.copy(labsEnabled = on) } },
                )
            }
        }

        // Workout & Goal Preferences
        Card(
            colors = CardDefaults.cardColors(containerColor = SurfaceDark),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Workout & Goal Preferences", color = TextPrimary, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = settings.weightUnit == "kg",
                        onClick = { vm.setWeightUnit("kg") },
                        label = { Text("Kilograms (kg)") },
                    )
                    FilterChip(
                        selected = settings.weightUnit == "lb",
                        onClick = { vm.setWeightUnit("lb") },
                        label = { Text("Pounds (lb)") },
                    )
                }

                Text("Weekly Workout Goal (${settings.weeklyWorkoutGoal} days/week)", color = TextMuted, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(2, 3, 4, 5, 6).forEach { d ->
                        FilterChip(
                            selected = settings.weeklyWorkoutGoal == d,
                            onClick = { vm.updateSettings { it.copy(weeklyWorkoutGoal = d) } },
                            label = { Text("${d}d") },
                        )
                    }
                }

                Text("Default Rest Timer", color = TextMuted, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(60, 90, 120, 180).forEach { sec ->
                        FilterChip(
                            selected = settings.defaultRestSeconds == sec,
                            onClick = { vm.updateSettings { it.copy(defaultRestSeconds = sec) } },
                            label = { Text("${sec}s") },
                        )
                    }
                }

                OutlinedTextField(
                    value = goalWeightText,
                    onValueChange = { txt ->
                        goalWeightText = txt
                        vm.updateSettings { it.copy(goalBodyWeight = txt.toDoubleOrNull()) }
                    },
                    label = { Text("Goal Bodyweight (${settings.weightUnit}, drawn on chart)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Keep Screen Awake in Workout", color = TextPrimary)
                    Switch(
                        checked = settings.keepScreenAwake,
                        onCheckedChange = { on -> vm.updateSettings { it.copy(keepScreenAwake = on) } },
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Rest-Up Sound Alert", color = TextPrimary)
                    Switch(
                        checked = settings.soundAlertsEnabled,
                        onCheckedChange = { on -> vm.updateSettings { it.copy(soundAlertsEnabled = on) } },
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Rest-Up Vibration Alert", color = TextPrimary)
                    Switch(
                        checked = settings.vibrationAlertsEnabled,
                        onCheckedChange = { on -> vm.updateSettings { it.copy(vibrationAlertsEnabled = on) } },
                    )
                }
            }
        }

        // Backup & Restore (local JSON file — works without any server)
        Card(
            colors = CardDefaults.cardColors(containerColor = SurfaceDark),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Backup & Restore", color = TextPrimary, fontWeight = FontWeight.Bold)
                Text(
                    "Save every workout, plan, food log and measurement to one file (Drive, email, USB). " +
                        "API keys and passwords are never included.",
                    color = TextMuted,
                    fontSize = 12.sp,
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { backupExportLauncher.launch("ironpulse-backup-${java.time.LocalDate.now()}.json") },
                        modifier = Modifier.weight(1f),
                    ) { Text("Export") }
                    OutlinedButton(
                        onClick = { backupImportLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                        modifier = Modifier.weight(1f),
                    ) { Text("Restore") }
                }
                backupStatus?.let { Text(it, color = ElectricBlue, fontSize = 12.sp) }
                if (corruptFiles.isNotEmpty()) {
                    Text(
                        "⚠ ${corruptFiles.size} damaged data file(s) were preserved instead of being overwritten: " +
                            corruptFiles.joinToString(", ") + ". Export a backup and contact support if data looks missing.",
                        color = SunsetOrange,
                        fontSize = 12.sp,
                    )
                }
            }
        }

        // Self-Hosted Server Sync (VPS / Proxmox)
        Card(
            colors = CardDefaults.cardColors(containerColor = SurfaceDark),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Self-Hosted Server (VPS / Proxmox)", color = TextPrimary, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        "VPS HTTPS" to "https://ironpulse.kashjelly.vip",
                        "VPS IP" to "http://192.255.232.91:8000",
                        "Proxmox" to "http://192.168.1.111:8000",
                    ).forEach { (label, url) ->
                        FilterChip(
                            selected = serverUrl == url,
                            onClick = {
                                serverUrl = url
                                vm.updateSettings { s -> s.copy(serverUrl = url) }
                            },
                            label = { Text(label, fontSize = 11.sp) },
                        )
                    }
                }
                OutlinedTextField(
                    value = serverUrl,
                    onValueChange = {
                        serverUrl = it
                        vm.updateSettings { s -> s.copy(serverUrl = it) }
                    },
                    label = { Text("Server URL") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Auto-Sync After Workouts", color = TextPrimary)
                    Switch(
                        checked = settings.autoSyncEnabled,
                        onCheckedChange = { on -> vm.updateSettings { it.copy(autoSyncEnabled = on) } },
                    )
                }
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Email") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Username (shown on Home greeting)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { vm.authenticateServer(email, password, username, isRegister = true) },
                        modifier = Modifier.weight(1f),
                    ) { Text("Register") }
                    Button(
                        onClick = { vm.authenticateServer(email, password, username, isRegister = false) },
                        modifier = Modifier.weight(1f),
                    ) { Text("Sign In") }
                }
                Button(
                    onClick = { vm.syncNow() },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("Sync Workouts, Body Metrics & Food Now", fontWeight = FontWeight.Bold)
                }
                syncMessage?.let {
                    Text(it, color = ElectricBlue, fontSize = 12.sp)
                }
            }
        }
        Spacer(Modifier.height(40.dp))
    }
}

@Composable
private fun CoachSwitch(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(detail, color = TextMuted, fontSize = 11.sp)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

