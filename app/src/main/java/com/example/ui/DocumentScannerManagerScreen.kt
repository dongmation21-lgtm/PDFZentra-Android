package com.example.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Preview
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import com.example.model.ScanExportQuality
import com.example.model.ScannedPageItem
import com.example.model.Screen
import com.example.ui.theme.AccentEmerald
import com.example.ui.theme.appTokens
import com.example.util.FastThumbnail
import com.example.viewmodel.PdfToolViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun DocumentScannerManagerScreen(viewModel: PdfToolViewModel) {
    val scannedPages by viewModel.scannedPages.collectAsState()
    var showClearConfirmDialog by remember { mutableStateOf(false) }
    var pageToDelete by remember { mutableStateOf<ScannedPageItem?>(null) }
    var showPreviewPager by remember { mutableStateOf(false) }
    var previewInitialPage by remember { mutableStateOf(0) }
    var showExportSheet by remember { mutableStateOf(false) }

    // Drag-and-drop grid state
    var draggedPageId by remember { mutableStateOf<String?>(null) }
    var dragDelta by remember { mutableStateOf(Offset.Zero) }
    val cardBoundsMap = remember { mutableStateMapOf<String, Rect>() }

    val galleryPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 20)
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            viewModel.importImagesForScanner(uris)
        }
    }

    BackHandler {
        viewModel.navigateTo(Screen.MAIN)
    }

    if (showClearConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showClearConfirmDialog = false },
            title = { Text("Discard All Scanned Pages?", fontWeight = FontWeight.Bold) },
            text = { Text("Are you sure you want to discard all ${scannedPages.size} scanned page(s)? This cannot be undone.") },
            confirmButton = {
                Button(
                    onClick = {
                        showClearConfirmDialog = false
                        viewModel.clearScannedPages()
                        viewModel.navigateTo(Screen.MAIN)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Discard All")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirmDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (pageToDelete != null) {
        val target = pageToDelete!!
        AlertDialog(
            onDismissRequest = { pageToDelete = null },
            title = { Text("Delete Page?", fontWeight = FontWeight.Bold) },
            text = { Text("Remove this page from the document?") },
            confirmButton = {
                Button(
                    onClick = {
                        val remainingCount = scannedPages.size - 1
                        viewModel.deleteScannedPage(target.id)
                        pageToDelete = null
                        if (remainingCount <= 0) {
                            viewModel.navigateTo(Screen.DOCUMENT_SCANNER_CAMERA)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_delete_scanned_page_button")
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { pageToDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showPreviewPager && scannedPages.isNotEmpty()) {
        FullScreenScanPreviewDialog(
            pages = scannedPages,
            initialPage = previewInitialPage.coerceIn(0, scannedPages.lastIndex),
            onEditEnhance = { idx ->
                showPreviewPager = false
                viewModel.openEnhancePage(idx)
            },
            onEditCrop = { idx ->
                showPreviewPager = false
                viewModel.editScannedPage(idx)
            },
            onDismiss = { showPreviewPager = false }
        )
    }

    if (showExportSheet && scannedPages.isNotEmpty()) {
        ScanPdfExportSheet(
            pageCount = scannedPages.size,
            onDismiss = { showExportSheet = false },
            onConfirmExport = { customName, quality, enableOcr ->
                showExportSheet = false
                viewModel.exportScannedPagesToPdf(
                    customFilename = customName,
                    quality = quality,
                    enableOcr = enableOcr
                )
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Scanned Document",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${scannedPages.size} page(s) • Long-press card to reorder",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = { viewModel.navigateTo(Screen.MAIN) },
                        modifier = Modifier.testTag("scanner_manager_back_button")
                    ) {
                        Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Main")
                    }
                },
                actions = {
                    if (scannedPages.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                previewInitialPage = 0
                                showPreviewPager = true
                            },
                            modifier = Modifier.testTag("scanner_manager_preview_all_button")
                        ) {
                            Icon(imageVector = Icons.Default.Preview, contentDescription = "Preview All Pages")
                        }
                        IconButton(
                            onClick = { showClearConfirmDialog = true },
                            modifier = Modifier.testTag("scanner_manager_clear_all_button")
                        ) {
                            Icon(imageVector = Icons.Default.DeleteSweep, contentDescription = "Clear All")
                        }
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
                        .padding(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = { viewModel.openScannerCamera(-1) },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("manager_add_page_camera_button"),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(imageVector = Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("+ Add Page", fontWeight = FontWeight.Bold)
                        }

                        FilledTonalButton(
                            onClick = {
                                galleryPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("manager_import_gallery_button"),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(imageVector = Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Import", fontWeight = FontWeight.Bold)
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Button(
                        onClick = { showExportSheet = true },
                        enabled = scannedPages.isNotEmpty(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("manager_create_pdf_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.appTokens.primary,
                            contentColor = MaterialTheme.appTokens.onPrimary
                        )
                    ) {
                        Icon(imageVector = Icons.Default.PictureAsPdf, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Export ${scannedPages.size} Page(s) as PDF",
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        if (scannedPages.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .background(MaterialTheme.appTokens.primary.copy(alpha = 0.15f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.CameraAlt,
                            contentDescription = null,
                            tint = MaterialTheme.appTokens.primary,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    Text("No Scanned Pages Yet", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Tap '+ Add Page' to scan documents or 'Import' from gallery.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .testTag("scanner_pages_grid"),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                itemsIndexed(scannedPages, key = { _, item -> item.id }) { index, page ->
                    val isDragging = draggedPageId == page.id
                    ScannedPageCard(
                        page = page,
                        index = index,
                        total = scannedPages.size,
                        isDragging = isDragging,
                        dragTranslation = if (isDragging) dragDelta else Offset.Zero,
                        onPositioned = { rect -> cardBoundsMap[page.id] = rect },
                        onDragStart = {
                            draggedPageId = page.id
                            dragDelta = Offset.Zero
                        },
                        onDragDelta = { delta ->
                            dragDelta += delta
                            val curIdx = scannedPages.indexOfFirst { it.id == page.id }
                            val myRect = cardBoundsMap[page.id]
                            if (curIdx != -1 && myRect != null) {
                                val draggedCenter = myRect.center + dragDelta
                                val hoveredEntry = cardBoundsMap.entries.firstOrNull { (otherId, rect) ->
                                    otherId != page.id && rect.contains(draggedCenter)
                                }
                                if (hoveredEntry != null) {
                                    val targetIdx = scannedPages.indexOfFirst { it.id == hoveredEntry.key }
                                    if (targetIdx != -1 && targetIdx != curIdx) {
                                        viewModel.reorderScannedPages(curIdx, targetIdx)
                                        dragDelta = Offset.Zero
                                    }
                                }
                            }
                        },
                        onDragEnd = {
                            draggedPageId = null
                            dragDelta = Offset.Zero
                        },
                        onPreview = {
                            previewInitialPage = index
                            showPreviewPager = true
                        },
                        onEnhance = { viewModel.openEnhancePage(index) },
                        onCrop = { viewModel.editScannedPage(index) },
                        onRetake = { viewModel.openScannerCamera(index) },
                        onRotate = { viewModel.rotateScannedPageQuick(page.id) },
                        onDelete = { pageToDelete = page },
                        onMoveUp = { viewModel.reorderScannedPages(index, index - 1) },
                        onMoveDown = { viewModel.reorderScannedPages(index, index + 1) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ScannedPageCard(
    page: ScannedPageItem,
    index: Int,
    total: Int,
    isDragging: Boolean,
    dragTranslation: Offset,
    onPositioned: (Rect) -> Unit,
    onDragStart: () -> Unit,
    onDragDelta: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onPreview: () -> Unit,
    onEnhance: () -> Unit,
    onCrop: () -> Unit,
    onRetake: () -> Unit,
    onRotate: () -> Unit,
    onDelete: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .zIndex(if (isDragging) 10f else 0f)
            .onGloballyPositioned { coords ->
                onPositioned(coords.boundsInParent())
            }
            .graphicsLayer {
                translationX = dragTranslation.x
                translationY = dragTranslation.y
                scaleX = if (isDragging) 1.04f else 1f
                scaleY = if (isDragging) 1.04f else 1f
                alpha = if (isDragging) 0.92f else 1f
            }
            .pointerInput(page.id) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { onDragStart() },
                    onDragEnd = { onDragEnd() },
                    onDragCancel = { onDragEnd() },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        onDragDelta(dragAmount)
                    }
                )
            }
            .then(
                if (isDragging) {
                    Modifier.border(2.dp, Color(0xFF38BDF8), RoundedCornerShape(12.dp))
                } else Modifier
            )
            .testTag("scanned_page_card_$index"),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.DragIndicator,
                        contentDescription = "Drag to reorder",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Surface(
                        color = MaterialTheme.appTokens.primary,
                        contentColor = MaterialTheme.appTokens.onPrimary,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = "Page ${index + 1}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (index > 0) {
                        IconButton(
                            onClick = onMoveUp,
                            modifier = Modifier.size(28.dp).testTag("page_move_up_$index")
                        ) {
                            Icon(imageVector = Icons.Default.ArrowUpward, contentDescription = "Move earlier", modifier = Modifier.size(16.dp))
                        }
                    }
                    if (index < total - 1) {
                        IconButton(
                            onClick = onMoveDown,
                            modifier = Modifier.size(28.dp).testTag("page_move_down_$index")
                        ) {
                            Icon(imageVector = Icons.Default.ArrowDownward, contentDescription = "Move later", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.72f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF1E293B))
                    .clickable { onPreview() }
                    .testTag("page_preview_thumb_$index"),
                contentAlignment = Alignment.Center
            ) {
                FastThumbnail(
                    uri = Uri.fromFile(page.processedImageFile),
                    contentDescription = "Page ${index + 1} thumbnail",
                    modifier = Modifier.fillMaxSize()
                )

                Surface(
                    color = Color(0xCC000000),
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                ) {
                    Text(
                        text = page.enhancementMode.label,
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Per-Page Action Bar: Enhance, Crop, Rotate, Retake, Delete
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onEnhance,
                    modifier = Modifier.size(30.dp).testTag("page_enhance_$index")
                ) {
                    Icon(imageVector = Icons.Default.Tune, contentDescription = "Enhance & Filter", tint = AccentEmerald, modifier = Modifier.size(17.dp))
                }
                IconButton(
                    onClick = onCrop,
                    modifier = Modifier.size(30.dp).testTag("page_recrop_$index")
                ) {
                    Icon(imageVector = Icons.Default.Crop, contentDescription = "Crop & Perspective", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(17.dp))
                }
                IconButton(
                    onClick = onRotate,
                    modifier = Modifier.size(30.dp).testTag("page_rotate_$index")
                ) {
                    Icon(imageVector = Icons.AutoMirrored.Filled.RotateRight, contentDescription = "Rotate 90 degrees", modifier = Modifier.size(17.dp))
                }
                IconButton(
                    onClick = onRetake,
                    modifier = Modifier.size(30.dp).testTag("page_retake_$index")
                ) {
                    Icon(imageVector = Icons.Default.CameraAlt, contentDescription = "Retake page", modifier = Modifier.size(17.dp))
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(30.dp).testTag("page_delete_$index")
                ) {
                    Icon(imageVector = Icons.Default.Delete, contentDescription = "Delete page", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(17.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FullScreenScanPreviewDialog(
    pages: List<ScannedPageItem>,
    initialPage: Int,
    onEditEnhance: (Int) -> Unit,
    onEditCrop: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val pagerState = rememberPagerState(initialPage = initialPage, pageCount = { pages.size })
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color(0xFF090D16)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Page ${pagerState.currentPage + 1} of ${pages.size}",
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(imageVector = Icons.Default.Close, contentDescription = "Close Preview", tint = Color.White)
                    }
                }

                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) { pageIdx ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        FastThumbnail(
                            uri = Uri.fromFile(pages[pageIdx].processedImageFile),
                            contentDescription = "Full page preview ${pageIdx + 1}",
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = { onEditCrop(pagerState.currentPage) },
                        modifier = Modifier.weight(1f).height(46.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                    ) {
                        Icon(imageVector = Icons.Default.Crop, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Adjust Crop")
                    }
                    Button(
                        onClick = { onEditEnhance(pagerState.currentPage) },
                        modifier = Modifier.weight(1f).height(46.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.appTokens.primary,
                            contentColor = MaterialTheme.appTokens.onPrimary
                        )
                    ) {
                        Icon(imageVector = Icons.Default.Tune, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Enhance")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScanPdfExportSheet(
    pageCount: Int,
    onDismiss: () -> Unit,
    onConfirmExport: (filename: String, quality: ScanExportQuality, enableOcr: Boolean) -> Unit
) {
    val defaultName = remember {
        "PDFZentra_Scan_${SimpleDateFormat("yyyyMMdd_HHmm", Locale.getDefault()).format(Date())}"
    }
    var filename by remember { mutableStateOf(defaultName) }
    var selectedQuality by remember { mutableStateOf(ScanExportQuality.HIGH) }
    var enableOcr by remember { mutableStateOf(true) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            Text(
                text = "Export $pageCount Page(s) to PDF",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(14.dp))

            OutlinedTextField(
                value = filename,
                onValueChange = { filename = it },
                label = { Text("Document Filename") },
                suffix = { Text(".pdf") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("export_pdf_filename_input")
            )

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Output Quality",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ScanExportQuality.values().forEach { quality ->
                    FilterChip(
                        selected = selectedQuality == quality,
                        onClick = { selectedQuality = quality },
                        label = { Text(quality.label, fontWeight = FontWeight.SemiBold) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("export_quality_${quality.name.lowercase()}"),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.appTokens.primary,
                            selectedLabelColor = MaterialTheme.appTokens.onPrimary
                        )
                    )
                }
            }
            Text(
                text = selectedQuality.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Searchable PDF OCR toggle
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(
                            text = "Searchable PDF (OCR)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Recognizes text on scanned pages and embeds an invisible selectable text layer.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = enableOcr,
                        onCheckedChange = { enableOcr = it },
                        modifier = Modifier.testTag("export_ocr_toggle")
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Button(
                onClick = { onConfirmExport(filename, selectedQuality, enableOcr) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("confirm_export_scanned_pdf_button"),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.appTokens.primary,
                    contentColor = MaterialTheme.appTokens.onPrimary
                )
            ) {
                Icon(imageVector = Icons.Default.PictureAsPdf, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Save PDF", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }

            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}
