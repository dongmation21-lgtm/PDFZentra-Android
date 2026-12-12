package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import com.example.model.AvifDecodeErrorPrompt
import com.example.model.AvifErrorAction
import com.example.model.AvifImagePlacement
import com.example.model.AvifMargin
import com.example.model.AvifPageSize
import com.example.model.AvifPdfSettings
import com.example.model.ImageItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.util.Locale
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import kotlin.math.max
import kotlin.math.min

data class AvifConversionSummary(
    val outputFile: File,
    val totalInputCount: Int,
    val convertedCount: Int,
    val skippedFiles: List<Pair<String, String>>,
    val pageCount: Int,
    val transparentPagesCount: Int,
    val outputSizeBytes: Long
)

data class AvifPageLayout(
    val pageWidthPt: Float,
    val pageHeightPt: Float,
    val drawXPt: Float,
    val drawYPt: Float,
    val drawWPt: Float,
    val drawHPt: Float,
    val clipRect: FloatArray? // [x, y, w, h] or null if no clipping needed
)

object AvifToPdfEngine {

    const val MAX_AVIF_IMAGES = 700
    private const val PDF_MAX_USER_SPACE_PT = 14400f
    private const val MIN_SAFETY_SPACE_BYTES = 20L * 1024L * 1024L

    private class CountingOutputStream(private val wrapped: BufferedOutputStream) : OutputStream() {
        var bytesWrittenTotal: Long = 0L
            private set

        override fun write(b: Int) {
            wrapped.write(b)
            bytesWrittenTotal++
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            wrapped.write(b, off, len)
            bytesWrittenTotal += len
        }

        override fun flush() {
            wrapped.flush()
        }

        override fun close() {
            wrapped.close()
        }
    }

    private fun CountingOutputStream.writeAscii(str: String) {
        val bytes = str.toByteArray(Charsets.US_ASCII)
        write(bytes, 0, bytes.size)
    }

    /**
     * Pure layout calculator so placement, page size, DPI, and margins can be unit-tested independently.
     */
    fun calculatePageLayout(
        widthPx: Int,
        heightPx: Int,
        settings: AvifPdfSettings,
        effectiveDpi: Float = settings.sourceDpi.dpi
    ): AvifPageLayout {
        val safeW = max(1, widthPx).toFloat()
        val safeH = max(1, heightPx).toFloat()
        val safeDpi = effectiveDpi.coerceIn(24f, 1200f)

        var physW = safeW * 72f / safeDpi
        var physH = safeH * 72f / safeDpi
        val maxPhys = max(physW, physH)
        if (maxPhys > PDF_MAX_USER_SPACE_PT) {
            val clampScale = PDF_MAX_USER_SPACE_PT / maxPhys
            physW *= clampScale
            physH *= clampScale
        }

        val requestedMarginPt = when (settings.margin) {
            AvifMargin.NONE -> 0f
            AvifMargin.SMALL -> AvifMargin.SMALL.defaultPt
            AvifMargin.CUSTOM -> settings.customMarginPt.coerceAtLeast(0f)
        }

        val (pageW, pageH) = when (settings.pageSize) {
            AvifPageSize.ORIGINAL_IMAGE_SIZE -> {
                val m = requestedMarginPt.coerceIn(0f, 360f)
                val w = (physW + 2f * m).coerceAtMost(PDF_MAX_USER_SPACE_PT)
                val h = (physH + 2f * m).coerceAtMost(PDF_MAX_USER_SPACE_PT)
                w to h
            }
            AvifPageSize.A4,
            AvifPageSize.A3,
            AvifPageSize.LETTER,
            AvifPageSize.LEGAL -> {
                val baseW = settings.pageSize.widthPt
                val baseH = settings.pageSize.heightPt
                if (physW > physH) baseH to baseW else baseW to baseH
            }
            AvifPageSize.CUSTOM -> {
                val unitPts = settings.customUnit.pointsPerUnit
                val cw = (settings.customWidth * unitPts).coerceIn(72f, PDF_MAX_USER_SPACE_PT)
                val ch = (settings.customHeight * unitPts).coerceIn(72f, PDF_MAX_USER_SPACE_PT)
                cw to ch
            }
        }

        val marginPt = requestedMarginPt.coerceIn(0f, min(pageW, pageH) * 0.42f)
        val availW = max(1f, pageW - 2f * marginPt)
        val availH = max(1f, pageH - 2f * marginPt)

        return when (settings.placement) {
            AvifImagePlacement.ORIGINAL_DIMENSIONS -> {
                val drawW = if (settings.pageSize == AvifPageSize.ORIGINAL_IMAGE_SIZE && physW > availW) availW else physW
                val drawH = if (settings.pageSize == AvifPageSize.ORIGINAL_IMAGE_SIZE && physH > availH) availH else physH
                val drawX = (pageW - drawW) / 2f
                val drawY = (pageH - drawH) / 2f
                val needsClip = drawW > availW + 0.5f || drawH > availH + 0.5f
                AvifPageLayout(
                    pageWidthPt = pageW,
                    pageHeightPt = pageH,
                    drawXPt = drawX,
                    drawYPt = drawY,
                    drawWPt = drawW,
                    drawHPt = drawH,
                    clipRect = if (needsClip) floatArrayOf(marginPt, marginPt, availW, availH) else null
                )
            }
            AvifImagePlacement.FIT_TO_PAGE -> {
                val scale = min(availW / physW, availH / physH)
                val drawW = physW * scale
                val drawH = physH * scale
                val drawX = marginPt + (availW - drawW) / 2f
                val drawY = marginPt + (availH - drawH) / 2f
                AvifPageLayout(
                    pageWidthPt = pageW,
                    pageHeightPt = pageH,
                    drawXPt = drawX,
                    drawYPt = drawY,
                    drawWPt = drawW,
                    drawHPt = drawH,
                    clipRect = null
                )
            }
            AvifImagePlacement.FILL_PAGE -> {
                val scale = max(availW / physW, availH / physH)
                val drawW = physW * scale
                val drawH = physH * scale
                val drawX = marginPt + (availW - drawW) / 2f
                val drawY = marginPt + (availH - drawH) / 2f
                val needsClip = drawW > availW + 0.5f || drawH > availH + 0.5f || marginPt > 0f
                AvifPageLayout(
                    pageWidthPt = pageW,
                    pageHeightPt = pageH,
                    drawXPt = drawX,
                    drawYPt = drawY,
                    drawWPt = drawW,
                    drawHPt = drawH,
                    clipRect = if (needsClip) floatArrayOf(marginPt, marginPt, availW, availH) else null
                )
            }
        }
    }

    /**
     * Converts up to 700 AVIF images sequentially into a disk-backed streaming PDF.
     *
     * Memory model:
     * - O(1) image RAM: decodes 1 bitmap at a time, streams lossless RGB + optional /SMask directly to
     *   BufferedOutputStream/DeflaterOutputStream, and calls `bitmap.recycle()` immediately in `finally`.
     * - Never loads all images into memory simultaneously.
     * - Atomic temp file write + PDFBox verification before publishing `destFile`.
     */
    suspend fun convertAvifImagesToPdf(
        context: Context,
        images: List<ImageItem>,
        destFile: File,
        settings: AvifPdfSettings,
        onProgress: (current: Int, total: Int, detail: String) -> Unit = { _, _, _ -> },
        isCancelled: () -> Boolean = { false },
        onImageError: suspend (AvifDecodeErrorPrompt) -> AvifErrorAction = { AvifErrorAction.CANCEL },
        decoderOverride: ((Context, ImageItem) -> AvifDecodedBitmap)? = null,
        availableSpaceProvider: ((File) -> Long)? = null
    ): AvifConversionSummary {
        val total = images.size
        if (total == 0) throw IllegalArgumentException("Please select at least one AVIF image.")
        if (total > MAX_AVIF_IMAGES) {
            throw IllegalArgumentException("Maximum $MAX_AVIF_IMAGES AVIF images per conversion session ($total selected).")
        }

        val targetDir = destFile.parentFile ?: context.filesDir
        if (!targetDir.exists()) targetDir.mkdirs()

        // Pre-flight disk space verification
        val usableSpace = availableSpaceProvider?.invoke(targetDir) ?: targetDir.usableSpace
        val estimatedInputBytes = images.sumOf { if (it.sizeBytes > 0L) it.sizeBytes else 512_000L }
        val estimatedRequiredBytes = max(MIN_SAFETY_SPACE_BYTES, estimatedInputBytes + 8L * 1024L * 1024L)
        if (usableSpace > 0L && usableSpace < estimatedRequiredBytes) {
            throw IOException(
                "Insufficient storage space on device: Need roughly " +
                    "${FileUtils.formatFileSize(estimatedRequiredBytes)}, but only " +
                    "${FileUtils.formatFileSize(usableSpace)} is free. Free up storage and try again."
            )
        }

        val tempFile = File(targetDir, "${destFile.name}.avif_tmp_${System.currentTimeMillis()}")
        val fos = FileOutputStream(tempFile)
        val cos = CountingOutputStream(BufferedOutputStream(fos, 65536))

        // Compact byte offset list; for 700 images (~4000 objects) takes ~32 KB total
        val offsets = ArrayList<Long>(total * 5 + 8)
        offsets.add(0L)
        var nextObjId = 1

        fun allocateObjectId(): Int {
            val id = nextObjId++
            while (offsets.size <= id) offsets.add(0L)
            return id
        }

        val pageObjectIds = ArrayList<Int>(total)
        val skippedFiles = mutableListOf<Pair<String, String>>()
        var convertedCount = 0
        var transparentPagesCount = 0
        var streamClosed = false

        data class EmittedTile(
            val xObjName: String,
            val imageObjId: Int,
            val topPx: Int,
            val rowCountPx: Int
        )

        try {
            cos.writeAscii("%PDF-1.4\n%\u00E2\u00E3\u00CF\u00D3\n")
            val pagesRootObjId = allocateObjectId() // Obj 1

            for (i in 0 until total) {
                currentCoroutineContext().ensureActive()
                if (isCancelled()) throw CancellationException("Conversion cancelled by user")

                val item = images[i]
                val currentNum = i + 1
                onProgress(i, total, "Image $currentNum of $total • Inspecting ${item.name}...")

                val (imgW, imgH) = try {
                    AvifDecoder.inspectDimensions(context, item.uri, item.name)
                } catch (_: Throwable) {
                    0 to 0
                }

                val parts = mutableListOf<Rect>()
                val SAFE_MAX_HEIGHT = 4096
                if (imgH > SAFE_MAX_HEIGHT) {
                    val midY = imgH / 2
                    parts.add(Rect(0, 0, if (imgW > 0) imgW else 2000, midY))
                    parts.add(Rect(0, midY, if (imgW > 0) imgW else 2000, imgH))
                } else if (imgW > 0 && imgH > 0) {
                    parts.add(Rect(0, 0, imgW, imgH))
                } else {
                    parts.add(Rect(0, 0, 0, 0))
                }

                var itemSuccessfullyConverted = false
                var lastItemError: String? = null

                for (partIdx in parts.indices) {
                    val rangeRect = parts[partIdx].takeIf { it.width() > 0 && it.height() > 0 }
                    val partStr = if (parts.size > 1) " (Part ${partIdx + 1} of ${parts.size})" else ""
                    onProgress(i, total, "Image $currentNum of $total$partStr • Converting ${item.name}...")

                    val emittedTiles = ArrayList<EmittedTile>(8)
                    var layout: AvifPageLayout? = null
                    var totalWidthPx = 0
                    var totalHeightPx = 0
                    var pageHasTransparency = false
                    var decodeFailureReason: String? = null
                    var conversionSucceeded = false

                    fun emitStripBitmap(
                        bitmap: Bitmap,
                        rowOffset: Int,
                        topPx: Int,
                        stripWidthPx: Int,
                        stripHeightPx: Int,
                        hasAlpha: Boolean
                    ) {
                        val stripIdx = emittedTiles.size
                        val imageObjId = allocateObjectId()
                        val lengthObjId = allocateObjectId()
                        val smaskObjId = if (hasAlpha) allocateObjectId() else -1
                        val smaskLenObjId = if (hasAlpha) allocateObjectId() else -1
                        if (hasAlpha) pageHasTransparency = true

                        // 1. RGB Image XObject (lossless FlateDecode — zero JPEG compression)
                        offsets[imageObjId] = cos.bytesWrittenTotal
                        val smaskAttr = if (smaskObjId > 0) " /SMask $smaskObjId 0 R" else ""
                        cos.writeAscii(
                            "$imageObjId 0 obj\n" +
                                "<< /Type /XObject /Subtype /Image /Width $stripWidthPx /Height $stripHeightPx " +
                                "/ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /FlateDecode$smaskAttr /Length $lengthObjId 0 R >>\n" +
                                "stream\n"
                        )
                        val rgbBytesStart = cos.bytesWrittenTotal
                        streamFlateRgbPixelsRange(bitmap, rowOffset, stripWidthPx, stripHeightPx, cos)
                        val rgbBytesLen = cos.bytesWrittenTotal - rgbBytesStart
                        cos.writeAscii("\nendstream\nendobj\n")

                        offsets[lengthObjId] = cos.bytesWrittenTotal
                        cos.writeAscii("$lengthObjId 0 obj\n$rgbBytesLen\nendobj\n")

                        // 2. Optional Alpha Soft Mask (/SMask) XObject preserving true transparency
                        if (smaskObjId > 0 && smaskLenObjId > 0) {
                            offsets[smaskObjId] = cos.bytesWrittenTotal
                            cos.writeAscii(
                                "$smaskObjId 0 obj\n" +
                                    "<< /Type /XObject /Subtype /Image /Width $stripWidthPx /Height $stripHeightPx " +
                                    "/ColorSpace /DeviceGray /BitsPerComponent 8 /Filter /FlateDecode /Length $smaskLenObjId 0 R >>\n" +
                                    "stream\n"
                            )
                            val alphaBytesStart = cos.bytesWrittenTotal
                            streamFlateAlphaMaskRange(bitmap, rowOffset, stripWidthPx, stripHeightPx, cos)
                            val alphaBytesLen = cos.bytesWrittenTotal - alphaBytesStart
                            cos.writeAscii("\nendstream\nendobj\n")

                            offsets[smaskLenObjId] = cos.bytesWrittenTotal
                            cos.writeAscii("$smaskLenObjId 0 obj\n$alphaBytesLen\nendobj\n")
                        }

                        emittedTiles.add(
                            EmittedTile(
                                xObjName = "Im${i}_${partIdx}_$stripIdx",
                                imageObjId = imageObjId,
                                topPx = topPx,
                                rowCountPx = stripHeightPx
                            )
                        )
                    }

                    try {
                        if (decoderOverride != null) {
                            val decoded = decoderOverride(context, item)
                            try {
                                val bitmap = decoded.bitmap
                                totalWidthPx = decoded.widthPx
                                totalHeightPx = decoded.heightPx
                                val effectiveDpi = decoded.exifDpi ?: settings.sourceDpi.dpi
                                layout = calculatePageLayout(
                                    widthPx = totalWidthPx,
                                    heightPx = totalHeightPx,
                                    settings = settings,
                                    effectiveDpi = effectiveDpi
                                )
                                val maxStripH = AvifDecoder.DEFAULT_MAX_STRIP_HEIGHT_PX
                                var y = 0
                                while (y < bitmap.height) {
                                    val sliceH = min(maxStripH, bitmap.height - y)
                                    val sliceAlpha = if (decoded.hasTransparency) {
                                        AvifDecoder.detectActualTransparencyRange(bitmap, y, sliceH)
                                    } else false
                                    emitStripBitmap(
                                        bitmap = bitmap,
                                        rowOffset = y,
                                        topPx = y,
                                        stripWidthPx = bitmap.width,
                                        stripHeightPx = sliceH,
                                        hasAlpha = sliceAlpha
                                    )
                                    y += sliceH
                                }
                                conversionSucceeded = emittedTiles.isNotEmpty()
                            } finally {
                                if (!decoded.bitmap.isRecycled) {
                                    decoded.bitmap.recycle()
                                }
                            }
                        } else {
                            val streamSummary = AvifDecoder.decodeAvifStreamed(
                                context = context,
                                uri = item.uri,
                                fileName = item.name,
                                maxStripHeight = AvifDecoder.DEFAULT_MAX_STRIP_HEIGHT_PX,
                                rangeRect = rangeRect,
                                onStart = { w, h, exifDpi, _ ->
                                    totalWidthPx = w
                                    totalHeightPx = h
                                    val effectiveDpi = exifDpi ?: settings.sourceDpi.dpi
                                    layout = calculatePageLayout(
                                        widthPx = w,
                                        heightPx = h,
                                        settings = settings,
                                        effectiveDpi = effectiveDpi
                                    )
                                },
                                onStrip = { strip ->
                                    emitStripBitmap(
                                        bitmap = strip.bitmap,
                                        rowOffset = strip.bitmapRowOffset,
                                        topPx = strip.topPx,
                                        stripWidthPx = strip.stripWidthPx,
                                        stripHeightPx = strip.stripHeightPx,
                                        hasAlpha = strip.hasTransparency
                                    )
                                }
                            )
                            if (streamSummary.hasAnyTransparency) {
                                pageHasTransparency = true
                            }
                            conversionSucceeded = emittedTiles.isNotEmpty() && layout != null
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (oom: OutOfMemoryError) {
                        System.gc()
                        decodeFailureReason = "Not enough memory (RAM) to decode ${item.name} (${FileUtils.formatFileSize(item.sizeBytes)})."
                    } catch (t: Throwable) {
                        decodeFailureReason = t.localizedMessage ?: "Unsupported or corrupted AVIF image."
                    }

                    if (!conversionSucceeded || layout == null || emittedTiles.isEmpty()) {
                        if (parts.size == 1 && imgH > 0) {
                            val midY = imgH / 2
                            parts.clear()
                            parts.add(Rect(0, 0, imgW, midY))
                            parts.add(Rect(0, midY, imgW, imgH))
                            continue
                        }
                        lastItemError = decodeFailureReason ?: "Unable to decode AVIF image."
                        break
                    }

                    val resolvedLayout = layout!!
                    if (pageHasTransparency) {
                        transparentPagesCount++
                    }

                    // 3. Content stream (single continuous page placing all seamless vertical tile strips)
                    val contentBuilder = StringBuilder(128 + emittedTiles.size * 96)
                    contentBuilder.append("q\n")
                    resolvedLayout.clipRect?.let { cr ->
                        contentBuilder.append(
                            String.format(Locale.US, "%.4f %.4f %.4f %.4f re W n\n", cr[0], cr[1], cr[2], cr[3])
                        )
                    }
                    val safeTotalH = max(1, totalHeightPx).toDouble()
                    for (tile in emittedTiles) {
                        val topFrac = (totalHeightPx - tile.topPx).toDouble() / safeTotalH
                        val bottomFrac = (totalHeightPx - (tile.topPx + tile.rowCountPx)).toDouble() / safeTotalH
                        val topEdgePt = resolvedLayout.drawYPt + resolvedLayout.drawHPt * topFrac
                        val bottomEdgePt = resolvedLayout.drawYPt + resolvedLayout.drawHPt * bottomFrac
                        val tileHPt = max(0.0001, topEdgePt - bottomEdgePt)
                        contentBuilder.append("q\n")
                        contentBuilder.append(
                            String.format(
                                Locale.US,
                                "%.4f 0 0 %.4f %.4f %.4f cm\n/%s Do\n",
                                resolvedLayout.drawWPt,
                                tileHPt,
                                resolvedLayout.drawXPt,
                                bottomEdgePt,
                                tile.xObjName
                            )
                        )
                        contentBuilder.append("Q\n")
                    }
                    contentBuilder.append("Q\n")

                    val contentObjId = allocateObjectId()
                    val pageObjId = allocateObjectId()
                    val contentBytes = contentBuilder.toString().toByteArray(Charsets.US_ASCII)
                    offsets[contentObjId] = cos.bytesWrittenTotal
                    cos.writeAscii("$contentObjId 0 obj\n<< /Length ${contentBytes.size} >>\nstream\n")
                    cos.write(contentBytes, 0, contentBytes.size)
                    cos.writeAscii("\nendstream\nendobj\n")

                    // 4. Page dictionary referencing all tile XObjects cleanly
                    val xObjDict = StringBuilder(emittedTiles.size * 24)
                    for (tile in emittedTiles) {
                        xObjDict.append("/").append(tile.xObjName).append(" ").append(tile.imageObjId).append(" 0 R ")
                    }
                    offsets[pageObjId] = cos.bytesWrittenTotal
                    cos.writeAscii(
                        "$pageObjId 0 obj\n" +
                            "<< /Type /Page /Parent $pagesRootObjId 0 R " +
                            String.format(Locale.US, "/MediaBox [0 0 %.3f %.3f] ", resolvedLayout.pageWidthPt, resolvedLayout.pageHeightPt) +
                            "/Contents $contentObjId 0 R " +
                            "/Resources << /XObject << $xObjDict>> >> >>\n" +
                            "endobj\n"
                    )
                    pageObjectIds.add(pageObjId)
                    convertedCount++
                    itemSuccessfullyConverted = true
                }

                if (!itemSuccessfullyConverted) {
                    val action = onImageError(
                        AvifDecodeErrorPrompt(
                            imageIndex = currentNum,
                            totalImages = total,
                            fileName = item.name,
                            reason = lastItemError ?: "Unable to decode AVIF image."
                        )
                    )
                    if (action == AvifErrorAction.SKIP) {
                        skippedFiles.add(item.name to (lastItemError ?: "Decode error"))
                        onProgress(currentNum, total, "Skipped ${item.name} ($currentNum of $total)")
                        continue
                    } else {
                        throw CancellationException("Conversion cancelled due to error on ${item.name}")
                    }
                }

                if (currentNum % 10 == 0) {
                    System.gc()
                }
                onProgress(currentNum, total, "Image $currentNum of $total • Converted ${item.name}")
            }

            if (isCancelled()) throw CancellationException("Conversion cancelled by user")
            if (pageObjectIds.isEmpty()) {
                throw IllegalStateException(
                    "No valid AVIF pages were converted (${skippedFiles.size} skipped)."
                )
            }

            // Write Pages root
            offsets[pagesRootObjId] = cos.bytesWrittenTotal
            val kidsBuilder = StringBuilder(pageObjectIds.size * 8)
            for (pId in pageObjectIds) {
                kidsBuilder.append(pId).append(" 0 R ")
            }
            cos.writeAscii(
                "$pagesRootObjId 0 obj\n" +
                    "<< /Type /Pages /Kids [ $kidsBuilder] /Count ${pageObjectIds.size} >>\n" +
                    "endobj\n"
            )

            // Write Catalog
            val catalogObjId = allocateObjectId()
            offsets[catalogObjId] = cos.bytesWrittenTotal
            cos.writeAscii(
                "$catalogObjId 0 obj\n<< /Type /Catalog /Pages $pagesRootObjId 0 R >>\nendobj\n"
            )

            // Write xref
            val totalObjects = nextObjId - 1
            val xrefOffset = cos.bytesWrittenTotal
            cos.writeAscii("xref\n0 ${totalObjects + 1}\n0000000000 65535 f \n")
            for (k in 1..totalObjects) {
                val off = offsets[k]
                if (off > 0L) {
                    cos.writeAscii(String.format(Locale.US, "%010d 00000 n \n", off))
                } else {
                    cos.writeAscii("0000000000 65535 f \n")
                }
            }

            // Write trailer
            cos.writeAscii(
                "trailer\n<<\n  /Size ${totalObjects + 1}\n  /Root $catalogObjId 0 R\n>>\n" +
                    "startxref\n$xrefOffset\n%%EOF\n"
            )

            cos.flush()
            fos.fd.sync()
            cos.close()
            streamClosed = true

            // Validate written PDF structure and exact page count
            val verifiedPageCount = PdfUtils.validatePdf(tempFile)
            if (verifiedPageCount != pageObjectIds.size) {
                throw IllegalStateException(
                    "Generated PDF validation failed: expected ${pageObjectIds.size} pages, found $verifiedPageCount."
                )
            }

            if (destFile.exists()) destFile.delete()
            if (!tempFile.renameTo(destFile)) {
                tempFile.inputStream().use { input ->
                    destFile.outputStream().use { out ->
                        input.copyTo(out)
                    }
                }
                tempFile.delete()
            }

            return AvifConversionSummary(
                outputFile = destFile,
                totalInputCount = total,
                convertedCount = convertedCount,
                skippedFiles = skippedFiles.toList(),
                pageCount = verifiedPageCount,
                transparentPagesCount = transparentPagesCount,
                outputSizeBytes = destFile.length()
            )
        } catch (t: Throwable) {
            if (!streamClosed) {
                try {
                    cos.close()
                } catch (_: Throwable) {
                }
            }
            tempFile.delete()
            if (t is CancellationException) throw t
            if (t is OutOfMemoryError) {
                System.gc()
                throw IOException("Device ran out of memory while generating PDF. Try freeing background apps or storage.", t)
            }
            throw t
        }
    }

    private fun streamFlateRgbPixelsRange(
        bitmap: Bitmap,
        rowStart: Int,
        width: Int,
        rowCount: Int,
        cos: CountingOutputStream
    ) {
        val w = min(width, bitmap.width)
        val maxY = min(bitmap.height, rowStart + rowCount)
        val deflater = Deflater(Deflater.BEST_SPEED)
        val deflaterOut = DeflaterOutputStream(cos, deflater, 65536)
        val rowPixels = IntArray(w)
        val rgbRow = ByteArray(w * 3)
        try {
            for (y in rowStart until maxY) {
                bitmap.getPixels(rowPixels, 0, w, 0, y, w, 1)
                var p = 0
                for (x in 0 until w) {
                    val px = rowPixels[x]
                    rgbRow[p++] = ((px ushr 16) and 0xFF).toByte()
                    rgbRow[p++] = ((px ushr 8) and 0xFF).toByte()
                    rgbRow[p++] = (px and 0xFF).toByte()
                }
                deflaterOut.write(rgbRow, 0, w * 3)
            }
            deflaterOut.finish()
            deflaterOut.flush()
        } finally {
            deflater.end()
        }
    }

    private fun streamFlateAlphaMaskRange(
        bitmap: Bitmap,
        rowStart: Int,
        width: Int,
        rowCount: Int,
        cos: CountingOutputStream
    ) {
        val w = min(width, bitmap.width)
        val maxY = min(bitmap.height, rowStart + rowCount)
        val deflater = Deflater(Deflater.BEST_SPEED)
        val deflaterOut = DeflaterOutputStream(cos, deflater, 65536)
        val rowPixels = IntArray(w)
        val alphaRow = ByteArray(w)
        try {
            for (y in rowStart until maxY) {
                bitmap.getPixels(rowPixels, 0, w, 0, y, w, 1)
                for (x in 0 until w) {
                    alphaRow[x] = ((rowPixels[x] ushr 24) and 0xFF).toByte()
                }
                deflaterOut.write(alphaRow, 0, w)
            }
            deflaterOut.finish()
            deflaterOut.flush()
        } finally {
            deflater.end()
        }
    }
}
