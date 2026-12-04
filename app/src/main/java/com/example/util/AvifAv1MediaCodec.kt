package com.example.util

import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.min

/**
 * Multi-codec `video/av01` decoder helper for AVIF primary items, `grid` tiles, and alpha planes.
 *
 * Improvements over single-codec decoding:
 * - Scans all `video/av01` decoders via [MediaCodecList], prioritizing software decoders
 *   (e.g. `c2.android.av1.decoder`, `dav1d`) which tolerate ultra-tall and non-aligned frames.
 * - Sets [MediaFormat.KEY_MAX_INPUT_SIZE] to prevent [java.nio.BufferOverflowException] on large frames.
 * - Tries both `csd-0 = av1C` and self-contained Sequence Header OBU prepending when `av1C.configOBUs` exists.
 * - Handles 8-bit `YUV_420_888`, 10-bit `YCBCR_P010`, raw `ByteBuffer` fallback, and CICP (`nclx`) color matrices.
 * - Streams ultra-tall decoded YUV frames directly into bounded-height `Bitmap` strips without allocating a giant full bitmap.
 */
object AvifAv1MediaCodec {

    private const val MIME_AV1 = "video/av01"
    private const val FORMAT_YCBCR_P010 = 54 // ImageFormat.YCBCR_P010 (API 31+)
    private const val COLOR_FORMAT_YUV_P010 = 54 // MediaCodecInfo.CodecCapabilities.COLOR_FormatYUVP010
    private const val COLOR_FORMAT_YUV420_PLANAR = 19 // MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar
    private const val COLOR_FORMAT_YUV420_SEMI_PLANAR = 21 // MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar
    private const val COLOR_FORMAT_YUV420_PACKED_SEMI_PLANAR = 39 // MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420PackedSemiPlanar

    fun decodeColorItem(
        obuBytes: ByteArray,
        expectedW: Int,
        expectedH: Int,
        av1C: ByteArray?,
        colorInfo: AvifColorInfo?,
        maxStripHeight: Int? = null,
        onStrip: ((topPx: Int, stripBitmap: Bitmap) -> Unit)? = null
    ): Bitmap? {
        if (obuBytes.isEmpty() || expectedW <= 0 || expectedH <= 0) return null

        val codecCandidates = findAv1Decoders()
        val bitstreamVariants = buildBitstreamVariants(obuBytes, av1C)

        for (codecName in codecCandidates) {
            for ((payload, useCsd) in bitstreamVariants) {
                val decoded = tryDecodeWithCodec(
                    codecName = codecName,
                    obuBytes = payload,
                    expectedW = expectedW,
                    expectedH = expectedH,
                    csd0 = if (useCsd) av1C else null,
                    colorInfo = colorInfo,
                    maxStripHeight = maxStripHeight,
                    onStrip = onStrip
                )
                if (decoded != null || onStrip != null && stripEmittedFlag.get() == true) {
                    return decoded
                }
            }
        }
        return null
    }

    // Per-call indicator only needed when streaming strips returns null intentionally after emitting strips
    private val stripEmittedFlag = ThreadLocal<Boolean>()

    fun decodeAlphaLumaPlane(
        obuBytes: ByteArray,
        expectedW: Int,
        expectedH: Int,
        av1C: ByteArray?
    ): ByteArray? {
        if (obuBytes.isEmpty() || expectedW <= 0 || expectedH <= 0) return null
        val codecCandidates = findAv1Decoders()
        val bitstreamVariants = buildBitstreamVariants(obuBytes, av1C)

        for (codecName in codecCandidates) {
            for ((payload, useCsd) in bitstreamVariants) {
                val luma = tryDecodeLumaWithCodec(
                    codecName = codecName,
                    obuBytes = payload,
                    expectedW = expectedW,
                    expectedH = expectedH,
                    csd0 = if (useCsd) av1C else null
                )
                if (luma != null) return luma
            }
        }
        return null
    }

    private fun findAv1Decoders(): List<String?> {
        return try {
            val infos = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
                .filter { !it.isEncoder && it.supportedTypes.any { t -> t.equals(MIME_AV1, ignoreCase = true) } }
            val sorted = infos.sortedBy { info ->
                val n = info.name.lowercase()
                val isSw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    info.isSoftwareOnly
                } else {
                    n.startsWith("c2.android.") || n.startsWith("omx.google.")
                }
                when {
                    n.contains("dav1d") -> 0
                    isSw && n.startsWith("c2.android.") -> 1
                    isSw -> 2
                    else -> 3
                }
            }.map { it.name }.distinct()
            if (sorted.isEmpty()) listOf(null) else sorted + listOf<String?>(null)
        } catch (_: Throwable) {
            listOf(null)
        }
    }

    private fun buildBitstreamVariants(obuBytes: ByteArray, av1C: ByteArray?): List<Pair<ByteArray, Boolean>> {
        val variants = ArrayList<Pair<ByteArray, Boolean>>(3)
        val hasConfigObus = av1C != null && av1C.size > 4
        val configObus = if (hasConfigObus) av1C.copyOfRange(4, av1C.size) else null
        val hasSeqHdr = containsSequenceHeaderObu(obuBytes)

        if (av1C != null && av1C.isNotEmpty()) {
            variants.add(obuBytes to true)
        }
        if (configObus != null && configObus.isNotEmpty() && !hasSeqHdr) {
            val combined = ByteArray(configObus.size + obuBytes.size)
            System.arraycopy(configObus, 0, combined, 0, configObus.size)
            System.arraycopy(obuBytes, 0, combined, configObus.size, obuBytes.size)
            variants.add(combined to false)
        }
        variants.add(obuBytes to false)
        return variants
    }

    private fun containsSequenceHeaderObu(data: ByteArray): Boolean {
        var pos = 0
        var inspected = 0
        while (pos < data.size && inspected < 6) {
            val header = data[pos].toInt() and 0xFF
            if ((header and 0x80) != 0) break
            val obuType = (header ushr 3) and 0x0F
            if (obuType == 1) return true
            val hasExt = (header and 0x04) != 0
            val hasSize = (header and 0x02) != 0
            pos += if (hasExt) 2 else 1
            if (!hasSize) break
            var lebVal = 0L
            var shift = 0
            var bytesRead = 0
            while (pos < data.size && bytesRead < 8) {
                val b = data[pos++].toInt() and 0xFF
                lebVal = lebVal or ((b and 0x7F).toLong() shl shift)
                bytesRead++
                if ((b and 0x80) == 0) break
                shift += 7
            }
            if (lebVal < 0L || pos + lebVal > data.size) break
            pos += lebVal.toInt()
            inspected++
        }
        return false
    }

    private fun tryDecodeWithCodec(
        codecName: String?,
        obuBytes: ByteArray,
        expectedW: Int,
        expectedH: Int,
        csd0: ByteArray?,
        colorInfo: AvifColorInfo?,
        maxStripHeight: Int?,
        onStrip: ((topPx: Int, stripBitmap: Bitmap) -> Unit)?
    ): Bitmap? {
        stripEmittedFlag.set(false)
        var codec: MediaCodec? = null
        return try {
            codec = if (codecName != null) {
                MediaCodec.createByCodecName(codecName)
            } else {
                MediaCodec.createDecoderByType(MIME_AV1)
            }
            val format = MediaFormat.createVideoFormat(MIME_AV1, expectedW, expectedH)
            format.setInteger(
                MediaFormat.KEY_COLOR_FORMAT,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible
            )
            format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, max(obuBytes.size + 8192, 1024 * 1024))
            if (csd0 != null && csd0.isNotEmpty()) {
                format.setByteBuffer("csd-0", ByteBuffer.wrap(csd0))
            }
            codec.configure(format, null, null, 0)
            codec.start()

            var inputSent = false
            var outputFormat: MediaFormat = codec.outputFormat
            val info = MediaCodec.BufferInfo()
            val deadlineNs = System.nanoTime() + 6_000_000_000L

            while (System.nanoTime() < deadlineNs) {
                if (!inputSent) {
                    val inIdx = codec.dequeueInputBuffer(20_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null && inBuf.capacity() >= obuBytes.size) {
                            inBuf.clear()
                            inBuf.put(obuBytes)
                            codec.queueInputBuffer(
                                inIdx,
                                0,
                                obuBytes.size,
                                0L,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            inputSent = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputSent = true
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(info, 25_000L)
                if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    outputFormat = codec.outputFormat
                    continue
                } else if (outIdx >= 0) {
                    val hasData = info.size > 0 || (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                    if (hasData) {
                        val image = try {
                            codec.getOutputImage(outIdx)
                        } catch (_: Throwable) {
                            null
                        }
                        if (image != null) {
                            try {
                                if (onStrip != null && maxStripHeight != null && maxStripHeight > 0) {
                                    yuvImageToStrips(image, expectedW, expectedH, colorInfo, maxStripHeight) { yTop, stripBmp ->
                                        stripEmittedFlag.set(true)
                                        onStrip(yTop, stripBmp)
                                    }
                                    codec.releaseOutputBuffer(outIdx, false)
                                    return null
                                } else {
                                    val bmp = yuvImageToBitmap(image, expectedW, expectedH, colorInfo)
                                    codec.releaseOutputBuffer(outIdx, false)
                                    return bmp
                                }
                            } finally {
                                image.close()
                            }
                        } else if (info.size > 0) {
                            val outBuf = codec.getOutputBuffer(outIdx)
                            if (outBuf != null) {
                                val bmp = yuvByteBufferToBitmap(outBuf, info, outputFormat, expectedW, expectedH, colorInfo)
                                codec.releaseOutputBuffer(outIdx, false)
                                if (bmp != null) {
                                    if (onStrip != null && maxStripHeight != null && maxStripHeight > 0) {
                                        sliceBitmapToStrips(bmp, maxStripHeight) { yTop, stripBmp ->
                                            stripEmittedFlag.set(true)
                                            onStrip(yTop, stripBmp)
                                        }
                                        return null
                                    }
                                    return bmp
                                }
                            }
                        }
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                }
            }
            null
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (oom: OutOfMemoryError) {
            throw oom
        } catch (_: Throwable) {
            null
        } finally {
            try {
                codec?.stop()
            } catch (_: Throwable) {
            }
            try {
                codec?.release()
            } catch (_: Throwable) {
            }
        }
    }

    private fun tryDecodeLumaWithCodec(
        codecName: String?,
        obuBytes: ByteArray,
        expectedW: Int,
        expectedH: Int,
        csd0: ByteArray?
    ): ByteArray? {
        var codec: MediaCodec? = null
        return try {
            codec = if (codecName != null) {
                MediaCodec.createByCodecName(codecName)
            } else {
                MediaCodec.createDecoderByType(MIME_AV1)
            }
            val format = MediaFormat.createVideoFormat(MIME_AV1, expectedW, expectedH)
            format.setInteger(
                MediaFormat.KEY_COLOR_FORMAT,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible
            )
            format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, max(obuBytes.size + 8192, 1024 * 1024))
            if (csd0 != null && csd0.isNotEmpty()) {
                format.setByteBuffer("csd-0", ByteBuffer.wrap(csd0))
            }
            codec.configure(format, null, null, 0)
            codec.start()

            var inputSent = false
            val info = MediaCodec.BufferInfo()
            val deadlineNs = System.nanoTime() + 4_000_000_000L

            while (System.nanoTime() < deadlineNs) {
                if (!inputSent) {
                    val inIdx = codec.dequeueInputBuffer(20_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null && inBuf.capacity() >= obuBytes.size) {
                            inBuf.clear()
                            inBuf.put(obuBytes)
                            codec.queueInputBuffer(
                                inIdx,
                                0,
                                obuBytes.size,
                                0L,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            inputSent = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputSent = true
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(info, 25_000L)
                if (outIdx >= 0) {
                    val image = try {
                        codec.getOutputImage(outIdx)
                    } catch (_: Throwable) {
                        null
                    }
                    if (image != null) {
                        try {
                            val yPlane = image.planes[0]
                            val yBuf = yPlane.buffer
                            val crop = image.cropRect
                            val w = if (crop.width() > 0) min(crop.width(), expectedW) else expectedW
                            val h = if (crop.height() > 0) min(crop.height(), expectedH) else expectedH
                            val out = ByteArray(expectedW * expectedH)
                            val rowStride = yPlane.rowStride
                            val pixStride = yPlane.pixelStride
                            val is10Bit = image.format == FORMAT_YCBCR_P010 || pixStride == 2
                            for (y in 0 until h) {
                                val rowBase = (y + crop.top) * rowStride
                                val dstBase = y * expectedW
                                for (x in 0 until w) {
                                    val idx = rowBase + (x + crop.left) * pixStride
                                    out[dstBase + x] = if (is10Bit && idx + 1 < yBuf.limit()) {
                                        val lo = yBuf.get(idx).toInt() and 0xFF
                                        val hi = yBuf.get(idx + 1).toInt() and 0xFF
                                        ((((lo or (hi shl 8)) ushr 6) and 0x3FF) ushr 2).toByte()
                                    } else {
                                        yBuf.get(idx)
                                    }
                                }
                            }
                            codec.releaseOutputBuffer(outIdx, false)
                            return out
                        } finally {
                            image.close()
                        }
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                }
            }
            null
        } catch (_: Throwable) {
            null
        } finally {
            try {
                codec?.stop()
            } catch (_: Throwable) {
            }
            try {
                codec?.release()
            } catch (_: Throwable) {
            }
        }
    }

    private fun yuvImageToBitmap(
        image: Image,
        expectedW: Int,
        expectedH: Int,
        colorInfo: AvifColorInfo?
    ): Bitmap {
        val crop = image.cropRect
        val w = if (crop.width() > 0) min(crop.width(), expectedW) else expectedW
        val h = if (crop.height() > 0) min(crop.height(), expectedH) else expectedH
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        fillBitmapRowsFromYuvImage(image, crop.left, crop.top, w, 0, h, bitmap, colorInfo)
        return bitmap
    }

    private fun yuvImageToStrips(
        image: Image,
        expectedW: Int,
        expectedH: Int,
        colorInfo: AvifColorInfo?,
        maxStripHeight: Int,
        onStrip: (topPx: Int, stripBitmap: Bitmap) -> Unit
    ) {
        val crop = image.cropRect
        val w = if (crop.width() > 0) min(crop.width(), expectedW) else expectedW
        val h = if (crop.height() > 0) min(crop.height(), expectedH) else expectedH
        var yStart = 0
        while (yStart < h) {
            val stripH = min(maxStripHeight, h - yStart)
            val stripBitmap = Bitmap.createBitmap(w, stripH, Bitmap.Config.ARGB_8888)
            var handedOff = false
            try {
                fillBitmapRowsFromYuvImage(image, crop.left, crop.top, w, yStart, stripH, stripBitmap, colorInfo)
                handedOff = true
                onStrip(yStart, stripBitmap)
            } finally {
                if (!handedOff && !stripBitmap.isRecycled) {
                    stripBitmap.recycle()
                }
            }
            yStart += stripH
        }
    }

    private fun fillBitmapRowsFromYuvImage(
        image: Image,
        cropLeft: Int,
        cropTop: Int,
        w: Int,
        yOffset: Int,
        rowCount: Int,
        target: Bitmap,
        colorInfo: AvifColorInfo?
    ) {
        val yPlane = image.planes[0]
        val uPlane = image.planes[1]
        val vPlane = image.planes[2]

        val yBuf = yPlane.buffer
        val uBuf = uPlane.buffer
        val vBuf = vPlane.buffer

        val is10Bit = image.format == FORMAT_YCBCR_P010 || yPlane.pixelStride == 2
        val matrixCoeff = colorInfo?.matrixCoefficients ?: 6
        val fullRange = colorInfo?.fullRange ?: true

        val rowPixels = IntArray(w)
        val yLimit = yBuf.limit()
        val uLimit = uBuf.limit()
        val vLimit = vBuf.limit()

        for (localY in 0 until rowCount) {
            val row = yOffset + localY
            val srcY = row + cropTop
            val yRowOff = srcY * yPlane.rowStride
            val uvRow = srcY / 2
            val uRowOff = uvRow * uPlane.rowStride
            val vRowOff = uvRow * vPlane.rowStride

            for (col in 0 until w) {
                val xPos = col + cropLeft
                val yIdx = yRowOff + xPos * yPlane.pixelStride
                val uvCol = xPos / 2
                val uIdx = uRowOff + uvCol * uPlane.pixelStride
                val vIdx = vRowOff + uvCol * vPlane.pixelStride

                val yRaw: Float
                val uRaw: Float
                val vRaw: Float
                if (is10Bit) {
                    val y10 = if (yIdx + 1 < yLimit) {
                        (((yBuf.get(yIdx).toInt() and 0xFF) or ((yBuf.get(yIdx + 1).toInt() and 0xFF) shl 8)) ushr 6) and 0x3FF
                    } else 0
                    val u10 = if (uIdx + 1 < uLimit) {
                        (((uBuf.get(uIdx).toInt() and 0xFF) or ((uBuf.get(uIdx + 1).toInt() and 0xFF) shl 8)) ushr 6) and 0x3FF
                    } else 512
                    val v10 = if (vIdx + 1 < vLimit) {
                        (((vBuf.get(vIdx).toInt() and 0xFF) or ((vBuf.get(vIdx + 1).toInt() and 0xFF) shl 8)) ushr 6) and 0x3FF
                    } else 512
                    yRaw = y10 / 4f
                    uRaw = (u10 - 512) / 4f
                    vRaw = (v10 - 512) / 4f
                } else {
                    yRaw = if (yIdx < yLimit) (yBuf.get(yIdx).toInt() and 0xFF).toFloat() else 0f
                    uRaw = if (uIdx < uLimit) ((uBuf.get(uIdx).toInt() and 0xFF) - 128).toFloat() else 0f
                    vRaw = if (vIdx < vLimit) ((vBuf.get(vIdx).toInt() and 0xFF) - 128).toFloat() else 0f
                }

                rowPixels[col] = yuvToArgb(yRaw, uRaw, vRaw, matrixCoeff, fullRange)
            }
            target.setPixels(rowPixels, 0, w, 0, localY, w, 1)
        }
    }

    private fun yuvByteBufferToBitmap(
        buf: ByteBuffer,
        info: MediaCodec.BufferInfo,
        format: MediaFormat,
        expectedW: Int,
        expectedH: Int,
        colorInfo: AvifColorInfo?
    ): Bitmap? {
        return try {
            val colorFmt = if (format.containsKey(MediaFormat.KEY_COLOR_FORMAT)) {
                format.getInteger(MediaFormat.KEY_COLOR_FORMAT)
            } else COLOR_FORMAT_YUV420_PLANAR
            val stride = if (format.containsKey(MediaFormat.KEY_STRIDE)) {
                format.getInteger(MediaFormat.KEY_STRIDE)
            } else expectedW
            val sliceH = if (format.containsKey(MediaFormat.KEY_SLICE_HEIGHT)) {
                max(expectedH, format.getInteger(MediaFormat.KEY_SLICE_HEIGHT))
            } else expectedH

            val dup = buf.duplicate()
            dup.position(info.offset)
            dup.limit(info.offset + info.size)

            val matrixCoeff = colorInfo?.matrixCoefficients ?: 6
            val fullRange = colorInfo?.fullRange ?: true
            val isSemiPlanar = colorFmt == COLOR_FORMAT_YUV420_SEMI_PLANAR ||
                colorFmt == COLOR_FORMAT_YUV420_PACKED_SEMI_PLANAR
            val is10Bit = colorFmt == COLOR_FORMAT_YUV_P010

            if (is10Bit) return null // Handled via Image path on API 31+

            val ySize = stride * sliceH
            val uvStride = if (isSemiPlanar) stride else (stride + 1) / 2
            val uvH = (sliceH + 1) / 2
            val uvTotalBytes = if (isSemiPlanar) uvStride * uvH else 2 * uvStride * uvH
            val minNeeded = ySize + uvTotalBytes
            if (dup.remaining() < minNeeded) return null

            val bitmap = Bitmap.createBitmap(expectedW, expectedH, Bitmap.Config.ARGB_8888)
            val rowPixels = IntArray(expectedW)
            val base = dup.position()
            val limit = dup.limit()

            for (row in 0 until expectedH) {
                val yOff = base + row * stride
                val uvRow = row / 2
                for (col in 0 until expectedW) {
                    val yRaw = (dup.get(min(limit - 1, yOff + col)).toInt() and 0xFF).toFloat()
                    val uRaw: Float
                    val vRaw: Float
                    if (isSemiPlanar) {
                        val uvIdx = base + ySize + uvRow * stride + (col / 2) * 2
                        uRaw = ((dup.get(min(limit - 1, uvIdx)).toInt() and 0xFF) - 128).toFloat()
                        vRaw = ((dup.get(min(limit - 1, uvIdx + 1)).toInt() and 0xFF) - 128).toFloat()
                    } else {
                        val uPlaneBase = base + ySize
                        val vPlaneBase = uPlaneBase + ((stride + 1) / 2) * uvH
                        val uvCol = col / 2
                        uRaw = ((dup.get(min(limit - 1, uPlaneBase + uvRow * ((stride + 1) / 2) + uvCol)).toInt() and 0xFF) - 128).toFloat()
                        vRaw = ((dup.get(min(limit - 1, vPlaneBase + uvRow * ((stride + 1) / 2) + uvCol)).toInt() and 0xFF) - 128).toFloat()
                    }
                    rowPixels[col] = yuvToArgb(yRaw, uRaw, vRaw, matrixCoeff, fullRange)
                }
                bitmap.setPixels(rowPixels, 0, expectedW, 0, row, expectedW, 1)
            }
            bitmap
        } catch (_: Throwable) {
            null
        }
    }

    private fun yuvToArgb(
        yRaw: Float,
        cbRaw: Float,
        crRaw: Float,
        matrixCoeff: Int,
        fullRange: Boolean
    ): Int {
        if (matrixCoeff == 0) {
            // Identity / GBR matrix
            val g = yRaw.toInt().coerceIn(0, 255)
            val b = (cbRaw + 128f).toInt().coerceIn(0, 255)
            val r = (crRaw + 128f).toInt().coerceIn(0, 255)
            return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }

        val y = if (fullRange) yRaw else ((yRaw - 16f) * (255f / 219f))
        val cb = if (fullRange) cbRaw else (cbRaw * (255f / 224f))
        val cr = if (fullRange) crRaw else (crRaw * (255f / 224f))

        val rF: Float
        val gF: Float
        val bF: Float
        when (matrixCoeff) {
            1 -> { // BT.709
                rF = y + 1.5748f * cr
                gF = y - 0.187324f * cb - 0.468124f * cr
                bF = y + 1.8556f * cb
            }
            9, 10 -> { // BT.2020
                rF = y + 1.4746f * cr
                gF = y - 0.164553f * cb - 0.571353f * cr
                bF = y + 1.8814f * cb
            }
            else -> { // BT.601 (coefficients 5/6 and default)
                rF = y + 1.402f * cr
                gF = y - 0.344136f * cb - 0.714136f * cr
                bF = y + 1.772f * cb
            }
        }
        val r = rF.toInt().coerceIn(0, 255)
        val g = gF.toInt().coerceIn(0, 255)
        val b = bF.toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun sliceBitmapToStrips(
        bitmap: Bitmap,
        maxStripHeight: Int,
        onStrip: (topPx: Int, stripBitmap: Bitmap) -> Unit
    ) {
        val w = bitmap.width
        val h = bitmap.height
        try {
            if (h <= maxStripHeight) {
                onStrip(0, bitmap)
                return
            }
            var y = 0
            while (y < h) {
                val stripH = min(maxStripHeight, h - y)
                val strip = Bitmap.createBitmap(bitmap, 0, y, w, stripH)
                onStrip(y, strip)
                y += stripH
            }
        } finally {
            if (h > maxStripHeight && !bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
    }
}
