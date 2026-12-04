package com.example.util

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import com.example.model.EditorElement
import com.example.model.EditorElementType
import com.example.model.EditorPageItem
import com.example.model.EditorShapeType
import com.example.model.PointF2D
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

enum class EditorHandle {
    TOP_LEFT,
    TOP_CENTER,
    TOP_RIGHT,
    MIDDLE_RIGHT,
    BOTTOM_RIGHT,
    BOTTOM_CENTER,
    BOTTOM_LEFT,
    MIDDLE_LEFT,
    ROTATE
}

data class NormalizedBounds(
    val normX: Float,
    val normY: Float,
    val normWidth: Float,
    val normHeight: Float
)

object PdfEditorGeometry {

    const val MIN_ZOOM = 1.0f
    const val MAX_ZOOM = 5.0f
    const val MIN_NORM_WIDTH = 0.03f
    const val MIN_NORM_HEIGHT = 0.02f

    fun visualPageSizePt(page: EditorPageItem): Pair<Float, Float> {
        val totalRot = (((page.baseRotation + page.rotation) % 360) + 360) % 360
        return if (totalRot == 90 || totalRot == 270) {
            page.heightPt to page.widthPt
        } else {
            page.widthPt to page.heightPt
        }
    }

    fun fitPageInViewport(viewportW: Float, viewportH: Float, pageAspect: Float): Size {
        if (viewportW <= 0f || viewportH <= 0f || pageAspect <= 0f) return Size.Zero
        val viewportRatio = viewportW / viewportH
        return if (pageAspect > viewportRatio) {
            Size(viewportW, viewportW / pageAspect)
        } else {
            Size(viewportH * pageAspect, viewportH)
        }
    }

    fun screenToPageLocalPx(
        screenPt: Offset,
        viewportSize: Size,
        pageBaseSize: Size,
        zoomScale: Float,
        panOffset: Offset
    ): Offset {
        val z = zoomScale.coerceAtLeast(0.1f)
        val localX = (screenPt.x - viewportSize.width / 2f - panOffset.x) / z + pageBaseSize.width / 2f
        val localY = (screenPt.y - viewportSize.height / 2f - panOffset.y) / z + pageBaseSize.height / 2f
        return Offset(localX, localY)
    }

    fun screenToNormalizedPdf(
        screenPt: Offset,
        viewportSize: Size,
        pageBaseSize: Size,
        zoomScale: Float,
        panOffset: Offset
    ): PointF2D {
        if (pageBaseSize.width <= 0f || pageBaseSize.height <= 0f) return PointF2D(0f, 0f)
        val local = screenToPageLocalPx(screenPt, viewportSize, pageBaseSize, zoomScale, panOffset)
        return PointF2D(
            x = (local.x / pageBaseSize.width).coerceIn(0f, 1f),
            y = (local.y / pageBaseSize.height).coerceIn(0f, 1f)
        )
    }

    fun screenToNormalizedPdfUnclamped(
        screenPt: Offset,
        viewportSize: Size,
        pageBaseSize: Size,
        zoomScale: Float,
        panOffset: Offset
    ): PointF2D {
        if (pageBaseSize.width <= 0f || pageBaseSize.height <= 0f) return PointF2D(0f, 0f)
        val local = screenToPageLocalPx(screenPt, viewportSize, pageBaseSize, zoomScale, panOffset)
        return PointF2D(
            x = local.x / pageBaseSize.width,
            y = local.y / pageBaseSize.height
        )
    }

    fun normalizedPdfToScreen(
        normPt: PointF2D,
        viewportSize: Size,
        pageBaseSize: Size,
        zoomScale: Float,
        panOffset: Offset
    ): Offset {
        val sx = (normPt.x * pageBaseSize.width - pageBaseSize.width / 2f) * zoomScale +
            viewportSize.width / 2f + panOffset.x
        val sy = (normPt.y * pageBaseSize.height - pageBaseSize.height / 2f) * zoomScale +
            viewportSize.height / 2f + panOffset.y
        return Offset(sx, sy)
    }

    fun isScreenPointInsidePage(
        screenPt: Offset,
        viewportSize: Size,
        pageBaseSize: Size,
        zoomScale: Float,
        panOffset: Offset,
        marginPx: Float = 0f
    ): Boolean {
        if (pageBaseSize.width <= 0f || pageBaseSize.height <= 0f) return false
        val local = screenToPageLocalPx(screenPt, viewportSize, pageBaseSize, zoomScale, panOffset)
        val m = marginPx / zoomScale.coerceAtLeast(1f)
        return local.x in -m..(pageBaseSize.width + m) && local.y in -m..(pageBaseSize.height + m)
    }

    fun clampPanOffset(
        panOffset: Offset,
        viewportSize: Size,
        pageBaseSize: Size,
        zoomScale: Float
    ): Offset {
        val scaledW = pageBaseSize.width * zoomScale
        val scaledH = pageBaseSize.height * zoomScale
        val maxPanX = max(0f, (scaledW - viewportSize.width) / 2f + viewportSize.width * 0.25f)
        val maxPanY = max(0f, (scaledH - viewportSize.height) / 2f + viewportSize.height * 0.25f)
        return if (zoomScale <= 1.01f) {
            Offset.Zero
        } else {
            Offset(
                x = panOffset.x.coerceIn(-maxPanX, maxPanX),
                y = panOffset.y.coerceIn(-maxPanY, maxPanY)
            )
        }
    }

    fun computeZoomPanUpdate(
        oldZoom: Float,
        oldPan: Offset,
        centroid: Offset,
        panChange: Offset,
        zoomChange: Float,
        viewportSize: Size,
        pageBaseSize: Size
    ): Pair<Float, Offset> {
        val newZoom = (oldZoom * zoomChange).coerceIn(MIN_ZOOM, MAX_ZOOM)
        if (newZoom <= 1.005f) {
            return 1.0f to Offset.Zero
        }
        val center = Offset(viewportSize.width / 2f, viewportSize.height / 2f)
        val ratio = newZoom / oldZoom.coerceAtLeast(0.1f)
        val rawPan = (oldPan + center - centroid) * ratio - (center - centroid) + panChange
        return newZoom to clampPanOffset(rawPan, viewportSize, pageBaseSize, newZoom)
    }

    /**
     * Returns handle positions in unscaled page-local pixels `(0..pageBaseSize.width, 0..pageBaseSize.height)`.
     */
    fun handlePositionsPagePx(
        elem: EditorElement,
        pageBaseSize: Size,
        rotateStemPx: Float
    ): Map<EditorHandle, Offset> {
        val left = elem.normX * pageBaseSize.width
        val top = elem.normY * pageBaseSize.height
        val w = elem.normWidth * pageBaseSize.width
        val h = elem.normHeight * pageBaseSize.height
        val cx = left + w / 2f
        val cy = top + h / 2f

        val rawMap = mapOf(
            EditorHandle.TOP_LEFT to Offset(left, top),
            EditorHandle.TOP_CENTER to Offset(cx, top),
            EditorHandle.TOP_RIGHT to Offset(left + w, top),
            EditorHandle.MIDDLE_RIGHT to Offset(left + w, cy),
            EditorHandle.BOTTOM_RIGHT to Offset(left + w, top + h),
            EditorHandle.BOTTOM_CENTER to Offset(cx, top + h),
            EditorHandle.BOTTOM_LEFT to Offset(left, top + h),
            EditorHandle.MIDDLE_LEFT to Offset(left, cy),
            EditorHandle.ROTATE to Offset(cx, top - rotateStemPx)
        )

        if (abs(elem.rotationDeg) < 0.01f) return rawMap
        val rad = elem.rotationDeg * PI.toFloat() / 180f
        val cosA = cos(rad)
        val sinA = sin(rad)
        return rawMap.mapValues { (_, pt) ->
            val dx = pt.x - cx
            val dy = pt.y - cy
            Offset(
                x = cx + dx * cosA - dy * sinA,
                y = cy + dx * sinA + dy * cosA
            )
        }
    }

    fun hitTestSelectedHandle(
        normPt: PointF2D,
        elem: EditorElement,
        pageBaseSize: Size,
        zoomScale: Float,
        touchRadiusScreenPx: Float
    ): EditorHandle? {
        if (elem.isLocked || pageBaseSize.width <= 0f || pageBaseSize.height <= 0f) return null
        val rotateStemPx = 30f / zoomScale.coerceAtLeast(0.5f)
        val hitRadiusPagePx = touchRadiusScreenPx / zoomScale.coerceAtLeast(0.5f)
        val ptPagePx = Offset(normPt.x * pageBaseSize.width, normPt.y * pageBaseSize.height)
        val handles = handlePositionsPagePx(elem, pageBaseSize, rotateStemPx)

        // Prioritize ROTATE, then corners, then edge handles
        val priorityOrder = listOf(
            EditorHandle.ROTATE,
            EditorHandle.TOP_LEFT,
            EditorHandle.TOP_RIGHT,
            EditorHandle.BOTTOM_RIGHT,
            EditorHandle.BOTTOM_LEFT,
            EditorHandle.TOP_CENTER,
            EditorHandle.MIDDLE_RIGHT,
            EditorHandle.BOTTOM_CENTER,
            EditorHandle.MIDDLE_LEFT
        )
        var bestHandle: EditorHandle? = null
        var bestDist = hitRadiusPagePx
        for (handle in priorityOrder) {
            val pos = handles[handle] ?: continue
            val d = hypot(ptPagePx.x - pos.x, ptPagePx.y - pos.y)
            if (d <= bestDist) {
                bestDist = d
                bestHandle = handle
            }
        }
        return bestHandle
    }

    fun hitTestElements(
        normPt: PointF2D,
        pageElements: List<EditorElement>,
        pageBaseSize: Size,
        zoomScale: Float,
        touchToleranceScreenPx: Float = 24f
    ): EditorElement? {
        if (pageBaseSize.width <= 0f || pageBaseSize.height <= 0f) return null
        val tolPagePx = touchToleranceScreenPx / zoomScale.coerceAtLeast(0.5f)
        val ptPx = Offset(normPt.x * pageBaseSize.width, normPt.y * pageBaseSize.height)

        for (elem in pageElements.asReversed()) {
            if (!elem.isVisible) continue
            if (isPointInsideElement(ptPx, elem, pageBaseSize, tolPagePx)) {
                return elem
            }
        }
        return null
    }

    private fun isPointInsideElement(
        ptPx: Offset,
        elem: EditorElement,
        pageBaseSize: Size,
        tolPagePx: Float
    ): Boolean {
        val left = elem.normX * pageBaseSize.width
        val top = elem.normY * pageBaseSize.height
        val w = elem.normWidth * pageBaseSize.width
        val h = elem.normHeight * pageBaseSize.height
        val cx = left + w / 2f
        val cy = top + h / 2f

        // Rotate test point into element's local unrotated frame
        val localPt = if (abs(elem.rotationDeg) > 0.01f) {
            val rad = -elem.rotationDeg * PI.toFloat() / 180f
            val cosA = cos(rad)
            val sinA = sin(rad)
            val dx = ptPx.x - cx
            val dy = ptPx.y - cy
            Offset(cx + dx * cosA - dy * sinA, cy + dx * sinA + dy * cosA)
        } else {
            ptPx
        }

        if (elem.type == EditorElementType.DRAW_PATH && elem.pathPoints.size >= 2) {
            val pts = elem.pathPoints
            for (i in 0 until pts.size - 1) {
                val p1 = Offset(pts[i].x * pageBaseSize.width, pts[i].y * pageBaseSize.height)
                val p2 = Offset(pts[i + 1].x * pageBaseSize.width, pts[i + 1].y * pageBaseSize.height)
                if (distancePointToSegment(ptPx, p1, p2) <= tolPagePx) return true
            }
            return false
        }

        if (elem.type == EditorElementType.SHAPE &&
            (elem.shapeType == EditorShapeType.LINE || elem.shapeType == EditorShapeType.ARROW)
        ) {
            val start = Offset(left, top + h)
            val end = Offset(left + w, top)
            return distancePointToSegment(localPt, start, end) <= tolPagePx
        }

        val padX = if (elem.type == EditorElementType.UNDERLINE || elem.type == EditorElementType.STRIKETHROUGH) tolPagePx * 0.5f else tolPagePx * 0.4f
        val padY = if (elem.type == EditorElementType.UNDERLINE || elem.type == EditorElementType.STRIKETHROUGH) max(tolPagePx, 18f) else tolPagePx * 0.4f
        return localPt.x in (left - padX)..(left + w + padX) &&
            localPt.y in (top - padY)..(top + h + padY)
    }

    fun distancePointToSegment(p: Offset, a: Offset, b: Offset): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val lenSq = dx * dx + dy * dy
        if (lenSq < 1e-6f) return hypot(p.x - a.x, p.y - a.y)
        val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / lenSq).coerceIn(0f, 1f)
        val projX = a.x + t * dx
        val projY = a.y + t * dy
        return hypot(p.x - projX, p.y - projY)
    }

    fun moveElement(
        elem: EditorElement,
        deltaNormX: Float,
        deltaNormY: Float
    ): EditorElement {
        if (elem.isLocked) return elem
        val maxX = (1f - elem.normWidth).coerceAtLeast(0f)
        val maxY = (1f - elem.normHeight).coerceAtLeast(0f)
        val newX = (elem.normX + deltaNormX).coerceIn(0f, maxX)
        val newY = (elem.normY + deltaNormY).coerceIn(0f, maxY)
        val appliedDx = newX - elem.normX
        val appliedDy = newY - elem.normY

        val shiftedPoints = if (elem.pathPoints.isNotEmpty()) {
            elem.pathPoints.map { pt ->
                PointF2D(
                    x = (pt.x + appliedDx).coerceIn(0f, 1f),
                    y = (pt.y + appliedDy).coerceIn(0f, 1f)
                )
            }
        } else {
            elem.pathPoints
        }

        return elem.copy(
            normX = newX,
            normY = newY,
            pathPoints = shiftedPoints
        )
    }

    fun resizeElement(
        elem: EditorElement,
        handle: EditorHandle,
        dragDeltaNormX: Float,
        dragDeltaNormY: Float,
        pageAspectRatio: Float
    ): EditorElement {
        if (elem.isLocked || handle == EditorHandle.ROTATE) return elem

        val refW = pageAspectRatio.coerceAtLeast(0.1f)
        val refH = 1.0f

        val oldWpx = elem.normWidth * refW
        val oldHpx = elem.normHeight * refH
        val oldCx = (elem.normX + elem.normWidth / 2f) * refW
        val oldCy = (elem.normY + elem.normHeight / 2f) * refH

        val rad = elem.rotationDeg * PI.toFloat() / 180f
        val cosA = cos(rad)
        val sinA = sin(rad)

        // Convert world delta into element's local frame
        val dpx = dragDeltaNormX * refW
        val dpy = dragDeltaNormY * refH
        val localDx = dpx * cosA + dpy * sinA
        val localDy = -dpx * sinA + dpy * cosA

        var left = -oldWpx / 2f
        var right = oldWpx / 2f
        var top = -oldHpx / 2f
        var bottom = oldHpx / 2f

        val minWpx = MIN_NORM_WIDTH * refW
        val minHpx = MIN_NORM_HEIGHT * refH

        when (handle) {
            EditorHandle.TOP_LEFT -> {
                left = (left + localDx).coerceAtMost(right - minWpx)
                top = (top + localDy).coerceAtMost(bottom - minHpx)
            }
            EditorHandle.TOP_CENTER -> {
                top = (top + localDy).coerceAtMost(bottom - minHpx)
            }
            EditorHandle.TOP_RIGHT -> {
                right = (right + localDx).coerceAtLeast(left + minWpx)
                top = (top + localDy).coerceAtMost(bottom - minHpx)
            }
            EditorHandle.MIDDLE_RIGHT -> {
                right = (right + localDx).coerceAtLeast(left + minWpx)
            }
            EditorHandle.BOTTOM_RIGHT -> {
                right = (right + localDx).coerceAtLeast(left + minWpx)
                bottom = (bottom + localDy).coerceAtLeast(top + minHpx)
            }
            EditorHandle.BOTTOM_CENTER -> {
                bottom = (bottom + localDy).coerceAtLeast(top + minHpx)
            }
            EditorHandle.BOTTOM_LEFT -> {
                left = (left + localDx).coerceAtMost(right - minWpx)
                bottom = (bottom + localDy).coerceAtLeast(top + minHpx)
            }
            EditorHandle.MIDDLE_LEFT -> {
                left = (left + localDx).coerceAtMost(right - minWpx)
            }
            EditorHandle.ROTATE -> Unit
        }

        val isCorner = handle == EditorHandle.TOP_LEFT ||
            handle == EditorHandle.TOP_RIGHT ||
            handle == EditorHandle.BOTTOM_RIGHT ||
            handle == EditorHandle.BOTTOM_LEFT

        // Preserve image aspect ratio on corner drags
        if (isCorner && elem.type == EditorElementType.IMAGE && oldHpx > 1e-4f) {
            val targetAspect = oldWpx / oldHpx
            val curW = right - left
            val curH = bottom - top
            val adjustedH = max(minHpx, curW / targetAspect)
            val adjustedW = adjustedH * targetAspect
            when (handle) {
                EditorHandle.TOP_LEFT -> {
                    left = right - adjustedW
                    top = bottom - adjustedH
                }
                EditorHandle.TOP_RIGHT -> {
                    right = left + adjustedW
                    top = bottom - adjustedH
                }
                EditorHandle.BOTTOM_RIGHT -> {
                    right = left + adjustedW
                    bottom = top + adjustedH
                }
                EditorHandle.BOTTOM_LEFT -> {
                    left = right - adjustedW
                    bottom = top + adjustedH
                }
                else -> Unit
            }
        }

        val shiftLocalX = (left + right) / 2f
        val shiftLocalY = (top + bottom) / 2f
        val shiftWorldX = shiftLocalX * cosA - shiftLocalY * sinA
        val shiftWorldY = shiftLocalX * sinA + shiftLocalY * cosA

        val newCx = oldCx + shiftWorldX
        val newCy = oldCy + shiftWorldY

        val newNormW = ((right - left) / refW).coerceIn(MIN_NORM_WIDTH, 1f)
        val newNormH = ((bottom - top) / refH).coerceIn(MIN_NORM_HEIGHT, 1f)
        val newNormX = (newCx / refW - newNormW / 2f).coerceIn(0f, (1f - newNormW).coerceAtLeast(0f))
        val newNormY = (newCy / refH - newNormH / 2f).coerceIn(0f, (1f - newNormH).coerceAtLeast(0f))

        // Rescale freehand pathPoints cleanly if resizing a DRAW_PATH
        val updatedPoints = if (elem.type == EditorElementType.DRAW_PATH &&
            elem.pathPoints.isNotEmpty() &&
            elem.normWidth > 1e-4f &&
            elem.normHeight > 1e-4f
        ) {
            elem.pathPoints.map { pt ->
                val relX = (pt.x - elem.normX) / elem.normWidth
                val relY = (pt.y - elem.normY) / elem.normHeight
                PointF2D(
                    x = (newNormX + relX * newNormW).coerceIn(0f, 1f),
                    y = (newNormY + relY * newNormH).coerceIn(0f, 1f)
                )
            }
        } else {
            elem.pathPoints
        }

        // Proportionally scale text font size on corner drags; edge drags adjust wrap box without changing font size
        val updatedFontSize = if (elem.type == EditorElementType.TEXT && isCorner && elem.normHeight > 1e-4f) {
            val scaleFactor = newNormH / elem.normHeight
            (elem.fontSizePt * scaleFactor).coerceIn(6f, 96f)
        } else {
            elem.fontSizePt
        }

        return elem.copy(
            normX = newNormX,
            normY = newNormY,
            normWidth = newNormW,
            normHeight = newNormH,
            pathPoints = updatedPoints,
            fontSizePt = updatedFontSize
        )
    }

    fun computeRotationDeg(
        elem: EditorElement,
        pointerNormPt: PointF2D,
        pageAspectRatio: Float
    ): Float {
        val refW = pageAspectRatio.coerceAtLeast(0.1f)
        val cx = (elem.normX + elem.normWidth / 2f) * refW
        val cy = elem.normY + elem.normHeight / 2f
        val px = pointerNormPt.x * refW
        val py = pointerNormPt.y
        val angleRad = atan2((py - cy).toDouble(), (px - cx).toDouble())
        // Top handle corresponds to -90 deg in atan2, so add +90 deg
        val deg = Math.toDegrees(angleRad).toFloat() + 90f
        return ((deg % 360f) + 360f) % 360f
    }

    fun computeDrawPathBounds(points: List<PointF2D>): NormalizedBounds {
        if (points.isEmpty()) return NormalizedBounds(0f, 0f, MIN_NORM_WIDTH, MIN_NORM_HEIGHT)
        var minX = 1f
        var minY = 1f
        var maxX = 0f
        var maxY = 0f
        for (p in points) {
            minX = min(minX, p.x)
            minY = min(minY, p.y)
            maxX = max(maxX, p.x)
            maxY = max(maxY, p.y)
        }
        val pad = 0.008f
        val x0 = (minX - pad).coerceIn(0f, 1f - MIN_NORM_WIDTH)
        val y0 = (minY - pad).coerceIn(0f, 1f - MIN_NORM_HEIGHT)
        val w = max(MIN_NORM_WIDTH, (maxX + pad) - x0).coerceAtMost(1f - x0)
        val h = max(MIN_NORM_HEIGHT, (maxY + pad) - y0).coerceAtMost(1f - y0)
        return NormalizedBounds(x0, y0, w, h)
    }

    /**
     * Converts visual top-left normalized bounds `(normX, normY, normW, normH)`
     * into raw unrotated PDF `PDRectangle` for PDF annotations (such as `PDAnnotationLink`),
     * accounting for `rawBox` origin and effective page rotation `(0, 90, 180, 270)`.
     */
    fun visualNormRectToRawPdfRect(
        normX: Float,
        normY: Float,
        normW: Float,
        normH: Float,
        rawBox: PDRectangle,
        totalRotationDeg: Int
    ): PDRectangle {
        val rot = ((totalRotationDeg % 360) + 360) % 360
        val rawW = rawBox.width
        val rawH = rawBox.height
        val originX = rawBox.lowerLeftX
        val originY = rawBox.lowerLeftY
        val visW = if (rot == 90 || rot == 270) rawH else rawW
        val visH = if (rot == 90 || rot == 270) rawW else rawH

        val u0 = normX * visW
        val u1 = (normX + normW) * visW
        val v0 = (1f - normY - normH) * visH
        val v1 = (1f - normY) * visH

        fun mapCorner(u: Float, v: Float): Pair<Float, Float> {
            return when (rot) {
                90 -> (originX + rawW - v) to (originY + u)
                180 -> (originX + rawW - u) to (originY + rawH - v)
                270 -> (originX + v) to (originY + rawH - u)
                else -> (originX + u) to (originY + v)
            }
        }

        val corners = listOf(
            mapCorner(u0, v0),
            mapCorner(u1, v0),
            mapCorner(u1, v1),
            mapCorner(u0, v1)
        )
        val minX = corners.minOf { it.first }
        val maxX = corners.maxOf { it.first }
        val minY = corners.minOf { it.second }
        val maxY = corners.maxOf { it.second }
        return PDRectangle(minX, minY, max(1f, maxX - minX), max(1f, maxY - minY))
    }
}
