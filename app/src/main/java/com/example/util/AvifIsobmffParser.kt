package com.example.util

import android.graphics.Rect
import android.media.ExifInterface
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class AvifExtent(
    val offset: Long,
    val length: Long
)

data class AvifGridInfo(
    val rows: Int,
    val cols: Int,
    val outputWidth: Int,
    val outputHeight: Int,
    val tileItemIds: List<Int>
)

data class AvifColorInfo(
    val colorPrimaries: Int = 1,
    val transferCharacteristics: Int = 13,
    val matrixCoefficients: Int = 6,
    val fullRange: Boolean = false
)

data class AvifClapInfo(
    val cleanWidthN: Long,
    val cleanWidthD: Long,
    val cleanHeightN: Long,
    val cleanHeightD: Long,
    val horizOffN: Long,
    val horizOffD: Long,
    val vertOffN: Long,
    val vertOffD: Long
) {
    fun computeCropRect(imageWidth: Int, imageHeight: Int): Rect? {
        if (cleanWidthD <= 0L || cleanHeightD <= 0L || horizOffD <= 0L || vertOffD <= 0L) return null
        val cw = (cleanWidthN.toDouble() / cleanWidthD.toDouble()).roundToInt().coerceIn(1, imageWidth)
        val ch = (cleanHeightN.toDouble() / cleanHeightD.toDouble()).roundToInt().coerceIn(1, imageHeight)
        val hOff = horizOffN.toDouble() / horizOffD.toDouble()
        val vOff = vertOffN.toDouble() / vertOffD.toDouble()
        val cx = (imageWidth - 1) / 2.0 + hOff
        val cy = (imageHeight - 1) / 2.0 + vOff
        val left = (cx - (cw - 1) / 2.0).roundToInt().coerceIn(0, max(0, imageWidth - cw))
        val top = (cy - (ch - 1) / 2.0).roundToInt().coerceIn(0, max(0, imageHeight - ch))
        if (left == 0 && top == 0 && cw == imageWidth && ch == imageHeight) return null
        return Rect(left, top, min(imageWidth, left + cw), min(imageHeight, top + ch))
    }
}

data class AvifItemInfo(
    val itemId: Int,
    val itemType: String,
    val width: Int = 0,
    val height: Int = 0,
    val av1ConfigRecord: ByteArray? = null,
    val rotationDegrees: Int = 0,
    val mirrorAxis: Int = -1,
    val clapInfo: AvifClapInfo? = null,
    val colorInfo: AvifColorInfo? = null,
    val extents: List<AvifExtent> = emptyList(),
    val alphaItemId: Int = -1
)

data class AvifContainerInfo(
    val isValidAvifContainer: Boolean,
    val majorBrand: String = "",
    val width: Int = 0,
    val height: Int = 0,
    val primaryItemId: Int = -1,
    val primaryItemOffset: Long = -1L,
    val primaryItemLength: Long = 0L,
    val alphaItemId: Int = -1,
    val alphaItemOffset: Long = -1L,
    val alphaItemLength: Long = 0L,
    val av1ConfigRecord: ByteArray? = null,
    val rotationDegrees: Int = 0,
    val mirrorAxis: Int = -1, // 0 = vertical flip (top-bottom), 1 = horizontal flip (left-right)
    val idatDataOffset: Long = -1L,
    val exifItemOffset: Long = -1L,
    val exifItemLength: Long = 0L,
    val primaryItemExtents: List<AvifExtent> = emptyList(),
    val alphaItemExtents: List<AvifExtent> = emptyList(),
    val gridInfo: AvifGridInfo? = null,
    val itemsById: Map<Int, AvifItemInfo> = emptyMap(),
    val colorInfo: AvifColorInfo? = null,
    val clapInfo: AvifClapInfo? = null
)

object AvifIsobmffParser {

    private val AVIF_BRANDS = setOf("avif", "avis", "mif1", "msf1")

    private data class RawIlocEntry(
        val itemId: Int,
        val constructionMethod: Int,
        val baseOffset: Long,
        val rawExtents: List<Pair<Long, Long>>
    )

    private data class ItemPropsAccumulator(
        var width: Int = 0,
        var height: Int = 0,
        var av1C: ByteArray? = null,
        var rotDeg: Int = 0,
        var mirrorAxis: Int = -1,
        var clap: AvifClapInfo? = null,
        var colr: AvifColorInfo? = null
    )

    fun inspectContainerHeader(stream: InputStream): Pair<Boolean, String> {
        val header = ByteArray(512)
        var total = 0
        while (total < header.size) {
            val r = stream.read(header, total, header.size - total)
            if (r <= 0) break
            total += r
        }
        if (total < 12) return false to ""
        val boxType = String(header, 4, 4, Charsets.US_ASCII)
        if (boxType != "ftyp") return false to ""
        val major = String(header, 8, 4, Charsets.US_ASCII)
        if (major.lowercase() in AVIF_BRANDS) return true to major

        val boxSize = readUint32(header, 0).toInt().coerceAtMost(total)
        var pos = 16
        while (pos + 4 <= boxSize) {
            val brand = String(header, pos, 4, Charsets.US_ASCII)
            if (brand.lowercase() in AVIF_BRANDS) return true to brand
            pos += 4
        }
        return false to major
    }

    fun parseIsobmffMeta(file: File): AvifContainerInfo {
        val fileLen = file.length()
        if (fileLen < 12L) return AvifContainerInfo(isValidAvifContainer = false)

        RandomAccessFile(file, "r").use { raf ->
            var isValidAvif = false
            var majorBrand = ""
            var metaOffset = -1L
            var metaEnd = -1L

            var pos = 0L
            while (pos + 8L <= fileLen) {
                raf.seek(pos)
                val header = ByteArray(16)
                val r = raf.read(header, 0, 8)
                if (r < 8) break

                val size32 = readUint32(header, 0)
                val boxType = String(header, 4, 4, Charsets.US_ASCII)
                var headerSize = 8L
                var boxSize = size32
                if (size32 == 1L && pos + 16L <= fileLen) {
                    raf.readFully(header, 8, 8)
                    headerSize = 16L
                    boxSize = readUint64(header, 8)
                } else if (size32 == 0L) {
                    boxSize = fileLen - pos
                }

                if (boxSize < headerSize) break
                val boxEnd = (pos + boxSize).coerceAtMost(fileLen)

                if (boxType == "ftyp") {
                    val payloadLen = (boxEnd - pos - headerSize).coerceAtMost(512L).toInt()
                    if (payloadLen >= 4) {
                        val buf = ByteArray(payloadLen)
                        raf.seek(pos + headerSize)
                        raf.readFully(buf)
                        majorBrand = String(buf, 0, 4, Charsets.US_ASCII)
                        if (majorBrand.lowercase() in AVIF_BRANDS) isValidAvif = true
                        var p = 8
                        while (p + 4 <= buf.size) {
                            val b = String(buf, p, 4, Charsets.US_ASCII)
                            if (b.lowercase() in AVIF_BRANDS) isValidAvif = true
                            p += 4
                        }
                    }
                } else if (boxType == "meta") {
                    // meta is a FullBox (4 bytes version+flags before child boxes)
                    metaOffset = pos + headerSize + 4L
                    metaEnd = boxEnd
                }
                pos = boxEnd
            }

            if (!isValidAvif || metaOffset < 0 || metaEnd <= metaOffset || (metaEnd - metaOffset) > 16L * 1024L * 1024L) {
                return AvifContainerInfo(isValidAvifContainer = isValidAvif, majorBrand = majorBrand)
            }

            val metaBytes = ByteArray((metaEnd - metaOffset).toInt())
            raf.seek(metaOffset)
            raf.readFully(metaBytes)

            return parseMetaPayload(raf, fileLen, metaBytes, metaOffset, isValidAvif, majorBrand)
        }
    }

    private fun parseMetaPayload(
        raf: RandomAccessFile,
        fileLen: Long,
        data: ByteArray,
        metaBaseFileOffset: Long,
        isValidAvif: Boolean,
        majorBrand: String
    ): AvifContainerInfo {
        var primaryItemId = -1
        val itemTypes = HashMap<Int, String>()
        val auxLinks = mutableListOf<Pair<Int, Int>>() // fromId (aux) -> toId (target)
        val dimgLinks = HashMap<Int, MutableList<Int>>() // fromId (derived) -> list of source tile IDs
        val rawIlocEntries = mutableListOf<RawIlocEntry>()
        var idatPayloadFileOffset = -1L
        var idatPayloadLength = 0L

        val propertyPayloads = mutableListOf<Pair<String, ByteArray>>() // 1-based in ipma
        val itemProperties = HashMap<Int, List<Int>>() // itemId -> list of 1-based prop indices
        val alphaMarkedItems = HashSet<Int>()
        var exifItemId = -1

        var p = 0
        while (p + 8 <= data.size) {
            val size32 = readUint32(data, p)
            val boxType = String(data, p + 4, 4, Charsets.US_ASCII)
            var hSize = 8
            var bSize = size32
            if (size32 == 1L && p + 16 <= data.size) {
                hSize = 16
                bSize = readUint64(data, p + 8)
            } else if (size32 == 0L) {
                bSize = (data.size - p).toLong()
            }
            if (bSize < hSize) break
            val end = minOf(data.size.toLong(), p + bSize).toInt()
            val payloadStart = p + hSize

            when (boxType) {
                "pitm" -> {
                    if (payloadStart + 6 <= end) {
                        val ver = data[payloadStart].toInt() and 0xFF
                        primaryItemId = if (ver == 0) {
                            readUint16(data, payloadStart + 4)
                        } else if (payloadStart + 8 <= end) {
                            readUint32(data, payloadStart + 4).toInt()
                        } else -1
                    }
                }
                "idat" -> {
                    idatPayloadFileOffset = metaBaseFileOffset + payloadStart
                    idatPayloadLength = max(0L, (end - payloadStart).toLong())
                }
                "iinf" -> {
                    parseIinf(data, payloadStart, end, itemTypes) { id, type ->
                        if (type == "Exif") exifItemId = id
                    }
                }
                "iref" -> {
                    parseIref(data, payloadStart, end, auxLinks, dimgLinks)
                }
                "iloc" -> {
                    parseIlocRaw(data, payloadStart, end, rawIlocEntries)
                }
                "iprp" -> {
                    parseIprp(data, payloadStart, end, propertyPayloads, itemProperties)
                }
            }
            p = end
        }

        // Resolve iloc extents AFTER scanning all meta sub-boxes (supports idat appearing before or after iloc,
        // and supports multi-extent items).
        val itemExtents = HashMap<Int, List<AvifExtent>>()
        for (entry in rawIlocEntries) {
            val resolved = ArrayList<AvifExtent>(entry.rawExtents.size)
            for ((extOff, extLen) in entry.rawExtents) {
                val absOff = if (entry.constructionMethod == 1) {
                    if (idatPayloadFileOffset < 0L) continue
                    idatPayloadFileOffset + entry.baseOffset + extOff
                } else {
                    entry.baseOffset + extOff
                }
                val resolvedLen = if (extLen == 0L && entry.constructionMethod == 1 && idatPayloadLength > 0L) {
                    max(0L, idatPayloadLength - (entry.baseOffset + extOff))
                } else {
                    extLen
                }
                if (absOff >= 0L && resolvedLen > 0L && absOff < fileLen) {
                    resolved.add(AvifExtent(absOff, min(resolvedLen, fileLen - absOff)))
                }
            }
            if (resolved.isNotEmpty()) {
                itemExtents[entry.itemId] = resolved
            }
        }

        // Identify items marked as alpha auxiliary via auxC URN
        for ((idx, prop) in propertyPayloads.withIndex()) {
            if (prop.first == "auxC" && prop.second.size > 4) {
                val urn = String(prop.second.drop(4).takeWhile { it != 0.toByte() }.toByteArray(), Charsets.US_ASCII)
                if (urn.contains("alpha", ignoreCase = true)) {
                    val propOneBased = idx + 1
                    itemProperties.forEach { (itemId, props) ->
                        if (propOneBased in props) alphaMarkedItems.add(itemId)
                    }
                }
            }
        }

        // Map targetItemId -> alphaAuxItemId
        val alphaForItem = HashMap<Int, Int>()
        for ((fromId, toId) in auxLinks) {
            if (alphaMarkedItems.isEmpty() || fromId in alphaMarkedItems) {
                alphaForItem.putIfAbsent(toId, fromId)
            }
        }

        fun extractProps(itemId: Int): ItemPropsAccumulator {
            val acc = ItemPropsAccumulator()
            val propList = itemProperties[itemId].orEmpty()
            for (propIdx in propList) {
                val entry = propertyPayloads.getOrNull(propIdx - 1) ?: continue
                val payload = entry.second
                when (entry.first) {
                    "ispe" -> {
                        if (payload.size >= 12) {
                            acc.width = readUint32(payload, 4).toInt()
                            acc.height = readUint32(payload, 8).toInt()
                        }
                    }
                    "av1C" -> acc.av1C = payload
                    "irot" -> {
                        if (payload.isNotEmpty()) {
                            val angleBits = payload[0].toInt() and 0x03
                            acc.rotDeg = when (angleBits) {
                                1 -> 270
                                2 -> 180
                                3 -> 90
                                else -> 0
                            }
                        }
                    }
                    "imir" -> {
                        if (payload.isNotEmpty()) {
                            acc.mirrorAxis = payload[0].toInt() and 0x01
                        }
                    }
                    "clap" -> {
                        if (payload.size >= 32) {
                            acc.clap = AvifClapInfo(
                                cleanWidthN = readUint32(payload, 0),
                                cleanWidthD = readUint32(payload, 4),
                                cleanHeightN = readUint32(payload, 8),
                                cleanHeightD = readUint32(payload, 12),
                                horizOffN = readInt32(payload, 16).toLong(),
                                horizOffD = readUint32(payload, 20),
                                vertOffN = readInt32(payload, 24).toLong(),
                                vertOffD = readUint32(payload, 28)
                            )
                        }
                    }
                    "colr" -> {
                        if (payload.size >= 11) {
                            val colourType = String(payload, 0, 4, Charsets.US_ASCII)
                            if (colourType == "nclx") {
                                acc.colr = AvifColorInfo(
                                    colorPrimaries = readUint16(payload, 4),
                                    transferCharacteristics = readUint16(payload, 6),
                                    matrixCoefficients = readUint16(payload, 8),
                                    fullRange = (payload[10].toInt() and 0x80) != 0
                                )
                            }
                        }
                    }
                }
            }
            return acc
        }

        // Build complete item catalog
        val allIds = HashSet<Int>().apply {
            addAll(itemTypes.keys)
            addAll(itemExtents.keys)
            addAll(itemProperties.keys)
        }
        val itemsById = HashMap<Int, AvifItemInfo>(allIds.size)
        for (id in allIds) {
            val pAcc = extractProps(id)
            itemsById[id] = AvifItemInfo(
                itemId = id,
                itemType = itemTypes[id] ?: "",
                width = pAcc.width,
                height = pAcc.height,
                av1ConfigRecord = pAcc.av1C,
                rotationDegrees = pAcc.rotDeg,
                mirrorAxis = pAcc.mirrorAxis,
                clapInfo = pAcc.clap,
                colorInfo = pAcc.colr,
                extents = itemExtents[id].orEmpty(),
                alphaItemId = alphaForItem[id] ?: -1
            )
        }

        val primaryItem = itemsById[primaryItemId]
        val primaryType = primaryItem?.itemType ?: ""
        var width = primaryItem?.width ?: 0
        var height = primaryItem?.height ?: 0

        // Parse ImageGrid descriptor if primary item is a derived "grid"
        var gridInfo: AvifGridInfo? = null
        if (primaryType == "grid" && primaryItem != null && primaryItem.extents.isNotEmpty()) {
            val gridBytes = readExtentsFromRaf(raf, primaryItem.extents, 64L)
            if (gridBytes != null && gridBytes.size >= 8) {
                val gridFlags = gridBytes[1].toInt() and 0xFF
                val fieldLen = if ((gridFlags and 1) != 0) 4 else 2
                val rows = (gridBytes[2].toInt() and 0xFF) + 1
                val cols = (gridBytes[3].toInt() and 0xFF) + 1
                if (gridBytes.size >= 4 + 2 * fieldLen) {
                    val outW = if (fieldLen == 4) readUint32(gridBytes, 4).toInt() else readUint16(gridBytes, 4)
                    val outH = if (fieldLen == 4) readUint32(gridBytes, 8).toInt() else readUint16(gridBytes, 6)
                    val tileIds = dimgLinks[primaryItemId].orEmpty()
                    if (outW > 0) width = outW
                    if (outH > 0) height = outH
                    if (rows > 0 && cols > 0 && tileIds.isNotEmpty()) {
                        gridInfo = AvifGridInfo(
                            rows = rows,
                            cols = cols,
                            outputWidth = width,
                            outputHeight = height,
                            tileItemIds = tileIds
                        )
                    }
                }
            }
        }

        val primaryExtents = primaryItem?.extents.orEmpty()
        val alphaId = primaryItem?.alphaItemId ?: -1
        val alphaExtents = if (alphaId != -1) itemsById[alphaId]?.extents.orEmpty() else emptyList()
        val exifExtents = if (exifItemId != -1) itemsById[exifItemId]?.extents.orEmpty() else emptyList()

        return AvifContainerInfo(
            isValidAvifContainer = isValidAvif,
            majorBrand = majorBrand,
            width = width,
            height = height,
            primaryItemId = primaryItemId,
            primaryItemOffset = primaryExtents.firstOrNull()?.offset ?: -1L,
            primaryItemLength = primaryExtents.sumOf { it.length },
            alphaItemId = alphaId,
            alphaItemOffset = alphaExtents.firstOrNull()?.offset ?: -1L,
            alphaItemLength = alphaExtents.sumOf { it.length },
            av1ConfigRecord = primaryItem?.av1ConfigRecord,
            rotationDegrees = primaryItem?.rotationDegrees ?: 0,
            mirrorAxis = primaryItem?.mirrorAxis ?: -1,
            idatDataOffset = idatPayloadFileOffset,
            exifItemOffset = exifExtents.firstOrNull()?.offset ?: -1L,
            exifItemLength = exifExtents.sumOf { it.length },
            primaryItemExtents = primaryExtents,
            alphaItemExtents = alphaExtents,
            gridInfo = gridInfo,
            itemsById = itemsById,
            colorInfo = primaryItem?.colorInfo,
            clapInfo = primaryItem?.clapInfo
        )
    }

    fun readItemBytes(file: File, extents: List<AvifExtent>, maxAllowedBytes: Long = 64L * 1024L * 1024L): ByteArray? {
        if (extents.isEmpty()) return null
        val totalLen = extents.sumOf { it.length }
        if (totalLen <= 0L || totalLen > maxAllowedBytes) return null
        val out = ByteArray(totalLen.toInt())
        RandomAccessFile(file, "r").use { raf ->
            var cursor = 0
            for (ext in extents) {
                val chunkLen = ext.length.toInt()
                if (chunkLen <= 0 || cursor + chunkLen > out.size) continue
                raf.seek(ext.offset)
                raf.readFully(out, cursor, chunkLen)
                cursor += chunkLen
            }
        }
        return out
    }

    private fun readExtentsFromRaf(raf: RandomAccessFile, extents: List<AvifExtent>, maxBytes: Long): ByteArray? {
        val totalLen = extents.sumOf { it.length }.coerceAtMost(maxBytes)
        if (totalLen <= 0L) return null
        val out = ByteArray(totalLen.toInt())
        var cursor = 0
        for (ext in extents) {
            val remaining = out.size - cursor
            if (remaining <= 0) break
            val take = min(remaining.toLong(), ext.length).toInt()
            raf.seek(ext.offset)
            raf.readFully(out, cursor, take)
            cursor += take
        }
        return out
    }

    /**
     * Builds a clean, canonical single-image ISOBMFF `.avif` container wrapping a raw AV1 item
     * (and optional alpha item) so Android `ImageDecoder` / `BitmapFactory` can decode individual
     * tiles or repackaged items without failing on `grid`, multi-extent `iloc`, or box ordering.
     */
    fun buildCanonicalSingleAvifBytes(
        width: Int,
        height: Int,
        obuBytes: ByteArray,
        av1C: ByteArray?,
        colorInfo: AvifColorInfo? = null,
        alphaObuBytes: ByteArray? = null,
        alphaAv1C: ByteArray? = null
    ): ByteArray {
        val hasAlpha = alphaObuBytes != null && alphaObuBytes.isNotEmpty()
        val effectiveAv1C = av1C?.takeIf { it.size >= 4 } ?: byteArrayOf(
            0x81.toByte(), 0x08.toByte(), 0x0C.toByte(), 0x00.toByte()
        )

        val ftypBox = makeBox("ftyp", ByteBuffer.allocate(16).apply {
            put("avif".toByteArray(Charsets.US_ASCII))
            putInt(0)
            put("mif1".toByteArray(Charsets.US_ASCII))
            put("miaf".toByteArray(Charsets.US_ASCII))
        }.array())

        val pitmBox = makeFullBox("pitm", 0, 0, ByteBuffer.allocate(2).putShort(1).array())

        val infe1 = makeFullBox("infe", 2, 0, ByteBuffer.allocate(8).apply {
            putShort(1)
            putShort(0)
            put("av01".toByteArray(Charsets.US_ASCII))
        }.array())
        val infe2 = makeFullBox("infe", 2, 0, ByteBuffer.allocate(8).apply {
            putShort(2)
            putShort(0)
            put("av01".toByteArray(Charsets.US_ASCII))
        }.array())
        val iinfPayload = ByteBuffer.allocate(2 + infe1.size + (if (hasAlpha) infe2.size else 0)).apply {
            putShort(if (hasAlpha) 2 else 1)
            put(infe1)
            if (hasAlpha) put(infe2)
        }.array()
        val iinfBox = makeFullBox("iinf", 0, 0, iinfPayload)

        val irefBox = if (hasAlpha) {
            val auxl = makeBox("auxl", ByteBuffer.allocate(6).apply {
                putShort(2)
                putShort(1)
                putShort(1)
            }.array())
            makeFullBox("iref", 0, 0, auxl)
        } else ByteArray(0)

        val ispeBox = makeFullBox("ispe", 0, 0, ByteBuffer.allocate(8).apply {
            putInt(width)
            putInt(height)
        }.array())
        val av1CBox = makeBox("av1C", effectiveAv1C)
        val pixiPrimaryBox = makeFullBox("pixi", 0, 0, byteArrayOf(3, 8, 8, 8))
        val colrBox = colorInfo?.let { c ->
            makeBox("colr", ByteBuffer.allocate(11).apply {
                put("nclx".toByteArray(Charsets.US_ASCII))
                putShort(c.colorPrimaries.toShort())
                putShort(c.transferCharacteristics.toShort())
                putShort(c.matrixCoefficients.toShort())
                put(if (c.fullRange) 0x80.toByte() else 0x00.toByte())
            }.array())
        }

        val propsList = mutableListOf<ByteArray>()
        propsList.add(ispeBox) // 1
        propsList.add(av1CBox) // 2
        propsList.add(pixiPrimaryBox) // 3
        val colrPropIdx = if (colrBox != null) {
            propsList.add(colrBox)
            propsList.size
        } else -1

        var alphaAv1CPropIdx = -1
        var alphaAuxCPropIdx = -1
        var alphaPixiPropIdx = -1
        if (hasAlpha) {
            val effAlphaC = alphaAv1C?.takeIf { it.size >= 4 } ?: byteArrayOf(
                0x81.toByte(), 0x08.toByte(), 0x1C.toByte(), 0x00.toByte()
            )
            propsList.add(makeBox("av1C", effAlphaC))
            alphaAv1CPropIdx = propsList.size
            propsList.add(makeFullBox("pixi", 0, 0, byteArrayOf(1, 8)))
            alphaPixiPropIdx = propsList.size
            propsList.add(
                makeFullBox(
                    "auxC",
                    0,
                    0,
                    "urn:mpeg:mpegB:cicp:systems:auxiliary:alpha\u0000".toByteArray(Charsets.US_ASCII)
                )
            )
            alphaAuxCPropIdx = propsList.size
        }

        val ipcoOut = ByteArrayOutputStream()
        for (pb in propsList) ipcoOut.write(pb)
        val ipcoBox = makeBox("ipco", ipcoOut.toByteArray())

        val ipmaOut = ByteArrayOutputStream()
        ipmaOut.write(ByteBuffer.allocate(4).putInt(if (hasAlpha) 2 else 1).array())
        val primaryProps = mutableListOf(1, 2, 3)
        if (colrPropIdx > 0) primaryProps.add(colrPropIdx)
        ipmaOut.write(ByteBuffer.allocate(2).putShort(1).array())
        ipmaOut.write(primaryProps.size)
        for (pIdx in primaryProps) {
            val essential = if (pIdx == 2) 0x80 else 0
            ipmaOut.write(essential or (pIdx and 0x7F))
        }
        if (hasAlpha) {
            val alphaProps = listOf(1, alphaAv1CPropIdx, alphaPixiPropIdx, alphaAuxCPropIdx)
            ipmaOut.write(ByteBuffer.allocate(2).putShort(2).array())
            ipmaOut.write(alphaProps.size)
            for (pIdx in alphaProps) {
                val essential = if (pIdx == alphaAv1CPropIdx || pIdx == alphaAuxCPropIdx) 0x80 else 0
                ipmaOut.write(essential or (pIdx and 0x7F))
            }
        }
        val ipmaBox = makeFullBox("ipma", 0, 0, ipmaOut.toByteArray())
        val iprpBox = makeBox("iprp", ipcoBox + ipmaBox)

        val ilocPayloadLen = if (hasAlpha) 32 else 18
        val ilocSizeTotal = 12 + ilocPayloadLen
        val metaPayloadSize = pitmBox.size + iinfBox.size + irefBox.size + iprpBox.size + ilocSizeTotal
        val metaTotalSize = 12 + metaPayloadSize
        val mdatDataOffset = ftypBox.size + metaTotalSize + 8

        val ilocPayload = ByteBuffer.allocate(ilocPayloadLen).apply {
            put(0x44.toByte())
            put(0x00.toByte())
            putShort(if (hasAlpha) 2 else 1)
            putShort(1)
            putShort(0)
            putShort(1)
            putInt(mdatDataOffset)
            putInt(obuBytes.size)
            if (hasAlpha) {
                val alphaBytes = alphaObuBytes!!
                putShort(2)
                putShort(0)
                putShort(1)
                putInt(mdatDataOffset + obuBytes.size)
                putInt(alphaBytes.size)
            }
        }.array()
        val ilocBox = makeFullBox("iloc", 0, 0, ilocPayload)
        val metaBox = makeFullBox("meta", 0, 0, pitmBox + iinfBox + irefBox + iprpBox + ilocBox)

        val mdatPayload = if (hasAlpha) obuBytes + alphaObuBytes!! else obuBytes
        val mdatBox = makeBox("mdat", mdatPayload)

        val result = ByteArray(ftypBox.size + metaBox.size + mdatBox.size)
        var offset = 0
        System.arraycopy(ftypBox, 0, result, offset, ftypBox.size); offset += ftypBox.size
        System.arraycopy(metaBox, 0, result, offset, metaBox.size); offset += metaBox.size
        System.arraycopy(mdatBox, 0, result, offset, mdatBox.size)
        return result
    }

    fun extractExifDpi(tempFile: File, meta: AvifContainerInfo): Float? {
        try {
            val exif = ExifInterface(tempFile.absolutePath)
            val xRes = parseRational(exif.getAttribute(ExifInterface.TAG_X_RESOLUTION))
            val unit = exif.getAttributeInt("ResolutionUnit", 2)
            if (xRes != null && xRes > 1f) {
                return if (unit == 3) xRes * 2.54f else xRes
            }
        } catch (_: Exception) {
        }

        if (meta.exifItemOffset > 4 && meta.exifItemLength > 10) {
            var exifTmp: File? = null
            try {
                val len = meta.exifItemLength.coerceAtMost(256_000L).toInt()
                val raw = ByteArray(len)
                RandomAccessFile(tempFile, "r").use { raf ->
                    raf.seek(meta.exifItemOffset)
                    raf.readFully(raw)
                }
                if (raw.size > 4) {
                    val tiffHeaderOffset = 4 + readUint32(raw, 0).toInt().coerceAtLeast(0)
                    if (tiffHeaderOffset + 8 < raw.size) {
                        exifTmp = File.createTempFile("avif_exif_", ".tiff", tempFile.parentFile)
                        exifTmp.writeBytes(raw.copyOfRange(tiffHeaderOffset, raw.size))
                        val exif = ExifInterface(exifTmp.absolutePath)
                        val xRes = parseRational(exif.getAttribute(ExifInterface.TAG_X_RESOLUTION))
                        val unit = exif.getAttributeInt("ResolutionUnit", 2)
                        if (xRes != null && xRes > 1f) {
                            return if (unit == 3) xRes * 2.54f else xRes
                        }
                    }
                }
            } catch (_: Exception) {
            } finally {
                exifTmp?.delete()
            }
        }
        return null
    }

    private fun parseIinf(
        data: ByteArray,
        start: Int,
        end: Int,
        itemTypes: MutableMap<Int, String>,
        onItem: (Int, String) -> Unit
    ) {
        if (start + 6 > end) return
        val ver = data[start].toInt() and 0xFF
        var pos = if (ver == 0) start + 6 else start + 8
        while (pos + 8 <= end) {
            val size = readUint32(data, pos).toInt()
            val type = String(data, pos + 4, 4, Charsets.US_ASCII)
            if (size < 8) break
            val bEnd = minOf(end, pos + size)
            if (type == "infe" && pos + 16 <= bEnd) {
                val iVer = data[pos + 8].toInt() and 0xFF
                if (iVer == 2 && pos + 20 <= bEnd) {
                    val id = readUint16(data, pos + 12)
                    val iType = String(data, pos + 16, 4, Charsets.US_ASCII)
                    itemTypes[id] = iType
                    onItem(id, iType)
                } else if (iVer >= 3 && pos + 22 <= bEnd) {
                    val id = readUint32(data, pos + 12).toInt()
                    val iType = String(data, pos + 18, 4, Charsets.US_ASCII)
                    itemTypes[id] = iType
                    onItem(id, iType)
                }
            }
            pos = bEnd
        }
    }

    private fun parseIref(
        data: ByteArray,
        start: Int,
        end: Int,
        auxLinks: MutableList<Pair<Int, Int>>,
        dimgLinks: MutableMap<Int, MutableList<Int>>
    ) {
        if (start + 4 > end) return
        val ver = data[start].toInt() and 0xFF
        var pos = start + 4
        while (pos + 8 <= end) {
            val size = readUint32(data, pos).toInt()
            val refType = String(data, pos + 4, 4, Charsets.US_ASCII)
            if (size < 8) break
            val bEnd = minOf(end, pos + size)
            val p = pos + 8
            if (refType == "auxl" || refType == "dimg") {
                if (ver == 0 && p + 4 <= bEnd) {
                    val fromId = readUint16(data, p)
                    val count = readUint16(data, p + 2)
                    var tp = p + 4
                    for (k in 0 until count) {
                        if (tp + 2 > bEnd) break
                        val toId = readUint16(data, tp)
                        if (refType == "auxl") auxLinks.add(fromId to toId)
                        else dimgLinks.getOrPut(fromId) { mutableListOf() }.add(toId)
                        tp += 2
                    }
                } else if (ver == 1 && p + 6 <= bEnd) {
                    val fromId = readUint32(data, p).toInt()
                    val count = readUint16(data, p + 4)
                    var tp = p + 6
                    for (k in 0 until count) {
                        if (tp + 4 > bEnd) break
                        val toId = readUint32(data, tp).toInt()
                        if (refType == "auxl") auxLinks.add(fromId to toId)
                        else dimgLinks.getOrPut(fromId) { mutableListOf() }.add(toId)
                        tp += 4
                    }
                }
            }
            pos = bEnd
        }
    }

    private fun parseIlocRaw(
        data: ByteArray,
        start: Int,
        end: Int,
        outEntries: MutableList<RawIlocEntry>
    ) {
        if (start + 8 > end) return
        val ver = data[start].toInt() and 0xFF
        val b6 = data[start + 4].toInt() and 0xFF
        val b7 = data[start + 5].toInt() and 0xFF
        val offsetSize = (b6 ushr 4) and 0x0F
        val lengthSize = b6 and 0x0F
        val baseOffsetSize = (b7 ushr 4) and 0x0F
        val indexSize = if (ver == 1 || ver == 2) (b7 and 0x0F) else 0

        var p = start + 6
        val itemCount: Int
        if (ver < 2) {
            itemCount = readUint16(data, p)
            p += 2
        } else {
            if (p + 4 > end) return
            itemCount = readUint32(data, p).toInt()
            p += 4
        }

        for (i in 0 until itemCount) {
            if (p + 4 > end) break
            val itemId = if (ver < 2) {
                val v = readUint16(data, p)
                p += 2
                v
            } else {
                val v = readUint32(data, p).toInt()
                p += 4
                v
            }
            val constructionMethod = if (ver == 1 || ver == 2) {
                val cm = readUint16(data, p) and 0x0F
                p += 2
                cm
            } else 0

            if (p + 2 + baseOffsetSize + 2 > end) break
            p += 2 // data_reference_index
            val baseOffset = readUintN(data, p, baseOffsetSize)
            p += baseOffsetSize
            val extentCount = readUint16(data, p)
            p += 2

            val extList = ArrayList<Pair<Long, Long>>(extentCount)
            for (e in 0 until extentCount) {
                if (p + indexSize + offsetSize + lengthSize > end) break
                p += indexSize
                val extOffset = readUintN(data, p, offsetSize)
                p += offsetSize
                val extLen = readUintN(data, p, lengthSize)
                p += lengthSize
                extList.add(extOffset to extLen)
            }
            if (extList.isNotEmpty()) {
                outEntries.add(
                    RawIlocEntry(
                        itemId = itemId,
                        constructionMethod = constructionMethod,
                        baseOffset = baseOffset,
                        rawExtents = extList
                    )
                )
            }
        }
    }

    private fun parseIprp(
        data: ByteArray,
        start: Int,
        end: Int,
        propertyPayloads: MutableList<Pair<String, ByteArray>>,
        itemProperties: MutableMap<Int, List<Int>>
    ) {
        var p = start
        while (p + 8 <= end) {
            val size = readUint32(data, p).toInt()
            val type = String(data, p + 4, 4, Charsets.US_ASCII)
            if (size < 8) break
            val bEnd = minOf(end, p + size)
            if (type == "ipco") {
                var cp = p + 8
                while (cp + 8 <= bEnd) {
                    val cSize = readUint32(data, cp).toInt()
                    val cType = String(data, cp + 4, 4, Charsets.US_ASCII)
                    if (cSize < 8) break
                    val cEnd = minOf(bEnd, cp + cSize)
                    propertyPayloads.add(cType to data.copyOfRange(cp + 8, cEnd))
                    cp = cEnd
                }
            } else if (type == "ipma" && p + 16 <= bEnd) {
                val ver = data[p + 8].toInt() and 0xFF
                val flags = ((data[p + 9].toInt() and 0xFF) shl 16) or
                    ((data[p + 10].toInt() and 0xFF) shl 8) or
                    (data[p + 11].toInt() and 0xFF)
                val entryCount = readUint32(data, p + 12).toInt()
                var mp = p + 16
                for (i in 0 until entryCount) {
                    if (mp + 3 > bEnd) break
                    val itemId = if (ver < 1) {
                        val v = readUint16(data, mp)
                        mp += 2
                        v
                    } else {
                        if (mp + 4 > bEnd) break
                        val v = readUint32(data, mp).toInt()
                        mp += 4
                        v
                    }
                    if (mp >= bEnd) break
                    val assocCount = data[mp++].toInt() and 0xFF
                    val list = ArrayList<Int>(assocCount)
                    val isTwoByte = (flags and 1) != 0
                    for (a in 0 until assocCount) {
                        if (isTwoByte) {
                            if (mp + 2 > bEnd) break
                            val v = readUint16(data, mp) and 0x7FFF
                            mp += 2
                            list.add(v)
                        } else {
                            if (mp >= bEnd) break
                            val v = data[mp++].toInt() and 0x7F
                            list.add(v)
                        }
                    }
                    itemProperties[itemId] = list
                }
            }
            p = bEnd
        }
    }

    private fun parseRational(raw: String?): Float? {
        if (raw.isNullOrBlank()) return null
        return try {
            if (raw.contains('/')) {
                val parts = raw.split('/')
                val num = parts[0].trim().toDouble()
                val den = parts[1].trim().toDouble()
                if (den != 0.0) (num / den).toFloat() else null
            } else {
                raw.trim().toFloat()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun makeBox(type: String, payload: ByteArray): ByteArray {
        val total = 8 + payload.size
        return ByteBuffer.allocate(total).apply {
            putInt(total)
            put(type.toByteArray(Charsets.US_ASCII))
            put(payload)
        }.array()
    }

    private fun makeFullBox(type: String, version: Int, flags: Int, payload: ByteArray): ByteArray {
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

    private fun readUint16(buf: ByteArray, off: Int): Int {
        return ((buf[off].toInt() and 0xFF) shl 8) or (buf[off + 1].toInt() and 0xFF)
    }

    private fun readInt32(buf: ByteArray, off: Int): Int {
        return ((buf[off].toInt() and 0xFF) shl 24) or
            ((buf[off + 1].toInt() and 0xFF) shl 16) or
            ((buf[off + 2].toInt() and 0xFF) shl 8) or
            (buf[off + 3].toInt() and 0xFF)
    }

    private fun readUint32(buf: ByteArray, off: Int): Long {
        return ((buf[off].toLong() and 0xFF) shl 24) or
            ((buf[off + 1].toLong() and 0xFF) shl 16) or
            ((buf[off + 2].toLong() and 0xFF) shl 8) or
            (buf[off + 3].toLong() and 0xFF)
    }

    private fun readUint64(buf: ByteArray, off: Int): Long {
        var v = 0L
        for (i in 0..7) {
            v = (v shl 8) or (buf[off + i].toLong() and 0xFF)
        }
        return v
    }

    private fun readUintN(buf: ByteArray, off: Int, size: Int): Long {
        var v = 0L
        for (i in 0 until size) {
            v = (v shl 8) or (buf[off + i].toLong() and 0xFF)
        }
        return v
    }
}
