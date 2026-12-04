package com.example.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ImageItem
import com.example.model.ImageToPdfMode
import com.example.model.ImageToPdfPageSize
import com.example.model.SavedThumbnailInfo
import com.example.model.ThumbnailSelection
import com.example.ui.components.SavedThumbnailsDialog
import com.example.ui.theme.appTokens
import com.example.util.FastThumbnail
import com.example.util.FileUtils
import com.example.viewmodel.PdfToolViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImageToPdfScreen(viewModel: PdfToolViewModel) {
    val images by viewModel.imageToPdfList.collectAsState()
    val mode by viewModel.imageToPdfMode.collectAsState()
    val quality by viewModel.imageToPdfQuality.collectAsState()
    val progress by viewModel.progress.collectAsState()
    val pageSize by viewModel.imageToPdfPageSize.collectAsState()

    val customFileName by viewModel.customPdfFileName.collectAsState()
    val selectedThumbnail by viewModel.selectedThumbnailForConversion.collectAsState()
    val thumbA by viewModel.savedThumbnailA.collectAsState()
    val thumbB by viewModel.savedThumbnailB.collectAsState()

    var isSettingsExpanded by remember { mutableStateOf(true) }
    var showSavedThumbnailsDialog by remember { mutableStateOf(false) }
    var showOverwriteDialog by remember { mutableStateOf(false) }
    var pendingFileNameToOverwrite by remember { mutableStateOf("") }
    var showInfoDialog by remember { mutableStateOf(false) }
    var showClearConfirmationDialog by remember { mutableStateOf(false) }

    val tokens = MaterialTheme.appTokens

    BackHandler {
        viewModel.navigateBack()
    }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.addImagesToPdfList(uris)
        }
    }

    val totalSizeBytes = remember(images) { images.sumOf { it.sizeBytes } }
    val totalSizeFormatted = remember(totalSizeBytes) { FileUtils.formatFileSize(totalSizeBytes) }
    val cleanFileNamePreview = remember(customFileName) {
        FileUtils.sanitizeFileName(customFileName.trim().ifEmpty { "Images_To_PDF.pdf" })
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Image to PDF",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = tokens.textPrimary
                        )
                        if (images.isNotEmpty()) {
                            Text(
                                text = "${images.size} image(s) • $totalSizeFormatted",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.secondary
                            )
                        } else {
                            Text(
                                text = "Convert images into PDF document",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.textSecondary
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = { viewModel.navigateBack() },
                        modifier = Modifier.testTag("image_to_pdf_back")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = tokens.textPrimary
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showInfoDialog = true },
                        modifier = Modifier.testTag("image_to_pdf_info_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = "Information",
                            tint = tokens.textSecondary
                        )
                    }
                    IconButton(
                        onClick = { showSavedThumbnailsDialog = true },
                        modifier = Modifier.testTag("open_thumbnail_library_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.PhotoLibrary,
                            contentDescription = "Saved Thumbnails Library",
                            tint = tokens.secondary
                        )
                    }
                    if (images.isNotEmpty()) {
                        IconButton(
                            onClick = { showClearConfirmationDialog = true },
                            modifier = Modifier.testTag("clear_images_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Clear All",
                                tint = Color(0xFFEF4444)
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = tokens.surface,
                    titleContentColor = tokens.textPrimary
                )
            )
        },
        bottomBar = {
            // Prominent Convert to PDF Button
            Surface(
                color = tokens.surface,
                tonalElevation = 8.dp,
                border = BorderStroke(1.dp, tokens.border.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Button(
                        onClick = {
                            val clean = FileUtils.sanitizeFileName(customFileName.trim().ifEmpty { "Images_To_PDF.pdf" })
                            if (viewModel.doesPdfFileNameExist(clean)) {
                                pendingFileNameToOverwrite = clean
                                showOverwriteDialog = true
                            } else {
                                viewModel.convertImagesToPdf()
                            }
                        },
                        enabled = images.isNotEmpty() && !progress.isRunning,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("convert_images_to_pdf_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tokens.primary,
                            contentColor = tokens.onPrimary,
                            disabledContainerColor = tokens.surfaceVariant.copy(alpha = 0.5f),
                            disabledContentColor = tokens.textMuted
                        )
                    ) {
                        if (progress.isRunning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                color = tokens.onPrimary,
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "Converting ${progress.current}/${progress.total}...",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = tokens.onPrimary
                            )
                        } else {
                            Icon(Icons.Default.PictureAsPdf, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (images.isEmpty()) "Select Images to Convert" else "Convert ${images.size} Image(s) to PDF",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        },
        containerColor = tokens.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 14.dp, vertical = 8.dp)
        ) {
            // =========================================================================
            // 1. COMPACT PDF CONVERSION SETTINGS PANEL (COLLAPSIBLE, KEEPS ABOVE TABLE)
            // =========================================================================
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pdf_settings_panel_card"),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
                border = BorderStroke(1.dp, tokens.border)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Header Bar with Toggle
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { isSettingsExpanded = !isSettingsExpanded }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Tune,
                                contentDescription = null,
                                tint = tokens.secondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "PDF Settings",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = tokens.textPrimary
                            )
                        }

                        // Toggle Button: PDF Settings ▼ / ▲
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = tokens.surfaceVariant,
                            border = BorderStroke(1.dp, tokens.border.copy(alpha = 0.6f)),
                            modifier = Modifier.testTag("toggle_pdf_settings_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (isSettingsExpanded) "PDF Settings ▲" else "PDF Settings ▼",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = tokens.secondary
                                )
                            }
                        }
                    }

                    // Collapsed Summary (visible when collapsed)
                    if (!isSettingsExpanded) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            CompactSettingBadge(
                                label = if (mode == ImageToPdfMode.ORIGINAL_NO_COMPRESSION) "Original (Lossless)" else "JPEG $quality%"
                            )
                            CompactSettingBadge(
                                label = pageSize.label
                            )
                            CompactSettingBadge(
                                label = when (selectedThumbnail) {
                                    ThumbnailSelection.NONE -> "Cover: None"
                                    ThumbnailSelection.SLOT_A -> "Cover: Thumb A"
                                    ThumbnailSelection.SLOT_B -> "Cover: Thumb B"
                                }
                            )
                            CompactSettingBadge(
                                label = cleanFileNamePreview
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                    }

                    // Expanded Settings Content
                    AnimatedVisibility(
                        visible = isSettingsExpanded,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 280.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            HorizontalDivider(color = tokens.border.copy(alpha = 0.5f), thickness = 0.8.dp)
                            Spacer(modifier = Modifier.height(10.dp))

                            // A. PDF Output Filename
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Output Filename",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = tokens.textPrimary
                                )
                                if (customFileName != "Images_To_PDF.pdf") {
                                    TextButton(
                                        onClick = { viewModel.resetCustomPdfFileName() },
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                        modifier = Modifier
                                            .height(28.dp)
                                            .testTag("reset_filename_button")
                                    ) {
                                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(13.dp), tint = tokens.secondary)
                                        Spacer(modifier = Modifier.width(3.dp))
                                        Text("Reset", style = MaterialTheme.typography.labelSmall, color = tokens.secondary)
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(4.dp))

                            OutlinedTextField(
                                value = customFileName,
                                onValueChange = { newText ->
                                    val filtered = newText.filter { c -> c !in "\\/:*?\"<>|" }
                                    viewModel.setCustomPdfFileName(filtered)
                                },
                                placeholder = { Text("Images_To_PDF.pdf", fontSize = 13.sp) },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("pdf_filename_input"),
                                shape = RoundedCornerShape(10.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = tokens.surfaceVariant,
                                    unfocusedContainerColor = tokens.surfaceVariant,
                                    focusedBorderColor = tokens.secondary,
                                    unfocusedBorderColor = tokens.border
                                )
                            )

                            Text(
                                text = "Output: $cleanFileNamePreview",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.textSecondary,
                                modifier = Modifier.padding(top = 2.dp, start = 2.dp)
                            )

                            Spacer(modifier = Modifier.height(12.dp))

                            // B. Sizing & Quality Controls (Two Compact Columns / Rows)
                            Text(
                                text = "Quality & Page Layout",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = tokens.textPrimary
                            )
                            Spacer(modifier = Modifier.height(6.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                // Original Lossless Mode Option
                                CompactRadioCard(
                                    selected = mode == ImageToPdfMode.ORIGINAL_NO_COMPRESSION,
                                    title = "Lossless Original",
                                    desc = "100% exact pixels, zero margins",
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("mode_original_radio"),
                                    onClick = { viewModel.setImageToPdfMode(ImageToPdfMode.ORIGINAL_NO_COMPRESSION) }
                                )

                                // Compressed Mode Option
                                CompactRadioCard(
                                    selected = mode == ImageToPdfMode.COMPRESSED,
                                    title = "Compress",
                                    desc = "Custom JPEG compression",
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("mode_compress_radio"),
                                    onClick = { viewModel.setImageToPdfMode(ImageToPdfMode.COMPRESSED) }
                                )
                            }

                            // Slider when compressed mode is active
                            if (mode == ImageToPdfMode.COMPRESSED) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Surface(
                                    color = tokens.surfaceVariant,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, tokens.border),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = "JPEG Quality: $quality%",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = tokens.textPrimary
                                            )
                                            Text(
                                                text = if (quality >= 85) "High Quality" else if (quality >= 60) "Balanced" else "Small File",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = tokens.secondary
                                            )
                                        }
                                        Slider(
                                            value = quality.toFloat(),
                                            onValueChange = { viewModel.setImageToPdfQuality(it.toInt()) },
                                            valueRange = 10f..100f,
                                            steps = 18,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(28.dp)
                                                .testTag("image_quality_slider")
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            // Page Sizing Grid
                            Text(
                                text = "Page Sizing Format",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = tokens.textPrimary
                            )
                            Spacer(modifier = Modifier.height(4.dp))

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                ImageToPdfPageSize.values().forEach { sizeOption ->
                                    val isSelected = pageSize == sizeOption
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (isSelected) tokens.primary.copy(alpha = 0.2f) else tokens.surfaceVariant,
                                        border = BorderStroke(
                                            1.dp,
                                            if (isSelected) tokens.secondary else tokens.border
                                        ),
                                        modifier = Modifier
                                            .clickable { viewModel.setImageToPdfPageSize(sizeOption) }
                                            .testTag("page_size_${sizeOption.name.lowercase()}_radio")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            RadioButton(
                                                selected = isSelected,
                                                onClick = { viewModel.setImageToPdfPageSize(sizeOption) },
                                                colors = RadioButtonDefaults.colors(selectedColor = tokens.secondary),
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Column {
                                                Text(
                                                    text = sizeOption.label,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                    color = if (isSelected) tokens.secondary else tokens.textPrimary
                                                )
                                                Text(
                                                    text = sizeOption.description,
                                                    fontSize = 10.sp,
                                                    color = tokens.textSecondary,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            // C. Saved PDF Thumbnail Section (Cover)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.PhotoLibrary,
                                        contentDescription = null,
                                        tint = tokens.secondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Saved PDF Thumbnail (Cover)",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = tokens.textPrimary
                                    )
                                }

                                TextButton(
                                    onClick = { showSavedThumbnailsDialog = true },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                    modifier = Modifier
                                        .height(28.dp)
                                        .testTag("manage_thumbnails_button")
                                ) {
                                    Text("Manage Library", style = MaterialTheme.typography.labelSmall, color = tokens.secondary)
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            // 3 Thumbnail Choices: None, Thumbnail A, Thumbnail B
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CompactThumbnailOption(
                                    title = "None",
                                    subtitle = "Default PDF",
                                    isSelected = selectedThumbnail == ThumbnailSelection.NONE,
                                    info = null,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("thumb_select_none"),
                                    onSelect = { viewModel.setSelectedThumbnailForConversion(ThumbnailSelection.NONE) }
                                )

                                CompactThumbnailOption(
                                    title = "Thumbnail A",
                                    subtitle = if (thumbA != null) "${thumbA?.width}×${thumbA?.height}" else "Empty",
                                    isSelected = selectedThumbnail == ThumbnailSelection.SLOT_A,
                                    info = thumbA,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("thumb_select_slot_a"),
                                    onSelect = {
                                        if (thumbA != null) {
                                            viewModel.setSelectedThumbnailForConversion(ThumbnailSelection.SLOT_A)
                                        } else {
                                            showSavedThumbnailsDialog = true
                                        }
                                    }
                                )

                                CompactThumbnailOption(
                                    title = "Thumbnail B",
                                    subtitle = if (thumbB != null) "${thumbB?.width}×${thumbB?.height}" else "Empty",
                                    isSelected = selectedThumbnail == ThumbnailSelection.SLOT_B,
                                    info = thumbB,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("thumb_select_slot_b"),
                                    onSelect = {
                                        if (thumbB != null) {
                                            viewModel.setSelectedThumbnailForConversion(ThumbnailSelection.SLOT_B)
                                        } else {
                                            showSavedThumbnailsDialog = true
                                        }
                                    }
                                )
                            }

                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Zero PDF alteration: creates external companion thumbnail (.thumb.jpg) for external viewing & Recent Files without modifying pages.",
                                fontSize = 10.sp,
                                color = tokens.textSecondary.copy(alpha = 0.8f),
                                lineHeight = 13.sp
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // =========================================================================
            // 2. COMBINED SECTION: SELECTED IMAGES & PAGE ORDER (INDEPENDENT SCROLL)
            // =========================================================================
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag("combined_images_and_order_section"),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
                border = BorderStroke(1.dp, tokens.border)
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Section Toolbar (FIXED at the top of the combined section)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Selected Images & Page Order",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = tokens.textPrimary
                                )
                                Text(
                                    text = "Manage your images and arrange the order of PDF pages.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tokens.textSecondary,
                                    fontSize = 11.sp
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        // Stats & Action Buttons Row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Stats Badges
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    color = tokens.surfaceVariant,
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(1.dp, tokens.border)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Default.Image, contentDescription = null, tint = tokens.secondary, modifier = Modifier.size(13.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = "${images.size} ${if (images.size == 1) "image" else "images"}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = tokens.secondary
                                        )
                                    }
                                }

                                if (images.isNotEmpty()) {
                                    Surface(
                                        color = tokens.surfaceVariant,
                                        shape = RoundedCornerShape(6.dp),
                                        border = BorderStroke(1.dp, tokens.border)
                                    ) {
                                        Text(
                                            text = totalSizeFormatted,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Medium,
                                            color = tokens.textSecondary,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }

                            // Actions: Clear All + Add More Images
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (images.isNotEmpty()) {
                                    OutlinedButton(
                                        onClick = { showClearConfirmationDialog = true },
                                        modifier = Modifier
                                            .height(34.dp)
                                            .testTag("clear_all_images_text_button"),
                                        shape = RoundedCornerShape(8.dp),
                                        border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.5f)),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFEF4444)),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                    ) {
                                        Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Clear All", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }

                                Button(
                                    onClick = { imagePickerLauncher.launch("image/*") },
                                    modifier = Modifier
                                        .height(34.dp)
                                        .testTag("select_images_button"),
                                    shape = RoundedCornerShape(8.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = tokens.primary,
                                        contentColor = tokens.onPrimary
                                    ),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                                ) {
                                    Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if (images.isEmpty()) "Select Images" else "Add More",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = tokens.border.copy(alpha = 0.6f), thickness = 0.8.dp)

                    // Table Header Bar
                    if (images.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(tokens.surfaceVariant.copy(alpha = 0.6f))
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "#",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = tokens.textMuted,
                                modifier = Modifier.width(26.dp)
                            )
                            Text(
                                text = "Preview",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = tokens.textMuted,
                                modifier = Modifier.width(48.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Filename & Specs",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = tokens.textMuted,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "Reorder",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = tokens.textMuted,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.width(68.dp)
                            )
                            Text(
                                text = "Del",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = tokens.textMuted,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.width(34.dp)
                            )
                        }
                        HorizontalDivider(color = tokens.border.copy(alpha = 0.4f), thickness = 0.8.dp)
                    }

                    // Independently Scrollable Image-Order Table Area
                    if (images.isEmpty()) {
                        // Empty State Inside the Combined Section
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(20.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(54.dp)
                                        .background(tokens.surfaceVariant, CircleShape)
                                        .border(1.dp, tokens.border, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Image,
                                        contentDescription = null,
                                        tint = tokens.secondary,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = "No Images Selected",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = tokens.textPrimary
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Tap 'Select Images' to add photos from your device folders.\nSupports JPG, PNG, WebP, AVIF with streaming memory safety.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tokens.textSecondary,
                                    textAlign = TextAlign.Center,
                                    lineHeight = 16.sp
                                )
                                Spacer(modifier = Modifier.height(16.dp))
                                Button(
                                    onClick = { imagePickerLauncher.launch("image/*") },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = tokens.primary,
                                        contentColor = tokens.onPrimary
                                    ),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.height(40.dp)
                                ) {
                                    Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Select Images from Device", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    } else {
                        // Independent Scrollable Table with Fixed/Weight bounds
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .testTag("image_to_pdf_content_list")
                        ) {
                            itemsIndexed(images, key = { _, item -> item.id }) { index, item ->
                                ImageOrderTableRow(
                                    pageNumber = index + 1,
                                    item = item,
                                    canMoveUp = index > 0,
                                    canMoveDown = index < images.lastIndex,
                                    onMoveUp = { viewModel.moveImageInPdfList(index, index - 1) },
                                    onMoveDown = { viewModel.moveImageInPdfList(index, index + 1) },
                                    onRemove = { viewModel.removeImageFromPdfList(item.id) }
                                )
                                HorizontalDivider(color = tokens.border.copy(alpha = 0.25f), thickness = 0.5.dp)
                            }
                        }
                    }
                }
            }
        }
    }

    // Saved Thumbnails Management Dialog
    if (showSavedThumbnailsDialog) {
        SavedThumbnailsDialog(
            viewModel = viewModel,
            onDismiss = { showSavedThumbnailsDialog = false }
        )
    }

    // Info Dialog
    if (showInfoDialog) {
        AlertDialog(
            onDismissRequest = { showInfoDialog = false },
            icon = { Icon(Icons.Default.Info, contentDescription = null, tint = tokens.secondary) },
            title = { Text("Image to PDF Information", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text(
                        text = "Lossless Natural Conversion",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = tokens.textPrimary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "• Natural Dimensions: Each page matches the exact pixel dimensions of the source photo.\n• Zero Margins: Photos span edge-to-edge without added white borders.\n• Companion Thumbnails: Selecting Thumbnail A or B creates a companion .thumb.jpg file, without inserting extra pages into the PDF document.\n• 1–2 GB Safety: Handled via disk-backed streaming memory.",
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.textSecondary,
                        lineHeight = 18.sp
                    )
                }
            },
            confirmButton = {
                Button(onClick = { showInfoDialog = false }) {
                    Text("OK")
                }
            }
        )
    }

    // Clear All Confirmation Dialog
    if (showClearConfirmationDialog) {
        AlertDialog(
            onDismissRequest = { showClearConfirmationDialog = false },
            icon = { Icon(Icons.Default.Delete, contentDescription = null, tint = Color(0xFFEF4444)) },
            title = { Text("Clear All Images?") },
            text = {
                Text(
                    text = "Are you sure you want to remove all ${images.size} selected image(s) from the workspace? Your original files on your device will remain untouched.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearConfirmationDialog = false
                        viewModel.clearImageToPdfList()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444))
                ) {
                    Text("Clear All")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirmationDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Overwrite Existing PDF Confirmation Dialog
    if (showOverwriteDialog) {
        AlertDialog(
            onDismissRequest = { showOverwriteDialog = false },
            title = { Text("Overwrite Existing File?") },
            text = { Text("A document named \"$pendingFileNameToOverwrite\" already exists in generated documents. Overwriting will replace it with the new PDF.") },
            confirmButton = {
                Button(
                    onClick = {
                        showOverwriteDialog = false
                        viewModel.convertImagesToPdf()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = tokens.primary,
                        contentColor = tokens.onPrimary
                    )
                ) {
                    Text("Overwrite")
                }
            },
            dismissButton = {
                TextButton(onClick = { showOverwriteDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

/**
 * Compact, high-density row inside the scrollable Image Order Table.
 */
@Composable
fun ImageOrderTableRow(
    pageNumber: Int,
    item: ImageItem,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit
) {
    val tokens = MaterialTheme.appTokens

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .testTag("image_item_page_$pageNumber"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 1. Page Number Badge (#1, #2...)
        Box(
            modifier = Modifier
                .size(24.dp)
                .background(tokens.primary.copy(alpha = 0.2f), CircleShape)
                .border(1.dp, tokens.secondary.copy(alpha = 0.4f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "$pageNumber",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                color = tokens.secondary
            )
        }

        Spacer(modifier = Modifier.width(6.dp))

        // 2. Thumbnail Preview
        FastThumbnail(
            uri = item.uri,
            contentDescription = item.name,
            size = 42.dp
        )

        Spacer(modifier = Modifier.width(8.dp))

        // 3. Filename & Image Specs
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.name,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                color = tokens.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(1.dp))
            Text(
                text = "${if (item.width > 0) "${item.width}×${item.height} • " else ""}${FileUtils.formatFileSize(item.sizeBytes)}",
                style = MaterialTheme.typography.labelSmall,
                fontSize = 10.sp,
                color = tokens.textSecondary
            )
        }

        // 4. Reorder Buttons (Move Up & Move Down)
        Row(
            modifier = Modifier.width(68.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onMoveUp,
                enabled = canMoveUp,
                modifier = Modifier
                    .size(30.dp)
                    .testTag("move_up_page_$pageNumber")
            ) {
                Icon(
                    imageVector = Icons.Default.ArrowUpward,
                    contentDescription = "Move Up",
                    tint = if (canMoveUp) tokens.textPrimary else tokens.textMuted.copy(alpha = 0.3f),
                    modifier = Modifier.size(15.dp)
                )
            }
            IconButton(
                onClick = onMoveDown,
                enabled = canMoveDown,
                modifier = Modifier
                    .size(30.dp)
                    .testTag("move_down_page_$pageNumber")
            ) {
                Icon(
                    imageVector = Icons.Default.ArrowDownward,
                    contentDescription = "Move Down",
                    tint = if (canMoveDown) tokens.textPrimary else tokens.textMuted.copy(alpha = 0.3f),
                    modifier = Modifier.size(15.dp)
                )
            }
        }

        // 5. Remove Button
        IconButton(
            onClick = onRemove,
            modifier = Modifier
                .size(30.dp)
                .testTag("remove_image_page_$pageNumber")
        ) {
            Icon(
                imageVector = Icons.Default.Delete,
                contentDescription = "Remove",
                tint = Color(0xFFEF4444),
                modifier = Modifier.size(15.dp)
            )
        }
    }
}

/**
 * Compact pill/badge for collapsed settings preview.
 */
@Composable
private fun CompactSettingBadge(label: String) {
    val tokens = MaterialTheme.appTokens
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = tokens.surfaceVariant,
        border = BorderStroke(1.dp, tokens.border.copy(alpha = 0.6f))
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = tokens.textSecondary,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Compact radio option card for Mode selection.
 */
@Composable
private fun CompactRadioCard(
    selected: Boolean,
    title: String,
    desc: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val tokens = MaterialTheme.appTokens
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) tokens.primary.copy(alpha = 0.15f) else tokens.surfaceVariant,
        border = BorderStroke(
            1.dp,
            if (selected) tokens.secondary else tokens.border
        ),
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RadioButton(
                selected = selected,
                onClick = onClick,
                colors = RadioButtonDefaults.colors(selectedColor = tokens.secondary),
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (selected) tokens.secondary else tokens.textPrimary
                )
                Text(
                    text = desc,
                    fontSize = 10.sp,
                    color = tokens.textSecondary,
                    lineHeight = 12.sp
                )
            }
        }
    }
}

/**
 * Compact thumbnail selector card (None, Thumbnail A, Thumbnail B).
 */
@Composable
private fun CompactThumbnailOption(
    title: String,
    subtitle: String,
    isSelected: Boolean,
    info: SavedThumbnailInfo?,
    modifier: Modifier = Modifier,
    onSelect: () -> Unit
) {
    val tokens = MaterialTheme.appTokens

    Card(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable { onSelect() }
            .border(
                width = if (isSelected) 1.8.dp else 1.dp,
                color = if (isSelected) tokens.secondary else tokens.border,
                shape = RoundedCornerShape(10.dp)
            ),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) tokens.primary.copy(alpha = 0.15f) else tokens.surfaceVariant
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(tokens.cardBackground),
                contentAlignment = Alignment.Center
            ) {
                if (info != null && info.file != null && info.file.exists()) {
                    FastThumbnail(
                        uri = Uri.fromFile(info.file),
                        contentDescription = title,
                        size = 40.dp
                    )
                } else {
                    Icon(
                        imageVector = if (title == "None") Icons.Default.PictureAsPdf else Icons.Default.AddPhotoAlternate,
                        contentDescription = null,
                        tint = if (isSelected) tokens.secondary else tokens.textSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                color = if (isSelected) tokens.secondary else tokens.textPrimary,
                maxLines = 1
            )

            Text(
                text = subtitle,
                fontSize = 9.sp,
                color = tokens.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
