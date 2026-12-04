package com.example.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.exifinterface.media.ExifInterface
import com.example.model.EditorElement
import com.example.model.EditorElementType
import com.example.model.EditorPageItem
import com.example.model.EditorShapeType
import com.example.model.EditorTool
import com.example.model.PointF2D
import com.example.ui.theme.appTokens
import com.example.util.EditorHandle
import com.example.util.PdfEditorGeometry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private enum class ActiveGestureMode {
    NONE,
    PENDING_TAP,
    PAN_ZOOM,
    HANDLE_DRAG,
    ELEMENT_DRAG,
    DRAW_FREEHAND,
    CREATE_DRAG
}

@Composable
fun PdfEditorCanvas(
    pageBitmap: Bitmap?,
    activePageItem: EditorPageItem?,
    activePageIndex: Int,
    pageElements: List<EditorElement>,
    selectedElement: EditorElement?,
    activeTool: EditorTool,
    toolColorArgb: Long,
    toolFillColorArgb: Long?,
    toolStrokeWidthPt: Float,
    toolOpacity: Float,
    toolShapeType: EditorShapeType,
    zoomScale: Float,
    onZoomScaleChange: (Float) -> Unit,
    onSelectElement: (EditorElement?) -> Unit,
    onAddElement: (EditorElement, Boolean) -> Unit,
    onUpdateElementLive: (EditorElement) -> Unit,
    onCommitElementChange: (EditorElement, EditorElement) -> Unit,
    onRequestHyperlinkAt: (PointF2D) -> Unit,
    onTextPlaced: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = MaterialTheme.appTokens
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()

    // Cache decoded ImageBitmaps by absolute path so canvas rendering never hits disk per frame
    val imageCache = remember { mutableStateMapOf<String, ImageBitmap?>() }
    LaunchedEffect(pageElements) {
        val paths = pageElements.mapNotNull { it.imageFile?.absolutePath }.distinct()
        for (path in paths) {
            if (!imageCache.containsKey(path)) {
                val decoded = withContext(Dispatchers.IO) { decodeDisplayImageBitmap(File(path)) }
                imageCache[path] = decoded
            }
        }
    }

    var panOffset by remember(activePageItem?.pageId, activePageIndex) { mutableStateOf(Offset.Zero) }
    LaunchedEffect(zoomScale) {
        if (zoomScale <= 1.005f && panOffset != Offset.Zero) {
            panOffset = Offset.Zero
        }
    }

    // Live interactive previews while drawing or drag-creating shapes/highlights
    val liveDrawPoints = remember { mutableStateListOf<PointF2D>() }
    var liveCreateStart by remember { mutableStateOf<PointF2D?>(null) }
    var liveCreateEnd by remember { mutableStateOf<PointF2D?>(null) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(tokens.background)
            .padding(12.dp)
            .testTag("pdf_editor_workspace"),
        contentAlignment = Alignment.Center
    ) {
        val viewportSize = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        if (pageBitmap == null || activePageItem == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = tokens.primary)
            }
            return@BoxWithConstraints
        }

        val (visPageWidthPt, visPageHeightPt) = PdfEditorGeometry.visualPageSizePt(activePageItem)
        val pageAspect = if (pageBitmap.height > 0 && pageBitmap.width > 0) {
            pageBitmap.width.toFloat() / pageBitmap.height.toFloat()
        } else {
            (visPageWidthPt / visPageHeightPt).coerceAtLeast(0.1f)
        }

        val pageBaseSize = PdfEditorGeometry.fitPageInViewport(
            viewportW = viewportSize.width,
            viewportH = viewportSize.height,
            pageAspect = pageAspect
        )

        val latestZoom by rememberUpdatedState(zoomScale)
        val latestPan by rememberUpdatedState(panOffset)
        val latestTool by rememberUpdatedState(activeTool)
        val latestElements by rememberUpdatedState(pageElements)
        val latestSelected by rememberUpdatedState(selectedElement)
        val latestViewport by rememberUpdatedState(viewportSize)
        val latestPageBase by rememberUpdatedState(pageBaseSize)
        val latestPageAspect by rememberUpdatedState(pageAspect)
        val latestPageItem by rememberUpdatedState(activePageItem)
        val latestPageIdx by rememberUpdatedState(activePageIndex)
        val latestColor by rememberUpdatedState(toolColorArgb)
        val latestFillColor by rememberUpdatedState(toolFillColorArgb)
        val latestStroke by rememberUpdatedState(toolStrokeWidthPt)
        val latestOpacity by rememberUpdatedState(toolOpacity)
        val latestShapeType by rememberUpdatedState(toolShapeType)

        val touchSlopPx = with(density) { 6.dp.toPx() }
        val handleHitRadiusPx = with(density) { 26.dp.toPx() }
        val elemHitTolerancePx = with(density) { 22.dp.toPx() }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                .pointerInput(activePageItem.pageId, activePageIndex) {
                    awaitEachGesture {
                        val firstDown = awaitFirstDown(requireUnconsumed = false)
                        val downPos = firstDown.position
                        val downNorm = PdfEditorGeometry.screenToNormalizedPdfUnclamped(
                            downPos, latestViewport, latestPageBase, latestZoom, latestPan
                        )
                        val insidePage = PdfEditorGeometry.isScreenPointInsidePage(
                            downPos, latestViewport, latestPageBase, latestZoom, latestPan, marginPx = 28f
                        )

                        var mode = ActiveGestureMode.PENDING_TAP
                        var activeHandle: EditorHandle? = null
                        var dragStartElement: EditorElement? = null
                        var dragCurrentElement: EditorElement? = null
                        var accumulatedScreenDrag = Offset.Zero

                        // Pre-classify immediate handle hit or draw start
                        val curSel = latestSelected
                        if (curSel != null && latestTool != EditorTool.VIEW && latestTool != EditorTool.DRAW) {
                            val hitHandle = PdfEditorGeometry.hitTestSelectedHandle(
                                normPt = downNorm,
                                elem = curSel,
                                pageBaseSize = latestPageBase,
                                zoomScale = latestZoom,
                                touchRadiusScreenPx = handleHitRadiusPx
                            )
                            if (hitHandle != null) {
                                mode = ActiveGestureMode.HANDLE_DRAG
                                activeHandle = hitHandle
                                dragStartElement = curSel
                                dragCurrentElement = curSel
                            }
                        }

                        if (mode == ActiveGestureMode.PENDING_TAP && latestTool == EditorTool.DRAW && insidePage) {
                            mode = ActiveGestureMode.DRAW_FREEHAND
                            liveDrawPoints.clear()
                            liveDrawPoints.add(
                                PointF2D(downNorm.x.coerceIn(0f, 1f), downNorm.y.coerceIn(0f, 1f))
                            )
                        }

                        while (true) {
                            val event = awaitPointerEvent()
                            val pressedCount = event.changes.count { it.pressed }

                            if (pressedCount >= 2) {
                                // Switch seamlessly into 2-finger pinch-zoom & pan without leaving phantom objects
                                if (mode == ActiveGestureMode.DRAW_FREEHAND) liveDrawPoints.clear()
                                if (mode == ActiveGestureMode.CREATE_DRAG) {
                                    liveCreateStart = null
                                    liveCreateEnd = null
                                }
                                if ((mode == ActiveGestureMode.ELEMENT_DRAG || mode == ActiveGestureMode.HANDLE_DRAG) &&
                                    dragStartElement != null
                                ) {
                                    onUpdateElementLive(dragStartElement!!)
                                    dragStartElement = null
                                    dragCurrentElement = null
                                }
                                mode = ActiveGestureMode.PAN_ZOOM

                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                val centroid = event.calculateCentroid(useCurrent = false)
                                val (newZoom, newPan) = PdfEditorGeometry.computeZoomPanUpdate(
                                    oldZoom = latestZoom,
                                    oldPan = latestPan,
                                    centroid = centroid,
                                    panChange = panChange,
                                    zoomChange = zoomChange,
                                    viewportSize = latestViewport,
                                    pageBaseSize = latestPageBase
                                )
                                onZoomScaleChange(newZoom)
                                panOffset = newPan
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                                continue
                            }

                            val change = event.changes.firstOrNull { it.id == firstDown.id }
                                ?: event.changes.firstOrNull()
                            if (change == null) break

                            if (!change.pressed) {
                                // Pointer released — finalize tap, drag, resize, draw, or create-drag
                                when (mode) {
                                    ActiveGestureMode.HANDLE_DRAG, ActiveGestureMode.ELEMENT_DRAG -> {
                                        val before = dragStartElement
                                        val after = dragCurrentElement
                                        if (before != null && after != null && before != after) {
                                            onCommitElementChange(before, after)
                                        }
                                    }

                                    ActiveGestureMode.DRAW_FREEHAND -> {
                                        if (liveDrawPoints.size >= 2) {
                                            val pts = liveDrawPoints.toList()
                                            val bounds = PdfEditorGeometry.computeDrawPathBounds(pts)
                                            onAddElement(
                                                EditorElement(
                                                    pageIndex = latestPageIdx,
                                                    pageId = latestPageItem.pageId,
                                                    type = EditorElementType.DRAW_PATH,
                                                    normX = bounds.normX,
                                                    normY = bounds.normY,
                                                    normWidth = bounds.normWidth,
                                                    normHeight = bounds.normHeight,
                                                    pathPoints = pts,
                                                    colorArgb = latestColor,
                                                    strokeWidthPt = latestStroke,
                                                    opacity = latestOpacity
                                                ),
                                                false
                                            )
                                        }
                                        liveDrawPoints.clear()
                                    }

                                    ActiveGestureMode.CREATE_DRAG -> {
                                        val p0 = liveCreateStart
                                        val p1 = liveCreateEnd
                                        liveCreateStart = null
                                        liveCreateEnd = null
                                        if (p0 != null && p1 != null) {
                                            createElementFromDrag(
                                                tool = latestTool,
                                                start = p0,
                                                end = p1,
                                                pageIdx = latestPageIdx,
                                                pageId = latestPageItem.pageId,
                                                colorArgb = latestColor,
                                                fillColorArgb = latestFillColor,
                                                strokeWidthPt = latestStroke,
                                                opacity = latestOpacity,
                                                shapeType = latestShapeType,
                                                onAddElement = onAddElement
                                            )
                                        }
                                    }

                                    ActiveGestureMode.PENDING_TAP -> {
                                        val tapNorm = PointF2D(
                                            downNorm.x.coerceIn(0f, 1f),
                                            downNorm.y.coerceIn(0f, 1f)
                                        )
                                        handleSingleTap(
                                            insidePage = insidePage,
                                            tapNorm = tapNorm,
                                            tool = latestTool,
                                            pageElements = latestElements,
                                            selectedElement = latestSelected,
                                            pageBaseSize = latestPageBase,
                                            zoomScale = latestZoom,
                                            hitTolPx = elemHitTolerancePx,
                                            pageIdx = latestPageIdx,
                                            pageId = latestPageItem.pageId,
                                            colorArgb = latestColor,
                                            fillColorArgb = latestFillColor,
                                            strokeWidthPt = latestStroke,
                                            opacity = latestOpacity,
                                            shapeType = latestShapeType,
                                            onSelectElement = onSelectElement,
                                            onAddElement = onAddElement,
                                            onRequestHyperlinkAt = onRequestHyperlinkAt,
                                            onTextPlaced = onTextPlaced
                                        )
                                    }

                                    ActiveGestureMode.PAN_ZOOM, ActiveGestureMode.NONE -> Unit
                                }
                                break
                            }

                            val delta = change.position - change.previousPosition
                            accumulatedScreenDrag += delta
                            val distMoved = hypot(accumulatedScreenDrag.x, accumulatedScreenDrag.y)

                            if (mode == ActiveGestureMode.PENDING_TAP && distMoved > touchSlopPx) {
                                // Transition cleanly based on tool & hit element
                                val activeSel = latestSelected
                                val hitUnderFinger = if (latestTool == EditorTool.SELECT) {
                                    PdfEditorGeometry.hitTestElements(
                                        normPt = PointF2D(downNorm.x.coerceIn(0f, 1f), downNorm.y.coerceIn(0f, 1f)),
                                        pageElements = latestElements,
                                        pageBaseSize = latestPageBase,
                                        zoomScale = latestZoom,
                                        touchToleranceScreenPx = elemHitTolerancePx
                                    )
                                } else if (activeSel != null &&
                                    PdfEditorGeometry.hitTestElements(
                                        normPt = PointF2D(downNorm.x.coerceIn(0f, 1f), downNorm.y.coerceIn(0f, 1f)),
                                        pageElements = listOf(activeSel),
                                        pageBaseSize = latestPageBase,
                                        zoomScale = latestZoom,
                                        touchToleranceScreenPx = elemHitTolerancePx
                                    ) != null
                                ) {
                                    activeSel
                                } else {
                                    null
                                }

                                if (hitUnderFinger != null && !hitUnderFinger.isLocked) {
                                    if (latestSelected?.id != hitUnderFinger.id) {
                                        onSelectElement(hitUnderFinger)
                                    }
                                    mode = ActiveGestureMode.ELEMENT_DRAG
                                    dragStartElement = hitUnderFinger
                                    dragCurrentElement = hitUnderFinger
                                } else if (latestTool == EditorTool.VIEW ||
                                    (latestTool == EditorTool.SELECT && latestZoom > 1.01f)
                                ) {
                                    mode = ActiveGestureMode.PAN_ZOOM
                                } else if (insidePage && (
                                        latestTool == EditorTool.HIGHLIGHT ||
                                            latestTool == EditorTool.UNDERLINE ||
                                            latestTool == EditorTool.STRIKETHROUGH ||
                                            latestTool == EditorTool.SHAPE ||
                                            latestTool == EditorTool.WHITEOUT
                                        )
                                ) {
                                    mode = ActiveGestureMode.CREATE_DRAG
                                    liveCreateStart = PointF2D(downNorm.x.coerceIn(0f, 1f), downNorm.y.coerceIn(0f, 1f))
                                    val curNorm = PdfEditorGeometry.screenToNormalizedPdf(
                                        change.position, latestViewport, latestPageBase, latestZoom, latestPan
                                    )
                                    liveCreateEnd = curNorm
                                } else {
                                    mode = ActiveGestureMode.NONE
                                }
                            }

                            when (mode) {
                                ActiveGestureMode.PAN_ZOOM -> {
                                    if (latestZoom > 1.01f) {
                                        panOffset = PdfEditorGeometry.clampPanOffset(
                                            panOffset = latestPan + delta,
                                            viewportSize = latestViewport,
                                            pageBaseSize = latestPageBase,
                                            zoomScale = latestZoom
                                        )
                                    }
                                    change.consume()
                                }

                                ActiveGestureMode.HANDLE_DRAG -> {
                                    val cur = dragCurrentElement
                                    val handle = activeHandle
                                    if (cur != null && handle != null && latestPageBase.width > 0f && latestPageBase.height > 0f) {
                                        val updated = if (handle == EditorHandle.ROTATE) {
                                            val ptrNorm = PdfEditorGeometry.screenToNormalizedPdfUnclamped(
                                                change.position, latestViewport, latestPageBase, latestZoom, latestPan
                                            )
                                            cur.copy(
                                                rotationDeg = PdfEditorGeometry.computeRotationDeg(
                                                    cur, ptrNorm, latestPageAspect
                                                )
                                            )
                                        } else {
                                            val dNormX = delta.x / (latestPageBase.width * latestZoom)
                                            val dNormY = delta.y / (latestPageBase.height * latestZoom)
                                            PdfEditorGeometry.resizeElement(
                                                elem = cur,
                                                handle = handle,
                                                dragDeltaNormX = dNormX,
                                                dragDeltaNormY = dNormY,
                                                pageAspectRatio = latestPageAspect
                                            )
                                        }
                                        dragCurrentElement = updated
                                        onUpdateElementLive(updated)
                                    }
                                    change.consume()
                                }

                                ActiveGestureMode.ELEMENT_DRAG -> {
                                    val cur = dragCurrentElement
                                    if (cur != null && latestPageBase.width > 0f && latestPageBase.height > 0f) {
                                        val dNormX = delta.x / (latestPageBase.width * latestZoom)
                                        val dNormY = delta.y / (latestPageBase.height * latestZoom)
                                        val moved = PdfEditorGeometry.moveElement(cur, dNormX, dNormY)
                                        dragCurrentElement = moved
                                        onUpdateElementLive(moved)
                                    }
                                    change.consume()
                                }

                                ActiveGestureMode.DRAW_FREEHAND -> {
                                    val curNorm = PdfEditorGeometry.screenToNormalizedPdf(
                                        change.position, latestViewport, latestPageBase, latestZoom, latestPan
                                    )
                                    val lastPt = liveDrawPoints.lastOrNull()
                                    if (lastPt == null || hypot(curNorm.x - lastPt.x, curNorm.y - lastPt.y) > 0.002f) {
                                        liveDrawPoints.add(curNorm)
                                    }
                                    change.consume()
                                }

                                ActiveGestureMode.CREATE_DRAG -> {
                                    liveCreateEnd = PdfEditorGeometry.screenToNormalizedPdf(
                                        change.position, latestViewport, latestPageBase, latestZoom, latestPan
                                    )
                                    change.consume()
                                }

                                ActiveGestureMode.PENDING_TAP, ActiveGestureMode.NONE -> Unit
                            }
                        }
                    }
                }
        ) {
            val pageWidthDp = with(density) { pageBaseSize.width.toDp() }
            val pageHeightDp = with(density) { pageBaseSize.height.toDp() }

            // Transformed Paper Sheet (PDF Bitmap + WYSIWYG Elements Clipped to Page Bounds)
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(width = pageWidthDp, height = pageHeightDp)
                    .graphicsLayer {
                        translationX = panOffset.x
                        translationY = panOffset.y
                        scaleX = zoomScale
                        scaleY = zoomScale
                    }
                    .shadow(14.dp, RoundedCornerShape(3.dp))
                    .background(Color.White)
                    .clipToBounds()
            ) {
                Image(
                    bitmap = pageBitmap.asImageBitmap(),
                    contentDescription = "PDF Page ${activePageIndex + 1}",
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.fillMaxSize()
                )

                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cw = size.width
                    val ch = size.height
                    val pxPerPt = cw / visPageWidthPt.coerceAtLeast(1f)

                    pageElements.forEach { elem ->
                        if (!elem.isVisible) return@forEach
                        drawEditorElementOnCanvas(
                            scope = this,
                            elem = elem,
                            cw = cw,
                            ch = ch,
                            pxPerPt = pxPerPt,
                            textMeasurer = textMeasurer,
                            density = density,
                            imageCache = imageCache
                        )
                    }

                    // Live freehand draw preview
                    if (liveDrawPoints.size >= 2) {
                        val livePath = Path().apply {
                            moveTo(liveDrawPoints[0].x * cw, liveDrawPoints[0].y * ch)
                            for (i in 1 until liveDrawPoints.size) {
                                lineTo(liveDrawPoints[i].x * cw, liveDrawPoints[i].y * ch)
                            }
                        }
                        drawPath(
                            path = livePath,
                            color = Color(toolColorArgb).copy(alpha = toolOpacity),
                            style = Stroke(
                                width = (toolStrokeWidthPt * pxPerPt).coerceAtLeast(2f),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )
                    }

                    // Live rubberband preview for drag-creating Highlight / Shapes / Whiteout / Underline / Strike
                    val s = liveCreateStart
                    val e = liveCreateEnd
                    if (s != null && e != null) {
                        drawCreatePreview(
                            scope = this,
                            tool = activeTool,
                            shapeType = toolShapeType,
                            start = s,
                            end = e,
                            cw = cw,
                            ch = ch,
                            colorArgb = toolColorArgb,
                            fillColorArgb = toolFillColorArgb,
                            strokePx = (toolStrokeWidthPt * pxPerPt).coerceAtLeast(2f),
                            opacity = toolOpacity
                        )
                    }
                }
            }

            // Screen-Space Selection Overlay (Dashed border, 8 Resize Handles & Rotate Handle)
            val sel = selectedElement
            if (sel != null && sel.isVisible && activeTool != EditorTool.VIEW) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawSelectionOverlay(
                        scope = this,
                        elem = sel,
                        viewportSize = viewportSize,
                        pageBaseSize = pageBaseSize,
                        zoomScale = zoomScale,
                        panOffset = panOffset,
                        accentColor = tokens.primary,
                        lockedColor = Color(0xFFF59E0B),
                        density = density
                    )
                }
            }

            // Subtle zoom & lock indicator pill at top-right of canvas
            if (zoomScale > 1.02f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .background(tokens.cardBackground.copy(alpha = 0.88f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "${(zoomScale * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.textPrimary
                    )
                }
            }
        }
    }
}

private fun handleSingleTap(
    insidePage: Boolean,
    tapNorm: PointF2D,
    tool: EditorTool,
    pageElements: List<EditorElement>,
    selectedElement: EditorElement?,
    pageBaseSize: Size,
    zoomScale: Float,
    hitTolPx: Float,
    pageIdx: Int,
    pageId: String,
    colorArgb: Long,
    fillColorArgb: Long?,
    strokeWidthPt: Float,
    opacity: Float,
    shapeType: EditorShapeType,
    onSelectElement: (EditorElement?) -> Unit,
    onAddElement: (EditorElement, Boolean) -> Unit,
    onRequestHyperlinkAt: (PointF2D) -> Unit,
    onTextPlaced: () -> Unit
) {
    if (tool == EditorTool.VIEW) return

    if (tool == EditorTool.SELECT) {
        val hit = PdfEditorGeometry.hitTestElements(
            normPt = tapNorm,
            pageElements = pageElements,
            pageBaseSize = pageBaseSize,
            zoomScale = zoomScale,
            touchToleranceScreenPx = hitTolPx
        )
        onSelectElement(hit)
        return
    }

    // If user taps an already-selected element while a creation tool is active, keep it selected instead of spawning duplicates
    if (selectedElement != null) {
        val hitSelected = PdfEditorGeometry.hitTestElements(
            normPt = tapNorm,
            pageElements = listOf(selectedElement),
            pageBaseSize = pageBaseSize,
            zoomScale = zoomScale,
            touchToleranceScreenPx = hitTolPx
        )
        if (hitSelected != null) return
    }

    if (!insidePage) {
        onSelectElement(null)
        return
    }

    when (tool) {
        EditorTool.TEXT -> {
            val w = 0.36f
            val h = 0.08f
            val x = tapNorm.x.coerceIn(0f, 1f - w)
            val y = tapNorm.y.coerceIn(0f, 1f - h)
            onAddElement(
                EditorElement(
                    pageIndex = pageIdx,
                    pageId = pageId,
                    type = EditorElementType.TEXT,
                    normX = x,
                    normY = y,
                    normWidth = w,
                    normHeight = h,
                    text = "Text",
                    fontSizePt = 16f,
                    colorArgb = colorArgb,
                    opacity = opacity
                ),
                true
            )
            onTextPlaced()
        }

        EditorTool.HYPERLINK -> {
            onRequestHyperlinkAt(tapNorm)
        }

        EditorTool.SHAPE -> {
            val w = 0.28f
            val h = if (shapeType == EditorShapeType.LINE || shapeType == EditorShapeType.ARROW) 0.14f else 0.18f
            onAddElement(
                EditorElement(
                    pageIndex = pageIdx,
                    pageId = pageId,
                    type = EditorElementType.SHAPE,
                    normX = (tapNorm.x - w / 2f).coerceIn(0f, 1f - w),
                    normY = (tapNorm.y - h / 2f).coerceIn(0f, 1f - h),
                    normWidth = w,
                    normHeight = h,
                    shapeType = shapeType,
                    colorArgb = colorArgb,
                    fillColorArgb = fillColorArgb,
                    strokeWidthPt = strokeWidthPt,
                    opacity = opacity
                ),
                true
            )
        }

        EditorTool.WHITEOUT -> {
            val w = 0.26f
            val h = 0.06f
            onAddElement(
                EditorElement(
                    pageIndex = pageIdx,
                    pageId = pageId,
                    type = EditorElementType.WHITEOUT,
                    normX = (tapNorm.x - w / 2f).coerceIn(0f, 1f - w),
                    normY = (tapNorm.y - h / 2f).coerceIn(0f, 1f - h),
                    normWidth = w,
                    normHeight = h,
                    fillColorArgb = 0xFFFFFFFFL,
                    opacity = 1.0f
                ),
                true
            )
        }

        EditorTool.HIGHLIGHT -> {
            val w = 0.34f
            val h = 0.04f
            val hlColor = if (colorArgb == 0xFF000000L) 0xFFFACC15L else colorArgb
            onAddElement(
                EditorElement(
                    pageIndex = pageIdx,
                    pageId = pageId,
                    type = EditorElementType.HIGHLIGHT,
                    normX = tapNorm.x.coerceIn(0f, 1f - w),
                    normY = (tapNorm.y - h / 2f).coerceIn(0f, 1f - h),
                    normWidth = w,
                    normHeight = h,
                    colorArgb = hlColor,
                    opacity = opacity.coerceIn(0.15f, 0.75f)
                ),
                true
            )
        }

        EditorTool.UNDERLINE -> {
            val w = 0.30f
            val h = 0.025f
            onAddElement(
                EditorElement(
                    pageIndex = pageIdx,
                    pageId = pageId,
                    type = EditorElementType.UNDERLINE,
                    normX = tapNorm.x.coerceIn(0f, 1f - w),
                    normY = (tapNorm.y - h / 2f).coerceIn(0f, 1f - h),
                    normWidth = w,
                    normHeight = h,
                    colorArgb = colorArgb,
                    strokeWidthPt = strokeWidthPt,
                    opacity = opacity
                ),
                true
            )
        }

        EditorTool.STRIKETHROUGH -> {
            val w = 0.30f
            val h = 0.025f
            val strikeCol = if (colorArgb == 0xFF000000L) 0xFFEF4444L else colorArgb
            onAddElement(
                EditorElement(
                    pageIndex = pageIdx,
                    pageId = pageId,
                    type = EditorElementType.STRIKETHROUGH,
                    normX = tapNorm.x.coerceIn(0f, 1f - w),
                    normY = (tapNorm.y - h / 2f).coerceIn(0f, 1f - h),
                    normWidth = w,
                    normHeight = h,
                    colorArgb = strikeCol,
                    strokeWidthPt = strokeWidthPt,
                    opacity = opacity
                ),
                true
            )
        }

        else -> Unit
    }
}

private fun createElementFromDrag(
    tool: EditorTool,
    start: PointF2D,
    end: PointF2D,
    pageIdx: Int,
    pageId: String,
    colorArgb: Long,
    fillColorArgb: Long?,
    strokeWidthPt: Float,
    opacity: Float,
    shapeType: EditorShapeType,
    onAddElement: (EditorElement, Boolean) -> Unit
) {
    val x0 = min(start.x, end.x).coerceIn(0f, 1f - PdfEditorGeometry.MIN_NORM_WIDTH)
    val y0 = min(start.y, end.y).coerceIn(0f, 1f - PdfEditorGeometry.MIN_NORM_HEIGHT)
    val w = max(PdfEditorGeometry.MIN_NORM_WIDTH, kotlin.math.abs(end.x - start.x)).coerceAtMost(1f - x0)
    val h = max(PdfEditorGeometry.MIN_NORM_HEIGHT, kotlin.math.abs(end.y - start.y)).coerceAtMost(1f - y0)

    when (tool) {
        EditorTool.HIGHLIGHT -> {
            val hlColor = if (colorArgb == 0xFF000000L) 0xFFFACC15L else colorArgb
            onAddElement(
                EditorElement(
                    pageIndex = pageIdx,
                    pageId = pageId,
                    type = EditorElementType.HIGHLIGHT,
                    normX = x0,
                    normY = y0,
                    normWidth = w,
                    normHeight = max(0.028f, h).coerceAtMost(1f - y0),
                    colorArgb = hlColor,
                    opacity = opacity.coerceIn(0.15f, 0.75f)
                ),
                true
            )
        }

        EditorTool.UNDERLINE -> {
            val midY = ((start.y + end.y) / 2f - 0.012f).coerceIn(0f, 1f - 0.024f)
            onAddElement(
                EditorElement(
                    pageIndex = pageIdx,
                    pageId = pageId,
                    type = EditorElementType.UNDERLINE,
                    normX = x0,
                    normY = midY,
                    normWidth = w,
                    normHeight = 0.024f,
                    colorArgb = colorArgb,
                    strokeWidthPt = strokeWidthPt,
                    opacity = opacity
                ),
                true
            )
        }

        EditorTool.STRIKETHROUGH -> {
            val strikeCol = if (colorArgb == 0xFF000000L) 0xFFEF4444L else colorArgb
            val midY = ((start.y + end.y) / 2f - 0.012f).coerceIn(0f, 1f - 0.024f)
            onAddElement(
                EditorElement(
                    pageIndex = pageIdx,
                    pageId = pageId,
                    type = EditorElementType.STRIKETHROUGH,
                    normX = x0,
                    normY = midY,
                    normWidth = w,
                    normHeight = 0.024f,
                    colorArgb = strikeCol,
                    strokeWidthPt = strokeWidthPt,
                    opacity = opacity
                ),
                true
            )
        }

        EditorTool.WHITEOUT -> {
            onAddElement(
                EditorElement(
                    pageIndex = pageIdx,
                    pageId = pageId,
                    type = EditorElementType.WHITEOUT,
                    normX = x0,
                    normY = y0,
                    normWidth = w,
                    normHeight = h,
                    fillColorArgb = 0xFFFFFFFFL,
                    opacity = 1.0f
                ),
                true
            )
        }

        EditorTool.SHAPE -> {
            onAddElement(
                EditorElement(
                    pageIndex = pageIdx,
                    pageId = pageId,
                    type = EditorElementType.SHAPE,
                    normX = x0,
                    normY = y0,
                    normWidth = w,
                    normHeight = h,
                    shapeType = shapeType,
                    colorArgb = colorArgb,
                    fillColorArgb = fillColorArgb,
                    strokeWidthPt = strokeWidthPt,
                    opacity = opacity
                ),
                true
            )
        }

        else -> Unit
    }
}

private fun drawEditorElementOnCanvas(
    scope: DrawScope,
    elem: EditorElement,
    cw: Float,
    ch: Float,
    pxPerPt: Float,
    textMeasurer: TextMeasurer,
    density: androidx.compose.ui.unit.Density,
    imageCache: Map<String, ImageBitmap?>
) {
    val ex = elem.normX * cw
    val ey = elem.normY * ch
    val ew = elem.normWidth * cw
    val eh = elem.normHeight * ch
    val cx = ex + ew / 2f
    val cy = ey + eh / 2f
    val color = Color(elem.colorArgb).copy(alpha = elem.opacity.coerceIn(0f, 1f))
    val strokePx = (elem.strokeWidthPt * pxPerPt).coerceAtLeast(1.5f)

    scope.rotate(degrees = elem.rotationDeg, pivot = Offset(cx, cy)) {
        when (elem.type) {
            EditorElementType.TEXT -> {
                if (elem.text.isNotEmpty()) {
                    val fontPx = (elem.fontSizePt * pxPerPt).coerceAtLeast(6f)
                    val fontSp = with(density) { fontPx.toSp() }
                    val decorations = buildList {
                        if (elem.isUnderline) add(TextDecoration.Underline)
                        if (elem.isStrikethrough) add(TextDecoration.LineThrough)
                    }
                    val textAlign = when (elem.textAlign.uppercase()) {
                        "CENTER" -> TextAlign.Center
                        "RIGHT" -> TextAlign.End
                        else -> TextAlign.Start
                    }
                    val style = TextStyle(
                        color = color,
                        fontSize = fontSp,
                        lineHeight = fontSp * 1.25f,
                        fontFamily = FontFamily.SansSerif,
                        fontWeight = if (elem.isBold) FontWeight.Bold else FontWeight.Normal,
                        fontStyle = if (elem.isItalic) FontStyle.Italic else FontStyle.Normal,
                        textDecoration = if (decorations.isEmpty()) TextDecoration.None else TextDecoration.combine(decorations),
                        textAlign = textAlign
                    )
                    val layout = textMeasurer.measure(
                        text = AnnotatedString(elem.text),
                        style = style,
                        overflow = TextOverflow.Visible,
                        constraints = Constraints(maxWidth = max(1, ew.roundToInt()))
                    )
                    val lineAlignOffsetX = when (textAlign) {
                        TextAlign.Center -> max(0f, (ew - layout.size.width) / 2f)
                        TextAlign.End -> max(0f, ew - layout.size.width)
                        else -> 0f
                    }
                    drawText(
                        textLayoutResult = layout,
                        topLeft = Offset(ex + lineAlignOffsetX, ey)
                    )
                }
            }

            EditorElementType.IMAGE -> {
                val imgBmp = elem.imageFile?.absolutePath?.let { imageCache[it] }
                if (imgBmp != null) {
                    drawImage(
                        image = imgBmp,
                        dstOffset = IntOffset(ex.roundToInt(), ey.roundToInt()),
                        dstSize = IntSize(max(1, ew.roundToInt()), max(1, eh.roundToInt())),
                        alpha = elem.opacity.coerceIn(0f, 1f)
                    )
                }
            }

            EditorElementType.DRAW_PATH -> {
                if (elem.pathPoints.size >= 2) {
                    val path = Path().apply {
                        moveTo(elem.pathPoints[0].x * cw, elem.pathPoints[0].y * ch)
                        for (i in 1 until elem.pathPoints.size) {
                            lineTo(elem.pathPoints[i].x * cw, elem.pathPoints[i].y * ch)
                        }
                    }
                    drawPath(
                        path = path,
                        color = color,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
            }

            EditorElementType.HIGHLIGHT -> {
                drawRect(
                    color = Color(elem.colorArgb).copy(alpha = elem.opacity.coerceIn(0.05f, 0.95f)),
                    topLeft = Offset(ex, ey),
                    size = Size(ew, eh)
                )
            }

            EditorElementType.WHITEOUT -> {
                drawRect(
                    color = Color(elem.fillColorArgb ?: 0xFFFFFFFFL).copy(alpha = elem.opacity.coerceIn(0f, 1f)),
                    topLeft = Offset(ex, ey),
                    size = Size(ew, eh)
                )
            }

            EditorElementType.UNDERLINE, EditorElementType.STRIKETHROUGH -> {
                val midY = ey + eh / 2f
                drawLine(
                    color = color,
                    start = Offset(ex, midY),
                    end = Offset(ex + ew, midY),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round
                )
            }

            EditorElementType.SHAPE -> {
                val fillCol = elem.fillColorArgb?.let { Color(it).copy(alpha = elem.opacity.coerceIn(0f, 1f)) }
                when (elem.shapeType) {
                    EditorShapeType.RECTANGLE -> {
                        if (fillCol != null) {
                            drawRect(color = fillCol, topLeft = Offset(ex, ey), size = Size(ew, eh))
                        }
                        drawRect(
                            color = color,
                            topLeft = Offset(ex, ey),
                            size = Size(ew, eh),
                            style = Stroke(width = strokePx, join = StrokeJoin.Round)
                        )
                    }

                    EditorShapeType.CIRCLE -> {
                        val diameter = min(ew, eh)
                        val left = cx - diameter / 2f
                        val top = cy - diameter / 2f
                        if (fillCol != null) {
                            drawOval(color = fillCol, topLeft = Offset(left, top), size = Size(diameter, diameter))
                        }
                        drawOval(
                            color = color,
                            topLeft = Offset(left, top),
                            size = Size(diameter, diameter),
                            style = Stroke(width = strokePx)
                        )
                    }

                    EditorShapeType.ELLIPSE -> {
                        if (fillCol != null) {
                            drawOval(color = fillCol, topLeft = Offset(ex, ey), size = Size(ew, eh))
                        }
                        drawOval(
                            color = color,
                            topLeft = Offset(ex, ey),
                            size = Size(ew, eh),
                            style = Stroke(width = strokePx)
                        )
                    }

                    EditorShapeType.LINE -> {
                        drawLine(
                            color = color,
                            start = Offset(ex, ey + eh),
                            end = Offset(ex + ew, ey),
                            strokeWidth = strokePx,
                            cap = StrokeCap.Round
                        )
                    }

                    EditorShapeType.ARROW -> {
                        drawCanvasArrow(
                            scope = this,
                            start = Offset(ex, ey + eh),
                            end = Offset(ex + ew, ey),
                            color = color,
                            strokePx = strokePx
                        )
                    }
                }
            }

            EditorElementType.HYPERLINK -> {
                drawRect(
                    color = Color(0xFF2864E8).copy(alpha = 0.14f),
                    topLeft = Offset(ex, ey),
                    size = Size(ew, eh)
                )
                drawLine(
                    color = Color(0xFF2864E8),
                    start = Offset(ex, ey + eh),
                    end = Offset(ex + ew, ey + eh),
                    strokeWidth = max(2f, strokePx * 0.8f)
                )
            }
        }
    }
}

private fun drawCanvasArrow(
    scope: DrawScope,
    start: Offset,
    end: Offset,
    color: Color,
    strokePx: Float
) {
    val len = hypot(end.x - start.x, end.y - start.y)
    if (len < 2f) return
    val headLen = max(12f, strokePx * 4.5f).coerceAtMost(len * 0.45f)
    val angle = atan2((end.y - start.y).toDouble(), (end.x - start.x).toDouble())
    val wingAngle = Math.toRadians(28.0)

    val shaftEnd = Offset(
        x = end.x - (cos(angle) * headLen * 0.72).toFloat(),
        y = end.y - (sin(angle) * headLen * 0.72).toFloat()
    )
    scope.drawLine(
        color = color,
        start = start,
        end = shaftEnd,
        strokeWidth = strokePx,
        cap = StrokeCap.Round
    )

    val w1 = Offset(
        x = end.x - (headLen * cos(angle - wingAngle)).toFloat(),
        y = end.y - (headLen * sin(angle - wingAngle)).toFloat()
    )
    val w2 = Offset(
        x = end.x - (headLen * cos(angle + wingAngle)).toFloat(),
        y = end.y - (headLen * sin(angle + wingAngle)).toFloat()
    )
    val head = Path().apply {
        moveTo(end.x, end.y)
        lineTo(w1.x, w1.y)
        lineTo(w2.x, w2.y)
        close()
    }
    scope.drawPath(path = head, color = color)
}

private fun drawCreatePreview(
    scope: DrawScope,
    tool: EditorTool,
    shapeType: EditorShapeType,
    start: PointF2D,
    end: PointF2D,
    cw: Float,
    ch: Float,
    colorArgb: Long,
    fillColorArgb: Long?,
    strokePx: Float,
    opacity: Float
) {
    val x0 = min(start.x, end.x) * cw
    val y0 = min(start.y, end.y) * ch
    val w = max(4f, kotlin.math.abs(end.x - start.x) * cw)
    val h = max(4f, kotlin.math.abs(end.y - start.y) * ch)
    val color = Color(colorArgb).copy(alpha = opacity)

    when (tool) {
        EditorTool.HIGHLIGHT -> {
            val hlColor = if (colorArgb == 0xFF000000L) 0xFFFACC15L else colorArgb
            scope.drawRect(
                color = Color(hlColor).copy(alpha = opacity.coerceIn(0.15f, 0.75f)),
                topLeft = Offset(x0, y0),
                size = Size(w, h)
            )
        }
        EditorTool.UNDERLINE, EditorTool.STRIKETHROUGH -> {
            val midY = ((start.y + end.y) / 2f) * ch
            scope.drawLine(color = color, start = Offset(x0, midY), end = Offset(x0 + w, midY), strokeWidth = strokePx)
        }
        EditorTool.WHITEOUT -> {
            scope.drawRect(color = Color.White, topLeft = Offset(x0, y0), size = Size(w, h))
            scope.drawRect(
                color = Color(0xFF3B82F6),
                topLeft = Offset(x0, y0),
                size = Size(w, h),
                style = Stroke(width = 2f)
            )
        }
        EditorTool.SHAPE -> {
            val fillCol = fillColorArgb?.let { Color(it).copy(alpha = opacity) }
            when (shapeType) {
                EditorShapeType.RECTANGLE -> {
                    if (fillCol != null) scope.drawRect(fillCol, Offset(x0, y0), Size(w, h))
                    scope.drawRect(color, Offset(x0, y0), Size(w, h), style = Stroke(strokePx))
                }
                EditorShapeType.CIRCLE -> {
                    val d = min(w, h)
                    val cx = x0 + w / 2f
                    val cy = y0 + h / 2f
                    if (fillCol != null) scope.drawOval(fillCol, Offset(cx - d / 2f, cy - d / 2f), Size(d, d))
                    scope.drawOval(color, Offset(cx - d / 2f, cy - d / 2f), Size(d, d), style = Stroke(strokePx))
                }
                EditorShapeType.ELLIPSE -> {
                    if (fillCol != null) scope.drawOval(fillCol, Offset(x0, y0), Size(w, h))
                    scope.drawOval(color, Offset(x0, y0), Size(w, h), style = Stroke(strokePx))
                }
                EditorShapeType.LINE -> {
                    scope.drawLine(color, Offset(x0, y0 + h), Offset(x0 + w, y0), strokeWidth = strokePx)
                }
                EditorShapeType.ARROW -> {
                    drawCanvasArrow(scope, Offset(x0, y0 + h), Offset(x0 + w, y0), color, strokePx)
                }
            }
        }
        else -> Unit
    }
}

private fun drawSelectionOverlay(
    scope: DrawScope,
    elem: EditorElement,
    viewportSize: Size,
    pageBaseSize: Size,
    zoomScale: Float,
    panOffset: Offset,
    accentColor: Color,
    lockedColor: Color,
    density: androidx.compose.ui.unit.Density
) {
    val activeAccent = if (elem.isLocked) lockedColor else accentColor
    val topLeftScreen = PdfEditorGeometry.normalizedPdfToScreen(
        PointF2D(elem.normX, elem.normY), viewportSize, pageBaseSize, zoomScale, panOffset
    )
    val bottomRightScreen = PdfEditorGeometry.normalizedPdfToScreen(
        PointF2D(elem.normX + elem.normWidth, elem.normY + elem.normHeight),
        viewportSize, pageBaseSize, zoomScale, panOffset
    )

    val rectLeft = topLeftScreen.x
    val rectTop = topLeftScreen.y
    val rectW = bottomRightScreen.x - topLeftScreen.x
    val rectH = bottomRightScreen.y - topLeftScreen.y
    val cx = rectLeft + rectW / 2f
    val cy = rectTop + rectH / 2f

    val strokeW = with(density) { 1.8.dp.toPx() }
    val dashLen = with(density) { 6.dp.toPx() }
    val gapLen = with(density) { 4.dp.toPx() }
    val cornerRadius = with(density) { 6.dp.toPx() }
    val edgeSize = with(density) { 5.dp.toPx() }
    val rotateStem = with(density) { 30.dp.toPx() }

    scope.rotate(degrees = elem.rotationDeg, pivot = Offset(cx, cy)) {
        // Dashed selection frame
        drawRect(
            color = activeAccent,
            topLeft = Offset(rectLeft, rectTop),
            size = Size(rectW, rectH),
            style = Stroke(
                width = strokeW,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(dashLen, gapLen), 0f)
            )
        )

        if (!elem.isLocked) {
            // Rotation stem & knob
            val topCenter = Offset(cx, rectTop)
            val rotCenter = Offset(cx, rectTop - rotateStem)
            drawLine(color = activeAccent, start = topCenter, end = rotCenter, strokeWidth = strokeW)
            drawCircle(color = Color.White, radius = cornerRadius + 1f, center = rotCenter)
            drawCircle(color = activeAccent, radius = cornerRadius + 1f, center = rotCenter, style = Stroke(strokeW))

            // 4 Corner handles
            val corners = listOf(
                Offset(rectLeft, rectTop),
                Offset(rectLeft + rectW, rectTop),
                Offset(rectLeft + rectW, rectTop + rectH),
                Offset(rectLeft, rectTop + rectH)
            )
            corners.forEach { pt ->
                drawCircle(color = Color.White, radius = cornerRadius, center = pt)
                drawCircle(color = activeAccent, radius = cornerRadius, center = pt, style = Stroke(strokeW))
            }

            // 4 Edge handles
            val edges = listOf(
                Offset(cx, rectTop),
                Offset(rectLeft + rectW, cy),
                Offset(cx, rectTop + rectH),
                Offset(rectLeft, cy)
            )
            edges.forEach { pt ->
                drawRect(
                    color = Color.White,
                    topLeft = Offset(pt.x - edgeSize, pt.y - edgeSize),
                    size = Size(edgeSize * 2f, edgeSize * 2f)
                )
                drawRect(
                    color = activeAccent,
                    topLeft = Offset(pt.x - edgeSize, pt.y - edgeSize),
                    size = Size(edgeSize * 2f, edgeSize * 2f),
                    style = Stroke(strokeW)
                )
            }
        }
    }
}

private fun decodeDisplayImageBitmap(file: File): ImageBitmap? {
    if (!file.exists()) return null
    return try {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, opts)
        val maxDim = max(opts.outWidth, opts.outHeight)
        var sample = 1
        while (maxDim / sample > 1200) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        val raw = BitmapFactory.decodeFile(file.absolutePath, decodeOpts) ?: return null
        val exif = try {
            ExifInterface(file.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
        val rotDeg = when (exif) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        val finalBmp = if (rotDeg != 0f) {
            val mat = Matrix().apply { postRotate(rotDeg) }
            val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, mat, true)
            if (rotated !== raw) raw.recycle()
            rotated
        } else {
            raw
        }
        finalBmp.asImageBitmap()
    } catch (_: Exception) {
        null
    }
}
