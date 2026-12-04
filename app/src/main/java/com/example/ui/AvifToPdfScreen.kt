package com.example.ui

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
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.model.AvifDimensionUnit
import com.example.model.AvifImagePlacement
import com.example.model.AvifMargin
import com.example.model.AvifPageSize
import com.example.model.AvifSourceDpi
import com.example.model.ImageItem
import com.example.ui.theme.AccentEmerald
import com.example.ui.theme.appTokens
import com.example.util.AvifToPdfEngine
import com.example.util.FastThumbnail
import com.example.util.FileUtils
import com.example.viewmodel.PdfToolViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AvifToPdfScreen(viewModel: PdfToolViewModel) {
    val images by viewModel.avifToPdfList.collectAsState()
    val settings by viewModel.avifPdfSettings.collectAsState()
    val progress by viewModel.progress.collectAsState()

    var showClearDialog by remember { mutableStateOf(false) }
    var showInfoDialog by remember { mutableStateOf(false) }
    var showOverwriteDialog by remember { mutableStateOf(false) }
    var pendingFileName by remember { mutableStateOf("") }
    var isSettingsExpanded by remember { mutableStateOf(true) }

    var customWidthInput by remember(settings.customWidth) {
        mutableStateOf(
            if (settings.customWidth % 1f == 0f) settings.customWidth.toInt().toString()
            else settings.customWidth.toString()
        )
    }
    var customHeightInput by remember(settings.customHeight) {
        mutableStateOf(
            if (settings.customHeight % 1f == 0f) settings.customHeight.toInt().toString()
            else settings.customHeight.toString()
        )
    }
    var customMarginInput by remember(settings.customMarginPt) {
        mutableStateOf(settings.customMarginPt.toInt().toString())
    }

    val tokens = MaterialTheme.appTokens
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    var draggedItemId by remember { mutableStateOf<String?>(null) }
    var dragDeltaY by remember { mutableFloatStateOf(0f) }
    val currentImages by rememberUpdatedState(images)

    BackHandler {
        viewModel.navigateBack()
    }

    val avifPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.addAvifImagesToPdfList(uris)
        }
    }

    fun launchAvifPicker() {
        avifPickerLauncher.launch(arrayOf("image/avif", "image/*", "application/octet-stream"))
    }

    val totalSizeBytes = remember(images) { images.sumOf { it.sizeBytes } }
    val totalSizeFormatted = remember(totalSizeBytes) { FileUtils.formatFileSize(totalSizeBytes) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "AVIF to PDF",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = tokens.textPrimary
                        )
                        Text(
                            text = if (images.isEmpty()) {
                                "Convert up to ${AvifToPdfEngine.MAX_AVIF_IMAGES} AVIF images"
                            } else {
                                "${images.size}/${AvifToPdfEngine.MAX_AVIF_IMAGES} selected • $totalSizeFormatted"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (images.isNotEmpty()) tokens.secondary else tokens.textSecondary
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = { viewModel.navigateBack() },
                        modifier = Modifier.testTag("avif_to_pdf_back_button")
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
                        modifier = Modifier.testTag("avif_info_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = "AVIF Conversion Info",
                            tint = tokens.textSecondary
                        )
                    }
                    if (images.isNotEmpty()) {
                        IconButton(
                            onClick = { showClearDialog = true },
                            modifier = Modifier.testTag("avif_clear_all_icon")
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteSweep,
                                contentDescription = "Clear All Images",
                                tint = Color(0xFFEF4444)
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = tokens.surface)
            )
        },
        bottomBar = {
            if (images.isNotEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    tonalElevation = 8.dp,
                    border = BorderStroke(1.dp, tokens.border.copy(alpha = 0.5f)),
                    color = tokens.surface
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Button(
                            onClick = {
                                val cleanName = FileUtils.sanitizeFileName(
                                    rawName = settings.outputFileName,
                                    defaultName = "AVIF_Converted.pdf"
                                )
                                if (viewModel.doesPdfFileNameExist(cleanName)) {
                                    pendingFileName = cleanName
                                    showOverwriteDialog = true
                                } else {
                                    viewModel.convertAvifImagesToPdf()
                                }
                            },
                            enabled = images.isNotEmpty() && !progress.isRunning,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("convert_avif_to_pdf_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = AccentEmerald),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.PictureAsPdf, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Convert ${images.size} AVIF to PDF",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (images.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding()
                        .padding(24.dp)
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(96.dp)
                            .background(tokens.primary.copy(alpha = 0.12f), RoundedCornerShape(24.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Collections,
                            contentDescription = null,
                            tint = tokens.primary,
                            modifier = Modifier.size(48.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(20.dp))
                    Text(
                        text = "Select AVIF Images",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = tokens.textPrimary
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Decode genuine .avif files sequentially and stream them into lossless PDFs with full transparency preservation, DPI-accurate physical sizing, and support for up to 700 images in a single session.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.textSecondary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(28.dp))
                    Button(
                        onClick = { launchAvifPicker() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("select_avif_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tokens.primary,
                            contentColor = tokens.onPrimary
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Select AVIF Images (Up to 700)",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp)
                ) {
                    // Counter + Add More + Clear All header
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = tokens.primary.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = "${images.size}/${AvifToPdfEngine.MAX_AVIF_IMAGES}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = tokens.primary,
                                modifier = Modifier
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                    .testTag("avif_selection_counter")
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedButton(
                                onClick = { launchAvifPicker() },
                                enabled = images.size < AvifToPdfEngine.MAX_AVIF_IMAGES,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("avif_add_more_button")
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Add More")
                            }
                            TextButton(
                                onClick = { showClearDialog = true },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("avif_clear_all_button")
                            ) {
                                Text("Clear All", color = Color(0xFFEF4444), fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .testTag("avif_main_list"),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 12.dp)
                    ) {
                        item(key = "settings_card") {
                            // Collapsible PDF Settings Panel
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 4.dp),
                                colors = CardDefaults.cardColors(containerColor = tokens.surfaceVariant),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, tokens.border.copy(alpha = 0.5f))
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                Icons.Default.Tune,
                                                contentDescription = null,
                                                tint = tokens.primary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Column {
                                                Text(
                                                    text = "PDF Output Settings",
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = tokens.textPrimary
                                                )
                                                Text(
                                                    text = "${settings.pageSize.label} • ${settings.placement.title} • ${settings.margin.title}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = tokens.textSecondary
                                                )
                                            }
                                        }
                                        IconButton(
                                            onClick = { isSettingsExpanded = !isSettingsExpanded },
                                            modifier = Modifier.testTag("avif_toggle_settings_button")
                                        ) {
                                            Icon(
                                                imageVector = if (isSettingsExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                                contentDescription = if (isSettingsExpanded) "Collapse Settings" else "Expand Settings",
                                                tint = tokens.textPrimary
                                            )
                                        }
                                    }

                                    AnimatedVisibility(
                                        visible = isSettingsExpanded,
                                        enter = expandVertically() + fadeIn(),
                                        exit = shrinkVertically() + fadeOut()
                                    ) {
                                        Column(modifier = Modifier.padding(top = 8.dp)) {
                                    HorizontalDivider(color = tokens.border.copy(alpha = 0.4f))
                                    Spacer(modifier = Modifier.height(10.dp))

                                    // 1. Page Size
                                    Text(
                                        text = "Page Size",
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
                                        AvifPageSize.values().forEach { sizeOpt ->
                                            FilterChip(
                                                selected = settings.pageSize == sizeOpt,
                                                onClick = { viewModel.setAvifPageSize(sizeOpt) },
                                                label = { Text(sizeOpt.label, fontSize = 12.sp) },
                                                modifier = Modifier.testTag("avif_pagesize_${sizeOpt.name.lowercase()}")
                                            )
                                        }
                                    }

                                    // Custom page dimensions row
                                    if (settings.pageSize == AvifPageSize.CUSTOM) {
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            OutlinedTextField(
                                                value = customWidthInput,
                                                onValueChange = { raw ->
                                                    customWidthInput = raw
                                                    raw.toFloatOrNull()?.let { w ->
                                                        if (w > 0f) {
                                                            viewModel.setAvifCustomPageSize(w, settings.customHeight, settings.customUnit)
                                                        }
                                                    }
                                                },
                                                label = { Text("Width") },
                                                singleLine = true,
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("avif_custom_width_input")
                                            )
                                            OutlinedTextField(
                                                value = customHeightInput,
                                                onValueChange = { raw ->
                                                    customHeightInput = raw
                                                    raw.toFloatOrNull()?.let { h ->
                                                        if (h > 0f) {
                                                            viewModel.setAvifCustomPageSize(settings.customWidth, h, settings.customUnit)
                                                        }
                                                    }
                                                },
                                                label = { Text("Height") },
                                                singleLine = true,
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("avif_custom_height_input")
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            AvifDimensionUnit.values().forEach { unitOpt ->
                                                FilterChip(
                                                    selected = settings.customUnit == unitOpt,
                                                    onClick = {
                                                        viewModel.setAvifCustomPageSize(settings.customWidth, settings.customHeight, unitOpt)
                                                    },
                                                    label = { Text(unitOpt.label, fontSize = 12.sp) }
                                                )
                                            }
                                        }
                                    }

                                    // Source DPI selector when Original Size or Original Dimensions placement is chosen
                                    if (settings.pageSize == AvifPageSize.ORIGINAL_IMAGE_SIZE ||
                                        settings.placement == AvifImagePlacement.ORIGINAL_DIMENSIONS
                                    ) {
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = "Physical DPI (when EXIF DPI absent)",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = tokens.textPrimary
                                        )
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            AvifSourceDpi.values().forEach { dpiOpt ->
                                                FilterChip(
                                                    selected = settings.sourceDpi == dpiOpt,
                                                    onClick = { viewModel.setAvifSourceDpi(dpiOpt) },
                                                    label = { Text(dpiOpt.label, fontSize = 11.sp) }
                                                )
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(8.dp))

                                    // 2. Image Placement
                                    Text(
                                        text = "Image Placement",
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
                                        AvifImagePlacement.values().forEach { placeOpt ->
                                            FilterChip(
                                                selected = settings.placement == placeOpt,
                                                onClick = { viewModel.setAvifPlacement(placeOpt) },
                                                label = { Text(placeOpt.title, fontSize = 12.sp) },
                                                modifier = Modifier.testTag("avif_placement_${placeOpt.name.lowercase()}")
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(8.dp))

                                    // 3. Margins
                                    Text(
                                        text = "Margins",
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
                                        AvifMargin.values().forEach { marginOpt ->
                                            FilterChip(
                                                selected = settings.margin == marginOpt,
                                                onClick = { viewModel.setAvifMargin(marginOpt) },
                                                label = { Text(marginOpt.title, fontSize = 12.sp) },
                                                modifier = Modifier.testTag("avif_margin_${marginOpt.name.lowercase()}")
                                            )
                                        }
                                    }

                                    if (settings.margin == AvifMargin.CUSTOM) {
                                        Spacer(modifier = Modifier.height(6.dp))
                                        OutlinedTextField(
                                            value = customMarginInput,
                                            onValueChange = { raw ->
                                                customMarginInput = raw
                                                raw.toFloatOrNull()?.let { pt ->
                                                    viewModel.setAvifCustomMarginPt(pt)
                                                }
                                            },
                                            label = { Text("Custom Margin (pt, 72 pt = 1 inch)") },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("avif_custom_margin_input")
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(10.dp))

                                    // 4. PDF Filename
                                    OutlinedTextField(
                                        value = settings.outputFileName,
                                        onValueChange = { viewModel.setAvifOutputFileName(it) },
                                        label = { Text("Output PDF Filename") },
                                        placeholder = { Text("AVIF_Converted.pdf") },
                                        singleLine = true,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("avif_filename_input")
                                    )
                                        }
                                    }
                                }
                            }
                        }

                        item(key = "reorder_hint") {
                            Text(
                                text = "Hold & drag handle to reorder pages",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.textSecondary,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }

                        itemsIndexed(images, key = { _, item -> "img_${item.id}" }) { index, imageItem ->
                            val isDragged = draggedItemId == imageItem.id
                            AvifImageRow(
                                item = imageItem,
                                index = index,
                                totalCount = images.size,
                                isDragged = isDragged,
                                dragDeltaY = if (isDragged) dragDeltaY else 0f,
                                onDragStart = {
                                    draggedItemId = imageItem.id
                                    dragDeltaY = 0f
                                },
                                onDragDelta = { dy ->
                                    dragDeltaY += dy
                                    val activeList = currentImages
                                    val curIdx = activeList.indexOfFirst { it.id == imageItem.id }
                                    if (curIdx >= 0) {
                                        val visible = listState.layoutInfo.visibleItemsInfo
                                        val curInfo = visible.firstOrNull { it.key == "img_${imageItem.id}" }
                                        if (curInfo != null) {
                                            val draggedCenter = curInfo.offset + curInfo.size / 2f + dragDeltaY
                                            if (curIdx > 0) {
                                                val prevKey = "img_${activeList[curIdx - 1].id}"
                                                val prevInfo = visible.firstOrNull { it.key == prevKey }
                                                if (prevInfo != null && draggedCenter < prevInfo.offset + prevInfo.size / 2f) {
                                                    viewModel.moveAvifImageInPdfList(curIdx, curIdx - 1)
                                                    dragDeltaY += (curInfo.offset - prevInfo.offset)
                                                }
                                            }
                                            if (curIdx < activeList.lastIndex) {
                                                val nextKey = "img_${activeList[curIdx + 1].id}"
                                                val nextInfo = visible.firstOrNull { it.key == nextKey }
                                                if (nextInfo != null && draggedCenter > nextInfo.offset + nextInfo.size / 2f) {
                                                    viewModel.moveAvifImageInPdfList(curIdx, curIdx + 1)
                                                    dragDeltaY -= (nextInfo.offset - curInfo.offset)
                                                }
                                            }
                                            val viewportEnd = listState.layoutInfo.viewportEndOffset
                                            if (curInfo.offset + dragDeltaY < 48f) {
                                                scope.launch { listState.scrollBy(-24f) }
                                            } else if (curInfo.offset + curInfo.size + dragDeltaY > viewportEnd - 48f) {
                                                scope.launch { listState.scrollBy(24f) }
                                            }
                                        }
                                    }
                                },
                                onDragEnd = {
                                    draggedItemId = null
                                    dragDeltaY = 0f
                                },
                                onMoveUp = { if (index > 0) viewModel.moveAvifImageInPdfList(index, index - 1) },
                                onMoveDown = { if (index < images.size - 1) viewModel.moveAvifImageInPdfList(index, index + 1) },
                                onDelete = { viewModel.removeAvifImageFromPdfList(imageItem.id) }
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
            title = { Text("Clear All Images") },
            text = { Text("Remove all ${images.size} selected AVIF images from this conversion session?") },
            confirmButton = {
                Button(
                    onClick = {
                        showClearDialog = false
                        viewModel.clearAvifImagesList()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444))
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

    if (showOverwriteDialog) {
        AlertDialog(
            onDismissRequest = { showOverwriteDialog = false },
            title = { Text("File Already Exists") },
            text = { Text("A PDF named \"$pendingFileName\" already exists. Do you want to replace it?") },
            confirmButton = {
                Button(
                    onClick = {
                        showOverwriteDialog = false
                        viewModel.convertAvifImagesToPdf()
                    }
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

    if (showInfoDialog) {
        AlertDialog(
            onDismissRequest = { showInfoDialog = false },
            title = { Text("AVIF to PDF Engine") },
            text = {
                Text(
                    "• Decodes real .avif containers using Android ImageDecoder with MediaCodec AV1 fallback.\n" +
                        "• Preserves alpha transparency via lossless PDF soft masks (/SMask).\n" +
                        "• Streams up to 700 images sequentially to disk to keep memory usage flat.\n" +
                        "• Corrupted files trigger an interactive Skip or Cancel prompt."
                )
            },
            confirmButton = {
                Button(onClick = { showInfoDialog = false }) {
                    Text("Got it")
                }
            }
        )
    }
}

@Composable
private fun AvifImageRow(
    item: ImageItem,
    index: Int,
    totalCount: Int,
    isDragged: Boolean,
    dragDeltaY: Float,
    onDragStart: () -> Unit,
    onDragDelta: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit
) {
    val tokens = MaterialTheme.appTokens
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .zIndex(if (isDragged) 2f else 0f)
            .graphicsLayer {
                if (isDragged) {
                    translationY = dragDeltaY
                    scaleX = 1.02f
                    scaleY = 1.02f
                }
            },
        shape = RoundedCornerShape(10.dp),
        border = if (isDragged) BorderStroke(1.5.dp, tokens.primary) else BorderStroke(1.dp, tokens.border.copy(alpha = 0.3f)),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isDragged) 8.dp else 1.dp),
        colors = CardDefaults.cardColors(containerColor = tokens.surface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Drag handle for drag-and-drop reordering
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .pointerInput(item.id) {
                        detectDragGestures(
                            onDragStart = { onDragStart() },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                onDragDelta(dragAmount.y)
                            },
                            onDragEnd = { onDragEnd() },
                            onDragCancel = { onDragEnd() }
                        )
                    }
                    .testTag("avif_drag_handle_$index"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.DragHandle,
                    contentDescription = "Drag to reorder",
                    tint = if (isDragged) tokens.primary else tokens.textSecondary
                )
            }

            FastThumbnail(
                uri = item.uri,
                contentDescription = item.name,
                size = 50.dp
            )

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${index + 1}. ${item.name}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = FileUtils.formatFileSize(item.sizeBytes),
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.textSecondary
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onMoveUp,
                    enabled = index > 0,
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(Icons.Default.ArrowUpward, contentDescription = "Move Up", modifier = Modifier.size(18.dp))
                }
                IconButton(
                    onClick = onMoveDown,
                    enabled = index < totalCount - 1,
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(Icons.Default.ArrowDownward, contentDescription = "Move Down", modifier = Modifier.size(18.dp))
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .size(40.dp)
                        .testTag("avif_remove_item_$index")
                ) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = "Remove ${item.name}",
                        tint = Color(0xFFEF4444),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
