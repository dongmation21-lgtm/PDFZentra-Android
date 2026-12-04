package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.FormatStrikethrough
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.Highlight
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.EditorElement
import com.example.model.EditorElementType
import com.example.model.EditorShapeType
import com.example.model.EditorTool
import com.example.model.PointF2D
import com.example.ui.theme.AccentEmerald
import com.example.ui.theme.appTokens
import com.example.viewmodel.PdfToolViewModel
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfEditorScreen(viewModel: PdfToolViewModel) {
    val tokens = MaterialTheme.appTokens

    val sourceUri by viewModel.editorSourceUri.collectAsState()
    val workingFile by viewModel.editorWorkingFile.collectAsState()
    val pdfName by viewModel.editorPdfName.collectAsState()
    val pages by viewModel.editorPages.collectAsState()
    val currentPageIndex by viewModel.editorCurrentPageIndex.collectAsState()
    val activeTool by viewModel.editorActiveTool.collectAsState()
    val elements by viewModel.editorElements.collectAsState()
    val selectedElement by viewModel.editorSelectedElement.collectAsState()
    val undoStack by viewModel.editorUndoStack.collectAsState()
    val redoStack by viewModel.editorRedoStack.collectAsState()
    val currentPageBitmap by viewModel.editorCurrentPageBitmap.collectAsState()
    val isEncrypted by viewModel.editorIsEncrypted.collectAsState()
    val customFilename by viewModel.editorCustomFilename.collectAsState()
    val zoomScale by viewModel.editorZoomScale.collectAsState()

    // Tool configuration state for new objects / strokes
    var toolColorArgb by remember { mutableStateOf(0xFF000000L) }
    var toolFillColorArgb by remember { mutableStateOf<Long?>(null) }
    var toolStrokeWidthPt by remember { mutableFloatStateOf(3f) }
    var toolOpacity by remember { mutableFloatStateOf(1.0f) }
    var toolShapeType by remember { mutableStateOf(EditorShapeType.RECTANGLE) }
    var focusTextSignal by remember { mutableIntStateOf(0) }

    var passwordInput by remember(sourceUri, isEncrypted) { mutableStateOf("") }
    var pendingHyperlinkCoords by remember { mutableStateOf<PointF2D?>(null) }
    var hyperlinkUrlInput by remember { mutableStateOf("https://") }
    var showLayersPagesSheet by remember { mutableStateOf(false) }
    var showFilenameDialog by remember { mutableStateOf(false) }

    BackHandler {
        if (selectedElement != null) {
            viewModel.setEditorSelectedElement(null)
        } else {
            if (workingFile != null) {
                viewModel.clearEditorSession()
            }
            viewModel.navigateBack()
        }
    }

    val pdfPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.selectPdfForEditor(uri)
        }
    }

    val imageInsertLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.insertImageEditorElement(uri)
        }
    }

    val newImagePageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.insertImageEditorPage(uri, currentPageIndex + 1)
        }
    }

    val activePages = remember(pages) { pages.filter { !it.isDeleted } }
    val totalActivePages = activePages.size
    val activePageItem = activePages.getOrNull(currentPageIndex)
    val activePageElements = remember(elements, activePageItem, currentPageIndex) {
        if (activePageItem == null) {
            emptyList()
        } else {
            elements.filter { elem ->
                if (elem.pageId.isNotBlank()) {
                    elem.pageId == activePageItem.pageId
                } else {
                    !activePageItem.isNewlyInserted && elem.pageIndex == activePageItem.pageIndex
                }
            }
        }
    }

    Scaffold(
        containerColor = tokens.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "PDF Editor",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = tokens.textPrimary
                        )
                        Text(
                            text = if (workingFile != null && !isEncrypted) {
                                pdfName
                            } else {
                                "Edit Text, Images, Draw & Pages"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (workingFile != null) tokens.secondary else tokens.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (workingFile != null) viewModel.clearEditorSession()
                            viewModel.navigateBack()
                        },
                        modifier = Modifier.testTag("pdf_editor_back_button")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = tokens.textPrimary
                        )
                    }
                },
                actions = {
                    if (workingFile != null && !isEncrypted) {
                        IconButton(
                            onClick = { viewModel.undoEditorAction() },
                            enabled = undoStack.isNotEmpty(),
                            modifier = Modifier.testTag("pdf_editor_undo_button")
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.Undo,
                                contentDescription = "Undo",
                                tint = if (undoStack.isNotEmpty()) tokens.textPrimary else tokens.textMuted.copy(alpha = 0.4f)
                            )
                        }

                        IconButton(
                            onClick = { viewModel.redoEditorAction() },
                            enabled = redoStack.isNotEmpty(),
                            modifier = Modifier.testTag("pdf_editor_redo_button")
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.Redo,
                                contentDescription = "Redo",
                                tint = if (redoStack.isNotEmpty()) tokens.textPrimary else tokens.textMuted.copy(alpha = 0.4f)
                            )
                        }

                        IconButton(
                            onClick = { showLayersPagesSheet = true },
                            modifier = Modifier.testTag("pdf_editor_page_manager_button")
                        ) {
                            Icon(
                                Icons.Default.Layers,
                                contentDescription = "Layers & Pages",
                                tint = tokens.secondary
                            )
                        }

                        IconButton(
                            onClick = { showFilenameDialog = true },
                            modifier = Modifier.testTag("pdf_editor_save_button")
                        ) {
                            Icon(
                                Icons.Default.Save,
                                contentDescription = "Save PDF",
                                tint = AccentEmerald
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = tokens.surface)
            )
        },
        bottomBar = {
            if (workingFile != null && !isEncrypted) {
                Surface(
                    color = tokens.surface,
                    tonalElevation = 8.dp,
                    shadowElevation = 10.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        HorizontalDivider(color = tokens.border)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            EditorTool.values().forEach { tool ->
                                val isSelected = activeTool == tool
                                EditorToolBarButton(
                                    tool = tool,
                                    isSelected = isSelected,
                                    onClick = {
                                        viewModel.setEditorActiveTool(tool)
                                        when (tool) {
                                            EditorTool.IMAGE -> {
                                                imageInsertLauncher.launch(
                                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                                )
                                            }
                                            EditorTool.HIGHLIGHT -> {
                                                if (toolColorArgb == 0xFF000000L) toolColorArgb = 0xFFFACC15L
                                                if (toolOpacity > 0.75f) toolOpacity = 0.42f
                                            }
                                            EditorTool.STRIKETHROUGH -> {
                                                if (toolColorArgb == 0xFFFACC15L) toolColorArgb = 0xFFEF4444L
                                                toolOpacity = 1.0f
                                            }
                                            EditorTool.DRAW, EditorTool.SHAPE, EditorTool.UNDERLINE, EditorTool.TEXT -> {
                                                if (toolColorArgb == 0xFFFACC15L) toolColorArgb = 0xFF000000L
                                                if (toolOpacity < 0.8f) toolOpacity = 1.0f
                                            }
                                            else -> Unit
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        if (workingFile == null || isEncrypted) {
            // Empty / File-Pick State
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .size(88.dp)
                            .background(tokens.primary.copy(alpha = 0.16f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.EditNote,
                            contentDescription = null,
                            tint = tokens.secondary,
                            modifier = Modifier.size(46.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    Text(
                        text = "PDFZentra Studio Editor",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = tokens.textPrimary
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = "Tap anywhere to place styled text, import crisp images, draw freehand ink, annotate with transparent highlights, add shapes or clickable links, and manage page order.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.textSecondary,
                        lineHeight = 22.sp
                    )

                    Spacer(modifier = Modifier.height(20.dp))

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
                        border = BorderStroke(1.dp, tokens.border),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            EditorFeatureBullet(Icons.Default.TouchApp, "Select, drag, resize & rotate any object cleanly inside page bounds")
                            EditorFeatureBullet(Icons.Default.TextFields, "Live styled text with bold, italic, underline, alignment & opacity")
                            EditorFeatureBullet(Icons.Default.Image, "High-resolution transparent & photo image embedding")
                            EditorFeatureBullet(Icons.Default.Layers, "Z-order object layers & full page rotate, duplicate, reorder")
                        }
                    }

                    Spacer(modifier = Modifier.height(26.dp))

                    Button(
                        onClick = { pdfPickerLauncher.launch(arrayOf("application/pdf")) },
                        colors = ButtonDefaults.buttonColors(containerColor = tokens.primary),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("select_pdf_for_editor_button")
                    ) {
                        Icon(Icons.Default.UploadFile, contentDescription = null, tint = Color.White)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Select PDF to Edit", fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }
            }
        } else {
            // Active Editor Workspace
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                // Compact Page & Zoom Strip
                Surface(
                    color = tokens.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Page Navigation
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    if (currentPageIndex > 0) viewModel.setEditorCurrentPage(currentPageIndex - 1)
                                },
                                enabled = currentPageIndex > 0,
                                modifier = Modifier.size(40.dp).testTag("editor_prev_page")
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                    contentDescription = "Previous Page",
                                    tint = if (currentPageIndex > 0) tokens.textPrimary else tokens.textMuted.copy(alpha = 0.4f)
                                )
                            }

                            Text(
                                text = "Page ${currentPageIndex + 1} / $totalActivePages",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = tokens.textPrimary
                            )

                            IconButton(
                                onClick = {
                                    if (currentPageIndex < totalActivePages - 1) viewModel.setEditorCurrentPage(currentPageIndex + 1)
                                },
                                enabled = currentPageIndex < totalActivePages - 1,
                                modifier = Modifier.size(40.dp).testTag("editor_next_page")
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = "Next Page",
                                    tint = if (currentPageIndex < totalActivePages - 1) tokens.textPrimary else tokens.textMuted.copy(alpha = 0.4f)
                                )
                            }
                        }

                        // Zoom Controls & Quick Page Rotate
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { viewModel.setEditorZoomScale(zoomScale - 0.5f) },
                                enabled = zoomScale > 1.05f,
                                modifier = Modifier.size(38.dp).testTag("editor_zoom_out")
                            ) {
                                Icon(
                                    Icons.Default.ZoomOut,
                                    contentDescription = "Zoom Out",
                                    tint = if (zoomScale > 1.05f) tokens.textPrimary else tokens.textMuted.copy(alpha = 0.4f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            Text(
                                text = "${(zoomScale * 100).roundToInt()}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = tokens.secondary,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { viewModel.setEditorZoomScale(1f) }
                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                                    .testTag("editor_zoom_reset")
                            )

                            IconButton(
                                onClick = { viewModel.setEditorZoomScale(zoomScale + 0.5f) },
                                enabled = zoomScale < 4.95f,
                                modifier = Modifier.size(38.dp).testTag("editor_zoom_in")
                            ) {
                                Icon(
                                    Icons.Default.ZoomIn,
                                    contentDescription = "Zoom In",
                                    tint = if (zoomScale < 4.95f) tokens.textPrimary else tokens.textMuted.copy(alpha = 0.4f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            IconButton(
                                onClick = { viewModel.rotateCurrentEditorPage(90) },
                                modifier = Modifier.size(38.dp).testTag("editor_rotate_page")
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.RotateRight,
                                    contentDescription = "Rotate Page 90°",
                                    tint = AccentEmerald,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                // Canvas Workspace + Floating Contextual Quick-Bar Dock
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    PdfEditorCanvas(
                        pageBitmap = currentPageBitmap,
                        activePageItem = activePageItem,
                        activePageIndex = currentPageIndex,
                        pageElements = activePageElements,
                        selectedElement = selectedElement,
                        activeTool = activeTool,
                        toolColorArgb = toolColorArgb,
                        toolFillColorArgb = toolFillColorArgb,
                        toolStrokeWidthPt = toolStrokeWidthPt,
                        toolOpacity = toolOpacity,
                        toolShapeType = toolShapeType,
                        zoomScale = zoomScale,
                        onZoomScaleChange = { viewModel.setEditorZoomScale(it) },
                        onSelectElement = { viewModel.setEditorSelectedElement(it) },
                        onAddElement = { elem, selectAfter ->
                            viewModel.addEditorElement(elem, selectAfterAdd = selectAfter)
                        },
                        onUpdateElementLive = { viewModel.updateEditorElementLive(it) },
                        onCommitElementChange = { before, after ->
                            viewModel.commitEditorElementChange(before, after)
                        },
                        onRequestHyperlinkAt = { tapPt ->
                            pendingHyperlinkCoords = tapPt
                            hyperlinkUrlInput = "https://"
                        },
                        onTextPlaced = {
                            focusTextSignal += 1
                        },
                        modifier = Modifier.fillMaxSize()
                    )

                    EditorFloatingContextualDock(
                        selectedElement = selectedElement,
                        activeTool = activeTool,
                        toolColorArgb = toolColorArgb,
                        onToolColorChange = { toolColorArgb = it },
                        toolFillColorArgb = toolFillColorArgb,
                        onToolFillColorChange = { toolFillColorArgb = it },
                        toolStrokeWidthPt = toolStrokeWidthPt,
                        onToolStrokeWidthChange = { toolStrokeWidthPt = it },
                        toolOpacity = toolOpacity,
                        onToolOpacityChange = { toolOpacity = it },
                        toolShapeType = toolShapeType,
                        onToolShapeTypeChange = { toolShapeType = it },
                        focusTextSignal = focusTextSignal,
                        onModifyElement = { before, after -> viewModel.modifyEditorElement(before, after) },
                        onUpdateElementLive = { viewModel.updateEditorElementLive(it) },
                        onCommitElementChange = { before, after -> viewModel.commitEditorElementChange(before, after) },
                        onDuplicateElement = { viewModel.duplicateEditorElement(it) },
                        onRemoveElement = { viewModel.removeEditorElement(it) },
                        onBringForward = { viewModel.moveEditorElementLayer(it, +1) },
                        onSendBackward = { viewModel.moveEditorElementLayer(it, -1) },
                        onToggleLock = { viewModel.toggleEditorElementLock(it) },
                        onDeselect = { viewModel.setEditorSelectedElement(null) },
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }
            }
        }
    }

    // Encrypted PDF Unlock Dialog
    if (isEncrypted && sourceUri != null) {
        AlertDialog(
            onDismissRequest = { viewModel.clearEditorSession() },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Lock, contentDescription = null, tint = tokens.primary)
                    Text("Protected PDF")
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Enter the document password to open \"$pdfName\" in the editor.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = passwordInput,
                        onValueChange = { passwordInput = it },
                        label = { Text("PDF Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        sourceUri?.let { uri ->
                            viewModel.selectPdfForEditor(uri, passwordInput)
                        }
                    },
                    enabled = passwordInput.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = tokens.primary)
                ) {
                    Text("Unlock & Open")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.clearEditorSession() }) { Text("Cancel") }
            }
        )
    }

    // Hyperlink Placement URL Prompt
    val linkCoords = pendingHyperlinkCoords
    if (linkCoords != null && activePageItem != null) {
        AlertDialog(
            onDismissRequest = { pendingHyperlinkCoords = null },
            title = { Text("Add Hyperlink") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Enter target web or email URL for this clickable link region:", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = hyperlinkUrlInput,
                        onValueChange = { hyperlinkUrlInput = it },
                        label = { Text("URL (e.g. https://example.com)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("editor_hyperlink_dialog_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = hyperlinkUrlInput.trim()
                        if (trimmed.isNotBlank()) {
                            val w = 0.34f
                            val h = 0.05f
                            viewModel.addEditorElement(
                                EditorElement(
                                    pageIndex = currentPageIndex,
                                    pageId = activePageItem.pageId,
                                    type = EditorElementType.HYPERLINK,
                                    normX = linkCoords.x.coerceIn(0f, 1f - w),
                                    normY = linkCoords.y.coerceIn(0f, 1f - h),
                                    normWidth = w,
                                    normHeight = h,
                                    targetUrl = trimmed
                                ),
                                selectAfterAdd = true
                            )
                            viewModel.setEditorActiveTool(EditorTool.SELECT)
                        }
                        pendingHyperlinkCoords = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = tokens.primary)
                ) {
                    Text("Embed Link")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingHyperlinkCoords = null }) { Text("Cancel") }
            }
        )
    }

    // Unified Layers & Pages Modal Sheet
    if (showLayersPagesSheet) {
        EditorLayersAndPagesSheet(
            currentPageIndex = currentPageIndex,
            activePages = activePages,
            allElements = elements,
            pageElements = activePageElements,
            selectedElement = selectedElement,
            onDismiss = { showLayersPagesSheet = false },
            onSelectElement = { elem ->
                viewModel.setEditorSelectedElement(elem)
                viewModel.setEditorActiveTool(EditorTool.SELECT)
            },
            onBringForward = { id -> viewModel.moveEditorElementLayer(id, +1) },
            onSendBackward = { id -> viewModel.moveEditorElementLayer(id, -1) },
            onToggleVisibility = { id -> viewModel.toggleEditorElementVisibility(id) },
            onToggleLock = { id -> viewModel.toggleEditorElementLock(id) },
            onDeleteElement = { elem -> viewModel.removeEditorElement(elem) },
            onSelectPage = { idx -> viewModel.setEditorCurrentPage(idx) },
            onInsertBlankPage = { viewModel.insertBlankEditorPage(currentPageIndex + 1) },
            onInsertImagePage = {
                newImagePageLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onDuplicatePage = { idx -> viewModel.duplicateEditorPageAt(idx) },
            onRotatePage = { idx -> viewModel.rotateEditorPageAt(idx, 90) },
            onMovePage = { from, to -> viewModel.moveEditorPage(from, to) },
            onDeletePage = { idx -> viewModel.deleteEditorPageAt(idx) }
        )
    }

    // Export / Save Filename Dialog
    if (showFilenameDialog) {
        var outFilename by remember(customFilename) { mutableStateOf(customFilename) }
        AlertDialog(
            onDismissRequest = { showFilenameDialog = false },
            title = { Text("Save Edited PDF") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Exports a new PDF with all text, images, vectors, opacity, and clickable links baked in. Your original PDF stays untouched.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = outFilename,
                        onValueChange = {
                            outFilename = it
                            viewModel.setEditorCustomFilename(it)
                        },
                        label = { Text("Output Filename") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("editor_filename_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showFilenameDialog = false
                        viewModel.saveEditedPdf()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentEmerald),
                    modifier = Modifier.testTag("confirm_save_edited_pdf_button")
                ) {
                    Text("Save as PDF", color = Color.Black, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showFilenameDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun EditorToolBarButton(
    tool: EditorTool,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val tokens = MaterialTheme.appTokens
    val icon = when (tool) {
        EditorTool.VIEW -> Icons.Default.PanTool
        EditorTool.SELECT -> Icons.Default.TouchApp
        EditorTool.TEXT -> Icons.Default.TextFields
        EditorTool.IMAGE -> Icons.Default.AddPhotoAlternate
        EditorTool.DRAW -> Icons.Default.Edit
        EditorTool.HIGHLIGHT -> Icons.Default.Highlight
        EditorTool.UNDERLINE -> Icons.Default.FormatUnderlined
        EditorTool.STRIKETHROUGH -> Icons.Default.FormatStrikethrough
        EditorTool.SHAPE -> Icons.Default.Category
        EditorTool.WHITEOUT -> Icons.Default.Wallpaper
        EditorTool.HYPERLINK -> Icons.Default.Link
    }

    Surface(
        color = if (isSelected) tokens.primary else tokens.cardBackground,
        contentColor = if (isSelected) Color.White else tokens.textSecondary,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, if (isSelected) tokens.primary else tokens.border),
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag("editor_tool_${tool.name.lowercase()}")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = tool.label,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = tool.label,
                fontSize = 11.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun EditorFeatureBullet(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String
) {
    val tokens = MaterialTheme.appTokens
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = AccentEmerald, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = tokens.textSecondary
        )
    }
}
