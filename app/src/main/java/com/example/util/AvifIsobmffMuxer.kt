package com.example.util

import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * Pure-Kotlin ISOBMFF `.avif` container muxer backed by Android's on-device `MediaCodec` (`video/av01`)
 * encoder (plus injectable [Av1FrameEncoder] for deterministic JVM testing).
 *
 * Supports:
 * - Single-item `av01` `.avif` files with `ispe`, `av1C`, `colr(nclx)`, `pixi`, and `clap` (for odd dimensions)
 * - Derived ISOBMFF `grid` (`dimg`) `.avif` tiling for ultra-tall manga/manhwa images exceeding codec height limits
 * - Optional auxiliary alpha plane (`auxl` + `urn:mpeg:mpegB:cicp:systems:auxiliary:alpha`) when transparency is kept
 */
object AvifIsobmffMuxer {

    private const val MIME_AV1 = "video/av01"
    private const val ALPHA_AUX_URN = "urn:mpeg:mpegB:cicp:systems:auxiliary:alpha"
    private const val DEFAULT_MAX_TILE_HEIGHT = 2048
    private const val COLOR_FORMAT_YUV420_FLEXIBLE = MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible
    @Suppress("DEPRECATION")
    private const val COLOR_FORMAT_YUV420_PLANAR = MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar
    @Suppress("DEPRECATION")
    private const val COLOR_FORMAT_YUV420_SEMI_PLANAR = MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar

    data class Av1EncodedFrame(
        val obuBytes: ByteArray,
        val av1ConfigRecord: ByteArray,
        val codedWidth: Int,
        val codedHeight: Int
    )

    data class Av1EncoderCapabilitiesInfo(
        val codecName: String,
        val isSoftwareOnly: Boolean,
        val maxWidth: Int,
        val maxHeight: Int
    )

    interface Av1FrameEncoder {
        val maxFrameWidth: Int
        val maxFrameHeight: Int
        fun encodeYuv420Frame(
            yPlane: ByteArray,
            uPlane: ByteArray,
            vPlane: ByteArray,
            width: Int,
            height: Int,
            qualityPercent: Int,
            losslessPreferred: Boolean
        ): Av1EncodedFrame
    }

    fun probeAvailableEncoders(): List<Av1EncoderCapabilitiesInfo> {
        return try {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
                .filter { it.isEncoder && it.supportedTypes.any { t -> t.equals(MIME_AV1, ignoreCase = true) } }
                .map { info ->
                    val caps = runCatching { info.getCapabilitiesForType(MIME_AV1) }.getOrNull()
                    val vCaps = caps?.videoCapabilities
                    val maxW = vCaps?.supportedWidths?.upper ?: 4096
                    val maxH = vCaps?.supportedHeights?.upper ?: 2160
                    val isSw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        info.isSoftwareOnly
                    } else {
                        info.name.lowercase().startsWith("c2.android.") || info.name.lowercase().startsWith("omx.google.")
                    }
                    Av1EncoderCapabilitiesInfo(
                        codecName = info.name,
                        isSoftwareOnly = isSw,
                        maxWidth = maxW,
                        maxHeight = maxH
                    )
                }
                .sortedWith(
                    compareBy<Av1EncoderCapabilitiesInfo> {
                        // Prefer official AOM software encoder first for color accuracy & broad resolution flexibility
                        when {
                            it.isSoftwareOnly && it.codecName.contains("aom", ignoreCase = true) -> 0
                            it.isSoftwareOnly -> 1
                            else -> 2
                        }
                    }.thenByDescending { it.maxHeight }
                )
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun hasAv1Encoder(): Boolean = probeAvailableEncoders().isNotEmpty()

    fun encodeBitmapToAvif(
        bitmap: Bitmap,
        destFile: File,
        qualityPercent: Int,
        losslessPreferred: Boolean,
        preserveAlpha: Boolean,
        encoderOverride: Av1FrameEncoder? = null,
        isCancelled: () -> Boolean = { false }
    ) {
        val width = bitmap.width
        val height = bitmap.height
        if (width <= 0 || height <= 0) {
            throw IOException("Cannot encode empty image (${width}x${height}) to AVIF.")
        }

        val encoder = encoderOverride ?: MediaCodecAv1Encoder.createAvailableOrThrow()
        val hasRealAlpha = preserveAlpha && ImageConverterEngine.hasActualTransparency(bitmap)

        val tileMaxH = min(DEFAULT_MAX_TILE_HEIGHT, max(256, (encoder.maxFrameHeight / 2) * 2))
        val tileMaxW = max(256, (encoder.maxFrameWidth / 2) * 2)

        if (width > tileMaxW && encoderOverride == null) {
            throw IOException(
                "Image width (${width}px) exceeds this device's AV1 encoder maximum width (${tileMaxW}px)."
            )
        }

        val avifBytes = if (height <= tileMaxH) {
            encodeSingleFrameAvif(
                bitmap = bitmap,
                width = width,
                height = height,
                includeAlpha = hasRealAlpha,
                qualityPercent = qualityPercent,
                losslessPreferred = losslessPreferred,
                encoder = encoder,
                isCancelled = isCancelled
            )
        } else {
            encodeGridTallAvif(
                bitmap = bitmap,
                width = width,
                height = height,
                tileMaxHeight = tileMaxH,
                includeAlpha = hasRealAlpha,
                qualityPercent = qualityPercent,
                losslessPreferred = losslessPreferred,
                encoder = encoder,
                isCancelled = isCancelled
            )
        }

        val parent = destFile.parentFile
        parent?.mkdirs()
        val part = File(parent ?: File("."), "${destFile.name}.part_${System.currentTimeMillis()}")
        try {
            FileOutputStream(part).use { out ->
                out.write(avifBytes)
                out.flush()
            }
            if (destFile.exists()) destFile.delete()
            if (!part.renameTo(destFile)) {
                part.copyTo(destFile, overwrite = true)
                part.delete()
            }
        } catch (t: Throwable) {
            part.delete()
            throw t
        }
    }

    private fun encodeSingleFrameAvif(
        bitmap: Bitmap,
        width: Int,
        height: Int,
        includeAlpha: Boolean,
        qualityPercent: Int,
        losslessPreferred: Boolean,
        encoder: Av1FrameEncoder,
        isCancelled: () -> Boolean
    ): ByteArray {
        if (isCancelled()) throw kotlinx.coroutines.CancellationException("AVIF encoding cancelled.")

        val codedW = ((width + 1) / 2) * 2
        val codedH = ((height + 1) / 2) * 2
        val (yColor, uColor, vColor) = extractYuv420Planes(bitmap, 0, height, codedW, codedH, alphaMode = false)
        val colorFrame = encoder.encodeYuv420Frame(
            yPlane = yColor,
            uPlane = uColor,
            vPlane = vColor,
            width = codedW,
            height = codedH,
            qualityPercent = qualityPercent,
            losslessPreferred = losslessPreferred
        )

        var alphaFrame: Av1EncodedFrame? = null
        if (includeAlpha) {
            if (isCancelled()) throw kotlinx.coroutines.CancellationException("AVIF encoding cancelled.")
            val (yA, uA, vA) = extractYuv420Planes(bitmap, 0, height, codedW, codedH, alphaMode = true)
            alphaFrame = encoder.encodeYuv420Frame(
                yPlane = yA,
                uPlane = uA,
                vPlane = vA,
                width = codedW,
                height = codedH,
                qualityPercent = max(qualityPercent, 90),
                losslessPreferred = losslessPreferred
            )
        }

        return muxSingleItemAvif(
            displayWidth = width,
            displayHeight = height,
            colorFrame = colorFrame,
            alphaFrame = alphaFrame
        )
    }

    private fun encodeGridTallAvif(
        bitmap: Bitmap,
        width: Int,
        height: Int,
        tileMaxHeight: Int,
        includeAlpha: Boolean,
        qualityPercent: Int,
        losslessPreferred: Boolean,
        encoder: Av1FrameEncoder,
        isCancelled: () -> Boolean
    ): ByteArray {
        val alignedTileH = ((min(tileMaxHeight, height) + 1) / 2) * 2
        val rows = ceil(height.toDouble() / alignedTileH.toDouble()).toInt().coerceAtLeast(1)
        val tileW = ((width + 1) / 2) * 2

        val colorTiles = ArrayList<Av1EncodedFrame>(rows)
        val alphaTiles = if (includeAlpha) ArrayList<Av1EncodedFrame>(rows) else null

        for (r in 0 until rows) {
            if (isCancelled()) throw kotlinx.coroutines.CancellationException("AVIF encoding cancelled.")
            val yStart = r * alignedTileH
            val sliceH = min(alignedTileH, height - yStart)
            val (yColor, uColor, vColor) = extractYuv420Planes(bitmap, yStart, sliceH, tileW, alignedTileH, alphaMode = false)
            colorTiles.add(
                encoder.encodeYuv420Frame(
                    yPlane = yColor,
                    uPlane = uColor,
                    vPlane = vColor,
                    width = tileW,
                    height = alignedTileH,
                    qualityPercent = qualityPercent,
                    losslessPreferred = losslessPreferred
                )
            )
            if (alphaTiles != null) {
                val (yA, uA, vA) = extractYuv420Planes(bitmap, yStart, sliceH, tileW, alignedTileH, alphaMode = true)
                alphaTiles.add(
                    encoder.encodeYuv420Frame(
                        yPlane = yA,
                        uPlane = uA,
                        vPlane = vA,
                        width = tileW,
                        height = alignedTileH,
                        qualityPercent = max(qualityPercent, 90),
                        losslessPreferred = losslessPreferred
                    )
                )
            }
        }

        return muxGridAvif(
            outputWidth = width,
            outputHeight = height,
            tileWidth = tileW,
            tileHeight = alignedTileH,
            rows = rows,
            cols = 1,
            colorTiles = colorTiles,
            alphaTiles = alphaTiles
        )
    }

    /**
     * Muxes a single primary `av01` item (plus optional `auxl` alpha `av01` item) into a valid ISOBMFF `.avif` stream.
     */
    fun muxSingleItemAvif(
        displayWidth: Int,
        displayHeight: Int,
        colorFrame: Av1EncodedFrame,
        alphaFrame: Av1EncodedFrame? = null
    ): ByteArray {
        val hasAlpha = alphaFrame != null
        val itemCount = if (hasAlpha) 2 else 1

        val ftyp = buildFtypBox()
        val hdlr = buildPictHdlrBox()
        val pitm = fullBox("pitm", 0, 0, ByteBuffer.allocate(2).putShort(1).array())

        val iinfPayload = ByteArrayOutputStream().apply {
            writeShortBE(itemCount)
            write(fullBox("infe", 2, 0, ByteBuffer.allocate(8).apply {
                putShort(1)
                putShort(0)
                put("av01".toByteArray(Charsets.US_ASCII))
            }.array()))
            if (hasAlpha) {
                write(fullBox("infe", 2, 0, ByteBuffer.allocate(8).apply {
                    putShort(2)
                    putShort(0)
                    put("av01".toByteArray(Charsets.US_ASCII))
                }.array()))
            }
        }.toByteArray()
        val iinf = fullBox("iinf", 0, 0, iinfPayload)

        val iref = if (hasAlpha) {
            val auxlPayload = ByteBuffer.allocate(6).apply {
                putShort(2) // from alpha item
                putShort(1) // ref count
                putShort(1) // to primary item
            }.array()
            fullBox("iref", 0, 0, box("auxl", auxlPayload))
        } else null

        val ipcoChildren = mutableListOf<ByteArray>()
        val primaryPropIndices = mutableListOf<Int>()
        val alphaPropIndices = mutableListOf<Int>()

        // 1: ispe (color coded)
        ipcoChildren.add(buildIspeBox(colorFrame.codedWidth, colorFrame.codedHeight))
        primaryPropIndices.add(ipcoChildren.size)

        // 2: av1C (color)
        ipcoChildren.add(box("av1C", colorFrame.av1ConfigRecord))
        primaryPropIndices.add(ipcoChildren.size)

        // 3: colr nclx (BT.601 full-range sRGB)
        ipcoChildren.add(buildNclxColrBox())
        primaryPropIndices.add(ipcoChildren.size)

        // 4: pixi (RGB 8-8-8)
        ipcoChildren.add(buildPixiBox(3))
        primaryPropIndices.add(ipcoChildren.size)

        // Optional clap if coded dimensions were padded to even
        if (colorFrame.codedWidth > displayWidth || colorFrame.codedHeight > displayHeight) {
            ipcoChildren.add(buildClapBox(displayWidth, displayHeight, colorFrame.codedWidth, colorFrame.codedHeight))
            primaryPropIndices.add(ipcoChildren.size)
        }

        if (alphaFrame != null) {
            ipcoChildren.add(buildIspeBox(alphaFrame.codedWidth, alphaFrame.codedHeight))
            alphaPropIndices.add(ipcoChildren.size)

            ipcoChildren.add(box("av1C", alphaFrame.av1ConfigRecord))
            alphaPropIndices.add(ipcoChildren.size)

            ipcoChildren.add(fullBox("auxC", 0, 0, (ALPHA_AUX_URN + "\u0000").toByteArray(Charsets.US_ASCII)))
            alphaPropIndices.add(ipcoChildren.size)

            ipcoChildren.add(buildPixiBox(1))
            alphaPropIndices.add(ipcoChildren.size)
        }

        val ipco = box("ipco", concat(ipcoChildren))
        val ipmaEntries = mutableListOf<Pair<Int, List<Int>>>()
        ipmaEntries.add(1 to primaryPropIndices)
        if (hasAlpha) ipmaEntries.add(2 to alphaPropIndices)
        val ipma = buildIpmaBox(ipmaEntries)
        val iprp = box("iprp", ipco + ipma)

        val itemPayloads = if (alphaFrame != null) {
            listOf(1 to colorFrame.obuBytes, 2 to alphaFrame.obuBytes)
        } else {
            listOf(1 to colorFrame.obuBytes)
        }

        return assembleAvifWithPatchedIloc(
            ftyp = ftyp,
            metaStaticPartsBeforeIloc = listOfNotNull(hdlr, pitm, iinf, iref, iprp),
            itemPayloads = itemPayloads
        )
    }

    /**
     * Muxes an ISOBMFF `grid` (`dimg`) AVIF archive where ultra-tall images are divided cleanly into
     * contiguous horizontal tiles (optionally paired with a matching alpha `grid`).
     */
    fun muxGridAvif(
        outputWidth: Int,
        outputHeight: Int,
        tileWidth: Int,
        tileHeight: Int,
        rows: Int,
        cols: Int,
        colorTiles: List<Av1EncodedFrame>,
        alphaTiles: List<Av1EncodedFrame>? = null
    ): ByteArray {
        val expectedTiles = rows * cols
        require(colorTiles.size == expectedTiles) { "Expected $expectedTiles color tiles, got ${colorTiles.size}" }
        val hasAlpha = alphaTiles != null && alphaTiles.size == expectedTiles

        val colorGridId = 1
        val alphaGridId = if (hasAlpha) 2 else -1
        val firstColorTileId = if (hasAlpha) 3 else 2
        val firstAlphaTileId = firstColorTileId + expectedTiles
        val totalItems = 1 + expectedTiles + (if (hasAlpha) 1 + expectedTiles else 0)

        val ftyp = buildFtypBox()
        val hdlr = buildPictHdlrBox()
        val pitm = fullBox("pitm", 0, 0, ByteBuffer.allocate(2).putShort(colorGridId.toShort()).array())

        val iinfPayload = ByteArrayOutputStream().apply {
            writeShortBE(totalItems)
            write(infeBox(colorGridId, "grid"))
            if (hasAlpha) write(infeBox(alphaGridId, "grid"))
            for (i in 0 until expectedTiles) write(infeBox(firstColorTileId + i, "av01"))
            if (hasAlpha) {
                for (i in 0 until expectedTiles) write(infeBox(firstAlphaTileId + i, "av01"))
            }
        }.toByteArray()
        val iinf = fullBox("iinf", 0, 0, iinfPayload)

        val irefChildren = ByteArrayOutputStream().apply {
            // Color grid -> color tiles (dimg)
            val dimgColor = ByteBuffer.allocate(4 + expectedTiles * 2).apply {
                putShort(colorGridId.toShort())
                putShort(expectedTiles.toShort())
                for (i in 0 until expectedTiles) putShort((firstColorTileId + i).toShort())
            }.array()
            write(box("dimg", dimgColor))

            if (hasAlpha) {
                // Alpha grid -> alpha tiles (dimg)
                val dimgAlpha = ByteBuffer.allocate(4 + expectedTiles * 2).apply {
                    putShort(alphaGridId.toShort())
                    putShort(expectedTiles.toShort())
                    for (i in 0 until expectedTiles) putShort((firstAlphaTileId + i).toShort())
                }.array()
                write(box("dimg", dimgAlpha))

                // Alpha grid -> color grid (auxl)
                val auxl = ByteBuffer.allocate(6).apply {
                    putShort(alphaGridId.toShort())
                    putShort(1)
                    putShort(colorGridId.toShort())
                }.array()
                write(box("auxl", auxl))
            }
        }.toByteArray()
        val iref = fullBox("iref", 0, 0, irefChildren)

        val ipcoChildren = mutableListOf<ByteArray>()
        val ipmaEntries = mutableListOf<Pair<Int, List<Int>>>()

        // 1: output ispe
        ipcoChildren.add(buildIspeBox(outputWidth, outputHeight))
        val outIspeIdx = ipcoChildren.size
        // 2: nclx
        ipcoChildren.add(buildNclxColrBox())
        val colrIdx = ipcoChildren.size
        // 3: pixi rgb
        ipcoChildren.add(buildPixiBox(3))
        val pixiRgbIdx = ipcoChildren.size

        ipmaEntries.add(colorGridId to listOf(outIspeIdx, colrIdx, pixiRgbIdx))

        // 4: tile ispe
        ipcoChildren.add(buildIspeBox(tileWidth, tileHeight))
        val tileIspeIdx = ipcoChildren.size
        // 5: tile av1C (shared config if identical, or per-tile if differing)
        val av1CIndexCache = HashMap<String, Int>()
        for (i in 0 until expectedTiles) {
            val av1C = colorTiles[i].av1ConfigRecord
            val key = "c_" + av1C.joinToString(",") { (it.toInt() and 0xFF).toString() }
            val av1CIdx = av1CIndexCache.getOrPut(key) {
                ipcoChildren.add(box("av1C", av1C))
                ipcoChildren.size
            }
            ipmaEntries.add((firstColorTileId + i) to listOf(tileIspeIdx, av1CIdx, colrIdx, pixiRgbIdx))
        }

        if (hasAlpha) {
            ipcoChildren.add(fullBox("auxC", 0, 0, (ALPHA_AUX_URN + "\u0000").toByteArray(Charsets.US_ASCII)))
            val auxCIdx = ipcoChildren.size
            ipcoChildren.add(buildPixiBox(1))
            val pixiAlphaIdx = ipcoChildren.size
            ipmaEntries.add(alphaGridId to listOf(outIspeIdx, auxCIdx, pixiAlphaIdx))

            for (i in 0 until expectedTiles) {
                val av1C = alphaTiles[i].av1ConfigRecord
                val key = "a_" + av1C.joinToString(",") { (it.toInt() and 0xFF).toString() }
                val av1CIdx = av1CIndexCache.getOrPut(key) {
                    ipcoChildren.add(box("av1C", av1C))
                    ipcoChildren.size
                }
                ipmaEntries.add((firstAlphaTileId + i) to listOf(tileIspeIdx, av1CIdx, pixiAlphaIdx))
            }
        }

        val ipco = box("ipco", concat(ipcoChildren))
        val ipma = buildIpmaBox(ipmaEntries)
        val iprp = box("iprp", ipco + ipma)

        val gridBytes = buildImageGridBoxBytes(rows, cols, outputWidth, outputHeight)
        val itemPayloads = ArrayList<Pair<Int, ByteArray>>(totalItems).apply {
            add(colorGridId to gridBytes)
            if (hasAlpha) add(alphaGridId to gridBytes)
            for (i in 0 until expectedTiles) add((firstColorTileId + i) to colorTiles[i].obuBytes)
            if (hasAlpha) {
                for (i in 0 until expectedTiles) add((firstAlphaTileId + i) to alphaTiles[i].obuBytes)
            }
        }

        return assembleAvifWithPatchedIloc(
            ftyp = ftyp,
            metaStaticPartsBeforeIloc = listOf(hdlr, pitm, iinf, iref, iprp),
            itemPayloads = itemPayloads
        )
    }

    private fun assembleAvifWithPatchedIloc(
        ftyp: ByteArray,
        metaStaticPartsBeforeIloc: List<ByteArray>,
        itemPayloads: List<Pair<Int, ByteArray>>
    ): ByteArray {
        val ilocSize = 12 + 2 + 2 + itemPayloads.size * (2 + 2 + 2 + 4 + 4)
        val staticMetaContentSize = metaStaticPartsBeforeIloc.sumOf { it.size }
        val metaTotalSize = 12 + staticMetaContentSize + ilocSize
        val mdatStartOffset = ftyp.size + metaTotalSize
        val mdatPayloadStartOffset = mdatStartOffset + 8

        val ilocPayload = ByteArrayOutputStream(ilocSize - 12).apply {
            // version=0, flags=0 -> offset_size=4, length_size=4, base_offset_size=0, reserved=0
            write(0x44)
            write(0x00)
            writeShortBE(itemPayloads.size)

            var curOffset = mdatPayloadStartOffset
            for ((itemId, bytes) in itemPayloads) {
                writeShortBE(itemId)
                writeShortBE(0) // data_reference_index = 0 (this file)
                writeShortBE(1) // extent_count = 1
                writeIntBE(curOffset)
                writeIntBE(bytes.size)
                curOffset += bytes.size
            }
        }.toByteArray()
        val iloc = fullBox("iloc", 0, 0, ilocPayload)

        val metaPayload = concat(metaStaticPartsBeforeIloc + iloc)
        val meta = fullBox("meta", 0, 0, metaPayload)

        val mdatPayloadTotal = itemPayloads.sumOf { it.second.size }
        val out = ByteArrayOutputStream(ftyp.size + meta.size + 8 + mdatPayloadTotal)
        out.write(ftyp)
        out.write(meta)
        out.write(ByteBuffer.allocate(8).apply {
            putInt(8 + mdatPayloadTotal)
            put("mdat".toByteArray(Charsets.US_ASCII))
        }.array())
        for ((_, bytes) in itemPayloads) {
            out.write(bytes)
        }
        return out.toByteArray()
    }

    private fun buildFtypBox(): ByteArray = box(
        "ftyp",
        ByteBuffer.allocate(24).apply {
            put("avif".toByteArray(Charsets.US_ASCII))
            putInt(0)
            put("avif".toByteArray(Charsets.US_ASCII))
            put("mif1".toByteArray(Charsets.US_ASCII))
            put("miaf".toByteArray(Charsets.US_ASCII))
            put("MA1B".toByteArray(Charsets.US_ASCII))
        }.array()
    )

    private fun buildPictHdlrBox(): ByteArray {
        val payload = ByteArrayOutputStream().apply {
            writeIntBE(0) // pre_defined
            write("pict".toByteArray(Charsets.US_ASCII))
            writeIntBE(0)
            writeIntBE(0)
            writeIntBE(0)
            write("PDFZentra\u0000".toByteArray(Charsets.US_ASCII))
        }.toByteArray()
        return fullBox("hdlr", 0, 0, payload)
    }

    private fun infeBox(itemId: Int, itemType: String): ByteArray =
        fullBox("infe", 2, 0, ByteBuffer.allocate(8).apply {
            putShort(itemId.toShort())
            putShort(0)
            put(itemType.toByteArray(Charsets.US_ASCII))
        }.array())

    private fun buildIspeBox(w: Int, h: Int): ByteArray =
        fullBox("ispe", 0, 0, ByteBuffer.allocate(8).apply {
            putInt(w)
            putInt(h)
        }.array())

    private fun buildNclxColrBox(): ByteArray =
        box(
            "colr",
            ByteBuffer.allocate(11).apply {
                put("nclx".toByteArray(Charsets.US_ASCII))
                putShort(1)  // BT.709/sRGB primaries
                putShort(13) // sRGB transfer
                putShort(6)  // BT.601 matrix (matching extractYuv420Planes)
                put(0x80.toByte()) // full range = 1
            }.array()
        )

    private fun buildPixiBox(channelCount: Int): ByteArray {
        val payload = ByteArray(1 + channelCount)
        payload[0] = channelCount.toByte()
        for (i in 1..channelCount) payload[i] = 8
        return fullBox("pixi", 0, 0, payload)
    }

    private fun buildClapBox(displayW: Int, displayH: Int, codedW: Int, codedH: Int): ByteArray {
        val hOffNum = -(codedW - displayW)
        val vOffNum = -(codedH - displayH)
        return box(
            "clap",
            ByteBuffer.allocate(32).apply {
                putInt(displayW)
                putInt(1)
                putInt(displayH)
                putInt(1)
                putInt(hOffNum)
                putInt(2)
                putInt(vOffNum)
                putInt(2)
            }.array()
        )
    }

    private fun buildImageGridBoxBytes(rows: Int, cols: Int, outputW: Int, outputH: Int): ByteArray {
        val use32Bit = outputW > 65535 || outputH > 65535
        return if (use32Bit) {
            ByteBuffer.allocate(12).apply {
                put(0) // version
                put(1) // flags = 1 (32-bit output width/height)
                put((rows - 1).toByte())
                put((cols - 1).toByte())
                putInt(outputW)
                putInt(outputH)
            }.array()
        } else {
            ByteBuffer.allocate(8).apply {
                put(0) // version
                put(0) // flags = 0 (16-bit output width/height)
                put((rows - 1).toByte())
                put((cols - 1).toByte())
                putShort(outputW.toShort())
                putShort(outputH.toShort())
            }.array()
        }
    }

    private fun buildIpmaBox(entries: List<Pair<Int, List<Int>>>): ByteArray {
        val payload = ByteArrayOutputStream().apply {
            writeIntBE(entries.size)
            for ((itemId, propIndices) in entries) {
                writeShortBE(itemId)
                write(propIndices.size)
                for (propIdx in propIndices) {
                    write(0x80 or (propIdx and 0x7F))
                }
            }
        }.toByteArray()
        return fullBox("ipma", 0, 0, payload)
    }

    private fun box(type: String, payload: ByteArray): ByteArray {
        val total = 8 + payload.size
        return ByteBuffer.allocate(total).apply {
            putInt(total)
            put(type.toByteArray(Charsets.US_ASCII))
            put(payload)
        }.array()
    }

    private fun fullBox(type: String, version: Int, flags: Int, payload: ByteArray): ByteArray {
        val total = 12 + payload.size
        return ByteBuffer.allocate(total).apply {
            putInt(total)
            put(type.toByteArray(Charsets.US_ASCII))
            put(version.toByte())
            put(((flags ushr 16) and 0xFF).toByte())
            put(((flags ushr 8) and 0xFF).toByte())
            put((flags and 0xFF).toByte())
            put(payload)
        }.array()
    }

    private fun concat(parts: List<ByteArray>): ByteArray {
        val total = parts.sumOf { it.size }
        val res = ByteArray(total)
        var off = 0
        for (p in parts) {
            System.arraycopy(p, 0, res, off, p.size)
            off += p.size
        }
        return res
    }

    private fun ByteArrayOutputStream.writeShortBE(value: Int) {
        write((value ushr 8) and 0xFF)
        write(value and 0xFF)
    }

    private fun ByteArrayOutputStream.writeIntBE(value: Int) {
        write((value ushr 24) and 0xFF)
        write((value ushr 16) and 0xFF)
        write((value ushr 8) and 0xFF)
        write(value and 0xFF)
    }

    /**
     * Converts a horizontal bitmap region into 8-bit full-range BT.601 YUV 4:2:0 planes.
     * Pads odd bottom/right edges cleanly by repeating edge pixels so coded width/height are always even.
     */
    internal fun extractYuv420Planes(
        bitmap: Bitmap,
        yStart: Int,
        sliceHeight: Int,
        codedWidth: Int,
        codedHeight: Int,
        alphaMode: Boolean
    ): Triple<ByteArray, ByteArray, ByteArray> {
        val srcW = bitmap.width
        val validH = min(sliceHeight, max(0, bitmap.height - yStart))
        val ySize = codedWidth * codedHeight
        val uvW = codedWidth / 2
        val uvH = codedHeight / 2
        val uvSize = uvW * uvH

        val yPlane = ByteArray(ySize)
        val uPlane = ByteArray(uvSize)
        val vPlane = ByteArray(uvSize)

        if (alphaMode) {
            uPlane.fill(128.toByte())
            vPlane.fill(128.toByte())
            val rowPixels = IntArray(srcW)
            for (y in 0 until codedHeight) {
                val srcY = yStart + min(y, max(0, validH - 1))
                bitmap.getPixels(rowPixels, 0, srcW, 0, srcY, srcW, 1)
                val rowOff = y * codedWidth
                for (x in 0 until codedWidth) {
                    val px = rowPixels[min(x, srcW - 1)]
                    yPlane[rowOff + x] = ((px ushr 24) and 0xFF).toByte()
                }
            }
            return Triple(yPlane, uPlane, vPlane)
        }

        val rowPixelsTop = IntArray(srcW)
        val rowPixelsBot = IntArray(srcW)

        for (yPair in 0 until uvH) {
            val y0 = yPair * 2
            val y1 = min(y0 + 1, codedHeight - 1)
            val srcY0 = yStart + min(y0, max(0, validH - 1))
            val srcY1 = yStart + min(y1, max(0, validH - 1))

            bitmap.getPixels(rowPixelsTop, 0, srcW, 0, srcY0, srcW, 1)
            if (srcY1 == srcY0) {
                System.arraycopy(rowPixelsTop, 0, rowPixelsBot, 0, srcW)
            } else {
                bitmap.getPixels(rowPixelsBot, 0, srcW, 0, srcY1, srcW, 1)
            }

            val yOff0 = y0 * codedWidth
            val yOff1 = y1 * codedWidth
            val uvOff = yPair * uvW

            for (xPair in 0 until uvW) {
                val x0 = xPair * 2
                val x1 = min(x0 + 1, codedWidth - 1)
                val p00 = rowPixelsTop[min(x0, srcW - 1)]
                val p01 = rowPixelsTop[min(x1, srcW - 1)]
                val p10 = rowPixelsBot[min(x0, srcW - 1)]
                val p11 = rowPixelsBot[min(x1, srcW - 1)]

                val r00 = (p00 ushr 16) and 0xFF
                val g00 = (p00 ushr 8) and 0xFF
                val b00 = p00 and 0xFF

                val r01 = (p01 ushr 16) and 0xFF
                val g01 = (p01 ushr 8) and 0xFF
                val b01 = p01 and 0xFF

                val r10 = (p10 ushr 16) and 0xFF
                val g10 = (p10 ushr 8) and 0xFF
                val b10 = p10 and 0xFF

                val r11 = (p11 ushr 16) and 0xFF
                val g11 = (p11 ushr 8) and 0xFF
                val b11 = p11 and 0xFF

                yPlane[yOff0 + x0] = ((0.299f * r00 + 0.587f * g00 + 0.114f * b00).toInt().coerceIn(0, 255)).toByte()
                yPlane[yOff0 + x1] = ((0.299f * r01 + 0.587f * g01 + 0.114f * b01).toInt().coerceIn(0, 255)).toByte()
                yPlane[yOff1 + x0] = ((0.299f * r10 + 0.587f * g10 + 0.114f * b10).toInt().coerceIn(0, 255)).toByte()
                yPlane[yOff1 + x1] = ((0.299f * r11 + 0.587f * g11 + 0.114f * b11).toInt().coerceIn(0, 255)).toByte()

                val avgR = (r00 + r01 + r10 + r11) * 0.25f
                val avgG = (g00 + g01 + g10 + g11) * 0.25f
                val avgB = (b00 + b01 + b10 + b11) * 0.25f

                val cb = (-0.168736f * avgR - 0.331264f * avgG + 0.5f * avgB + 128f).toInt().coerceIn(0, 255)
                val cr = (0.5f * avgR - 0.418688f * avgG - 0.081312f * avgB + 128f).toInt().coerceIn(0, 255)

                uPlane[uvOff + xPair] = cb.toByte()
                vPlane[uvOff + xPair] = cr.toByte()
            }
        }

        return Triple(yPlane, uPlane, vPlane)
    }

    /**
     * Device `MediaCodec("video/av01")` implementation for encoding still YUV frames into AV1 OBUs.
     */
    class MediaCodecAv1Encoder private constructor(
        private val codecName: String,
        override val maxFrameWidth: Int,
        override val maxFrameHeight: Int
    ) : Av1FrameEncoder {

        companion object {
            fun createAvailableOrThrow(): MediaCodecAv1Encoder {
                val encoders = probeAvailableEncoders()
                val chosen = encoders.firstOrNull()
                    ?: throw IOException(
                        "No on-device AV1 encoder (video/av01) is available on this Android device (API ${Build.VERSION.SDK_INT}). " +
                            "Please choose JPG, PNG, or WebP on this device."
                    )
                return MediaCodecAv1Encoder(chosen.codecName, chosen.maxWidth, chosen.maxHeight)
            }
        }

        override fun encodeYuv420Frame(
            yPlane: ByteArray,
            uPlane: ByteArray,
            vPlane: ByteArray,
            width: Int,
            height: Int,
            qualityPercent: Int,
            losslessPreferred: Boolean
        ): Av1EncodedFrame {
            var codec: MediaCodec? = null
            try {
                codec = MediaCodec.createByCodecName(codecName)
                val caps = codec.codecInfo.getCapabilitiesForType(MIME_AV1)
                val supportedColors = caps.colorFormats.toSet()

                val chosenColorFmt = when {
                    COLOR_FORMAT_YUV420_PLANAR in supportedColors -> COLOR_FORMAT_YUV420_PLANAR
                    COLOR_FORMAT_YUV420_SEMI_PLANAR in supportedColors -> COLOR_FORMAT_YUV420_SEMI_PLANAR
                    else -> COLOR_FORMAT_YUV420_FLEXIBLE
                }
                val semiPlanar = chosenColorFmt == COLOR_FORMAT_YUV420_SEMI_PLANAR

                val format = MediaFormat.createVideoFormat(MIME_AV1, width, height)
                format.setInteger(MediaFormat.KEY_COLOR_FORMAT, chosenColorFmt)
                format.setInteger(MediaFormat.KEY_FRAME_RATE, 1)
                format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 0)

                val effectiveQ = if (losslessPreferred) 100 else qualityPercent.coerceIn(1, 100)
                val pixels = width.toLong() * height.toLong()
                val bitsPerPixel = 0.25 + (effectiveQ / 100.0) * 4.25
                val targetBitrate = (pixels * bitsPerPixel).toLong().coerceIn(150_000L, 45_000_000L).toInt()
                format.setInteger(MediaFormat.KEY_BIT_RATE, targetBitrate)

                val encCaps = caps.encoderCapabilities
                if (encCaps != null) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                        encCaps.isBitrateModeSupported(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CQ)
                    ) {
                        format.setInteger(
                            MediaFormat.KEY_BITRATE_MODE,
                            MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CQ
                        )
                        val qRange = encCaps.qualityRange
                        val mappedQ = qRange.lower + ((qRange.upper - qRange.lower) * (effectiveQ / 100.0)).toInt()
                        format.setInteger(MediaFormat.KEY_QUALITY, mappedQ.coerceIn(qRange.lower, qRange.upper))
                    } else if (encCaps.isBitrateModeSupported(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)) {
                        format.setInteger(
                            MediaFormat.KEY_BITRATE_MODE,
                            MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR
                        )
                    }
                }

                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                codec.start()

                val inputPayload = if (semiPlanar) {
                    packNv12(yPlane, uPlane, vPlane)
                } else {
                    packI420(yPlane, uPlane, vPlane)
                }

                var inputSent = false
                val info = MediaCodec.BufferInfo()
                val csdChunks = ByteArrayOutputStream()
                val frameChunks = ByteArrayOutputStream()
                val deadlineNs = System.nanoTime() + 12_000_000_000L

                while (System.nanoTime() < deadlineNs) {
                    if (!inputSent) {
                        val inIdx = codec.dequeueInputBuffer(25_000L)
                        if (inIdx >= 0) {
                            val inBuf = codec.getInputBuffer(inIdx)
                                ?: throw IOException("AV1 encoder input buffer unavailable.")
                            if (inBuf.capacity() < inputPayload.size) {
                                throw IOException("AV1 encoder buffer (${inBuf.capacity()}B) smaller than frame (${inputPayload.size}B).")
                            }
                            inBuf.clear()
                            inBuf.put(inputPayload)
                            codec.queueInputBuffer(
                                inIdx,
                                0,
                                inputPayload.size,
                                0L,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            inputSent = true
                        }
                    }

                    val outIdx = codec.dequeueOutputBuffer(info, 30_000L)
                    if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        val outFmt = codec.outputFormat
                        if (outFmt.containsKey("csd-0")) {
                            outFmt.getByteBuffer("csd-0")?.let { csd ->
                                val dup = csd.duplicate()
                                val arr = ByteArray(dup.remaining())
                                dup.get(arr)
                                csdChunks.write(arr)
                            }
                        }
                        continue
                    } else if (outIdx >= 0) {
                        if (info.size > 0) {
                            val outBuf = codec.getOutputBuffer(outIdx)
                            if (outBuf != null) {
                                val dup = outBuf.duplicate()
                                dup.position(info.offset)
                                dup.limit(info.offset + info.size)
                                val chunk = ByteArray(dup.remaining())
                                dup.get(chunk)
                                if ((info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                                    csdChunks.write(chunk)
                                } else {
                                    frameChunks.write(chunk)
                                }
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            break
                        }
                    }
                }

                val frameBytes = frameChunks.toByteArray()
                if (frameBytes.isEmpty()) {
                    throw IOException("AV1 encoder ($codecName) produced empty output for ${width}x${height}.")
                }

                val csdBytes = csdChunks.toByteArray()
                val av1C = buildAv1ConfigRecord(csdBytes, frameBytes)
                return Av1EncodedFrame(
                    obuBytes = frameBytes,
                    av1ConfigRecord = av1C,
                    codedWidth = width,
                    codedHeight = height
                )
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (e: IOException) {
                throw e
            } catch (t: Throwable) {
                throw IOException("AV1 encoding failed via $codecName: ${t.localizedMessage ?: "Encoder error"}", t)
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

        private fun packI420(y: ByteArray, u: ByteArray, v: ByteArray): ByteArray {
            val out = ByteArray(y.size + u.size + v.size)
            System.arraycopy(y, 0, out, 0, y.size)
            System.arraycopy(u, 0, out, y.size, u.size)
            System.arraycopy(v, 0, out, y.size + u.size, v.size)
            return out
        }

        private fun packNv12(y: ByteArray, u: ByteArray, v: ByteArray): ByteArray {
            val out = ByteArray(y.size + u.size + v.size)
            System.arraycopy(y, 0, out, 0, y.size)
            var dst = y.size
            for (i in u.indices) {
                out[dst++] = u[i]
                out[dst++] = v[i]
            }
            return out
        }

        private fun buildAv1ConfigRecord(csd: ByteArray, frameBytes: ByteArray): ByteArray {
            // If MediaCodec already gave us a valid av1C box payload (version 1 -> 0x81)
            if (csd.size >= 4 && (csd[0].toInt() and 0xFF) == 0x81) {
                return csd
            }
            // Extract Sequence Header OBU from csd or frameBytes if present
            val seqHdrObu = extractSequenceHeaderObu(csd) ?: extractSequenceHeaderObu(frameBytes)
            val header = byteArrayOf(0x81.toByte(), 0x04.toByte(), 0x0C.toByte(), 0x00.toByte())
            return if (seqHdrObu != null) header + seqHdrObu else header
        }

        private fun extractSequenceHeaderObu(data: ByteArray): ByteArray? {
            var pos = 0
            var count = 0
            while (pos < data.size && count < 8) {
                val start = pos
                val h = data[pos].toInt() and 0xFF
                if ((h and 0x80) != 0) break
                val obuType = (h ushr 3) and 0x0F
                val hasExt = (h and 0x04) != 0
                val hasSize = (h and 0x02) != 0
                pos += if (hasExt) 2 else 1
                if (!hasSize) break
                var payloadLen = 0L
                var shift = 0
                var readBytes = 0
                while (pos < data.size && readBytes < 8) {
                    val b = data[pos++].toInt() and 0xFF
                    payloadLen = payloadLen or ((b and 0x7F).toLong() shl shift)
                    readBytes++
                    if ((b and 0x80) == 0) break
                    shift += 7
                }
                if (payloadLen < 0L || pos + payloadLen > data.size) break
                val end = pos + payloadLen.toInt()
                if (obuType == 1) {
                    return data.copyOfRange(start, end)
                }
                pos = end
                count++
            }
            return null
        }
    }
}
