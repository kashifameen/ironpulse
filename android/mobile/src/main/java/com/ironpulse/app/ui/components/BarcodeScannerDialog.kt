package com.ironpulse.app.ui.components

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.MotionEvent
import android.view.View
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.UseCase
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
import androidx.compose.material.icons.filled.Warning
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
import androidx.compose.runtime.key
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
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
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
    /** Diary day to log to (YYYY-MM-DD); null means today. */
    dateKey: String? = null,
    barcodePreviewContent: (@Composable (torchEnabled: Boolean, zoomRatio: Float, resetNonce: Int, onBarcodeDetected: (String) -> Unit, onCameraError: (String?) -> Unit) -> Unit)? = null,
    ocrPreviewContent: (@Composable (torchEnabled: Boolean, captureRequested: Boolean, onCaptureHandled: () -> Unit, onTextRecognized: (String) -> Unit, onCameraError: (String?) -> Unit) -> Unit)? = null,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val settings by vm.settings.collectAsState()
    val vaultFoods by vm.customBarcodedFoods.collectAsState()
    val recentFoods by vm.recentFoods.collectAsState()
    val favoriteFoods by vm.favoriteFoods.collectAsState()
    val addOns by vm.foodAddOns.collectAsState()
    val logDateKey = dateKey ?: vm.todayDateKey()
    LaunchedEffect(Unit) { vm.refreshFoodAddOns() }

    // Search suggestions (FatSecret autocomplete), fetched a moment after typing stops
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    // "Describe or photo a meal": recognised foods waiting for review
    var describeText by remember { mutableStateOf("") }
    val describedFoods = remember { mutableStateListOf<Pair<ScannedFoodProduct, Double>>() }
    var describeBusy by remember { mutableStateOf(false) }
    var describeError by remember { mutableStateOf<String?>(null) }

    // Map incoming initialMode cleanly onto our 4 tabs: 0=Scan, 1=Label OCR, 2=Search, 3=Vault/Quick
    var mode by remember {
        mutableIntStateOf(
            when (initialMode) {
                0 -> 0
                1 -> 2
                2 -> 3
                3 -> 1
                else -> 0
            }
        )
    }
    var mealSlot by remember { mutableStateOf(defaultMealSlot) }

    var hasCameraPermission by remember {
        mutableStateOf(
            runCatching {
                ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
            }.getOrDefault(false)
        )
    }
    var hasRequestedCameraPermission by remember { mutableStateOf(false) }

    var manualBarcode by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<ScannedFoodProduct>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    // Each barcode lookup / text search gets a number; a result whose number is no longer the
    // latest (a newer search started, or the mode changed) is dropped instead of shown.
    val requestSeq = remember { java.util.concurrent.atomic.AtomicInteger(0) }
    var searchJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var lookupStageMsg by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var notFoundBarcode by remember { mutableStateOf<String?>(null) }

    var selectedProduct by remember { mutableStateOf<ScannedFoodProduct?>(null) }
    var gramsInput by remember { mutableStateOf("100") }
    var torchOn by remember { mutableStateOf(false) }
    var zoomRatio by remember { mutableFloatStateOf(1f) }
    var scanSessionNonce by remember { mutableIntStateOf(0) }
    var barcodeCameraError by remember { mutableStateOf<String?>(null) }
    var ocrCameraError by remember { mutableStateOf<String?>(null) }
    var barcodeHasFlash by remember { mutableStateOf(false) }
    var ocrHasFlash by remember { mutableStateOf(false) }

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

    // Re-check camera permission on resume (e.g. after returning from App Settings)
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasCameraPermission = runCatching {
                    ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                }.getOrDefault(false)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        if (!granted) {
            hasRequestedCameraPermission = true
        }
    }

    fun requestCameraPermission() {
        runCatching {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }.onFailure {
            hasRequestedCameraPermission = true
            val msg = "Unable to open camera permission prompt. Enable Camera in App Settings or use Manual / Photo / Search."
            if (mode == 1) ocrStatusMsg = msg else errorMsg = msg
        }
    }

    fun openAppSettings() {
        runCatching {
            val settingsIntent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null),
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(settingsIntent)
        }.onFailure {
            val msg = "Unable to open App Settings on this device. You can still type a barcode, scan from a photo, or search."
            if (mode == 1) ocrStatusMsg = msg else errorMsg = msg
        }
    }

    LaunchedEffect(mode) {
        if ((mode == 0 || mode == 1) && !hasCameraPermission && !hasRequestedCameraPermission) {
            requestCameraPermission()
        }
    }

    fun fireFeedback() {
        triggerScanFeedback(context, settings.barcodeBeepEnabled, settings.barcodeVibrateEnabled)
    }

    fun handleOcrText(rawText: String, failureMessage: String) {
        val parsed = NutritionLabelOcrParser.parse(rawText)
        if (parsed != null) {
            fireFeedback()
            val base = ocrTargetDraft ?: editingVaultProduct ?: ScannedFoodProduct(
                barcode = notFoundBarcode ?: manualBarcode,
                name = "",
                sourceDatabase = "Label OCR",
            )
            val safeServing = parsed.servingGrams.safeFinite(100.0).coerceIn(5.0, 2000.0)
            ocrTargetDraft = null
            editingVaultProduct = base.copy(
                servingGrams = safeServing,
                servingSizeLabel = "${safeServing.safeRoundToInt(100)}g",
                caloriesPer100g = parsed.caloriesPer100g.safeFinite(0.0).coerceIn(0.0, 100_000.0),
                proteinPer100g = parsed.proteinPer100g.safeFinite(0.0).coerceIn(0.0, 100_000.0),
                carbsPer100g = parsed.carbsPer100g.safeFinite(0.0).coerceIn(0.0, 100_000.0),
                fatPer100g = parsed.fatPer100g.safeFinite(0.0).coerceIn(0.0, 100_000.0),
                fiberPer100g = parsed.fiberPer100g.safeFinite(0.0).coerceIn(0.0, 100_000.0),
                sugarPer100g = parsed.sugarPer100g.safeFinite(0.0).coerceIn(0.0, 100_000.0),
                saturatedFatPer100g = parsed.saturatedFatPer100g.safeFinite(0.0).coerceIn(0.0, 100_000.0),
                sodiumMgPer100g = parsed.sodiumMgPer100g.safeFinite(0.0).coerceIn(0.0, 100_000.0),
                sourceDatabase = "Label OCR (${parsed.detectedBasis})",
                needsMacros = false,
            )
            ocrStatusMsg = null
        } else {
            ocrStatusMsg = failureMessage
        }
    }

    fun openProduct(prod: ScannedFoodProduct) {
        val safeServing = prod.servingGrams.safeFinite(100.0).coerceIn(1.0, 5000.0)
        if (prod.needsMacros) {
            // UPCitemdb identified name/brand/image -> open Vault Editor with 1-tap Label OCR!
            editingVaultProduct = prod
            selectedProduct = null
        } else if (multiScanMode && mode == 0) {
            scanBasket.add(prod to safeServing)
            val scaled = NutritionEngine.scaleProductByGrams(prod, safeServing)
            basketToast = "✓ Added ${prod.name} (${scaled.calories} kcal • ${scaled.proteinGrams}g P)"
            scope.launch {
                delay(1500)
                scanSessionNonce++
            }
        } else {
            selectedProduct = prod
            gramsInput = safeServing.safeRoundToInt(100).toString()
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
        val token = requestSeq.incrementAndGet()
        scope.launch {
            val res = vm.lookupFoodBarcode(clean) { stage ->
                scope.launch {
                    if (isLoading && token == requestSeq.get()) {
                        lookupStageMsg = stage
                    }
                }
            }
            if (token != requestSeq.get()) return@launch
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

    fun runSearch(query: String) {
        if (query.trim().length < 2) return
        isLoading = true
        errorMsg = null
        suggestions = emptyList()
        val token = requestSeq.incrementAndGet()
        searchJob?.cancel()
        searchJob = scope.launch {
            val res = vm.searchFoodProducts(query)
            if (token != requestSeq.get()) return@launch
            isLoading = false
            res.onSuccess { searchResults = it }
                .onFailure { errorMsg = it.message }
        }
    }

    // Switching tabs abandons whatever was still loading in the old one.
    LaunchedEffect(mode) {
        if (isLoading) {
            requestSeq.incrementAndGet()
            searchJob?.cancel()
            isLoading = false
            lookupStageMsg = null
        }
    }

    LaunchedEffect(searchQuery, mode, addOns.suggestions) {
        suggestions = emptyList()
        if (mode == 2 && addOns.suggestions && searchQuery.trim().length >= 2) {
            delay(250)
            suggestions = vm.autocompleteFoods(searchQuery).filterNot { it.equals(searchQuery.trim(), ignoreCase = true) }
        }
    }

    fun runRecognition(call: suspend () -> Result<List<Pair<ScannedFoodProduct, Double>>>) {
        if (describeBusy) return
        describeBusy = true
        describeError = null
        scope.launch {
            val res = call()
            describeBusy = false
            res.onSuccess { found ->
                describedFoods.clear()
                describedFoods.addAll(found)
            }.onFailure { describeError = it.message ?: "Couldn't recognise that meal." }
        }
    }

    fun recognisePhoto(uri: Uri) {
        runRecognition {
            val b64 = withContext(Dispatchers.IO) { MealPhotoEncoder.encode(context, uri) }
            if (b64 == null) Result.failure(IllegalStateException("Couldn't read that photo. Try another one."))
            else vm.recogniseMealPhoto(b64)
        }
    }

    val mealPhotoUri = remember {
        runCatching {
            val dir = java.io.File(context.cacheDir, "meal_photos").apply { mkdirs() }
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", java.io.File(dir, "meal.jpg"))
        }.getOrNull()
    }
    val mealCameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        if (saved && mealPhotoUri != null) recognisePhoto(mealPhotoUri)
    }
    val mealPhotoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) recognisePhoto(uri)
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
                try {
                    recognizer.process(img)
                        .addOnSuccessListener { visionText ->
                            handleOcrText(
                                rawText = visionText.text,
                                failureMessage = "Couldn't read a clear nutrition table — try closer lighting or enter manually.",
                            )
                        }
                        .addOnFailureListener {
                            ocrStatusMsg = "Could not process photo."
                        }
                        .addOnCanceledListener {
                            ocrStatusMsg = "Photo scan was canceled."
                        }
                        .addOnCompleteListener {
                            runCatching { recognizer.close() }
                        }
                } catch (t: Throwable) {
                    runCatching { recognizer.close() }
                    throw t
                }
            }.onFailure {
                ocrStatusMsg = "Could not open selected image. Try another photo or enter macros manually."
            }
        } else {
            runCatching {
                val img = InputImage.fromFilePath(context, uri)
                val scanner = createFoodBarcodeScanner()
                try {
                    scanner.process(img)
                        .addOnSuccessListener { barcodes ->
                            val raw = barcodes.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue
                            if (raw != null) {
                                manualBarcode = BarcodeNormalizer.cleanDigits(raw)
                                lookupBarcode(raw, fromCamera = true)
                            } else {
                                errorMsg = "No barcode found in that image — try a clearer photo."
                            }
                        }
                        .addOnFailureListener {
                            errorMsg = "Could not scan image."
                        }
                        .addOnCanceledListener {
                            errorMsg = "Photo scan was canceled."
                        }
                        .addOnCompleteListener {
                            runCatching { scanner.close() }
                        }
                } catch (t: Throwable) {
                    runCatching { scanner.close() }
                    throw t
                }
            }.onFailure {
                errorMsg = "Could not open selected image. Try another photo or type the barcode."
            }
        }
    }

    fun launchGalleryPicker() {
        runCatching {
            galleryPicker.launch("image/*")
        }.onFailure {
            val msg = "No photo gallery app available on this device. Try typing manually or using the camera."
            if (mode == 1) ocrStatusMsg = msg else errorMsg = msg
        }
    }

    var useLiveCameraViewfinder by remember { mutableStateOf(false) }

    fun launchGoogleNativeScanner() {
        errorMsg = null
        runCatching {
            val options = GmsBarcodeScannerOptions.Builder()
                .setBarcodeFormats(
                    Barcode.FORMAT_EAN_13,
                    Barcode.FORMAT_EAN_8,
                    Barcode.FORMAT_UPC_A,
                    Barcode.FORMAT_UPC_E,
                    Barcode.FORMAT_CODE_128,
                    Barcode.FORMAT_ITF,
                )
                .enableAutoZoom()
                .build()
            val gmsScanner = GmsBarcodeScanning.getClient(context, options)
            gmsScanner.startScan()
                .addOnSuccessListener { barcode ->
                    val raw = barcode.rawValue?.trim().orEmpty()
                    if (raw.isNotBlank()) {
                        manualBarcode = BarcodeNormalizer.cleanDigits(raw)
                        lookupBarcode(raw, fromCamera = true)
                    } else {
                        errorMsg = "No barcode detected — try again or type the barcode below."
                    }
                }
                .addOnCanceledListener {
                    // User backed out of Google scanner cleanly
                }
                .addOnFailureListener { err ->
                    errorMsg = "Google Native Scanner unavailable (${err.localizedMessage ?: "Play Services"}). Try Built-in Viewfinder, From Photo, or type the barcode below."
                }
        }.onFailure { err ->
            errorMsg = "Could not start Google Scanner (${err.localizedMessage ?: "unavailable"}). Try Built-in Viewfinder or From Photo."
        }
    }

    BackHandler(onBack = onDismiss)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(50f)
            .background(BgDark)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Column(
            modifier = Modifier
                .testTag("barcode_dialog")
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
                        ocrCaptureRequested = false
                        barcodeCameraError = null
                        ocrCameraError = null
                        scanSessionNonce++
                    },
                    label = { Text("📷 Barcode", fontSize = 11.sp) },
                    modifier = Modifier.testTag("tab_barcode"),
                )
                FilterChip(
                    selected = mode == 1,
                    onClick = {
                        mode = 1
                        selectedProduct = null
                        editingVaultProduct = null
                        ocrStatusMsg = null
                        ocrCaptureRequested = false
                        barcodeCameraError = null
                        ocrCameraError = null
                    },
                    label = { Text("🧾 Label OCR", fontSize = 11.sp) },
                    modifier = Modifier.testTag("tab_ocr"),
                )
                FilterChip(
                    selected = mode == 2,
                    onClick = {
                        mode = 2
                        selectedProduct = null
                        editingVaultProduct = null
                        errorMsg = null
                        ocrCaptureRequested = false
                        barcodeCameraError = null
                        ocrCameraError = null
                    },
                    label = { Text("🔍 Search", fontSize = 11.sp) },
                    modifier = Modifier.testTag("tab_search"),
                )
                FilterChip(
                    selected = mode == 3,
                    onClick = {
                        mode = 3
                        selectedProduct = null
                        editingVaultProduct = null
                        errorMsg = null
                        ocrCaptureRequested = false
                        barcodeCameraError = null
                        ocrCameraError = null
                    },
                    label = { Text("📦 Vault (${vaultFoods.size}) / Quick", fontSize = 11.sp) },
                    modifier = Modifier.testTag("tab_vault"),
                )
                if (addOns.describe || addOns.photo) {
                    FilterChip(
                        selected = mode == 4,
                        onClick = {
                            mode = 4
                            selectedProduct = null
                            editingVaultProduct = null
                            errorMsg = null
                            ocrCaptureRequested = false
                            barcodeCameraError = null
                            ocrCameraError = null
                        },
                        label = { Text(if (addOns.photo) "✍️ Describe / Photo" else "✍️ Describe", fontSize = 11.sp) },
                        modifier = Modifier.testTag("tab_describe"),
                    )
                }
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
                        ocrCaptureRequested = false
                        mode = 1
                    },
                    onSaveOnly = { saved ->
                        vm.saveCustomBarcodedFood(saved)
                        editingVaultProduct = null
                        selectedProduct = saved
                        gramsInput = saved.servingGrams.safeFinite(100.0).coerceIn(1.0, 5000.0).safeRoundToInt(100).toString()
                    },
                    onSaveAndLog = { saved, logGrams ->
                        vm.saveCustomBarcodedFood(saved)
                        vm.logScannedFood(saved, logGrams, mealSlot, source = "barcode", dateKey = logDateKey)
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
                    val grams = RedditAllStarAnalytics.evaluateMathExpression(gramsInput)
                        ?.takeIf { it.isFinite() }
                        ?.coerceIn(1.0, 5000.0)
                        ?: product.servingGrams.safeFinite(100.0).coerceIn(1.0, 5000.0)
                    val scaled = NutritionEngine.scaleProductByGrams(product, grams)
                    var servingBase by remember(product) { mutableStateOf<Double?>(null) }
                    var servingQty by remember(product) { mutableStateOf(1.0) }
                    val isFavorite = remember(favoriteFoods, product) { vm.isFavoriteFood(product) }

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
                        val pCal = (scaled.proteinGrams.safeFinite(0.0) * 4.0).coerceAtLeast(0.0)
                        val cCal = (scaled.carbsGrams.safeFinite(0.0) * 4.0).coerceAtLeast(0.0)
                        val fCal = (scaled.fatGrams.safeFinite(0.0) * 9.0).coerceAtLeast(0.0)
                        val totalMacroCal = (pCal + cCal + fCal).safeFinite(1.0).coerceAtLeast(1.0)
                        val pPct = ((pCal / totalMacroCal) * 100.0).safeRoundToInt(0).coerceIn(0, 100)
                        val cPct = ((cCal / totalMacroCal) * 100.0).safeRoundToInt(0).coerceIn(0, 100)
                        val fPct = (100 - pPct - cPct).coerceIn(0, 100)
                        val pW = pCal.safeFinite(0.0).toFloat()
                        val cW = cCal.safeFinite(0.0).toFloat()
                        val fW = fCal.safeFinite(0.0).toFloat()

                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(SurfaceElevated),
                            ) {
                                if (pW.isFinite() && pW > 0f) Box(Modifier.weight(pW).fillMaxSize().background(EmeraldPr))
                                if (cW.isFinite() && cW > 0f) Box(Modifier.weight(cW).fillMaxSize().background(CyanAccent))
                                if (fW.isFinite() && fW > 0f) Box(Modifier.weight(fW).fillMaxSize().background(PurpleAccent))
                            }
                            Text(
                                text = "Calorie split: $pPct% Protein • $cPct% Carbs • $fPct% Fat",
                                color = TextMuted,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            val extras = buildList {
                                if (scaled.fiberGrams.safeFinite(0.0) > 0.0) add("🥦 Fiber ${scaled.fiberGrams}g")
                                if (scaled.sugarGrams.safeFinite(0.0) > 0.0) add("🍬 Sugar ${scaled.sugarGrams}g")
                                if (scaled.saturatedFatGrams.safeFinite(0.0) > 0.0) add("🧈 Sat. Fat ${scaled.saturatedFatGrams}g")
                                if (scaled.sodiumMg > 0) add("🧂 Sodium ${scaled.sodiumMg}mg")
                            }.joinToString("  •  ")
                            if (extras.isNotBlank()) {
                                Text(extras, color = TextMuted, fontSize = 11.sp)
                            }
                        }

                        // Named servings from the food database ("1 slice", "1 cup") with a quantity stepper
                        if (product.servings.isNotEmpty()) {
                            Text("Servings", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                product.servings.forEach { srv ->
                                    FilterChip(
                                        selected = servingBase == srv.grams,
                                        onClick = {
                                            servingBase = srv.grams
                                            servingQty = 1.0
                                            gramsInput = NutritionEngine.formatAmount(srv.grams)
                                        },
                                        label = { Text("${srv.label} (${srv.grams.safeRoundToInt()}g)", fontSize = 11.sp) },
                                        modifier = Modifier.testTag("serving_chip"),
                                    )
                                }
                            }
                            servingBase?.let { base ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            servingQty = (servingQty - 0.5).coerceAtLeast(0.5)
                                            gramsInput = NutritionEngine.formatAmount(base * servingQty)
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.testTag("serving_minus"),
                                    ) { Text("−", fontWeight = FontWeight.Bold) }
                                    Text(
                                        "${NutritionEngine.formatAmount(servingQty)} ×",
                                        color = TextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.testTag("serving_qty"),
                                    )
                                    OutlinedButton(
                                        onClick = {
                                            servingQty = (servingQty + 0.5).coerceAtMost(20.0)
                                            gramsInput = NutritionEngine.formatAmount(base * servingQty)
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.testTag("serving_plus"),
                                    ) { Text("+", fontWeight = FontWeight.Bold) }
                                }
                            }
                        }

                        // Quick Portion Presets + Exact Grams Input (with Math support!)
                        Text("Portion Size (grams / ml)", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            val srv = product.servingGrams.safeFinite(100.0).coerceIn(10.0, 2000.0).safeRoundToInt(100).coerceAtLeast(10)
                            val halfSrv = (srv / 2).coerceAtLeast(5)
                            val oneHalfSrv = (srv * 1.5).safeRoundToInt(srv)
                            val doubleSrv = (srv * 2).coerceAtMost(5000)
                            listOf(
                                "0.5× (${halfSrv}g)" to halfSrv,
                                "1× (${srv}g)" to srv,
                                "1.5× (${oneHalfSrv}g)" to oneHalfSrv,
                                "2× (${doubleSrv}g)" to doubleSrv,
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
                            modifier = Modifier.fillMaxWidth().testTag("grams_input"),
                            shape = RoundedCornerShape(12.dp),
                        )

                        OutlinedButton(
                            onClick = { vm.toggleFavoriteFood(product) },
                            modifier = Modifier.fillMaxWidth().testTag("favorite_food_btn"),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text(
                                if (isFavorite) "★ In your favourites (tap to remove)" else "☆ Add to favourites",
                                color = GoldPr,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }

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
                                        dateKey = logDateKey,
                                    )
                                    onDismiss()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPr),
                                modifier = Modifier.weight(1f).height(50.dp).testTag("log_food_btn"),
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
                            val canUseBarcodeTorch = if (barcodePreviewContent != null) true else barcodeHasFlash
                            LaunchedEffect(canUseBarcodeTorch) {
                                if (!canUseBarcodeTorch) torchOn = false
                            }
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
                                            .testTag("multi_scan_toggle")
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
                                        onClick = { launchGalleryPicker() },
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
                                        val handleDetectedBarcode: (String) -> Unit = { detectedCode ->
                                            if (!isLoading && selectedProduct == null && editingVaultProduct == null) {
                                                manualBarcode = BarcodeNormalizer.cleanDigits(detectedCode)
                                                lookupBarcode(detectedCode, fromCamera = true)
                                            }
                                        }
                                        if (barcodePreviewContent != null) {
                                            barcodePreviewContent(
                                                torchOn,
                                                zoomRatio,
                                                scanSessionNonce,
                                                handleDetectedBarcode,
                                                { err -> barcodeCameraError = err },
                                            )
                                            barcodeCameraError?.let { err ->
                                                CameraErrorFallback(
                                                    message = err,
                                                    onRetry = {
                                                        barcodeCameraError = null
                                                        scanSessionNonce++
                                                    },
                                                )
                                            }
                                        } else if (!useLiveCameraViewfinder) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .background(SurfaceDark)
                                                    .padding(18.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.Center,
                                            ) {
                                                Icon(
                                                    Icons.Default.QrCodeScanner,
                                                    contentDescription = null,
                                                    tint = EmeraldPr,
                                                    modifier = Modifier.size(48.dp),
                                                )
                                                Spacer(Modifier.height(10.dp))
                                                Text(
                                                    "Instant Barcode Scanner",
                                                    color = TextPrimary,
                                                    fontSize = 18.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                )
                                                Spacer(Modifier.height(4.dp))
                                                Text(
                                                    "Uses Google's native hardware scanner with auto-zoom & torch — fast and crash-free on Samsung & Pixel.",
                                                    color = TextMuted,
                                                    fontSize = 12.sp,
                                                )
                                                Spacer(Modifier.height(16.dp))
                                                Button(
                                                    onClick = { launchGoogleNativeScanner() },
                                                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldPr),
                                                    modifier = Modifier.fillMaxWidth().height(50.dp),
                                                    shape = RoundedCornerShape(12.dp),
                                                ) {
                                                    Icon(Icons.Default.QrCodeScanner, contentDescription = null, tint = Color.Black)
                                                    Spacer(Modifier.width(8.dp))
                                                    Text("Scan Barcode Now", color = Color.Black, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                                                }
                                                Spacer(Modifier.height(8.dp))
                                                OutlinedButton(
                                                    onClick = { useLiveCameraViewfinder = true },
                                                    modifier = Modifier.fillMaxWidth(),
                                                    shape = RoundedCornerShape(10.dp),
                                                ) {
                                                    Text("Use Built-in Live Viewfinder", color = CyanAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                                }
                                            }
                                        } else {
                                            CameraBarcodePreview(
                                                torchEnabled = torchOn,
                                                zoomRatio = zoomRatio,
                                                resetNonce = scanSessionNonce,
                                                onBarcodeDetected = handleDetectedBarcode,
                                                onCameraError = { err -> barcodeCameraError = err },
                                                onFlashAvailabilityChanged = { hasFlash -> barcodeHasFlash = hasFlash },
                                            )
                                        }

                                        if (barcodeCameraError == null && (barcodePreviewContent != null || useLiveCameraViewfinder)) {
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
                                                    onClick = { if (canUseBarcodeTorch) torchOn = !torchOn },
                                                    enabled = canUseBarcodeTorch,
                                                    modifier = Modifier
                                                        .size(36.dp)
                                                        .background(BgDark.copy(alpha = 0.75f), RoundedCornerShape(10.dp)),
                                                ) {
                                                    Icon(
                                                        imageVector = if (torchOn && canUseBarcodeTorch) Icons.Default.FlashOn else Icons.Default.FlashOff,
                                                        contentDescription = "Flashlight",
                                                        tint = when {
                                                            !canUseBarcodeTorch -> TextMuted.copy(alpha = 0.45f)
                                                            torchOn -> GoldPr
                                                            else -> Color.White
                                                        },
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
                                    }
                                } else {
                                    CameraPermissionPlaceholder(
                                        message = "Camera permission is needed to scan barcodes live.",
                                        showOpenSettings = hasRequestedCameraPermission,
                                        onRequest = { requestCameraPermission() },
                                        onOpenSettings = { openAppSettings() },
                                        modifier = Modifier.weight(1f),
                                    )
                                }

                                // Live Multi-Scan Basket Strip
                                if (scanBasket.isNotEmpty()) {
                                    val totalKcal = scanBasket.sumOf { (p, g) -> NutritionEngine.scaleProductByGrams(p, g.safeFinite(100.0)).calories }
                                    val totalPro = scanBasket.sumOf { (p, g) -> NutritionEngine.scaleProductByGrams(p, g.safeFinite(100.0)).proteinGrams.safeFinite(0.0) }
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
                                                "🛒 Basket (${scanBasket.size}) • $totalKcal kcal • ${totalPro.safeRoundToInt()}g P",
                                                color = EmeraldPr,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                            )
                                            Button(
                                                onClick = {
                                                    vm.logScanBasket(scanBasket.toList(), mealSlot, dateKey = logDateKey)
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
                                                        "${prod.name.take(16)} (${g.safeRoundToInt(100)}g)",
                                                        color = TextPrimary,
                                                        fontSize = 10.sp,
                                                    )
                                                    Icon(
                                                        Icons.Default.Close,
                                                        contentDescription = "Remove",
                                                        tint = CoralPrimary,
                                                        modifier = Modifier
                                                            .size(14.dp)
                                                            .clickable {
                                                                if (idx in scanBasket.indices) {
                                                                    scanBasket.removeAt(idx)
                                                                }
                                                            },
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
                                                        ocrCaptureRequested = false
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
                                        onValueChange = { manualBarcode = it.filter { ch -> ch in '0'..'9' } },
                                        label = { Text("Or type barcode digits") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        singleLine = true,
                                        modifier = Modifier.weight(1f).testTag("manual_barcode_input"),
                                        shape = RoundedCornerShape(12.dp),
                                    )
                                    Button(
                                        onClick = { lookupBarcode(manualBarcode) },
                                        enabled = !isLoading && manualBarcode.length >= 6,
                                        modifier = Modifier.height(54.dp).testTag("manual_lookup_btn"),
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
                            val canUseOcrTorch = if (ocrPreviewContent != null) true else ocrHasFlash
                            LaunchedEffect(canUseOcrTorch) {
                                if (!canUseOcrTorch) torchOn = false
                            }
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
                                        val handleLiveOcr: (String) -> Unit = { rawText ->
                                            handleOcrText(
                                                rawText = rawText,
                                                failureMessage = "Couldn't detect enough macro rows — hold steady closer to the nutrition table and tap Capture again.",
                                            )
                                        }
                                        if (ocrPreviewContent != null) {
                                            ocrPreviewContent(
                                                torchOn,
                                                ocrCaptureRequested,
                                                { ocrCaptureRequested = false },
                                                handleLiveOcr,
                                                { err -> ocrCameraError = err },
                                            )
                                            ocrCameraError?.let { err ->
                                                CameraErrorFallback(
                                                    message = err,
                                                    onRetry = {
                                                        ocrCameraError = null
                                                        ocrCaptureRequested = false
                                                    },
                                                )
                                            }
                                        } else {
                                            CameraNutritionLabelOcrPreview(
                                                torchEnabled = torchOn,
                                                captureRequested = ocrCaptureRequested,
                                                onCaptureHandled = { ocrCaptureRequested = false },
                                                onTextRecognized = handleLiveOcr,
                                                onCameraError = { err -> ocrCameraError = err },
                                                onFlashAvailabilityChanged = { hasFlash -> ocrHasFlash = hasFlash },
                                            )
                                        }
                                        if (ocrCameraError == null) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.Center)
                                                    .fillMaxWidth(0.86f)
                                                    .height(220.dp)
                                                    .border(2.dp, GoldPr, RoundedCornerShape(14.dp)),
                                            )
                                            IconButton(
                                                onClick = { if (canUseOcrTorch) torchOn = !torchOn },
                                                enabled = canUseOcrTorch,
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(10.dp)
                                                    .background(BgDark.copy(alpha = 0.75f), RoundedCornerShape(10.dp)),
                                            ) {
                                                Icon(
                                                    imageVector = if (torchOn && canUseOcrTorch) Icons.Default.FlashOn else Icons.Default.FlashOff,
                                                    contentDescription = "Flashlight",
                                                    tint = when {
                                                        !canUseOcrTorch -> TextMuted.copy(alpha = 0.45f)
                                                        torchOn -> GoldPr
                                                        else -> Color.White
                                                    },
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    CameraPermissionPlaceholder(
                                        message = "Camera permission is needed to read nutrition labels via OCR.",
                                        showOpenSettings = hasRequestedCameraPermission,
                                        onRequest = { requestCameraPermission() },
                                        onOpenSettings = { openAppSettings() },
                                        modifier = Modifier.weight(1f),
                                    )
                                }

                                ocrStatusMsg?.let { msg ->
                                    Text(msg, color = AmberSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    OutlinedButton(
                                        onClick = { launchGalleryPicker() },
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
                                        enabled = hasCameraPermission && ocrCameraError == null,
                                        colors = ButtonDefaults.buttonColors(containerColor = PurpleAccent),
                                        modifier = Modifier.weight(1f).height(50.dp).testTag("ocr_capture_btn"),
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
                                        modifier = Modifier.weight(1f).testTag("search_input"),
                                        shape = RoundedCornerShape(12.dp),
                                    )
                                    Button(
                                        onClick = { runSearch(searchQuery) },
                                        enabled = !isLoading && searchQuery.trim().length >= 2,
                                        modifier = Modifier.height(54.dp).testTag("search_btn"),
                                        shape = RoundedCornerShape(12.dp),
                                    ) {
                                        if (isLoading) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                                        else Text("Search")
                                    }
                                }

                                if (suggestions.isNotEmpty()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        suggestions.forEach { suggestion ->
                                            FilterChip(
                                                selected = false,
                                                onClick = {
                                                    searchQuery = suggestion
                                                    runSearch(suggestion)
                                                },
                                                label = { Text(suggestion, fontSize = 11.sp) },
                                                modifier = Modifier.testTag("search_suggestion"),
                                            )
                                        }
                                    }
                                }

                                errorMsg?.let { Text(it, color = CoralPrimary, fontSize = 12.sp) }

                                Column(
                                    modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    if (searchResults.isEmpty() && !isLoading && favoriteFoods.isNotEmpty()) {
                                        Text("★ FAVOURITES", color = GoldPr, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                                        favoriteFoods.take(12).forEach { prod ->
                                            FoodSearchResultRow(prod) {
                                                selectedProduct = prod
                                                gramsInput = prod.servingGrams.safeFinite(100.0).coerceIn(1.0, 5000.0).safeRoundToInt(100).toString()
                                            }
                                        }
                                    }
                                    if (searchResults.isEmpty() && !isLoading) {
                                        Text(
                                            "Searches FatSecret, My Vault, Open Food Facts and USDA together.",
                                            color = TextMuted,
                                            fontSize = 11.sp,
                                        )
                                        if (recentFoods.isNotEmpty()) {
                                            Text("RECENTLY SCANNED", color = CyanAccent, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                                            recentFoods.take(10).forEach { prod ->
                                                FoodSearchResultRow(prod) {
                                                    selectedProduct = prod
                                                    gramsInput = prod.servingGrams.safeFinite(100.0).coerceIn(1.0, 5000.0).safeRoundToInt(100).toString()
                                                }
                                            }
                                        }
                                    }
                                    searchResults.forEach { prod ->
                                        FoodSearchResultRow(prod) {
                                            selectedProduct = prod
                                            gramsInput = prod.servingGrams.safeFinite(100.0).coerceIn(1.0, 5000.0).safeRoundToInt(100).toString()
                                        }
                                    }
                                }
                            }
                        }

                        4 -> {
                            DescribeMealTab(
                                modifier = Modifier.weight(1f),
                                canDescribe = addOns.describe,
                                canPhoto = addOns.photo,
                                text = describeText,
                                onTextChange = { describeText = it },
                                busy = describeBusy,
                                error = describeError,
                                foods = describedFoods,
                                mealSlot = mealSlot,
                                onDescribe = { runRecognition { vm.describeMeal(describeText) } },
                                onTakePhoto = {
                                    if (!hasCameraPermission) {
                                        requestCameraPermission()
                                    } else if (mealPhotoUri != null) {
                                        runCatching { mealCameraLauncher.launch(mealPhotoUri) }
                                            .onFailure { describeError = "Couldn't open the camera. Pick a photo instead." }
                                    }
                                },
                                onPickPhoto = {
                                    runCatching { mealPhotoPicker.launch("image/*") }
                                        .onFailure { describeError = "Couldn't open your photos." }
                                },
                                onChangeGrams = { index, grams ->
                                    if (index in describedFoods.indices) {
                                        describedFoods[index] = describedFoods[index].first to grams.coerceIn(1.0, 5000.0)
                                    }
                                },
                                onRemove = { index -> if (index in describedFoods.indices) describedFoods.removeAt(index) },
                                onLogAll = {
                                    vm.logScanBasket(describedFoods.toList(), mealSlot, dateKey = logDateKey, source = "describe")
                                    onDismiss()
                                },
                            )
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
                                                    gramsInput = prod.servingGrams.safeFinite(100.0).coerceIn(1.0, 5000.0).safeRoundToInt(100).toString()
                                                }
                                                .padding(10.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(prod.name, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                                Text(
                                                    "${prod.caloriesPer100g.safeRoundToInt()} kcal • ${prod.proteinPer100g.safeFinite(0.0)}g P / 100g" +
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
                                        val p = RedditAllStarAnalytics.evaluateMathExpression(quickPro)?.takeIf { it.isFinite() }?.coerceIn(0.0, 100_000.0) ?: 0.0
                                        val c = RedditAllStarAnalytics.evaluateMathExpression(quickCarbs)?.takeIf { it.isFinite() }?.coerceIn(0.0, 100_000.0) ?: 0.0
                                        val f = RedditAllStarAnalytics.evaluateMathExpression(quickFat)?.takeIf { it.isFinite() }?.coerceIn(0.0, 100_000.0) ?: 0.0
                                        val k = (RedditAllStarAnalytics.evaluateMathExpression(quickCals)?.takeIf { it.isFinite() }
                                            ?: ((p * 4.0) + (c * 4.0) + (f * 9.0)))
                                            .coerceIn(0.0, 100_000.0)
                                            .safeRoundToInt(0)
                                        vm.logQuickMacros(
                                            name = quickName.ifBlank { "Quick Macros" },
                                            calories = k,
                                            protein = p,
                                            carbs = c,
                                            fat = f,
                                            mealSlot = mealSlot,
                                            dateKey = logDateKey,
                                        )
                                        onDismiss()
                                    },
                                    enabled = quickName.isNotBlank() || quickCals.isNotBlank() || quickPro.isNotBlank(),
                                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldPr),
                                    modifier = Modifier.fillMaxWidth().height(50.dp).testTag("quick_log_btn"),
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
    var servingGrams by remember(initial) {
        mutableStateOf(initial.servingGrams.safeFinite(100.0).coerceIn(5.0, 2000.0).safeRoundToInt(100).toString())
    }
    var kcal100 by remember(initial) {
        val v = initial.caloriesPer100g.safeFinite(0.0)
        mutableStateOf(if (v > 0.0) v.safeRoundToInt().toString() else "")
    }
    var pro100 by remember(initial) {
        val v = initial.proteinPer100g.safeFinite(0.0)
        mutableStateOf(if (v > 0.0) v.toString() else "")
    }
    var carb100 by remember(initial) {
        val v = initial.carbsPer100g.safeFinite(0.0)
        mutableStateOf(if (v > 0.0) v.toString() else "")
    }
    var fat100 by remember(initial) {
        val v = initial.fatPer100g.safeFinite(0.0)
        mutableStateOf(if (v > 0.0) v.toString() else "")
    }
    var fib100 by remember(initial) {
        val v = initial.fiberPer100g.safeFinite(0.0)
        mutableStateOf(if (v > 0.0) v.toString() else "")
    }
    var sug100 by remember(initial) {
        val v = initial.sugarPer100g.safeFinite(0.0)
        mutableStateOf(if (v > 0.0) v.toString() else "")
    }

    fun buildProduct(): ScannedFoodProduct {
        val p = RedditAllStarAnalytics.evaluateMathExpression(pro100)?.takeIf { it.isFinite() }?.coerceIn(0.0, 100_000.0) ?: 0.0
        val c = RedditAllStarAnalytics.evaluateMathExpression(carb100)?.takeIf { it.isFinite() }?.coerceIn(0.0, 100_000.0) ?: 0.0
        val f = RedditAllStarAnalytics.evaluateMathExpression(fat100)?.takeIf { it.isFinite() }?.coerceIn(0.0, 100_000.0) ?: 0.0
        val k = (RedditAllStarAnalytics.evaluateMathExpression(kcal100)?.takeIf { it.isFinite() }
            ?: ((p * 4.0) + (c * 4.0) + (f * 9.0)))
            .coerceIn(0.0, 100_000.0)
        val sg = (RedditAllStarAnalytics.evaluateMathExpression(servingGrams)?.takeIf { it.isFinite() } ?: 100.0)
            .coerceIn(5.0, 2000.0)
        val fib = RedditAllStarAnalytics.evaluateMathExpression(fib100)?.takeIf { it.isFinite() }?.coerceIn(0.0, 100_000.0) ?: 0.0
        val sug = RedditAllStarAnalytics.evaluateMathExpression(sug100)?.takeIf { it.isFinite() }?.coerceIn(0.0, 100_000.0) ?: 0.0
        return initial.copy(
            barcode = BarcodeNormalizer.cleanDigits(barcode),
            name = name.trim().ifBlank { "Custom Food (${barcode.takeLast(6)})" },
            brand = brand.trim(),
            servingGrams = sg,
            servingSizeLabel = "${sg.safeRoundToInt(100)}g",
            caloriesPer100g = k,
            proteinPer100g = p,
            carbsPer100g = c,
            fatPer100g = f,
            fiberPer100g = fib,
            sugarPer100g = sug,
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
                onValueChange = { barcode = it.filter { c -> c in '0'..'9' } },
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
private fun DescribeMealTab(
    modifier: Modifier,
    canDescribe: Boolean,
    canPhoto: Boolean,
    text: String,
    onTextChange: (String) -> Unit,
    busy: Boolean,
    error: String?,
    foods: List<Pair<ScannedFoodProduct, Double>>,
    mealSlot: String,
    onDescribe: () -> Unit,
    onTakePhoto: () -> Unit,
    onPickPhoto: () -> Unit,
    onChangeGrams: (Int, Double) -> Unit,
    onRemove: (Int) -> Unit,
    onLogAll: () -> Unit,
) {
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (canDescribe) {
            OutlinedTextField(
                value = text,
                onValueChange = onTextChange,
                label = { Text("What did you eat?") },
                placeholder = { Text("e.g. 2 scrambled eggs, 2 slices of toast with butter and a banana") },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth().testTag("describe_input"),
                shape = RoundedCornerShape(12.dp),
            )
            Button(
                onClick = onDescribe,
                enabled = !busy && text.trim().length >= 3,
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPr),
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("describe_btn"),
                shape = RoundedCornerShape(12.dp),
            ) { Text("Find these foods", color = Color.Black, fontWeight = FontWeight.ExtraBold) }
        }
        if (canPhoto) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = onTakePhoto,
                    enabled = !busy,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                ) { Text("📷 Photo of my plate", fontSize = 12.sp) }
                OutlinedButton(
                    onClick = onPickPhoto,
                    enabled = !busy,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                ) { Text("🖼 Pick a photo", fontSize = 12.sp) }
            }
        }
        if (busy) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = EmeraldPr)
                Text("Working out what's in it…", color = TextMuted, fontSize = 12.sp)
            }
        }
        error?.let { Text(it, color = CoralPrimary, fontSize = 12.sp) }

        if (foods.isNotEmpty()) {
            Text(
                "Check the amounts, then log. These are estimates.",
                color = TextMuted,
                fontSize = 11.sp,
            )
            foods.forEachIndexed { index, (prod, grams) ->
                val m = NutritionEngine.scaleProductByGrams(prod, grams)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(SurfaceDark, RoundedCornerShape(12.dp))
                        .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(prod.name, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${grams.safeRoundToInt()}g • ${m.calories} kcal • ${m.proteinGrams.safeRoundToInt()}g P • ${m.carbsGrams.safeRoundToInt()}g C • ${m.fatGrams.safeRoundToInt()}g F",
                            color = EmeraldPr,
                            fontSize = 11.sp,
                        )
                    }
                    OutlinedButton(
                        onClick = { onChangeGrams(index, (grams * 0.8).coerceAtLeast(1.0)) },
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp),
                    ) { Text("−") }
                    OutlinedButton(
                        onClick = { onChangeGrams(index, grams * 1.25) },
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp),
                    ) { Text("+") }
                    IconButton(onClick = { onRemove(index) }) {
                        Icon(Icons.Default.Close, contentDescription = "Remove ${prod.name}", tint = TextMuted)
                    }
                }
            }
            val totalKcal = foods.sumOf { (p, g) -> NutritionEngine.scaleProductByGrams(p, g).calories }
            val totalProtein = foods.sumOf { (p, g) -> NutritionEngine.scaleProductByGrams(p, g).proteinGrams }
            Button(
                onClick = onLogAll,
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPr),
                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("describe_log_btn"),
                shape = RoundedCornerShape(12.dp),
            ) {
                Text(
                    "Log ${foods.size} to ${mealSlot.replaceFirstChar { it.uppercase() }} • $totalKcal kcal • ${totalProtein.safeRoundToInt()}g P",
                    color = Color.Black,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 13.sp,
                )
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
                "Per 100g: ${prod.caloriesPer100g.safeRoundToInt()} kcal • ${prod.proteinPer100g.safeRoundToInt()}g P • ${prod.carbsPer100g.safeRoundToInt()}g C • ${prod.fatPer100g.safeRoundToInt()}g F",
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
    showOpenSettings: Boolean,
    onRequest: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier,
) {
    Box(
        modifier = modifier
            .testTag("permission_placeholder")
            .fillMaxWidth()
            .background(SurfaceDark, RoundedCornerShape(16.dp))
            .border(1.dp, BorderSubtle, RoundedCornerShape(16.dp))
            .padding(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Default.QrCodeScanner, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(48.dp))
            Text(message, color = TextPrimary, fontSize = 14.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = onRequest,
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldPr),
                ) {
                    Text("Enable Camera", color = Color.Black, fontWeight = FontWeight.Bold)
                }
                if (showOpenSettings) {
                    OutlinedButton(onClick = onOpenSettings) {
                        Text("Open App Settings", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun CameraErrorFallback(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .testTag("camera_error_banner")
            .fillMaxSize()
            .background(SurfaceDark)
            .padding(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = null,
                tint = AmberSecondary,
                modifier = Modifier.size(42.dp),
            )
            Text(
                text = "Camera Unavailable",
                color = TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = message,
                color = TextMuted,
                fontSize = 12.sp,
            )
            Button(
                onClick = onRetry,
                colors = ButtonDefaults.buttonColors(containerColor = CyanAccent),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text("Retry Camera", color = Color.Black, fontWeight = FontWeight.Bold)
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

private fun Double.safeFinite(default: Double = 0.0): Double =
    if (this.isFinite()) this else default

private fun Double.safeRoundToInt(default: Int = 0): Int =
    if (this.isFinite()) this.coerceIn(-1_000_000.0, 1_000_000.0).roundToInt() else default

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
            try {
                val started = tg.startTone(ToneGenerator.TONE_PROP_BEEP, 130)
                if (started) {
                    Handler(Looper.getMainLooper()).postDelayed(
                        { runCatching { tg.release() } },
                        250L,
                    )
                } else {
                    runCatching { tg.release() }
                }
            } catch (t: Throwable) {
                runCatching { tg.release() }
                throw t
            }
        }
    }
    if (vibrateEnabled) {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator?.hasVibrator() == true) {
                vibrator.vibrate(VibrationEffect.createOneShot(90, VibrationEffect.DEFAULT_AMPLITUDE))
            }
        }
    }
}

/**
 * Hardware-tuned CameraX + ML Kit Barcode Scanner with:
 * - Retail-only barcode format filtering (2-3x faster, no accidental QR triggers)
 * - 2-frame stability confirmation + GS1 check-digit validation
 * - Tap-to-Focus & Live Zoom Ratio control
 * - Full lifecycle, disposal, selector-fallback, and ML Kit failure protection
 */
@SuppressLint("ClickableViewAccessibility")
@androidx.annotation.OptIn(ExperimentalGetImage::class)
@Composable
private fun CameraBarcodePreview(
    torchEnabled: Boolean,
    zoomRatio: Float,
    resetNonce: Int,
    onBarcodeDetected: (String) -> Unit,
    onCameraError: (String?) -> Unit = {},
    onFlashAvailabilityChanged: (Boolean) -> Unit = {},
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestCallback by rememberUpdatedState(onBarcodeDetected)
    val latestOnCameraError by rememberUpdatedState(onCameraError)
    val latestOnFlashAvailable by rememberUpdatedState(onFlashAvailabilityChanged)
    var cameraRetryNonce by remember { mutableIntStateOf(0) }

    key(cameraRetryNonce) {
        val mainHandler = remember { Handler(Looper.getMainLooper()) }
        val isDisposed = remember { AtomicBoolean(false) }
        val boundProvider = remember { AtomicReference<ProcessCameraProvider?>(null) }
        val boundAnalysis = remember { AtomicReference<ImageAnalysis?>(null) }
        val boundPreview = remember { AtomicReference<Preview?>(null) }
        val scanner = remember { runCatching { createFoodBarcodeScanner() }.getOrNull() }
        val cameraExecutor = remember { if (scanner != null) Executors.newSingleThreadExecutor() else null }
        var boundCamera by remember { mutableStateOf<Camera?>(null) }
        var cameraError by remember {
            mutableStateOf(
                if (scanner == null) {
                    "Barcode scanner engine unavailable on this device. You can still type a barcode, scan from a photo, search, or use your Vault."
                } else {
                    null
                }
            )
        }

        // Thread-safe 2-frame confirmation state (reset cleanly via resetNonce for continuous Multi-Scan!)
        val lastCandidate = remember { AtomicReference("") }
        val lastEmitted = remember { AtomicReference("") }

        fun reportCameraError(msg: String) {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                if (!isDisposed.get()) cameraError = msg
            } else {
                mainHandler.post {
                    if (!isDisposed.get()) cameraError = msg
                }
            }
        }

        LaunchedEffect(cameraError) {
            latestOnCameraError(cameraError)
        }
        LaunchedEffect(resetNonce) {
            lastCandidate.set("")
            lastEmitted.set("")
        }
        LaunchedEffect(torchEnabled, boundCamera) {
            val cam = boundCamera ?: return@LaunchedEffect
            val hasFlash = runCatching { cam.cameraInfo.hasFlashUnit() }.getOrDefault(false)
            if (hasFlash) {
                runCatching { cam.cameraControl.enableTorch(torchEnabled) }
            }
        }
        LaunchedEffect(zoomRatio, boundCamera) {
            val cam = boundCamera ?: return@LaunchedEffect
            runCatching {
                val clampedZoom = cam.cameraInfo.zoomState.value?.let { zs ->
                    val minZ = zs.minZoomRatio.takeIf { it.isFinite() } ?: 1f
                    val maxZ = zs.maxZoomRatio.takeIf { it.isFinite() && it >= minZ } ?: minZ
                    zoomRatio.coerceIn(minZ, maxZ)
                } ?: zoomRatio.coerceAtLeast(1f)
                cam.cameraControl.setZoomRatio(clampedZoom)
            }
        }

        DisposableEffect(cameraRetryNonce) {
            onDispose {
                isDisposed.set(true)
                val analysis = boundAnalysis.getAndSet(null)
                runCatching { analysis?.clearAnalyzer() }
                val preview = boundPreview.getAndSet(null)
                val provider = boundProvider.getAndSet(null)
                if (provider != null) {
                    runCatching {
                        val toUnbind: List<UseCase> = listOfNotNull(preview, analysis)
                        if (toUnbind.isNotEmpty()) {
                            provider.unbind(*toUnbind.toTypedArray())
                        } else {
                            provider.unbindAll()
                        }
                    }
                }
                boundCamera = null
                latestOnFlashAvailable(false)
                latestOnCameraError(null)
                runCatching { scanner?.close() }
                runCatching { cameraExecutor?.shutdown() }
            }
        }

        val currentError = cameraError
        if (currentError != null || scanner == null || cameraExecutor == null) {
            CameraErrorFallback(
                message = currentError
                    ?: "Barcode scanner engine unavailable on this device. You can still type a barcode, scan from a photo, search, or use your Vault.",
                onRetry = {
                    cameraError = null
                    cameraRetryNonce++
                },
            )
        } else {
            AndroidView(
                factory = { ctx ->
                    val previewView = try {
                        PreviewView(ctx).apply {
                            implementationMode = PreviewView.ImplementationMode.PERFORMANCE
                        }
                    } catch (_: Throwable) {
                        reportCameraError("Camera preview unavailable on this device. You can still type a barcode, scan from a photo, search, or use your Vault.")
                        null
                    }
                    if (previewView == null) {
                        View(ctx)
                    } else {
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
                        try {
                            val providerFuture = ProcessCameraProvider.getInstance(ctx.applicationContext)
                            providerFuture.addListener({
                                if (isDisposed.get()) return@addListener
                                var localAnalysis: ImageAnalysis? = null
                                try {
                                    val provider = providerFuture.get()
                                    if (isDisposed.get()) return@addListener
                                    if (!lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.INITIALIZED)) {
                                        return@addListener
                                    }

                                    val selector = when {
                                        runCatching { provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) }.getOrDefault(false) ->
                                            CameraSelector.DEFAULT_BACK_CAMERA
                                        runCatching { provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) }.getOrDefault(false) ->
                                            CameraSelector.DEFAULT_FRONT_CAMERA
                                        else -> null
                                    }
                                    if (selector == null) {
                                        reportCameraError("No camera available on this device. You can still type a barcode, scan from a photo, search, or use your Vault.")
                                        return@addListener
                                    }

                                    val preview = Preview.Builder().build().also {
                                        it.surfaceProvider = previewView.surfaceProvider
                                    }
                                    val analysis = ImageAnalysis.Builder()
                                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                        .build()
                                    localAnalysis = analysis

                                    analysis.setAnalyzer(cameraExecutor) { imageProxy ->
                                        try {
                                            if (isDisposed.get()) {
                                                runCatching { imageProxy.close() }
                                                return@setAnalyzer
                                            }
                                            val mediaImage = imageProxy.image
                                            if (mediaImage == null) {
                                                runCatching { imageProxy.close() }
                                                return@setAnalyzer
                                            }
                                            val img = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
                                            scanner.process(img)
                                                .addOnSuccessListener { barcodes ->
                                                    if (isDisposed.get()) return@addOnSuccessListener
                                                    val raw = barcodes.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue
                                                    if (raw != null && BarcodeNormalizer.isValidGtinCheckDigit(raw)) {
                                                        if (raw == lastCandidate.get() && raw != lastEmitted.get()) {
                                                            lastEmitted.set(raw)
                                                            mainHandler.post {
                                                                if (!isDisposed.get()) {
                                                                    latestCallback(raw)
                                                                }
                                                            }
                                                        } else {
                                                            lastCandidate.set(raw)
                                                        }
                                                    }
                                                }
                                                .addOnCompleteListener {
                                                    runCatching { imageProxy.close() }
                                                }
                                        } catch (_: Throwable) {
                                            runCatching { imageProxy.close() }
                                        }
                                    }

                                    if (isDisposed.get()) {
                                        runCatching { analysis.clearAnalyzer() }
                                        return@addListener
                                    }

                                    boundProvider.set(provider)
                                    boundPreview.set(preview)
                                    boundAnalysis.set(analysis)

                                    provider.unbindAll()
                                    val camera = provider.bindToLifecycle(
                                        lifecycleOwner,
                                        selector,
                                        preview,
                                        analysis,
                                    )
                                    if (isDisposed.get()) {
                                        runCatching {
                                            analysis.clearAnalyzer()
                                            provider.unbind(preview, analysis)
                                        }
                                        return@addListener
                                    }
                                    boundCamera = camera
                                    val hasFlash = runCatching { camera.cameraInfo.hasFlashUnit() }.getOrDefault(false)
                                    latestOnFlashAvailable(hasFlash)
                                } catch (_: Throwable) {
                                    runCatching { localAnalysis?.clearAnalyzer() }
                                    if (!isDisposed.get()) {
                                        reportCameraError("Camera couldn't start. You can still type a barcode, scan from a photo, search, or use your Vault.")
                                    }
                                }
                            }, ContextCompat.getMainExecutor(ctx))
                        } catch (_: Throwable) {
                            reportCameraError("Camera couldn't start. You can still type a barcode, scan from a photo, search, or use your Vault.")
                        }
                        previewView
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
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
    onCameraError: (String?) -> Unit = {},
    onFlashAvailabilityChanged: (Boolean) -> Unit = {},
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestOnText by rememberUpdatedState(onTextRecognized)
    val latestOnHandled by rememberUpdatedState(onCaptureHandled)
    val latestOnCameraError by rememberUpdatedState(onCameraError)
    val latestOnFlashAvailable by rememberUpdatedState(onFlashAvailabilityChanged)
    var cameraRetryNonce by remember { mutableIntStateOf(0) }

    key(cameraRetryNonce) {
        val mainHandler = remember { Handler(Looper.getMainLooper()) }
        val isDisposed = remember { AtomicBoolean(false) }
        val boundProvider = remember { AtomicReference<ProcessCameraProvider?>(null) }
        val boundAnalysis = remember { AtomicReference<ImageAnalysis?>(null) }
        val boundPreview = remember { AtomicReference<Preview?>(null) }
        val recognizer = remember { runCatching { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }.getOrNull() }
        val cameraExecutor = remember { if (recognizer != null) Executors.newSingleThreadExecutor() else null }
        var boundCamera by remember { mutableStateOf<Camera?>(null) }
        var cameraError by remember {
            mutableStateOf(
                if (recognizer == null) {
                    "Nutrition label OCR engine unavailable on this device. You can still scan from a photo, search, or enter macros in your Vault."
                } else {
                    null
                }
            )
        }
        val wantCapture = remember { AtomicBoolean(false) }

        fun reportCameraError(msg: String) {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                if (!isDisposed.get()) cameraError = msg
            } else {
                mainHandler.post {
                    if (!isDisposed.get()) cameraError = msg
                }
            }
        }

        LaunchedEffect(cameraError) {
            latestOnCameraError(cameraError)
        }
        LaunchedEffect(captureRequested) {
            if (captureRequested) wantCapture.set(true)
        }
        LaunchedEffect(torchEnabled, boundCamera) {
            val cam = boundCamera ?: return@LaunchedEffect
            val hasFlash = runCatching { cam.cameraInfo.hasFlashUnit() }.getOrDefault(false)
            if (hasFlash) {
                runCatching { cam.cameraControl.enableTorch(torchEnabled) }
            }
        }

        DisposableEffect(cameraRetryNonce) {
            onDispose {
                isDisposed.set(true)
                val analysis = boundAnalysis.getAndSet(null)
                runCatching { analysis?.clearAnalyzer() }
                val preview = boundPreview.getAndSet(null)
                val provider = boundProvider.getAndSet(null)
                if (provider != null) {
                    runCatching {
                        val toUnbind: List<UseCase> = listOfNotNull(preview, analysis)
                        if (toUnbind.isNotEmpty()) {
                            provider.unbind(*toUnbind.toTypedArray())
                        } else {
                            provider.unbindAll()
                        }
                    }
                }
                boundCamera = null
                latestOnFlashAvailable(false)
                latestOnCameraError(null)
                runCatching { recognizer?.close() }
                runCatching { cameraExecutor?.shutdown() }
            }
        }

        val currentError = cameraError
        if (currentError != null || recognizer == null || cameraExecutor == null) {
            CameraErrorFallback(
                message = currentError
                    ?: "Nutrition label OCR engine unavailable on this device. You can still scan from a photo, search, or enter macros in your Vault.",
                onRetry = {
                    cameraError = null
                    cameraRetryNonce++
                },
            )
        } else {
            AndroidView(
                factory = { ctx ->
                    val previewView = try {
                        PreviewView(ctx).apply {
                            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                        }
                    } catch (_: Throwable) {
                        reportCameraError("Camera preview unavailable on this device. You can still scan from a photo, search, or enter macros in your Vault.")
                        null
                    }
                    if (previewView == null) {
                        View(ctx)
                    } else {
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
                        try {
                            val providerFuture = ProcessCameraProvider.getInstance(ctx.applicationContext)
                            providerFuture.addListener({
                                if (isDisposed.get()) return@addListener
                                var localAnalysis: ImageAnalysis? = null
                                try {
                                    val provider = providerFuture.get()
                                    if (isDisposed.get()) return@addListener
                                    if (!lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.INITIALIZED)) {
                                        return@addListener
                                    }

                                    val selector = when {
                                        runCatching { provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) }.getOrDefault(false) ->
                                            CameraSelector.DEFAULT_BACK_CAMERA
                                        runCatching { provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) }.getOrDefault(false) ->
                                            CameraSelector.DEFAULT_FRONT_CAMERA
                                        else -> null
                                    }
                                    if (selector == null) {
                                        reportCameraError("No camera available on this device. You can still type a barcode, scan from a photo, search, or use your Vault.")
                                        return@addListener
                                    }

                                    val preview = Preview.Builder().build().also {
                                        it.surfaceProvider = previewView.surfaceProvider
                                    }
                                    val analysis = ImageAnalysis.Builder()
                                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                        .build()
                                    localAnalysis = analysis

                                    analysis.setAnalyzer(cameraExecutor) { imageProxy ->
                                        var capturedFrame = false
                                        try {
                                            if (isDisposed.get()) {
                                                runCatching { imageProxy.close() }
                                                return@setAnalyzer
                                            }
                                            val mediaImage = imageProxy.image
                                            if (mediaImage != null && wantCapture.compareAndSet(true, false)) {
                                                capturedFrame = true
                                                val img = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
                                                recognizer.process(img)
                                                    .addOnSuccessListener { result ->
                                                        mainHandler.post {
                                                            if (!isDisposed.get()) {
                                                                latestOnHandled()
                                                                latestOnText(result.text)
                                                            }
                                                        }
                                                    }
                                                    .addOnFailureListener {
                                                        mainHandler.post {
                                                            if (!isDisposed.get()) {
                                                                latestOnHandled()
                                                            }
                                                        }
                                                    }
                                                    .addOnCanceledListener {
                                                        mainHandler.post {
                                                            if (!isDisposed.get()) {
                                                                latestOnHandled()
                                                            }
                                                        }
                                                    }
                                                    .addOnCompleteListener {
                                                        runCatching { imageProxy.close() }
                                                    }
                                            } else {
                                                runCatching { imageProxy.close() }
                                            }
                                        } catch (_: Throwable) {
                                            runCatching { imageProxy.close() }
                                            if (capturedFrame) {
                                                mainHandler.post {
                                                    if (!isDisposed.get()) {
                                                        latestOnHandled()
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    if (isDisposed.get()) {
                                        runCatching { analysis.clearAnalyzer() }
                                        return@addListener
                                    }

                                    boundProvider.set(provider)
                                    boundPreview.set(preview)
                                    boundAnalysis.set(analysis)

                                    provider.unbindAll()
                                    val camera = provider.bindToLifecycle(
                                        lifecycleOwner,
                                        selector,
                                        preview,
                                        analysis,
                                    )
                                    if (isDisposed.get()) {
                                        runCatching {
                                            analysis.clearAnalyzer()
                                            provider.unbind(preview, analysis)
                                        }
                                        return@addListener
                                    }
                                    boundCamera = camera
                                    val hasFlash = runCatching { camera.cameraInfo.hasFlashUnit() }.getOrDefault(false)
                                    latestOnFlashAvailable(hasFlash)
                                } catch (_: Throwable) {
                                    runCatching { localAnalysis?.clearAnalyzer() }
                                    if (!isDisposed.get()) {
                                        reportCameraError("Camera couldn't start. You can still scan from a photo, search, or enter macros in your Vault.")
                                    }
                                }
                            }, ContextCompat.getMainExecutor(ctx))
                        } catch (_: Throwable) {
                            reportCameraError("Camera couldn't start. You can still scan from a photo, search, or enter macros in your Vault.")
                        }
                        previewView
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
