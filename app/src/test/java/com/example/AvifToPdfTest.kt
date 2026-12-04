package com.example

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.model.AppTheme
import com.example.model.AvifDimensionUnit
import com.example.model.AvifErrorAction
import com.example.model.AvifImagePlacement
import com.example.model.AvifMargin
import com.example.model.AvifPageSize
import com.example.model.AvifPdfSettings
import com.example.model.AvifSourceDpi
import com.example.model.ImageItem
import com.example.ui.AvifToPdfScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.util.AvifDecodeException
import com.example.util.AvifDecodedBitmap
import com.example.util.AvifDecoder
import com.example.util.AvifToPdfEngine
import com.example.util.PdfUtils
import com.example.viewmodel.PdfToolViewModel
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class AvifToPdfTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Application

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        PDFBoxResourceLoader.init(context)
    }

    private fun buildBox(type: String, payload: ByteArray): ByteArray {
        val total = 8 + payload.size
        val buf = ByteBuffer.allocate(total)
        buf.putInt(total)
        buf.put(type.toByteArray(Charsets.US_ASCII))
        buf.put(payload)
        return buf.array()
    }

    private fun buildFullBox(type: String, version: Int, flags: Int, payload: ByteArray): ByteArray {
        val total = 12 + payload.size
        val buf = ByteBuffer.allocate(total)
        buf.putInt(total)
        buf.put(type.toByteArray(Charsets.US_ASCII))
        buf.put(version.toByte())
        buf.put(((flags ushr 16) and 0xFF).toByte())
        buf.put(((flags ushr 8) and 0xFF).toByte())
        buf.put((flags and 0xFF).toByte())
        buf.put(payload)
        return buf.array()
    }

    /**
     * Builds a real structural ISOBMFF AVIF container with ftyp, meta (pitm, iinf, iref, iprp, iloc),
     * and mdat so ISOBMFF box parsing and item extraction are tested with genuine byte layouts.
     */
    private fun createSyntheticAvifFile(
        file: File,
        width: Int = 800,
        height: Int = 600,
        rotationCode: Int = 0,
        includeAlphaAux: Boolean = true
    ): File {
        val ftypPayload = ByteBuffer.allocate(16).apply {
            put("avif".toByteArray(Charsets.US_ASCII))
            putInt(0)
            put("mif1".toByteArray(Charsets.US_ASCII))
            put("miaf".toByteArray(Charsets.US_ASCII))
        }.array()
        val ftypBox = buildBox("ftyp", ftypPayload)

        val pitmBox = buildFullBox("pitm", 0, 0, ByteBuffer.allocate(2).putShort(1).array())
        val infe1 = buildFullBox("infe", 2, 0, ByteBuffer.allocate(8).apply {
            putShort(1)
            putShort(0)
            put("av01".toByteArray(Charsets.US_ASCII))
        }.array())
        val infe2 = buildFullBox("infe", 2, 0, ByteBuffer.allocate(8).apply {
            putShort(2)
            putShort(0)
            put("av01".toByteArray(Charsets.US_ASCII))
        }.array())
        val iinfPayload = ByteBuffer.allocate(2 + infe1.size + (if (includeAlphaAux) infe2.size else 0)).apply {
            putShort(if (includeAlphaAux) 2 else 1)
            put(infe1)
            if (includeAlphaAux) put(infe2)
        }.array()
        val iinfBox = buildFullBox("iinf", 0, 0, iinfPayload)

        val auxlBox = buildBox("auxl", ByteBuffer.allocate(6).apply {
            putShort(2) // from alpha item 2
            putShort(1) // ref count 1
            putShort(1) // to primary item 1
        }.array())
        val irefBox = if (includeAlphaAux) buildFullBox("iref", 0, 0, auxlBox) else ByteArray(0)

        val ispeBox = buildFullBox("ispe", 0, 0, ByteBuffer.allocate(8).apply {
            putInt(width)
            putInt(height)
        }.array())
        val irotBox = buildBox("irot", byteArrayOf(rotationCode.toByte()))
        val auxCBox = buildFullBox(
            "auxC",
            0,
            0,
            ("urn:mpeg:mpegB:cicp:systems:auxiliary:alpha\u0000").toByteArray(Charsets.US_ASCII)
        )
        val ipcoChildren = ByteArrayOutputStream().apply {
            write(ispeBox) // prop 1
            write(irotBox) // prop 2
            if (includeAlphaAux) write(auxCBox) // prop 3
        }.toByteArray()
        val ipcoBox = buildBox("ipco", ipcoChildren)

        val ipmaPayload = ByteArrayOutputStream().apply {
            val countBuf = ByteBuffer.allocate(4).putInt(if (includeAlphaAux) 2 else 1).array()
            write(countBuf)
            // item 1 -> props 1, 2
            write(ByteBuffer.allocate(2).putShort(1).array())
            write(2)
            write(1)
            write(2)
            if (includeAlphaAux) {
                write(ByteBuffer.allocate(2).putShort(2).array())
                write(1)
                write(3)
            }
        }.toByteArray()
        val ipmaBox = buildFullBox("ipma", 0, 0, ipmaPayload)
        val iprpBox = buildBox("iprp", ipcoBox + ipmaBox)

        // Compute mdat payload offset after meta box
        val ilocSize = if (includeAlphaAux) 32 else 18
        val dummyIloc = buildFullBox("iloc", 0, 0, ByteArray(ilocSize))
        val metaPayloadSize = pitmBox.size + iinfBox.size + irefBox.size + iprpBox.size + dummyIloc.size
        val metaTotalSize = 12 + metaPayloadSize
        val mdatDataOffset = (ftypBox.size + metaTotalSize + 8).toLong()

        val ilocPayload = ByteBuffer.allocate(ilocSize).apply {
            put(0x44.toByte()) // offset_size=4, length_size=4
            put(0x00.toByte()) // base_offset_size=0
            putShort(if (includeAlphaAux) 2 else 1)
            // item 1
            putShort(1)
            putShort(0)
            putShort(1)
            putInt(mdatDataOffset.toInt())
            putInt(16)
            if (includeAlphaAux) {
                putShort(2)
                putShort(0)
                putShort(1)
                putInt((mdatDataOffset + 16).toInt())
                putInt(12)
            }
        }.array()
        val ilocBox = buildFullBox("iloc", 0, 0, ilocPayload)
        val metaBox = buildFullBox("meta", 0, 0, pitmBox + iinfBox + irefBox + iprpBox + ilocBox)
        val mdatBox = buildBox("mdat", ByteArray(28) { (it + 1).toByte() })

        file.writeBytes(ftypBox + metaBox + mdatBox)
        return file
    }

    private fun makeTestBitmap(width: Int, height: Int, withTransparency: Boolean, seed: Int = 0): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(width * height)
        val r = (40 + seed * 29) % 255
        val g = (80 + seed * 13) % 255
        val b = 190
        if (withTransparency) {
            val semi = Color.argb(180, r, g, b)
            for (y in 0 until height) {
                for (x in 0 until width) {
                    val inside = x in (width / 6) until (width * 5 / 6) && y in (height / 6) until (height * 5 / 6)
                    pixels[y * width + x] = if (inside) semi else Color.TRANSPARENT
                }
            }
        } else {
            val opaque = Color.argb(255, r, g, b)
            pixels.fill(opaque)
        }
        bmp.setPixels(pixels, 0, width, 0, 0, width, height)
        return bmp
    }

    private fun createDummyItems(count: Int, prefix: String = "avif_img"): List<ImageItem> {
        val dir = File(context.cacheDir, "avif_test_inputs_$prefix").apply { mkdirs() }
        val baseFile = createSyntheticAvifFile(File(dir, "sample.avif"), 640, 480)
        val uri = Uri.fromFile(baseFile)
        return (1..count).map { idx ->
            ImageItem(
                uri = uri,
                name = "${prefix}_$idx.avif",
                sizeBytes = baseFile.length(),
                mimeType = "image/avif"
            )
        }
    }

    private suspend fun runBatchConversionAndVerify(count: Int, settings: AvifPdfSettings = AvifPdfSettings()) {
        val items = createDummyItems(count, "batch_$count")
        val destFile = File(context.cacheDir, "avif_out_$count.pdf")
        if (destFile.exists()) destFile.delete()

        val counter = AtomicInteger(0)
        val summary = AvifToPdfEngine.convertAvifImagesToPdf(
            context = context,
            images = items,
            destFile = destFile,
            settings = settings,
            decoderOverride = { _, item ->
                val idx = counter.incrementAndGet()
                val w = 64 + (idx % 3) * 16
                val h = 48 + (idx % 2) * 24
                val bmp = makeTestBitmap(w, h, withTransparency = false, seed = idx)
                AvifDecodedBitmap(
                    bitmap = bmp,
                    widthPx = w,
                    heightPx = h,
                    hasTransparency = false,
                    exifDpi = null,
                    decoderName = "TestDecoder"
                )
            }
        )

        assertTrue("Output PDF should exist for $count images", destFile.exists())
        assertTrue("Output PDF should be non-empty", destFile.length() > 0L)
        assertEquals(count, summary.convertedCount)
        assertEquals(count, summary.pageCount)
        assertEquals(count, PdfUtils.validatePdf(destFile))
        destFile.delete()
    }

    // 1. Scale / Batch Count Tests: 1, 20, 100, 300, 500, 700
    @Test
    fun testBatchCount_1_Image() {
        runBlocking { runBatchConversionAndVerify(1) }
    }

    @Test
    fun testBatchCount_20_Images() {
        runBlocking { runBatchConversionAndVerify(20) }
    }

    @Test
    fun testBatchCount_100_Images() {
        runBlocking { runBatchConversionAndVerify(100) }
    }

    @Test
    fun testBatchCount_300_Images() {
        runBlocking { runBatchConversionAndVerify(300) }
    }

    @Test
    fun testBatchCount_500_Images() {
        runBlocking { runBatchConversionAndVerify(500) }
    }

    @Test
    fun testBatchCount_700_Images_FullScale() {
        runBlocking { runBatchConversionAndVerify(700) }
    }

    @Test
    fun testBatchCount_701_Images_RejectedGracefully() {
        runBlocking {
            val items = createDummyItems(701, "over_limit")
            val destFile = File(context.cacheDir, "avif_over_limit.pdf")
            try {
                AvifToPdfEngine.convertAvifImagesToPdf(
                    context = context,
                    images = items,
                    destFile = destFile,
                    settings = AvifPdfSettings(),
                    decoderOverride = { _, _ -> fail("Should fail before decoding") as Nothing }
                )
                fail("Expected IllegalArgumentException for 701 images")
            } catch (e: IllegalArgumentException) {
                assertTrue(e.message!!.contains("700"))
            }
            assertFalse(destFile.exists())
        }
    }

    // 2. ISOBMFF Container Parsing & Corrupted / Fake Renamed File Detection
    @Test
    fun testAvifContainerParsingAndInvalidHeaderRejection() {
        val validFile = createSyntheticAvifFile(
            File(context.cacheDir, "valid_container.avif"),
            width = 1920,
            height = 1080,
            rotationCode = 1,
            includeAlphaAux = true
        )
        val headerCheck = validFile.inputStream().use { AvifDecoder.inspectContainerHeader(it) }
        assertTrue(headerCheck.first)
        assertEquals("avif", headerCheck.second)

        val meta = AvifDecoder.parseIsobmffMeta(validFile)
        assertTrue(meta.isValidAvifContainer)
        assertEquals(1920, meta.width)
        assertEquals(1080, meta.height)
        assertEquals(1, meta.primaryItemId)
        assertEquals(2, meta.alphaItemId)
        assertEquals(16L, meta.primaryItemLength)
        assertEquals(12L, meta.alphaItemLength)
        assertEquals(270, meta.rotationDegrees)

        // Renamed JPEG disguised as .avif must be rejected cleanly
        val fakeRenamed = File(context.cacheDir, "fake_renamed.avif")
        fakeRenamed.writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte()) + ByteArray(32))
        try {
            AvifDecoder.decodeAvif(context, Uri.fromFile(fakeRenamed), "fake_renamed.avif")
            fail("Expected AvifDecodeException for renamed non-AVIF file")
        } catch (e: AvifDecodeException) {
            assertTrue(e.message!!.contains("ftyp", ignoreCase = true))
        }

        // Empty corrupted file must also fail cleanly
        val emptyFile = File(context.cacheDir, "empty_corrupt.avif")
        emptyFile.writeBytes(ByteArray(0))
        try {
            AvifDecoder.decodeAvif(context, Uri.fromFile(emptyFile), "empty_corrupt.avif")
            fail("Expected AvifDecodeException for empty file")
        } catch (e: AvifDecodeException) {
            assertTrue(e.message!!.contains("empty", ignoreCase = true))
        }

        validFile.delete()
        fakeRenamed.delete()
        emptyFile.delete()
    }

    // 3. Genuine Transparency (/SMask Soft Mask) Preservation
    @Test
    fun testAvifTransparencyEmitsPdfSoftMask() {
        runBlocking {
            val items = createDummyItems(2, "alpha_test")
        val destFile = File(context.cacheDir, "avif_alpha_output.pdf")
        if (destFile.exists()) destFile.delete()

        val callNum = AtomicInteger(0)
        val summary = AvifToPdfEngine.convertAvifImagesToPdf(
            context = context,
            images = items,
            destFile = destFile,
            settings = AvifPdfSettings(),
            decoderOverride = { _, _ ->
                val idx = callNum.getAndIncrement()
                val isAlpha = idx == 0
                val bmp = makeTestBitmap(120, 90, withTransparency = isAlpha, seed = idx)
                AvifDecodedBitmap(
                    bitmap = bmp,
                    widthPx = 120,
                    heightPx = 90,
                    hasTransparency = AvifDecoder.detectActualTransparency(bmp),
                    exifDpi = null,
                    decoderName = "TestDecoder"
                )
            }
        )

        assertEquals(2, summary.pageCount)
        assertEquals(1, summary.transparentPagesCount)

        PDDocument.load(destFile).use { doc ->
            val page0 = doc.getPage(0)
            val res0 = page0.resources
            val name0 = res0.xObjectNames.first()
            val img0 = res0.getXObject(name0) as PDImageXObject
            assertNotNull("Transparent AVIF page must include PDF /SMask soft mask", img0.softMask)

            val page1 = doc.getPage(1)
            val res1 = page1.resources
            val name1 = res1.xObjectNames.first()
            val img1 = res1.getXObject(name1) as PDImageXObject
            assertNull("Opaque AVIF page should omit unnecessary /SMask", img1.softMask)
        }
        destFile.delete()
        }
    }

    // 4. Page Sizes (Original, A4, A3, Letter, Legal, Custom), Margins, Placement & Mixed Aspect Ratios
    @Test
    fun testPageLayouts_Sizes_Margins_Placements_MixedRatios() {
        runBlocking {
        // Test A4, A3, Letter, Legal, Custom layout math
        val a3Portrait = AvifToPdfEngine.calculatePageLayout(
            widthPx = 1000,
            heightPx = 2000,
            settings = AvifPdfSettings(pageSize = AvifPageSize.A3, placement = AvifImagePlacement.FIT_TO_PAGE, margin = AvifMargin.NONE)
        )
        assertEquals(841.89f, a3Portrait.pageWidthPt, 0.1f)
        assertEquals(1190.55f, a3Portrait.pageHeightPt, 0.1f)
        // Aspect ratio preserved (1:2)
        assertEquals(0.5f, a3Portrait.drawWPt / a3Portrait.drawHPt, 0.01f)

        val legalLandscape = AvifToPdfEngine.calculatePageLayout(
            widthPx = 2000,
            heightPx = 1000,
            settings = AvifPdfSettings(pageSize = AvifPageSize.LEGAL, placement = AvifImagePlacement.FILL_PAGE, margin = AvifMargin.SMALL)
        )
        assertEquals(1008f, legalLandscape.pageWidthPt, 0.1f)
        assertEquals(612f, legalLandscape.pageHeightPt, 0.1f)
        assertNotNull("Fill Page with margin/overflow should define clip rect", legalLandscape.clipRect)
        // Aspect ratio preserved (2:1)
        assertEquals(2.0f, legalLandscape.drawWPt / legalLandscape.drawHPt, 0.01f)

        val customInches = AvifToPdfEngine.calculatePageLayout(
            widthPx = 800,
            heightPx = 800,
            settings = AvifPdfSettings(
                pageSize = AvifPageSize.CUSTOM,
                customWidth = 5f,
                customHeight = 7f,
                customUnit = AvifDimensionUnit.INCHES,
                placement = AvifImagePlacement.FIT_TO_PAGE,
                margin = AvifMargin.CUSTOM,
                customMarginPt = 36f
            )
        )
        assertEquals(360f, customInches.pageWidthPt, 0.1f) // 5 * 72
        assertEquals(504f, customInches.pageHeightPt, 0.1f) // 7 * 72
        assertEquals(288f, customInches.drawWPt, 0.1f) // 360 - 2*36
        assertEquals(288f, customInches.drawHPt, 0.1f)

        // DPI-aware physical sizing on Original Image Size
        val orig300Dpi = AvifToPdfEngine.calculatePageLayout(
            widthPx = 300,
            heightPx = 600,
            settings = AvifPdfSettings(pageSize = AvifPageSize.ORIGINAL_IMAGE_SIZE, sourceDpi = AvifSourceDpi.DPI_300)
        )
        assertEquals(72f, orig300Dpi.pageWidthPt, 0.1f)
        assertEquals(144f, orig300Dpi.pageHeightPt, 0.1f)

        // Very large image pixel dimensions get safely clamped inside PDF spec max 14400pt
        val huge = AvifToPdfEngine.calculatePageLayout(
            widthPx = 40000,
            heightPx = 20000,
            settings = AvifPdfSettings(pageSize = AvifPageSize.ORIGINAL_IMAGE_SIZE, sourceDpi = AvifSourceDpi.DPI_72)
        )
        assertTrue(huge.pageWidthPt <= 14400f)
        assertEquals(2.0f, huge.pageWidthPt / huge.pageHeightPt, 0.01f)

        // Mixed resolutions + duplicates in actual PDF conversion
        val items = createDummyItems(4, "mixed_ratios")
        val dest = File(context.cacheDir, "avif_mixed_ratios.pdf")
        if (dest.exists()) dest.delete()
        val dims = listOf(120 to 360, 400 to 120, 200 to 200, 120 to 360)
        val idx = AtomicInteger(0)
        val summary = AvifToPdfEngine.convertAvifImagesToPdf(
            context = context,
            images = items,
            destFile = dest,
            settings = AvifPdfSettings(pageSize = AvifPageSize.ORIGINAL_IMAGE_SIZE, sourceDpi = AvifSourceDpi.DPI_72),
            decoderOverride = { _, _ ->
                val (w, h) = dims[idx.getAndIncrement()]
                AvifDecodedBitmap(makeTestBitmap(w, h, false), w, h, false, null, "Test")
            }
        )
        assertEquals(4, summary.pageCount)
        PDDocument.load(dest).use { doc ->
            assertEquals(120f, doc.getPage(0).mediaBox.width, 0.5f)
            assertEquals(360f, doc.getPage(0).mediaBox.height, 0.5f)
            assertEquals(400f, doc.getPage(1).mediaBox.width, 0.5f)
            assertEquals(120f, doc.getPage(1).mediaBox.height, 0.5f)
            assertEquals(200f, doc.getPage(2).mediaBox.width, 0.5f)
            assertEquals(200f, doc.getPage(2).mediaBox.height, 0.5f)
            assertEquals(120f, doc.getPage(3).mediaBox.width, 0.5f)
            assertEquals(360f, doc.getPage(3).mediaBox.height, 0.5f)
        }
        dest.delete()
        }
    }

    // 5. Large Resolution Image & Low-RAM (OutOfMemoryError) Recovery
    @Test
    fun testHighResolutionAndOutOfMemoryRecovery() {
        runBlocking {
        val items = createDummyItems(2, "highres_oom")
        val dest = File(context.cacheDir, "avif_highres_oom.pdf")
        if (dest.exists()) dest.delete()

        val call = AtomicInteger(0)
        val summary = AvifToPdfEngine.convertAvifImagesToPdf(
            context = context,
            images = items,
            destFile = dest,
            settings = AvifPdfSettings(pageSize = AvifPageSize.A4),
            decoderOverride = { _, _ ->
                if (call.getAndIncrement() == 0) {
                    // Simulate high-res 3840x2160 bitmap
                    AvifDecodedBitmap(makeTestBitmap(1920, 1080, false), 1920, 1080, false, null, "Test")
                } else {
                    throw OutOfMemoryError("Simulated OOM")
                }
            },
            onImageError = { prompt ->
                assertTrue(prompt.reason.contains("memory", ignoreCase = true))
                AvifErrorAction.SKIP
            }
        )
        assertEquals(1, summary.convertedCount)
        assertEquals(1, summary.skippedFiles.size)
        assertEquals(1, PdfUtils.validatePdf(dest))
        dest.delete()
        }
    }

    // 6. Corrupted Image Interactive Recovery: Skip vs Cancel
    @Test
    fun testCorruptedAvif_SkipAndCancelBehavior() {
        runBlocking {
        val items = createDummyItems(4, "corrupt_recovery")
        val destSkip = File(context.cacheDir, "avif_skip_test.pdf")
        if (destSkip.exists()) destSkip.delete()

        val idxSkip = AtomicInteger(0)
        val summary = AvifToPdfEngine.convertAvifImagesToPdf(
            context = context,
            images = items,
            destFile = destSkip,
            settings = AvifPdfSettings(),
            decoderOverride = { _, item ->
                val cur = idxSkip.getAndIncrement()
                if (cur == 1) throw AvifDecodeException("Corrupted bitstream in ${item.name}")
                AvifDecodedBitmap(makeTestBitmap(80, 80, false), 80, 80, false, null, "Test")
            },
            onImageError = { prompt ->
                assertEquals(2, prompt.imageIndex)
                AvifErrorAction.SKIP
            }
        )
        assertEquals(3, summary.convertedCount)
        assertEquals(1, summary.skippedFiles.size)
        assertEquals(3, PdfUtils.validatePdf(destSkip))
        destSkip.delete()

        // Cancel on corrupted image leaves zero output and zero leftover temp files
        val destCancel = File(context.cacheDir, "avif_cancel_err.pdf")
        if (destCancel.exists()) destCancel.delete()
        val idxCancel = AtomicInteger(0)
        try {
            AvifToPdfEngine.convertAvifImagesToPdf(
                context = context,
                images = items,
                destFile = destCancel,
                settings = AvifPdfSettings(),
                decoderOverride = { _, item ->
                    if (idxCancel.getAndIncrement() == 2) throw AvifDecodeException("Corrupt ${item.name}")
                    AvifDecodedBitmap(makeTestBitmap(80, 80, false), 80, 80, false, null, "Test")
                },
                onImageError = { AvifErrorAction.CANCEL }
            )
            fail("Expected CancellationException when user cancels on corrupt image")
        } catch (_: CancellationException) {
            // Expected
        }
        assertFalse(destCancel.exists())
        val leftoverTmps = context.cacheDir.listFiles { _, name -> name.contains("avif_cancel_err.pdf.avif_tmp_") }
        assertTrue(leftoverTmps.isNullOrEmpty())
        }
    }

    // 7. Mid-Batch Cancellation & Insufficient Storage Check & Repeated Conversions
    @Test
    fun testCancellation_InsufficientStorage_And_RepeatedConversions() {
        runBlocking {
        val items = createDummyItems(60, "cancel_mid")
        val dest = File(context.cacheDir, "avif_mid_cancel.pdf")
        if (dest.exists()) dest.delete()

        val processed = AtomicInteger(0)
        try {
            AvifToPdfEngine.convertAvifImagesToPdf(
                context = context,
                images = items,
                destFile = dest,
                settings = AvifPdfSettings(),
                isCancelled = { processed.get() >= 25 },
                decoderOverride = { _, _ ->
                    processed.incrementAndGet()
                    AvifDecodedBitmap(makeTestBitmap(40, 40, false), 40, 40, false, null, "Test")
                }
            )
            fail("Expected CancellationException")
        } catch (_: CancellationException) {
            // Expected
        }
        assertFalse(dest.exists())

        // Insufficient storage test
        val destLowDisk = File(context.cacheDir, "avif_low_disk.pdf")
        try {
            AvifToPdfEngine.convertAvifImagesToPdf(
                context = context,
                images = items.take(5),
                destFile = destLowDisk,
                settings = AvifPdfSettings(),
                availableSpaceProvider = { 512_000L } // 512 KB available < 20 MB safety threshold
            )
            fail("Expected IOException for insufficient storage")
        } catch (e: IOException) {
            assertTrue(e.message!!.contains("Insufficient storage space", ignoreCase = true))
        }
        assertFalse(destLowDisk.exists())

        // Repeated sequential conversions succeed reliably
        runBatchConversionAndVerify(10, AvifPdfSettings(pageSize = AvifPageSize.A4))
        runBatchConversionAndVerify(10, AvifPdfSettings(pageSize = AvifPageSize.LETTER))
        }
    }

    // 8. ViewModel Selection Order, Removal, Clear, 700-Limit, and Compose UI Test
    @Test
    fun testViewModelAndComposeUiState() {
        val vm = PdfToolViewModel(context)
        assertEquals("AVIF_Converted.pdf", vm.avifPdfSettings.value.outputFileName)

        val dir = File(context.cacheDir, "avif_ui_test").apply { mkdirs() }
        val uris = (1..3).map { i ->
            val f = createSyntheticAvifFile(File(dir, "ui_$i.avif"))
            Uri.fromFile(f)
        }
        vm.addAvifImagesToPdfList(uris)

        // Wait for IO coroutine + Main dispatcher looper delivery
        val deadline = System.currentTimeMillis() + 5000L
        while (vm.avifToPdfList.value.size < 3 && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(25)
        }
        assertEquals(3, vm.avifToPdfList.value.size)

        // Test move reorder
        val firstNameBefore = vm.avifToPdfList.value[0].name
        val secondNameBefore = vm.avifToPdfList.value[1].name
        vm.moveAvifImageInPdfList(0, 1)
        assertEquals(secondNameBefore, vm.avifToPdfList.value[0].name)
        assertEquals(firstNameBefore, vm.avifToPdfList.value[1].name)

        // Render Compose screen and verify UI controls
        composeRule.setContent {
            MyApplicationTheme(appTheme = AppTheme.DARK_BLUE) {
                AvifToPdfScreen(viewModel = vm)
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("avif_selection_counter").assertTextContains("3/700")
        composeRule.onNodeWithTag("avif_pagesize_a3").performScrollTo().assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("avif_pagesize_legal").performScrollTo().assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("avif_pagesize_custom").performScrollTo().assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("avif_placement_fit_to_page").performScrollTo().assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("avif_margin_small").performScrollTo().assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("avif_filename_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Convert 3 AVIF to PDF").assertIsDisplayed()

        // Remove 1 item via UI remove button
        composeRule.onNodeWithTag("avif_main_list").performScrollToNode(hasTestTag("avif_remove_item_0"))
        composeRule.onNodeWithTag("avif_remove_item_0").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("avif_selection_counter").assertTextContains("2/700")

        // Clear all via ViewModel and verify empty state renders
        vm.clearAvifImagesList()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("select_avif_button").assertIsDisplayed()

        // Verify ViewModel supports adding 700 images and caps 705 safely at 700
        val sampleUri = uris.first()
        vm.addAvifImagesToPdfList(List(705) { sampleUri })
        val capDeadline = System.currentTimeMillis() + 8000L
        while ((vm.avifToPdfList.value.size < 700 || vm.errorMessage.value == null) && System.currentTimeMillis() < capDeadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(30)
        }
        assertEquals(700, vm.avifToPdfList.value.size)
        assertTrue(vm.errorMessage.value?.contains("700") == true)
    }
}
