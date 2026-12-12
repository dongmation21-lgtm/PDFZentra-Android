package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Rect
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import kotlin.math.max
import kotlin.math.min

class AvifDecodeException(
    message: String,
    cause: Throwable? = null
) : Exception(message, cause)

data class AvifDecodedBitmap(
    val bitmap: Bitmap,
    val widthPx: Int,
    val heightPx: Int,
    val hasTransparency: Boolean,
    val exifDpi: Float?,
    val decoderName: String
)

/**
 * Represents a horizontal pixel strip of a decoded AVIF image.
 *
 * When [bitmapRowOffset] == 0 and [stripHeightPx] == [bitmap].height, the strip owns [bitmap].
 * When streaming slices of a larger parent bitmap, [bitmapRowOffset] indexes into [bitmap] without
 * allocating extra per-strip Bitmap copies.
 */
data class AvifDecodedStrip(
    val bitmap: Bitmap,
    val bitmapRowOffset: Int,
    val topPx: Int,
    val stripWidthPx: Int,
    val stripHeightPx: Int,
    val hasTransparency: Boolean
)

data class AvifStreamSummary(
    val widthPx: Int,
    val heightPx: Int,
    val exifDpi: Float?,
    val decoderName: String,
    val stripCount: Int,
    val hasAnyTransparency: Boolean
)

object AvifDecoder {

    const val DEFAULT_MAX_STRIP_HEIGHT_PX = 2048
    private const val MAX_SINGLE_AVIF_BYTES = 64L * 1024L * 1024L

    private class HeaderProbeAbort : RuntimeException()

    fun inspectContainerHeader(stream: InputStream): Pair<Boolean, String> =
        AvifIsobmffParser.inspectContainerHeader(stream)

    fun parseIsobmffMeta(file: File): AvifContainerInfo =
        AvifIsobmffParser.parseIsobmffMeta(file)

    fun inspectDimensions(context: Context, uri: Uri, fileName: String): Pair<Int, Int> {
        var tempFile: File? = null
        try {
            tempFile = File.createTempFile("avif_dim_", ".avif", context.cacheDir)
            copyUriToTempFile(context, uri, tempFile, fileName)
            val meta = try { parseIsobmffMeta(tempFile) } catch (_: Throwable) { AvifContainerInfo(false) }
            if (meta.width > 0 && meta.height > 0) {
                return meta.width to meta.height
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                var w = 0
                var h = 0
                val source = ImageDecoder.createSource(tempFile)
                try {
                    ImageDecoder.decodeBitmap(source) { _, info, _ ->
                        w = info.size.width
                        h = info.size.height
                        throw HeaderProbeAbort()
                    }
                } catch (_: HeaderProbeAbort) {
                } catch (_: Throwable) {
                }
                if (w > 0 && h > 0) return w to h
            }
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(tempFile.absolutePath, opts)
            if (opts.outWidth > 0 && opts.outHeight > 0) {
                return opts.outWidth to opts.outHeight
            }
            throw AvifDecodeException("Unable to read dimensions of AVIF '$fileName'.")
        } finally {
            tempFile?.delete()
        }
    }

    /**
     * Decodes a single AVIF image into one software `ARGB_8888` [Bitmap].
     * Preserved for direct callers; handles `grid` derived AVIFs, multi-extent `iloc`,
     * vertical crop-strip reconstruction, and multi-codec AV1 fallback.
     */
    fun decodeAvif(context: Context, uri: Uri, fileName: String = "image.avif"): AvifDecodedBitmap {
        var combined: Bitmap? = null
        var fullW = 0
        var fullH = 0
        var outDpi: Float? = null
        var outDecoder = ""
        var anyAlpha = false

        try {
            decodeAvifStreamed(
                context = context,
                uri = uri,
                fileName = fileName,
                maxStripHeight = DEFAULT_MAX_STRIP_HEIGHT_PX,
                onStart = { w, h, dpi, decoderName ->
                    fullW = w
                    fullH = h
                    outDpi = dpi
                    outDecoder = decoderName
                    combined = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                },
                onStrip = { strip ->
                    val target = combined ?: return@decodeAvifStreamed
                    if (strip.hasTransparency) anyAlpha = true
                    if (strip.bitmapRowOffset == 0 && strip.stripHeightPx == strip.bitmap.height &&
                        strip.topPx == 0 && strip.stripHeightPx == fullH && strip.stripWidthPx == fullW
                    ) {
                        val copyCanvas = Canvas(target)
                        copyCanvas.drawBitmap(strip.bitmap, 0f, 0f, null)
                    } else {
                        copyStripRows(
                            src = strip.bitmap,
                            srcRowStart = strip.bitmapRowOffset,
                            dst = target,
                            dstRowStart = strip.topPx,
                            width = min(strip.stripWidthPx, fullW),
                            rowCount = min(strip.stripHeightPx, fullH - strip.topPx)
                        )
                    }
                }
            )
            val finalBmp = combined
                ?: throw AvifDecodeException("Unable to decode AVIF '$fileName': decoder produced no pixels.")
            combined = null
            return AvifDecodedBitmap(
                bitmap = finalBmp,
                widthPx = finalBmp.width,
                heightPx = finalBmp.height,
                hasTransparency = anyAlpha,
                exifDpi = outDpi,
                decoderName = outDecoder
            )
        } catch (e: AvifDecodeException) {
            combined?.recycle()
            throw e
        } catch (oom: OutOfMemoryError) {
            combined?.recycle()
            System.gc()
            throw AvifDecodeException(
                "Image '$fileName' exceeds available device memory to decode at full resolution.",
                oom
            )
        } catch (t: Throwable) {
            combined?.recycle()
            throw AvifDecodeException("Unable to decode AVIF '$fileName': ${t.localizedMessage ?: "Decode error"}", t)
        }
    }

    /**
     * Decodes a valid AVIF image and streams horizontal pixel strips ([DEFAULT_MAX_STRIP_HEIGHT_PX] max)
     * in exact top-to-bottom order so PDF generation never holds giant full-canvas bitmaps in RAM when
     * `grid` tiles, crop-strip decoding, or YUV strip extraction are used.
     */
    fun decodeAvifStreamed(
        context: Context,
        uri: Uri,
        fileName: String = "image.avif",
        maxStripHeight: Int = DEFAULT_MAX_STRIP_HEIGHT_PX,
        rangeRect: android.graphics.Rect? = null,
        onStart: (widthPx: Int, heightPx: Int, exifDpi: Float?, decoderName: String) -> Unit,
        onStrip: (AvifDecodedStrip) -> Unit
    ): AvifStreamSummary {
        val safeStripH = max(64, maxStripHeight)
        var tempFile: File? = null
        try {
            tempFile = File.createTempFile("avif_dec_", ".avif", context.cacheDir)
            copyUriToTempFile(context, uri, tempFile, fileName)

            val containerInfo = tempFile.inputStream().use { inspectContainerHeader(it) }
            if (!containerInfo.first) {
                throw AvifDecodeException(
                    "Invalid or corrupted AVIF file: missing AVIF container header (ftyp)."
                )
            }

            val parsedMeta = try {
                parseIsobmffMeta(tempFile)
            } catch (_: Throwable) {
                AvifContainerInfo(isValidAvifContainer = true)
            }
            val exifDpi = AvifIsobmffParser.extractExifDpi(tempFile, parsedMeta)

            if (rangeRect != null && rangeRect.width() > 0 && rangeRect.height() > 0) {
                val regionStreamed = decodeRegionStreamed(
                    file = tempFile,
                    exifDpi = exifDpi,
                    maxStripHeight = safeStripH,
                    rangeRect = rangeRect,
                    onStart = onStart,
                    onStrip = onStrip
                )
                if (regionStreamed != null) return regionStreamed
            }

            var lastError: Throwable? = null

            // Path G: Derived ISOBMFF 'grid' (dimg) AVIF — decode tile-by-tile cleanly without hitting
            // codec frame height caps or giant full-frame allocations.
            if (parsedMeta.gridInfo != null) {
                try {
                    return decodeGridStreamed(
                        tempFile = tempFile,
                        meta = parsedMeta,
                        exifDpi = exifDpi,
                        maxStripHeight = safeStripH,
                        onStart = onStart,
                        onStrip = onStrip
                    )
                } catch (oom: OutOfMemoryError) {
                    System.gc()
                    throw AvifDecodeException(
                        "Image '$fileName' exceeds available device memory while decoding grid tiles.",
                        oom
                    )
                } catch (t: Throwable) {
                    lastError = t
                }
            }

            // Path S1: Primary ImageDecoder (API 28+) full decode
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                try {
                    val bm = decodeWithImageDecoderFull(tempFile, allowHardwareFallback = true)
                    if (bm != null && bm.width > 0 && bm.height > 0) {
                        val argb = ensureSoftwareArgb8888(bm)
                        return emitFullBitmapAsStrips(
                            bitmap = argb,
                            exifDpi = exifDpi,
                            decoderName = "ImageDecoder",
                            maxStripHeight = safeStripH,
                            onStart = onStart,
                            onStrip = onStrip
                        )
                    }
                } catch (oom: OutOfMemoryError) {
                    System.gc()
                    // Fall through to strip-based decoding below before giving up on OOM!
                    lastError = oom
                } catch (t: Throwable) {
                    lastError = t
                }

                // Path S2: ImageDecoder vertical setCrop strip-by-strip fallback (bypasses full-frame
                // Skia buffer / "getPixels failed with error invalid input" / OOM on tall strips).
                try {
                    val streamed = tryImageDecoderCropStrips(
                        file = tempFile,
                        exifDpi = exifDpi,
                        maxStripHeight = safeStripH,
                        onStart = onStart,
                        onStrip = onStrip
                    )
                    if (streamed != null) return streamed
                } catch (oom: OutOfMemoryError) {
                    System.gc()
                    lastError = oom
                } catch (t: Throwable) {
                    if (lastError == null) lastError = t
                }
            }

            // Path S3: Repackage single av01 item into canonical minimal .avif and decode via ImageDecoder
            if (parsedMeta.primaryItemExtents.isNotEmpty() && parsedMeta.gridInfo == null) {
                try {
                    val streamed = tryRepackagedCanonicalAvif(
                        sourceFile = tempFile,
                        meta = parsedMeta,
                        exifDpi = exifDpi,
                        maxStripHeight = safeStripH,
                        onStart = onStart,
                        onStrip = onStrip
                    )
                    if (streamed != null) return streamed
                } catch (oom: OutOfMemoryError) {
                    System.gc()
                    lastError = oom
                } catch (t: Throwable) {
                    if (lastError == null) lastError = t
                }
            }

            // Path S4: BitmapFactory fallback
            try {
                val opts = BitmapFactory.Options().apply {
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val bm = BitmapFactory.decodeFile(tempFile.absolutePath, opts)
                if (bm != null && bm.width > 0 && bm.height > 0) {
                    val transformed = applyClapAndTransforms(
                        bitmap = bm,
                        clap = parsedMeta.clapInfo,
                        rotDeg = resolveFallbackRotation(parsedMeta, tempFile),
                        mirrorAxis = parsedMeta.mirrorAxis
                    )
                    val argb = ensureSoftwareArgb8888(transformed)
                    return emitFullBitmapAsStrips(
                        bitmap = argb,
                        exifDpi = exifDpi,
                        decoderName = "BitmapFactory",
                        maxStripHeight = safeStripH,
                        onStart = onStart,
                        onStrip = onStrip
                    )
                }
                bm?.recycle()
            } catch (oom: OutOfMemoryError) {
                System.gc()
                lastError = oom
            } catch (t: Throwable) {
                if (lastError == null) lastError = t
            }

            // Path S5: Multi-codec MediaCodec("video/av01") with multi-extent iloc + nclx + 10-bit P010 + strip streaming
            if (parsedMeta.primaryItemExtents.isNotEmpty() && parsedMeta.width > 0 && parsedMeta.height > 0) {
                try {
                    val streamed = decodePrimaryAv1ViaMediaCodecStreamed(
                        file = tempFile,
                        meta = parsedMeta,
                        exifDpi = exifDpi,
                        maxStripHeight = safeStripH,
                        onStart = onStart,
                        onStrip = onStrip
                    )
                    if (streamed != null) return streamed
                } catch (oom: OutOfMemoryError) {
                    System.gc()
                    throw AvifDecodeException(
                        "Image '$fileName' exceeds available device memory during AV1 decoding.",
                        oom
                    )
                } catch (t: Throwable) {
                    if (lastError == null) lastError = t
                }
            }

            val reason = lastError?.localizedMessage?.takeIf { it.isNotBlank() }
                ?: "Device does not support this AVIF profile or the file is corrupted (SDK ${Build.VERSION.SDK_INT})."
            throw AvifDecodeException("Unable to decode AVIF '$fileName': $reason", lastError)
        } finally {
            tempFile?.delete()
        }
    }

    private fun decodeGridStreamed(
        tempFile: File,
        meta: AvifContainerInfo,
        exifDpi: Float?,
        maxStripHeight: Int,
        onStart: (widthPx: Int, heightPx: Int, exifDpi: Float?, decoderName: String) -> Unit,
        onStrip: (AvifDecodedStrip) -> Unit
    ): AvifStreamSummary {
        val grid = meta.gridInfo ?: throw AvifDecodeException("Missing grid layout")
        val totalExpectedTiles = grid.rows * grid.cols
        if (grid.tileItemIds.size < totalExpectedTiles) {
            throw AvifDecodeException(
                "AVIF grid declares ${grid.rows}x${grid.cols} ($totalExpectedTiles) tiles, but only ${grid.tileItemIds.size} found."
            )
        }

        val tileTempFile = File.createTempFile("avif_tile_", ".avif", tempFile.parentFile)
        try {
            val firstTileItem = meta.itemsById[grid.tileItemIds[0]]
                ?: throw AvifDecodeException("Missing first AVIF grid tile item")

            // Decode tile (0,0) first to confirm tile dimensions when ispe is missing or differs
            val firstTileBmp = decodeSingleItemToBitmap(tempFile, firstTileItem, tileTempFile, meta)
                ?: throw AvifDecodeException("Unable to decode first AVIF grid tile")

            try {
                val tileW = if (firstTileItem.width > 0) firstTileItem.width else firstTileBmp.width
                val tileH = if (firstTileItem.height > 0) firstTileItem.height else firstTileBmp.height
                val rawOutW = if (grid.outputWidth > 0) grid.outputWidth else grid.cols * tileW
                val rawOutH = if (grid.outputHeight > 0) grid.outputHeight else grid.rows * tileH

                // Grid-level clean aperture & transforms
                val cropRect = meta.clapInfo?.computeCropRect(rawOutW, rawOutH)
                val croppedW = cropRect?.width() ?: rawOutW
                val croppedH = cropRect?.height() ?: rawOutH
                val rot = meta.rotationDegrees
                val mirror = meta.mirrorAxis
                val finalW = if (rot == 90 || rot == 270) croppedH else croppedW
                val finalH = if (rot == 90 || rot == 270) croppedW else croppedH

                // Check optional grid-level single alpha item if small enough
                var gridAlphaLuma: ByteArray? = null
                if (meta.alphaItemId != -1) {
                    val alphaItem = meta.itemsById[meta.alphaItemId]
                    if (alphaItem != null && alphaItem.itemType == "av01" && alphaItem.extents.isNotEmpty()) {
                        val alphaBytes = AvifIsobmffParser.readItemBytes(tempFile, alphaItem.extents, MAX_SINGLE_AVIF_BYTES)
                        if (alphaBytes != null) {
                            gridAlphaLuma = AvifAv1MediaCodec.decodeAlphaLumaPlane(
                                alphaBytes, rawOutW, rawOutH, alphaItem.av1ConfigRecord
                            )
                        }
                    }
                }

                onStart(finalW, finalH, exifDpi, "Grid-TileDecoder")

                var stripCount = 0
                var anyAlpha = false

                if (rot == 0 && mirror < 0 && cropRect == null) {
                    // Fast streaming row-by-row top-to-bottom without allocating full output canvas
                    for (r in 0 until grid.rows) {
                        val yTop = r * tileH
                        val rowVisH = min(tileH, rawOutH - yTop)
                        if (rowVisH <= 0) break

                        val rowBitmap = Bitmap.createBitmap(rawOutW, rowVisH, Bitmap.Config.ARGB_8888)
                        val rowHasAlpha = try {
                            for (c in 0 until grid.cols) {
                                val xLeft = c * tileW
                                val colVisW = min(tileW, rawOutW - xLeft)
                                if (colVisW <= 0) break

                                val tileBmp = if (r == 0 && c == 0) {
                                    firstTileBmp
                                } else {
                                    val tId = grid.tileItemIds[r * grid.cols + c]
                                    val tItem = meta.itemsById[tId]
                                        ?: throw AvifDecodeException("Missing AVIF tile #$tId")
                                    decodeSingleItemToBitmap(tempFile, tItem, tileTempFile, meta)
                                        ?: throw AvifDecodeException("Failed to decode AVIF grid tile ($r, $c)")
                                }

                                try {
                                    copyRectToCanvas(tileBmp, rowBitmap, xLeft, 0, min(colVisW, tileBmp.width), min(rowVisH, tileBmp.height))
                                } finally {
                                    if (!tileBmp.isRecycled) tileBmp.recycle()
                                }
                            }

                            if (gridAlphaLuma != null && gridAlphaLuma.size == rawOutW * rawOutH) {
                                applyLumaAlphaSlice(rowBitmap, gridAlphaLuma, rawOutW, yTop, rowVisH)
                            }

                            detectActualTransparency(rowBitmap)
                        } catch (t: Throwable) {
                            if (!rowBitmap.isRecycled) rowBitmap.recycle()
                            throw t
                        }

                        if (rowHasAlpha) anyAlpha = true

                        try {
                            var localY = 0
                            while (localY < rowVisH) {
                                val sliceH = min(maxStripHeight, rowVisH - localY)
                                val sliceAlpha = if (rowHasAlpha) {
                                    detectActualTransparencyRange(rowBitmap, localY, sliceH)
                                } else false
                                onStrip(
                                    AvifDecodedStrip(
                                        bitmap = rowBitmap,
                                        bitmapRowOffset = localY,
                                        topPx = yTop + localY,
                                        stripWidthPx = rawOutW,
                                        stripHeightPx = sliceH,
                                        hasTransparency = sliceAlpha
                                    )
                                )
                                stripCount++
                                localY += sliceH
                            }
                        } finally {
                            if (!rowBitmap.isRecycled) rowBitmap.recycle()
                        }
                    }
                } else {
                    // Transformed grid (rotated / mirrored / clean-aperture cropped)
                    val fullCanvas = Bitmap.createBitmap(rawOutW, rawOutH, Bitmap.Config.ARGB_8888)
                    val transformed = try {
                        for (r in 0 until grid.rows) {
                            val yTop = r * tileH
                            val rowVisH = min(tileH, rawOutH - yTop)
                            if (rowVisH <= 0) break
                            for (c in 0 until grid.cols) {
                                val xLeft = c * tileW
                                val colVisW = min(tileW, rawOutW - xLeft)
                                if (colVisW <= 0) break
                                val tileBmp = if (r == 0 && c == 0) {
                                    firstTileBmp
                                } else {
                                    val tId = grid.tileItemIds[r * grid.cols + c]
                                    val tItem = meta.itemsById[tId]
                                        ?: throw AvifDecodeException("Missing AVIF tile #$tId")
                                    decodeSingleItemToBitmap(tempFile, tItem, tileTempFile, meta)
                                        ?: throw AvifDecodeException("Failed to decode AVIF grid tile ($r, $c)")
                                }
                                try {
                                    copyRectToCanvas(tileBmp, fullCanvas, xLeft, yTop, min(colVisW, tileBmp.width), min(rowVisH, tileBmp.height))
                                } finally {
                                    if (!tileBmp.isRecycled) tileBmp.recycle()
                                }
                            }
                        }
                        if (gridAlphaLuma != null && gridAlphaLuma.size == rawOutW * rawOutH) {
                            applyLumaAlphaSlice(fullCanvas, gridAlphaLuma, rawOutW, 0, rawOutH)
                        }
                        applyClapAndTransforms(fullCanvas, meta.clapInfo, rot, mirror)
                    } catch (t: Throwable) {
                        if (!fullCanvas.isRecycled) fullCanvas.recycle()
                        throw t
                    }

                    try {
                        val totalH = transformed.height
                        val totalW = transformed.width
                        val hasAlpha = detectActualTransparency(transformed)
                        if (hasAlpha) anyAlpha = true
                        var y = 0
                        while (y < totalH) {
                            val sliceH = min(maxStripHeight, totalH - y)
                            val sliceAlpha = if (hasAlpha) detectActualTransparencyRange(transformed, y, sliceH) else false
                            onStrip(
                                AvifDecodedStrip(
                                    bitmap = transformed,
                                    bitmapRowOffset = y,
                                    topPx = y,
                                    stripWidthPx = totalW,
                                    stripHeightPx = sliceH,
                                    hasTransparency = sliceAlpha
                                )
                            )
                            stripCount++
                            y += sliceH
                        }
                    } finally {
                        if (!transformed.isRecycled) transformed.recycle()
                    }
                }

                return AvifStreamSummary(
                    widthPx = finalW,
                    heightPx = finalH,
                    exifDpi = exifDpi,
                    decoderName = "Grid-TileDecoder",
                    stripCount = stripCount,
                    hasAnyTransparency = anyAlpha
                )
            } finally {
                if (!firstTileBmp.isRecycled) firstTileBmp.recycle()
            }
        } finally {
            tileTempFile.delete()
        }
    }

    private fun decodeSingleItemToBitmap(
        sourceFile: File,
        item: AvifItemInfo,
        reusableTileFile: File,
        parentMeta: AvifContainerInfo
    ): Bitmap? {
        if (item.extents.isEmpty()) return null
        val obuBytes = AvifIsobmffParser.readItemBytes(sourceFile, item.extents, MAX_SINGLE_AVIF_BYTES)
            ?: return null

        val alphaItem = if (item.alphaItemId != -1) parentMeta.itemsById[item.alphaItemId] else null
        val alphaBytes = if (alphaItem != null && alphaItem.extents.isNotEmpty()) {
            AvifIsobmffParser.readItemBytes(sourceFile, alphaItem.extents, 32L * 1024L * 1024L)
        } else null

        // 1. Canonical single-tile AVIF via ImageDecoder (handles 8/10-bit, CICP, subsampling, alpha)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && item.width > 0 && item.height > 0) {
            try {
                val tileAvifBytes = AvifIsobmffParser.buildCanonicalSingleAvifBytes(
                    width = item.width,
                    height = item.height,
                    obuBytes = obuBytes,
                    av1C = item.av1ConfigRecord,
                    colorInfo = item.colorInfo,
                    alphaObuBytes = alphaBytes,
                    alphaAv1C = alphaItem?.av1ConfigRecord
                )
                reusableTileFile.writeBytes(tileAvifBytes)
                val bm = decodeWithImageDecoderFull(reusableTileFile, allowHardwareFallback = true)
                if (bm != null && bm.width > 0 && bm.height > 0) {
                    return ensureSoftwareArgb8888(
                        applyClapAndTransforms(bm, item.clapInfo, item.rotationDegrees, item.mirrorAxis)
                    )
                }
            } catch (_: Throwable) {
            }

            // 2. BitmapFactory on canonical tile
            try {
                val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
                val bm = BitmapFactory.decodeFile(reusableTileFile.absolutePath, opts)
                if (bm != null && bm.width > 0 && bm.height > 0) {
                    return ensureSoftwareArgb8888(
                        applyClapAndTransforms(bm, item.clapInfo, item.rotationDegrees, item.mirrorAxis)
                    )
                }
            } catch (_: Throwable) {
            }
        }

        // 3. Multi-codec MediaCodec("video/av01") on raw tile OBU
        if (item.width > 0 && item.height > 0) {
            val colorBmp = AvifAv1MediaCodec.decodeColorItem(
                obuBytes = obuBytes,
                expectedW = item.width,
                expectedH = item.height,
                av1C = item.av1ConfigRecord,
                colorInfo = item.colorInfo
            )
            if (colorBmp != null) {
                if (alphaBytes != null) {
                    val alphaLuma = AvifAv1MediaCodec.decodeAlphaLumaPlane(
                        alphaBytes, item.width, item.height, alphaItem?.av1ConfigRecord
                    )
                    if (alphaLuma != null && alphaLuma.size == item.width * item.height) {
                        applyLumaAlphaSlice(colorBmp, alphaLuma, item.width, 0, item.height)
                    }
                }
                return ensureSoftwareArgb8888(
                    applyClapAndTransforms(colorBmp, item.clapInfo, item.rotationDegrees, item.mirrorAxis)
                )
            }
        }

        return null
    }

    private fun decodeWithImageDecoderFull(file: File, allowHardwareFallback: Boolean): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
        val source = ImageDecoder.createSource(file)
        return try {
            ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.isMutableRequired = false
            }
        } catch (t: Throwable) {
            if (!allowHardwareFallback || t is OutOfMemoryError) throw t
            // Retry with default allocator in case software allocator failed on wide color / 10-bit profile
            val bm = ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_DEFAULT
                decoder.isMutableRequired = false
            }
            ensureSoftwareArgb8888(bm)
        }
    }

    private fun tryImageDecoderCropStrips(
        file: File,
        exifDpi: Float?,
        maxStripHeight: Int,
        onStart: (widthPx: Int, heightPx: Int, exifDpi: Float?, decoderName: String) -> Unit,
        onStrip: (AvifDecodedStrip) -> Unit
    ): AvifStreamSummary? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null

        var imgW = 0
        var imgH = 0
        val source = ImageDecoder.createSource(file)
        try {
            ImageDecoder.decodeBitmap(source) { _, info, _ ->
                imgW = info.size.width
                imgH = info.size.height
                throw HeaderProbeAbort()
            }
        } catch (_: HeaderProbeAbort) {
            // Expected fast header extraction
        } catch (_: Throwable) {
            return null
        }

        if (imgW <= 0 || imgH <= 0) return null

        // Decode strip 0 BEFORE invoking onStart so we only commit if crop-strip decoding actually works
        val firstH = min(maxStripHeight, imgH)
        val firstBmp = decodeCropStripWithImageDecoder(source, 0, firstH, imgW) ?: return null

        var started = false
        var stripCount = 0
        var anyAlpha = false

        try {
            onStart(imgW, imgH, exifDpi, "ImageDecoder-CropTiled")
            started = true

            val firstArgb = ensureSoftwareArgb8888(firstBmp)
            val firstAlpha = try {
                val hasAlpha = detectActualTransparency(firstArgb)
                if (hasAlpha) anyAlpha = true
                onStrip(
                    AvifDecodedStrip(
                        bitmap = firstArgb,
                        bitmapRowOffset = 0,
                        topPx = 0,
                        stripWidthPx = firstArgb.width,
                        stripHeightPx = firstArgb.height,
                        hasTransparency = hasAlpha
                    )
                )
                stripCount++
                hasAlpha
            } finally {
                if (!firstArgb.isRecycled) firstArgb.recycle()
            }

            var y = firstH
            while (y < imgH) {
                val sliceH = min(maxStripHeight, imgH - y)
                val stripRaw = decodeCropStripWithImageDecoder(source, y, y + sliceH, imgW)
                    ?: throw AvifDecodeException("ImageDecoder crop strip failed at row $y of $imgH")
                val stripArgb = ensureSoftwareArgb8888(stripRaw)
                try {
                    val alpha = if (firstAlpha || stripArgb.hasAlpha()) detectActualTransparency(stripArgb) else false
                    if (alpha) anyAlpha = true
                    onStrip(
                        AvifDecodedStrip(
                            bitmap = stripArgb,
                            bitmapRowOffset = 0,
                            topPx = y,
                            stripWidthPx = stripArgb.width,
                            stripHeightPx = stripArgb.height,
                            hasTransparency = alpha
                        )
                    )
                    stripCount++
                } finally {
                    if (!stripArgb.isRecycled) stripArgb.recycle()
                }
                y += sliceH
            }

            return AvifStreamSummary(
                widthPx = imgW,
                heightPx = imgH,
                exifDpi = exifDpi,
                decoderName = "ImageDecoder-CropTiled",
                stripCount = stripCount,
                hasAnyTransparency = anyAlpha
            )
        } catch (t: Throwable) {
            if (!started && !firstBmp.isRecycled) firstBmp.recycle()
            if (started) throw t
            return null
        }
    }

    private fun decodeCropStripWithImageDecoder(
        source: ImageDecoder.Source,
        top: Int,
        bottom: Int,
        width: Int
    ): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
        val allocators = intArrayOf(ImageDecoder.ALLOCATOR_SOFTWARE, ImageDecoder.ALLOCATOR_DEFAULT)
        for (alloc in allocators) {
            try {
                val bm = ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                    decoder.allocator = alloc
                    decoder.isMutableRequired = false
                    decoder.setCrop(Rect(0, top, width, bottom))
                }
                if (bm.width > 0 && bm.height > 0) {
                    return ensureSoftwareArgb8888(bm)
                }
                bm.recycle()
            } catch (_: Throwable) {
            }
        }
        return null
    }

    private fun tryRepackagedCanonicalAvif(
        sourceFile: File,
        meta: AvifContainerInfo,
        exifDpi: Float?,
        maxStripHeight: Int,
        onStart: (widthPx: Int, heightPx: Int, exifDpi: Float?, decoderName: String) -> Unit,
        onStrip: (AvifDecodedStrip) -> Unit
    ): AvifStreamSummary? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
        if (meta.width <= 0 || meta.height <= 0 || meta.primaryItemExtents.isEmpty()) return null

        val obuBytes = AvifIsobmffParser.readItemBytes(sourceFile, meta.primaryItemExtents, MAX_SINGLE_AVIF_BYTES)
            ?: return null
        val alphaBytes = if (meta.alphaItemExtents.isNotEmpty()) {
            AvifIsobmffParser.readItemBytes(sourceFile, meta.alphaItemExtents, 32L * 1024L * 1024L)
        } else null
        val alphaAv1C = if (meta.alphaItemId != -1) meta.itemsById[meta.alphaItemId]?.av1ConfigRecord else null

        val canonicalBytes = AvifIsobmffParser.buildCanonicalSingleAvifBytes(
            width = meta.width,
            height = meta.height,
            obuBytes = obuBytes,
            av1C = meta.av1ConfigRecord,
            colorInfo = meta.colorInfo,
            alphaObuBytes = alphaBytes,
            alphaAv1C = alphaAv1C
        )

        var canonicalFile: File? = null
        try {
            canonicalFile = File.createTempFile("avif_canon_", ".avif", sourceFile.parentFile)
            canonicalFile.writeBytes(canonicalBytes)

            val hasSimpleTransform = meta.rotationDegrees == 0 && meta.mirrorAxis < 0 && meta.clapInfo == null
            if (hasSimpleTransform) {
                val cropStreamed = tryImageDecoderCropStrips(
                    file = canonicalFile,
                    exifDpi = exifDpi,
                    maxStripHeight = maxStripHeight,
                    onStart = onStart,
                    onStrip = onStrip
                )
                if (cropStreamed != null) return cropStreamed.copy(decoderName = "ImageDecoder-CanonicalTiled")
            }

            val fullBm = decodeWithImageDecoderFull(canonicalFile, allowHardwareFallback = true)
            if (fullBm != null && fullBm.width > 0 && fullBm.height > 0) {
                val transformed = applyClapAndTransforms(
                    bitmap = fullBm,
                    clap = meta.clapInfo,
                    rotDeg = meta.rotationDegrees,
                    mirrorAxis = meta.mirrorAxis
                )
                return emitFullBitmapAsStrips(
                    bitmap = ensureSoftwareArgb8888(transformed),
                    exifDpi = exifDpi,
                    decoderName = "ImageDecoder-Canonical",
                    maxStripHeight = maxStripHeight,
                    onStart = onStart,
                    onStrip = onStrip
                )
            }
            return null
        } finally {
            canonicalFile?.delete()
        }
    }

    private fun decodePrimaryAv1ViaMediaCodecStreamed(
        file: File,
        meta: AvifContainerInfo,
        exifDpi: Float?,
        maxStripHeight: Int,
        onStart: (widthPx: Int, heightPx: Int, exifDpi: Float?, decoderName: String) -> Unit,
        onStrip: (AvifDecodedStrip) -> Unit
    ): AvifStreamSummary? {
        val obuBytes = AvifIsobmffParser.readItemBytes(file, meta.primaryItemExtents, MAX_SINGLE_AVIF_BYTES)
            ?: return null
        val hasAlpha = meta.alphaItemExtents.isNotEmpty()
        val isIdentityTransform = meta.rotationDegrees == 0 && meta.mirrorAxis < 0 && meta.clapInfo == null

        if (isIdentityTransform && !hasAlpha) {
            var started = false
            var stripCount = 0
            AvifAv1MediaCodec.decodeColorItem(
                obuBytes = obuBytes,
                expectedW = meta.width,
                expectedH = meta.height,
                av1C = meta.av1ConfigRecord,
                colorInfo = meta.colorInfo,
                maxStripHeight = maxStripHeight,
                onStrip = { yTop, stripBmp ->
                    if (!started) {
                        onStart(meta.width, meta.height, exifDpi, "MediaCodec-AV1-Tiled")
                        started = true
                    }
                    try {
                        onStrip(
                            AvifDecodedStrip(
                                bitmap = stripBmp,
                                bitmapRowOffset = 0,
                                topPx = yTop,
                                stripWidthPx = stripBmp.width,
                                stripHeightPx = stripBmp.height,
                                hasTransparency = false
                            )
                        )
                        stripCount++
                    } finally {
                        if (!stripBmp.isRecycled) stripBmp.recycle()
                    }
                }
            )
            if (started) {
                return AvifStreamSummary(
                    widthPx = meta.width,
                    heightPx = meta.height,
                    exifDpi = exifDpi,
                    decoderName = "MediaCodec-AV1-Tiled",
                    stripCount = stripCount,
                    hasAnyTransparency = false
                )
            }
        }

        val colorBmp = AvifAv1MediaCodec.decodeColorItem(
            obuBytes = obuBytes,
            expectedW = meta.width,
            expectedH = meta.height,
            av1C = meta.av1ConfigRecord,
            colorInfo = meta.colorInfo
        ) ?: return null

        if (hasAlpha) {
            try {
                val alphaBytes = AvifIsobmffParser.readItemBytes(file, meta.alphaItemExtents, 32L * 1024L * 1024L)
                val alphaAv1C = if (meta.alphaItemId != -1) meta.itemsById[meta.alphaItemId]?.av1ConfigRecord else null
                if (alphaBytes != null) {
                    val alphaLuma = AvifAv1MediaCodec.decodeAlphaLumaPlane(alphaBytes, meta.width, meta.height, alphaAv1C)
                    if (alphaLuma != null && alphaLuma.size == meta.width * meta.height) {
                        applyLumaAlphaSlice(colorBmp, alphaLuma, meta.width, 0, meta.height)
                    }
                }
            } catch (_: Throwable) {
            }
        }

        val transformed = applyClapAndTransforms(colorBmp, meta.clapInfo, meta.rotationDegrees, meta.mirrorAxis)
        return emitFullBitmapAsStrips(
            bitmap = ensureSoftwareArgb8888(transformed),
            exifDpi = exifDpi,
            decoderName = "MediaCodec-AV1",
            maxStripHeight = maxStripHeight,
            onStart = onStart,
            onStrip = onStrip
        )
    }

    private fun emitFullBitmapAsStrips(
        bitmap: Bitmap,
        exifDpi: Float?,
        decoderName: String,
        maxStripHeight: Int,
        onStart: (widthPx: Int, heightPx: Int, exifDpi: Float?, decoderName: String) -> Unit,
        onStrip: (AvifDecodedStrip) -> Unit
    ): AvifStreamSummary {
        try {
            val w = bitmap.width
            val h = bitmap.height
            val anyAlpha = detectActualTransparency(bitmap)
            onStart(w, h, exifDpi, decoderName)

            var y = 0
            var count = 0
            while (y < h) {
                val stripH = min(maxStripHeight, h - y)
                val stripAlpha = if (anyAlpha) detectActualTransparencyRange(bitmap, y, stripH) else false
                onStrip(
                    AvifDecodedStrip(
                        bitmap = bitmap,
                        bitmapRowOffset = y,
                        topPx = y,
                        stripWidthPx = w,
                        stripHeightPx = stripH,
                        hasTransparency = stripAlpha
                    )
                )
                count++
                y += stripH
            }
            return AvifStreamSummary(
                widthPx = w,
                heightPx = h,
                exifDpi = exifDpi,
                decoderName = decoderName,
                stripCount = count,
                hasAnyTransparency = anyAlpha
            )
        } finally {
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
    }

    private fun copyUriToTempFile(context: Context, uri: Uri, tempFile: File, fileName: String) {
        val stream = try {
            context.contentResolver.openInputStream(uri)
        } catch (e: Exception) {
            throw AvifDecodeException("Cannot open file '$fileName': ${e.localizedMessage ?: "Access denied"}", e)
        } ?: throw AvifDecodeException("Cannot open file '$fileName': stream unavailable.")

        var totalBytes = 0L
        stream.use { input ->
            FileOutputStream(tempFile).use { out ->
                val buf = ByteArray(65536)
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    out.write(buf, 0, read)
                    totalBytes += read
                }
            }
        }
        if (totalBytes < 12L) {
            throw AvifDecodeException("File '$fileName' is empty or too small to be a valid AVIF image.")
        }
    }

    private fun ensureSoftwareArgb8888(bitmap: Bitmap): Bitmap {
        if (bitmap.config == Bitmap.Config.ARGB_8888 && !bitmap.isRecycled) {
            return bitmap
        }
        val converted = bitmap.copy(Bitmap.Config.ARGB_8888, false)
        if (converted != null && converted !== bitmap) {
            bitmap.recycle()
            return converted
        }
        return bitmap
    }

    fun detectActualTransparency(bitmap: Bitmap): Boolean {
        return detectActualTransparencyRange(bitmap, 0, bitmap.height)
    }

    fun detectActualTransparencyRange(bitmap: Bitmap, rowStart: Int, rowCount: Int): Boolean {
        if (!bitmap.hasAlpha() || bitmap.width <= 0 || rowCount <= 0) return false
        val w = bitmap.width
        val maxY = min(bitmap.height, rowStart + rowCount)
        val row = IntArray(w)
        for (y in rowStart until maxY) {
            bitmap.getPixels(row, 0, w, 0, y, w, 1)
            for (x in 0 until w) {
                if (((row[x] ushr 24) and 0xFF) < 255) {
                    return true
                }
            }
        }
        return false
    }

    private fun resolveFallbackRotation(meta: AvifContainerInfo, file: File): Int {
        if (meta.rotationDegrees != 0) return meta.rotationDegrees
        return try {
            val exif = ExifInterface(file.absolutePath)
            when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90
                ExifInterface.ORIENTATION_ROTATE_180 -> 180
                ExifInterface.ORIENTATION_ROTATE_270 -> 270
                else -> 0
            }
        } catch (_: Exception) {
            0
        }
    }

    private fun applyClapAndTransforms(
        bitmap: Bitmap,
        clap: AvifClapInfo?,
        rotDeg: Int,
        mirrorAxis: Int
    ): Bitmap {
        var current = bitmap
        val crop = clap?.computeCropRect(current.width, current.height)
        if (crop != null && crop.width() > 0 && crop.height() > 0) {
            val cropped = Bitmap.createBitmap(current, crop.left, crop.top, crop.width(), crop.height())
            if (cropped !== current) current.recycle()
            current = cropped
        }
        if (rotDeg == 0 && mirrorAxis < 0) return current

        val matrix = Matrix()
        if (rotDeg != 0) {
            matrix.postRotate(rotDeg.toFloat())
        }
        if (mirrorAxis == 0) {
            matrix.postScale(1f, -1f)
        } else if (mirrorAxis == 1) {
            matrix.postScale(-1f, 1f)
        }
        val transformed = Bitmap.createBitmap(current, 0, 0, current.width, current.height, matrix, true)
        if (transformed !== current) current.recycle()
        return transformed
    }

    private fun copyRectToCanvas(
        src: Bitmap,
        dst: Bitmap,
        dstX: Int,
        dstY: Int,
        copyW: Int,
        copyH: Int
    ) {
        if (copyW <= 0 || copyH <= 0) return
        val row = IntArray(copyW)
        val maxRows = min(copyH, min(src.height, dst.height - dstY))
        val safeW = min(copyW, min(src.width, dst.width - dstX))
        if (safeW <= 0 || maxRows <= 0) return
        for (y in 0 until maxRows) {
            src.getPixels(row, 0, safeW, 0, y, safeW, 1)
            dst.setPixels(row, 0, safeW, dstX, dstY + y, safeW, 1)
        }
    }

    private fun copyStripRows(
        src: Bitmap,
        srcRowStart: Int,
        dst: Bitmap,
        dstRowStart: Int,
        width: Int,
        rowCount: Int
    ) {
        if (width <= 0 || rowCount <= 0) return
        val row = IntArray(width)
        for (y in 0 until rowCount) {
            src.getPixels(row, 0, width, 0, srcRowStart + y, width, 1)
            dst.setPixels(row, 0, width, 0, dstRowStart + y, width, 1)
        }
    }

    private fun applyLumaAlphaSlice(
        targetBitmap: Bitmap,
        alphaLuma: ByteArray,
        fullWidth: Int,
        alphaRowOffset: Int,
        rowCount: Int
    ) {
        val w = min(targetBitmap.width, fullWidth)
        val pixels = IntArray(w)
        val maxY = min(rowCount, targetBitmap.height)
        for (y in 0 until maxY) {
            targetBitmap.getPixels(pixels, 0, w, 0, y, w, 1)
            val rowOff = (alphaRowOffset + y) * fullWidth
            if (rowOff + w > alphaLuma.size) break
            for (x in 0 until w) {
                val a = alphaLuma[rowOff + x].toInt() and 0xFF
                pixels[x] = (pixels[x] and 0x00FFFFFF) or (a shl 24)
            }
            targetBitmap.setPixels(pixels, 0, w, 0, y, w, 1)
        }
    }

    private fun decodeRegionStreamed(
        file: File,
        exifDpi: Float?,
        maxStripHeight: Int,
        rangeRect: android.graphics.Rect,
        onStart: (widthPx: Int, heightPx: Int, exifDpi: Float?, decoderName: String) -> Unit,
        onStrip: (AvifDecodedStrip) -> Unit
    ): AvifStreamSummary? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
        val startY = rangeRect.top
        val endY = rangeRect.bottom
        val sliceW = rangeRect.width().takeIf { it > 0 } ?: return null
        val sliceH = endY - startY
        if (sliceH <= 0 || sliceW <= 0) return null

        val source = ImageDecoder.createSource(file)
        var started = false
        var stripCount = 0
        var anyAlpha = false

        try {
            var y = startY
            while (y < endY) {
                val chunkH = min(maxStripHeight, endY - y)
                val stripRaw = decodeCropStripWithImageDecoder(source, y, y + chunkH, sliceW) ?: break
                val stripArgb = ensureSoftwareArgb8888(stripRaw)
                if (!started) {
                    onStart(sliceW, sliceH, exifDpi, "ImageDecoder-Region")
                    started = true
                }
                val alpha = detectActualTransparency(stripArgb)
                if (alpha) anyAlpha = true
                onStrip(
                    AvifDecodedStrip(
                        bitmap = stripArgb,
                        bitmapRowOffset = 0,
                        topPx = y - startY,
                        stripWidthPx = stripArgb.width,
                        stripHeightPx = stripArgb.height,
                        hasTransparency = alpha
                    )
                )
                stripCount++
                y += chunkH
            }
            if (started && stripCount > 0) {
                return AvifStreamSummary(sliceW, sliceH, exifDpi, "ImageDecoder-Region", stripCount, anyAlpha)
            }
        } catch (_: Throwable) {
        }
        return null
    }
}
