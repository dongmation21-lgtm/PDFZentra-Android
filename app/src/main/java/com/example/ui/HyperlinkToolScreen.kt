package com.example.ui

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddLink
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ClickableImageItem
import com.example.model.HyperlinkToolMode
import com.example.model.PdfHyperlink
import com.example.ui.theme.AccentEmerald
import com.example.ui.theme.appTokens
import com.example.util.FastThumbnail
import com.example.util.FileUtils
import com.example.util.PdfUtils
import com.example.viewmodel.PdfToolViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HyperlinkToolScreen(viewModel: PdfToolViewModel) {
    val toolMode by viewModel.hyperlinkToolMode.collectAsState()
    val selectedPdf by viewModel.hyperlinkPdf.collectAsState()
    val hyperlinks by viewModel.hyperlinks.collectAsState()
    val currentPage by viewModel.hyperlinkCurrentPage.collectAsState()
    val clickableImages by viewModel.clickableImages.collectAsState()
    val oversizedPdf by viewModel.oversizedPdf.collectAsState()

    val context = LocalContext.current

    BackHandler {
        viewModel.navigateBack()
    }

    val pdfPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.selectHyperlinkPdf(uri)
        }
    }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.addClickableImages(uris)
        }
    }

    // 15 MB Oversized PDF Dialog
    if (oversizedPdf != null) {
        val oversized = oversizedPdf!!
        AlertDialog(
            onDismissRequest = { viewModel.dismissOversizedPdf() },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(imageVector = Icons.Default.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("PDF is too large", fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column {
                    Text(
                        text = "The generated PDF is larger than 15 MB.\n\n" +
                                "Current PDF size: ${FileUtils.formatFileSize(oversized.sizeBytes)}\n" +
                                "Maximum allowed: 15 MB\n\n" +
                                "Please reduce image quality or dimensions, or tap 'Reduce PDF Size' to automatically optimize it below 15 MB while preserving visual quality and all clickable links.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.reduceOversizedPdf() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.appTokens.primary,
                        contentColor = MaterialTheme.appTokens.onPrimary
                    ),
                    modifier = Modifier.testTag("reduce_pdf_size_button")
                ) {
                    Icon(imageVector = Icons.Default.Compress, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Reduce PDF Size")
                }
            },
            dismissButton = {
                Row {
                    OutlinedButton(
                        onClick = { viewModel.keepOversizedPdf() },
                        modifier = Modifier.testTag("keep_oversized_dialog_button")
                    ) {
                        Text("Keep Original Size")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    TextButton(
                        onClick = { viewModel.dismissOversizedPdf() },
                        modifier = Modifier.testTag("cancel_oversized_dialog_button")
                    ) {
                        Text("Cancel")
                    }
                }
            }
        )
    }

    // Current hyperlink editor state (for Mode 1)
    var inputUrl by remember { mutableStateOf("https://") }
    var linkXPercent by remember { mutableFloatStateOf(0.15f) }
    var linkYPercent by remember { mutableFloatStateOf(0.20f) }
    var linkWidthPercent by remember { mutableFloatStateOf(0.70f) }
    var linkHeightPercent by remember { mutableFloatStateOf(0.08f) }

    // Rendered page bitmap
    var renderedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isRenderingPage by remember { mutableStateOf(false) }

    // Render current page via PdfRenderer
    LaunchedEffect(selectedPdf?.uri, currentPage) {
        val pdf = selectedPdf ?: return@LaunchedEffect
        isRenderingPage = true
        withContext(Dispatchers.IO) {
            try {
                val tempFile = FileUtils.createTempFile(context, "render_page_", ".pdf")
                FileUtils.copyToTempFile(context, pdf.uri, tempFile)
                val pfd = ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY)
                val renderer = PdfRenderer(pfd)
                if (currentPage in 0 until renderer.pageCount) {
                    val page = renderer.openPage(currentPage)
                    val width = 720
                    val height = (720 * (page.height.toFloat() / page.width.toFloat())).toInt()
                    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(android.graphics.Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    page.close()
                    renderedBitmap = bmp
                }
                renderer.close()
                pfd.close()
                tempFile.delete()
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                isRenderingPage = false
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "PDF Hyperlink Tool",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        if (toolMode == HyperlinkToolMode.ADD_HYPERLINK && selectedPdf != null) {
                            Text(
                                text = "${selectedPdf?.name} • Page ${currentPage + 1} of ${selectedPdf?.pageCount}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else if (toolMode == HyperlinkToolMode.MAKE_IMAGE_CLICKABLE) {
                            Text(
                                text = "${clickableImages.size} Clickable Image(s) • Max 15 MB",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = { viewModel.navigateBack() },
                        modifier = Modifier.testTag("hyperlink_tool_back_button")
                    ) {
                        Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (toolMode == HyperlinkToolMode.ADD_HYPERLINK && selectedPdf != null) {
                        IconButton(
                            onClick = { viewModel.savePdfWithLinks() },
                            enabled = hyperlinks.isNotEmpty(),
                            modifier = Modifier.testTag("save_pdf_with_links_top_button")
                        ) {
                            Icon(imageVector = Icons.Default.Save, contentDescription = "Save PDF", tint = Color(0xFF0284C7))
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Mode Selector: [ Add Hyperlink ] [ Make Image Clickable ]
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                HyperlinkToolMode.values().forEach { mode ->
                    val isSelected = toolMode == mode
                    Surface(
                        selected = isSelected,
                        onClick = { viewModel.setHyperlinkToolMode(mode) },
                        shape = RoundedCornerShape(8.dp),
                        color = if (isSelected) MaterialTheme.appTokens.primary else Color.Transparent,
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .testTag("hyperlink_mode_tab_${mode.name.lowercase()}")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = if (isSelected) MaterialTheme.appTokens.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Mode Content
            when (toolMode) {
                HyperlinkToolMode.ADD_HYPERLINK -> {
                    // MODE 1: Existing PDF Hyperlink functionality
                    ExistingAddHyperlinkContent(
                        selectedPdf = selectedPdf,
                        hyperlinks = hyperlinks,
                        currentPage = currentPage,
                        renderedBitmap = renderedBitmap,
                        isRenderingPage = isRenderingPage,
                        inputUrl = inputUrl,
                        onUrlChange = { inputUrl = it },
                        linkXPercent = linkXPercent,
                        onXChange = { linkXPercent = it },
                        linkYPercent = linkYPercent,
                        onYChange = { linkYPercent = it },
                        linkWidthPercent = linkWidthPercent,
                        onWidthChange = { linkWidthPercent = it },
                        linkHeightPercent = linkHeightPercent,
                        onHeightChange = { linkHeightPercent = it },
                        onPickPdf = { pdfPickerLauncher.launch(arrayOf("application/pdf")) },
                        onPrevPage = { viewModel.setHyperlinkPage(currentPage - 1) },
                        onNextPage = { viewModel.setHyperlinkPage(currentPage + 1) },
                        onAddLink = {
                            viewModel.addHyperlink(inputUrl, linkXPercent, linkYPercent, linkWidthPercent, linkHeightPercent)
                            linkYPercent = (linkYPercent + linkHeightPercent + 0.05f).coerceAtMost(0.85f)
                        },
                        onRemoveLink = { viewModel.removeHyperlink(it) },
                        onSavePdf = { viewModel.savePdfWithLinks() }
                    )
                }

                HyperlinkToolMode.MAKE_IMAGE_CLICKABLE -> {
                    // MODE 2: New Make Image Clickable functionality
                    MakeImageClickableContent(
                        clickableImages = clickableImages,
                        onPickImages = {
                            imagePickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        onUrlChange = { id, newUrl -> viewModel.updateClickableImageUrl(id, newUrl) },
                        onRemove = { viewModel.removeClickableImage(it) },
                        onMoveUp = { idx -> viewModel.reorderClickableImages(idx, idx - 1) },
                        onMoveDown = { idx -> viewModel.reorderClickableImages(idx, idx + 1) },
                        onClearAll = { viewModel.clearClickableImages() },
                        onCreatePdf = { viewModel.createClickableImagePdf() }
                    )
                }
            }
        }
    }
}

/**
 * Mode 1: Existing PDF Hyperlink Annotation Interface
 */
@Composable
private fun ExistingAddHyperlinkContent(
    selectedPdf: com.example.model.PdfItem?,
    hyperlinks: List<PdfHyperlink>,
    currentPage: Int,
    renderedBitmap: Bitmap?,
    isRenderingPage: Boolean,
    inputUrl: String,
    onUrlChange: (String) -> Unit,
    linkXPercent: Float,
    onXChange: (Float) -> Unit,
    linkYPercent: Float,
    onYChange: (Float) -> Unit,
    linkWidthPercent: Float,
    onWidthChange: (Float) -> Unit,
    linkHeightPercent: Float,
    onHeightChange: (Float) -> Unit,
    onPickPdf: () -> Unit,
    onPrevPage: () -> Unit,
    onNextPage: () -> Unit,
    onAddLink: () -> Unit,
    onRemoveLink: (String) -> Unit,
    onSavePdf: () -> Unit
) {
    if (selectedPdf == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(80.dp)
                        .background(Color(0xFF0284C7).copy(alpha = 0.15f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.AddLink,
                        contentDescription = null,
                        tint = Color(0xFF0284C7),
                        modifier = Modifier.size(40.dp)
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "Add Hyperlinks to PDF",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Select any PDF document to add clickable URL links onto any page. Tapping the link in any reader will open the web page.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp)
                )
                Spacer(modifier = Modifier.height(24.dp))
                Button(
                    onClick = onPickPdf,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("select_pdf_for_hyperlinks_button")
                ) {
                    Icon(Icons.Default.UploadFile, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Select PDF File")
                }
            }
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onPickPdf,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Change PDF")
                    }

                    Button(
                        onClick = onSavePdf,
                        enabled = hyperlinks.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7)),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("save_pdf_with_hyperlinks_button")
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save PDF (${hyperlinks.size} Links)")
                    }
                }
            }

            // Page Navigation Controls
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onPrevPage,
                        enabled = currentPage > 0,
                        modifier = Modifier.testTag("hyperlink_prev_page_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Previous Page")
                    }

                    Text(
                        text = "Page ${currentPage + 1} of ${selectedPdf.pageCount}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    IconButton(
                        onClick = onNextPage,
                        enabled = currentPage < selectedPdf.pageCount - 1,
                        modifier = Modifier.testTag("hyperlink_next_page_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Next Page")
                    }
                }
            }

            // Interactive Page Canvas with Link Bounding Box
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isRenderingPage) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(300.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator()
                            }
                        } else if (renderedBitmap != null) {
                            val bmp = renderedBitmap
                            val aspect = bmp.width.toFloat() / bmp.height.toFloat()

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(aspect)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color.White)
                            ) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "PDF Page ${currentPage + 1}",
                                    modifier = Modifier.fillMaxSize()
                                )

                                // Current draggable/resizable link rectangle
                                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                                    val parentW = maxWidth
                                    val parentH = maxHeight

                                    val linkLeft = parentW * linkXPercent
                                    val linkTop = parentH * linkYPercent
                                    val linkW = parentW * linkWidthPercent
                                    val linkH = parentH * linkHeightPercent

                                    Box(
                                        modifier = Modifier
                                            .offset(x = linkLeft, y = linkTop)
                                            .size(linkW, linkH)
                                            .background(Color(0x440284C7), RoundedCornerShape(4.dp))
                                            .border(2.dp, Color(0xFF0284C7), RoundedCornerShape(4.dp))
                                            .pointerInput(Unit) {
                                                detectDragGestures { change, dragAmount ->
                                                    change.consume()
                                                    val newX = (linkXPercent + dragAmount.x / parentW.toPx()).coerceIn(0f, 1f - linkWidthPercent)
                                                    val newY = (linkYPercent + dragAmount.y / parentH.toPx()).coerceIn(0f, 1f - linkHeightPercent)
                                                    onXChange(newX)
                                                    onYChange(newY)
                                                }
                                            }
                                            .testTag("hyperlink_draggable_box"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "🔗 Drag to Reposition",
                                            color = Color.White,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.background(Color(0x99000000), RoundedCornerShape(2.dp)).padding(horizontal = 4.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Link Settings & Add Button
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Configure Hyperlink for Page ${currentPage + 1}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(12.dp))

                        OutlinedTextField(
                            value = inputUrl,
                            onValueChange = onUrlChange,
                            label = { Text("Destination URL") },
                            placeholder = { Text("https://example.com") },
                            leadingIcon = { Icon(Icons.Default.Link, contentDescription = null) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("hyperlink_url_input")
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Width: ${(linkWidthPercent * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                                Slider(
                                    value = linkWidthPercent,
                                    onValueChange = { onWidthChange(it) },
                                    valueRange = 0.1f..0.95f
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Height: ${(linkHeightPercent * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                                Slider(
                                    value = linkHeightPercent,
                                    onValueChange = { onHeightChange(it) },
                                    valueRange = 0.03f..0.4f
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Button(
                            onClick = onAddLink,
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("add_hyperlink_to_page_button"),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7))
                        ) {
                            Icon(Icons.Default.AddLink, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Add Hyperlink to Page ${currentPage + 1}")
                        }
                    }
                }
            }

            // Existing added links
            if (hyperlinks.isNotEmpty()) {
                item {
                    Text("Added Hyperlinks (${hyperlinks.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }

                items(hyperlinks, key = { it.id }) { hl ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier.size(32.dp).background(AccentEmerald.copy(alpha = 0.15f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("P${hl.pageIndex + 1}", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = AccentEmerald)
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(hl.url, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                Text("Position: X ${(hl.xPercent * 100).toInt()}% • Y ${(hl.yPercent * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { onRemoveLink(hl.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Remove", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Mode 2: Make Image Clickable Interface
 */
@Composable
private fun MakeImageClickableContent(
    clickableImages: List<ClickableImageItem>,
    onPickImages: () -> Unit,
    onUrlChange: (id: String, newUrl: String) -> Unit,
    onRemove: (id: String) -> Unit,
    onMoveUp: (index: Int) -> Unit,
    onMoveDown: (index: Int) -> Unit,
    onClearAll: () -> Unit,
    onCreatePdf: () -> Unit
) {
    if (clickableImages.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(80.dp)
                        .background(MaterialTheme.appTokens.primary.copy(alpha = 0.15f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Image,
                        contentDescription = null,
                        tint = MaterialTheme.appTokens.primary,
                        modifier = Modifier.size(40.dp)
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "Make Image Clickable",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Transform images into interactive PDF links. When opened in any PDF reader, tapping anywhere on the image opens your specified website URL.\n\n" +
                            "• Real PDF URI link annotations\n" +
                            "• Multiple clickable images supported\n" +
                            "• Automatic size check under 15 MB limit",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp)
                )
                Spacer(modifier = Modifier.height(24.dp))
                Button(
                    onClick = onPickImages,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.appTokens.primary,
                        contentColor = MaterialTheme.appTokens.onPrimary
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("select_images_for_clickable_pdf_button")
                ) {
                    Icon(Icons.Default.PhotoLibrary, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Select Images to Make Clickable")
                }
            }
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header summary & Actions
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "${clickableImages.size} Clickable Image(s)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Max 15 MB Final PDF limit enforced",
                                style = MaterialTheme.typography.labelSmall,
                                color = AccentEmerald,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = onPickImages,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Add More", fontSize = 12.sp)
                            }
                            IconButton(onClick = onClearAll) {
                                Icon(Icons.Default.DeleteSweep, contentDescription = "Clear All", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }

            // Clickable Image Cards List
            itemsIndexed(clickableImages, key = { _, item -> item.id }) { index, item ->
                ClickableImageCard(
                    item = item,
                    index = index,
                    total = clickableImages.size,
                    onUrlChange = { onUrlChange(item.id, it) },
                    onRemove = { onRemove(item.id) },
                    onMoveUp = { onMoveUp(index) },
                    onMoveDown = { onMoveDown(index) }
                )
            }

            // Generate Button
            item {
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = onCreatePdf,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("create_clickable_image_pdf_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.appTokens.primary,
                        contentColor = MaterialTheme.appTokens.onPrimary
                    )
                ) {
                    Icon(imageVector = Icons.Default.PictureAsPdf, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Create Clickable Image PDF (${clickableImages.size} Page(s))",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun ClickableImageCard(
    item: ClickableImageItem,
    index: Int,
    total: Int,
    onUrlChange: (String) -> Unit,
    onRemove: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit
) {
    val isUrlValid = PdfUtils.isValidUrl(item.url)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("clickable_image_card_$index"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(12.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            // Header with badge and move arrows
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = MaterialTheme.appTokens.primary,
                    contentColor = MaterialTheme.appTokens.onPrimary,
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = "Image ${index + 1}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (index > 0) {
                        IconButton(
                            onClick = onMoveUp,
                            modifier = Modifier.size(28.dp).testTag("clickable_move_up_$index")
                        ) {
                            Icon(Icons.Default.ArrowUpward, contentDescription = "Move Earlier", modifier = Modifier.size(16.dp))
                        }
                    }
                    if (index < total - 1) {
                        IconButton(
                            onClick = onMoveDown,
                            modifier = Modifier.size(28.dp).testTag("clickable_move_down_$index")
                        ) {
                            Icon(Icons.Default.ArrowDownward, contentDescription = "Move Later", modifier = Modifier.size(16.dp))
                        }
                    }
                    IconButton(
                        onClick = onRemove,
                        modifier = Modifier.size(28.dp).testTag("clickable_remove_$index")
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = "Remove", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Thumbnail and Metadata Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF2C2C2C)),
                    contentAlignment = Alignment.Center
                ) {
                    FastThumbnail(
                        uri = item.uri,
                        contentDescription = item.name,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Size: ${FileUtils.formatFileSize(item.sizeBytes)} • Entire image clickable",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Website URL input
            OutlinedTextField(
                value = item.url,
                onValueChange = onUrlChange,
                label = { Text("Website URL") },
                placeholder = { Text("https://example.com") },
                leadingIcon = { Icon(Icons.Default.Link, contentDescription = null) },
                trailingIcon = {
                    if (isUrlValid) {
                        Icon(Icons.Default.CheckCircle, contentDescription = "Valid URL", tint = AccentEmerald)
                    } else if (item.url.isNotBlank() && item.url != "https://") {
                        Icon(Icons.Default.ErrorOutline, contentDescription = "Invalid URL", tint = MaterialTheme.colorScheme.error)
                    }
                },
                isError = item.url.isNotBlank() && item.url != "https://" && !isUrlValid,
                supportingText = {
                    if (item.url.isNotBlank() && item.url != "https://" && !isUrlValid) {
                        Text("Enter a valid URL starting with https:// or domain", color = MaterialTheme.colorScheme.error)
                    } else {
                        Text("Tapping anywhere on this image will open this URL", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("clickable_image_url_input_$index")
            )
        }
    }
}
