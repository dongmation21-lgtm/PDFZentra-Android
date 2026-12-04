package com.example

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.model.AvifImagePlacement
import com.example.model.AvifPageSize
import com.example.model.AvifPdfSettings
import com.example.model.AvifSourceDpi
import com.example.model.ImageItem
import com.example.util.AvifDecodedBitmap
import com.example.util.AvifDecoder
import com.example.util.AvifIsobmffParser
import com.example.util.AvifToPdfEngine
import com.example.util.PdfUtils
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AvifTallAndGridTest {

    private lateinit var context: Application

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        PDFBoxResourceLoader.init(context)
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

    @Test
    fun testIsobmffGridMultiExtentIdatOrderAndCanonicalBuilder() {
        // Construct an ISOBMFF derived 'grid' AVIF (1 col x 15 rows = 800 x 15000) where:
        // - iloc appears BEFORE idat (testing deferred construction_method == 1 resolution)
        // - primary grid item lives in idat
        // - tile items use multi-extent iloc in mdat
        // - colr (nclx BT.709 full-range) + clap (clean aperture) are present
        val gridWidth = 800
        val gridHeight = 15000
        val rows = 15
        val cols = 1
        val tileHeight = 1000
        val gridItemId = 1

        val ftyp = box("ftyp", ByteBuffer.allocate(16).apply {
            put("avif".toByteArray(Charsets.US_ASCII))
            putInt(0)
            put("mif1".toByteArray(Charsets.US_ASCII))
            put("miaf".toByteArray(Charsets.US_ASCII))
        }.array())

        val pitm = fullBox("pitm", 0, 0, ByteBuffer.allocate(2).putShort(gridItemId.toShort()).array())

        val iinfStream = ByteArrayOutputStream().apply {
            write(ByteBuffer.allocate(2).putShort((1 + rows).toShort()).array())
            write(fullBox("infe", 2, 0, ByteBuffer.allocate(8).apply {
                putShort(gridItemId.toShort())
                putShort(0)
                put("grid".toByteArray(Charsets.US_ASCII))
            }.array()))
            for (t in 1..rows) {
                val tId = 10 + t
                write(fullBox("infe", 2, 0, ByteBuffer.allocate(8).apply {
                    putShort(tId.toShort())
                    putShort(0)
                    put("av01".toByteArray(Charsets.US_ASCII))
                }.array()))
            }
        }
        val iinf = fullBox("iinf", 0, 0, iinfStream.toByteArray())

        // iref dimg linking grid (item 1) -> tile items 11..25
        val dimgPayload = ByteBuffer.allocate(4 + rows * 2).apply {
            putShort(gridItemId.toShort())
            putShort(rows.toShort())
            for (t in 1..rows) putShort((10 + t).toShort())
        }.array()
        val iref = fullBox("iref", 0, 0, box("dimg", dimgPayload))

        val ispeGrid = fullBox("ispe", 0, 0, ByteBuffer.allocate(8).apply {
            putInt(gridWidth)
            putInt(gridHeight)
        }.array())
        val ispeTile = fullBox("ispe", 0, 0, ByteBuffer.allocate(8).apply {
            putInt(gridWidth)
            putInt(tileHeight)
        }.array())
        val colr = box("colr", ByteBuffer.allocate(11).apply {
            put("nclx".toByteArray(Charsets.US_ASCII))
            putShort(1) // BT.709 primaries
            putShort(13) // sRGB transfer
            putShort(1) // BT.709 matrix
            put(0x80.toByte()) // full range
        }.array())
        val av1C = box("av1C", byteArrayOf(0x81.toByte(), 0x08.toByte(), 0x0C.toByte(), 0x00.toByte()))
        val ipco = box("ipco", ispeGrid + ispeTile + colr + av1C)

        val ipmaStream = ByteArrayOutputStream().apply {
            write(ByteBuffer.allocate(4).putInt(1 + rows).array())
            // grid item 1 -> prop 1 (ispeGrid), prop 3 (colr)
            write(ByteBuffer.allocate(2).putShort(gridItemId.toShort()).array())
            write(2); write(1); write(3)
            for (t in 1..rows) {
                write(ByteBuffer.allocate(2).putShort((10 + t).toShort()).array())
                write(3); write(2); write(3); write(4)
            }
        }
        val ipma = fullBox("ipma", 0, 0, ipmaStream.toByteArray())
        val iprp = box("iprp", ipco + ipma)

        val gridDescriptor = ByteBuffer.allocate(8).apply {
            put(0) // version
            put(0) // flags (16-bit output dimensions)
            put((rows - 1).toByte())
            put((cols - 1).toByte())
            putShort(gridWidth.toShort())
            putShort(gridHeight.toShort())
        }.array()
        val idat = box("idat", gridDescriptor)

        // Build iloc BEFORE idat! Primary grid uses construction_method=1 (idat), tile 11 uses 2 extents in mdat.
        fun buildIloc(tileDataBaseOffset: Int): ByteArray {
            val out = ByteArrayOutputStream()
            out.write(0x44) // offsetSize=4, lengthSize=4
            out.write(0x00) // baseOffsetSize=0, indexSize=0
            out.write(ByteBuffer.allocate(2).putShort((1 + rows).toShort()).array())
            // grid item (constructionMethod = 1 -> idat offset 0, len 8): 2+2+2+2+4+4 = 16 bytes
            out.write(ByteBuffer.allocate(16).apply {
                putShort(gridItemId.toShort())
                putShort(1) // construction_method = 1 (idat)
                putShort(0) // data_reference_index
                putShort(1) // extent_count = 1
                putInt(0)
                putInt(8)
            }.array())
            var cursor = tileDataBaseOffset
            for (t in 1..rows) {
                val tId = 10 + t
                if (t == 1) {
                    // 2 extents (6 bytes + 6 bytes = 12 bytes): 2+2+2+2+8+8 = 24 bytes
                    out.write(ByteBuffer.allocate(24).apply {
                        putShort(tId.toShort())
                        putShort(0)
                        putShort(0)
                        putShort(2) // 2 extents
                        putInt(cursor)
                        putInt(6)
                        putInt(cursor + 6)
                        putInt(6)
                    }.array())
                    cursor += 12
                } else {
                    out.write(ByteBuffer.allocate(16).apply {
                        putShort(tId.toShort())
                        putShort(0)
                        putShort(0)
                        putShort(1)
                        putInt(cursor)
                        putInt(12)
                    }.array())
                    cursor += 12
                }
            }
            return fullBox("iloc", 1, 0, out.toByteArray())
        }

        val dummyIloc = buildIloc(0)
        val metaPayloadBeforeMdat = pitm.size + iinf.size + iref.size + iprp.size + dummyIloc.size + idat.size
        val mdatDataOffset = ftyp.size + 12 + metaPayloadBeforeMdat + 8
        val realIloc = buildIloc(mdatDataOffset)
        val meta = fullBox("meta", 0, 0, pitm + iinf + iref + iprp + realIloc + idat)

        val tilePayloads = ByteArray(rows * 12) { idx -> (idx % 251).toByte() }
        val mdat = box("mdat", tilePayloads)

        val gridAvifFile = File(context.cacheDir, "test_grid_15000.avif")
        gridAvifFile.writeBytes(ftyp + meta + mdat)

        val parsed = AvifIsobmffParser.parseIsobmffMeta(gridAvifFile)
        assertTrue(parsed.isValidAvifContainer)
        assertEquals(800, parsed.width)
        assertEquals(15000, parsed.height)
        assertNotNull("gridInfo should be parsed from iref dimg + idat grid box", parsed.gridInfo)
        assertEquals(15, parsed.gridInfo!!.rows)
        assertEquals(1, parsed.gridInfo!!.cols)
        assertEquals(15, parsed.gridInfo!!.tileItemIds.size)
        assertEquals(1, parsed.colorInfo?.matrixCoefficients)
        assertEquals(true, parsed.colorInfo?.fullRange)

        // Verify multi-extent item 11 concatenation reads all 12 bytes accurately
        val tile11 = parsed.itemsById[11]!!
        assertEquals(2, tile11.extents.size)
        val tile11Bytes = AvifIsobmffParser.readItemBytes(gridAvifFile, tile11.extents)!!
        assertEquals(12, tile11Bytes.size)
        for (b in 0 until 12) {
            assertEquals(b.toByte(), tile11Bytes[b])
        }

        // Verify canonical single-image wrapper creates a valid non-grid AVIF readable back by parser
        val canonicalBytes = AvifIsobmffParser.buildCanonicalSingleAvifBytes(
            width = tile11.width,
            height = tile11.height,
            obuBytes = tile11Bytes,
            av1C = tile11.av1ConfigRecord,
            colorInfo = tile11.colorInfo
        )
        val canonFile = File(context.cacheDir, "test_canon_tile.avif")
        canonFile.writeBytes(canonicalBytes)
        val canonMeta = AvifIsobmffParser.parseIsobmffMeta(canonFile)
        assertTrue(canonMeta.isValidAvifContainer)
        assertNull(canonMeta.gridInfo)
        assertEquals(800, canonMeta.width)
        assertEquals(1000, canonMeta.height)
        assertEquals(12L, canonMeta.primaryItemLength)

        gridAvifFile.delete()
        canonFile.delete()
    }

    @Test
    fun testCase1_FiveUltraTallAvifs_800x13831To15000_SeamlessSinglePageTiles() {
        runBlocking {
            val heights = listOf(13831, 14120, 14500, 14800, 15000)
            val width = 800
            val dir = File(context.cacheDir, "avif_tall_5").apply { mkdirs() }
            val dummyAvif = File(dir, "dummy.avif").apply { writeBytes(ByteArray(32)) }
            val items = heights.mapIndexed { idx, h ->
                ImageItem(
                    uri = Uri.fromFile(dummyAvif),
                    name = "tall_page_${idx + 1}_800x$h.avif",
                    sizeBytes = 250_000L,
                    mimeType = "image/avif"
                )
            }
            val destPdf = File(context.cacheDir, "tall_5_output.pdf")
            if (destPdf.exists()) destPdf.delete()

            val callIdx = AtomicInteger(0)
            val errorPromptCount = AtomicInteger(0)

            val summary = AvifToPdfEngine.convertAvifImagesToPdf(
                context = context,
                images = items,
                destFile = destPdf,
                settings = AvifPdfSettings(
                    pageSize = AvifPageSize.ORIGINAL_IMAGE_SIZE,
                    placement = AvifImagePlacement.ORIGINAL_DIMENSIONS,
                    sourceDpi = AvifSourceDpi.DPI_72
                ),
                onImageError = {
                    errorPromptCount.incrementAndGet()
                    throw AssertionError("Valid tall AVIF should not trigger decode error: ${it.reason}")
                },
                decoderOverride = { _, _ ->
                    val pageIdx = callIdx.getAndIncrement()
                    val h = heights[pageIdx]
                    val bmp = Bitmap.createBitmap(width, h, Bitmap.Config.ARGB_8888)
                    val rowBuf = IntArray(width)
                    // Paint distinct top/middle/bottom color bands so color + order fidelity can be verified
                    val topColor = Color.argb(255, 20 + pageIdx * 40, 200, 60)
                    val bottomColor = Color.argb(255, 60, 80 + pageIdx * 30, 240)
                    for (y in 0 until h) {
                        rowBuf.fill(if (y < h / 2) topColor else bottomColor)
                        bmp.setPixels(rowBuf, 0, width, 0, y, width, 1)
                    }
                    AvifDecodedBitmap(
                        bitmap = bmp,
                        widthPx = width,
                        heightPx = h,
                        hasTransparency = false,
                        exifDpi = null,
                        decoderName = "TallTestDecoder"
                    )
                }
            )

            assertEquals(0, errorPromptCount.get())
            assertEquals(5, summary.convertedCount)
            assertEquals(5, summary.pageCount)
            assertTrue(summary.skippedFiles.isEmpty())
            assertEquals(5, PdfUtils.validatePdf(destPdf))

            PDDocument.load(destPdf).use { doc ->
                assertEquals(5, doc.numberOfPages)
                for (pageIdx in 0 until 5) {
                    val expectedH = heights[pageIdx]
                    val page = doc.getPage(pageIdx)
                    val mediaBox = page.mediaBox
                    assertTrue("MediaBox width/height must stay <= 14400pt", mediaBox.width <= 14400f && mediaBox.height <= 14400f)
                    assertEquals(width.toFloat() / expectedH.toFloat(), mediaBox.width / mediaBox.height, 0.002f)

                    val xNames = page.resources.xObjectNames.toList()
                    val expectedTileCount = (expectedH + AvifDecoder.DEFAULT_MAX_STRIP_HEIGHT_PX - 1) / AvifDecoder.DEFAULT_MAX_STRIP_HEIGHT_PX
                    assertEquals("Page $pageIdx should emit exact tile strip count", expectedTileCount, xNames.size)

                    var sumTileHeights = 0
                    val expectedTopColor = Color.argb(255, 20 + pageIdx * 40, 200, 60)
                    val expectedBottomColor = Color.argb(255, 60, 80 + pageIdx * 30, 240)

                    xNames.forEachIndexed { tileIdx, name ->
                        val imgObj = page.resources.getXObject(name) as PDImageXObject
                        assertEquals(width, imgObj.width)
                        assertTrue("Tile height must be bounded <= 2048 px", imgObj.height <= AvifDecoder.DEFAULT_MAX_STRIP_HEIGHT_PX)
                        sumTileHeights += imgObj.height
                        if (tileIdx == 0) {
                            val rgbBytes = imgObj.createInputStream().use { it.readBytes() }
                            assertEquals(width * imgObj.height * 3, rgbBytes.size)
                            val off = (width / 2) * 3
                            assertEquals(Color.red(expectedTopColor), rgbBytes[off].toInt() and 0xFF)
                            assertEquals(Color.green(expectedTopColor), rgbBytes[off + 1].toInt() and 0xFF)
                            assertEquals(Color.blue(expectedTopColor), rgbBytes[off + 2].toInt() and 0xFF)
                        }
                        if (tileIdx == xNames.lastIndex) {
                            val rgbBytes = imgObj.createInputStream().use { it.readBytes() }
                            assertEquals(width * imgObj.height * 3, rgbBytes.size)
                            val off = ((imgObj.height - 1) * width + width / 2) * 3
                            assertEquals(Color.red(expectedBottomColor), rgbBytes[off].toInt() and 0xFF)
                            assertEquals(Color.green(expectedBottomColor), rgbBytes[off + 1].toInt() and 0xFF)
                            assertEquals(Color.blue(expectedBottomColor), rgbBytes[off + 2].toInt() and 0xFF)
                        }
                    }
                    assertEquals("Sum of seamless tile heights must match original height", expectedH, sumTileHeights)
                }
            }

            destPdf.delete()
            dir.deleteRecursively()
        }
    }

    @Test
    fun testCase2_TwentyAvifs_800x4000_AllDecodedAndIncludedInOrder() {
        runBlocking {
            val count = 20
            val width = 800
            val height = 4000
            val dir = File(context.cacheDir, "avif_20x4000").apply { mkdirs() }
            val dummyAvif = File(dir, "dummy.avif").apply { writeBytes(ByteArray(32)) }
            val items = (1..count).map { idx ->
                ImageItem(
                    uri = Uri.fromFile(dummyAvif),
                    name = "page_%02d.avif".format(idx),
                    sizeBytes = 120_000L,
                    mimeType = "image/avif"
                )
            }
            val destPdf = File(context.cacheDir, "avif_20x4000_out.pdf")
            if (destPdf.exists()) destPdf.delete()

            val callIdx = AtomicInteger(0)
            val summary = AvifToPdfEngine.convertAvifImagesToPdf(
                context = context,
                images = items,
                destFile = destPdf,
                settings = AvifPdfSettings(
                    pageSize = AvifPageSize.ORIGINAL_IMAGE_SIZE,
                    placement = AvifImagePlacement.ORIGINAL_DIMENSIONS,
                    sourceDpi = AvifSourceDpi.DPI_72
                ),
                decoderOverride = { _, _ ->
                    val idx = callIdx.getAndIncrement()
                    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    val rowBuf = IntArray(width)
                    val pageColor = Color.argb(255, (idx * 11) % 255, 140, (255 - idx * 10).coerceAtLeast(10))
                    rowBuf.fill(pageColor)
                    for (y in 0 until height) {
                        bmp.setPixels(rowBuf, 0, width, 0, y, width, 1)
                    }
                    AvifDecodedBitmap(
                        bitmap = bmp,
                        widthPx = width,
                        heightPx = height,
                        hasTransparency = false,
                        exifDpi = null,
                        decoderName = "Batch20Decoder"
                    )
                }
            )

            assertEquals(20, summary.convertedCount)
            assertEquals(20, summary.pageCount)
            assertTrue(summary.skippedFiles.isEmpty())
            assertEquals(20, PdfUtils.validatePdf(destPdf))

            PDDocument.load(destPdf).use { doc ->
                assertEquals(20, doc.numberOfPages)
                for (i in 0 until count) {
                    val page = doc.getPage(i)
                    assertEquals(800f, page.mediaBox.width, 0.5f)
                    assertEquals(4000f, page.mediaBox.height, 0.5f)
                    val xNames = page.resources.xObjectNames.toList()
                    assertEquals(2, xNames.size)
                    val tile0 = page.resources.getXObject(xNames[0]) as PDImageXObject
                    val tile1 = page.resources.getXObject(xNames[1]) as PDImageXObject
                    assertEquals(2048, tile0.height)
                    assertEquals(1952, tile1.height)
                    val expectedColor = Color.argb(255, (i * 11) % 255, 140, (255 - i * 10).coerceAtLeast(10))
                    val rgbBytes = tile0.createInputStream().use { it.readBytes() }
                    assertEquals(width * 2048 * 3, rgbBytes.size)
                    val off = (10 * width + 10) * 3
                    assertEquals(Color.red(expectedColor), rgbBytes[off].toInt() and 0xFF)
                    assertEquals(Color.green(expectedColor), rgbBytes[off + 1].toInt() and 0xFF)
                    assertEquals(Color.blue(expectedColor), rgbBytes[off + 2].toInt() and 0xFF)
                }
            }

            destPdf.delete()
            dir.deleteRecursively()
        }
    }

    @Test
    fun testTallTransparencyPerStripSoftMask() {
        runBlocking {
            val dir = File(context.cacheDir, "avif_tall_alpha").apply { mkdirs() }
            val dummy = File(dir, "dummy.avif").apply { writeBytes(ByteArray(32)) }
            val items = listOf(
                ImageItem(
                    uri = Uri.fromFile(dummy),
                    name = "alpha_tall.avif",
                    sizeBytes = 50_000L,
                    mimeType = "image/avif"
                )
            )
            val dest = File(context.cacheDir, "avif_tall_alpha.pdf")
            if (dest.exists()) dest.delete()

            val summary = AvifToPdfEngine.convertAvifImagesToPdf(
                context = context,
                images = items,
                destFile = dest,
                settings = AvifPdfSettings(),
                decoderOverride = { _, _ ->
                    val w = 120
                    val h = 3000
                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    val row = IntArray(w)
                    // Top 2048 px fully opaque; bottom 952 px semi-transparent
                    row.fill(Color.argb(255, 50, 120, 220))
                    for (y in 0 until 2048) bmp.setPixels(row, 0, w, 0, y, w, 1)
                    row.fill(Color.argb(128, 220, 80, 40))
                    for (y in 2048 until h) bmp.setPixels(row, 0, w, 0, y, w, 1)
                    AvifDecodedBitmap(bmp, w, h, hasTransparency = true, exifDpi = null, decoderName = "AlphaTest")
                }
            )

            assertEquals(1, summary.pageCount)
            assertEquals(1, summary.transparentPagesCount)
            PDDocument.load(dest).use { doc ->
                val res = doc.getPage(0).resources
                val xNames = res.xObjectNames.toList()
                assertEquals(2, xNames.size)
                val topImg = res.getXObject(xNames[0]) as PDImageXObject
                val bottomImg = res.getXObject(xNames[1]) as PDImageXObject
                assertNull("Opaque top strip should omit unnecessary /SMask", topImg.softMask)
                assertNotNull("Transparent bottom strip must preserve /SMask", bottomImg.softMask)
            }
            dest.delete()
            dir.deleteRecursively()
        }
    }
}
