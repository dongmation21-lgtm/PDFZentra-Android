package com.example.ui

import android.graphics.Bitmap
import android.graphics.Matrix
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ScanAdjustmentParams
import com.example.model.ScanEnhancementMode
import com.example.ui.theme.AccentEmerald
import com.example.ui.theme.appTokens
import com.example.util.DocumentImageProcessor
import com.example.util.ImageDecoderUtils
import com.example.viewmodel.PdfToolViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private data class EnhanceSnapshot(
    val mode: ScanEnhancementMode,
    val brightness: Float,
    val contrast: Float,
    val sharpness: Float,
    val extraRot: Int
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentEnhanceScreen(viewModel: PdfToolViewModel) {
    val context = LocalContext.current
    val currentItem by viewModel.currentPageForCrop.collectAsState()

    BackHandler {
        viewModel.cancelActiveScannerEdit()
    }

    if (currentItem == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = MaterialTheme.appTokens.primary)
        }
        return
    }

    val item = currentItem!!
    var masterPreviewBitmap by remember(item.id, item.warpedMasterFile?.lastModified()) {
        mutableStateOf<Bitmap?>(null)
    }

    LaunchedEffect(item.id, item.warpedMasterFile?.path, item.warpedMasterFile?.lastModified()) {
        masterPreviewBitmap = withContext(Dispatchers.IO) {
            val masterFile = item.warpedMasterFile
            if (masterFile != null && masterFile.exists() && masterFile.length() > 0L) {
                ImageDecoderUtils.decodeFullBitmap(context, Uri.fromFile(masterFile), maxDimension = 1000)
            } else {
                val raw = ImageDecoderUtils.decodeFullBitmap(context, Uri.fromFile(item.rawImageFile), maxDimension = 1200)
                if (raw != null) {
                    val warped = DocumentImageProcessor.warpPerspective(raw, item.corners, item.rotationDegrees, maxDimension = 1000)
                    raw.recycle()
                    warped
                } else null
            }
        }
    }

    var selectedMode by remember(item.id) { mutableStateOf(item.enhancementMode) }
    var brightness by remember(item.id) { mutableFloatStateOf(item.brightness) }
    var contrast by remember(item.id) { mutableFloatStateOf(item.contrast) }
    var sharpness by remember(item.id) { mutableFloatStateOf(item.sharpness) }
    var extraRotation by remember(item.id) { mutableIntStateOf(0) }
    var showBeforeOriginal by remember { mutableStateOf(false) }

    val undoHistory = remember(item.id) { mutableStateListOf<EnhanceSnapshot>() }
    fun recordUndo() {
        undoHistory.add(EnhanceSnapshot(selectedMode, brightness, contrast, sharpness, extraRotation))
        if (undoHistory.size > 20) undoHistory.removeAt(0)
    }

    var renderedPreviewBitmap by remember { mutableStateOf<Bitmap?>(null) }

    val orientedBeforeBitmap = remember(masterPreviewBitmap, extraRotation) {
        val base = masterPreviewBitmap ?: return@remember null
        val norm = ((extraRotation % 360) + 360) % 360
        if (norm == 0) base
        else DocumentImageProcessor.rotateBitmapClean(base, norm)
    }

    LaunchedEffect(orientedBeforeBitmap, selectedMode, brightness, contrast, sharpness) {
        val base = orientedBeforeBitmap ?: return@LaunchedEffect
        delay(55)
        renderedPreviewBitmap = withContext(Dispatchers.Default) {
            DocumentImageProcessor.applyEnhancement(
                source = base,
                mode = selectedMode,
                adjustments = ScanAdjustmentParams(
                    brightness = brightness,
                    contrast = contrast,
                    sharpness = sharpness
                )
            )
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Enhance Document",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = selectedMode.label + if (showBeforeOriginal) " (Before)" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = { viewModel.cancelActiveScannerEdit() },
                        modifier = Modifier.testTag("enhance_back_button")
                    ) {
                        Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    // Before / After Comparison Toggle
                    IconButton(
                        onClick = { showBeforeOriginal = !showBeforeOriginal },
                        modifier = Modifier.testTag("enhance_compare_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Compare,
                            contentDescription = "Before and After Preview",
                            tint = if (showBeforeOriginal) AccentEmerald else MaterialTheme.colorScheme.onSurface
                        )
                    }

                    // Rotate CW 90°
                    IconButton(
                        onClick = {
                            recordUndo()
                            extraRotation = (extraRotation + 90) % 360
                        },
                        modifier = Modifier.testTag("enhance_rotate_button")
                    ) {
                        Icon(imageVector = Icons.AutoMirrored.Filled.RotateRight, contentDescription = "Rotate 90 degrees")
                    }

                    // Back to Crop boundaries
                    IconButton(
                        onClick = { viewModel.openActiveCropScreen() },
                        modifier = Modifier.testTag("enhance_crop_button")
                    ) {
                        Icon(imageVector = Icons.Default.Crop, contentDescription = "Adjust Crop")
                    }

                    // Undo last edit
                    IconButton(
                        onClick = {
                            val prev = undoHistory.removeLastOrNull()
                            if (prev != null) {
                                selectedMode = prev.mode
                                brightness = prev.brightness
                                contrast = prev.contrast
                                sharpness = prev.sharpness
                                extraRotation = prev.extraRot
                            }
                        },
                        enabled = undoHistory.isNotEmpty(),
                        modifier = Modifier.testTag("enhance_undo_button")
                    ) {
                        Icon(imageVector = Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo")
                    }

                    // Reset to Original
                    IconButton(
                        onClick = {
                            recordUndo()
                            selectedMode = ScanEnhancementMode.ORIGINAL
                            brightness = 0f
                            contrast = 1.0f
                            sharpness = 0f
                            extraRotation = 0
                        },
                        modifier = Modifier.testTag("enhance_reset_button")
                    ) {
                        Icon(imageVector = Icons.Default.RestartAlt, contentDescription = "Reset to Original")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        },
        bottomBar = {
            Surface(
                tonalElevation = 8.dp,
                shadowElevation = 8.dp,
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    // 6 Document Filter Chips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ScanEnhancementMode.values().forEach { mode ->
                            val isSelected = selectedMode == mode
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    if (selectedMode != mode) {
                                        recordUndo()
                                        selectedMode = mode
                                    }
                                },
                                label = { Text(mode.label, fontWeight = FontWeight.SemiBold, fontSize = 12.sp) },
                                modifier = Modifier.testTag("enhance_filter_${mode.name.lowercase()}"),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.appTokens.primary,
                                    selectedLabelColor = MaterialTheme.appTokens.onPrimary
                                )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Manual Brightness / Contrast / Sharpness Fine Controls
                    EnhanceSliderRow(
                        label = "Brightness",
                        valueText = "${if (brightness >= 0) "+" else ""}${brightness.roundToInt()}",
                        value = brightness,
                        valueRange = -80f..80f,
                        testTag = "enhance_brightness_slider",
                        onValueChange = { brightness = it }
                    )
                    EnhanceSliderRow(
                        label = "Contrast",
                        valueText = "${(contrast * 100).roundToInt()}%",
                        value = contrast,
                        valueRange = 0.5f..2.0f,
                        testTag = "enhance_contrast_slider",
                        onValueChange = { contrast = it }
                    )
                    EnhanceSliderRow(
                        label = "Sharpness",
                        valueText = "${(sharpness * 100).roundToInt()}%",
                        value = sharpness,
                        valueRange = 0f..1.0f,
                        testTag = "enhance_sharpness_slider",
                        onValueChange = { sharpness = it }
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { viewModel.cancelActiveScannerEdit() },
                            modifier = Modifier
                                .weight(0.38f)
                                .height(48.dp)
                                .testTag("enhance_cancel_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Cancel", fontWeight = FontWeight.SemiBold)
                        }

                        Button(
                            onClick = {
                                viewModel.applyEnhancementEdits(
                                    mode = selectedMode,
                                    brightness = brightness,
                                    contrast = contrast,
                                    sharpness = sharpness,
                                    extraRotationDegrees = extraRotation
                                )
                            },
                            modifier = Modifier
                                .weight(0.62f)
                                .height(48.dp)
                                .testTag("enhance_apply_button"),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.appTokens.primary,
                                contentColor = MaterialTheme.appTokens.onPrimary
                            )
                        ) {
                            Icon(imageVector = Icons.Default.Check, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Apply & Save Page", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(Color(0xFF0F172A))
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            val shownBitmap = if (showBeforeOriginal) orientedBeforeBitmap else (renderedPreviewBitmap ?: orientedBeforeBitmap)
            if (shownBitmap != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(10.dp))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        bitmap = shownBitmap.asImageBitmap(),
                        contentDescription = if (showBeforeOriginal) "Original Unenhanced Document" else "Enhanced Document Preview",
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable { showBeforeOriginal = !showBeforeOriginal },
                        contentScale = ContentScale.Fit
                    )

                    Surface(
                        color = Color(0xBB000000),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 8.dp)
                    ) {
                        Text(
                            text = if (showBeforeOriginal) "Original (Tap to return to Enhanced)" else "${selectedMode.label} • Tap image to compare Before/After",
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                }
            } else {
                CircularProgressIndicator(color = Color(0xFF38BDF8))
            }
        }
    }
}

@Composable
private fun EnhanceSliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    testTag: String,
    onValueChange: (Float) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(34.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.width(74.dp)
        )
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            modifier = Modifier
                .weight(1f)
                .testTag(testTag),
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.appTokens.primary,
                activeTrackColor = MaterialTheme.appTokens.primary
            )
        )
        Text(
            text = valueText,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(44.dp)
        )
    }
}
