package com.example.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.FlashAuto
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.model.CameraScanStatus
import com.example.model.LiveDocumentDetectionState
import com.example.model.QuadPoints
import com.example.model.ScannedPageItem
import com.example.model.Screen
import com.example.ui.theme.AccentEmerald
import com.example.ui.theme.appTokens
import com.example.util.DocumentVisionDetector
import com.example.util.FastThumbnail
import com.example.viewmodel.PdfToolViewModel
import kotlinx.coroutines.delay
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.max

private val ElectricScanBlue = Color(0xFF38BDF8)

@Composable
fun DocumentScannerCameraScreen(viewModel: PdfToolViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val scannedPages by viewModel.scannedPages.collectAsState()
    val retakeIdx by viewModel.retakeTargetIndex.collectAsState()
    val liveDetection by viewModel.liveScannerDetection.collectAsState()
    val autoCaptureEnabled by viewModel.autoCaptureEnabled.collectAsState()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    var permissionDeniedCount by remember { mutableIntStateOf(0) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        hasCameraPermission = isGranted
        if (!isGranted) {
            permissionDeniedCount++
        }
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    val galleryPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 20)
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            viewModel.importImagesForScanner(uris)
        }
    }

    BackHandler {
        if (scannedPages.isNotEmpty()) {
            viewModel.navigateTo(Screen.DOCUMENT_SCANNER_MANAGER)
        } else {
            viewModel.navigateBack()
        }
    }

    if (!hasCameraPermission) {
        ScannerPermissionView(
            permissionDeniedCount = permissionDeniedCount,
            onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
            onImportGallery = {
                galleryPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onOpenSettings = {
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", context.packageName, null)
                }
                context.startActivity(intent)
            },
            onClose = { viewModel.navigateBack() }
        )
        return
    }

    var cameraProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var isCameraReady by remember { mutableStateOf(false) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var retryTrigger by remember { mutableIntStateOf(0) }
    var previewViewInstance by remember { mutableStateOf<PreviewView?>(null) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var analyzedAspectRatio by remember { mutableFloatStateOf(0.75f) }

    var lensFacing by remember { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }
    var flashMode by remember { mutableIntStateOf(ImageCapture.FLASH_MODE_OFF) }
    var isCapturing by remember { mutableStateOf(false) }
    var showShutterFlash by remember { mutableStateOf(false) }

    val captureInProgress = remember { AtomicBoolean(false) }
    val tracker = remember { DocumentVisionDetector.LiveDocumentTracker() }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }

    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .build()
    }

    val triggerCapture = rememberUpdatedState { quadHint: QuadPoints? ->
        if (!captureInProgress.compareAndSet(false, true)) return@rememberUpdatedState
        isCapturing = true
        showShutterFlash = true
        val outputRawFile = File(
            context.cacheDir,
            "scan_capture_${System.currentTimeMillis()}.jpg"
        )
        val outputOptions = ImageCapture.OutputFileOptions.Builder(outputRawFile).build()

        imageCapture.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    isCapturing = false
                    captureInProgress.set(false)
                    tracker.reset()
                    viewModel.captureContinuousScannerPage(outputRawFile, detectedQuadHint = quadHint)
                }

                override fun onError(exception: ImageCaptureException) {
                    isCapturing = false
                    captureInProgress.set(false)
                    Toast.makeText(
                        context,
                        "Capture failed: ${exception.message}",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        )
    }

    LaunchedEffect(showShutterFlash) {
        if (showShutterFlash) {
            delay(140)
            showShutterFlash = false
        }
    }

    val currentAutoCapture by rememberUpdatedState(autoCaptureEnabled)

    DisposableEffect(Unit) {
        onDispose {
            try {
                cameraProvider?.unbindAll()
            } catch (_: Exception) {
            }
            analysisExecutor.shutdownNow()
        }
    }

    LaunchedEffect(previewViewInstance, lensFacing, hasCameraPermission, lifecycleOwner, retryTrigger) {
        if (!hasCameraPermission) return@LaunchedEffect
        val previewView = previewViewInstance ?: return@LaunchedEffect

        cameraError = null
        isCameraReady = false
        tracker.reset()

        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            try {
                val provider = future.get()
                cameraProvider = provider

                val preferredSelector = CameraSelector.Builder()
                    .requireLensFacing(lensFacing)
                    .build()

                val selector = when {
                    provider.hasCamera(preferredSelector) -> preferredSelector
                    provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) -> {
                        lensFacing = CameraSelector.LENS_FACING_BACK
                        CameraSelector.DEFAULT_BACK_CAMERA
                    }
                    provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) -> {
                        lensFacing = CameraSelector.LENS_FACING_FRONT
                        CameraSelector.DEFAULT_FRONT_CAMERA
                    }
                    else -> throw IllegalStateException("No compatible camera found on this device.")
                }

                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }

                val imageAnalysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
                    .build()

                val isFront = lensFacing == CameraSelector.LENS_FACING_FRONT
                var lastAnalyzedMs = 0L

                imageAnalysis.setAnalyzer(analysisExecutor) { imageProxy ->
                    try {
                        val now = System.currentTimeMillis()
                        if (now - lastAnalyzedMs >= 75L) {
                            lastAnalyzedMs = now
                            val luma = DocumentVisionDetector.extractRotatedLuma(imageProxy, isFrontCamera = isFront)
                            if (luma != null) {
                                val frameAspect = luma.width.toFloat() / max(1, luma.height).toFloat()
                                val step = tracker.onFrameAnalyzed(
                                    frame = luma,
                                    autoCaptureEnabled = currentAutoCapture,
                                    isCurrentlyCapturing = captureInProgress.get(),
                                    nowMs = now
                                )
                                ContextCompat.getMainExecutor(context).execute {
                                    if (abs(analyzedAspectRatio - frameAspect) > 0.02f) {
                                        analyzedAspectRatio = frameAspect
                                    }
                                    viewModel.updateLiveScannerDetection(step.uiState)
                                    if (step.shouldTriggerAutoCapture && currentAutoCapture) {
                                        triggerCapture.value(step.uiState.detectedQuad)
                                    }
                                }
                            }
                        }
                    } finally {
                        imageProxy.close()
                    }
                }

                provider.unbindAll()
                val boundCamera = provider.bindToLifecycle(
                    lifecycleOwner,
                    selector,
                    preview,
                    imageCapture,
                    imageAnalysis
                )
                camera = boundCamera
                isCameraReady = true
                cameraError = null
            } catch (e: Exception) {
                e.printStackTrace()
                cameraError = e.message ?: "Failed to start camera preview"
                isCameraReady = false
            }
        }, ContextCompat.getMainExecutor(context))
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSizeChanged { viewportSize = it }
    ) {
        AndroidView(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(previewViewInstance, camera) {
                    detectTapGestures { offset ->
                        val pv = previewViewInstance ?: return@detectTapGestures
                        val cam = camera ?: return@detectTapGestures
                        try {
                            val point = pv.meteringPointFactory.createPoint(offset.x, offset.y)
                            cam.cameraControl.startFocusAndMetering(FocusMeteringAction.Builder(point).build())
                        } catch (_: Exception) {
                        }
                    }
                },
            factory = { ctx ->
                PreviewView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                    previewViewInstance = this
                }
            },
            update = { view ->
                if (previewViewInstance != view) previewViewInstance = view
            }
        )

        // Real-time CV boundary overlay mapped cleanly into FILL_CENTER display coordinates
        LiveDocumentBoundaryOverlay(
            detectionState = liveDetection,
            frameAspectRatio = analyzedAspectRatio,
            viewportSize = viewportSize
        )

        // Crisp shutter flash animation feedback
        AnimatedVisibility(
            visible = showShutterFlash,
            enter = fadeIn(tween(40)),
            exit = fadeOut(tween(140))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.White.copy(alpha = 0.55f))
            )
        }

        if (!isCameraReady && cameraError == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.65f)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = ElectricScanBlue, modifier = Modifier.size(48.dp))
                    Spacer(modifier = Modifier.height(14.dp))
                    Text("Initializing intelligent scanner...", color = Color.White, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        if (cameraError != null) {
            CameraErrorRecoveryCard(
                errorMessage = cameraError,
                onRetry = { retryTrigger++ },
                onImportGallery = {
                    galleryPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onClose = { viewModel.navigateBack() }
            )
        }

        // Top Bar: Close, Auto-Capture ON/OFF Pill, Flash
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        if (scannedPages.isNotEmpty()) {
                            viewModel.navigateTo(Screen.DOCUMENT_SCANNER_MANAGER)
                        } else {
                            viewModel.navigateBack()
                        }
                    },
                    modifier = Modifier
                        .background(Color(0x88000000), CircleShape)
                        .size(48.dp)
                        .testTag("scanner_camera_back_button")
                ) {
                    Icon(imageVector = Icons.Default.Close, contentDescription = "Close Scanner", tint = Color.White)
                }

                // Auto Capture ON/OFF toggle pill
                Surface(
                    color = if (autoCaptureEnabled) Color(0xCC0D47A1) else Color(0xAA1F2937),
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(22.dp))
                        .border(
                            1.dp,
                            if (autoCaptureEnabled) ElectricScanBlue.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.25f),
                            RoundedCornerShape(22.dp)
                        )
                        .clickable { viewModel.setAutoCaptureEnabled(!autoCaptureEnabled) }
                        .testTag("scanner_auto_capture_toggle")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = if (autoCaptureEnabled) ElectricScanBlue else Color.LightGray,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (retakeIdx >= 0) {
                                "Retaking Page ${retakeIdx + 1}"
                            } else if (autoCaptureEnabled) {
                                "Auto Capture: ON"
                            } else {
                                "Auto Capture: OFF"
                            },
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // Flash Mode: OFF / ON / AUTO
                val hasFlash = camera?.cameraInfo?.hasFlashUnit() == true
                IconButton(
                    onClick = {
                        if (hasFlash) {
                            flashMode = when (flashMode) {
                                ImageCapture.FLASH_MODE_OFF -> ImageCapture.FLASH_MODE_ON
                                ImageCapture.FLASH_MODE_ON -> ImageCapture.FLASH_MODE_AUTO
                                else -> ImageCapture.FLASH_MODE_OFF
                            }
                            imageCapture.flashMode = flashMode
                        } else {
                            Toast.makeText(context, "Flash is not available on this camera", Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier
                        .background(Color(0x88000000), CircleShape)
                        .size(48.dp)
                        .testTag("scanner_flash_toggle_button")
                ) {
                    Icon(
                        imageVector = when (flashMode) {
                            ImageCapture.FLASH_MODE_ON -> Icons.Default.FlashOn
                            ImageCapture.FLASH_MODE_AUTO -> Icons.Default.FlashAuto
                            else -> Icons.Default.FlashOff
                        },
                        contentDescription = "Flash Mode",
                        tint = if (flashMode != ImageCapture.FLASH_MODE_OFF && hasFlash) Color(0xFFFACC15) else Color.White
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Real-time Intelligent Status Pill
            val statusColor = when (liveDetection.status) {
                CameraScanStatus.HOLD_STEADY, CameraScanStatus.CAPTURING -> AccentEmerald
                CameraScanStatus.DETECTED -> ElectricScanBlue
                CameraScanStatus.NOT_DETECTED -> Color(0xFFF59E0B)
                CameraScanStatus.LOOKING -> Color.White.copy(alpha = 0.7f)
            }
            Surface(
                color = Color(0xB8090D16),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.testTag("scanner_live_status_banner")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .background(statusColor, CircleShape)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = liveDetection.status.message,
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Bottom Controls: Continuous Capture Tray + Shutter Row
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(Color(0xAA050811))
                .navigationBarsPadding()
                .padding(top = 10.dp, bottom = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (scannedPages.isNotEmpty()) {
                ContinuousCaptureTray(
                    pages = scannedPages,
                    onTapThumbnail = { index -> viewModel.editScannedPage(index) },
                    onReviewAll = { viewModel.navigateTo(Screen.DOCUMENT_SCANNER_MANAGER) }
                )
                Spacer(modifier = Modifier.height(12.dp))
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 28.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Import from Gallery
                IconButton(
                    onClick = {
                        galleryPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier
                        .background(Color(0x881F2937), CircleShape)
                        .size(52.dp)
                        .testTag("scanner_gallery_import_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.PhotoLibrary,
                        contentDescription = "Import from Gallery",
                        tint = Color.White,
                        modifier = Modifier.size(26.dp)
                    )
                }

                // Manual / Auto-Stability Shutter Button with live circular stability arc
                Box(
                    modifier = Modifier
                        .size(84.dp)
                        .clickable(enabled = !isCapturing) {
                            triggerCapture.value(liveDetection.detectedQuad)
                        }
                        .testTag("scanner_capture_shutter_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val ringStroke = 4.dp.toPx()
                        drawCircle(
                            color = Color.White.copy(alpha = 0.45f),
                            style = Stroke(width = ringStroke)
                        )
                        if (liveDetection.stabilityProgress > 0.02f) {
                            drawArc(
                                color = AccentEmerald,
                                startAngle = -90f,
                                sweepAngle = 360f * liveDetection.stabilityProgress,
                                useCenter = false,
                                style = Stroke(width = ringStroke + 1.dp.toPx(), cap = StrokeCap.Round)
                            )
                        } else if (liveDetection.isDocumentLocked) {
                            drawCircle(
                                color = ElectricScanBlue,
                                style = Stroke(width = ringStroke)
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .background(
                                if (isCapturing) Color.Gray
                                else if (liveDetection.status == CameraScanStatus.HOLD_STEADY) AccentEmerald
                                else MaterialTheme.appTokens.primary,
                                CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isCapturing) {
                            CircularProgressIndicator(color = Color.White, modifier = Modifier.size(28.dp))
                        } else {
                            Icon(
                                imageVector = Icons.Default.CameraAlt,
                                contentDescription = "Capture Document",
                                tint = Color.White,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }
                }

                // Camera Lens Switch
                IconButton(
                    onClick = {
                        lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                            CameraSelector.LENS_FACING_FRONT
                        } else {
                            CameraSelector.LENS_FACING_BACK
                        }
                    },
                    modifier = Modifier
                        .background(Color(0x881F2937), CircleShape)
                        .size(52.dp)
                        .testTag("scanner_switch_camera_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Cameraswitch,
                        contentDescription = "Switch Camera",
                        tint = Color.White,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveDocumentBoundaryOverlay(
    detectionState: LiveDocumentDetectionState,
    frameAspectRatio: Float,
    viewportSize: IntSize
) {
    val quad = detectionState.detectedQuad

    val animTlX by animateFloatAsState(quad?.topLeft?.x ?: 0.1f, tween(90), label = "tlX")
    val animTlY by animateFloatAsState(quad?.topLeft?.y ?: 0.14f, tween(90), label = "tlY")
    val animTrX by animateFloatAsState(quad?.topRight?.x ?: 0.9f, tween(90), label = "trX")
    val animTrY by animateFloatAsState(quad?.topRight?.y ?: 0.14f, tween(90), label = "trY")
    val animBrX by animateFloatAsState(quad?.bottomRight?.x ?: 0.9f, tween(90), label = "brX")
    val animBrY by animateFloatAsState(quad?.bottomRight?.y ?: 0.84f, tween(90), label = "brY")
    val animBlX by animateFloatAsState(quad?.bottomLeft?.x ?: 0.1f, tween(90), label = "blX")
    val animBlY by animateFloatAsState(quad?.bottomLeft?.y ?: 0.84f, tween(90), label = "blY")

    Canvas(modifier = Modifier.fillMaxSize()) {
        val vw = if (viewportSize.width > 0) viewportSize.width.toFloat() else size.width
        val vh = if (viewportSize.height > 0) viewportSize.height.toFloat() else size.height
        if (vw <= 1f || vh <= 1f) return@Canvas

        if (quad != null) {
            val viewAspect = vw / vh
            val fAspect = frameAspectRatio.coerceIn(0.4f, 2.2f)

            val scaledW: Float
            val scaledH: Float
            val offsetX: Float
            val offsetY: Float
            if (fAspect > viewAspect) {
                scaledH = vh
                scaledW = vh * fAspect
                offsetX = (scaledW - vw) * 0.5f
                offsetY = 0f
            } else {
                scaledW = vw
                scaledH = vw / fAspect
                offsetX = 0f
                offsetY = (scaledH - vh) * 0.5f
            }

            fun mapPt(nx: Float, ny: Float) = Offset(nx * scaledW - offsetX, ny * scaledH - offsetY)

            val pTL = mapPt(animTlX, animTlY)
            val pTR = mapPt(animTrX, animTrY)
            val pBR = mapPt(animBrX, animBrY)
            val pBL = mapPt(animBlX, animBlY)

            val docPath = Path().apply {
                moveTo(pTL.x, pTL.y)
                lineTo(pTR.x, pTR.y)
                lineTo(pBR.x, pBR.y)
                lineTo(pBL.x, pBL.y)
                close()
            }

            // Dim outside the detected sheet subtly so paper pops visually
            val cutoutPath = Path().apply {
                fillType = PathFillType.EvenOdd
                addRect(Rect(0f, 0f, vw, vh))
                addPath(docPath)
            }
            drawPath(cutoutPath, Color(0x48000000))

            val outlineColor = when (detectionState.status) {
                CameraScanStatus.HOLD_STEADY, CameraScanStatus.CAPTURING -> AccentEmerald
                else -> ElectricScanBlue
            }

            // Soft interior highlight tint
            drawPath(docPath, outlineColor.copy(alpha = 0.14f))

            // Primary border glow & crisp vector boundary
            drawPath(
                docPath,
                color = outlineColor.copy(alpha = 0.35f),
                style = Stroke(width = 7.dp.toPx(), join = StrokeJoin.Round)
            )
            drawPath(
                docPath,
                color = outlineColor,
                style = Stroke(width = 2.6.dp.toPx(), join = StrokeJoin.Round)
            )

            // Crisp corner anchor markers
            listOf(pTL, pTR, pBR, pBL).forEach { corner ->
                drawCircle(color = Color.White, radius = 6.dp.toPx(), center = corner)
                drawCircle(color = outlineColor, radius = 4.dp.toPx(), center = corner)
            }
        } else {
            // Subtle non-intrusive searching reticle when no sheet is locked yet
            val padX = vw * 0.10f
            val topY = vh * 0.18f
            val botY = vh * 0.74f
            val rightX = vw - padX
            val tickLen = 24.dp.toPx()
            val guideColor = Color.White.copy(alpha = 0.45f)
            val stroke = 2.dp.toPx()

            drawLine(guideColor, Offset(padX, topY), Offset(padX + tickLen, topY), stroke)
            drawLine(guideColor, Offset(padX, topY), Offset(padX, topY + tickLen), stroke)
            drawLine(guideColor, Offset(rightX, topY), Offset(rightX - tickLen, topY), stroke)
            drawLine(guideColor, Offset(rightX, topY), Offset(rightX, topY + tickLen), stroke)
            drawLine(guideColor, Offset(rightX, botY), Offset(rightX - tickLen, botY), stroke)
            drawLine(guideColor, Offset(rightX, botY), Offset(rightX, botY - tickLen), stroke)
            drawLine(guideColor, Offset(padX, botY), Offset(padX + tickLen, botY), stroke)
            drawLine(guideColor, Offset(padX, botY), Offset(padX, botY - tickLen), stroke)

            drawRect(
                color = Color.White.copy(alpha = 0.16f),
                topLeft = Offset(padX, topY),
                size = androidx.compose.ui.geometry.Size(rightX - padX, botY - topY),
                style = Stroke(
                    width = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 14f))
                )
            )
        }
    }
}

@Composable
private fun ContinuousCaptureTray(
    pages: List<ScannedPageItem>,
    onTapThumbnail: (Int) -> Unit,
    onReviewAll: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LazyRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(end = 8.dp)
        ) {
            itemsIndexed(pages, key = { _, item -> item.id }) { index, item ->
                Box(
                    modifier = Modifier
                        .size(width = 46.dp, height = 62.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .border(1.5.dp, ElectricScanBlue, RoundedCornerShape(8.dp))
                        .clickable { onTapThumbnail(index) }
                        .testTag("camera_tray_thumb_$index")
                ) {
                    FastThumbnail(
                        uri = Uri.fromFile(item.processedImageFile),
                        contentDescription = "Scanned page ${index + 1}",
                        modifier = Modifier.fillMaxSize()
                    )
                    Surface(
                        color = Color(0xCC0D47A1),
                        shape = RoundedCornerShape(bottomEnd = 6.dp),
                        modifier = Modifier.align(Alignment.TopStart)
                    ) {
                        Text(
                            text = "${index + 1}",
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                }
            }
        }

        Button(
            onClick = onReviewAll,
            colors = ButtonDefaults.buttonColors(containerColor = AccentEmerald),
            shape = RoundedCornerShape(22.dp),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            modifier = Modifier.testTag("scanner_page_counter_badge")
        ) {
            Text(
                text = "Review (${pages.size})",
                color = Color(0xFF042F1E),
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.labelLarge
            )
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = "Review scanned pages",
                tint = Color(0xFF042F1E),
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun ScannerPermissionView(
    permissionDeniedCount: Int,
    onRequestPermission: () -> Unit,
    onImportGallery: () -> Unit,
    onOpenSettings: () -> Unit,
    onClose: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0B1120))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .size(84.dp)
                    .background(MaterialTheme.appTokens.primary.copy(alpha = 0.2f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.DocumentScanner,
                    contentDescription = null,
                    tint = ElectricScanBlue,
                    modifier = Modifier.size(44.dp)
                )
            }
            Spacer(modifier = Modifier.height(22.dp))
            Text(
                text = "Camera Permission Required",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "PDFZentra Document Scanner detects document boundaries in real time using your camera, or you can import existing photos from your gallery.",
                style = MaterialTheme.typography.bodyMedium,
                color = Color(0xFFCBD5E1),
                textAlign = TextAlign.Center,
                lineHeight = 22.sp
            )
            Spacer(modifier = Modifier.height(28.dp))
            Button(
                onClick = onRequestPermission,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("request_camera_permission_button"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.appTokens.primary,
                    contentColor = MaterialTheme.appTokens.onPrimary
                )
            ) {
                Text("Grant Camera Permission", fontWeight = FontWeight.Bold)
            }
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedButton(
                onClick = onImportGallery,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("import_from_gallery_no_perm_button"),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
            ) {
                Icon(imageVector = Icons.Default.PhotoLibrary, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Import Photos from Gallery")
            }
            if (permissionDeniedCount > 0) {
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("open_app_settings_button"),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                ) {
                    Icon(imageVector = Icons.Default.Settings, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Open App Settings")
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "Close Scanner",
                color = Color.Gray,
                modifier = Modifier
                    .clickable { onClose() }
                    .padding(10.dp)
                    .testTag("close_camera_no_perm_button"),
                style = MaterialTheme.typography.labelLarge
            )
        }
    }
}

@Composable
private fun CameraErrorRecoveryCard(
    errorMessage: String?,
    onRetry: () -> Unit,
    onImportGallery: () -> Unit,
    onClose: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.88f))
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(imageVector = Icons.Default.Warning, contentDescription = null, tint = ElectricScanBlue, modifier = Modifier.size(48.dp))
                Spacer(modifier = Modifier.height(14.dp))
                Text("Camera Unavailable", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White)
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = errorMessage ?: "Unable to initialize camera preview.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.LightGray,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(22.dp))
                Button(
                    onClick = onRetry,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.appTokens.primary,
                        contentColor = MaterialTheme.appTokens.onPrimary
                    ),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("scanner_retry_camera_button")
                ) {
                    Icon(imageVector = Icons.Default.Refresh, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Retry Camera")
                }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onImportGallery,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("scanner_import_gallery_on_error_button")
                ) {
                    Icon(imageVector = Icons.Default.PhotoLibrary, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Import from Gallery")
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Close Scanner",
                    color = Color.Gray,
                    modifier = Modifier.clickable { onClose() }.padding(8.dp),
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
    }
}
