package com.example.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Reorder
import androidx.compose.material.icons.filled.RotateLeft
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.OrganizePageItem
import com.example.ui.theme.AccentEmerald
import com.example.ui.theme.AccentIndigo
import com.example.ui.theme.appTokens
import com.example.util.FileUtils
import com.example.viewmodel.PdfToolViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfOrganizeScreen(viewModel: PdfToolViewModel) {
    val sourceUri by viewModel.organizeSourceUri.collectAsState()
    val pdfName by viewModel.organizePdfName.collectAsState()
    val pdfSize by viewModel.organizePdfSizeBytes.collectAsState()
    val pages by viewModel.organizePages.collectAsState()
    val thumbnails by viewModel.organizeThumbnails.collectAsState()
    val isEncrypted by viewModel.organizeIsEncrypted.collectAsState()
    val customFilename by viewModel.organizeCustomFilename.collectAsState()

    var showPasswordDialog by remember { mutableStateOf(false) }
    var passwordInput by remember { mutableStateOf("") }
    var showSaveFilenameDialog by remember { mutableStateOf(false) }
    var showExtractFilenameDialog by remember { mutableStateOf(false) }
    var pageToDeleteIndex by remember { mutableStateOf<Int?>(null) }
    var showDeleteSelectedDialog by remember { mutableStateOf(false) }

    val pdfPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let { viewModel.loadPdfForOrganize(it) }
    }

    if (isEncrypted && !showPasswordDialog) {
        showPasswordDialog = true
    }

    BackHandler {
        viewModel.clearOrganizeDocument()
        viewModel.navigateBack()
    }

    val selectedCount = pages.count { it.isSelected }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "PDF Organize",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        if (sourceUri != null && pdfName.isNotBlank()) {
                            Text(
                                text = "$pdfName • ${pages.size} page(s) (${FileUtils.formatFileSize(pdfSize)})",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else {
                            Text(
                                text = "Rearrange, rotate, and manage PDF pages",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            viewModel.clearOrganizeDocument()
                            viewModel.navigateBack()
                        },
                        modifier = Modifier.testTag("organize_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (sourceUri != null) {
                        IconButton(
                            onClick = { pdfPickerLauncher.launch(arrayOf("application/pdf")) },
                            modifier = Modifier.testTag("organize_change_pdf_button")
                        ) {
                            Icon(Icons.Default.UploadFile, contentDescription = "Change PDF")
                        }

                        IconButton(
                            onClick = { showSaveFilenameDialog = true },
                            modifier = Modifier.testTag("organize_save_top_button")
                        ) {
                            Icon(Icons.Default.Save, contentDescription = "Save PDF", tint = AccentEmerald)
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
                EmptyOrganizeState(
                    onSelectPdf = { pdfPickerLauncher.launch(arrayOf("application/pdf")) }
                )
            } else {
                ActiveOrganizeStudio(
                    pages = pages,
                    thumbnails = thumbnails,
                    selectedCount = selectedCount,
                    onMovePage = { idx, dir -> viewModel.moveOrganizePage(idx, dir) },
                    onRotatePage = { idx -> viewModel.rotateOrganizePage(idx, 90) },
                    onDeletePageRequest = { idx -> pageToDeleteIndex = idx },
                    onToggleSelect = { idx -> viewModel.toggleSelectOrganizePage(idx) },
                    onSelectAll = { select -> viewModel.selectAllOrganizePages(select) },
                    onRotateSelected = { viewModel.rotateSelectedOrganizePages(90) },
                    onDeleteSelectedRequest = { showDeleteSelectedDialog = true },
                    onExtractSelectedRequest = { showExtractFilenameDialog = true },
                    onSaveClicked = { showSaveFilenameDialog = true }
                )
            }
        }
    }

    // Password Unlock Dialog
    if (showPasswordDialog) {
        AlertDialog(
            onDismissRequest = {
                showPasswordDialog = false
                viewModel.clearOrganizeDocument()
            },
            icon = { Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.appTokens.primary) },
            title = { Text("Password Protected PDF") },
            text = {
                Column {
                    Text(
                        text = "This document is encrypted. Please enter the password to open and organize it.",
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
                            .testTag("organize_password_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val pw = passwordInput
                        showPasswordDialog = false
                        passwordInput = ""
                        sourceUri?.let { uri -> viewModel.loadPdfForOrganize(uri, pw) }
                    },
                    modifier = Modifier.testTag("organize_password_submit_button")
                ) {
                    Text("Unlock & Open")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showPasswordDialog = false
                        passwordInput = ""
                        viewModel.clearOrganizeDocument()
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
            title = { Text("Save Organized PDF") },
            text = {
                Column {
                    Text(
                        text = "A new organized PDF will be created with ${pages.size} page(s). Original file remains completely unchanged.",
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
                            .testTag("organize_output_filename_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSaveFilenameDialog = false
                        viewModel.saveOrganizedPdf(filenameState)
                    },
                    modifier = Modifier.testTag("organize_confirm_save_button")
                ) {
                    Text("Save Organized PDF")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveFilenameDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Extract Pages Filename Dialog
    if (showExtractFilenameDialog) {
        var extractFilenameState by remember {
            mutableStateOf(customFilename.substringBeforeLast(".pdf") + "_extracted.pdf")
        }
        AlertDialog(
            onDismissRequest = { showExtractFilenameDialog = false },
            title = { Text("Extract Selected Pages") },
            text = {
                Column {
                    Text(
                        text = "Save the $selectedCount selected page(s) into a separate new PDF document with original quality and dimensions preserved.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = extractFilenameState,
                        onValueChange = { extractFilenameState = it },
                        label = { Text("Output Filename") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("organize_extract_filename_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showExtractFilenameDialog = false
                        viewModel.extractSelectedPages(extractFilenameState)
                    },
                    modifier = Modifier.testTag("organize_confirm_extract_button")
                ) {
                    Text("Extract Pages")
                }
            },
            dismissButton = {
                TextButton(onClick = { showExtractFilenameDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Single Page Deletion Confirmation Dialog
    if (pageToDeleteIndex != null) {
        val targetIdx = pageToDeleteIndex!!
        val pageNum = targetIdx + 1
        AlertDialog(
            onDismissRequest = { pageToDeleteIndex = null },
            icon = { Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Delete Page $pageNum?") },
            text = {
                Text(
                    text = "Page $pageNum will be excluded from the new PDF.\nYour original file is never modified."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pageToDeleteIndex = null
                        viewModel.deleteOrganizePage(targetIdx)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("organize_confirm_delete_button")
                ) {
                    Text("Delete Page")
                }
            },
            dismissButton = {
                TextButton(onClick = { pageToDeleteIndex = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Delete Selected Pages Confirmation Dialog
    if (showDeleteSelectedDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteSelectedDialog = false },
            icon = { Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Delete $selectedCount Selected Page(s)?") },
            text = {
                Text(
                    text = "The $selectedCount selected page(s) will be excluded from the new PDF.\nYour original file is never modified."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteSelectedDialog = false
                        viewModel.deleteSelectedOrganizePages()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("organize_confirm_delete_selected_button")
                ) {
                    Text("Delete Selected")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteSelectedDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

// ==========================================
// Empty State
// ==========================================
@Composable
private fun EmptyOrganizeState(onSelectPdf: () -> Unit) {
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
                    color = AccentIndigo.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(24.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.GridView,
                contentDescription = null,
                tint = AccentIndigo,
                modifier = Modifier.size(52.dp)
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = "PDF Organize",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = "Rearrange, rotate, delete, or extract pages from any PDF document with intuitive page controls and zero rasterization.",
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
                OrganizeFeatureRow(
                    icon = Icons.Default.Reorder,
                    title = "Reorder Pages",
                    desc = "Easily change the order of pages with touch-friendly move controls."
                )
                Spacer(modifier = Modifier.height(12.dp))
                OrganizeFeatureRow(
                    icon = Icons.AutoMirrored.Filled.RotateRight,
                    title = "Rotate Pages (90° Increments)",
                    desc = "Rotate individual pages or select multiple pages for batch rotation."
                )
                Spacer(modifier = Modifier.height(12.dp))
                OrganizeFeatureRow(
                    icon = Icons.Default.DeleteOutline,
                    title = "Delete Unwanted Pages",
                    desc = "Remove obsolete or blank pages before saving your final document."
                )
                Spacer(modifier = Modifier.height(12.dp))
                OrganizeFeatureRow(
                    icon = Icons.AutoMirrored.Filled.DriveFileMove,
                    title = "Extract Selected Pages",
                    desc = "Extract specific pages into a brand new PDF while preserving quality."
                )
            }
        }

        Spacer(modifier = Modifier.height(32.dp))

        Button(
            onClick = onSelectPdf,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("organize_select_pdf_button"),
            colors = ButtonDefaults.buttonColors(containerColor = AccentIndigo),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(Icons.Default.UploadFile, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Select PDF to Organize", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun OrganizeFeatureRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    desc: String
) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = AccentIndigo,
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
// Active Studio: Grid of Pages & Actions
// ==========================================
@Composable
private fun ActiveOrganizeStudio(
    pages: List<OrganizePageItem>,
    thumbnails: Map<Int, android.graphics.Bitmap>,
    selectedCount: Int,
    onMovePage: (index: Int, direction: Int) -> Unit,
    onRotatePage: (index: Int) -> Unit,
    onDeletePageRequest: (index: Int) -> Unit,
    onToggleSelect: (index: Int) -> Unit,
    onSelectAll: (select: Boolean) -> Unit,
    onRotateSelected: () -> Unit,
    onDeleteSelectedRequest: () -> Unit,
    onExtractSelectedRequest: () -> Unit,
    onSaveClicked: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
    ) {
        // Multi-selection Action Toolbar (visible when pages are selected)
        AnimatedVisibility(visible = selectedCount > 0) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = AccentIndigo.copy(alpha = 0.1f),
                tonalElevation = 2.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "$selectedCount selected",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = AccentIndigo
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        // Rotate selected
                        OutlinedButton(
                            onClick = onRotateSelected,
                            modifier = Modifier.testTag("organize_rotate_selected_button"),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Rotate (90°)", fontSize = 12.sp)
                        }

                        // Extract selected
                        OutlinedButton(
                            onClick = onExtractSelectedRequest,
                            modifier = Modifier.testTag("organize_extract_selected_button"),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Extract", fontSize = 12.sp)
                        }

                        // Delete selected
                        OutlinedButton(
                            onClick = onDeleteSelectedRequest,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.testTag("organize_delete_selected_button"),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Delete", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // Selection Quick Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${pages.size} Pages Total",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = { onSelectAll(selectedCount != pages.size) },
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Text(if (selectedCount == pages.size) "Deselect All" else "Select All", fontSize = 13.sp)
                }
            }
        }

        // Grid of Page Cards
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 160.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .testTag("organize_pages_grid"),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            itemsIndexed(pages, key = { _, item -> item.id }) { index, item ->
                OrganizePageCard(
                    index = index,
                    total = pages.size,
                    item = item,
                    thumbnail = thumbnails[item.originalPageIndex],
                    onMoveLeft = { onMovePage(index, -1) },
                    onMoveRight = { onMovePage(index, 1) },
                    onRotate = { onRotatePage(index) },
                    onDelete = { onDeletePageRequest(index) },
                    onToggleSelect = { onToggleSelect(index) }
                )
            }
        }

        // Bottom Sticky Action Bar
        Surface(
            modifier = Modifier.fillMaxWidth(),
            tonalElevation = 6.dp,
            color = MaterialTheme.colorScheme.surface
        ) {
            Box(modifier = Modifier.padding(16.dp)) {
                Button(
                    onClick = onSaveClicked,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("organize_save_bottom_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = AccentIndigo),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Save, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Save Organized PDF (${pages.size} Pages)",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

// ==========================================
// Page Card Item
// ==========================================
@Composable
private fun OrganizePageCard(
    index: Int,
    total: Int,
    item: OrganizePageItem,
    thumbnail: android.graphics.Bitmap?,
    onMoveLeft: () -> Unit,
    onMoveRight: () -> Unit,
    onRotate: () -> Unit,
    onDelete: () -> Unit,
    onToggleSelect: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = if (item.isSelected) 2.dp else 1.dp,
                color = if (item.isSelected) AccentIndigo else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                shape = RoundedCornerShape(12.dp)
            )
            .testTag("organize_page_card_$index"),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (item.isSelected) AccentIndigo.copy(alpha = 0.05f) else MaterialTheme.colorScheme.surface
        )
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            // Header Row: Checkbox, Page Number Badge, Original Index
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = item.isSelected,
                        onCheckedChange = { onToggleSelect() },
                        modifier = Modifier.size(24.dp).testTag("organize_page_checkbox_$index")
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Page ${index + 1}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (item.rotationOffset != 0) {
                    Box(
                        modifier = Modifier
                            .background(AccentEmerald.copy(alpha = 0.15f), CircleShape)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "${item.rotationOffset}°",
                            style = MaterialTheme.typography.labelSmall,
                            color = AccentEmerald,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Thumbnail Preview Container
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.72f)
                    .background(Color(0xFFE2E8F0), RoundedCornerShape(8.dp))
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onToggleSelect() },
                contentAlignment = Alignment.Center
            ) {
                if (thumbnail != null) {
                    Image(
                        bitmap = thumbnail.asImageBitmap(),
                        contentDescription = "Page ${index + 1} Preview",
                        modifier = Modifier
                            .fillMaxSize()
                            .rotate(item.rotationOffset.toFloat()),
                        contentScale = ContentScale.Fit
                    )
                } else {
                    Text(
                        text = "Loading...",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.Gray
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Controls Row: Move Left, Move Right, Rotate, Delete
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Move Left / Up
                IconButton(
                    onClick = onMoveLeft,
                    enabled = index > 0,
                    modifier = Modifier.size(32.dp).testTag("organize_move_prev_$index")
                ) {
                    Icon(
                        imageVector = Icons.Default.ArrowUpward,
                        contentDescription = "Move Left",
                        modifier = Modifier.size(18.dp)
                    )
                }

                // Move Right / Down
                IconButton(
                    onClick = onMoveRight,
                    enabled = index < total - 1,
                    modifier = Modifier.size(32.dp).testTag("organize_move_next_$index")
                ) {
                    Icon(
                        imageVector = Icons.Default.ArrowDownward,
                        contentDescription = "Move Right",
                        modifier = Modifier.size(18.dp)
                    )
                }

                // Rotate 90°
                IconButton(
                    onClick = onRotate,
                    modifier = Modifier.size(32.dp).testTag("organize_rotate_$index")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.RotateRight,
                        contentDescription = "Rotate 90°",
                        modifier = Modifier.size(18.dp),
                        tint = AccentIndigo
                    )
                }

                // Delete Page
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(32.dp).testTag("organize_delete_$index")
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "Delete Page",
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}
