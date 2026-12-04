package com.example.ui

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.SaveAs
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.example.model.ExtractedPdfImageResult
import com.example.model.PdfToImagesMode
import com.example.model.PdfToImagesSummary
import com.example.model.ShareSourceOrigin
import com.example.ui.theme.AccentEmerald
import com.example.ui.theme.appTokens
import com.example.util.FastThumbnail
import com.example.util.FileUtils
import com.example.util.PdfToImagesUtils
import com.example.viewmodel.PdfToolViewModel
import java.io.File
import java.io.FileInputStream
import java.util.Locale

private val CyanAccent = Color(0xFF06B6D4)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfToImagesScreen(
    viewModel: PdfToolViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val tokens = MaterialTheme.appTokens

    val sourceInfo by viewModel.pdfToImagesSource.collectAsState()
    val settings by viewModel.pdfToImagesSettings.collectAsState()
    val progress by viewModel.pdfToImagesProgress.collectAsState()
    val summary by viewModel.pdfToImagesSummary.collectAsState()

    var previewImage by remember { mutableStateOf<ExtractedPdfImageResult?>(null) }
    var pendingSaveItem by remember { mutableStateOf<ExtractedPdfImageResult?>(null) }
    var pendingZipFile by remember { mutableStateOf<File?>(null) }
    var showFolderInspector by remember { mutableStateOf(false) }

    val pdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.selectPdfForImages(uri)
        }
    }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            } catch (_: Exception) {}
            val label = treeUri.lastPathSegment?.substringAfterLast(':') ?: "Selected Folder"
            viewModel.setPdfToImagesCustomFolder(treeUri, "Folder: $label")
        }
    }

    val saveSingleAsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("image/*")
    ) { destUri ->
        val item = pendingSaveItem
        pendingSaveItem = null
        if (destUri != null && item != null && item.file.exists()) {
            try {
                context.contentResolver.openOutputStream(destUri)?.use { out ->
                    FileInputStream(item.file).use { input -> input.copyTo(out) }
                }
                Toast.makeText(context, "Saved ${item.fileName}", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, "Save failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    val saveZipAsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { destUri ->
        val zipFile = pendingZipFile
        pendingZipFile = null
        if (destUri != null && zipFile != null && zipFile.exists()) {
            try {
                context.contentResolver.openOutputStream(destUri)?.use { out ->
                    FileInputStream(zipFile).use { input -> input.copyTo(out) }
                }
                Toast.makeText(context, "ZIP archive saved successfully!", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, "Failed to save ZIP: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    BackHandler {
        if (progress.isRunning) {
            viewModel.cancelPdfToImagesConversion()
        } else {
            viewModel.clearPdfToImagesSelection()
            viewModel.navigateBack()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "PDF to Images",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = tokens.textPrimary
                        )
                        Text(
                            text = "Extract Originals · Render Full Pages",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.textSecondary
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (progress.isRunning) {
                                viewModel.cancelPdfToImagesConversion()
                            } else {
                                viewModel.clearPdfToImagesSelection()
                                viewModel.navigateBack()
                            }
                        },
                        modifier = Modifier.testTag("pdf_to_images_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = tokens.textPrimary
                        )
                    }
                },
                actions = {
                    if (sourceInfo != null && !progress.isRunning) {
                        IconButton(
                            onClick = { viewModel.clearPdfToImagesSelection() },
                            modifier = Modifier.testTag("pdf_to_images_clear_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteSweep,
                                contentDescription = "Clear PDF Selection",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = tokens.surface)
            )
        },
        bottomBar = {
            val activeSource = sourceInfo
            if (activeSource != null && !progress.isRunning) {
                Surface(
                    color = tokens.surface,
                    tonalElevation = 8.dp,
                    border = BorderStroke(1.dp, tokens.border.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Button(
                            onClick = { viewModel.startPdfToImagesConversion() },
                            enabled = !activeSource.isEncrypted,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = tokens.primary,
                                contentColor = tokens.onPrimary
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .widthIn(max = 720.dp)
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("pdf_to_images_convert_button")
                        ) {
                            Icon(Icons.Default.PhotoLibrary, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (settings.mode == PdfToImagesMode.EXTRACT_ORIGINAL_IMAGES) {
                                    "Extract Original Images"
                                } else {
                                    "Convert ${activeSource.pageCount} Page(s) to ${settings.format.extension.uppercase()}"
                                },
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        },
        containerColor = tokens.background,
        modifier = modifier
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxSize()
                    .testTag("pdf_to_images_scroll_list"),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (sourceInfo == null) {
                    item {
                        PdfToImagesEmptyHero(
                            onSelectPdf = { pdfPicker.launch(arrayOf("application/pdf")) }
                        )
                    }
                } else {
                    val activeSource = sourceInfo!!

                    item {
                        PdfToImagesSourceCard(
                            source = activeSource,
                            onChangePdf = { pdfPicker.launch(arrayOf("application/pdf")) },
                            onUnlockWithPassword = { pw -> viewModel.unlockPdfForImages(pw) }
                        )
                    }

                    item {
                        PdfToImagesModeSelector(
                            selectedMode = settings.mode,
                            onSelectMode = { mode -> viewModel.updatePdfToImagesSettings(settings.copy(mode = mode)) },
                            enabled = !progress.isRunning
                        )
                    }

                    item {
                        PdfToImagesSettingsCard(
                            settings = settings,
                            enabled = !progress.isRunning,
                            onUpdateSettings = { viewModel.updatePdfToImagesSettings(it) },
                            onChooseOutputFolder = { folderPicker.launch(null) },
                            onResetOutputFolder = { viewModel.setPdfToImagesCustomFolder(null, "") }
                        )
                    }

                    if (progress.isRunning) {
                        item {
                            PdfToImagesLiveProgressCard(
                                progress = progress,
                                onCancel = { viewModel.cancelPdfToImagesConversion() }
                            )
                        }
                    }

                    val activeSummary = summary
                    if (activeSummary != null) {
                        item {
                            PdfToImagesResultSummaryCard(
                                summary = activeSummary,
                                onDownloadZip = {
                                    viewModel.createPdfToImagesZipArchive { zipFile, error ->
                                        if (zipFile != null) {
                                            pendingZipFile = zipFile
                                            saveZipAsLauncher.launch(zipFile.name)
                                        } else if (error != null) {
                                            Toast.makeText(context, error, Toast.LENGTH_LONG).show()
                                        }
                                    }
                                },
                                onShareAll = {
                                    val shareIntent = PdfToImagesUtils.buildShareImagesIntent(context, activeSummary.images)
                                    if (shareIntent != null) {
                                        try {
                                            context.startActivity(Intent.createChooser(shareIntent, "Share Images"))
                                        } catch (_: Exception) {
                                            Toast.makeText(context, "No app available to share images.", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                },
                                onSaveAllGallery = {
                                    viewModel.saveAllExtractedImagesToGallery { saved, total ->
                                        Toast.makeText(
                                            context,
                                            "Saved $saved of $total image(s) to Pictures/PDFZentra",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                },
                                onOpenFolder = {
                                    val treeUri = activeSummary.customFolderUri
                                    var launched = false
                                    if (treeUri != null) {
                                        try {
                                            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                                                setDataAndType(treeUri, "*/*")
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                            context.startActivity(viewIntent)
                                            launched = true
                                        } catch (_: Exception) {}
                                    }
                                    if (!launched) {
                                        showFolderInspector = true
                                    }
                                },
                                onShareToTool = {
                                    val imageFiles = activeSummary.images.map { it.file }
                                    viewModel.openShareToToolForFiles(
                                        files = imageFiles,
                                        displayNameOverride = "${imageFiles.size} extracted image(s) from ${activeSummary.sourceName}",
                                        origin = ShareSourceOrigin.PDF_TO_IMAGES_BATCH
                                    )
                                },
                                onFinish = {
                                    viewModel.clearPdfToImagesSelection()
                                    viewModel.navigateBack()
                                }
                            )
                        }

                        if (activeSummary.images.isNotEmpty()) {
                            item {
                                Text(
                                    text = if (activeSummary.isExtractedEmbeddedResult) {
                                        "Extracted Embedded Images (${activeSummary.outputCount})"
                                    } else {
                                        "Converted Full Pages (${activeSummary.outputCount})"
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = tokens.textPrimary
                                )
                            }

                            items(activeSummary.images, key = { it.id }) { imageResult ->
                                ExtractedImageRowCard(
                                    item = imageResult,
                                    onPreview = { previewImage = imageResult },
                                    onSaveGallery = {
                                        viewModel.saveExtractedImageToGallery(imageResult) { _, msg ->
                                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    onSaveAs = {
                                        pendingSaveItem = imageResult
                                        saveSingleAsLauncher.launch(imageResult.fileName)
                                    },
                                    onShare = {
                                        try {
                                            context.startActivity(
                                                FileUtils.getShareIntent(context, imageResult.file, imageResult.mimeType)
                                            )
                                        } catch (_: Exception) {
                                            Toast.makeText(context, "Unable to share image.", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    onShareToTool = {
                                        viewModel.openShareToToolForFiles(
                                            files = listOf(imageResult.file),
                                            displayNameOverride = imageResult.fileName,
                                            origin = ShareSourceOrigin.PDF_TO_IMAGES_SINGLE
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Full-screen zoom/inspect image preview dialog
    previewImage?.let { selected ->
        FullImagePreviewDialog(
            item = selected,
            onDismiss = { previewImage = null },
            onSaveGallery = {
                viewModel.saveExtractedImageToGallery(selected) { _, msg ->
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            },
            onShare = {
                try {
                    context.startActivity(
                        FileUtils.getShareIntent(context, selected.file, selected.mimeType)
                    )
                } catch (_: Exception) {}
            }
        )
    }

    // In-app Output Folder Inspector Dialog (reliable on every Android device / emulator)
    if (showFolderInspector && summary != null) {
        OutputFolderInspectorDialog(
            summary = summary!!,
            onOpenFile = { item ->
                try {
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", item.file)
                    val intent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, item.mimeType)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(intent)
                } catch (_: Exception) {
                    previewImage = item
                }
            },
            onDismiss = { showFolderInspector = false }
        )
    }
}

@Composable
private fun PdfToImagesResultSummaryCard(
    summary: PdfToImagesSummary,
    onDownloadZip: () -> Unit,
    onShareAll: () -> Unit,
    onSaveAllGallery: () -> Unit,
    onOpenFolder: () -> Unit,
    onShareToTool: () -> Unit,
    onFinish: () -> Unit
) {
    val tokens = MaterialTheme.appTokens
    val isExtractedMode = summary.isExtractedEmbeddedResult
    val accent = if (isExtractedMode) AccentEmerald else CyanAccent
    val elapsedSec = String.format(Locale.US, "%.2fs", summary.elapsedMs / 1000.0)

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
        border = BorderStroke(1.5.dp, if (summary.outputCount > 0) accent else Color(0xFFF59E0B)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pdf_to_images_result_summary_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (summary.outputCount > 0) Icons.Default.CheckCircle else Icons.Default.Info,
                        contentDescription = null,
                        tint = if (summary.outputCount > 0) accent else Color(0xFFF59E0B),
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isExtractedMode) {
                            "Original Image Extraction Complete"
                        } else {
                            "Full Page Conversion Complete"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = tokens.textPrimary
                    )
                    Text(
                        text = if (isExtractedMode) {
                            "Direct embedded XObject extraction (not rendered full pages)"
                        } else {
                            "Complete PDF pages rendered preserving aspect ratio & layout"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.testTag("pdf_to_images_mode_distinction_label")
                    )
                }
            }

            // Metrics row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ResultMetricTile(
                    label = if (isExtractedMode) "Extracted" else "Pages Done",
                    value = if (isExtractedMode) {
                        "${summary.outputCount} img(s)"
                    } else {
                        "${summary.processedPagesCount} / ${summary.sourcePageCount}"
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("pdf_to_images_metric_count")
                )
                ResultMetricTile(
                    label = "Total Output",
                    value = FileUtils.formatFileSize(summary.totalOutputBytes),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("pdf_to_images_metric_size")
                )
                ResultMetricTile(
                    label = "Time",
                    value = elapsedSec,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("pdf_to_images_metric_time")
                )
            }

            if (!summary.warningNote.isNullOrBlank()) {
                Surface(
                    color = Color(0xFFF59E0B).copy(alpha = 0.12f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = summary.warningNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.textPrimary,
                        modifier = Modifier
                            .padding(10.dp)
                            .testTag("pdf_to_images_warning_note")
                    )
                }
            }

            if (summary.images.isNotEmpty()) {
                Button(
                    onClick = onShareToTool,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = tokens.primary,
                        contentColor = tokens.onPrimary
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("pdf_to_images_share_to_tool_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Share to Tool", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = onDownloadZip,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("pdf_to_images_zip_button")
                    ) {
                        Icon(Icons.Default.Archive, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Download ZIP", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }

                    FilledTonalButton(
                        onClick = onShareAll,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("pdf_to_images_share_all_button")
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Share Images", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onSaveAllGallery,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("pdf_to_images_save_all_button")
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save All", fontSize = 12.sp)
                    }

                    OutlinedButton(
                        onClick = onOpenFolder,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("pdf_to_images_open_folder_button")
                    ) {
                        Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Open Folder", fontSize = 12.sp)
                    }
                }

                OutlinedButton(
                    onClick = onFinish,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("pdf_to_images_finish_button")
                ) {
                    Text("Finish", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun ResultMetricTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    val tokens = MaterialTheme.appTokens
    Surface(
        color = tokens.surface,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, tokens.border),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = tokens.textMuted
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = tokens.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ExtractedImageRowCard(
    item: ExtractedPdfImageResult,
    onPreview: () -> Unit,
    onSaveGallery: () -> Unit,
    onSaveAs: () -> Unit,
    onShare: () -> Unit,
    onShareToTool: () -> Unit
) {
    val tokens = MaterialTheme.appTokens
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
        border = BorderStroke(1.dp, tokens.border),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onPreview() }
            .testTag("pdf_to_images_item_${item.fileName}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FastThumbnail(
                uri = Uri.fromFile(item.file),
                contentDescription = item.fileName,
                size = 68.dp,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .border(1.dp, tokens.border, RoundedCornerShape(10.dp))
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.fileName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = tokens.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Page ${item.pageNumber} • ${item.width} × ${item.height} px • ${FileUtils.formatFileSize(item.sizeBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.textSecondary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Surface(
                    color = (if (item.isExtractedEmbedded) AccentEmerald else CyanAccent).copy(alpha = 0.14f),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = item.formatLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (item.isExtractedEmbedded) AccentEmerald else CyanAccent,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onShareToTool,
                    modifier = Modifier.testTag("pdf_to_images_share_to_tool_item_${item.fileName}")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Share to Tool", tint = tokens.primary)
                }
                IconButton(
                    onClick = onSaveGallery,
                    modifier = Modifier.testTag("pdf_to_images_save_item_${item.fileName}")
                ) {
                    Icon(Icons.Default.Download, contentDescription = "Save to Gallery", tint = AccentEmerald)
                }
                IconButton(
                    onClick = onSaveAs,
                    modifier = Modifier.testTag("pdf_to_images_save_as_item_${item.fileName}")
                ) {
                    Icon(Icons.Default.SaveAs, contentDescription = "Save As", tint = tokens.secondary)
                }
                IconButton(
                    onClick = onShare,
                    modifier = Modifier.testTag("pdf_to_images_share_item_${item.fileName}")
                ) {
                    Icon(Icons.Default.Share, contentDescription = "Share Image", tint = tokens.textSecondary)
                }
            }
        }
    }
}

@Composable
private fun FullImagePreviewDialog(
    item: ExtractedPdfImageResult,
    onDismiss: () -> Unit,
    onSaveGallery: () -> Unit,
    onShare: () -> Unit
) {
    val bmp = remember(item.file.absolutePath) {
        try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(item.file.absolutePath, opts)
            val maxDim = maxOf(opts.outWidth, opts.outHeight)
            var sample = 1
            while (maxDim / sample > 1800) sample *= 2
            BitmapFactory.decodeFile(
                item.file.absolutePath,
                BitmapFactory.Options().apply { inSampleSize = sample }
            )
        } catch (_: Throwable) {
            null
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = Color(0xF50B1120),
            modifier = Modifier.fillMaxSize()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding()
                    .padding(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.fileName,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${item.width} × ${item.height} px • ${item.formatLabel}",
                            color = Color(0xFF94A3B8),
                            fontSize = 12.sp
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close Preview", tint = Color.White)
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = item.fileName,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Text("Unable to decode image preview.", color = Color.White)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onSaveGallery,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = AccentEmerald)
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save to Gallery")
                    }
                    OutlinedButton(
                        onClick = onShare,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, tint = Color.White)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Share", color = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun OutputFolderInspectorDialog(
    summary: PdfToImagesSummary,
    onOpenFile: (ExtractedPdfImageResult) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Output Folder Contents", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = summary.outputDirectory.absolutePath,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                HorizontalDivider()
                summary.images.take(12).forEach { img ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenFile(img) }
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = img.fileName,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = FileUtils.formatFileSize(img.sizeBytes),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.appTokens.secondary
                        )
                    }
                }
                if (summary.images.size > 12) {
                    Text(
                        text = "...and ${summary.images.size - 12} more file(s) in this folder.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
