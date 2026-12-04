package com.example.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.BrandingWatermark
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.WatermarkConfig
import com.example.model.WatermarkFont
import com.example.model.WatermarkLayer
import com.example.model.WatermarkPageScope
import com.example.model.WatermarkPosition
import com.example.model.WatermarkType
import com.example.ui.theme.AccentEmerald
import com.example.ui.theme.AccentIndigo
import com.example.ui.theme.appTokens
import com.example.util.FileUtils
import com.example.util.WatermarkPdfUtils
import com.example.viewmodel.PdfToolViewModel
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WatermarkPdfScreen(viewModel: PdfToolViewModel) {
    val context = LocalContext.current

    val sourceUri by viewModel.watermarkSourceUri.collectAsState()
    val pdfName by viewModel.watermarkPdfName.collectAsState()
    val pdfSize by viewModel.watermarkPdfSizeBytes.collectAsState()
    val pageCount by viewModel.watermarkPageCount.collectAsState()
    val currentPageIndex by viewModel.watermarkCurrentPageIndex.collectAsState()
    val currentPageBitmap by viewModel.watermarkCurrentPageBitmap.collectAsState()
    val watermarkConfig by viewModel.watermarkConfig.collectAsState()
    val isEncrypted by viewModel.watermarkIsEncrypted.collectAsState()
    val customFilename by viewModel.watermarkCustomFilename.collectAsState()

    var showPasswordDialog by remember { mutableStateOf(false) }
    var passwordInput by remember { mutableStateOf("") }
    var showSaveFilenameDialog by remember { mutableStateOf(false) }

    val pdfPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let { viewModel.loadPdfForWatermark(it) }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        uri?.let { viewModel.setWatermarkImageUri(it) }
    }

    if (isEncrypted && !showPasswordDialog) {
        showPasswordDialog = true
    }

    BackHandler {
        viewModel.clearWatermarkDocument()
        viewModel.navigateBack()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Watermark PDF",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        if (sourceUri != null && pdfName.isNotBlank()) {
                            Text(
                                text = "$pdfName (${FileUtils.formatFileSize(pdfSize)})",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else {
                            Text(
                                text = "Add text or image watermarks to PDF documents",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            viewModel.clearWatermarkDocument()
                            viewModel.navigateBack()
                        },
                        modifier = Modifier.testTag("watermark_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (sourceUri != null) {
                        IconButton(
                            onClick = { pdfPickerLauncher.launch(arrayOf("application/pdf")) },
                            modifier = Modifier.testTag("watermark_change_pdf_button")
                        ) {
                            Icon(Icons.Default.UploadFile, contentDescription = "Change PDF")
                        }

                        IconButton(
                            onClick = { showSaveFilenameDialog = true },
                            modifier = Modifier.testTag("watermark_apply_action_button")
                        ) {
                            Icon(Icons.Default.Check, contentDescription = "Apply Watermark", tint = AccentEmerald)
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (sourceUri == null) {
                EmptyWatermarkState(
                    onSelectPdf = { pdfPickerLauncher.launch(arrayOf("application/pdf")) }
                )
            } else {
                ActiveWatermarkStudio(
                    viewModel = viewModel,
                    pageCount = pageCount,
                    currentPageIndex = currentPageIndex,
                    currentPageBitmap = currentPageBitmap,
                    config = watermarkConfig,
                    onUpdateConfig = { viewModel.updateWatermarkConfig(it) },
                    onPickImage = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onApplyClicked = { showSaveFilenameDialog = true }
                )
            }
        }
    }

    // Password Unlock Dialog
    if (showPasswordDialog) {
        AlertDialog(
            onDismissRequest = {
                showPasswordDialog = false
                viewModel.clearWatermarkDocument()
            },
            icon = { Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.appTokens.primary) },
            title = { Text("Password Protected PDF") },
            text = {
                Column {
                    Text(
                        text = "This document is encrypted. Please enter the password to open and watermark it.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = passwordInput,
                        onValueChange = { passwordInput = it },
                        label = { Text("Password") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("watermark_password_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val pw = passwordInput
                        showPasswordDialog = false
                        passwordInput = ""
                        sourceUri?.let { uri -> viewModel.loadPdfForWatermark(uri, pw) }
                    },
                    modifier = Modifier.testTag("watermark_password_submit_button")
                ) {
                    Text("Unlock & Open")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showPasswordDialog = false
                        passwordInput = ""
                        viewModel.clearWatermarkDocument()
                    }
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    // Save Filename Confirmation Dialog
    if (showSaveFilenameDialog) {
        var filenameState by remember { mutableStateOf(customFilename) }
        AlertDialog(
            onDismissRequest = { showSaveFilenameDialog = false },
            title = { Text("Save Watermarked PDF") },
            text = {
                Column {
                    Text(
                        text = "A new watermarked PDF will be created. The original document remains completely untouched.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = filenameState,
                        onValueChange = { filenameState = it },
                        label = { Text("Output Filename") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("watermark_output_filename_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSaveFilenameDialog = false
                        viewModel.applyWatermark(filenameState)
                    },
                    modifier = Modifier.testTag("watermark_confirm_save_button")
                ) {
                    Text("Save Watermarked PDF")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveFilenameDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

// ==========================================
// Subcomponent: Empty State
// ==========================================
@Composable
private fun EmptyWatermarkState(onSelectPdf: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(96.dp)
                .background(
                    color = MaterialTheme.appTokens.primary.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(24.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.BrandingWatermark,
                contentDescription = null,
                tint = MaterialTheme.appTokens.primary,
                modifier = Modifier.size(52.dp)
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = "Watermark PDF",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = "Add custom text notices or high-resolution image stamps to your PDF documents with professional transparency and layering.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 16.dp)
        )

        Spacer(modifier = Modifier.height(24.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                WatermarkFeatureRow(
                    icon = Icons.Default.TextFields,
                    title = "Text Watermarks & Presets",
                    desc = "CONFIDENTIAL, DRAFT, COPY, or custom text with fonts, rotation, and opacity."
                )
                Spacer(modifier = Modifier.height(12.dp))
                WatermarkFeatureRow(
                    icon = Icons.Default.AddPhotoAlternate,
                    title = "Transparent Image & Logo Stamps",
                    desc = "Import PNG or JPEG stamps with custom sizing and placement."
                )
                Spacer(modifier = Modifier.height(12.dp))
                WatermarkFeatureRow(
                    icon = Icons.Default.Layers,
                    title = "Behind or In Front Placement",
                    desc = "Choose whether watermarks appear under document text or overlay on top."
                )
                Spacer(modifier = Modifier.height(12.dp))
                WatermarkFeatureRow(
                    icon = Icons.Default.Visibility,
                    title = "Selective Pages & Live Preview",
                    desc = "Apply to all pages, odd/even only, or a custom range with instant preview."
                )
            }
        }

        Spacer(modifier = Modifier.height(32.dp))

        Button(
            onClick = onSelectPdf,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("watermark_select_pdf_button"),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.appTokens.primary,
                contentColor = MaterialTheme.appTokens.onPrimary
            ),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(Icons.Default.UploadFile, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Select PDF to Watermark", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun WatermarkFeatureRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    desc: String
) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.appTokens.primary,
            modifier = Modifier
                .size(24.dp)
                .padding(top = 2.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column {
            Text(text = title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(text = desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ==========================================
// Subcomponent: Active Studio
// ==========================================
@Composable
private fun ActiveWatermarkStudio(
    viewModel: PdfToolViewModel,
    pageCount: Int,
    currentPageIndex: Int,
    currentPageBitmap: Bitmap?,
    config: WatermarkConfig,
    onUpdateConfig: (WatermarkConfig) -> Unit,
    onPickImage: () -> Unit,
    onApplyClicked: () -> Unit
) {
    val targetPages = remember(config.pageScope, config.customPageRange, pageCount) {
        WatermarkPdfUtils.getTargetPages(config.pageScope, config.customPageRange, pageCount)
    }
    val isCurrentPageTargeted = currentPageIndex in targetPages

    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Live Preview Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    // Page Navigation Header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { viewModel.setWatermarkCurrentPage(currentPageIndex - 1) },
                            enabled = currentPageIndex > 0,
                            modifier = Modifier.testTag("watermark_prev_page_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous Page")
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Page ${currentPageIndex + 1} of $pageCount",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .background(
                                        if (isCurrentPageTargeted) AccentEmerald.copy(alpha = 0.2f) else Color.LightGray.copy(alpha = 0.4f),
                                        CircleShape
                                    )
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = if (isCurrentPageTargeted) "Watermarked" else "Skipped",
                                    color = if (isCurrentPageTargeted) AccentEmerald else Color.DarkGray,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        IconButton(
                            onClick = { viewModel.setWatermarkCurrentPage(currentPageIndex + 1) },
                            enabled = currentPageIndex < pageCount - 1,
                            modifier = Modifier.testTag("watermark_next_page_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next Page")
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Live Page Canvas with Watermark Overlay
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(280.dp)
                            .background(Color(0xFFE2E8F0), RoundedCornerShape(10.dp))
                            .clip(RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (currentPageBitmap != null) {
                            WatermarkLiveCanvas(
                                pageBitmap = currentPageBitmap,
                                config = config,
                                isTargeted = isCurrentPageTargeted
                            )
                        } else {
                            Text(
                                text = "Rendering preview...",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.Gray
                            )
                        }
                    }
                }
            }

            // Watermark Type Selector (Text vs Image)
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Watermark Type",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = config.type == WatermarkType.TEXT,
                            onClick = { onUpdateConfig(config.copy(type = WatermarkType.TEXT)) },
                            label = { Text("Text Watermark") },
                            leadingIcon = { Icon(Icons.Default.TextFields, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("watermark_type_text_chip")
                        )

                        FilterChip(
                            selected = config.type == WatermarkType.IMAGE,
                            onClick = { onUpdateConfig(config.copy(type = WatermarkType.IMAGE)) },
                            label = { Text("Image Watermark") },
                            leadingIcon = { Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("watermark_type_image_chip")
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    if (config.type == WatermarkType.TEXT) {
                        // Text Controls
                        TextWatermarkControls(
                            config = config,
                            onUpdateConfig = onUpdateConfig
                        )
                    } else {
                        // Image Controls
                        ImageWatermarkControls(
                            config = config,
                            onUpdateConfig = onUpdateConfig,
                            onPickImage = onPickImage
                        )
                    }
                }
            }

            // Layer & Position Controls
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Position & Layering",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    // Position options
                    Text(text = "Placement", style = MaterialTheme.typography.labelSmall)
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        WatermarkPosition.values().forEach { pos ->
                            FilterChip(
                                selected = config.position == pos,
                                onClick = { onUpdateConfig(config.copy(position = pos)) },
                                label = { Text(pos.label, fontSize = 12.sp) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Layer (Behind vs In Front)
                    Text(text = "Layer Order", style = MaterialTheme.typography.labelSmall)
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = config.layer == WatermarkLayer.IN_FRONT,
                            onClick = { onUpdateConfig(config.copy(layer = WatermarkLayer.IN_FRONT)) },
                            label = { Text("In Front (Overlay)") },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("watermark_layer_in_front_chip")
                        )
                        FilterChip(
                            selected = config.layer == WatermarkLayer.BEHIND,
                            onClick = { onUpdateConfig(config.copy(layer = WatermarkLayer.BEHIND)) },
                            label = { Text("Behind (Underlay)") },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("watermark_layer_behind_chip")
                        )
                    }
                }
            }

            // Page Selection Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Page Selection",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${targetPages.size} of $pageCount pages selected",
                            style = MaterialTheme.typography.labelSmall,
                            color = AccentIndigo,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        WatermarkPageScope.values().forEach { scope ->
                            FilterChip(
                                selected = config.pageScope == scope,
                                onClick = { onUpdateConfig(config.copy(pageScope = scope)) },
                                label = { Text(scope.label, fontSize = 12.sp) }
                            )
                        }
                    }

                    AnimatedVisibility(visible = config.pageScope == WatermarkPageScope.CUSTOM_RANGE) {
                        Column(modifier = Modifier.padding(top = 10.dp)) {
                            OutlinedTextField(
                                value = config.customPageRange,
                                onValueChange = { onUpdateConfig(config.copy(customPageRange = it)) },
                                label = { Text("Page Range (e.g., 1-3, 5, 7)") },
                                placeholder = { Text("1-$pageCount") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("watermark_custom_range_input")
                            )
                            Text(
                                text = "Specify individual pages or dash-separated ranges (1 to $pageCount).",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp, start = 4.dp)
                            )
                        }
                    }
                }
            }
        }

        // Bottom Sticky Action Button
        Surface(
            modifier = Modifier.fillMaxWidth(),
            tonalElevation = 6.dp,
            color = MaterialTheme.colorScheme.surface
        ) {
            Box(modifier = Modifier.padding(16.dp)) {
                Button(
                    onClick = onApplyClicked,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("watermark_apply_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.appTokens.primary,
                        contentColor = MaterialTheme.appTokens.onPrimary
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Save, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Apply Watermark (${targetPages.size} Page${if (targetPages.size > 1) "s" else ""})",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

// ==========================================
// Subcomponent: Live Canvas Preview
// ==========================================
@Composable
private fun WatermarkLiveCanvas(
    pageBitmap: Bitmap,
    config: WatermarkConfig,
    isTargeted: Boolean
) {
    val aspectRatio = pageBitmap.width.toFloat() / pageBitmap.height.toFloat()

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        val containerWidth = maxWidth.value
        val containerHeight = maxHeight.value

        val (viewWidth, viewHeight) = if (containerWidth / containerHeight > aspectRatio) {
            (containerHeight * aspectRatio) to containerHeight
        } else {
            containerWidth to (containerWidth / aspectRatio)
        }

        Box(
            modifier = Modifier
                .size(viewWidth.dp, viewHeight.dp)
                .shadow(4.dp, RoundedCornerShape(4.dp))
                .background(Color.White)
        ) {
            Image(
                bitmap = pageBitmap.asImageBitmap(),
                contentDescription = "PDF Page Preview",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.FillBounds
            )

            if (isTargeted) {
                if (config.type == WatermarkType.TEXT) {
                    LiveTextWatermarkOverlay(
                        config = config,
                        viewWidth = viewWidth,
                        viewHeight = viewHeight
                    )
                } else if (config.type == WatermarkType.IMAGE && (config.imageFile != null || config.imageUri != null)) {
                    LiveImageWatermarkOverlay(
                        config = config,
                        viewWidth = viewWidth,
                        viewHeight = viewHeight
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveTextWatermarkOverlay(
    config: WatermarkConfig,
    viewWidth: Float,
    viewHeight: Float
) {
    val textColor = Color(config.colorArgb).copy(alpha = config.opacity.coerceIn(0.05f, 1.0f))
    val text = config.text.ifBlank { "WATERMARK" }
    val displayFontSize = (config.fontSizePt * 0.38f).coerceIn(10f, 48f).sp

    Box(modifier = Modifier.fillMaxSize()) {
        if (config.position == WatermarkPosition.TILE) {
            // Tiled repeated pattern in preview
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceAround,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                repeat(3) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceAround
                    ) {
                        repeat(2) {
                            Text(
                                text = text,
                                fontSize = (displayFontSize.value * 0.75f).sp,
                                fontWeight = FontWeight.Bold,
                                color = textColor,
                                modifier = Modifier.rotate(config.rotationDeg)
                            )
                        }
                    }
                }
            }
        } else {
            val alignment = when (config.position) {
                WatermarkPosition.TOP -> Alignment.TopCenter
                WatermarkPosition.BOTTOM -> Alignment.BottomCenter
                else -> Alignment.Center
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(if (config.position == WatermarkPosition.TOP) PaddingValues(top = 28.dp) else if (config.position == WatermarkPosition.BOTTOM) PaddingValues(bottom = 28.dp) else PaddingValues(0.dp)),
                contentAlignment = alignment
            ) {
                Text(
                    text = text,
                    fontSize = displayFontSize,
                    fontWeight = when (config.font) {
                        WatermarkFont.HELVETICA_BOLD, WatermarkFont.TIMES_BOLD, WatermarkFont.COURIER_BOLD -> FontWeight.Bold
                        else -> FontWeight.Normal
                    },
                    fontFamily = when (config.font) {
                        WatermarkFont.TIMES_ROMAN, WatermarkFont.TIMES_BOLD -> FontFamily.Serif
                        WatermarkFont.COURIER, WatermarkFont.COURIER_BOLD -> FontFamily.Monospace
                        else -> FontFamily.Default
                    },
                    color = textColor,
                    modifier = Modifier.rotate(config.rotationDeg)
                )
            }
        }
    }
}

@Composable
private fun LiveImageWatermarkOverlay(
    config: WatermarkConfig,
    viewWidth: Float,
    viewHeight: Float
) {
    val imageBitmap = remember(config.imageFile?.absolutePath, config.imageUri) {
        try {
            if (config.imageFile != null && config.imageFile.exists()) {
                BitmapFactory.decodeFile(config.imageFile.absolutePath)
            } else null
        } catch (e: Exception) {
            null
        }
    }

    if (imageBitmap != null) {
        val targetWidth = (viewWidth * config.imageScale).dp
        val alignment = when (config.position) {
            WatermarkPosition.TOP -> Alignment.TopCenter
            WatermarkPosition.BOTTOM -> Alignment.BottomCenter
            else -> Alignment.Center
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(if (config.position == WatermarkPosition.TOP) PaddingValues(top = 20.dp) else if (config.position == WatermarkPosition.BOTTOM) PaddingValues(bottom = 20.dp) else PaddingValues(0.dp)),
            contentAlignment = alignment
        ) {
            Image(
                bitmap = imageBitmap.asImageBitmap(),
                contentDescription = "Image Watermark Preview",
                modifier = Modifier
                    .width(targetWidth)
                    .rotate(config.rotationDeg),
                contentScale = ContentScale.Fit,
                alpha = config.opacity.coerceIn(0.05f, 1.0f)
            )
        }
    }
}

// ==========================================
// Subcomponent: Text Watermark Controls
// ==========================================
@Composable
private fun TextWatermarkControls(
    config: WatermarkConfig,
    onUpdateConfig: (WatermarkConfig) -> Unit
) {
    val presets = listOf("CONFIDENTIAL", "DRAFT", "COPY", "DO NOT COPY", "SAMPLE", "APPROVED")

    val colors = listOf(
        0xFFDC2626L to "Red",
        0xFF0F172AL to "Dark Ink",
        0xFF1E40AFL to "Navy",
        0xFF475569L to "Slate Gray",
        0xFF10B981L to "Emerald"
    )

    Column(modifier = Modifier.fillMaxWidth()) {
        // Preset quick chips
        Text(text = "Quick Presets", style = MaterialTheme.typography.labelSmall)
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            presets.forEach { preset ->
                FilterChip(
                    selected = config.text == preset,
                    onClick = { onUpdateConfig(config.copy(text = preset)) },
                    label = { Text(preset, fontSize = 11.sp) }
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Custom Text Field
        OutlinedTextField(
            value = config.text,
            onValueChange = { onUpdateConfig(config.copy(text = it)) },
            label = { Text("Watermark Text") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("watermark_text_input")
        )

        Spacer(modifier = Modifier.height(12.dp))

        // Font Family Selector
        Text(text = "Typography", style = MaterialTheme.typography.labelSmall)
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            WatermarkFont.values().forEach { font ->
                FilterChip(
                    selected = config.font == font,
                    onClick = { onUpdateConfig(config.copy(font = font)) },
                    label = { Text(font.label, fontSize = 12.sp) }
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Color Picker
        Text(text = "Color", style = MaterialTheme.typography.labelSmall)
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            colors.forEach { (colorVal, _) ->
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .background(Color(colorVal), CircleShape)
                        .border(
                            width = if (config.colorArgb == colorVal) 2.5.dp else 1.dp,
                            color = if (config.colorArgb == colorVal) MaterialTheme.appTokens.primary else Color.Transparent,
                            shape = CircleShape
                        )
                        .clickable { onUpdateConfig(config.copy(colorArgb = colorVal)) }
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Font Size Slider
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = "Font Size", style = MaterialTheme.typography.labelSmall)
            Text(text = "${config.fontSizePt.toInt()} pt", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
        }
        Slider(
            value = config.fontSizePt,
            onValueChange = { onUpdateConfig(config.copy(fontSizePt = it)) },
            valueRange = 20f..110f,
            modifier = Modifier.testTag("watermark_font_size_slider")
        )

        Spacer(modifier = Modifier.height(8.dp))

        // Opacity Slider
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = "Opacity", style = MaterialTheme.typography.labelSmall)
            Text(text = "${(config.opacity * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
        }
        Slider(
            value = config.opacity,
            onValueChange = { onUpdateConfig(config.copy(opacity = it)) },
            valueRange = 0.1f..1.0f,
            modifier = Modifier.testTag("watermark_opacity_slider")
        )

        Spacer(modifier = Modifier.height(8.dp))

        // Rotation Controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = "Angle", style = MaterialTheme.typography.labelSmall)
            Text(text = "${config.rotationDeg.toInt()}°", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
        }
        Slider(
            value = config.rotationDeg,
            onValueChange = { onUpdateConfig(config.copy(rotationDeg = it)) },
            valueRange = -90f..90f,
            modifier = Modifier.testTag("watermark_rotation_slider")
        )

        // Quick angle presets
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(45f to "Diagonal (45°)", 0f to "Horizontal (0°)", 90f to "Vertical (90°)", -45f to "Inverse (-45°)").forEach { (deg, label) ->
                FilterChip(
                    selected = config.rotationDeg.roundToInt() == deg.roundToInt(),
                    onClick = { onUpdateConfig(config.copy(rotationDeg = deg)) },
                    label = { Text(label, fontSize = 11.sp) }
                )
            }
        }
    }
}

// ==========================================
// Subcomponent: Image Watermark Controls
// ==========================================
@Composable
private fun ImageWatermarkControls(
    config: WatermarkConfig,
    onUpdateConfig: (WatermarkConfig) -> Unit,
    onPickImage: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(
            onClick = onPickImage,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("watermark_pick_image_button"),
            shape = RoundedCornerShape(10.dp)
        ) {
            Icon(Icons.Default.AddPhotoAlternate, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text(if (config.imageFile != null || config.imageUri != null) "Change Watermark Image" else "Select Watermark Image / Logo")
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Image Scale Slider
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = "Image Scale", style = MaterialTheme.typography.labelSmall)
            Text(text = "${(config.imageScale * 100).toInt()}% width", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
        }
        Slider(
            value = config.imageScale,
            onValueChange = { onUpdateConfig(config.copy(imageScale = it)) },
            valueRange = 0.15f..0.9f
        )

        Spacer(modifier = Modifier.height(8.dp))

        // Opacity Slider
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = "Opacity", style = MaterialTheme.typography.labelSmall)
            Text(text = "${(config.opacity * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
        }
        Slider(
            value = config.opacity,
            onValueChange = { onUpdateConfig(config.copy(opacity = it)) },
            valueRange = 0.1f..1.0f
        )

        Spacer(modifier = Modifier.height(8.dp))

        // Rotation Slider
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = "Rotation", style = MaterialTheme.typography.labelSmall)
            Text(text = "${config.rotationDeg.toInt()}°", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
        }
        Slider(
            value = config.rotationDeg,
            onValueChange = { onUpdateConfig(config.copy(rotationDeg = it)) },
            valueRange = -90f..90f
        )
    }
}
