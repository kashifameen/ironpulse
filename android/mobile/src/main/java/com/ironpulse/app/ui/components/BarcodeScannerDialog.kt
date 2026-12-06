package com.ironpulse.app.ui.components

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.ironpulse.app.IronPulseViewModel
import com.ironpulse.app.data.NutritionEngine
import com.ironpulse.app.ui.theme.AmberSecondary
import com.ironpulse.app.ui.theme.BgDark
import com.ironpulse.app.ui.theme.BorderSubtle
import com.ironpulse.app.ui.theme.CoralPrimary
import com.ironpulse.app.ui.theme.CyanAccent
import com.ironpulse.app.ui.theme.ElectricBlue
import com.ironpulse.app.ui.theme.EmeraldPr
import com.ironpulse.app.ui.theme.GoldPr
import com.ironpulse.app.ui.theme.HeroBlueGradient
import com.ironpulse.app.ui.theme.PurpleAccent
import com.ironpulse.app.ui.theme.SunsetOrange
import com.ironpulse.app.ui.theme.SurfaceDark
import com.ironpulse.app.ui.theme.SurfaceElevated
import com.ironpulse.app.ui.theme.TextMuted
import com.ironpulse.app.ui.theme.TextPrimary
import com.ironpulse.shared.ScannedFoodProduct
import kotlinx.coroutines.launch
import java.util.concurrent.Executors

/**
 * Full-screen Barcode Scanner, Food Search & Quick Macro Logger Dialog.
 * Uses CameraX + Google ML Kit on-device barcode scanning + Open Food Facts API v2
 * (including automatic Halal certification & ingredient checks).
 */
@Composable
fun BarcodeScannerDialog(
    vm: IronPulseViewModel,
    initialMode: Int = 0, // 0 = Camera Scan, 1 = Food Search, 2 = Quick Macros
    defaultMealSlot: String = "snacks",
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var mode by remember { mutableIntStateOf(initialMode) }
    var mealSlot by remember { mutableStateOf(defaultMealSlot) }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasCameraPermission = granted }

    LaunchedEffect(mode) {
        if (mode == 0 && !hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    var manualBarcode by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<ScannedFoodProduct>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var selectedProduct by remember { mutableStateOf<ScannedFoodProduct?>(null) }
    var gramsInput by remember { mutableStateOf("100") }
    var torchOn by remember { mutableStateOf(false) }

    // Quick manual macro entry state
    var quickName by remember { mutableStateOf("") }
    var quickCals by remember { mutableStateOf("") }
    var quickPro by remember { mutableStateOf("") }
    var quickCarbs by remember { mutableStateOf("") }
    var quickFat by remember { mutableStateOf("") }

    fun lookupBarcode(code: String) {
        if (isLoading) return
        val clean = code.trim()
        if (clean.length < 6) {
            errorMsg = "Enter at least 6 barcode digits"
            return
        }
        isLoading = true
        errorMsg = null
        scope.launch {
            val res = vm.lookupFoodBarcode(clean)
            isLoading = false
            res.onSuccess { prod ->
                selectedProduct = prod
                gramsInput = prod.servingGrams.toInt().toString()
            }.onFailure { err ->
                errorMsg = err.message ?: "Barcode lookup failed"
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(BgDark)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Gradient Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(HeroBlueGradient)
                    .border(1.dp, CyanAccent.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("IRONPULSE MACRO SCANNER", color = CyanAccent, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Scan Barcode or Log Food", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                }
            }

            // Mode Tabs
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = mode == 0,
                    onClick = {
                        mode = 0
                        selectedProduct = null
                        errorMsg = null
                    },
                    label = { Text("📷 Scan Barcode", fontSize = 12.sp) },
                )
                FilterChip(
                    selected = mode == 1,
                    onClick = {
                        mode = 1
                        selectedProduct = null
                        errorMsg = null
                    },
                    label = { Text("🔍 Search Foods", fontSize = 12.sp) },
                )
                FilterChip(
                    selected = mode == 2,
                    onClick = {
                        mode = 2
                        selectedProduct = null
                        errorMsg = null
                    },
                    label = { Text("⚡ Quick Macros", fontSize = 12.sp) },
                )
            }

            // Meal Slot Selector
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf(
                    "breakfast" to "🌅 Breakfast",
                    "lunch" to "☀️ Lunch",
                    "dinner" to "🌙 Dinner",
                    "snacks" to "🍎 Snacks",
                ).forEach { (slot, label) ->
                    FilterChip(
                        selected = mealSlot == slot,
                        onClick = { mealSlot = slot },
                        label = { Text(label, fontSize = 11.sp) },
                    )
                }
            }

            // If a scanned/selected product is ready, show the full Product Scaling & Log card!
            val product = selectedProduct
            if (product != null) {
                val grams = com.ironpulse.app.data.RedditAllStarAnalytics.evaluateMathExpression(gramsInput)?.coerceAtLeast(1.0)
                    ?: product.servingGrams
                val scaled = NutritionEngine.scaleProductByGrams(product, grams)

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(SurfaceDark, RoundedCornerShape(14.dp))
                            .border(1.dp, EmeraldPr.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        val img = product.imageUrl
                        if (img != null) {
                            AsyncImage(
                                model = img,
                                contentDescription = product.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(SurfaceElevated),
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(product.name, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                            if (product.brand.isNotBlank()) {
                                Text(product.brand, color = CyanAccent, fontSize = 12.sp)
                            }
                            Text("Serving: ${product.servingSizeLabel} • Barcode: ${product.barcode}", color = TextMuted, fontSize = 11.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                product.nutriScore?.let { ns ->
                                    Box(
                                        modifier = Modifier
                                            .background(EmeraldPr.copy(alpha = 0.2f), RoundedCornerShape(6.dp))
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                    ) {
                                        Text("Nutri-Score $ns", color = EmeraldPr, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                product.halalBadge?.let { hb ->
                                    Box(
                                        modifier = Modifier
                                            .background(CyanAccent.copy(alpha = 0.2f), RoundedCornerShape(6.dp))
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                    ) {
                                        Text(hb, color = CyanAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }

                    product.halalWarning?.let { warn ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(CoralPrimary.copy(alpha = 0.16f), RoundedCornerShape(10.dp))
                                .border(1.dp, CoralPrimary.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                                .padding(10.dp),
                        ) {
                            Text("⚠️ $warn", color = CoralPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    // Live Macro Pills
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MacroBox("CALORIES", "${scaled.calories}", "kcal", SunsetOrange, Modifier.weight(1f))
                        MacroBox("PROTEIN", "${scaled.proteinGrams}", "g", EmeraldPr, Modifier.weight(1f))
                        MacroBox("CARBS", "${scaled.carbsGrams}", "g", CyanAccent, Modifier.weight(1f))
                        MacroBox("FAT", "${scaled.fatGrams}", "g", PurpleAccent, Modifier.weight(1f))
                    }
                    if (scaled.fiberGrams > 0.0 || scaled.sugarGrams > 0.0) {
                        Text(
                            text = "🥦 Fiber: ${scaled.fiberGrams}g  •  🍬 Sugar: ${scaled.sugarGrams}g",
                            color = TextMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }

                    // Quick Portion Presets + Exact Grams Input
                    Text("Portion Size (grams / ml)", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val srv = product.servingGrams.toInt().coerceAtLeast(10)
                        listOf(
                            "0.5× (${srv / 2}g)" to (srv / 2).coerceAtLeast(5),
                            "1× (${srv}g)" to srv,
                            "1.5× (${(srv * 1.5).toInt()}g)" to (srv * 1.5).toInt(),
                            "2× (${srv * 2}g)" to srv * 2,
                            "100g" to 100,
                            "200g" to 200,
                        ).distinctBy { it.second }.forEach { (label, gVal) ->
                            FilterChip(
                                selected = gramsInput.toIntOrNull() == gVal,
                                onClick = { gramsInput = gVal.toString() },
                                label = { Text(label, fontSize = 11.sp) },
                            )
                        }
                    }

                    OutlinedTextField(
                        value = gramsInput,
                        onValueChange = { gramsInput = it },
                        label = { Text("Custom grams / ml (supports math e.g. 150+75, 2*85)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { selectedProduct = null },
                            modifier = Modifier.height(50.dp),
                            shape = RoundedCornerShape(12.dp),
                        ) { Text("Scan Again") }
                        Button(
                            onClick = {
                                vm.logScannedFood(
                                    product = product,
                                    grams = grams,
                                    mealSlot = mealSlot,
                                    source = if (mode == 0) "barcode" else "search",
                                )
                                onDismiss()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldPr),
                            modifier = Modifier.weight(1f).height(50.dp),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null, tint = Color.Black)
                            Spacer(Modifier.width(6.dp))
                            Text("Log to ${mealSlot.replaceFirstChar { it.uppercase() }}", color = Color.Black, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }
            } else {
                when (mode) {
                    0 -> {
                        // CAMERA BARCODE SCANNER + MANUAL BARCODE FALLBACK
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (hasCameraPermission) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f)
                                        .clip(RoundedCornerShape(16.dp))
                                        .border(2.dp, CyanAccent, RoundedCornerShape(16.dp)),
                                ) {
                                    CameraBarcodePreview(
                                        torchEnabled = torchOn,
                                        onBarcodeDetected = { detectedCode ->
                                            if (!isLoading && selectedProduct == null) {
                                                manualBarcode = detectedCode
                                                lookupBarcode(detectedCode)
                                            }
                                        },
                                    )
                                    // Viewfinder guide frame
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.Center)
                                            .fillMaxWidth(0.78f)
                                            .height(140.dp)
                                            .border(2.dp, EmeraldPr, RoundedCornerShape(14.dp)),
                                    )
                                    IconButton(
                                        onClick = { torchOn = !torchOn },
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(10.dp)
                                            .background(BgDark.copy(alpha = 0.7f), RoundedCornerShape(10.dp)),
                                    ) {
                                        Icon(
                                            imageVector = if (torchOn) Icons.Default.FlashOn else Icons.Default.FlashOff,
                                            contentDescription = "Flashlight",
                                            tint = if (torchOn) GoldPr else Color.White,
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .padding(12.dp)
                                            .background(BgDark.copy(alpha = 0.78f), RoundedCornerShape(10.dp))
                                            .padding(horizontal = 12.dp, vertical = 6.dp),
                                    ) {
                                        Text(
                                            text = if (isLoading) "Looking up macros in Open Food Facts..." else "Point camera at any food barcode (EAN / UPC)",
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f)
                                        .background(SurfaceDark, RoundedCornerShape(16.dp))
                                        .border(1.dp, BorderSubtle, RoundedCornerShape(16.dp))
                                        .padding(20.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Icon(Icons.Default.QrCodeScanner, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(48.dp))
                                        Text("Camera permission is needed to scan barcodes live.", color = TextPrimary, fontSize = 14.sp)
                                        Button(
                                            onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldPr),
                                        ) {
                                            Text("Enable Camera Scanner", color = Color.Black, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }

                            errorMsg?.let { Text(it, color = CoralPrimary, fontSize = 12.sp) }

                            // Manual barcode input
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                OutlinedTextField(
                                    value = manualBarcode,
                                    onValueChange = { manualBarcode = it.filter { ch -> ch.isDigit() } },
                                    label = { Text("Or type barcode digits") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp),
                                )
                                Button(
                                    onClick = { lookupBarcode(manualBarcode) },
                                    enabled = !isLoading && manualBarcode.length >= 6,
                                    modifier = Modifier.height(54.dp),
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    if (isLoading) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                                    else Text("Lookup")
                                }
                            }
                        }
                    }

                    1 -> {
                        // OPEN FOOD FACTS FOOD SEARCH
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    placeholder = { Text("e.g. Chicken breast, Whey protein, Greek yogurt...") },
                                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp),
                                )
                                Button(
                                    onClick = {
                                        isLoading = true
                                        errorMsg = null
                                        scope.launch {
                                            val res = vm.searchFoodProducts(searchQuery)
                                            isLoading = false
                                            res.onSuccess { searchResults = it }
                                                .onFailure { errorMsg = it.message }
                                        }
                                    },
                                    enabled = !isLoading && searchQuery.trim().length >= 2,
                                    modifier = Modifier.height(54.dp),
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    if (isLoading) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                                    else Text("Search")
                                }
                            }

                            errorMsg?.let { Text(it, color = CoralPrimary, fontSize = 12.sp) }

                            Column(
                                modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (searchResults.isEmpty() && !isLoading) {
                                    Text(
                                        "Search millions of UK, US & global foods via Open Food Facts, then tap any result to scale grams & log macros.",
                                        color = TextMuted,
                                        fontSize = 12.sp,
                                    )
                                }
                                searchResults.forEach { prod ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(SurfaceDark, RoundedCornerShape(12.dp))
                                            .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                                            .clickable {
                                                selectedProduct = prod
                                                gramsInput = prod.servingGrams.toInt().toString()
                                            }
                                            .padding(10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(prod.name, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                            if (prod.brand.isNotBlank()) {
                                                Text(prod.brand, color = CyanAccent, fontSize = 11.sp)
                                            }
                                            Text(
                                                "Per 100g: ${prod.caloriesPer100g.toInt()} kcal • ${prod.proteinPer100g.toInt()}g P • ${prod.carbsPer100g.toInt()}g C • ${prod.fatPer100g.toInt()}g F",
                                                color = EmeraldPr,
                                                fontSize = 11.sp,
                                            )
                                        }
                                        Text("Select →", color = CyanAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }

                    2 -> {
                        // QUICK MANUAL MACRO ENTRY
                        Column(
                            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedTextField(
                                value = quickName,
                                onValueChange = { quickName = it },
                                label = { Text("Food / Meal Name (e.g. Protein Shake)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                            )
                            OutlinedTextField(
                                value = quickCals,
                                onValueChange = { quickCals = it },
                                label = { Text("Calories (kcal — supports math e.g. 250+180)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = quickPro,
                                    onValueChange = { quickPro = it },
                                    label = { Text("Protein (g)") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedTextField(
                                    value = quickCarbs,
                                    onValueChange = { quickCarbs = it },
                                    label = { Text("Carbs (g)") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedTextField(
                                    value = quickFat,
                                    onValueChange = { quickFat = it },
                                    label = { Text("Fat (g)") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Button(
                                onClick = {
                                    val p = com.ironpulse.app.data.RedditAllStarAnalytics.evaluateMathExpression(quickPro) ?: 0.0
                                    val c = com.ironpulse.app.data.RedditAllStarAnalytics.evaluateMathExpression(quickCarbs) ?: 0.0
                                    val f = com.ironpulse.app.data.RedditAllStarAnalytics.evaluateMathExpression(quickFat) ?: 0.0
                                    val k = com.ironpulse.app.data.RedditAllStarAnalytics.evaluateMathExpression(quickCals)?.toInt()
                                        ?: ((p * 4) + (c * 4) + (f * 9)).toInt()
                                    vm.logQuickMacros(
                                        name = quickName.ifBlank { "Quick Macros" },
                                        calories = k,
                                        protein = p,
                                        carbs = c,
                                        fat = f,
                                        mealSlot = mealSlot,
                                    )
                                    onDismiss()
                                },
                                enabled = quickName.isNotBlank() || quickCals.isNotBlank() || quickPro.isNotBlank(),
                                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPr),
                                modifier = Modifier.fillMaxWidth().height(52.dp),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text("Log Macros to ${mealSlot.replaceFirstChar { it.uppercase() }}", color = Color.Black, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MacroBox(label: String, value: String, unit: String, accent: Color, modifier: Modifier) {
    Column(
        modifier = modifier
            .background(SurfaceElevated, RoundedCornerShape(12.dp))
            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
            .padding(vertical = 8.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label, color = accent, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold)
        Text(value, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Black)
        Text(unit, color = TextMuted, fontSize = 10.sp)
    }
}

@androidx.annotation.OptIn(ExperimentalGetImage::class)
@Composable
private fun CameraBarcodePreview(
    torchEnabled: Boolean,
    onBarcodeDetected: (String) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }
    val scanner = remember { BarcodeScanning.getClient() }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var lastEmitted by remember { mutableStateOf("") }

    LaunchedEffect(torchEnabled, boundCamera) {
        runCatching { boundCamera?.cameraControl?.enableTorch(torchEnabled) }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { scanner.close() }
            cameraExecutor.shutdown()
        }
    }

    AndroidView(
        factory = { ctx ->
            val previewView = PreviewView(ctx)
            val providerFuture = ProcessCameraProvider.getInstance(ctx)
            providerFuture.addListener({
                val provider = providerFuture.get()
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()

                analysis.setAnalyzer(cameraExecutor) { imageProxy ->
                    val mediaImage = imageProxy.image
                    if (mediaImage != null) {
                        val img = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
                        scanner.process(img)
                            .addOnSuccessListener { barcodes ->
                                val raw = barcodes.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue
                                if (raw != null && raw != lastEmitted) {
                                    lastEmitted = raw
                                    onBarcodeDetected(raw)
                                }
                            }
                            .addOnCompleteListener { imageProxy.close() }
                    } else {
                        imageProxy.close()
                    }
                }

                runCatching {
                    provider.unbindAll()
                    boundCamera = provider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        analysis,
                    )
                }
            }, ContextCompat.getMainExecutor(ctx))
            previewView
        },
        modifier = Modifier.fillMaxSize(),
    )
}
