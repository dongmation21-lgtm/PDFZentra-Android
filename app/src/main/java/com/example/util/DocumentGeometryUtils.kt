package com.example.util

import com.example.model.QuadPoints
import com.example.model.ScanCornerPoint
import com.example.model.ScanEdgeSide
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Geometric validation and dual-mode crop manipulation utilities (4-Corner & 4-Side Edge).
 * All coordinates operate in normalized image space [0f..1f].
 */
object DocumentGeometryUtils {

    private const val MIN_EDGE_LEN = 0.06f
    private const val MIN_OPPOSITE_SPAN = 0.08f
    private const val MIN_QUAD_AREA = 0.008f

    fun fullFrameQuad(): QuadPoints = QuadPoints(
        topLeft = ScanCornerPoint(0.02f, 0.02f),
        topRight = ScanCornerPoint(0.98f, 0.02f),
        bottomRight = ScanCornerPoint(0.98f, 0.98f),
        bottomLeft = ScanCornerPoint(0.02f, 0.98f)
    )

    fun defaultMarginQuad(): QuadPoints = QuadPoints(
        topLeft = ScanCornerPoint(0.08f, 0.08f),
        topRight = ScanCornerPoint(0.92f, 0.08f),
        bottomRight = ScanCornerPoint(0.92f, 0.92f),
        bottomLeft = ScanCornerPoint(0.08f, 0.92f)
    )

    fun edgeMidpoint(quad: QuadPoints, side: ScanEdgeSide): ScanCornerPoint {
        return when (side) {
            ScanEdgeSide.TOP -> ScanCornerPoint(
                x = (quad.topLeft.x + quad.topRight.x) * 0.5f,
                y = (quad.topLeft.y + quad.topRight.y) * 0.5f
            )
            ScanEdgeSide.BOTTOM -> ScanCornerPoint(
                x = (quad.bottomLeft.x + quad.bottomRight.x) * 0.5f,
                y = (quad.bottomLeft.y + quad.bottomRight.y) * 0.5f
            )
            ScanEdgeSide.LEFT -> ScanCornerPoint(
                x = (quad.topLeft.x + quad.bottomLeft.x) * 0.5f,
                y = (quad.topLeft.y + quad.bottomLeft.y) * 0.5f
            )
            ScanEdgeSide.RIGHT -> ScanCornerPoint(
                x = (quad.topRight.x + quad.bottomRight.x) * 0.5f,
                y = (quad.topRight.y + quad.bottomRight.y) * 0.5f
            )
        }
    }

    /**
     * Checks strict convexity (consistent winding without self-intersection), bounds [0..1],
     * minimum edge length, and minimum polygon area.
     */
    fun isValidConvexQuad(quad: QuadPoints, minEdge: Float = MIN_EDGE_LEN): Boolean {
        val pts = listOf(quad.topLeft, quad.topRight, quad.bottomRight, quad.bottomLeft)
        for (p in pts) {
            if (!p.x.isFinite() || !p.y.isFinite()) return false
            if (p.x < -0.001f || p.x > 1.001f || p.y < -0.001f || p.y > 1.001f) return false
        }

        // Minimum edge lengths and minimum cross-spans
        for (i in 0 until 4) {
            val a = pts[i]
            val b = pts[(i + 1) % 4]
            if (hypot(b.x - a.x, b.y - a.y) < minEdge) return false
        }

        // Strict clockwise winding in image coordinates (+X right, +Y down => cross product > 0)
        var sign = 0
        for (i in 0 until 4) {
            val a = pts[i]
            val b = pts[(i + 1) % 4]
            val c = pts[(i + 2) % 4]
            val cross = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
            if (abs(cross) < 1e-5f) return false
            val s = if (cross > 0f) 1 else -1
            if (sign == 0) sign = s else if (sign != s) return false
        }

        // Top-bottom & left-right ordering check so quad isn't inverted
        val topMidY = (quad.topLeft.y + quad.topRight.y) * 0.5f
        val bottomMidY = (quad.bottomLeft.y + quad.bottomRight.y) * 0.5f
        val leftMidX = (quad.topLeft.x + quad.bottomLeft.x) * 0.5f
        val rightMidX = (quad.topRight.x + quad.bottomRight.x) * 0.5f
        if (bottomMidY - topMidY < MIN_OPPOSITE_SPAN) return false
        if (rightMidX - leftMidX < MIN_OPPOSITE_SPAN) return false

        return quadArea(quad) >= MIN_QUAD_AREA
    }

    fun quadArea(quad: QuadPoints): Float {
        val pts = listOf(quad.topLeft, quad.topRight, quad.bottomRight, quad.bottomLeft)
        var sum = 0f
        for (i in 0 until 4) {
            val a = pts[i]
            val b = pts[(i + 1) % 4]
            sum += (a.x * b.y - b.x * a.y)
        }
        return abs(sum) * 0.5f
    }

    /**
     * Mode A: Moves a single corner (0=TL, 1=TR, 2=BR, 3=BL) safely, preventing edge inversion
     * or invalid non-convex geometry.
     */
    fun moveCornerSafely(
        quad: QuadPoints,
        cornerIndex: Int,
        deltaX: Float,
        deltaY: Float
    ): QuadPoints {
        val clampPt = { p: ScanCornerPoint ->
            ScanCornerPoint(p.x.coerceIn(0f, 1f), p.y.coerceIn(0f, 1f))
        }

        val current = when (cornerIndex) {
            0 -> quad.topLeft
            1 -> quad.topRight
            2 -> quad.bottomRight
            else -> quad.bottomLeft
        }
        val target = clampPt(ScanCornerPoint(current.x + deltaX, current.y + deltaY))

        val candidate = when (cornerIndex) {
            0 -> quad.copy(topLeft = target)
            1 -> quad.copy(topRight = target)
            2 -> quad.copy(bottomRight = target)
            else -> quad.copy(bottomLeft = target)
        }
        if (isValidConvexQuad(candidate)) return candidate

        // Try independent axis slide along X or Y so user doesn't feel stuck near a limit
        val xOnly = clampPt(ScanCornerPoint(current.x + deltaX, current.y))
        val candX = when (cornerIndex) {
            0 -> quad.copy(topLeft = xOnly)
            1 -> quad.copy(topRight = xOnly)
            2 -> quad.copy(bottomRight = xOnly)
            else -> quad.copy(bottomLeft = xOnly)
        }
        if (isValidConvexQuad(candX)) return candX

        val yOnly = clampPt(ScanCornerPoint(current.x, current.y + deltaY))
        val candY = when (cornerIndex) {
            0 -> quad.copy(topLeft = yOnly)
            1 -> quad.copy(topRight = yOnly)
            2 -> quad.copy(bottomRight = yOnly)
            else -> quad.copy(bottomLeft = yOnly)
        }
        if (isValidConvexQuad(candY)) return candY

        return quad
    }

    /**
     * Mode B: Moves an entire edge (TOP, BOTTOM, LEFT, RIGHT) intelligently while preserving
     * document perspective angle, [0..1] image bounds, and strict convexity.
     */
    fun moveEdgeSafely(
        quad: QuadPoints,
        side: ScanEdgeSide,
        deltaX: Float,
        deltaY: Float
    ): QuadPoints {
        return when (side) {
            ScanEdgeSide.TOP -> {
                val maxAllowedDownTL = (quad.bottomLeft.y - MIN_OPPOSITE_SPAN) - quad.topLeft.y
                val maxAllowedDownTR = (quad.bottomRight.y - MIN_OPPOSITE_SPAN) - quad.topRight.y
                val minUpTL = -quad.topLeft.y
                val minUpTR = -quad.topRight.y
                val clampedDy = deltaY.coerceIn(max(minUpTL, minUpTR), min(maxAllowedDownTL, maxAllowedDownTR))
                val candidate = quad.copy(
                    topLeft = ScanCornerPoint(quad.topLeft.x, (quad.topLeft.y + clampedDy).coerceIn(0f, 1f)),
                    topRight = ScanCornerPoint(quad.topRight.x, (quad.topRight.y + clampedDy).coerceIn(0f, 1f))
                )
                if (isValidConvexQuad(candidate)) candidate else quad
            }
            ScanEdgeSide.BOTTOM -> {
                val minUpBL = (quad.topLeft.y + MIN_OPPOSITE_SPAN) - quad.bottomLeft.y
                val minUpBR = (quad.topRight.y + MIN_OPPOSITE_SPAN) - quad.bottomRight.y
                val maxDownBL = 1f - quad.bottomLeft.y
                val maxDownBR = 1f - quad.bottomRight.y
                val clampedDy = deltaY.coerceIn(max(minUpBL, minUpBR), min(maxDownBL, maxDownBR))
                val candidate = quad.copy(
                    bottomLeft = ScanCornerPoint(quad.bottomLeft.x, (quad.bottomLeft.y + clampedDy).coerceIn(0f, 1f)),
                    bottomRight = ScanCornerPoint(quad.bottomRight.x, (quad.bottomRight.y + clampedDy).coerceIn(0f, 1f))
                )
                if (isValidConvexQuad(candidate)) candidate else quad
            }
            ScanEdgeSide.LEFT -> {
                val maxRightTL = (quad.topRight.x - MIN_OPPOSITE_SPAN) - quad.topLeft.x
                val maxRightBL = (quad.bottomRight.x - MIN_OPPOSITE_SPAN) - quad.bottomLeft.x
                val minLeftTL = -quad.topLeft.x
                val minLeftBL = -quad.bottomLeft.x
                val clampedDx = deltaX.coerceIn(max(minLeftTL, minLeftBL), min(maxRightTL, maxRightBL))
                val candidate = quad.copy(
                    topLeft = ScanCornerPoint((quad.topLeft.x + clampedDx).coerceIn(0f, 1f), quad.topLeft.y),
                    bottomLeft = ScanCornerPoint((quad.bottomLeft.x + clampedDx).coerceIn(0f, 1f), quad.bottomLeft.y)
                )
                if (isValidConvexQuad(candidate)) candidate else quad
            }
            ScanEdgeSide.RIGHT -> {
                val minLeftTR = (quad.topLeft.x + MIN_OPPOSITE_SPAN) - quad.topRight.x
                val minLeftBR = (quad.bottomLeft.x + MIN_OPPOSITE_SPAN) - quad.bottomRight.x
                val maxRightTR = 1f - quad.topRight.x
                val maxRightBR = 1f - quad.bottomRight.x
                val clampedDx = deltaX.coerceIn(max(minLeftTR, minLeftBR), min(maxRightTR, maxRightBR))
                val candidate = quad.copy(
                    topRight = ScanCornerPoint((quad.topRight.x + clampedDx).coerceIn(0f, 1f), quad.topRight.y),
                    bottomRight = ScanCornerPoint((quad.bottomRight.x + clampedDx).coerceIn(0f, 1f), quad.bottomRight.y)
                )
                if (isValidConvexQuad(candidate)) candidate else quad
            }
        }
    }

    /**
     * Orders 4 arbitrary corner candidates cleanly into TL, TR, BR, BL in normalized coordinates.
     */
    fun orderCornersClockwise(points: List<ScanCornerPoint>): QuadPoints {
        if (points.size != 4) return defaultMarginQuad()
        val cx = points.sumOf { it.x.toDouble() }.toFloat() / 4f
        val cy = points.sumOf { it.y.toDouble() }.toFloat() / 4f
        val sorted = points.sortedBy { kotlin.math.atan2((it.y - cy).toDouble(), (it.x - cx).toDouble()) }
        // In screen coords (+X right, +Y down), atan2 starting from -PI:
        // topLeft ~ -3PI/4, topRight ~ -PI/4, bottomRight ~ +PI/4, bottomLeft ~ +3PI/4
        val tlIndex = sorted.indices.minByOrNull { sorted[it].x + sorted[it].y } ?: 0
        val tl = sorted[tlIndex]
        val tr = sorted[(tlIndex + 1) % 4]
        val br = sorted[(tlIndex + 2) % 4]
        val bl = sorted[(tlIndex + 3) % 4]
        val ordered = QuadPoints(
            topLeft = ScanCornerPoint(tl.x.coerceIn(0f, 1f), tl.y.coerceIn(0f, 1f)),
            topRight = ScanCornerPoint(tr.x.coerceIn(0f, 1f), tr.y.coerceIn(0f, 1f)),
            bottomRight = ScanCornerPoint(br.x.coerceIn(0f, 1f), br.y.coerceIn(0f, 1f)),
            bottomLeft = ScanCornerPoint(bl.x.coerceIn(0f, 1f), bl.y.coerceIn(0f, 1f))
        )
        return if (isValidConvexQuad(ordered)) ordered else defaultMarginQuad()
    }

    fun maxCornerDisplacement(a: QuadPoints, b: QuadPoints): Float {
        return maxOf(
            hypot(a.topLeft.x - b.topLeft.x, a.topLeft.y - b.topLeft.y),
            hypot(a.topRight.x - b.topRight.x, a.topRight.y - b.topRight.y),
            hypot(a.bottomRight.x - b.bottomRight.x, a.bottomRight.y - b.bottomRight.y),
            hypot(a.bottomLeft.x - b.bottomLeft.x, a.bottomLeft.y - b.bottomLeft.y)
        )
    }

    fun smoothQuad(previous: QuadPoints?, current: QuadPoints, alpha: Float = 0.38f): QuadPoints {
        if (previous == null) return current
        val lerp = { p: Float, c: Float -> (p + (c - p) * alpha).coerceIn(0f, 1f) }
        val smoothed = QuadPoints(
            topLeft = ScanCornerPoint(lerp(previous.topLeft.x, current.topLeft.x), lerp(previous.topLeft.y, current.topLeft.y)),
            topRight = ScanCornerPoint(lerp(previous.topRight.x, current.topRight.x), lerp(previous.topRight.y, current.topRight.y)),
            bottomRight = ScanCornerPoint(lerp(previous.bottomRight.x, current.bottomRight.x), lerp(previous.bottomRight.y, current.bottomRight.y)),
            bottomLeft = ScanCornerPoint(lerp(previous.bottomLeft.x, current.bottomLeft.x), lerp(previous.bottomLeft.y, current.bottomLeft.y))
        )
        return if (isValidConvexQuad(smoothed)) smoothed else current
    }
}
