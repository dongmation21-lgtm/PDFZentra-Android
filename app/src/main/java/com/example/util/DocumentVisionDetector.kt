package com.example.util

import android.graphics.Bitmap
import android.graphics.Color
import androidx.camera.core.ImageProxy
import com.example.model.CameraScanStatus
import com.example.model.LiveDocumentDetectionState
import com.example.model.QuadPoints
import com.example.model.ScanCornerPoint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure-Kotlin real-time computer vision document boundary detector.
 *
 * Uses multi-pass Gaussian smoothing, Sobel edge magnitude, integral-image local contrast,
 * border-referenced saliency segmentation, morphological closing, connected-component extraction,
 * Andrew's monotone-chain convex hull, and minimum-area 4-corner polygon pruning.
 */
object DocumentVisionDetector {

    data class DetectionResult(
        val quad: QuadPoints,
        val confidence: Float,
        val areaFraction: Float
    )

    data class LumaFrame(
        val width: Int,
        val height: Int,
        val data: IntArray
    )

    private const val ANALYSIS_MAX_DIM = 192

    fun detectDocumentQuadOrNull(bitmap: Bitmap): DetectionResult? {
        if (bitmap.width < 32 || bitmap.height < 32) return null
        val frame = bitmapToDownsampledLuma(bitmap, ANALYSIS_MAX_DIM)
        return detectFromLuma(frame)
    }

    fun detectDocumentCorners(bitmap: Bitmap): QuadPoints {
        return detectDocumentQuadOrNull(bitmap)?.quad ?: DocumentGeometryUtils.defaultMarginQuad()
    }

    /**
     * Extracts rotated downsampled luma directly from CameraX YUV_420_888 ImageProxy Y-plane
     * with zero full-resolution Bitmap allocation.
     */
    fun extractRotatedLuma(imageProxy: ImageProxy, isFrontCamera: Boolean = false): LumaFrame? {
        val plane = imageProxy.planes.firstOrNull() ?: return null
        val srcW = imageProxy.width
        val srcH = imageProxy.height
        if (srcW <= 0 || srcH <= 0) return null

        val rot = ((imageProxy.imageInfo.rotationDegrees % 360) + 360) % 360
        val outSrcW = if (rot == 90 || rot == 270) srcH else srcW
        val outSrcH = if (rot == 90 || rot == 270) srcW else srcH

        val scale = ANALYSIS_MAX_DIM.toFloat() / max(outSrcW, outSrcH).toFloat()
        val dstW = max(32, (outSrcW * scale).roundToInt())
        val dstH = max(32, (outSrcH * scale).roundToInt())

        val buffer = plane.buffer
        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride
        val out = IntArray(dstW * dstH)

        for (dy in 0 until dstH) {
            val ny = dy.toFloat() / (dstH - 1).coerceAtLeast(1)
            for (dx in 0 until dstW) {
                val nxRaw = dx.toFloat() / (dstW - 1).coerceAtLeast(1)
                val nx = if (isFrontCamera) 1f - nxRaw else nxRaw

                val (sxNorm, syNorm) = when (rot) {
                    90 -> Pair(ny, 1f - nx)
                    180 -> Pair(1f - nx, 1f - ny)
                    270 -> Pair(1f - ny, nx)
                    else -> Pair(nx, ny)
                }

                val sx = (sxNorm * (srcW - 1)).roundToInt().coerceIn(0, srcW - 1)
                val sy = (syNorm * (srcH - 1)).roundToInt().coerceIn(0, srcH - 1)
                val idx = sy * rowStride + sx * pixelStride
                out[dy * dstW + dx] = if (idx in 0 until buffer.limit()) {
                    buffer.get(idx).toInt() and 0xFF
                } else {
                    0
                }
            }
        }
        return LumaFrame(dstW, dstH, out)
    }

    fun bitmapToDownsampledLuma(bitmap: Bitmap, maxDim: Int = ANALYSIS_MAX_DIM): LumaFrame {
        val bw = bitmap.width
        val bh = bitmap.height
        val scale = min(1f, maxDim.toFloat() / max(bw, bh).toFloat())
        val dstW = max(32, (bw * scale).roundToInt())
        val dstH = max(32, (bh * scale).roundToInt())

        val pixels = IntArray(bw * bh)
        bitmap.getPixels(pixels, 0, bw, 0, 0, bw, bh)

        val luma = IntArray(dstW * dstH)
        for (dy in 0 until dstH) {
            val sy = ((dy.toFloat() + 0.5f) * bh / dstH).toInt().coerceIn(0, bh - 1)
            val srcRow = sy * bw
            val dstRow = dy * dstW
            for (dx in 0 until dstW) {
                val sx = ((dx.toFloat() + 0.5f) * bw / dstW).toInt().coerceIn(0, bw - 1)
                val c = pixels[srcRow + sx]
                val r = Color.red(c)
                val g = Color.green(c)
                val b = Color.blue(c)
                luma[dstRow + dx] = (77 * r + 150 * g + 29 * b) shr 8
            }
        }
        return LumaFrame(dstW, dstH, luma)
    }

    fun computeMeanFrameDelta(a: LumaFrame?, b: LumaFrame?): Float {
        if (a == null || b == null || a.width != b.width || a.height != b.height) return 0f
        var diffSum = 0L
        var count = 0
        val step = 4
        var i = 0
        while (i < a.data.size) {
            diffSum += abs(a.data[i] - b.data[i])
            count++
            i += step
        }
        return if (count == 0) 0f else diffSum.toFloat() / count.toFloat()
    }

    fun detectFromLuma(frame: LumaFrame): DetectionResult? {
        val w = frame.width
        val h = frame.height
        if (w < 32 || h < 32) return null

        // 1. Two-pass 3x3 Gaussian blur to suppress patterned/woodgrain noise while keeping document edges crisp
        val smooth1 = gaussianBlur3x3(frame.data, w, h)
        val smooth = gaussianBlur3x3(smooth1, w, h)

        // 2. Sobel gradient magnitude map
        val grad = computeSobelMagnitude(smooth, w, h)

        // Reject completely flat/featureless scenes (blank walls/dark lens cover)
        var maxGrad = 0
        var sumGrad = 0L
        for (v in grad) {
            if (v > maxGrad) maxGrad = v
            sumGrad += v
        }
        if (maxGrad < 26) return null

        val candidates = mutableListOf<DetectionResult>()

        // 3A. Border-contrast foreground mask (bright or dark sheet vs outer desk background)
        extractBorderContrastCandidates(smooth, grad, w, h, candidates)

        // 3B. Local adaptive brightness & shadow-resilient segmentation (handles uneven lighting/shadows)
        extractAdaptiveRegionCandidates(smooth, grad, w, h, candidates)

        // 3C. Closed edge-contour region segmentation (handles low-contrast colored ID cards & textured desks)
        extractEdgeBoundedCandidates(smooth, grad, w, h, candidates)

        return candidates.maxByOrNull { it.confidence * (0.65f + 0.35f * min(1f, it.areaFraction / 0.55f)) }
    }

    private fun extractBorderContrastCandidates(
        smooth: IntArray,
        grad: IntArray,
        w: Int,
        h: Int,
        out: MutableList<DetectionResult>
    ) {
        // Estimate background luma from the outer 4-pixel perimeter
        val borderSamples = ArrayList<Int>(w * 4 + h * 4)
        for (x in 0 until w) {
            borderSamples.add(smooth[x])
            borderSamples.add(smooth[(h - 1) * w + x])
        }
        for (y in 2 until h - 2) {
            borderSamples.add(smooth[y * w + 1])
            borderSamples.add(smooth[y * w + (w - 2)])
        }
        borderSamples.sort()
        val bgMedian = borderSamples[borderSamples.size / 2]

        // Build polarity masks: lighter-than-border AND darker-than-border
        val diffHist = IntArray(256)
        for (i in smooth.indices) {
            diffHist[abs(smooth[i] - bgMedian).coerceIn(0, 255)]++
        }
        // Adaptive contrast threshold using Otsu-like split or percentile
        val thresh = max(18, computeOtsuThreshold(diffHist, smooth.size))

        val lightMask = BooleanArray(w * h)
        val darkMask = BooleanArray(w * h)
        for (i in smooth.indices) {
            val d = smooth[i] - bgMedian
            if (d >= thresh) lightMask[i] = true
            else if (-d >= thresh) darkMask[i] = true
        }

        evaluateMaskForQuads(morphClose3x3(lightMask, w, h), smooth, grad, w, h, out)
        evaluateMaskForQuads(morphClose3x3(darkMask, w, h), smooth, grad, w, h, out)
    }

    private fun extractAdaptiveRegionCandidates(
        smooth: IntArray,
        grad: IntArray,
        w: Int,
        h: Int,
        out: MutableList<DetectionResult>
    ) {
        // Integral image for shadow-resilient local contrast
        val integral = LongArray((w + 1) * (h + 1))
        for (y in 0 until h) {
            var rowSum = 0L
            for (x in 0 until w) {
                rowSum += smooth[y * w + x]
                integral[(y + 1) * (w + 1) + (x + 1)] = integral[y * (w + 1) + (x + 1)] + rowSum
            }
        }

        val r = max(10, min(w, h) / 6)
        val mask = BooleanArray(w * h)
        for (y in 0 until h) {
            val y0 = max(0, y - r)
            val y1 = min(h - 1, y + r)
            for (x in 0 until w) {
                val x0 = max(0, x - r)
                val x1 = min(w - 1, x + r)
                val area = ((x1 - x0 + 1) * (y1 - y0 + 1)).toLong()
                val sum = integral[(y1 + 1) * (w + 1) + (x1 + 1)] -
                    integral[y0 * (w + 1) + (x1 + 1)] -
                    integral[(y1 + 1) * (w + 1) + x0] +
                    integral[y0 * (w + 1) + x0]
                val localMean = (sum / area).toInt()
                if (smooth[y * w + x] > localMean + 6) {
                    mask[y * w + x] = true
                }
            }
        }
        evaluateMaskForQuads(morphClose3x3(mask, w, h), smooth, grad, w, h, out)
    }

    private fun extractEdgeBoundedCandidates(
        smooth: IntArray,
        grad: IntArray,
        w: Int,
        h: Int,
        out: MutableList<DetectionResult>
    ) {
        val hist = IntArray(256)
        for (v in grad) hist[v.coerceIn(0, 255)]++
        val targetEdges = (w * h * 0.11f).toInt()
        var acc = 0
        var edgeThresh = 32
        for (v in 255 downTo 18) {
            acc += hist[v]
            if (acc >= targetEdges) {
                edgeThresh = v
                break
            }
        }

        // Dilate strong edge pixels once to close hairline breaks
        val rawEdges = BooleanArray(w * h)
        for (i in grad.indices) {
            if (grad[i] >= edgeThresh) rawEdges[i] = true
        }
        val thickEdges = dilate3x3(rawEdges, w, h)

        // Flood fill external background starting from frame perimeter
        val visited = BooleanArray(w * h)
        val queue = IntArray(w * h)
        var head = 0
        var tail = 0
        fun enqueue(idx: Int) {
            if (!visited[idx] && !thickEdges[idx]) {
                visited[idx] = true
                queue[tail++] = idx
            }
        }
        for (x in 0 until w) {
            enqueue(x)
            enqueue((h - 1) * w + x)
        }
        for (y in 0 until h) {
            enqueue(y * w)
            enqueue(y * w + (w - 1))
        }
        while (head < tail) {
            val cur = queue[head++]
            val cx = cur % w
            val cy = cur / w
            if (cx > 0) enqueue(cur - 1)
            if (cx < w - 1) enqueue(cur + 1)
            if (cy > 0) enqueue(cur - w)
            if (cy < h - 1) enqueue(cur + w)
        }

        val interiorMask = BooleanArray(w * h)
        for (i in interiorMask.indices) {
            if (!visited[i]) interiorMask[i] = true
        }
        evaluateMaskForQuads(interiorMask, smooth, grad, w, h, out)
    }

    private fun evaluateMaskForQuads(
        mask: BooleanArray,
        smooth: IntArray,
        grad: IntArray,
        w: Int,
        h: Int,
        out: MutableList<DetectionResult>
    ) {
        val totalPixels = (w * h).toFloat()
        val visited = BooleanArray(w * h)
        val queue = IntArray(w * h)
        val boundaryPts = ArrayList<Pair<Int, Int>>(1024)

        val components = ArrayList<Pair<Int, List<Pair<Int, Int>>>>()

        for (start in mask.indices) {
            if (!mask[start] || visited[start]) continue
            var head = 0
            var tail = 0
            visited[start] = true
            queue[tail++] = start
            boundaryPts.clear()

            while (head < tail) {
                val cur = queue[head++]
                val x = cur % w
                val y = cur / w

                var isBoundary = (x == 0 || x == w - 1 || y == 0 || y == h - 1)
                if (x > 0) {
                    val n = cur - 1
                    if (!mask[n]) isBoundary = true
                    else if (!visited[n]) {
                        visited[n] = true
                        queue[tail++] = n
                    }
                }
                if (x < w - 1) {
                    val n = cur + 1
                    if (!mask[n]) isBoundary = true
                    else if (!visited[n]) {
                        visited[n] = true
                        queue[tail++] = n
                    }
                }
                if (y > 0) {
                    val n = cur - w
                    if (!mask[n]) isBoundary = true
                    else if (!visited[n]) {
                        visited[n] = true
                        queue[tail++] = n
                    }
                }
                if (y < h - 1) {
                    val n = cur + w
                    if (!mask[n]) isBoundary = true
                    else if (!visited[n]) {
                        visited[n] = true
                        queue[tail++] = n
                    }
                }
                if (isBoundary) {
                    boundaryPts.add(Pair(x, y))
                }
            }

            val areaFrac = tail / totalPixels
            if (areaFrac in 0.065f..0.93f && boundaryPts.size >= 16) {
                components.add(Pair(tail, boundaryPts.toList()))
            }
        }

        // Inspect top 3 largest valid components
        components.sortByDescending { it.first }
        for (i in 0 until min(3, components.size)) {
            val (compPixels, pts) = components[i]
            val hull = convexHull(pts)
            val quad = simplifyHullToQuad(hull, w, h) ?: continue
            val validated = validateAndScoreQuad(quad, compPixels / totalPixels, smooth, grad, w, h)
            if (validated != null) {
                out.add(validated)
            }
        }
    }

    private fun validateAndScoreQuad(
        quad: QuadPoints,
        compAreaFrac: Float,
        smooth: IntArray,
        grad: IntArray,
        w: Int,
        h: Int
    ): DetectionResult? {
        if (!DocumentGeometryUtils.isValidConvexQuad(quad, minEdge = 0.08f)) return null
        val polyArea = DocumentGeometryUtils.quadArea(quad)
        if (polyArea !in 0.07f..0.93f) return null

        // Rectangular fill coherence: true paper fills most of its convex hull quad
        val fillRatio = (compAreaFrac / polyArea).coerceIn(0f, 1.5f)
        if (fillRatio < 0.62f) return null

        val corners = listOf(quad.topLeft, quad.topRight, quad.bottomRight, quad.bottomLeft)

        // Ensure not just snapping blindly to the extreme 4 image borders (blank table/wall guard)
        val nonBorderCorners = corners.count { c ->
            c.x > 0.02f && c.x < 0.98f && c.y > 0.02f && c.y < 0.98f
        }
        if (nonBorderCorners < 2 && polyArea > 0.86f) return null

        // Check interior corner angles: realistic perspective quads stay in 32..148 degrees
        for (i in 0 until 4) {
            val prev = corners[(i + 3) % 4]
            val cur = corners[i]
            val next = corners[(i + 1) % 4]
            val v1x = prev.x - cur.x
            val v1y = prev.y - cur.y
            val v2x = next.x - cur.x
            val v2y = next.y - cur.y
            val l1 = hypot(v1x, v1y)
            val l2 = hypot(v2x, v2y)
            if (l1 < 1e-4f || l2 < 1e-4f) return null
            val cosA = ((v1x * v2x + v1y * v2y) / (l1 * l2)).coerceIn(-1f, 1f)
            val angleDeg = (acos(cosA.toDouble()) * 180.0 / PI).toFloat()
            if (angleDeg < 32f || angleDeg > 148f) return null
        }

        // Aspect ratio bounds (receipts, A4, ID cards, landscape forms)
        val avgW = (hypot(quad.topRight.x - quad.topLeft.x, quad.topRight.y - quad.topLeft.y) +
            hypot(quad.bottomRight.x - quad.bottomLeft.x, quad.bottomRight.y - quad.bottomLeft.y)) * 0.5f * w
        val avgH = (hypot(quad.bottomLeft.x - quad.topLeft.x, quad.bottomLeft.y - quad.topLeft.y) +
            hypot(quad.bottomRight.x - quad.topRight.x, quad.bottomRight.y - quad.topRight.y)) * 0.5f * h
        if (avgW < 10f || avgH < 10f) return null
        val aspect = avgW / avgH
        if (aspect !in 0.25f..3.6f) return null

        // Edge gradient & inside/outside step contrast verification along all 4 boundaries
        val samplesPerEdge = 20
        var totalEdgeGrad = 0f
        var strongEdgeHits = 0
        var totalSamples = 0
        var perEdgeStrongMin = 1f

        val edgeOffsetPx = 4f
        for (e in 0 until 4) {
            val a = corners[e]
            val b = corners[(e + 1) % 4]
            val dx = (b.x - a.x) * w
            val dy = (b.y - a.y) * h
            val len = hypot(dx, dy).coerceAtLeast(1f)
            // Normal pointing inside the clockwise polygon (in image +Y down: (-dy, dx))
            val nx = -dy / len
            val ny = dx / len

            var edgeHits = 0
            for (s in 1 until samplesPerEdge) {
                val t = s.toFloat() / samplesPerEdge
                val px = (a.x + (b.x - a.x) * t) * (w - 1)
                val py = (a.y + (b.y - a.y) * t) * (h - 1)

                val ix = px.roundToInt().coerceIn(1, w - 2)
                val iy = py.roundToInt().coerceIn(1, h - 2)

                // Check max gradient in 3x3 around boundary line
                var localMaxG = 0
                for (oy in -1..1) {
                    for (ox in -1..1) {
                        val g = grad[(iy + oy) * w + (ix + ox)]
                        if (g > localMaxG) localMaxG = g
                    }
                }

                // Sample contrast across edge (inside vs outside)
                val inX = (px + nx * edgeOffsetPx).roundToInt().coerceIn(0, w - 1)
                val inY = (py + ny * edgeOffsetPx).roundToInt().coerceIn(0, h - 1)
                val outX = (px - nx * edgeOffsetPx).roundToInt().coerceIn(0, w - 1)
                val outY = (py - ny * edgeOffsetPx).roundToInt().coerceIn(0, h - 1)
                val stepContrast = abs(smooth[inY * w + inX] - smooth[outY * w + outX])

                totalEdgeGrad += localMaxG
                if (localMaxG >= 18 || stepContrast >= 14) {
                    strongEdgeHits++
                    edgeHits++
                }
                totalSamples++
            }
            val ratio = edgeHits.toFloat() / (samplesPerEdge - 1)
            if (ratio < perEdgeStrongMin) perEdgeStrongMin = ratio
        }

        if (totalSamples == 0) return null
        val edgeSupportRatio = strongEdgeHits.toFloat() / totalSamples.toFloat()
        val meanGrad = totalEdgeGrad / totalSamples.toFloat()

        // Require meaningful gradient across the boundary (prevents random noise/floor lock)
        if (edgeSupportRatio < 0.48f || perEdgeStrongMin < 0.25f || meanGrad < 14f) return null

        val confidence = ((edgeSupportRatio * 0.55f) + (min(1f, meanGrad / 75f) * 0.30f) + (min(1f, fillRatio) * 0.15f))
            .coerceIn(0f, 1f)
        return DetectionResult(quad = quad, confidence = confidence, areaFraction = polyArea)
    }

    private fun convexHull(points: List<Pair<Int, Int>>): List<Pair<Int, Int>> {
        if (points.size <= 3) return points
        val sorted = points.distinct().sortedWith(compareBy({ it.first }, { it.second }))
        if (sorted.size <= 3) return sorted

        fun cross(o: Pair<Int, Int>, a: Pair<Int, Int>, b: Pair<Int, Int>): Long {
            return (a.first - o.first).toLong() * (b.second - o.second).toLong() -
                (a.second - o.second).toLong() * (b.first - o.first).toLong()
        }

        val lower = ArrayList<Pair<Int, Int>>(sorted.size)
        for (p in sorted) {
            while (lower.size >= 2 && cross(lower[lower.size - 2], lower[lower.size - 1], p) <= 0L) {
                lower.removeAt(lower.size - 1)
            }
            lower.add(p)
        }
        val upper = ArrayList<Pair<Int, Int>>(sorted.size)
        for (i in sorted.indices.reversed()) {
            val p = sorted[i]
            while (upper.size >= 2 && cross(upper[upper.size - 2], upper[upper.size - 1], p) <= 0L) {
                upper.removeAt(upper.size - 1)
            }
            upper.add(p)
        }
        lower.removeAt(lower.size - 1)
        upper.removeAt(upper.size - 1)
        lower.addAll(upper)
        return lower
    }

    private fun simplifyHullToQuad(hull: List<Pair<Int, Int>>, w: Int, h: Int): QuadPoints? {
        if (hull.size < 4) return null
        val poly = hull.map { ScanCornerPoint(it.first.toFloat() / (w - 1), it.second.toFloat() / (h - 1)) }
            .toMutableList()

        // Iteratively remove the vertex contributing the smallest triangle area until 4 vertices remain.
        // This preserves skewed/tilted rectangular corners far more accurately than bounding-box heuristics.
        while (poly.size > 4) {
            var minArea = Float.MAX_VALUE
            var removeIdx = 0
            val n = poly.size
            for (i in 0 until n) {
                val a = poly[(i + n - 1) % n]
                val b = poly[i]
                val c = poly[(i + 1) % n]
                val triArea = abs((b.x - a.x) * (c.y - a.y) - (c.x - a.x) * (b.y - a.y))
                if (triArea < minArea) {
                    minArea = triArea
                    removeIdx = i
                }
            }
            poly.removeAt(removeIdx)
        }

        return DocumentGeometryUtils.orderCornersClockwise(poly)
    }

    private fun gaussianBlur3x3(src: IntArray, w: Int, h: Int): IntArray {
        val dst = IntArray(w * h)
        for (y in 0 until h) {
            val y0 = max(0, y - 1)
            val y2 = min(h - 1, y + 1)
            for (x in 0 until w) {
                val x0 = max(0, x - 1)
                val x2 = min(w - 1, x + 1)
                val sum =
                    src[y0 * w + x0] + 2 * src[y0 * w + x] + src[y0 * w + x2] +
                    2 * src[y * w + x0] + 4 * src[y * w + x] + 2 * src[y * w + x2] +
                    src[y2 * w + x0] + 2 * src[y2 * w + x] + src[y2 * w + x2]
                dst[y * w + x] = sum shr 4
            }
        }
        return dst
    }

    private fun computeSobelMagnitude(src: IntArray, w: Int, h: Int): IntArray {
        val grad = IntArray(w * h)
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val tl = src[(y - 1) * w + (x - 1)]
                val tc = src[(y - 1) * w + x]
                val tr = src[(y - 1) * w + (x + 1)]
                val ml = src[y * w + (x - 1)]
                val mr = src[y * w + (x + 1)]
                val bl = src[(y + 1) * w + (x - 1)]
                val bc = src[(y + 1) * w + x]
                val br = src[(y + 1) * w + (x + 1)]

                val gx = -tl + tr - 2 * ml + 2 * mr - bl + br
                val gy = -tl - 2 * tc - tr + bl + 2 * bc + br
                grad[y * w + x] = min(255, (abs(gx) + abs(gy)) shr 2)
            }
        }
        return grad
    }

    private fun dilate3x3(src: BooleanArray, w: Int, h: Int): BooleanArray {
        val dst = BooleanArray(w * h)
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val idx = y * w + x
                if (src[idx] || src[idx - 1] || src[idx + 1] || src[idx - w] || src[idx + w] ||
                    src[idx - w - 1] || src[idx - w + 1] || src[idx + w - 1] || src[idx + w + 1]
                ) {
                    dst[idx] = true
                }
            }
        }
        return dst
    }

    private fun erode3x3(src: BooleanArray, w: Int, h: Int): BooleanArray {
        val dst = BooleanArray(w * h)
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val idx = y * w + x
                if (src[idx] && src[idx - 1] && src[idx + 1] && src[idx - w] && src[idx + w] &&
                    src[idx - w - 1] && src[idx - w + 1] && src[idx + w - 1] && src[idx + w + 1]
                ) {
                    dst[idx] = true
                }
            }
        }
        return dst
    }

    private fun morphClose3x3(src: BooleanArray, w: Int, h: Int): BooleanArray {
        return erode3x3(dilate3x3(src, w, h), w, h)
    }

    private fun computeOtsuThreshold(hist: IntArray, total: Int): Int {
        var sum = 0.0
        for (i in 0 until 256) sum += i * hist[i].toDouble()
        var sumB = 0.0
        var wB = 0
        var maxVar = 0.0
        var best = 24
        for (t in 0 until 256) {
            wB += hist[t]
            if (wB == 0) continue
            val wF = total - wB
            if (wF == 0) break
            sumB += t * hist[t].toDouble()
            val mB = sumB / wB
            val mF = (sum - sumB) / wF
            val between = wB.toDouble() * wF.toDouble() * (mB - mF) * (mB - mF)
            if (between > maxVar) {
                maxVar = between
                best = t
            }
        }
        return best
    }

    /**
     * Real-time temporal smoothing, camera-shake rejection, and auto-capture trigger tracker.
     */
    class LiveDocumentTracker(
        private val holdDurationMs: Long = 800L,
        private val captureCooldownMs: Long = 2200L,
        private val notDetectedGraceMs: Long = 3200L
    ) {
        private var smoothedQuad: QuadPoints? = null
        private var prevLuma: LumaFrame? = null
        private var steadyStartMs: Long = -1L
        private var lastDetectedMs: Long = -1L
        private var lastCaptureTriggeredMs: Long = 0L

        fun reset(nowMs: Long = System.currentTimeMillis()) {
            smoothedQuad = null
            prevLuma = null
            steadyStartMs = -1L
            lastDetectedMs = nowMs
        }

        data class TrackerStepResult(
            val uiState: LiveDocumentDetectionState,
            val shouldTriggerAutoCapture: Boolean
        )

        fun onFrameAnalyzed(
            frame: LumaFrame,
            autoCaptureEnabled: Boolean,
            isCurrentlyCapturing: Boolean,
            nowMs: Long = System.currentTimeMillis()
        ): TrackerStepResult {
            if (lastDetectedMs < 0L) lastDetectedMs = nowMs

            if (isCurrentlyCapturing) {
                return TrackerStepResult(
                    uiState = LiveDocumentDetectionState(
                        status = CameraScanStatus.CAPTURING,
                        detectedQuad = smoothedQuad,
                        confidence = 1f,
                        stabilityProgress = 1f,
                        isDocumentLocked = true
                    ),
                    shouldTriggerAutoCapture = false
                )
            }

            val motionDelta = computeMeanFrameDelta(prevLuma, frame)
            prevLuma = frame

            val detection = detectFromLuma(frame)
            if (detection == null) {
                steadyStartMs = -1L
                // Brief grace period before clearing overlay on single blurry frame
                if (nowMs - lastDetectedMs > 450L) {
                    smoothedQuad = null
                }
                val status = if (nowMs - lastDetectedMs >= notDetectedGraceMs) {
                    CameraScanStatus.NOT_DETECTED
                } else {
                    CameraScanStatus.LOOKING
                }
                return TrackerStepResult(
                    uiState = LiveDocumentDetectionState(
                        status = status,
                        detectedQuad = smoothedQuad,
                        confidence = 0f,
                        stabilityProgress = 0f,
                        isDocumentLocked = false
                    ),
                    shouldTriggerAutoCapture = false
                )
            }

            lastDetectedMs = nowMs
            val prevQuad = smoothedQuad
            val nextQuad = DocumentGeometryUtils.smoothQuad(prevQuad, detection.quad, alpha = 0.40f)
            val cornerShift = if (prevQuad != null) {
                DocumentGeometryUtils.maxCornerDisplacement(prevQuad, detection.quad)
            } else {
                1f
            }
            smoothedQuad = nextQuad

            // Must be steady in both camera frame pixels & quad boundary corners
            val isSteadyFrame = motionDelta < 9.5f && cornerShift < 0.025f && detection.confidence >= 0.54f
            if (!isSteadyFrame) {
                steadyStartMs = -1L
                return TrackerStepResult(
                    uiState = LiveDocumentDetectionState(
                        status = CameraScanStatus.DETECTED,
                        detectedQuad = nextQuad,
                        confidence = detection.confidence,
                        stabilityProgress = 0f,
                        isDocumentLocked = true
                    ),
                    shouldTriggerAutoCapture = false
                )
            }

            if (steadyStartMs < 0L) {
                steadyStartMs = nowMs
            }

            val elapsedSteady = (nowMs - steadyStartMs).coerceAtLeast(0L)
            val progress = (elapsedSteady.toFloat() / holdDurationMs.toFloat()).coerceIn(0f, 1f)
            val cooldownReady = (nowMs - lastCaptureTriggeredMs) >= captureCooldownMs

            if (autoCaptureEnabled && progress >= 1f && cooldownReady) {
                lastCaptureTriggeredMs = nowMs
                steadyStartMs = -1L
                return TrackerStepResult(
                    uiState = LiveDocumentDetectionState(
                        status = CameraScanStatus.CAPTURING,
                        detectedQuad = nextQuad,
                        confidence = detection.confidence,
                        stabilityProgress = 1f,
                        isDocumentLocked = true
                    ),
                    shouldTriggerAutoCapture = true
                )
            }

            return TrackerStepResult(
                uiState = LiveDocumentDetectionState(
                    status = if (autoCaptureEnabled && elapsedSteady >= 160L) {
                        CameraScanStatus.HOLD_STEADY
                    } else {
                        CameraScanStatus.DETECTED
                    },
                    detectedQuad = nextQuad,
                    confidence = detection.confidence,
                    stabilityProgress = if (autoCaptureEnabled) progress else 0f,
                    isDocumentLocked = true
                ),
                shouldTriggerAutoCapture = false
            )
        }
    }
}
