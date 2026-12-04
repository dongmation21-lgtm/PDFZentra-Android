package com.example.ui

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Transform
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ImageConversionMode
import com.example.model.ImageConverterItem
import com.example.model.ImageConverterProgress
import com.example.model.ImageConverterSettings
import com.example.model.ImageConverterSummary
import com.example.model.ImageNamingMode
import com.example.model.ImageTargetFormat
import com.example.model.OversizedWebpPolicy
import com.example.model.TransparencyFillColor
import com.example.ui.theme.AccentEmerald
import com.example.ui.theme.appTokens
import com.example.util.AvifIsobmffMuxer
import com.example.util.FastThumbnail
import com.example.util.FileUtils
import com.example.util.ImageConverterEngine
import com.example.viewmodel.PdfToolViewModel
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

private val QUALITY_PRESETS = listOf(100, 90, 80, 70, 60)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImageConverterScreen(viewModel: PdfToolViewModel) {
    val items by viewModel.imageConverterItems.collectAsState()
    val settings by viewModel.imageConverterSettings.collectAsState()
    val progress by viewModel.imageConverterProgress.collectAsState()
    val summary by viewModel.imageConverterSummary.collectAsState()
    val infoBanner by viewModel.imageConverterInfoBanner.collectAsState()

    val context = LocalContext.current
    val tokens = MaterialTheme.appTokens

    var settingsExpanded by remember { mutableStateOf(true) }
    var showClearDialog by remember { mutableStateOf(false) }

    val deviceSupportsAvifEncode = remember { AvifIsobmffMuxer.hasAv1Encoder() }

    BackHandler {
        if (progress.isRunning) {
            viewModel.cancelImageConversion()
        } else {
            viewModel.navigateBack()
        }
    }

    val pickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.addImagesToConverter(uris)
        }
    }

    fun launchPicker() {
        pickerLauncher.launch(arrayOf("image/*", "image/avif", "image/webp", "image/png", "image/jpeg"))
    }

    val totalSizeBytes = remember(items) { items.sumOf { it.sizeBytes } }
    val totalSizeFormatted = remember(totalSizeBytes) { FileUtils.formatFileSize(totalSizeBytes) }

    Scaffold(
        containerColor = tokens.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Image Converter",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = tokens.textPrimary
                        )
                        Text(
                            text = when {
                                progress.isRunning -> "${progress.completedCount}/${progress.totalCount} processed • Packaging ZIP"
                                summary != null -> "Conversion finished • ${summary!!.succeededCount}/${summary!!.totalCount} converted"
                                items.isEmpty() -> "JPG, PNG, WebP, AVIF • Up to ${ImageConverterEngine.MAX_BATCH_IMAGES} images"
                                else -> "${items.size}/${ImageConverterEngine.MAX_BATCH_IMAGES} selected • $totalSizeFormatted"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (items.isNotEmpty()) tokens.secondary else tokens.textSecondary
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (progress.isRunning) viewModel.cancelImageConversion()
                            else viewModel.navigateBack()
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("image_converter_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = tokens.textPrimary
                        )
                    }
                },
                actions = {
                    if (items.isNotEmpty() && !progress.isRunning && summary == null) {
                        IconButton(
                            onClick = { showClearDialog = true },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("image_converter_clear_all_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteSweep,
                                contentDescription = "Clear all selected images",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = tokens.surface)
            )
        },
        bottomBar = {
            if (!progress.isRunning && summary == null) {
                Surface(
                    color = tokens.surface,
                    tonalElevation = 8.dp,
                    border = BorderStroke(1.dp, tokens.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Button(
                            onClick = { viewModel.startImageConversion() },
                            enabled = items.isNotEmpty(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("image_converter_start_button"),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AccentEmerald,
                                contentColor = Color.White,
                                disabledContainerColor = tokens.surfaceVariant,
                                disabledContentColor = tokens.textMuted
                            )
                        ) {
                            Icon(Icons.Default.Transform, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            val targetHint = if (settings.mode == ImageConversionMode.BULK) {
                                "to ${settings.bulkTargetFormat.label} ZIP"
                            } else {
                                "Individual Formats to ZIP"
                            }
                            Text(
                                text = if (items.isEmpty()) {
                                    "Select Images to Convert"
                                } else {
                                    "Convert ${items.size} Image(s) $targetHint"
                                },
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        when {
            progress.isRunning -> {
                ImageConverterProgressView(
                    progress = progress,
                    onCancel = { viewModel.cancelImageConversion() },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                )
            }
            summary != null -> {
                ImageConverterCompletionView(
                    summary = summary!!,
                    infoBanner = infoBanner,
                    onSaveToDownloads = { viewModel.saveConvertedZipToDownloads() },
                    onShareZip = { shareZipFile(context, summary!!.zipFile) },
                    onOpenZip = { openZipFile(context, summary!!.zipFile) },
                    onStartAnother = { viewModel.startNewImageConversion(clearSelection = true) },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                )
            }
            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .testTag("image_converter_list"),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (infoBanner != null) {
                        item {
                            Surface(
                                color = tokens.primary.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, tokens.primary.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.Info, contentDescription = null, tint = tokens.primary, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = infoBanner!!,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = tokens.textPrimary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = { viewModel.dismissImageConverterBanner() },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(Icons.Default.Close, contentDescription = "Dismiss info", tint = tokens.textSecondary, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }

                    // Select Images Action Button
                    item {
                        Button(
                            onClick = { launchPicker() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("image_converter_pick_button"),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = tokens.primary,
                                contentColor = tokens.onPrimary
                            )
                        ) {
                            Icon(Icons.Default.AddPhotoAlternate, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (items.isEmpty()) "Select Images (JPG, PNG, WebP, AVIF)" else "Add More Images (${items.size}/${ImageConverterEngine.MAX_BATCH_IMAGES})",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    // Settings Section (emitted as LazyList items for smooth scrolling & accessibility on compact viewports)
                    converterSettingsItems(
                        settings = settings,
                        settingsExpanded = settingsExpanded,
                        deviceSupportsAvifEncode = deviceSupportsAvifEncode,
                        itemCount = items.size,
                        onToggleExpand = { settingsExpanded = !settingsExpanded },
                        onModeChange = { mode ->
                            viewModel.updateImageConverterSettings { it.copy(mode = mode) }
                        },
                        onBulkFormatChange = { fmt ->
                            viewModel.applyTargetFormatToAllConverterItems(fmt)
                        },
                        onQualityChange = { q ->
                            viewModel.updateImageConverterSettings { it.copy(qualityPercent = q) }
                        },
                        onLosslessToggle = { enabled ->
                            viewModel.updateImageConverterSettings { it.copy(losslessPreferred = enabled) }
                        },
                        onPreserveTransparencyToggle = { enabled ->
                            viewModel.updateImageConverterSettings { it.copy(preserveTransparency = enabled) }
                        },
                        onTransparencyFillChange = { fill ->
                            viewModel.updateImageConverterSettings { it.copy(transparencyFill = fill) }
                        },
                        onOversizedWebpChange = { policy ->
                            viewModel.updateImageConverterSettings { it.copy(oversizedWebpPolicy = policy) }
                        },
                        onNamingModeChange = { mode ->
                            viewModel.updateImageConverterSettings { it.copy(namingMode = mode) }
                        },
                        onBaseNameChange = { base ->
                            viewModel.updateImageConverterSettings { it.copy(customBaseName = base) }
                        },
                        onZipNameChange = { zipName ->
                            viewModel.updateImageConverterSettings { it.copy(zipFileName = zipName) }
                        }
                    )

                    if (items.isEmpty()) {
                        item {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
                                border = BorderStroke(1.dp, tokens.border),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(28.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(64.dp)
                                            .background(AccentEmerald.copy(alpha = 0.14f), CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Transform,
                                            contentDescription = null,
                                            tint = AccentEmerald,
                                            modifier = Modifier.size(32.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(14.dp))
                                    Text(
                                        text = "High-Capacity Batch Image Converter",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = tokens.textPrimary,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "Convert up to 1,000 mixed JPG, PNG, WebP & AVIF images at full resolution—including tall manga strips and transparent PNGs—into one verified ZIP archive.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = tokens.textSecondary,
                                        textAlign = TextAlign.Center,
                                        lineHeight = 18.sp
                                    )
                                }
                            }
                        }
                    } else {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Selected Queue (${items.size})",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = tokens.textPrimary
                                )
                                Text(
                                    text = if (settings.mode == ImageConversionMode.BULK) {
                                        "All → ${settings.bulkTargetFormat.label}"
                                    } else {
                                        "Per-Image Format"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = tokens.secondary
                                )
                            }
                        }

                        itemsIndexed(items, key = { _, item -> item.id }) { index, item ->
                            SelectedConverterImageCard(
                                index = index,
                                item = item,
                                isIndividualMode = settings.mode == ImageConversionMode.INDIVIDUAL,
                                onTargetFormatSelect = { fmt ->
                                    viewModel.setConverterItemTargetFormat(item.id, fmt)
                                },
                                onRemove = { viewModel.removeConverterImage(item.id) }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Clear Selected Images?", fontWeight = FontWeight.Bold) },
            text = { Text("Remove all ${items.size} selected image(s) from the converter queue?") },
            confirmButton = {
                Button(
                    onClick = {
                        showClearDialog = false
                        viewModel.clearConverterImages()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_clear_converter_button")
                ) {
                    Text("Clear All")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

private fun LazyListScope.converterSettingsItems(
    settings: ImageConverterSettings,
    settingsExpanded: Boolean,
    deviceSupportsAvifEncode: Boolean,
    itemCount: Int,
    onToggleExpand: () -> Unit,
    onModeChange: (ImageConversionMode) -> Unit,
    onBulkFormatChange: (ImageTargetFormat) -> Unit,
    onQualityChange: (Int) -> Unit,
    onLosslessToggle: (Boolean) -> Unit,
    onPreserveTransparencyToggle: (Boolean) -> Unit,
    onTransparencyFillChange: (TransparencyFillColor) -> Unit,
    onOversizedWebpChange: (OversizedWebpPolicy) -> Unit,
    onNamingModeChange: (ImageNamingMode) -> Unit,
    onBaseNameChange: (String) -> Unit,
    onZipNameChange: (String) -> Unit
) {
    item(key = "settings_header_card") {
        val tokens = MaterialTheme.appTokens
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
            border = BorderStroke(1.dp, tokens.border),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Tune, contentDescription = null, tint = tokens.secondary, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "Conversion Settings",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = tokens.textPrimary
                            )
                            Text(
                                text = "${settings.mode.label} • ${settings.qualityPercent}% Quality",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.textSecondary
                            )
                        }
                    }
                    IconButton(
                        onClick = onToggleExpand,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("converter_toggle_settings_button")
                    ) {
                        Icon(
                            imageVector = if (settingsExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            contentDescription = if (settingsExpanded) "Collapse settings" else "Expand settings",
                            tint = tokens.textSecondary
                        )
                    }
                }

                if (settingsExpanded) {
                    HorizontalDivider(color = tokens.border)

                    // Mode Switch (Bulk vs Individual)
                    Text(
                        text = "Conversion Mode",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = tokens.textPrimary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ImageConversionMode.values().forEach { mode ->
                            val selected = settings.mode == mode
                            FilterChip(
                                selected = selected,
                                onClick = { onModeChange(mode) },
                                label = {
                                    Text(
                                        text = mode.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 1
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = tokens.primary,
                                    selectedLabelColor = tokens.onPrimary
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("converter_mode_${mode.name.lowercase()}")
                            )
                        }
                    }

                    // Target Format (Bulk or Quick-Fill)
                    Text(
                        text = if (settings.mode == ImageConversionMode.BULK) {
                            "Target Output Format"
                        } else {
                            "Quick-Fill All Items (Edit Individually Below)"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = tokens.textPrimary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ImageTargetFormat.values().forEach { fmt ->
                            val selected = settings.bulkTargetFormat == fmt
                            FilterChip(
                                selected = selected && settings.mode == ImageConversionMode.BULK,
                                onClick = { onBulkFormatChange(fmt) },
                                label = {
                                    Text(
                                        text = fmt.label,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = AccentEmerald,
                                    selectedLabelColor = Color.White
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("converter_bulk_format_${fmt.name.lowercase()}")
                            )
                        }
                    }

                    if (!deviceSupportsAvifEncode) {
                        Surface(
                            color = Color(0xFFF59E0B).copy(alpha = 0.14f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.4f))
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Warning, contentDescription = null, tint = Color(0xFFF59E0B), modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "AVIF decoding is always supported, but this Android device lacks an on-device AV1 encoder (video/av01). Targeting AVIF will fail cleanly per item.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.textPrimary
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (settingsExpanded) {
        item(key = "settings_quality_card") {
            val tokens = MaterialTheme.appTokens
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
                border = BorderStroke(1.dp, tokens.border),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Output Quality: ${settings.qualityPercent}%",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = tokens.textPrimary
                        )
                        Text(
                            text = when {
                                settings.mode == ImageConversionMode.BULK && settings.bulkTargetFormat == ImageTargetFormat.PNG -> "PNG Lossless"
                                settings.losslessPreferred && settings.mode == ImageConversionMode.BULK && settings.bulkTargetFormat == ImageTargetFormat.WEBP -> "WebP Lossless"
                                settings.qualityPercent == 100 -> "Max Quality"
                                else -> "Custom / Preset"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.secondary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        QUALITY_PRESETS.forEach { preset ->
                            val selected = settings.qualityPercent == preset
                            FilterChip(
                                selected = selected,
                                onClick = { onQualityChange(preset) },
                                label = {
                                    Text(
                                        text = "$preset%",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = tokens.primary,
                                    selectedLabelColor = tokens.onPrimary
                                ),
                                modifier = Modifier
                                    .defaultMinSize(minWidth = 56.dp, minHeight = 48.dp)
                                    .testTag("converter_quality_preset_$preset")
                            )
                        }
                    }
                    Slider(
                        value = settings.qualityPercent.toFloat(),
                        onValueChange = { onQualityChange(it.roundToInt().coerceIn(1, 100)) },
                        valueRange = 1f..100f,
                        colors = SliderDefaults.colors(
                            thumbColor = tokens.primary,
                            activeTrackColor = tokens.primary
                        ),
                        modifier = Modifier.testTag("converter_quality_slider")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Prefer Lossless Encoding (WebP / AVIF)",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = tokens.textPrimary
                            )
                            Text(
                                text = "PNG is always lossless. WebP uses lossless mode on Android 11+; AVIF uses maximum encoder fidelity.",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.textSecondary
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = settings.losslessPreferred,
                            onCheckedChange = onLosslessToggle,
                            modifier = Modifier.testTag("converter_lossless_switch")
                        )
                    }
                }
            }
        }

        item(key = "settings_alpha_webp_card") {
            val tokens = MaterialTheme.appTokens
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
                border = BorderStroke(1.dp, tokens.border),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Preserve Alpha Transparency",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = tokens.textPrimary
                            )
                            Text(
                                text = "Kept for PNG, WebP & AVIF. Opaque JPG flattens transparent pixels onto your chosen matte.",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.textSecondary
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = settings.preserveTransparency,
                            onCheckedChange = onPreserveTransparencyToggle,
                            modifier = Modifier.testTag("converter_alpha_switch")
                        )
                    }

                    Text(
                        text = "JPG Transparency Matte Color",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = tokens.textPrimary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TransparencyFillColor.values().forEach { fill ->
                            FilterChip(
                                selected = settings.transparencyFill == fill,
                                onClick = { onTransparencyFillChange(fill) },
                                label = { Text(fill.label, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("converter_matte_${fill.name.lowercase()}")
                            )
                        }
                    }

                    Text(
                        text = "Ultra-Tall WebP (>16,383 px) Policy",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = tokens.textPrimary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OversizedWebpPolicy.values().forEach { policy ->
                            FilterChip(
                                selected = settings.oversizedWebpPolicy == policy,
                                onClick = { onOversizedWebpChange(policy) },
                                label = {
                                    Text(
                                        text = policy.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("converter_tall_webp_${policy.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        }

        item(key = "settings_naming_card") {
            val tokens = MaterialTheme.appTokens
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
                border = BorderStroke(1.dp, tokens.border),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Output Filenames Inside ZIP",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = tokens.textPrimary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ImageNamingMode.values().forEach { mode ->
                            FilterChip(
                                selected = settings.namingMode == mode,
                                onClick = { onNamingModeChange(mode) },
                                label = {
                                    Text(
                                        text = mode.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("converter_naming_${mode.name.lowercase()}")
                            )
                        }
                    }

                    if (settings.namingMode == ImageNamingMode.CUSTOM_NUMBERED) {
                        OutlinedTextField(
                            value = settings.customBaseName,
                            onValueChange = onBaseNameChange,
                            label = { Text("Custom Base Name") },
                            supportingText = {
                                val previewBase = settings.customBaseName.trim().ifBlank { "My_Images" }
                                val previewExt = settings.bulkTargetFormat.extension
                                val countNote = if (itemCount > 1) " … ${previewBase}_${String.format(Locale.US, "%03d", itemCount)}.$previewExt" else ""
                                Text("Preview: ${previewBase}_001.$previewExt$countNote")
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = tokens.secondary,
                                unfocusedBorderColor = tokens.border
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("converter_base_name_input")
                        )
                    }

                    OutlinedTextField(
                        value = settings.zipFileName,
                        onValueChange = onZipNameChange,
                        label = { Text("Output ZIP Archive Filename") },
                        supportingText = { Text("Saved to Recent Generations and exportable to Downloads") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = tokens.secondary,
                            unfocusedBorderColor = tokens.border
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("converter_zip_name_input")
                    )
                }
            }
        }
    }
}

@Composable
private fun SelectedConverterImageCard(
    index: Int,
    item: ImageConverterItem,
    isIndividualMode: Boolean,
    onTargetFormatSelect: (ImageTargetFormat) -> Unit,
    onRemove: () -> Unit
) {
    val tokens = MaterialTheme.appTokens
    val dimsText = if (item.width > 0 && item.height > 0) "${item.width}×${item.height} • " else ""

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("converter_item_$index"),
        colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
        border = BorderStroke(1.dp, tokens.border),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FastThumbnail(
                    uri = item.uri,
                    contentDescription = item.name,
                    size = 54.dp
                )

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = tokens.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            color = tokens.secondary.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = item.detectedFormat.label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = tokens.secondary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Text(
                            text = "$dimsText${FileUtils.formatFileSize(item.sizeBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                IconButton(
                    onClick = onRemove,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("converter_remove_item_$index")
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Remove ${item.name}",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }

            if (isIndividualMode) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Convert to:",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.textSecondary,
                        fontWeight = FontWeight.SemiBold
                    )
                    ImageTargetFormat.values().forEach { fmt ->
                        FilterChip(
                            selected = item.targetFormat == fmt,
                            onClick = { onTargetFormatSelect(fmt) },
                            label = {
                                Text(
                                    text = fmt.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AccentEmerald,
                                selectedLabelColor = Color.White
                            ),
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("converter_item_${index}_fmt_${fmt.name.lowercase()}")
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ImageConverterProgressView(
    progress: ImageConverterProgress,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = MaterialTheme.appTokens
    val pct = (progress.progressFraction * 100f).roundToInt().coerceIn(0, 100)

    Column(
        modifier = modifier
            .padding(20.dp)
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
            border = BorderStroke(1.dp, tokens.border)
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (progress.isPackagingZip) "Packaging & Verifying ZIP" else "Converting Images",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = tokens.textPrimary
                    )
                    Text(
                        text = "$pct%",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = AccentEmerald
                    )
                }

                LinearProgressIndicator(
                    progress = { progress.progressFraction },
                    color = AccentEmerald,
                    trackColor = tokens.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                )

                Text(
                    text = "${progress.currentStage}: ${progress.currentFileName}",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("converter_progress_detail")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ProgressStatBox("Completed", "${progress.completedCount}/${progress.totalCount}", tokens.primary, Modifier.weight(1f))
                    ProgressStatBox("Remaining", "${progress.remainingCount}", tokens.secondary, Modifier.weight(1f))
                    ProgressStatBox("Succeeded", "${progress.succeededCount}", AccentEmerald, Modifier.weight(1f))
                    ProgressStatBox("Failed", "${progress.failedCount}", MaterialTheme.colorScheme.error, Modifier.weight(1f))
                }

                OutlinedButton(
                    onClick = onCancel,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("converter_cancel_button")
                ) {
                    Icon(Icons.Default.Close, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Cancel Conversion", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun ProgressStatBox(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    val tokens = MaterialTheme.appTokens
    Surface(
        modifier = modifier,
        color = accent.copy(alpha = 0.12f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.3f))
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.ExtraBold,
                color = accent,
                maxLines = 1
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = tokens.textSecondary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ImageConverterCompletionView(
    summary: ImageConverterSummary,
    infoBanner: String?,
    onSaveToDownloads: () -> Unit,
    onShareZip: () -> Unit,
    onOpenZip: () -> Unit,
    onStartAnother: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = MaterialTheme.appTokens
    val allSucceeded = summary.failedCount == 0

    LazyColumn(
        modifier = modifier
            .navigationBarsPadding()
            .testTag("converter_completion_view"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (infoBanner != null) {
            item {
                Surface(
                    color = AccentEmerald.copy(alpha = 0.15f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, AccentEmerald.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = AccentEmerald, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(text = infoBanner, style = MaterialTheme.typography.bodySmall, color = tokens.textPrimary)
                    }
                }
            }
        }

        // Main Summary Hero Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
                border = BorderStroke(1.dp, tokens.border)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .background(
                                color = (if (allSucceeded) AccentEmerald else Color(0xFFF59E0B)).copy(alpha = 0.16f),
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (allSucceeded) Icons.Default.CheckCircle else Icons.Default.Warning,
                            contentDescription = null,
                            tint = if (allSucceeded) AccentEmerald else Color(0xFFF59E0B),
                            modifier = Modifier.size(36.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = if (allSucceeded) "Conversion & ZIP Complete" else "Completed with ${summary.failedCount} Issue(s)",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = tokens.textPrimary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Converted ${summary.succeededCount} of ${summary.totalCount} image(s) in ${String.format(Locale.US, "%.1f", summary.elapsedMs / 1000.0)}s",
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.textSecondary
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    // ZIP Archive Info Card
                    Surface(
                        color = tokens.surfaceVariant,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, tokens.border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.FolderZip, contentDescription = null, tint = Color(0xFFF59E0B), modifier = Modifier.size(32.dp))
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = summary.zipFile.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = tokens.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${FileUtils.formatFileSize(summary.zipSizeBytes)} • ${summary.succeededCount} image(s) verified • Also in Recent Files",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.textSecondary
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ProgressStatBox("Succeeded", "${summary.succeededCount}", AccentEmerald, Modifier.weight(1f))
                        ProgressStatBox("Failed", "${summary.failedCount}", MaterialTheme.colorScheme.error, Modifier.weight(1f))
                        if (summary.fallbackCount > 0) {
                            ProgressStatBox("JPG Fallback", "${summary.fallbackCount}", Color(0xFFF59E0B), Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        // Action Buttons
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onSaveToDownloads,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("converter_save_downloads_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = AccentEmerald, contentColor = Color.White)
                ) {
                    Icon(Icons.Default.Download, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (summary.savedToDownloadsUri != null) "Saved to Downloads/PDFTool (Save Again)" else "Save ZIP to Downloads",
                        fontWeight = FontWeight.Bold
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onShareZip,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("converter_share_zip_button")
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Share ZIP", fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        onClick = onOpenZip,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("converter_open_zip_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Open ZIP", fontWeight = FontWeight.Bold)
                    }
                }

                Button(
                    onClick = onStartAnother,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = tokens.primary, contentColor = tokens.onPrimary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("converter_start_another_button")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Start Another Conversion", fontWeight = FontWeight.Bold)
                }
            }
        }

        // Fallback notes
        if (summary.fallbackNotes.isNotEmpty()) {
            item {
                Text(
                    text = "Ultra-Tall Format Fallbacks (${summary.fallbackNotes.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFF59E0B)
                )
            }
            itemsIndexed(summary.fallbackNotes) { _, note ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
                    border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.4f)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "${note.sourceFileName} → ${note.outputEntryName}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            color = tokens.textPrimary
                        )
                        Text(
                            text = note.reason,
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.textSecondary
                        )
                    }
                }
            }
        }

        // Failed items breakdown
        if (summary.failedItems.isNotEmpty()) {
            item {
                Text(
                    text = "Failed Images (${summary.failedItems.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.error
                )
            }
            itemsIndexed(summary.failedItems) { _, failure ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = failure.fileName,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = tokens.textPrimary
                            )
                            Text(
                                text = failure.reason,
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.textSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun shareZipFile(context: Context, file: File) {
    try {
        context.startActivity(FileUtils.getShareIntent(context, file, "application/zip"))
    } catch (_: Exception) {
        Toast.makeText(context, "No app available to share ZIP archive.", Toast.LENGTH_SHORT).show()
    }
}

private fun openZipFile(context: Context, file: File) {
    try {
        context.startActivity(FileUtils.getViewIntent(context, file, "application/zip"))
    } catch (_: Exception) {
        Toast.makeText(context, "No installed file/ZIP viewer found. Use Save to Downloads or Share ZIP.", Toast.LENGTH_LONG).show()
    }
}
