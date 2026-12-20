package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import com.example.model.QuadPoints
import com.example.model.ScanAdjustmentParams
import com.example.model.ScanEnhancementMode
import com.example.model.ScanExportQuality
import com.example.model.ScannedPageItem
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * High-quality document image processing, perspective correction, enhancement filters,
 * and searchable OCR PDF export engine for PDFZentra Document Scanner.
 */
object DocumentImageProcessor {

    data class PdfExportOutcome(
        val file: File,
        val pageCount: Int,
        val ocrRequested: Boolean,
        val ocrAppliedPages: Int
    )

    fun warpPerspective(
        source: Bitmap,
        corners: QuadPoints,
        rotationDegrees: Int,
        maxDimension: Int = 2600
    ): Bitmap {
        val safeCorners = if (DocumentGeometryUtils.isValidConvexQuad(corners)) {
            corners
        } else {
            DocumentGeometryUtils.defaultMarginQuad()
        }

        val srcW = source.width.toFloat()
        val srcH = source.height.toFloat()

        val tlX = safeCorners.topLeft.x * srcW
        val tlY = safeCorners.topLeft.y * srcH
        val trX = safeCorners.topRight.x * srcW
        val trY = safeCorners.topRight.y * srcH
        val brX = safeCorners.bottomRight.x * srcW
        val brY = safeCorners.bottomRight.y * srcH
        val blX = safeCorners.bottomLeft.x * srcW
        val blY = safeCorners.bottomLeft.y * srcH

        val widthTop = hypot(trX - tlX, trY - tlY)
        val widthBottom = hypot(brX - blX, brY - blY)
        val rawW = max(100f, max(widthTop, widthBottom))

        val heightLeft = hypot(blX - tlX, blY - tlY)
        val heightRight = hypot(brX - trX, brY - trY)
        val rawH = max(100f, max(heightLeft, heightRight))

        val scale = min(1f, maxDimension.toFloat() / max(rawW, rawH))
        val targetW = max(64, (rawW * scale).roundToInt())
        val targetH = max(64, (rawH * scale).roundToInt())

        val warped = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(warped)

        val srcPoints = floatArrayOf(
            tlX, tlY,
            trX, trY,
            brX, brY,
            blX, blY
        )
        val dstPoints = floatArrayOf(
            0f, 0f,
            targetW.toFloat(), 0f,
            targetW.toFloat(), targetH.toFloat(),
            0f, targetH.toFloat()
        )

        val matrix = Matrix().apply {
            setPolyToPoly(srcPoints, 0, dstPoints, 0, 4)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(source, matrix, paint)

        val normalizedRot = ((rotationDegrees % 360) + 360) % 360
        return if (normalizedRot != 0) {
            val rotated = rotateBitmapClean(warped, normalizedRot)
            if (rotated !== warped) warped.recycle()
            rotated
        } else {
            warped
        }
    }

    fun rotateBitmapClean(source: Bitmap, degrees: Int): Bitmap {
        val normRot = ((degrees % 360) + 360) % 360
        if (normRot == 0) return source
        val sw = source.width
        val sh = source.height
        val srcPixels = IntArray(sw * sh)
        source.getPixels(srcPixels, 0, sw, 0, 0, sw, sh)

        val swapDims = (normRot == 90 || normRot == 270)
        val outW = if (swapDims) sh else sw
        val outH = if (swapDims) sw else sh
        val dstPixels = IntArray(outW * outH)

        when (normRot) {
            90 -> {
                for (y in 0 until sh) {
                    val srcRow = y * sw
                    val dstX = sh - 1 - y
                    for (x in 0 until sw) {
                        dstPixels[x * outW + dstX] = srcPixels[srcRow + x]
                    }
                }
            }
            180 -> {
                val last = srcPixels.size - 1
                for (i in srcPixels.indices) {
                    dstPixels[last - i] = srcPixels[i]
                }
            }
            270 -> {
                for (y in 0 until sh) {
                    val srcRow = y * sw
                    for (x in 0 until sw) {
                        val dstY = sw - 1 - x
                        dstPixels[dstY * outW + y] = srcPixels[srcRow + x]
                    }
                }
            }
            else -> {
                val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(out)
                canvas.translate(outW / 2f, outH / 2f)
                canvas.rotate(normRot.toFloat())
                canvas.translate(-sw / 2f, -sh / 2f)
                canvas.drawBitmap(source, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                return out
            }
        }

        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        out.setPixels(dstPixels, 0, outW, 0, 0, outW, outH)
        return out
    }

    fun applyEnhancement(
        source: Bitmap,
        mode: ScanEnhancementMode,
        adjustments: ScanAdjustmentParams = ScanAdjustmentParams()
    ): Bitmap {
        val w = source.width
        val h = source.height
        if (w <= 0 || h <= 0) {
            return source.copy(Bitmap.Config.ARGB_8888, true)
        }

        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        val styled = when (mode) {
            ScanEnhancementMode.ORIGINAL -> pixels
            ScanEnhancementMode.AUTO_DOCUMENT -> enhanceAutoDocument(pixels, w, h)
            ScanEnhancementMode.COLOR -> enhanceRichColor(pixels, w, h)
            ScanEnhancementMode.GRAYSCALE -> enhanceGrayscale(pixels)
            ScanEnhancementMode.BLACK_AND_WHITE -> enhanceAdaptiveBlackAndWhite(pixels, w, h)
            ScanEnhancementMode.CLEANUP -> enhanceCleanup(pixels, w, h)
        }

        val hasToneShift = abs(adjustments.brightness) > 0.5f || abs(adjustments.contrast - 1.0f) > 0.01f
        val toned = if (hasToneShift) {
            applyBrightnessContrastLut(styled, adjustments.brightness, adjustments.contrast)
        } else {
            styled
        }

        val sharpened = if (adjustments.sharpness > 0.02f) {
            applyUnsharpMask(toned, w, h, adjustments.sharpness.coerceIn(0f, 1f))
        } else {
            toned
        }

        val output = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        output.setPixels(sharpened, 0, w, 0, 0, w, h)
        return output
    }

    fun processAndSaveScannedPage(
        sourceBitmap: Bitmap,
        corners: QuadPoints,
        rotationDegrees: Int,
        mode: ScanEnhancementMode,
        destFile: File,
        adjustments: ScanAdjustmentParams = ScanAdjustmentParams(),
        warpedMasterDest: File? = null
    ): Boolean {
        return try {
            val warped = warpPerspective(sourceBitmap, corners, rotationDegrees)

            if (warpedMasterDest != null) {
                warpedMasterDest.parentFile?.mkdirs()
                FileOutputStream(warpedMasterDest).use { out ->
                    warped.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
            }

            val enhanced = applyEnhancement(warped, mode, adjustments)
            if (enhanced !== warped) {
                warped.recycle()
            }

            destFile.parentFile?.mkdirs()
            FileOutputStream(destFile).use { out ->
                enhanced.compress(Bitmap.CompressFormat.JPEG, 92, out)
            }
            enhanced.recycle()
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    fun applyEnhancementFromMasterAndSave(
        masterBitmap: Bitmap,
        mode: ScanEnhancementMode,
        adjustments: ScanAdjustmentParams,
        rotationDeltaDegrees: Int = 0,
        destFile: File
    ): Boolean {
        return try {
            val normRot = ((rotationDeltaDegrees % 360) + 360) % 360
            val oriented = if (normRot != 0) {
                rotateBitmapClean(masterBitmap, normRot)
            } else {
                masterBitmap
            }

            val enhanced = applyEnhancement(oriented, mode, adjustments)
            if (oriented !== masterBitmap) {
                oriented.recycle()
            }

            destFile.parentFile?.mkdirs()
            FileOutputStream(destFile).use { out ->
                enhanced.compress(Bitmap.CompressFormat.JPEG, 92, out)
            }
            enhanced.recycle()
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    /**
     * Generates a multi-page PDF from scanned pages with configurable compression quality
     * and optional invisible searchable OCR text layer powered by ML Kit + PDFBox.
     */
    fun exportScannedPagesToPdf(
        context: Context,
        pages: List<ScannedPageItem>,
        destFile: File,
        quality: ScanExportQuality = ScanExportQuality.HIGH,
        enableOcr: Boolean = false,
        onProgress: (current: Int, total: Int, detail: String) -> Unit = { _, _, _ -> },
        isCancelled: () -> Boolean = { false }
    ): PdfExportOutcome {
        require(pages.isNotEmpty()) { "Cannot export an empty scanned page list." }
        com.example.PdfApplication.ensurePdfBoxInitialized(context)

        val tempDir = File(context.cacheDir, "pdfbox_scan_${System.currentTimeMillis()}").apply { mkdirs() }
        var ocrAppliedCount = 0

        try {
            PDDocument(MemoryUsageSetting.setupTempFileOnly().setTempDir(tempDir)).use { doc ->
                pages.forEachIndexed { index, page ->
                    if (isCancelled()) throw java.util.concurrent.CancellationException("Cancelled")

                    onProgress(
                        index,
                        pages.size,
                        if (enableOcr) {
                            "Optimizing & recognizing text on page ${index + 1} of ${pages.size}..."
                        } else {
                            "Encoding page ${index + 1} of ${pages.size}..."
                        }
                    )

                    val decoded = ImageDecoderUtils.decodeFullBitmap(
                        context = context,
                        uri = Uri.fromFile(page.processedImageFile),
                        maxDimension = quality.maxDimension
                    ) ?: throw IllegalStateException("Failed to load scanned page ${index + 1}")

                    try {
                        val compressedBytes = ByteArrayOutputStream().use { baos ->
                            decoded.compress(Bitmap.CompressFormat.JPEG, quality.jpegQuality, baos)
                            baos.toByteArray()
                        }

                        val pdImage = ByteArrayInputStream(compressedBytes).use { bais ->
                            JPEGFactory.createFromStream(doc, bais)
                        }

                        // Fit neatly onto A4-width scale while preserving natural scanned aspect ratio
                        val baseWidthPt = PDRectangle.A4.width
                        val aspect = decoded.height.toFloat() / decoded.width.coerceAtLeast(1).toFloat()
                        val pageWidthPt = if (decoded.width > decoded.height) PDRectangle.A4.height else baseWidthPt
                        val pageHeightPt = (pageWidthPt * aspect).coerceIn(200f, 1800f)

                        val pdPage = PDPage(PDRectangle(pageWidthPt, pageHeightPt))
                        doc.addPage(pdPage)

                        PDPageContentStream(doc, pdPage).use { cs ->
                            cs.drawImage(pdImage, 0f, 0f, pageWidthPt, pageHeightPt)

                            if (enableOcr) {
                                val wroteOcr = embedInvisibleOcrLayer(
                                    cs = cs,
                                    bitmap = decoded,
                                    pageWidthPt = pageWidthPt,
                                    pageHeightPt = pageHeightPt
                                )
                                if (wroteOcr) {
                                    ocrAppliedCount++
                                }
                            }
                        }
                    } finally {
                        decoded.recycle()
                    }
                }

                if (isCancelled()) throw java.util.concurrent.CancellationException("Cancelled")
                onProgress(pages.size, pages.size, "Finalizing PDF document...")
                destFile.parentFile?.mkdirs()
                doc.save(destFile)
            }

            val verifiedCount = PdfUtils.validatePdf(destFile)
            return PdfExportOutcome(
                file = destFile,
                pageCount = verifiedCount,
                ocrRequested = enableOcr,
                ocrAppliedPages = ocrAppliedCount
            )
        } finally {
            tempDir.deleteRecursively()
        }
    }

    private fun embedInvisibleOcrLayer(
        cs: PDPageContentStream,
        bitmap: Bitmap,
        pageWidthPt: Float,
        pageHeightPt: Float
    ): Boolean {
        return try {
            val recognizer = com.google.mlkit.vision.text.TextRecognition.getClient(
                com.google.mlkit.vision.text.latin.TextRecognizerOptions.DEFAULT_OPTIONS
            )
            val inputImage = com.google.mlkit.vision.common.InputImage.fromBitmap(bitmap, 0)
            val visionText = com.google.android.gms.tasks.Tasks.await(
                recognizer.process(inputImage),
                12,
                TimeUnit.SECONDS
            )

            val scaleX = pageWidthPt / bitmap.width.coerceAtLeast(1).toFloat()
            val scaleY = pageHeightPt / bitmap.height.coerceAtLeast(1).toFloat()

            var lineCount = 0
            cs.setRenderingMode(RenderingMode.NEITHER)

            for (block in visionText.textBlocks) {
                for (line in block.lines) {
                    val safeText = sanitizeForHelvetica(line.text)
                    val box = line.boundingBox ?: continue
                    if (safeText.isEmpty() || box.height() <= 0) continue

                    val fontSizePt = (box.height() * scaleY * 0.85f).coerceIn(5f, 48f)
                    val pdfX = (box.left * scaleX).coerceIn(0f, pageWidthPt - 4f)
                    val pdfY = (pageHeightPt - box.bottom * scaleY).coerceIn(2f, pageHeightPt - fontSizePt)

                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, fontSizePt)
                    cs.newLineAtOffset(pdfX, pdfY)
                    cs.showText(safeText)
                    cs.endText()
                    lineCount++
                }
            }
            cs.setRenderingMode(RenderingMode.FILL)
            lineCount > 0
        } catch (_: Throwable) {
            // ML Kit unavailable (e.g., headless JVM / older Play Services): export remains clean non-OCR PDF
            false
        }
    }

    internal fun sanitizeForHelvetica(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            val mapped = when (ch) {
                '\u2018', '\u2019' -> '\''
                '\u201C', '\u201D' -> '"'
                '\u2013', '\u2014' -> '-'
                '\u2022' -> '*'
                '\t', '\n', '\r' -> ' '
                else -> if (ch.code in 0x20..0x7E) ch else ' '
            }
            sb.append(mapped)
        }
        return sb.toString().replace(Regex("\\s+"), " ").trim()
    }

    // =========================================================================
    // Document Enhancement Filter Implementations
    // =========================================================================

    /**
     * Auto Enhance: Estimates slow-varying paper illumination/shadows on a coarse grid,
     * normalizes local lighting to brighten shadowed backgrounds without clipping dark ink,
     * and applies a percentile tone stretch for clean, crisp Adobe-Scan style documents.
     */
    private fun enhanceAutoDocument(pixels: IntArray, w: Int, h: Int): IntArray {
        val bg = estimateLocalBackground(pixels, w, h, gridDim = 28)
        val out = IntArray(pixels.size)

        // Histogram of normalized luminance for percentile stretch
        val hist = IntArray(256)
        val normR = IntArray(pixels.size)
        val normG = IntArray(pixels.size)
        val normB = IntArray(pixels.size)

        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF

            val bgC = bg[i]
            val bgR = max(56, (bgC shr 16) and 0xFF)
            val bgG = max(56, (bgC shr 8) and 0xFF)
            val bgB = max(56, bgC and 0xFF)

            // Divide-style shadow removal blended with slight native tone preservation
            val nr = ((r * 246f) / bgR).coerceIn(0f, 255f)
            val ng = ((g * 246f) / bgG).coerceIn(0f, 255f)
            val nb = ((b * 246f) / bgB).coerceIn(0f, 255f)

            val ri = nr.roundToInt()
            val gi = ng.roundToInt()
            val bi = nb.roundToInt()
            normR[i] = ri
            normG[i] = gi
            normB[i] = bi

            val luma = ((2126 * ri + 7152 * gi + 722 * bi) / 10000).coerceIn(0, 255)
            hist[luma]++
        }

        val total = pixels.size
        val lowCut = percentileBin(hist, (total * 0.015f).toInt(), fallback = 12)
        val highCut = percentileBin(hist, (total * 0.92f).toInt(), fallback = 242)
        val span = max(48, highCut - lowCut).toFloat()

        for (i in pixels.indices) {
            val sr = (((normR[i] - lowCut) * 255f) / span).coerceIn(0f, 255f).roundToInt()
            val sg = (((normG[i] - lowCut) * 255f) / span).coerceIn(0f, 255f).roundToInt()
            val sb = (((normB[i] - lowCut) * 255f) / span).coerceIn(0f, 255f).roundToInt()
            out[i] = Color.argb(Color.alpha(pixels[i]), sr, sg, sb)
        }
        return out
    }

    /**
     * Color Mode: Partial shadow balance + saturation boost (+26%) so highlighted passages,
     * blue/red stamps, signatures, and color charts stand out vividly.
     */
    private fun enhanceRichColor(pixels: IntArray, w: Int, h: Int): IntArray {
        val bg = estimateLocalBackground(pixels, w, h, gridDim = 24)
        val out = IntArray(pixels.size)
        val satBoost = 1.26f

        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF

            val bgC = bg[i]
            val bgR = max(64, (bgC shr 16) and 0xFF)
            val bgG = max(64, (bgC shr 8) and 0xFF)
            val bgB = max(64, bgC and 0xFF)

            val flatR = (r * 242f / bgR).coerceIn(0f, 255f)
            val flatG = (g * 242f / bgG).coerceIn(0f, 255f)
            val flatB = (b * 242f / bgB).coerceIn(0f, 255f)

            // Blend 65% illuminated-balanced with 35% native tone
            val br = flatR * 0.65f + r * 0.35f
            val bgCh = flatG * 0.65f + g * 0.35f
            val bb = flatB * 0.65f + b * 0.35f

            val luma = 0.2126f * br + 0.7152f * bgCh + 0.0722f * bb
            val sr = (luma + (br - luma) * satBoost).coerceIn(0f, 255f).roundToInt()
            val sg = (luma + (bgCh - luma) * satBoost).coerceIn(0f, 255f).roundToInt()
            val sb = (luma + (bb - luma) * satBoost).coerceIn(0f, 255f).roundToInt()

            out[i] = Color.argb(Color.alpha(c), sr, sg, sb)
        }
        return out
    }

    /**
     * Grayscale Mode: Rec.709 luminance grayscale with gentle S-curve clarity.
     */
    private fun enhanceGrayscale(pixels: IntArray): IntArray {
        val hist = IntArray(256)
        val lumas = IntArray(pixels.size)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            val y = ((2126 * r + 7152 * g + 722 * b) / 10000).coerceIn(0, 255)
            lumas[i] = y
            hist[y]++
        }

        val lowCut = percentileBin(hist, (pixels.size * 0.01f).toInt(), fallback = 8)
        val highCut = percentileBin(hist, (pixels.size * 0.96f).toInt(), fallback = 248)
        val span = max(40, highCut - lowCut).toFloat()

        val out = IntArray(pixels.size)
        for (i in pixels.indices) {
            val v = (((lumas[i] - lowCut) * 255f) / span).coerceIn(0f, 255f).roundToInt()
            out[i] = Color.argb(Color.alpha(pixels[i]), v, v, v)
        }
        return out
    }

    /**
     * Black & White Mode: Bradley-Roth integral-image local adaptive threshold.
     * Produces razor-sharp pure ink text over uneven lighting, folds, and shadows.
     */
    private fun enhanceAdaptiveBlackAndWhite(pixels: IntArray, w: Int, h: Int): IntArray {
        val luma = IntArray(w * h)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            luma[i] = ((2126 * r + 7152 * g + 722 * b) / 10000).coerceIn(0, 255)
        }

        // Prefix integral table with padding row/col of size (w+1)*(h+1)
        val stride = w + 1
        val integral = LongArray(stride * (h + 1))
        for (y in 0 until h) {
            var rowSum = 0L
            val yOff = y * w
            val iRow = (y + 1) * stride
            val prevRow = y * stride
            for (x in 0 until w) {
                rowSum += luma[yOff + x]
                integral[iRow + x + 1] = integral[prevRow + x + 1] + rowSum
            }
        }

        val radius = (min(w, h) / 26).coerceIn(8, 32)
        val tFactor = 0.87f
        val out = IntArray(w * h)

        for (y in 0 until h) {
            val y1 = max(0, y - radius)
            val y2 = min(h - 1, y + radius)
            val iy1 = y1 * stride
            val iy2 = (y2 + 1) * stride
            val yOff = y * w

            for (x in 0 until w) {
                val x1 = max(0, x - radius)
                val x2 = min(w - 1, x + radius)
                val count = (x2 - x1 + 1) * (y2 - y1 + 1)
                val sum = integral[iy2 + x2 + 1] - integral[iy2 + x1] - integral[iy1 + x2 + 1] + integral[iy1 + x1]
                val localMean = sum.toFloat() / count.toFloat()

                val v = luma[yOff + x].toFloat()
                // Crisp ink even in shadows while avoiding false specks inside very dark solid shadows
                val bw = if (v < localMean * tFactor && v < 215f) 0 else 255
                out[yOff + x] = Color.argb(Color.alpha(pixels[yOff + x]), bw, bw, bw)
            }
        }
        return out
    }

    /**
     * Cleanup Mode: Deep shadow leveling + soft neutral background push-to-white +
     * isolated dust speck smoothing for bright spotless business pages.
     */
    private fun enhanceCleanup(pixels: IntArray, w: Int, h: Int): IntArray {
        val auto = enhanceAutoDocument(pixels, w, h)
        val out = auto.copyOf()

        // Push light neutral background pixels cleanly to white while keeping crisp colored or dark strokes
        for (i in out.indices) {
            val c = out[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            val luma = (2126 * r + 7152 * g + 722 * b) / 10000
            val chroma = maxOf(r, g, b) - minOf(r, g, b)
            if (luma >= 202 && chroma <= 32) {
                out[i] = Color.argb(Color.alpha(c), 255, 255, 255)
            } else if (luma >= 175 && chroma <= 26) {
                // Smooth shoulder toward white
                val t = (luma - 175) / 27f
                val nr = (r + (255 - r) * t).roundToInt().coerceIn(0, 255)
                val ng = (g + (255 - g) * t).roundToInt().coerceIn(0, 255)
                val nb = (b + (255 - b) * t).roundToInt().coerceIn(0, 255)
                out[i] = Color.argb(Color.alpha(c), nr, ng, nb)
            }
        }

        // Remove isolated 1-pixel noise specks surrounded by pure white neighbors
        val cleaned = out.copyOf()
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val c = out[row + x]
                val luma = (((c shr 16) and 0xFF) + ((c shr 8) and 0xFF) + (c and 0xFF)) / 3
                if (luma < 235) {
                    var whiteNeighbors = 0
                    for (dy in -1..1) {
                        for (dx in -1..1) {
                            if (dx == 0 && dy == 0) continue
                            val nc = out[(y + dy) * w + (x + dx)]
                            val nl = (((nc shr 16) and 0xFF) + ((nc shr 8) and 0xFF) + (nc and 0xFF)) / 3
                            if (nl >= 245) whiteNeighbors++
                        }
                    }
                    if (whiteNeighbors >= 7) {
                        cleaned[row + x] = Color.argb(Color.alpha(c), 255, 255, 255)
                    }
                }
            }
        }
        return cleaned
    }

    /**
     * Estimates coarse paper illumination using dilated local max on a downsampled grid,
     * eliminating shadows while remaining fast enough for live sliders and high-res exports.
     */
    private fun estimateLocalBackground(pixels: IntArray, w: Int, h: Int, gridDim: Int): IntArray {
        val gw = min(w, gridDim).coerceAtLeast(4)
        val gh = min(h, gridDim).coerceAtLeast(4)

        val gridR = IntArray(gw * gh)
        val gridG = IntArray(gw * gh)
        val gridB = IntArray(gw * gh)

        for (gy in 0 until gh) {
            val y0 = (gy * h) / gh
            val y1 = (((gy + 1) * h) / gh).coerceAtLeast(y0 + 1)
            for (gx in 0 until gw) {
                val x0 = (gx * w) / gw
                val x1 = (((gx + 1) * w) / gw).coerceAtLeast(x0 + 1)

                val stepY = max(1, (y1 - y0) / 4)
                val stepX = max(1, (x1 - x0) / 4)

                var maxLuma = -1
                var bestR = 235
                var bestG = 235
                var bestB = 235
                var sy = y0
                while (sy < y1) {
                    var sx = x0
                    while (sx < x1) {
                        val c = pixels[sy * w + sx]
                        val r = (c shr 16) and 0xFF
                        val g = (c shr 8) and 0xFF
                        val b = c and 0xFF
                        val l = r + g + b
                        if (l > maxLuma) {
                            maxLuma = l
                            bestR = r
                            bestG = g
                            bestB = b
                        }
                        sx += stepX
                    }
                    sy += stepY
                }
                val idx = gy * gw + gx
                gridR[idx] = bestR
                gridG[idx] = bestG
                gridB[idx] = bestB
            }
        }

        // Smooth grid once with 3x3 max/average blend to cover wide dark text headers
        val sR = IntArray(gw * gh)
        val sG = IntArray(gw * gh)
        val sB = IntArray(gw * gh)
        for (gy in 0 until gh) {
            for (gx in 0 until gw) {
                var sumR = 0
                var sumG = 0
                var sumB = 0
                var cnt = 0
                var mR = 0
                var mG = 0
                var mB = 0
                for (dy in -1..1) {
                    val ny = (gy + dy).coerceIn(0, gh - 1)
                    for (dx in -1..1) {
                        val nx = (gx + dx).coerceIn(0, gw - 1)
                        val k = ny * gw + nx
                        sumR += gridR[k]
                        sumG += gridG[k]
                        sumB += gridB[k]
                        mR = max(mR, gridR[k])
                        mG = max(mG, gridG[k])
                        mB = max(mB, gridB[k])
                        cnt++
                    }
                }
                val idx = gy * gw + gx
                sR[idx] = ((sumR / cnt) * 0.55f + mR * 0.45f).roundToInt()
                sG[idx] = ((sumG / cnt) * 0.55f + mG * 0.45f).roundToInt()
                sB[idx] = ((sumB / cnt) * 0.55f + mB * 0.45f).roundToInt()
            }
        }

        // Bilinearly upsample to full resolution
        val fullBg = IntArray(w * h)
        for (y in 0 until h) {
            val fy = (y.toFloat() / max(1, h - 1)) * (gh - 1)
            val gy0 = fy.toInt().coerceIn(0, gh - 1)
            val gy1 = (gy0 + 1).coerceIn(0, gh - 1)
            val wy = fy - gy0
            val wy0 = 1f - wy

            for (x in 0 until w) {
                val fx = (x.toFloat() / max(1, w - 1)) * (gw - 1)
                val gx0 = fx.toInt().coerceIn(0, gw - 1)
                val gx1 = (gx0 + 1).coerceIn(0, gw - 1)
                val wx = fx - gx0
                val wx0 = 1f - wx

                val i00 = gy0 * gw + gx0
                val i10 = gy0 * gw + gx1
                val i01 = gy1 * gw + gx0
                val i11 = gy1 * gw + gx1

                val w00 = wx0 * wy0
                val w10 = wx * wy0
                val w01 = wx0 * wy
                val w11 = wx * wy

                val r = (sR[i00] * w00 + sR[i10] * w10 + sR[i01] * w01 + sR[i11] * w11).roundToInt().coerceIn(0, 255)
                val g = (sG[i00] * w00 + sG[i10] * w10 + sG[i01] * w01 + sG[i11] * w11).roundToInt().coerceIn(0, 255)
                val b = (sB[i00] * w00 + sB[i10] * w10 + sB[i01] * w01 + sB[i11] * w11).roundToInt().coerceIn(0, 255)
                fullBg[y * w + x] = Color.rgb(r, g, b)
            }
        }
        return fullBg
    }

    private fun applyBrightnessContrastLut(pixels: IntArray, brightness: Float, contrast: Float): IntArray {
        val lut = IntArray(256)
        for (v in 0..255) {
            val adj = ((v - 128f) * contrast + 128f + brightness).roundToInt().coerceIn(0, 255)
            lut[v] = adj
        }
        val out = IntArray(pixels.size)
        for (i in pixels.indices) {
            val c = pixels[i]
            val a = (c ushr 24) and 0xFF
            val r = lut[(c shr 16) and 0xFF]
            val g = lut[(c shr 8) and 0xFF]
            val b = lut[c and 0xFF]
            out[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
        }
        return out
    }

    private fun applyUnsharpMask(pixels: IntArray, w: Int, h: Int, strength: Float): IntArray {
        val amount = strength * 1.45f
        val out = pixels.copyOf()
        for (y in 1 until h - 1) {
            val row = y * w
            val prevRow = (y - 1) * w
            val nextRow = (y + 1) * w
            for (x in 1 until w - 1) {
                val c = pixels[row + x]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF

                val cL = pixels[row + x - 1]
                val cR = pixels[row + x + 1]
                val cT = pixels[prevRow + x]
                val cB = pixels[nextRow + x]

                val blurR = (((cL shr 16) and 0xFF) + ((cR shr 16) and 0xFF) + ((cT shr 16) and 0xFF) + ((cB shr 16) and 0xFF) + 2 * r) / 6f
                val blurG = (((cL shr 8) and 0xFF) + ((cR shr 8) and 0xFF) + ((cT shr 8) and 0xFF) + ((cB shr 8) and 0xFF) + 2 * g) / 6f
                val blurB = ((cL and 0xFF) + (cR and 0xFF) + (cT and 0xFF) + (cB and 0xFF) + 2 * b) / 6f

                val sr = (r + amount * (r - blurR)).roundToInt().coerceIn(0, 255)
                val sg = (g + amount * (g - blurG)).roundToInt().coerceIn(0, 255)
                val sb = (b + amount * (b - blurB)).roundToInt().coerceIn(0, 255)

                out[row + x] = (c and 0xFF000000.toInt()) or (sr shl 16) or (sg shl 8) or sb
            }
        }
        return out
    }

    private fun percentileBin(hist: IntArray, targetCount: Int, fallback: Int): Int {
        var acc = 0
        for (i in hist.indices) {
            acc += hist[i]
            if (acc >= targetCount) return i
        }
        return fallback
    }
}
