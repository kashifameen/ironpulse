package com.ironpulse.app.ui.components

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.MotionEvent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.ZoomIn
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.ironpulse.app.IronPulseViewModel
import com.ironpulse.app.data.BarcodeNormalizer
import com.ironpulse.app.data.NutritionEngine
import com.ironpulse.app.data.NutritionLabelOcrParser
import com.ironpulse.app.data.RedditAllStarAnalytics
import com.ironpulse.app.ui.theme.AmberSecondary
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
import com.ironpulse.app.ui.theme.SunsetOrange
import com.ironpulse.app.ui.theme.SurfaceDark
import com.ironpulse.app.ui.theme.SurfaceElevated
import com.ironpulse.app.ui.theme.TextMuted
import com.ironpulse.app.ui.theme.TextPrimary
import com.ironpulse.shared.ScannedFoodProduct
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt

/**
 * Flagship Multi-Database Barcode Scanner, On-Device Nutrition Label OCR Scanner,
 * Continuous Multi-Scan Basket, Multi-Source Food Search & Personal Barcode Vault Dialog.
 */
@Composable
fun BarcodeScannerDialog(
    vm: IronPulseViewModel,
    initialMode: Int = 0, // 0 = Camera Scan, 1 = Multi-DB Search, 2 = Quick / Vault, 3 = Label OCR
    defaultMealSlot: String = "snacks",
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by vm.settings.collectAsState()
    val vaultFoods by vm.customBarcodedFoods.collectAsState()
    val recentFoods by vm.recentFoods.collectAsState()

    // Map incoming initialMode cleanly onto our 4 tabs: 0=Scan, 1=Label OCR, 2=Search, 3=Vault/Quick
    var mode by remember {
        mutableIntStateOf(
            when (initialMode) {
                0 -> 0
                1 -> 2
                2 -> 3
                else -> 0
            }
        )
    }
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
        if ((mode == 0 || mode == 1) && !hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    var manualBarcode by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<ScannedFoodProduct>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var lookupStageMsg by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var notFoundBarcode by remember { mutableStateOf<String?>(null) }

    var selectedProduct by remember { mutableStateOf<ScannedFoodProduct?>(null) }
    var gramsInput by remember { mutableStateOf("100") }
    var torchOn by remember { mutableStateOf(false) }
    var zoomRatio by remember { mutableFloatStateOf(1f) }
    var scanSessionNonce by remember { mutableIntStateOf(0) }

    // Continuous Multi-Scan Basket (MacroFactor-style batch scanning!)
    var multiScanMode by remember { mutableStateOf(false) }
    val scanBasket = remember { mutableStateListOf<Pair<ScannedFoodProduct, Double>>() }
    var basketToast by remember { mutableStateOf<String?>(null) }

    // Inline Vault Editor / Label OCR Capture state
    var editingVaultProduct by remember { mutableStateOf<ScannedFoodProduct?>(null) }
    var ocrTargetDraft by remember { mutableStateOf<ScannedFoodProduct?>(null) }
    var ocrCaptureRequested by remember { mutableStateOf(false) }
    var ocrStatusMsg by remember { mutableStateOf<String?>(null) }

    // Quick manual macro entry state
    var quickName by remember { mutableStateOf("") }
    var quickCals by remember { mutableStateOf("") }
    var quickPro by remember { mutableStateOf("") }
    var quickCarbs by remember { mutableStateOf("") }
    var quickFat by remember { mutableStateOf("") }

    fun fireFeedback() {
        triggerScanFeedback(context, settings.barcodeBeepEnabled, settings.barcodeVibrateEnabled)
    }

    fun openProduct(prod: ScannedFoodProduct) {
        if (prod.needsMacros) {
            // UPCitemdb identified name/brand/image -> open Vault Editor with 1-tap Label OCR!
            editingVaultProduct = prod
            selectedProduct = null
        } else if (multiScanMode && mode == 0) {
            scanBasket.add(prod to prod.servingGrams)
            val scaled = NutritionEngine.scaleProductByGrams(prod, prod.servingGrams)
            basketToast = "✓ Added ${prod.name} (${scaled.calories} kcal • ${scaled.proteinGrams}g P)"
            scope.launch {
                delay(1500)
                scanSessionNonce++
            }
        } else {
            selectedProduct = prod
            gramsInput = prod.servingGrams.roundToInt().toString()
        }
    }

    fun lookupBarcode(code: String, fromCamera: Boolean = false) {
        if (isLoading) return
        val clean = BarcodeNormalizer.cleanDigits(code)
        if (clean.length < 6) {
            errorMsg = "Enter at least 6 barcode digits"
            return
        }
        if (fromCamera) fireFeedback()
        isLoading = true
        errorMsg = null
        notFoundBarcode = null
        lookupStageMsg = "Checking Vault & Databases..."
        scope.launch {
            val res = vm.lookupFoodBarcode(clean) { stage ->
                lookupStageMsg = stage
            }
            isLoading = false
            lookupStageMsg = null
            res.onSuccess { prod ->
                openProduct(prod)
            }.onFailure { err ->
                errorMsg = err.message ?: "Barcode lookup failed"
                notFoundBarcode = clean
                if (multiScanMode) {
                    delay(1200)
                    scanSessionNonce++
                }
            }
        }
    }

    // Gallery Image Barcode / Label OCR Picker!
    val galleryPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        if (mode == 1) {
            ocrStatusMsg = "Reading nutrition table from photo..."
            runCatching {
                val img = InputImage.fromFilePath(context, uri)
                val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                recognizer.process(img)
                    .addOnSuccessListener { visionText ->
                        recognizer.close()
                        val parsed = NutritionLabelOcrParser.parse(visionText.text)
                        if (parsed != null) {
                            fireFeedback()
                            val base = ocrTargetDraft ?: editingVaultProduct ?: ScannedFoodProduct(
                                barcode = notFoundBarcode ?: manualBarcode,
                                name = "",
                                sourceDatabase = "Label OCR",
                            )
                            ocrTargetDraft = null
                            editingVaultProduct = base.copy(
                                servingGrams = parsed.servingGrams,
                                servingSizeLabel = "${parsed.servingGrams.roundToInt()}g",
                                caloriesPer100g = parsed.caloriesPer100g,
                                proteinPer100g = parsed.proteinPer100g,
                                carbsPer100g = parsed.carbsPer100g,
                                fatPer100g = parsed.fatPer100g,
                                fiberPer100g = parsed.fiberPer100g,
                                sugarPer100g = parsed.sugarPer100g,
                                saturatedFatPer100g = parsed.saturatedFatPer100g,
                                sodiumMgPer100g = parsed.sodiumMgPer100g,
                                sourceDatabase = "Label OCR (${parsed.detectedBasis})",
                                needsMacros = false,
                            )
                            ocrStatusMsg = null
                        } else {
                            ocrStatusMsg = "Couldn't read a clear nutrition table — try closer lighting or enter manually."
                        }
                    }
                    .addOnFailureListener {
                        recognizer.close()
                        ocrStatusMsg = "Could not process photo."
                    }
            }
        } else {
            runCatching {
                val img = InputImage.fromFilePath(context, uri)
                val scanner = createFoodBarcodeScanner()
                scanner.process(img)
                    .addOnSuccessListener { barcodes ->
                        scanner.close()
                        val raw = barcodes.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue
                        if (raw != null) {
                            manualBarcode = raw
                            lookupBarcode(raw, fromCamera = true)
                        } else {
                            errorMsg = "No barcode found in that image — try a clearer photo."
                        }
                    }
                    .addOnFailureListener {
                        scanner.close()
                        errorMsg = "Could not scan image."
                    }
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
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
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
                    val activeApiCount = 3 + // OFF + USDA + UPCitemdb always ready
                        (if (settings.fatSecretClientId.isNotBlank()) 1 else 0) +
                        (if (settings.nutritionixAppId.isNotBlank()) 1 else 0) +
                        (if (settings.edamamAppId.isNotBlank()) 1 else 0)
                    Text(
                        "PRO BARCODE & LABEL OCR • $activeApiCount DATABASES LIVE",
                        color = CyanAccent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Text("Scan Barcode, Label or Food", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                }
            }

            // 4 Mode Tabs
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FilterChip(
                    selected = mode == 0,
                    onClick = {
                        mode = 0
                        selectedProduct = null
                        editingVaultProduct = null
                        errorMsg = null
                        scanSessionNonce++
                    },
                    label = { Text("📷 Barcode", fontSize = 11.sp) },
                )
                FilterChip(
                    selected = mode == 1,
                    onClick = {
                        mode = 1
                        selectedProduct = null
                        editingVaultProduct = null
                        ocrStatusMsg = null
                    },
                    label = { Text("🧾 Label OCR", fontSize = 11.sp) },
                )
                FilterChip(
                    selected = mode == 2,
                    onClick = {
                        mode = 2
                        selectedProduct = null
                        editingVaultProduct = null
                        errorMsg = null
                    },
                    label = { Text("🔍 Search", fontSize = 11.sp) },
                )
                FilterChip(
                    selected = mode == 3,
                    onClick = {
                        mode = 3
                        selectedProduct = null
                        editingVaultProduct = null
                        errorMsg = null
                    },
                    label = { Text("📦 Vault (${vaultFoods.size}) / Quick", fontSize = 11.sp) },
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

            // Priority 1: Vault / Custom Barcoded Food Editor (triggered by UPCitemdb, Label OCR, Not-Found, or Edit button)
            val editTarget = editingVaultProduct
            if (editTarget != null) {
                VaultFoodEditorView(
                    initial = editTarget,
                    mealSlot = mealSlot,
                    onScanLabelOcr = {
                        ocrTargetDraft = editTarget
                        editingVaultProduct = null
                        ocrStatusMsg = null
                        mode = 1
                    },
                    onSaveOnly = { saved ->
                        vm.saveCustomBarcodedFood(saved)
                        editingVaultProduct = null
                        selectedProduct = saved
                        gramsInput = saved.servingGrams.roundToInt().toString()
                    },
                    onSaveAndLog = { saved, logGrams ->
                        vm.saveCustomBarcodedFood(saved)
                        vm.logScannedFood(saved, logGrams, mealSlot, source = "barcode")
                        onDismiss()
                    },
                    onCancel = {
                        editingVaultProduct = null
                        scanSessionNonce++
                    },
                    modifier = Modifier.weight(1f),
                )
            } else {
                // Priority 2: Selected Product Detail & Scaler Card
                val product = selectedProduct
                if (product != null) {
                    val grams = RedditAllStarAnalytics.evaluateMathExpression(gramsInput)?.coerceAtLeast(1.0)
                        ?: product.servingGrams
                    val scaled = NutritionEngine.scaleProductByGrams(product, grams)

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        // Product Hero Card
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
                                // Source Database Badge
                                Box(
                                    modifier = Modifier
                                        .background(sourceBadgeColor(product.sourceDatabase).copy(alpha = 0.2f), RoundedCornerShape(6.dp))
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                ) {
                                    Text(
                                        text = sourceBadgeLabel(product.sourceDatabase),
                                        color = sourceBadgeColor(product.sourceDatabase),
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                    )
                                }
                                Text(product.name, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                if (product.brand.isNotBlank()) {
                                    Text(product.brand, color = CyanAccent, fontSize = 12.sp)
                                }
                                Text(
                                    "Serving: ${product.servingSizeLabel}" + if (product.barcode.isNotBlank()) " • ${product.barcode}" else "",
                                    color = TextMuted,
                                    fontSize = 11.sp,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    val ns = product.nutriScore
                                    if (ns != null) {
                                        val nsCol = when (ns) {
                                            "A", "B" -> EmeraldPr
                                            "C" -> AmberSecondary
                                            else -> CoralPrimary
                                        }
                                        Box(
                                            modifier = Modifier
                                                .background(nsCol.copy(alpha = 0.2f), RoundedCornerShape(6.dp))
                                                .padding(horizontal = 6.dp, vertical = 2.dp),
                                        ) {
                                            Text("Nutri-Score $ns", color = nsCol, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    val nova = product.novaGroup
                                    if (nova != null) {
                                        val novaCol = when (nova) {
                                            1, 2 -> EmeraldPr
                                            3 -> AmberSecondary
                                            else -> CoralPrimary
                                        }
                                        Box(
                                            modifier = Modifier
                                                .background(novaCol.copy(alpha = 0.2f), RoundedCornerShape(6.dp))
                                                .padding(horizontal = 6.dp, vertical = 2.dp),
                                        ) {
                                            Text("NOVA $nova", color = novaCol, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    val hb = product.halalBadge
                                    if (hb != null) {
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

                        val hWarn = product.halalWarning
                        if (hWarn != null) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(CoralPrimary.copy(alpha = 0.16f), RoundedCornerShape(10.dp))
                                    .border(1.dp, CoralPrimary.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                                    .padding(10.dp),
                            ) {
                                Text("⚠️ Halal Check — $hWarn", color = CoralPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }

                        // Live Macro Pills
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MacroBox("CALORIES", "${scaled.calories}", "kcal", SunsetOrange, Modifier.weight(1f))
                            MacroBox("PROTEIN", "${scaled.proteinGrams}", "g", EmeraldPr, Modifier.weight(1f))
                            MacroBox("CARBS", "${scaled.carbsGrams}", "g", CyanAccent, Modifier.weight(1f))
                            MacroBox("FAT", "${scaled.fatGrams}", "g", PurpleAccent, Modifier.weight(1f))
                        }

                        // Visual Calorie Macro Split Bar + Micronutrients
                        val pCal = scaled.proteinGrams * 4.0
                        val cCal = scaled.carbsGrams * 4.0
                        val fCal = scaled.fatGrams * 9.0
                        val totalMacroCal = (pCal + cCal + fCal).coerceAtLeast(1.0)
                        val pPct = ((pCal / totalMacroCal) * 100).roundToInt()
                        val cPct = ((cCal / totalMacroCal) * 100).roundToInt()
                        val fPct = (100 - pPct - cPct).coerceAtLeast(0)

                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(SurfaceElevated),
                            ) {
                                if (pCal > 0) Box(Modifier.weight(pCal.toFloat()).fillMaxSize().background(EmeraldPr))
                                if (cCal > 0) Box(Modifier.weight(cCal.toFloat()).fillMaxSize().background(CyanAccent))
                                if (fCal > 0) Box(Modifier.weight(fCal.toFloat()).fillMaxSize().background(PurpleAccent))
                            }
                            Text(
                                text = "Calorie split: $pPct% Protein • $cPct% Carbs • $fPct% Fat",
                                color = TextMuted,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            val extras = buildList {
                                if (scaled.fiberGrams > 0.0) add("🥦 Fiber ${scaled.fiberGrams}g")
                                if (scaled.sugarGrams > 0.0) add("🍬 Sugar ${scaled.sugarGrams}g")
                                if (scaled.saturatedFatGrams > 0.0) add("🧈 Sat. Fat ${scaled.saturatedFatGrams}g")
                                if (scaled.sodiumMg > 0) add("🧂 Sodium ${scaled.sodiumMg}mg")
                            }.joinToString("  •  ")
                            if (extras.isNotBlank()) {
                                Text(extras, color = TextMuted, fontSize = 11.sp)
                            }
                        }

                        // Quick Portion Presets + Exact Grams Input (with Math support!)
                        Text("Portion Size (grams / ml)", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            val srv = product.servingGrams.roundToInt().coerceAtLeast(10)
                            listOf(
                                "0.5× (${(srv / 2).coerceAtLeast(5)}g)" to (srv / 2).coerceAtLeast(5),
                                "1× (${srv}g)" to srv,
                                "1.5× (${(srv * 1.5).roundToInt()}g)" to (srv * 1.5).roundToInt(),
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

                        // Edit & Save Override to Personal Barcode Vault
                        OutlinedButton(
                            onClick = { editingVaultProduct = product },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = null, tint = PurpleAccent, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Edit Macros / Save Override to My Vault", color = PurpleAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }

                        if (product.ingredientsText.isNotBlank()) {
                            Text(
                                text = "Ingredients: ${product.ingredientsText.take(260)}${if (product.ingredientsText.length > 260) "..." else ""}",
                                color = TextMuted,
                                fontSize = 10.sp,
                                lineHeight = 14.sp,
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = {
                                    selectedProduct = null
                                    scanSessionNonce++
                                },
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
                            // PRO LIVE CAMERA BARCODE SCANNER (Tap-to-Focus, Zoom, Torch, Gallery, Multi-Scan Basket)
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                // Top Quick Controls Row (Multi-Scan Toggle + Gallery Scan)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (multiScanMode) EmeraldPr.copy(alpha = 0.2f) else SurfaceDark)
                                            .border(
                                                1.dp,
                                                if (multiScanMode) EmeraldPr else BorderSubtle,
                                                RoundedCornerShape(10.dp),
                                            )
                                            .clickable { multiScanMode = !multiScanMode }
                                            .padding(horizontal = 10.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Icon(
                                            Icons.Default.ShoppingCart,
                                            contentDescription = null,
                                            tint = if (multiScanMode) EmeraldPr else TextMuted,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Text(
                                            text = if (multiScanMode) "Multi-Scan Basket ON" else "Multi-Scan Basket",
                                            color = if (multiScanMode) EmeraldPr else TextPrimary,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = { galleryPicker.launch("image/*") },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        shape = RoundedCornerShape(10.dp),
                                    ) {
                                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("From Photo", fontSize = 11.sp)
                                    }
                                }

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
                                            zoomRatio = zoomRatio,
                                            resetNonce = scanSessionNonce,
                                            onBarcodeDetected = { detectedCode ->
                                                if (!isLoading && selectedProduct == null && editingVaultProduct == null) {
                                                    manualBarcode = detectedCode
                                                    lookupBarcode(detectedCode, fromCamera = true)
                                                }
                                            },
                                        )

                                        // Animated Scanning Laser Viewfinder
                                        val infiniteTransition = rememberInfiniteTransition(label = "scan_laser")
                                        val laserProgress by infiniteTransition.animateFloat(
                                            initialValue = 0f,
                                            targetValue = 1f,
                                            animationSpec = infiniteRepeatable(
                                                animation = tween(1500, easing = LinearEasing),
                                                repeatMode = RepeatMode.Reverse,
                                            ),
                                            label = "laser_y",
                                        )
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.Center)
                                                .fillMaxWidth(0.82f)
                                                .height(146.dp)
                                                .border(2.dp, EmeraldPr, RoundedCornerShape(14.dp)),
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 8.dp)
                                                    .offset(y = (10f + laserProgress * 124f).dp)
                                                    .height(2.5.dp)
                                                    .background(CoralPrimary.copy(alpha = 0.9f), RoundedCornerShape(2.dp)),
                                            )
                                        }

                                        // Zoom & Torch Hardware Controls Overlay
                                        Row(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(10.dp),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(BgDark.copy(alpha = 0.75f))
                                                    .clickable {
                                                        zoomRatio = when {
                                                            zoomRatio < 1.3f -> 1.6f
                                                            zoomRatio < 2.0f -> 2.4f
                                                            else -> 1.0f
                                                        }
                                                    }
                                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                            ) {
                                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                                    Icon(Icons.Default.ZoomIn, contentDescription = "Zoom", tint = CyanAccent, modifier = Modifier.size(15.dp))
                                                    Text(
                                                        text = "${"%.1f".format(zoomRatio)}×",
                                                        color = Color.White,
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Bold,
                                                    )
                                                }
                                            }
                                            IconButton(
                                                onClick = { torchOn = !torchOn },
                                                modifier = Modifier
                                                    .size(36.dp)
                                                    .background(BgDark.copy(alpha = 0.75f), RoundedCornerShape(10.dp)),
                                            ) {
                                                Icon(
                                                    imageVector = if (torchOn) Icons.Default.FlashOn else Icons.Default.FlashOff,
                                                    contentDescription = "Flashlight",
                                                    tint = if (torchOn) GoldPr else Color.White,
                                                    modifier = Modifier.size(19.dp),
                                                )
                                            }
                                        }

                                        // Bottom Status Pill (Waterfall Stage / Toast / Tip)
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomCenter)
                                                .padding(10.dp)
                                                .background(BgDark.copy(alpha = 0.82f), RoundedCornerShape(10.dp))
                                                .padding(horizontal = 12.dp, vertical = 6.dp),
                                        ) {
                                            Text(
                                                text = when {
                                                    isLoading -> lookupStageMsg ?: "Looking up across databases..."
                                                    basketToast != null && multiScanMode -> basketToast!!
                                                    else -> "Tap anywhere to focus • Supports EAN-13, UPC-A/E & EAN-8"
                                                },
                                                color = if (basketToast != null && multiScanMode && !isLoading) EmeraldPr else Color.White,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                        }
                                    }
                                } else {
                                    CameraPermissionPlaceholder(
                                        message = "Camera permission is needed to scan barcodes live.",
                                        onRequest = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }

                                // Live Multi-Scan Basket Strip
                                if (scanBasket.isNotEmpty()) {
                                    val totalKcal = scanBasket.sumOf { (p, g) -> NutritionEngine.scaleProductByGrams(p, g).calories }
                                    val totalPro = scanBasket.sumOf { (p, g) -> NutritionEngine.scaleProductByGrams(p, g).proteinGrams }
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(SurfaceDark, RoundedCornerShape(12.dp))
                                            .border(1.dp, EmeraldPr.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                                            .padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                "🛒 Basket (${scanBasket.size}) • $totalKcal kcal • ${totalPro.roundToInt()}g P",
                                                color = EmeraldPr,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                            )
                                            Button(
                                                onClick = {
                                                    vm.logScanBasket(scanBasket.toList(), mealSlot)
                                                    onDismiss()
                                                },
                                                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPr),
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                                shape = RoundedCornerShape(8.dp),
                                            ) {
                                                Text("Log All", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                                            }
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            scanBasket.forEachIndexed { idx, (prod, g) ->
                                                Row(
                                                    modifier = Modifier
                                                        .background(SurfaceElevated, RoundedCornerShape(8.dp))
                                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                ) {
                                                    Text(
                                                        "${prod.name.take(16)} (${g.roundToInt()}g)",
                                                        color = TextPrimary,
                                                        fontSize = 10.sp,
                                                    )
                                                    Icon(
                                                        Icons.Default.Close,
                                                        contentDescription = "Remove",
                                                        tint = CoralPrimary,
                                                        modifier = Modifier
                                                            .size(14.dp)
                                                            .clickable { scanBasket.removeAt(idx) },
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                // Error + 1-Tap "Scan Nutrition Label (OCR) & Save to Vault" recovery card!
                                errorMsg?.let { err ->
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(CoralPrimary.copy(alpha = 0.14f), RoundedCornerShape(10.dp))
                                            .border(1.dp, CoralPrimary.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                                            .padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(err, color = CoralPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                        notFoundBarcode?.let { missingCode ->
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Button(
                                                    onClick = {
                                                        ocrTargetDraft = ScannedFoodProduct(
                                                            barcode = missingCode,
                                                            name = "",
                                                            sourceDatabase = "My Vault",
                                                        )
                                                        editingVaultProduct = null
                                                        ocrStatusMsg = null
                                                        mode = 1
                                                    },
                                                    colors = ButtonDefaults.buttonColors(containerColor = PurpleAccent),
                                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                    shape = RoundedCornerShape(8.dp),
                                                ) {
                                                    Icon(Icons.Default.DocumentScanner, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                                                    Spacer(Modifier.width(4.dp))
                                                    Text("Scan Nutrition Label (OCR)", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                                }
                                                OutlinedButton(
                                                    onClick = {
                                                        editingVaultProduct = ScannedFoodProduct(
                                                            barcode = missingCode,
                                                            name = "",
                                                            sourceDatabase = "My Vault",
                                                        )
                                                    },
                                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                    shape = RoundedCornerShape(8.dp),
                                                ) {
                                                    Text("Type Macros", fontSize = 11.sp)
                                                }
                                            }
                                        }
                                    }
                                }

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
                            // ON-DEVICE ML KIT NUTRITION LABEL OCR SCANNER (UK/EU & US LABELS!)
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    "Point at any back-of-pack Nutrition Table (UK 'Typical Values' or US 'Nutrition Facts') & tap Capture!",
                                    color = TextMuted,
                                    fontSize = 11.sp,
                                )
                                if (hasCameraPermission) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .weight(1f)
                                            .clip(RoundedCornerShape(16.dp))
                                            .border(2.dp, PurpleAccent, RoundedCornerShape(16.dp)),
                                    ) {
                                        CameraNutritionLabelOcrPreview(
                                            torchEnabled = torchOn,
                                            captureRequested = ocrCaptureRequested,
                                            onCaptureHandled = { ocrCaptureRequested = false },
                                            onTextRecognized = { rawText ->
                                                val parsed = NutritionLabelOcrParser.parse(rawText)
                                                if (parsed != null) {
                                                    fireFeedback()
                                                    val base = ocrTargetDraft ?: editingVaultProduct ?: ScannedFoodProduct(
                                                        barcode = notFoundBarcode ?: manualBarcode,
                                                        name = "",
                                                        sourceDatabase = "Label OCR",
                                                    )
                                                    ocrTargetDraft = null
                                                    editingVaultProduct = base.copy(
                                                        servingGrams = parsed.servingGrams,
                                                        servingSizeLabel = "${parsed.servingGrams.roundToInt()}g",
                                                        caloriesPer100g = parsed.caloriesPer100g,
                                                        proteinPer100g = parsed.proteinPer100g,
                                                        carbsPer100g = parsed.carbsPer100g,
                                                        fatPer100g = parsed.fatPer100g,
                                                        fiberPer100g = parsed.fiberPer100g,
                                                        sugarPer100g = parsed.sugarPer100g,
                                                        saturatedFatPer100g = parsed.saturatedFatPer100g,
                                                        sodiumMgPer100g = parsed.sodiumMgPer100g,
                                                        sourceDatabase = "Label OCR (${parsed.detectedBasis})",
                                                        needsMacros = false,
                                                    )
                                                    ocrStatusMsg = null
                                                } else {
                                                    ocrStatusMsg = "Couldn't detect enough macro rows — hold steady closer to the nutrition table and tap Capture again."
                                                }
                                            },
                                        )
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.Center)
                                                .fillMaxWidth(0.86f)
                                                .height(220.dp)
                                                .border(2.dp, GoldPr, RoundedCornerShape(14.dp)),
                                        )
                                        IconButton(
                                            onClick = { torchOn = !torchOn },
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(10.dp)
                                                .background(BgDark.copy(alpha = 0.75f), RoundedCornerShape(10.dp)),
                                        ) {
                                            Icon(
                                                imageVector = if (torchOn) Icons.Default.FlashOn else Icons.Default.FlashOff,
                                                contentDescription = "Flashlight",
                                                tint = if (torchOn) GoldPr else Color.White,
                                            )
                                        }
                                    }
                                } else {
                                    CameraPermissionPlaceholder(
                                        message = "Camera permission is needed to read nutrition labels via OCR.",
                                        onRequest = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }

                                ocrStatusMsg?.let { msg ->
                                    Text(msg, color = AmberSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    OutlinedButton(
                                        onClick = { galleryPicker.launch("image/*") },
                                        modifier = Modifier.height(50.dp),
                                        shape = RoundedCornerShape(12.dp),
                                    ) {
                                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Photo", fontSize = 12.sp)
                                    }
                                    Button(
                                        onClick = {
                                            ocrStatusMsg = "Reading label..."
                                            ocrCaptureRequested = true
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = PurpleAccent),
                                        modifier = Modifier.weight(1f).height(50.dp),
                                        shape = RoundedCornerShape(12.dp),
                                    ) {
                                        Icon(Icons.Default.DocumentScanner, contentDescription = null, tint = Color.White)
                                        Spacer(Modifier.width(6.dp))
                                        Text("Capture & Read Nutrition Label", color = Color.White, fontWeight = FontWeight.ExtraBold)
                                    }
                                }
                            }
                        }

                        2 -> {
                            // MULTI-SOURCE PARALLEL FOOD SEARCH (Vault + Open Food Facts + USDA + Nutritionix + Edamam)
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedTextField(
                                        value = searchQuery,
                                        onValueChange = { searchQuery = it },
                                        placeholder = { Text("e.g. Halal chicken breast, Greek yogurt, Whey...") },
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
                                            "Searches My Vault, Open Food Facts (4M+ UK/EU/Global) & USDA FoodData Central (+ Nutritionix/Edamam if linked) in parallel!",
                                            color = TextMuted,
                                            fontSize = 11.sp,
                                        )
                                        if (recentFoods.isNotEmpty()) {
                                            Text("RECENTLY SCANNED", color = CyanAccent, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                                            recentFoods.take(10).forEach { prod ->
                                                FoodSearchResultRow(prod) {
                                                    selectedProduct = prod
                                                    gramsInput = prod.servingGrams.roundToInt().toString()
                                                }
                                            }
                                        }
                                    }
                                    searchResults.forEach { prod ->
                                        FoodSearchResultRow(prod) {
                                            selectedProduct = prod
                                            gramsInput = prod.servingGrams.roundToInt().toString()
                                        }
                                    }
                                }
                            }
                        }

                        3 -> {
                            // PERSONAL BARCODE VAULT + QUICK MANUAL MACRO ENTRY
                            Column(
                                modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                // Personal Barcode Vault Section
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("MY PERSONAL BARCODE VAULT (${vaultFoods.size})", color = PurpleAccent, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                                        Text("Saved foods work 100% offline in 0ms", color = TextMuted, fontSize = 10.sp)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            editingVaultProduct = ScannedFoodProduct(
                                                barcode = manualBarcode,
                                                name = "",
                                                sourceDatabase = "My Vault",
                                            )
                                        },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        shape = RoundedCornerShape(8.dp),
                                    ) {
                                        Icon(Icons.Default.BookmarkAdd, contentDescription = null, tint = PurpleAccent, modifier = Modifier.size(15.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("New Vault Food", fontSize = 11.sp)
                                    }
                                }

                                if (vaultFoods.isEmpty()) {
                                    Text(
                                        "No saved vault foods yet. Scan a nutrition label (OCR) or tap 'Edit / Save to My Vault' on any product to store your go-to foods offline!",
                                        color = TextMuted,
                                        fontSize = 11.sp,
                                    )
                                } else {
                                    vaultFoods.forEach { prod ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .background(SurfaceDark, RoundedCornerShape(12.dp))
                                                .border(1.dp, PurpleAccent.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                                                .clickable {
                                                    selectedProduct = prod
                                                    gramsInput = prod.servingGrams.roundToInt().toString()
                                                }
                                                .padding(10.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(prod.name, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                                Text(
                                                    "${prod.caloriesPer100g.roundToInt()} kcal • ${prod.proteinPer100g}g P / 100g" +
                                                        if (prod.barcode.isNotBlank()) " • #${prod.barcode}" else "",
                                                    color = EmeraldPr,
                                                    fontSize = 11.sp,
                                                )
                                            }
                                            IconButton(
                                                onClick = { vm.deleteCustomBarcodedFood(prod.barcode.ifBlank { prod.name }) },
                                                modifier = Modifier.size(28.dp),
                                            ) {
                                                Icon(Icons.Default.Delete, contentDescription = "Delete", tint = TextMuted, modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    }
                                }

                                Spacer(Modifier.height(4.dp))
                                Text("⚡ QUICK ONE-OFF MACROS", color = CyanAccent, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)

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
                                Button(
                                    onClick = {
                                        val p = RedditAllStarAnalytics.evaluateMathExpression(quickPro) ?: 0.0
                                        val c = RedditAllStarAnalytics.evaluateMathExpression(quickCarbs) ?: 0.0
                                        val f = RedditAllStarAnalytics.evaluateMathExpression(quickFat) ?: 0.0
                                        val k = RedditAllStarAnalytics.evaluateMathExpression(quickCals)?.toInt()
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
                                    modifier = Modifier.fillMaxWidth().height(50.dp),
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
}

@Composable
private fun VaultFoodEditorView(
    initial: ScannedFoodProduct,
    mealSlot: String,
    onScanLabelOcr: () -> Unit,
    onSaveOnly: (ScannedFoodProduct) -> Unit,
    onSaveAndLog: (ScannedFoodProduct, Double) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier,
) {
    var name by remember(initial) { mutableStateOf(initial.name) }
    var brand by remember(initial) { mutableStateOf(initial.brand) }
    var barcode by remember(initial) { mutableStateOf(initial.barcode) }
    var servingGrams by remember(initial) { mutableStateOf(initial.servingGrams.roundToInt().toString()) }
    var kcal100 by remember(initial) { mutableStateOf(if (initial.caloriesPer100g > 0) initial.caloriesPer100g.roundToInt().toString() else "") }
    var pro100 by remember(initial) { mutableStateOf(if (initial.proteinPer100g > 0) initial.proteinPer100g.toString() else "") }
    var carb100 by remember(initial) { mutableStateOf(if (initial.carbsPer100g > 0) initial.carbsPer100g.toString() else "") }
    var fat100 by remember(initial) { mutableStateOf(if (initial.fatPer100g > 0) initial.fatPer100g.toString() else "") }
    var fib100 by remember(initial) { mutableStateOf(if (initial.fiberPer100g > 0) initial.fiberPer100g.toString() else "") }
    var sug100 by remember(initial) { mutableStateOf(if (initial.sugarPer100g > 0) initial.sugarPer100g.toString() else "") }

    fun buildProduct(): ScannedFoodProduct {
        val p = RedditAllStarAnalytics.evaluateMathExpression(pro100) ?: 0.0
        val c = RedditAllStarAnalytics.evaluateMathExpression(carb100) ?: 0.0
        val f = RedditAllStarAnalytics.evaluateMathExpression(fat100) ?: 0.0
        val k = RedditAllStarAnalytics.evaluateMathExpression(kcal100) ?: ((p * 4) + (c * 4) + (f * 9))
        val sg = (RedditAllStarAnalytics.evaluateMathExpression(servingGrams) ?: 100.0).coerceIn(5.0, 2000.0)
        return initial.copy(
            barcode = BarcodeNormalizer.cleanDigits(barcode),
            name = name.trim().ifBlank { "Custom Food (${barcode.takeLast(6)})" },
            brand = brand.trim(),
            servingGrams = sg,
            servingSizeLabel = "${sg.roundToInt()}g",
            caloriesPer100g = k.coerceAtLeast(0.0),
            proteinPer100g = p.coerceAtLeast(0.0),
            carbsPer100g = c.coerceAtLeast(0.0),
            fatPer100g = f.coerceAtLeast(0.0),
            fiberPer100g = (RedditAllStarAnalytics.evaluateMathExpression(fib100) ?: 0.0).coerceAtLeast(0.0),
            sugarPer100g = (RedditAllStarAnalytics.evaluateMathExpression(sug100) ?: 0.0).coerceAtLeast(0.0),
            sourceDatabase = "My Vault",
            needsMacros = false,
        )
    }

    Column(
        modifier = modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(PurpleAccent.copy(alpha = 0.16f), RoundedCornerShape(12.dp))
                .border(1.dp, PurpleAccent.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                .padding(10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("SAVE TO MY BARCODE VAULT", color = PurpleAccent, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    if (initial.needsMacros) "Product identified! Scan back label via OCR or enter per-100g macros."
                    else "Saved values override online DBs & scan offline in 0ms.",
                    color = TextPrimary,
                    fontSize = 11.sp,
                )
            }
            Button(
                onClick = onScanLabelOcr,
                colors = ButtonDefaults.buttonColors(containerColor = PurpleAccent),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                shape = RoundedCornerShape(8.dp),
            ) {
                Icon(Icons.Default.DocumentScanner, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("OCR Label", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }

        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Product Name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = brand,
                onValueChange = { brand = it },
                label = { Text("Brand") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = barcode,
                onValueChange = { barcode = it.filter { c -> c.isDigit() } },
                label = { Text("Barcode") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
        }

        Text("NUTRITION PER 100g / 100ml", color = CyanAccent, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = kcal100,
                onValueChange = { kcal100 = it },
                label = { Text("Kcal / 100g") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = servingGrams,
                onValueChange = { servingGrams = it },
                label = { Text("Default Serving (g)") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(value = pro100, onValueChange = { pro100 = it }, label = { Text("Protein") }, singleLine = true, modifier = Modifier.weight(1f))
            OutlinedTextField(value = carb100, onValueChange = { carb100 = it }, label = { Text("Carbs") }, singleLine = true, modifier = Modifier.weight(1f))
            OutlinedTextField(value = fat100, onValueChange = { fat100 = it }, label = { Text("Fat") }, singleLine = true, modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(value = fib100, onValueChange = { fib100 = it }, label = { Text("Fiber (opt)") }, singleLine = true, modifier = Modifier.weight(1f))
            OutlinedTextField(value = sug100, onValueChange = { sug100 = it }, label = { Text("Sugar (opt)") }, singleLine = true, modifier = Modifier.weight(1f))
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = onCancel, modifier = Modifier.height(48.dp)) { Text("Back") }
            OutlinedButton(
                onClick = { onSaveOnly(buildProduct()) },
                modifier = Modifier.height(48.dp),
            ) { Text("Save Vault", fontSize = 12.sp) }
            Button(
                onClick = {
                    val prod = buildProduct()
                    onSaveAndLog(prod, prod.servingGrams)
                },
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPr),
                modifier = Modifier.weight(1f).height(48.dp),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text("Save & Log", color = Color.Black, fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}

@Composable
private fun FoodSearchResultRow(prod: ScannedFoodProduct, onSelect: () -> Unit) {
    val badgeCol = sourceBadgeColor(prod.sourceDatabase)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(SurfaceDark, RoundedCornerShape(12.dp))
            .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
            .clickable { onSelect() }
            .padding(10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    modifier = Modifier
                        .background(badgeCol.copy(alpha = 0.18f), RoundedCornerShape(5.dp))
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                ) {
                    Text(sourceBadgeLabel(prod.sourceDatabase), color = badgeCol, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold)
                }
                if (prod.halalBadge != null) {
                    Text("✓ Halal", color = CyanAccent, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                }
                if (prod.halalWarning != null) {
                    Text("⚠️", fontSize = 10.sp)
                }
            }
            Text(prod.name, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (prod.brand.isNotBlank()) {
                Text(prod.brand, color = CyanAccent, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(
                "Per 100g: ${prod.caloriesPer100g.roundToInt()} kcal • ${prod.proteinPer100g.roundToInt()}g P • ${prod.carbsPer100g.roundToInt()}g C • ${prod.fatPer100g.roundToInt()}g F",
                color = EmeraldPr,
                fontSize = 11.sp,
            )
        }
        Text("Select →", color = CyanAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun CameraPermissionPlaceholder(
    message: String,
    onRequest: () -> Unit,
    modifier: Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(SurfaceDark, RoundedCornerShape(16.dp))
            .border(1.dp, BorderSubtle, RoundedCornerShape(16.dp))
            .padding(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Default.QrCodeScanner, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(48.dp))
            Text(message, color = TextPrimary, fontSize = 14.sp)
            Button(
                onClick = onRequest,
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPr),
            ) {
                Text("Enable Camera", color = Color.Black, fontWeight = FontWeight.Bold)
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

private fun sourceBadgeLabel(src: String): String = when {
    src.contains("Vault", true) -> "📦 MY VAULT"
    src.contains("Cached", true) -> "⚡ ${src.uppercase()}"
    src.contains("USDA", true) -> "🏛️ USDA FDC"
    src.contains("FatSecret", true) -> "🥗 FATSECRET"
    src.contains("Nutritionix", true) -> "🍽️ NUTRITIONIX"
    src.contains("Edamam", true) -> "🔬 EDAMAM"
    src.contains("UPCitemdb", true) -> "🏷️ UPCITEMDB"
    src.contains("OCR", true) -> "🧾 ${src.uppercase()}"
    else -> "🌍 OPEN FOOD FACTS"
}

private fun sourceBadgeColor(src: String): Color = when {
    src.contains("Vault", true) -> PurpleAccent
    src.contains("Cached", true) -> GoldPr
    src.contains("USDA", true) -> ElectricBlue
    src.contains("FatSecret", true) -> EmeraldPr
    src.contains("Nutritionix", true) -> SunsetOrange
    src.contains("Edamam", true) -> MagentaAccent
    src.contains("OCR", true) -> PurpleAccent
    else -> CyanAccent
}

private fun createFoodBarcodeScanner() = BarcodeScanning.getClient(
    BarcodeScannerOptions.Builder()
        .setBarcodeFormats(
            Barcode.FORMAT_EAN_13,
            Barcode.FORMAT_EAN_8,
            Barcode.FORMAT_UPC_A,
            Barcode.FORMAT_UPC_E,
            Barcode.FORMAT_CODE_128,
            Barcode.FORMAT_ITF,
        )
        .build()
)

private fun triggerScanFeedback(context: Context, beepEnabled: Boolean, vibrateEnabled: Boolean) {
    if (beepEnabled) {
        runCatching {
            val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 85)
            tg.startTone(ToneGenerator.TONE_PROP_BEEP, 130)
        }
    }
    if (vibrateEnabled) {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            vibrator.vibrate(VibrationEffect.createOneShot(90, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }
}

/**
 * Hardware-tuned CameraX + ML Kit Barcode Scanner with:
 * - Retail-only barcode format filtering (2-3x faster, no accidental QR triggers)
 * - 2-frame stability confirmation + GS1 check-digit validation
 * - Tap-to-Focus & Live Zoom Ratio control
 */
@SuppressLint("ClickableViewAccessibility")
@androidx.annotation.OptIn(ExperimentalGetImage::class)
@Composable
private fun CameraBarcodePreview(
    torchEnabled: Boolean,
    zoomRatio: Float,
    resetNonce: Int,
    onBarcodeDetected: (String) -> Unit,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestCallback by rememberUpdatedState(onBarcodeDetected)
    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }
    val scanner = remember { createFoodBarcodeScanner() }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }

    // Thread-safe 2-frame confirmation state (reset cleanly via resetNonce for continuous Multi-Scan!)
    val lastCandidate = remember { AtomicReference("") }
    val lastEmitted = remember { AtomicReference("") }

    LaunchedEffect(resetNonce) {
        lastCandidate.set("")
        lastEmitted.set("")
    }
    LaunchedEffect(torchEnabled, boundCamera) {
        runCatching { boundCamera?.cameraControl?.enableTorch(torchEnabled) }
    }
    LaunchedEffect(zoomRatio, boundCamera) {
        runCatching { boundCamera?.cameraControl?.setZoomRatio(zoomRatio) }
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
            previewView.setOnTouchListener { view, event ->
                if (event.action == MotionEvent.ACTION_UP) {
                    runCatching {
                        val pt = previewView.meteringPointFactory.createPoint(event.x, event.y)
                        val action = FocusMeteringAction.Builder(pt).build()
                        boundCamera?.cameraControl?.startFocusAndMetering(action)
                    }
                    view.performClick()
                }
                true
            }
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
                                if (raw != null && BarcodeNormalizer.isValidGtinCheckDigit(raw)) {
                                    if (raw == lastCandidate.get() && raw != lastEmitted.get()) {
                                        lastEmitted.set(raw)
                                        latestCallback(raw)
                                    } else {
                                        lastCandidate.set(raw)
                                    }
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

/**
 * On-Device CameraX + Google ML Kit Text Recognition Preview for reading UK/EU & US Nutrition Labels.
 */
@SuppressLint("ClickableViewAccessibility")
@androidx.annotation.OptIn(ExperimentalGetImage::class)
@Composable
private fun CameraNutritionLabelOcrPreview(
    torchEnabled: Boolean,
    captureRequested: Boolean,
    onCaptureHandled: () -> Unit,
    onTextRecognized: (String) -> Unit,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestOnText by rememberUpdatedState(onTextRecognized)
    val latestOnHandled by rememberUpdatedState(onCaptureHandled)
    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }
    val recognizer = remember { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    val wantCapture = remember { AtomicBoolean(false) }

    LaunchedEffect(captureRequested) {
        if (captureRequested) wantCapture.set(true)
    }
    LaunchedEffect(torchEnabled, boundCamera) {
        runCatching { boundCamera?.cameraControl?.enableTorch(torchEnabled) }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { recognizer.close() }
            cameraExecutor.shutdown()
        }
    }

    AndroidView(
        factory = { ctx ->
            val previewView = PreviewView(ctx)
            previewView.setOnTouchListener { view, event ->
                if (event.action == MotionEvent.ACTION_UP) {
                    runCatching {
                        val pt = previewView.meteringPointFactory.createPoint(event.x, event.y)
                        boundCamera?.cameraControl?.startFocusAndMetering(FocusMeteringAction.Builder(pt).build())
                    }
                    view.performClick()
                }
                true
            }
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
                    if (mediaImage != null && wantCapture.compareAndSet(true, false)) {
                        val img = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
                        recognizer.process(img)
                            .addOnSuccessListener { result ->
                                latestOnHandled()
                                latestOnText(result.text)
                            }
                            .addOnFailureListener {
                                latestOnHandled()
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
