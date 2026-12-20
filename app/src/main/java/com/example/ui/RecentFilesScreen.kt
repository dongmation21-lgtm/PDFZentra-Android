package com.example.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Deselect
import androidx.compose.material.icons.filled.Edit
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material3.FilledTonalButton
import com.example.model.RecentFileMeta
import com.example.model.ShareSourceOrigin
import com.example.ui.theme.appTokens
import com.example.util.FileUtils
import com.example.util.ThumbnailManager
import com.example.viewmodel.PdfToolViewModel
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class FileSortOption(val label: String) {
    NEWEST("Newest First"),
    OLDEST("Oldest First"),
    NAME("Name (A–Z)"),
    SIZE("Size (Largest)")
}

private enum class FileFilterOption(val label: String) {
    ALL("All Files"),
    PDF("PDF Documents"),
    DOCX("Word (.docx)"),
    ZIP("ZIP Archives")
}

@Composable
fun RecentFilesScreen(
    viewModel: PdfToolViewModel,
    recentFiles: List<File>,
    onExploreTools: () -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    gridState: LazyGridState = rememberLazyGridState()
) {
    val context = LocalContext.current
    val tokens = MaterialTheme.appTokens
    val isDeletingRecent by viewModel.isDeletingRecentFiles.collectAsStateWithLifecycle()
    val recentFileMetadata by viewModel.recentFileMetadata.collectAsStateWithLifecycle()

    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf(FileFilterOption.ALL) }
    var selectedSort by remember { mutableStateOf(FileSortOption.NEWEST) }
    var isGridView by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }

    var fileToDelete by remember { mutableStateOf<File?>(null) }
    var fileToRename by remember { mutableStateOf<File?>(null) }
    var renameInput by remember { mutableStateOf("") }
    var renameError by remember { mutableStateOf<String?>(null) }

    // Bulk Selection State
    var isSelectionMode by remember { mutableStateOf(false) }
    var selectedPaths by remember { mutableStateOf(setOf<String>()) }
    var showBulkDeleteDialog by remember { mutableStateOf(false) }
    var bulkDeleteFeedback by remember { mutableStateOf<String?>(null) }
    var bulkDeleteErrorDetail by remember { mutableStateOf<String?>(null) }

    // Prune stale selections when recentFiles changes
    LaunchedEffect(recentFiles) {
        val validKeys = recentFiles.map { it.absolutePath }.toSet()
        val pruned = selectedPaths.intersect(validKeys)
        if (pruned != selectedPaths) {
            selectedPaths = pruned
        }
        if (recentFiles.isEmpty()) {
            isSelectionMode = false
            selectedPaths = emptySet()
        }
    }

    // Back button exits selection mode before switching tabs
    BackHandler(enabled = isSelectionMode) {
        isSelectionMode = false
        selectedPaths = emptySet()
    }

    // Filter and Sort using precomputed IO metadata to avoid main-thread stat() syscalls
    val filteredFiles = remember(recentFiles, recentFileMetadata, searchQuery, selectedFilter, selectedSort) {
        val trimmedQuery = searchQuery.trim()
        var list = if (trimmedQuery.isEmpty() && selectedFilter == FileFilterOption.ALL) {
            recentFiles
        } else {
            recentFiles.filter { f ->
                val matchesQuery = trimmedQuery.isEmpty() || f.name.contains(trimmedQuery, ignoreCase = true)
                val matchesFilter = when (selectedFilter) {
                    FileFilterOption.ALL -> true
                    FileFilterOption.PDF -> f.name.endsWith(".pdf", ignoreCase = true)
                    FileFilterOption.DOCX -> f.name.endsWith(".docx", ignoreCase = true)
                    FileFilterOption.ZIP -> f.name.endsWith(".zip", ignoreCase = true)
                }
                matchesQuery && matchesFilter
            }
        }
        list = when (selectedSort) {
            FileSortOption.NEWEST -> list.sortedByDescending {
                recentFileMetadata[it.absolutePath]?.lastModified ?: it.lastModified()
            }
            FileSortOption.OLDEST -> list.sortedBy {
                recentFileMetadata[it.absolutePath]?.lastModified ?: it.lastModified()
            }
            FileSortOption.NAME -> list.sortedBy { it.name.lowercase() }
            FileSortOption.SIZE -> list.sortedByDescending {
                recentFileMetadata[it.absolutePath]?.sizeBytes ?: it.length()
            }
        }
        list
    }

    val filteredKeys = remember(filteredFiles) {
        filteredFiles.map { it.absolutePath }.toSet()
    }
    val selectedCount = selectedPaths.size
    val allFilteredSelected = filteredKeys.isNotEmpty() && filteredKeys.all { it in selectedPaths }
    val selectedFilesForDeletion = remember(recentFiles, selectedPaths) {
        recentFiles.filter { it.absolutePath in selectedPaths }
    }

    val toggleFileSelection: (File) -> Unit = { file ->
        val key = file.absolutePath
        selectedPaths = if (key in selectedPaths) {
            selectedPaths - key
        } else {
            selectedPaths + key
        }
    }

    val enterSelectionWithFile: (File) -> Unit = { file ->
        isSelectionMode = true
        selectedPaths = selectedPaths + file.absolutePath
        bulkDeleteFeedback = null
    }

    Column(
        modifier = modifier.fillMaxSize()
    ) {
        // Top Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Recent Files",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = tokens.textPrimary
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Your generated and processed documents.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.textSecondary
                )
            }

            if (filteredFiles.isNotEmpty() && !isSelectionMode) {
                Spacer(modifier = Modifier.width(8.dp))
                OutlinedButton(
                    onClick = {
                        isSelectionMode = true
                        selectedPaths = emptySet()
                        bulkDeleteFeedback = null
                    },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, tokens.secondary),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = tokens.cardBackground,
                        contentColor = tokens.textPrimary
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("recent_select_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Checklist,
                        contentDescription = null,
                        tint = tokens.secondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Select",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // Search Bar
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search by filename...", color = tokens.textMuted) },
            leadingIcon = {
                Icon(Icons.Default.Search, contentDescription = null, tint = tokens.textSecondary)
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Default.Clear, contentDescription = "Clear search", tint = tokens.textSecondary)
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = tokens.cardBackground,
                unfocusedContainerColor = tokens.cardBackground,
                focusedBorderColor = tokens.secondary,
                unfocusedBorderColor = tokens.border
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .testTag("recent_search_input")
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Filters and View Mode Controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FileFilterOption.entries.forEach { filter ->
                    FilterChip(
                        selected = selectedFilter == filter,
                        onClick = { selectedFilter = filter },
                        label = {
                            Text(
                                text = filter.label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (selectedFilter == filter) FontWeight.Bold else FontWeight.Normal
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = tokens.primary,
                            selectedLabelColor = tokens.onPrimary,
                            containerColor = tokens.cardBackground,
                            labelColor = tokens.textSecondary
                        ),
                        border = BorderStroke(1.dp, if (selectedFilter == filter) tokens.secondary else tokens.border)
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                // Sort Menu
                Box {
                    IconButton(
                        onClick = { showSortMenu = true },
                        modifier = Modifier.testTag("recent_sort_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Sort,
                            contentDescription = "Sort",
                            tint = tokens.textSecondary
                        )
                    }
                    DropdownMenu(
                        expanded = showSortMenu,
                        onDismissRequest = { showSortMenu = false }
                    ) {
                        FileSortOption.entries.forEach { sort ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = sort.label,
                                        fontWeight = if (selectedSort == sort) FontWeight.Bold else FontWeight.Normal,
                                        color = if (selectedSort == sort) tokens.secondary else tokens.textPrimary
                                    )
                                },
                                onClick = {
                                    selectedSort = sort
                                    showSortMenu = false
                                }
                            )
                        }
                    }
                }

                // Grid / List toggle
                IconButton(
                    onClick = { isGridView = !isGridView },
                    modifier = Modifier.testTag("recent_view_toggle")
                ) {
                    Icon(
                        imageVector = if (isGridView) Icons.AutoMirrored.Filled.ViewList else Icons.Default.GridView,
                        contentDescription = "Toggle view",
                        tint = tokens.textSecondary
                    )
                }
            }
        }

        // Contextual Bulk Selection Action Bar
        if (isSelectionMode) {
            Spacer(modifier = Modifier.height(6.dp))
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .testTag("recent_selection_bar"),
                shape = RoundedCornerShape(14.dp),
                color = tokens.cardBackground,
                border = BorderStroke(1.dp, tokens.secondary)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            IconButton(
                                onClick = {
                                    isSelectionMode = false
                                    selectedPaths = emptySet()
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("recent_exit_selection_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Exit selection mode",
                                    tint = tokens.textPrimary
                                )
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "$selectedCount ${if (selectedCount == 1) "file" else "files"} selected",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = tokens.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("recent_selection_count")
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                selectedPaths = if (allFilteredSelected) {
                                    selectedPaths - filteredKeys
                                } else {
                                    selectedPaths + filteredKeys
                                }
                            },
                            enabled = filteredFiles.isNotEmpty() && !isDeletingRecent,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, tokens.secondary.copy(alpha = 0.75f)),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("recent_select_all_button")
                        ) {
                            Icon(
                                imageVector = if (allFilteredSelected) Icons.Default.Deselect else Icons.Default.SelectAll,
                                contentDescription = null,
                                tint = tokens.secondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (allFilteredSelected) "Deselect All" else "Select All",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = tokens.textPrimary
                            )
                        }
                    }

                    Button(
                        onClick = {
                            if (selectedFilesForDeletion.isNotEmpty() && !isDeletingRecent) {
                                showBulkDeleteDialog = true
                            }
                        },
                        enabled = selectedCount > 0 && !isDeletingRecent,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFEF4444),
                            contentColor = Color.White,
                            disabledContainerColor = Color(0xFFEF4444).copy(alpha = 0.25f),
                            disabledContentColor = Color.White.copy(alpha = 0.5f)
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("recent_delete_selected_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = when {
                                isDeletingRecent -> "Deleting..."
                                selectedCount > 0 -> "Delete Selected ($selectedCount)"
                                else -> "Delete Selected"
                            },
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Bulk delete status feedback banner
        if (bulkDeleteFeedback != null) {
            Spacer(modifier = Modifier.height(6.dp))
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .testTag("recent_bulk_delete_feedback"),
                shape = RoundedCornerShape(12.dp),
                color = tokens.surfaceVariant,
                border = BorderStroke(1.dp, tokens.secondary.copy(alpha = 0.6f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = bulkDeleteFeedback!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.textPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { bulkDeleteFeedback = null },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Clear,
                            contentDescription = "Dismiss status",
                            tint = tokens.textSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Content Area
        if (filteredFiles.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .background(tokens.border.copy(alpha = 0.35f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.FolderOpen,
                            contentDescription = null,
                            tint = tokens.textSecondary,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = if (searchQuery.isNotEmpty()) "No matching documents found." else "No files generated yet.",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = tokens.textPrimary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (searchQuery.isNotEmpty()) "Try searching for a different name." else "Convert photos, merge PDFs or scan documents to see your files here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.textSecondary
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                    Button(
                        onClick = onExploreTools,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tokens.primary,
                            contentColor = tokens.onPrimary
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("explore_tools_empty_button")
                    ) {
                        Text("Explore PDF Tools")
                    }
                }
            }
        } else if (isGridView) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                state = gridState,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag("recent_files_grid")
            ) {
                items(filteredFiles, key = { it.absolutePath }, contentType = { "recent_grid_card" }) { file ->
                    val isSelected = file.absolutePath in selectedPaths
                    RecentGridCard(
                        file = file,
                        meta = recentFileMetadata[file.absolutePath],
                        context = context,
                        isSelectionMode = isSelectionMode,
                        isSelected = isSelected,
                        onOpen = { openFile(context, file) },
                        onToggleSelect = { toggleFileSelection(file) },
                        onLongPress = { enterSelectionWithFile(file) },
                        onShare = { shareFile(context, file) },
                        onRename = {
                            fileToRename = file
                            renameInput = file.nameWithoutExtension
                            renameError = null
                        },
                        onDelete = { fileToDelete = file },
                        onShareToTool = {
                            viewModel.openShareToToolForFiles(
                                files = listOf(file),
                                displayNameOverride = file.name,
                                origin = ShareSourceOrigin.RECENT_GENERATIONS
                            )
                        }
                    )
                }
            }
        } else {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag("recent_files_list")
            ) {
                items(filteredFiles, key = { it.absolutePath }, contentType = { "recent_list_card" }) { file ->
                    val isSelected = file.absolutePath in selectedPaths
                    RecentListCard(
                        file = file,
                        meta = recentFileMetadata[file.absolutePath],
                        context = context,
                        isSelectionMode = isSelectionMode,
                        isSelected = isSelected,
                        onOpen = { openFile(context, file) },
                        onToggleSelect = { toggleFileSelection(file) },
                        onLongPress = { enterSelectionWithFile(file) },
                        onShare = { shareFile(context, file) },
                        onRename = {
                            fileToRename = file
                            renameInput = file.nameWithoutExtension
                            renameError = null
                        },
                        onDelete = { fileToDelete = file },
                        onShareToTool = {
                            viewModel.openShareToToolForFiles(
                                files = listOf(file),
                                displayNameOverride = file.name,
                                origin = ShareSourceOrigin.RECENT_GENERATIONS
                            )
                        }
                    )
                }
            }
        }
    }

    // Dialog: Bulk Delete confirmation
    if (showBulkDeleteDialog && selectedFilesForDeletion.isNotEmpty()) {
        val count = selectedFilesForDeletion.size
        AlertDialog(
            onDismissRequest = { if (!isDeletingRecent) showBulkDeleteDialog = false },
            title = {
                Text(
                    text = "Delete $count selected ${if (count == 1) "file" else "files"}?",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "This action will permanently delete these generated files.\n\nOriginal source photos and external files will remain untouched."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val targets = selectedFilesForDeletion
                        showBulkDeleteDialog = false
                        viewModel.deleteRecentFiles(targets) { result ->
                            val removedKeys = (result.deletedFiles + result.missingFiles)
                                .map { it.absolutePath }
                                .toSet()
                            selectedPaths = selectedPaths - removedKeys
                            if (!result.hasFailures) {
                                isSelectionMode = false
                                selectedPaths = emptySet()
                            } else {
                                bulkDeleteErrorDetail = result.message
                            }
                            bulkDeleteFeedback = result.message
                        }
                    },
                    enabled = !isDeletingRecent,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444)),
                    modifier = Modifier.testTag("confirm_bulk_delete_recent_button")
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showBulkDeleteDialog = false },
                    modifier = Modifier.testTag("cancel_bulk_delete_recent_button")
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    // Dialog: Bulk Delete Failure Summary
    if (bulkDeleteErrorDetail != null) {
        AlertDialog(
            onDismissRequest = { bulkDeleteErrorDetail = null },
            title = {
                Text(text = "Deletion Issue", fontWeight = FontWeight.Bold)
            },
            text = {
                Text(text = bulkDeleteErrorDetail!!)
            },
            confirmButton = {
                Button(
                    onClick = { bulkDeleteErrorDetail = null },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = tokens.primary,
                        contentColor = tokens.onPrimary
                    ),
                    modifier = Modifier.testTag("dismiss_bulk_delete_error_button")
                ) {
                    Text("OK")
                }
            }
        )
    }

    // Dialog: Individual Delete confirmation
    if (fileToDelete != null) {
        val target = fileToDelete!!
        AlertDialog(
            onDismissRequest = { fileToDelete = null },
            title = {
                Text(text = "Permanently Delete File?", fontWeight = FontWeight.Bold)
            },
            text = {
                Text(text = "Are you sure you want to permanently delete:\n\n${target.name}\n\nOriginal source files and photos will remain untouched.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteRecentFile(target)
                        fileToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444)),
                    modifier = Modifier.testTag("confirm_delete_recent_button")
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { fileToDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Dialog: Rename file
    if (fileToRename != null) {
        val target = fileToRename!!
        AlertDialog(
            onDismissRequest = { fileToRename = null },
            title = { Text(text = "Rename Document", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text(
                        text = "Enter a new filename for this document:",
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.textSecondary
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = renameInput,
                        onValueChange = {
                            renameInput = it
                            renameError = null
                        },
                        label = { Text("Filename") },
                        singleLine = true,
                        isError = renameError != null,
                        supportingText = renameError?.let { { Text(it, color = Color(0xFFEF4444)) } },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = tokens.secondary,
                            unfocusedBorderColor = tokens.border
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("rename_recent_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val input = renameInput.trim()
                        if (input.isBlank()) {
                            renameError = "Filename cannot be empty"
                            return@Button
                        }
                        viewModel.renameRecentFile(target, input) { success, msg ->
                            if (success) {
                                fileToRename = null
                            } else {
                                renameError = msg
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = tokens.primary,
                        contentColor = tokens.onPrimary
                    ),
                    modifier = Modifier.testTag("confirm_rename_recent_button")
                ) {
                    Text("Rename")
                }
            },
            dismissButton = {
                TextButton(onClick = { fileToRename = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

private fun mimeForRecentFile(file: File): String = when {
    file.name.endsWith(".docx", ignoreCase = true) ->
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    file.name.endsWith(".zip", ignoreCase = true) ->
        "application/zip"
    else -> "application/pdf"
}

private fun openFile(context: Context, file: File) {
    val mime = mimeForRecentFile(file)
    try {
        context.startActivity(FileUtils.getViewIntent(context, file, mime))
    } catch (_: Exception) {}
}

private fun shareFile(context: Context, file: File) {
    val mime = mimeForRecentFile(file)
    try {
        context.startActivity(FileUtils.getShareIntent(context, file, mime))
    } catch (_: Exception) {}
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentListCard(
    file: File,
    meta: RecentFileMeta?,
    context: Context,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onOpen: () -> Unit,
    onToggleSelect: () -> Unit,
    onLongPress: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onShareToTool: () -> Unit
) {
    val tokens = MaterialTheme.appTokens
    val appContext = remember(context) { context.applicationContext ?: context }
    val isDocx = file.name.endsWith(".docx", ignoreCase = true)
    val isZip = file.name.endsWith(".zip", ignoreCase = true)
    val lastModified = meta?.lastModified ?: remember(file.absolutePath) { file.lastModified() }
    var thumbnailBitmap by remember(file.absolutePath, lastModified) {
        mutableStateOf(
            if (!isDocx && !isZip) {
                ThumbnailManager.getCachedThumbnailForFile(file.absolutePath, lastModified)
            } else {
                null
            }
        )
    }

    LaunchedEffect(file.absolutePath, lastModified) {
        if (!isDocx && !isZip) {
            val current = thumbnailBitmap
            if (current == null || current.isRecycled) {
                thumbnailBitmap = ThumbnailManager.loadThumbnailForFile(appContext, file)
            }
        }
    }

    val dateStr = meta?.formattedDateTime ?: remember(file.absolutePath, lastModified) {
        SimpleDateFormat("MMM d, yyyy • h:mm a", Locale.getDefault()).format(Date(lastModified))
    }
    val sizeStr = meta?.formattedSize ?: remember(file.absolutePath, lastModified) {
        FileUtils.formatFileSize(file.length())
    }

    val cardBorder = if (isSelectionMode && isSelected) {
        BorderStroke(2.dp, tokens.secondary)
    } else {
        BorderStroke(1.dp, tokens.border)
    }
    val cardColor = if (isSelectionMode && isSelected) {
        tokens.surfaceVariant
    } else {
        tokens.cardBackground
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = { if (isSelectionMode) onToggleSelect() else onOpen() },
                onLongClick = { if (isSelectionMode) onToggleSelect() else onLongPress() }
            )
            .testTag("recent_list_card_${file.name}"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = cardColor),
        border = cardBorder
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isSelectionMode) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onToggleSelect() },
                    colors = CheckboxDefaults.colors(
                        checkedColor = tokens.secondary,
                        uncheckedColor = tokens.textSecondary,
                        checkmarkColor = tokens.onSecondary
                    ),
                    modifier = Modifier.testTag("recent_checkbox_${file.name}")
                )
                Spacer(modifier = Modifier.width(4.dp))
            }

            // Thumbnail / Icon
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(tokens.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                val bm = thumbnailBitmap
                if (bm != null && !bm.isRecycled) {
                    val imageBitmap = remember(bm) { bm.asImageBitmap() }
                    Image(
                        bitmap = imageBitmap,
                        contentDescription = "Thumbnail for ${file.name}",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Icon(
                        imageVector = when {
                            isZip -> Icons.Default.FolderZip
                            isDocx -> Icons.Default.Description
                            else -> Icons.Default.PictureAsPdf
                        },
                        contentDescription = null,
                        tint = when {
                            isZip -> Color(0xFFF59E0B)
                            isDocx -> tokens.secondary
                            else -> Color(0xFFEF4444)
                        },
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = file.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = tokens.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val badgeColor = when {
                        isZip -> Color(0xFFF59E0B)
                        isDocx -> tokens.secondary
                        else -> Color(0xFFEF4444)
                    }
                    Surface(
                        color = badgeColor.copy(alpha = 0.2f),
                        shape = RoundedCornerShape(4.dp)
                    ) {
                        Text(
                            text = when {
                                isZip -> "ZIP"
                                isDocx -> "DOCX"
                                else -> "PDF"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = badgeColor,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "$sizeStr • $dateStr",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (!isSelectionMode) {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (!isZip) {
                        IconButton(
                            onClick = onShareToTool,
                            modifier = Modifier
                                .size(28.dp)
                                .testTag("recent_list_share_to_tool_${file.name}")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = "Share to Tool",
                                tint = tokens.primary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    IconButton(onClick = onShare, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Share, contentDescription = "Share", tint = tokens.textSecondary, modifier = Modifier.size(16.dp))
                    }
                    IconButton(onClick = onRename, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Edit, contentDescription = "Rename", tint = tokens.textSecondary, modifier = Modifier.size(16.dp))
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier
                            .size(28.dp)
                            .testTag("recent_delete_single_${file.name}")
                    ) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = "Delete", tint = Color(0xFFEF4444), modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentGridCard(
    file: File,
    meta: RecentFileMeta?,
    context: Context,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onOpen: () -> Unit,
    onToggleSelect: () -> Unit,
    onLongPress: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onShareToTool: () -> Unit
) {
    val tokens = MaterialTheme.appTokens
    val appContext = remember(context) { context.applicationContext ?: context }
    val isDocx = file.name.endsWith(".docx", ignoreCase = true)
    val isZip = file.name.endsWith(".zip", ignoreCase = true)
    val lastModified = meta?.lastModified ?: remember(file.absolutePath) { file.lastModified() }
    var thumbnailBitmap by remember(file.absolutePath, lastModified) {
        mutableStateOf(
            if (!isDocx && !isZip) {
                ThumbnailManager.getCachedThumbnailForFile(file.absolutePath, lastModified)
            } else {
                null
            }
        )
    }

    LaunchedEffect(file.absolutePath, lastModified) {
        if (!isDocx && !isZip) {
            val current = thumbnailBitmap
            if (current == null || current.isRecycled) {
                thumbnailBitmap = ThumbnailManager.loadThumbnailForFile(appContext, file)
            }
        }
    }

    val sizeStr = meta?.formattedSize ?: remember(file.absolutePath, lastModified) {
        FileUtils.formatFileSize(file.length())
    }

    val cardBorder = if (isSelectionMode && isSelected) {
        BorderStroke(2.dp, tokens.secondary)
    } else {
        BorderStroke(1.dp, tokens.border)
    }
    val cardColor = if (isSelectionMode && isSelected) {
        tokens.surfaceVariant
    } else {
        tokens.cardBackground
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = { if (isSelectionMode) onToggleSelect() else onOpen() },
                onLongClick = { if (isSelectionMode) onToggleSelect() else onLongPress() }
            )
            .testTag("recent_grid_card_${file.name}"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = cardColor),
        border = cardBorder
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(100.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(tokens.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                val bm = thumbnailBitmap
                if (bm != null && !bm.isRecycled) {
                    val imageBitmap = remember(bm) { bm.asImageBitmap() }
                    Image(
                        bitmap = imageBitmap,
                        contentDescription = "Thumbnail for ${file.name}",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Icon(
                        imageVector = when {
                            isZip -> Icons.Default.FolderZip
                            isDocx -> Icons.Default.Description
                            else -> Icons.Default.PictureAsPdf
                        },
                        contentDescription = null,
                        tint = when {
                            isZip -> Color(0xFFF59E0B)
                            isDocx -> tokens.secondary
                            else -> Color(0xFFEF4444)
                        },
                        modifier = Modifier.size(32.dp)
                    )
                }

                if (isSelectionMode) {
                    Surface(
                        color = tokens.background.copy(alpha = 0.78f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                    ) {
                        Checkbox(
                            checked = isSelected,
                            onCheckedChange = { onToggleSelect() },
                            colors = CheckboxDefaults.colors(
                                checkedColor = tokens.secondary,
                                uncheckedColor = tokens.textSecondary,
                                checkmarkColor = tokens.onSecondary
                            ),
                            modifier = Modifier
                                .size(32.dp)
                                .testTag("recent_grid_checkbox_${file.name}")
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = file.name,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Bold,
                color = tokens.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(2.dp))

            Text(
                text = sizeStr,
                style = MaterialTheme.typography.labelSmall,
                color = tokens.secondary,
                fontWeight = FontWeight.SemiBold
            )

            Spacer(modifier = Modifier.height(6.dp))

            if (!isSelectionMode) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onShare, modifier = Modifier.size(26.dp)) {
                        Icon(Icons.Default.Share, contentDescription = "Share", tint = tokens.textSecondary, modifier = Modifier.size(14.dp))
                    }
                    IconButton(onClick = onRename, modifier = Modifier.size(26.dp)) {
                        Icon(Icons.Default.Edit, contentDescription = "Rename", tint = tokens.textSecondary, modifier = Modifier.size(14.dp))
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier
                            .size(26.dp)
                            .testTag("recent_grid_delete_single_${file.name}")
                    ) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = "Delete", tint = Color(0xFFEF4444), modifier = Modifier.size(14.dp))
                    }
                }
                if (!isZip) {
                    Spacer(modifier = Modifier.height(6.dp))
                    FilledTonalButton(
                        onClick = onShareToTool,
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("recent_grid_share_to_tool_${file.name}")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = null,
                            tint = tokens.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "Share to Tool",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            } else {
                Text(
                    text = if (isSelected) "Selected" else "Tap to select",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isSelected) tokens.secondary else tokens.textSecondary,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                )
            }
        }
    }
}

