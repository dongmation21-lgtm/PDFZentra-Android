package com.example.ui

import android.graphics.Bitmap
import android.graphics.Matrix
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.CropAdjustmentMode
import com.example.model.QuadPoints
import com.example.model.ScanCornerPoint
import com.example.model.ScanEdgeSide
import com.example.ui.theme.AccentEmerald
import com.example.ui.theme.appTokens
import com.example.util.DocumentGeometryUtils
import com.example.util.DocumentVisionDetector
import com.example.util.ImageDecoderUtils
import com.example.viewmodel.PdfToolViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private val CropAccentBlue = Color(0xFF38BDF8)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentCropScreen(viewModel: PdfToolViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentItem by viewModel.currentPageForCrop.collectAsState()

    BackHandler {
        viewModel.cancelActiveScannerEdit()
    }

    if (currentItem == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = MaterialTheme.appTokens.primary)
        }
        return
    }

    val item = currentItem!!
    var rawBitmap by remember(item.rawImageFile.path) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(item.rawImageFile.path) {
        rawBitmap = ImageDecoderUtils.decodeFullBitmap(context, Uri.fromFile(item.rawImageFile), maxDimension = 1600)
    }

    var rotationDegrees by remember(item.id) { mutableIntStateOf(item.rotationDegrees) }
    var displayCorners by remember(item.id) {
        mutableStateOf(rotateQuadClockwiseSteps(item.corners, item.rotationDegrees / 90))
    }
    var cropMode by remember { mutableStateOf(CropAdjustmentMode.FOUR_CORNER) }
    var zoomLevel by remember { mutableFloatStateOf(1.0f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var fineAdjustMode by remember { mutableStateOf(false) }
    var showOriginalOnly by remember { mutableStateOf(false) }
    var activeLoupeNormPoint by remember { mutableStateOf<ScanCornerPoint?>(null) }

    val rotatedDisplayBitmap = remember(rawBitmap, rotationDegrees) {
        val base = rawBitmap ?: return@remember null
        val norm = ((rotationDegrees % 360) + 360) % 360
        if (norm == 0) base
        else com.example.util.DocumentImageProcessor.rotateBitmapClean(base, norm)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Crop & Perspective",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${cropMode.label} • ${rotationDegrees}°",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = { viewModel.cancelActiveScannerEdit() },
                        modifier = Modifier.testTag("crop_back_button")
                    ) {
                        Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Cancel Crop")
                    }
                },
                actions = {
                    // Rotate Left (-90°)
                    IconButton(
                        onClick = {
                            rotationDegrees = (rotationDegrees + 270) % 360
                            displayCorners = rotateQuadCcw90(displayCorners)
                            panOffset = Offset.Zero
                        },
                        modifier = Modifier.testTag("crop_rotate_left_button")
                    ) {
                        Icon(imageVector = Icons.AutoMirrored.Filled.RotateLeft, contentDescription = "Rotate Left 90 degrees")
                    }

                    // Rotate Right (+90°)
                    IconButton(
                        onClick = {
                            rotationDegrees = (rotationDegrees + 90) % 360
                            displayCorners = rotateQuadCw90(displayCorners)
                            panOffset = Offset.Zero
                        },
                        modifier = Modifier.testTag("crop_rotate_button")
                    ) {
                        Icon(imageVector = Icons.AutoMirrored.Filled.RotateRight, contentDescription = "Rotate Right 90 degrees")
                    }

                    // Toggle Original Image Preview
                    IconButton(
                        onClick = { showOriginalOnly = !showOriginalOnly },
                        modifier = Modifier.testTag("crop_original_preview_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Visibility,
                            contentDescription = "Original Image Preview",
                            tint = if (showOriginalOnly) CropAccentBlue else MaterialTheme.colorScheme.onSurface
                        )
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
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    // Dual-Mode Switcher + Zoom/Fine-Tune Quick Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = cropMode == CropAdjustmentMode.FOUR_CORNER,
                            onClick = { cropMode = CropAdjustmentMode.FOUR_CORNER },
                            label = { Text("4-Corner", fontWeight = FontWeight.SemiBold) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("crop_mode_four_corner"),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.appTokens.primary,
                                selectedLabelColor = MaterialTheme.appTokens.onPrimary
                            )
                        )
                        FilterChip(
                            selected = cropMode == CropAdjustmentMode.FOUR_SIDE,
                            onClick = { cropMode = CropAdjustmentMode.FOUR_SIDE },
                            label = { Text("4-Side Edges", fontWeight = FontWeight.SemiBold) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("crop_mode_four_side"),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.appTokens.primary,
                                selectedLabelColor = MaterialTheme.appTokens.onPrimary
                            )
                        )
                        FilterChip(
                            selected = fineAdjustMode,
                            onClick = { fineAdjustMode = !fineAdjustMode },
                            leadingIcon = {
                                Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = { Text("Fine", fontSize = 12.sp) },
                            modifier = Modifier.testTag("crop_fine_adjust_toggle"),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AccentEmerald,
                                selectedLabelColor = Color(0xFF042F1E)
                            )
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Crop Action Ribbon: Auto Crop, Manual Crop, Reset, Zoom Out, Zoom In
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CropToolPill(
                            icon = Icons.Default.AutoFixHigh,
                            label = "Auto Crop",
                            testTag = "crop_auto_button",
                            onClick = {
                                val bmp = rotatedDisplayBitmap
                                if (bmp != null) {
                                    scope.launch {
                                        val res = withContext(Dispatchers.Default) {
                                            DocumentVisionDetector.detectDocumentQuadOrNull(bmp)
                                        }
                                        if (res != null) {
                                            displayCorners = res.quad
                                        } else {
                                            displayCorners = DocumentGeometryUtils.defaultMarginQuad()
                                            Toast.makeText(context, "Could not lock sharp edges; applied smart margins.", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            }
                        )
                        CropToolPill(
                            icon = Icons.Default.CropFree,
                            label = "Manual",
                            testTag = "crop_manual_button",
                            onClick = {
                                displayCorners = DocumentGeometryUtils.fullFrameQuad()
                            }
                        )
                        CropToolPill(
                            icon = Icons.Default.RestartAlt,
                            label = "Reset",
                            testTag = "crop_reset_corners_button",
                            onClick = {
                                rotationDegrees = 0
                                displayCorners = item.autoDetectedCorners ?: DocumentGeometryUtils.defaultMarginQuad()
                                zoomLevel = 1.0f
                                panOffset = Offset.Zero
                            }
                        )
                        CropToolPill(
                            icon = Icons.Default.ZoomOut,
                            label = "${(zoomLevel * 100).roundToInt()}%",
                            testTag = "crop_zoom_out_button",
                            onClick = {
                                zoomLevel = (zoomLevel - 0.5f).coerceAtLeast(1.0f)
                                if (zoomLevel <= 1.01f) panOffset = Offset.Zero
                            }
                        )
                        CropToolPill(
                            icon = Icons.Default.ZoomIn,
                            label = "Zoom +",
                            testTag = "crop_zoom_in_button",
                            onClick = {
                                zoomLevel = (zoomLevel + 0.5f).coerceAtMost(3.0f)
                            }
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Bottom Action Row: Cancel & Apply Crop
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { viewModel.cancelActiveScannerEdit() },
                            modifier = Modifier
                                .weight(0.38f)
                                .height(50.dp)
                                .testTag("crop_cancel_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(imageVector = Icons.Default.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Cancel", fontWeight = FontWeight.SemiBold)
                        }

                        Button(
                            onClick = {
                                val rawAlignedCorners = unrotateQuadCcwSteps(displayCorners, rotationDegrees / 90)
                                viewModel.cropAndAdvanceToEnhance(
                                    corners = rawAlignedCorners,
                                    rotationDegrees = rotationDegrees
                                )
                            },
                            modifier = Modifier
                                .weight(0.62f)
                                .height(50.dp)
                                .testTag("crop_confirm_button"),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.appTokens.primary,
                                contentColor = MaterialTheme.appTokens.onPrimary
                            )
                        ) {
                            Icon(imageVector = Icons.Default.Check, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Apply Crop", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(Color(0xFF0F172A))
                .clipToBounds(),
            contentAlignment = Alignment.Center
        ) {
            if (rotatedDisplayBitmap != null) {
                val bmp = rotatedDisplayBitmap
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val containerWidth = maxWidth.value
                    val containerHeight = maxHeight.value
                    val bmpAspect = bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat()
                    val containerAspect = containerWidth / containerHeight.coerceAtLeast(1f)

                    val dispWidth: Float
                    val dispHeight: Float
                    if (bmpAspect > containerAspect) {
                        dispWidth = containerWidth
                        dispHeight = containerWidth / bmpAspect
                    } else {
                        dispHeight = containerHeight
                        dispWidth = containerHeight * bmpAspect
                    }

                    val density = LocalDensity.current
                    val dispWidthPx = with(density) { dispWidth.dp.toPx() }
                    val dispHeightPx = with(density) { dispHeight.dp.toPx() }
                    val dragSensitivity = if (fineAdjustMode) 0.35f else 1.0f

                    // Interactive zoomable & pannable stage
                    Box(
                        modifier = Modifier
                            .size(dispWidth.dp, dispHeight.dp)
                            .graphicsLayer {
                                scaleX = zoomLevel
                                scaleY = zoomLevel
                                translationX = panOffset.x
                                translationY = panOffset.y
                            }
                            .pointerInput(zoomLevel) {
                                if (zoomLevel > 1.02f) {
                                    detectDragGestures { change, dragAmount ->
                                        change.consume()
                                        val maxPanX = dispWidthPx * (zoomLevel - 1f) * 0.5f
                                        val maxPanY = dispHeightPx * (zoomLevel - 1f) * 0.5f
                                        panOffset = Offset(
                                            x = (panOffset.x + dragAmount.x).coerceIn(-maxPanX, maxPanX),
                                            y = (panOffset.y + dragAmount.y).coerceIn(-maxPanY, maxPanY)
                                        )
                                    }
                                }
                            }
                    ) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Captured Document Source",
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(6.dp)),
                            contentScale = ContentScale.FillBounds
                        )

                        if (!showOriginalOnly) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val pTL = Offset(displayCorners.topLeft.x * dispWidthPx, displayCorners.topLeft.y * dispHeightPx)
                                val pTR = Offset(displayCorners.topRight.x * dispWidthPx, displayCorners.topRight.y * dispHeightPx)
                                val pBR = Offset(displayCorners.bottomRight.x * dispWidthPx, displayCorners.bottomRight.y * dispHeightPx)
                                val pBL = Offset(displayCorners.bottomLeft.x * dispWidthPx, displayCorners.bottomLeft.y * dispHeightPx)

                                val polyPath = Path().apply {
                                    moveTo(pTL.x, pTL.y)
                                    lineTo(pTR.x, pTR.y)
                                    lineTo(pBR.x, pBR.y)
                                    lineTo(pBL.x, pBL.y)
                                    close()
                                }

                                val outsideScrim = Path().apply {
                                    fillType = PathFillType.EvenOdd
                                    addRect(Rect(0f, 0f, dispWidthPx, dispHeightPx))
                                    addPath(polyPath)
                                }
                                drawPath(outsideScrim, Color(0x78000000))
                                drawPath(polyPath, CropAccentBlue.copy(alpha = 0.14f))
                                drawPath(
                                    polyPath,
                                    color = CropAccentBlue,
                                    style = Stroke(width = (2.8.dp.toPx() / zoomLevel).coerceAtLeast(1.2f))
                                )
                            }

                            if (cropMode == CropAdjustmentMode.FOUR_CORNER) {
                                val cornerSpecs = listOf(
                                    Triple(0, "corner_pin_tl", displayCorners.topLeft),
                                    Triple(1, "corner_pin_tr", displayCorners.topRight),
                                    Triple(2, "corner_pin_br", displayCorners.bottomRight),
                                    Triple(3, "corner_pin_bl", displayCorners.bottomLeft)
                                )
                                cornerSpecs.forEach { (idx, tag, pt) ->
                                    CornerDragHandle(
                                        point = pt,
                                        displayWidthPx = dispWidthPx,
                                        displayHeightPx = dispHeightPx,
                                        testTag = tag,
                                        onDragDelta = { dx, dy ->
                                            val normDx = (dx * dragSensitivity) / dispWidthPx
                                            val normDy = (dy * dragSensitivity) / dispHeightPx
                                            displayCorners = DocumentGeometryUtils.moveCornerSafely(
                                                displayCorners, idx, normDx, normDy
                                            )
                                            activeLoupeNormPoint = when (idx) {
                                                0 -> displayCorners.topLeft
                                                1 -> displayCorners.topRight
                                                2 -> displayCorners.bottomRight
                                                else -> displayCorners.bottomLeft
                                            }
                                        },
                                        onDragDone = { activeLoupeNormPoint = null }
                                    )
                                }
                            } else {
                                val sides = listOf(
                                    ScanEdgeSide.TOP to "edge_handle_top",
                                    ScanEdgeSide.BOTTOM to "edge_handle_bottom",
                                    ScanEdgeSide.LEFT to "edge_handle_left",
                                    ScanEdgeSide.RIGHT to "edge_handle_right"
                                )
                                sides.forEach { (side, tag) ->
                                    val mid = DocumentGeometryUtils.edgeMidpoint(displayCorners, side)
                                    EdgeMidDragHandle(
                                        side = side,
                                        midpoint = mid,
                                        displayWidthPx = dispWidthPx,
                                        displayHeightPx = dispHeightPx,
                                        testTag = tag,
                                        onDragDelta = { dx, dy ->
                                            val normDx = (dx * dragSensitivity) / dispWidthPx
                                            val normDy = (dy * dragSensitivity) / dispHeightPx
                                            displayCorners = DocumentGeometryUtils.moveEdgeSafely(
                                                displayCorners, side, normDx, normDy
                                            )
                                            activeLoupeNormPoint = DocumentGeometryUtils.edgeMidpoint(displayCorners, side)
                                        },
                                        onDragDone = { activeLoupeNormPoint = null }
                                    )
                                }
                            }
                        }
                    }

                    // Original Preview Mode Badge
                    if (showOriginalOnly) {
                        Surface(
                            color = Color(0xCC000000),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 8.dp)
                        ) {
                            Text(
                                text = "Showing Original Uncropped Photo",
                                color = Color.White,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }

                    // Magnifier Loupe overlay while actively dragging in Fine Adjust or Corner mode
                    val loupePt = activeLoupeNormPoint
                    if (loupePt != null && !showOriginalOnly) {
                        PrecisionMagnifierLoupe(
                            bitmap = bmp,
                            normPoint = loupePt,
                            modifier = Modifier
                                .align(if (loupePt.x < 0.5f) Alignment.TopEnd else Alignment.TopStart)
                                .padding(10.dp)
                        )
                    }
                }
            } else {
                CircularProgressIndicator(color = CropAccentBlue)
            }
        }
    }
}

@Composable
private fun CornerDragHandle(
    point: ScanCornerPoint,
    displayWidthPx: Float,
    displayHeightPx: Float,
    testTag: String,
    onDragDelta: (dx: Float, dy: Float) -> Unit,
    onDragDone: () -> Unit
) {
    val density = LocalDensity.current
    val handleSize = 48.dp
    val halfPx = with(density) { (handleSize / 2).toPx() }
    val cx = point.x * displayWidthPx
    val cy = point.y * displayHeightPx

    Box(
        modifier = Modifier
            .offset { IntOffset((cx - halfPx).roundToInt(), (cy - halfPx).roundToInt()) }
            .size(handleSize)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragEnd = { onDragDone() },
                    onDragCancel = { onDragDone() },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        onDragDelta(dragAmount.x, dragAmount.y)
                    }
                )
            }
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .background(Color(0x660F172A), CircleShape)
                .border(2.5.dp, Color.White, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(13.dp)
                    .background(CropAccentBlue, CircleShape)
            )
        }
    }
}

@Composable
private fun EdgeMidDragHandle(
    side: ScanEdgeSide,
    midpoint: ScanCornerPoint,
    displayWidthPx: Float,
    displayHeightPx: Float,
    testTag: String,
    onDragDelta: (dx: Float, dy: Float) -> Unit,
    onDragDone: () -> Unit
) {
    val density = LocalDensity.current
    val handleSize = 48.dp
    val halfPx = with(density) { (handleSize / 2).toPx() }
    val cx = midpoint.x * displayWidthPx
    val cy = midpoint.y * displayHeightPx
    val isHorizontalBar = side == ScanEdgeSide.TOP || side == ScanEdgeSide.BOTTOM

    Box(
        modifier = Modifier
            .offset { IntOffset((cx - halfPx).roundToInt(), (cy - halfPx).roundToInt()) }
            .size(handleSize)
            .pointerInput(side) {
                detectDragGestures(
                    onDragEnd = { onDragDone() },
                    onDragCancel = { onDragDone() },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        onDragDelta(dragAmount.x, dragAmount.y)
                    }
                )
            }
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(
                    width = if (isHorizontalBar) 36.dp else 14.dp,
                    height = if (isHorizontalBar) 14.dp else 36.dp
                )
                .background(AccentEmerald, RoundedCornerShape(7.dp))
                .border(2.dp, Color.White, RoundedCornerShape(7.dp))
        )
    }
}

@Composable
private fun PrecisionMagnifierLoupe(
    bitmap: Bitmap,
    normPoint: ScanCornerPoint,
    modifier: Modifier = Modifier
) {
    val imgBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    Surface(
        modifier = modifier
            .size(104.dp)
            .border(2.5.dp, CropAccentBlue, CircleShape),
        shape = CircleShape,
        shadowElevation = 8.dp,
        color = Color.Black
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cropRadiusPx = (minOf(bitmap.width, bitmap.height) * 0.11f).roundToInt().coerceAtLeast(24)
                val cx = (normPoint.x * bitmap.width).roundToInt().coerceIn(0, bitmap.width - 1)
                val cy = (normPoint.y * bitmap.height).roundToInt().coerceIn(0, bitmap.height - 1)
                val left = (cx - cropRadiusPx).coerceIn(0, (bitmap.width - 1).coerceAtLeast(0))
                val top = (cy - cropRadiusPx).coerceIn(0, (bitmap.height - 1).coerceAtLeast(0))
                val right = (cx + cropRadiusPx).coerceIn(left + 1, bitmap.width)
                val bottom = (cy + cropRadiusPx).coerceIn(top + 1, bitmap.height)

                drawImage(
                    image = imgBitmap,
                    srcOffset = IntOffset(left, top),
                    srcSize = IntSize((right - left).coerceAtLeast(1), (bottom - top).coerceAtLeast(1)),
                    dstOffset = IntOffset.Zero,
                    dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt())
                )

                val center = Offset(size.width / 2f, size.height / 2f)
                drawLine(CropAccentBlue, Offset(center.x - 16f, center.y), Offset(center.x + 16f, center.y), 2.5f)
                drawLine(CropAccentBlue, Offset(center.x, center.y - 16f), Offset(center.x, center.y + 16f), 2.5f)
                drawCircle(Color.White, radius = 4f, center = center, style = Stroke(2f))
            }
        }
    }
}

@Composable
private fun CropToolPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable { onClick() }
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(imageVector = icon, contentDescription = label, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(modifier = Modifier.width(5.dp))
            Text(text = label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}

private fun rotateQuadCw90(q: QuadPoints): QuadPoints {
    fun pt(p: ScanCornerPoint) = ScanCornerPoint((1f - p.y).coerceIn(0f, 1f), p.x.coerceIn(0f, 1f))
    return QuadPoints(
        topLeft = pt(q.bottomLeft),
        topRight = pt(q.topLeft),
        bottomRight = pt(q.topRight),
        bottomLeft = pt(q.bottomRight)
    )
}

private fun rotateQuadCcw90(q: QuadPoints): QuadPoints {
    fun pt(p: ScanCornerPoint) = ScanCornerPoint(p.y.coerceIn(0f, 1f), (1f - p.x).coerceIn(0f, 1f))
    return QuadPoints(
        topLeft = pt(q.topRight),
        topRight = pt(q.bottomRight),
        bottomRight = pt(q.bottomLeft),
        bottomLeft = pt(q.topLeft)
    )
}

private fun rotateQuadClockwiseSteps(q: QuadPoints, steps: Int): QuadPoints {
    var cur = q
    val s = ((steps % 4) + 4) % 4
    repeat(s) { cur = rotateQuadCw90(cur) }
    return cur
}

private fun unrotateQuadCcwSteps(q: QuadPoints, steps: Int): QuadPoints {
    var cur = q
    val s = ((steps % 4) + 4) % 4
    repeat(s) { cur = rotateQuadCcw90(cur) }
    return cur
}
