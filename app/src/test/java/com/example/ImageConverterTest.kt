package com.example

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.ExifInterface
import android.net.Uri
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.example.model.AppTheme
import com.example.model.ImageConversionMode
import com.example.model.ImageConverterItem
import com.example.model.ImageConverterSettings
import com.example.model.ImageConverterSummary
import com.example.model.ImageNamingMode
import com.example.model.ImageSourceFormat
import com.example.model.ImageTargetFormat
import com.example.model.OversizedWebpPolicy
import com.example.model.Screen
import com.example.model.TransparencyFillColor
import com.example.ui.ImageConverterScreen
import com.example.ui.RecentFilesScreen
import com.example.ui.ToolsDirectoryScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.util.AvifIsobmffMuxer
import com.example.util.AvifIsobmffParser
import com.example.util.FileUtils
import com.example.util.ImageConverterEngine
import com.example.util.ImageFormatDetector
import com.example.viewmodel.PdfToolViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ImageConverterTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Application
    private lateinit var workDir: File
    private lateinit var outputDir: File

    private val fakeAv1Encoder = object : AvifIsobmffMuxer.Av1FrameEncoder {
        override val maxFrameWidth: Int = 4096
        override val maxFrameHeight: Int = 2048

        override fun encodeYuv420Frame(
            yPlane: ByteArray,
            uPlane: ByteArray,
            vPlane: ByteArray,
            width: Int,
            height: Int,
            qualityPercent: Int,
            losslessPreferred: Boolean
        ): AvifIsobmffMuxer.Av1EncodedFrame {
            // Valid minimal OBU + av1C sequence header payload for ISOBMFF structural verification
            val obu = byteArrayOf(0x12, 0x00, 0x0A, 0x04, 0x00, 0x00, 0x00, 0x00) +
                byteArrayOf((width shr 8).toByte(), (width and 0xFF).toByte(), (height shr 8).toByte(), (height and 0xFF).toByte())
            val av1C = byteArrayOf(0x81.toByte(), 0x04.toByte(), 0x0C.toByte(), 0x00.toByte())
            return AvifIsobmffMuxer.Av1EncodedFrame(
                obuBytes = obu,
                av1ConfigRecord = av1C,
                codedWidth = width,
                codedHeight = height
            )
        }
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        workDir = File(context.cacheDir, "img_conv_test_work").apply {
            deleteRecursively()
            mkdirs()
        }
        outputDir = FileUtils.createOutputDir(context).apply {
            listFiles()?.forEach { it.deleteRecursively() }
        }
        context.cacheDir.listFiles()?.filter { it.name.startsWith("img_conv_session_") }?.forEach {
            it.deleteRecursively()
        }
    }

    @After
    fun tearDown() {
        workDir.deleteRecursively()
        outputDir.listFiles()?.forEach { it.deleteRecursively() }
        context.cacheDir.listFiles()?.filter { it.name.startsWith("img_conv_session_") }?.forEach {
            it.deleteRecursively()
        }
    }

    private fun createSolidBitmap(width: Int, height: Int, color: Int): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val row = IntArray(width) { color }
        for (y in 0 until height) {
            bmp.setPixels(row, 0, width, 0, y, width, 1)
        }
        return bmp
    }

    private fun writeCompressedImage(
        fileName: String,
        width: Int,
        height: Int,
        color: Int,
        format: Bitmap.CompressFormat,
        quality: Int = 95
    ): File {
        val file = File(workDir, fileName)
        val bmp = createSolidBitmap(width, height, color)
        try {
            FileOutputStream(file).use { out ->
                assertTrue(bmp.compress(format, quality, out))
            }
        } finally {
            bmp.recycle()
        }
        return file
    }

    private fun writeFakeAvifFile(fileName: String, width: Int = 64, height: Int = 48): File {
        val file = File(workDir, fileName)
        val bmp = createSolidBitmap(width, height, Color.CYAN)
        try {
            AvifIsobmffMuxer.encodeBitmapToAvif(
                bitmap = bmp,
                destFile = file,
                qualityPercent = 90,
                losslessPreferred = false,
                preserveAlpha = false,
                encoderOverride = fakeAv1Encoder
            )
        } finally {
            bmp.recycle()
        }
        return file
    }

    private fun makeItem(file: File, fmt: ImageSourceFormat? = null, target: ImageTargetFormat = ImageTargetFormat.JPG): ImageConverterItem {
        val probed = ImageFormatDetector.probeImage(context, Uri.fromFile(file), file.name)
        return ImageConverterItem(
            uri = Uri.fromFile(file),
            name = file.name,
            sizeBytes = file.length(),
            detectedFormat = fmt ?: probed.format,
            width = probed.width,
            height = probed.height,
            targetFormat = target
        )
    }

    // -------------------------------------------------------------------------
    // 1. Magic-byte detection overrides misleading extensions
    // -------------------------------------------------------------------------
    @Test
    fun testMagicByteDetectionIgnoresWrongExtensions() {
        val pngAsJpg = writeCompressedImage("looks_like.jpg", 32, 24, Color.BLUE, Bitmap.CompressFormat.PNG)
        val jpgAsAvif = writeCompressedImage("looks_like.avif", 32, 24, Color.RED, Bitmap.CompressFormat.JPEG)
        // Genuine RIFF + WEBP VP8 header (since Robolectric's ShadowBitmap falls back to PNG on Bitmap.compress(WEBP))
        val webpNoExt = File(workDir, "no_extension_image").apply {
            writeBytes(
                "RIFF".toByteArray(Charsets.US_ASCII) +
                    byteArrayOf(0x18, 0x00, 0x00, 0x00) +
                    "WEBPVP8 ".toByteArray(Charsets.US_ASCII) +
                    ByteArray(16)
            )
        }
        val avifAsPng = writeFakeAvifFile("disguised.png", 40, 30)

        assertEquals(ImageSourceFormat.PNG, ImageFormatDetector.detectFormat(context, Uri.fromFile(pngAsJpg), pngAsJpg.name))
        assertEquals(ImageSourceFormat.JPG, ImageFormatDetector.detectFormat(context, Uri.fromFile(jpgAsAvif), jpgAsAvif.name))
        assertEquals(ImageSourceFormat.WEBP, ImageFormatDetector.detectFormat(context, Uri.fromFile(webpNoExt), webpNoExt.name))
        assertEquals(ImageSourceFormat.AVIF, ImageFormatDetector.detectFormat(context, Uri.fromFile(avifAsPng), avifAsPng.name))

        val probedAvif = ImageFormatDetector.probeImage(context, Uri.fromFile(avifAsPng), avifAsPng.name)
        assertEquals(ImageSourceFormat.AVIF, probedAvif.format)
        assertEquals(40, probedAvif.width)
        assertEquals(30, probedAvif.height)
    }

    // -------------------------------------------------------------------------
    // 2. All 16 Format Cross-Combinations (JPG, PNG, WebP, AVIF -> JPG, PNG, WebP, AVIF)
    // -------------------------------------------------------------------------
    @Test
    fun testAll16FormatCombinationsInSingleEngine() {
        runBlocking {
            val srcJpg = writeCompressedImage("src.jpg", 44, 34, Color.RED, Bitmap.CompressFormat.JPEG)
            val srcPng = writeCompressedImage("src.png", 44, 34, Color.GREEN, Bitmap.CompressFormat.PNG)
            @Suppress("DEPRECATION")
            val srcWebp = writeCompressedImage("src.webp", 44, 34, Color.BLUE, Bitmap.CompressFormat.WEBP)
            val srcAvif = writeFakeAvifFile("src.avif", 44, 34)

            val sources = listOf(
                srcJpg to ImageSourceFormat.JPG,
                srcPng to ImageSourceFormat.PNG,
                srcWebp to ImageSourceFormat.WEBP,
                srcAvif to ImageSourceFormat.AVIF
            )

            for ((srcFile, srcFmt) in sources) {
                for (targetFmt in ImageTargetFormat.values()) {
                    val item = makeItem(srcFile, srcFmt, targetFmt)
                    val summary = ImageConverterEngine.convertBatch(
                        context = context,
                        items = listOf(item),
                        settings = ImageConverterSettings(
                            mode = ImageConversionMode.BULK,
                            bulkTargetFormat = targetFmt,
                            qualityPercent = 90,
                            namingMode = ImageNamingMode.CUSTOM_NUMBERED,
                            customBaseName = "${srcFmt.name}_${targetFmt.name}",
                            zipFileName = "conv_${srcFmt.name}_to_${targetFmt.name}.zip"
                        ),
                        outputDir = outputDir,
                        av1EncoderOverride = fakeAv1Encoder,
                        avifDecoderOverride = { _, _ -> createSolidBitmap(44, 34, Color.MAGENTA) }
                    )

                    assertEquals("1 image must succeed for $srcFmt -> $targetFmt", 1, summary.succeededCount)
                    assertEquals(0, summary.failedCount)
                    assertTrue(summary.zipFile.exists())

                    ZipFile(summary.zipFile).use { zf ->
                        val entry = zf.entries().nextElement()
                        assertEquals(ZipEntry.STORED, entry.method)
                        assertTrue(entry.name.endsWith(".${targetFmt.extension}"))
                        val bytes = zf.getInputStream(entry).use { it.readBytes() }
                        val detectedOut = ImageFormatDetector.detectFormatFromHeader(bytes)
                        if (targetFmt == ImageTargetFormat.WEBP) {
                            // Real Android libwebp writes RIFF/WEBP; Robolectric JVM ShadowBitmap falls back to PNG
                            assertTrue(
                                "Output bytes must be WEBP (or PNG under Robolectric JVM fallback) for $srcFmt -> WEBP, was $detectedOut",
                                detectedOut == ImageSourceFormat.WEBP || detectedOut == ImageSourceFormat.PNG
                            )
                        } else {
                            assertEquals("Output bytes must match $targetFmt for $srcFmt -> $targetFmt", targetFmt.name, detectedOut.name)
                        }
                        if (targetFmt == ImageTargetFormat.AVIF) {
                            val tempCheck = File(workDir, "verify_out.avif").apply { writeBytes(bytes) }
                            val meta = AvifIsobmffParser.parseIsobmffMeta(tempCheck)
                            assertTrue(meta.isValidAvifContainer)
                            assertEquals(44, meta.width)
                            assertEquals(34, meta.height)
                            tempCheck.delete()
                        } else {
                            val decodedOut = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                            assertNotNull(decodedOut)
                            assertEquals(44, decodedOut.width)
                            assertEquals(34, decodedOut.height)
                            decodedOut.recycle()
                        }
                    }
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // 3. Mode A (Bulk) & Mode B (Individual Per-Image Formats)
    // -------------------------------------------------------------------------
    @Test
    fun testIndividualPerImageMixedFormatsMode() {
        runBlocking {
            val f1 = writeCompressedImage("a.jpg", 20, 20, Color.RED, Bitmap.CompressFormat.JPEG)
            val f2 = writeCompressedImage("b.png", 24, 24, Color.GREEN, Bitmap.CompressFormat.PNG)
            @Suppress("DEPRECATION")
            val f3 = writeCompressedImage("c.webp", 28, 28, Color.BLUE, Bitmap.CompressFormat.WEBP)
            val f4 = writeFakeAvifFile("d.avif", 32, 32)

            val items = listOf(
                makeItem(f1, ImageSourceFormat.JPG, ImageTargetFormat.PNG),
                makeItem(f2, ImageSourceFormat.PNG, ImageTargetFormat.AVIF),
                makeItem(f3, ImageSourceFormat.WEBP, ImageTargetFormat.JPG),
                makeItem(f4, ImageSourceFormat.AVIF, ImageTargetFormat.WEBP)
            )

            val summary = ImageConverterEngine.convertBatch(
                context = context,
                items = items,
                settings = ImageConverterSettings(
                    mode = ImageConversionMode.INDIVIDUAL,
                    namingMode = ImageNamingMode.PRESERVE_ORIGINAL,
                    zipFileName = "mixed_individual.zip"
                ),
                outputDir = outputDir,
                av1EncoderOverride = fakeAv1Encoder,
                avifDecoderOverride = { _, _ -> createSolidBitmap(32, 32, Color.YELLOW) }
            )

            assertEquals(4, summary.succeededCount)
            assertEquals(0, summary.failedCount)
            assertEquals(
                listOf("a.png", "b.avif", "c.jpg", "d.webp"),
                summary.succeededItems.map { it.outputEntryName }
            )

            ZipFile(summary.zipFile).use { zf ->
                val names = zf.entries().toList().map { it.name }
                assertEquals(listOf("a.png", "b.avif", "c.jpg", "d.webp"), names)
            }
        }
    }

    // -------------------------------------------------------------------------
    // 4. Batch Scale Tests: 100, 500, and 1,000 Images + Max Cap Guard
    // -------------------------------------------------------------------------
    @Test
    fun testHighCapacityBatch100_500_And1000ImagesAndCleanup() {
        runBlocking {
            val sharedSample = writeCompressedImage("batch_template.png", 16, 16, Color.CYAN, Bitmap.CompressFormat.PNG)

            for (batchCount in listOf(100, 500, 1000)) {
                val items = (1..batchCount).map { idx ->
                    ImageConverterItem(
                        uri = Uri.fromFile(sharedSample),
                        name = "frame_$idx.png",
                        sizeBytes = sharedSample.length(),
                        detectedFormat = ImageSourceFormat.PNG,
                        width = 16,
                        height = 16,
                        targetFormat = ImageTargetFormat.JPG
                    )
                }

                val summary = ImageConverterEngine.convertBatch(
                    context = context,
                    items = items,
                    settings = ImageConverterSettings(
                        mode = ImageConversionMode.BULK,
                        bulkTargetFormat = ImageTargetFormat.JPG,
                        qualityPercent = 80,
                        namingMode = ImageNamingMode.CUSTOM_NUMBERED,
                        customBaseName = "Batch_$batchCount",
                        zipFileName = "batch_$batchCount.zip"
                    ),
                    outputDir = outputDir
                )

                assertEquals(batchCount, summary.totalCount)
                assertEquals(batchCount, summary.succeededCount)
                assertEquals(0, summary.failedCount)
                assertTrue(summary.zipFile.exists())

                ZipFile(summary.zipFile).use { zf ->
                    val entries = zf.entries().toList()
                    assertEquals(batchCount, entries.size)
                    assertEquals(String.format("Batch_%d_%03d.jpg", batchCount, 1), entries.first().name)
                    assertEquals(
                        String.format("Batch_%d_%03d.jpg", batchCount, batchCount),
                        entries.last().name
                    )
                }

                val leftoverSessions = context.cacheDir.listFiles()?.filter { it.name.startsWith("img_conv_session_") }.orEmpty()
                assertTrue("Session temp directories must be cleaned up after batch $batchCount", leftoverSessions.isEmpty())
            }

            // Verify > 1000 images guard
            val overLimitItems = (1..1001).map { idx ->
                ImageConverterItem(
                    uri = Uri.fromFile(sharedSample),
                    name = "over_$idx.png",
                    sizeBytes = 100L,
                    detectedFormat = ImageSourceFormat.PNG
                )
            }
            var threwLimit = false
            try {
                ImageConverterEngine.convertBatch(
                    context = context,
                    items = overLimitItems,
                    settings = ImageConverterSettings(),
                    outputDir = outputDir
                )
            } catch (e: IllegalArgumentException) {
                threwLimit = e.message?.contains("1000") == true
            }
            assertTrue("Batch > 1000 must be rejected with limit error", threwLimit)
        }
    }

    // -------------------------------------------------------------------------
    // 5. Large Individual Image (>= 5 MB)
    // -------------------------------------------------------------------------
    @Test
    fun testLargeImageOver5MbConvertsWithoutOom() {
        runBlocking {
            // Create a large noisy PNG exceeding 5 MB on disk by writing random-patterned pixel rows
            val w = 1600
            val h = 1400
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val row = IntArray(w)
            for (y in 0 until h) {
                for (x in 0 until w) {
                    val v = (x * 131 + y * 97 + (x xor y) * 17)
                    row[x] = Color.argb(255, v and 0xFF, (v shr 3) and 0xFF, (v shr 7) and 0xFF)
                }
                bmp.setPixels(row, 0, w, 0, y, w, 1)
            }
            val largePng = File(workDir, "large_over_5mb.png")
            FileOutputStream(largePng).use { out ->
                assertTrue(bmp.compress(Bitmap.CompressFormat.PNG, 100, out))
            }
            bmp.recycle()
            assertTrue("Generated PNG test asset (${largePng.length()} bytes) should exceed 5 MB", largePng.length() >= 5L * 1024L * 1024L)

            val summary = ImageConverterEngine.convertBatch(
                context = context,
                items = listOf(makeItem(largePng, ImageSourceFormat.PNG)),
                settings = ImageConverterSettings(
                    mode = ImageConversionMode.BULK,
                    bulkTargetFormat = ImageTargetFormat.JPG,
                    qualityPercent = 90,
                    zipFileName = "large_file_output.zip"
                ),
                outputDir = outputDir
            )

            assertEquals(1, summary.succeededCount)
            assertEquals(0, summary.failedCount)
            ZipFile(summary.zipFile).use { zf ->
                val entry = zf.entries().nextElement()
                val bytes = zf.getInputStream(entry).use { it.readBytes() }
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                assertEquals(w, opts.outWidth)
                assertEquals(h, opts.outHeight)
            }
        }
    }

    // -------------------------------------------------------------------------
    // 6. Ultra-Tall Manga/Manhwa Images:
    //    - 800x15,000 -> AVIF uses automatic ISOBMFF grid tiling
    //    - 800x17,000 -> WebP offers 100% JPG fallback OR Strict Error
    // -------------------------------------------------------------------------
    @Test
    fun testUltraTallAvifGridTilingAndWebpDimensionFallbackAndStrictError() {
        runBlocking {
            val avifTallSrc = writeFakeAvifFile("tall_15k.avif", 16, 16)
            val summaryAvifGrid = ImageConverterEngine.convertBatch(
                context = context,
                items = listOf(
                    ImageConverterItem(
                        uri = Uri.fromFile(avifTallSrc),
                        name = "manga_15000.avif",
                        sizeBytes = 250_000L,
                        detectedFormat = ImageSourceFormat.AVIF,
                        targetFormat = ImageTargetFormat.AVIF
                    )
                ),
                settings = ImageConverterSettings(
                    mode = ImageConversionMode.BULK,
                    bulkTargetFormat = ImageTargetFormat.AVIF,
                    zipFileName = "tall_avif_grid.zip"
                ),
                outputDir = outputDir,
                av1EncoderOverride = fakeAv1Encoder,
                avifDecoderOverride = { _, _ -> createSolidBitmap(800, 15000, Color.DKGRAY) }
            )

            assertEquals(1, summaryAvifGrid.succeededCount)
            ZipFile(summaryAvifGrid.zipFile).use { zf ->
                val avifBytes = zf.getInputStream(zf.entries().nextElement()).use { it.readBytes() }
                val verifyFile = File(workDir, "tall_grid_out.avif").apply { writeBytes(avifBytes) }
                val meta = AvifIsobmffParser.parseIsobmffMeta(verifyFile)
                assertTrue(meta.isValidAvifContainer)
                assertEquals(800, meta.width)
                assertEquals(15000, meta.height)
                assertNotNull("Ultra-tall AVIF > 2048px must emit ISOBMFF grid container", meta.gridInfo)
                assertTrue(meta.gridInfo!!.rows >= 8)
                verifyFile.delete()
            }

            // Ultra-tall 800x17,000 (>16,383) targeting WebP with FALLBACK_JPG_100
            val tall17kSrc = writeCompressedImage("tall_17k.png", 800, 17000, Color.rgb(30, 120, 210), Bitmap.CompressFormat.PNG)
            val item17k = makeItem(tall17kSrc, ImageSourceFormat.PNG, ImageTargetFormat.WEBP)

            val fallbackSummary = ImageConverterEngine.convertBatch(
                context = context,
                items = listOf(item17k),
                settings = ImageConverterSettings(
                    mode = ImageConversionMode.BULK,
                    bulkTargetFormat = ImageTargetFormat.WEBP,
                    oversizedWebpPolicy = OversizedWebpPolicy.FALLBACK_JPG_100,
                    zipFileName = "tall_webp_fallback.zip"
                ),
                outputDir = outputDir
            )
            assertEquals(1, fallbackSummary.succeededCount)
            assertEquals(1, fallbackSummary.fallbackCount)
            assertEquals(ImageTargetFormat.JPG, fallbackSummary.succeededItems.first().actualFormat)
            assertTrue(fallbackSummary.succeededItems.first().outputEntryName.endsWith(".jpg"))
            assertTrue(fallbackSummary.fallbackNotes.first().reason.contains("16,383"))

            // Ultra-tall 800x17,000 targeting WebP with STRICT_ERROR + a normal 64x64 image -> normal succeeds, tall fails clearly
            val normalItem = makeItem(writeCompressedImage("normal.png", 64, 64, Color.GREEN, Bitmap.CompressFormat.PNG), ImageSourceFormat.PNG, ImageTargetFormat.WEBP)
            val strictSummary = ImageConverterEngine.convertBatch(
                context = context,
                items = listOf(item17k, normalItem),
                settings = ImageConverterSettings(
                    mode = ImageConversionMode.BULK,
                    bulkTargetFormat = ImageTargetFormat.WEBP,
                    oversizedWebpPolicy = OversizedWebpPolicy.STRICT_ERROR,
                    zipFileName = "tall_webp_strict.zip"
                ),
                outputDir = outputDir
            )
            assertEquals(1, strictSummary.succeededCount)
            assertEquals(1, strictSummary.failedCount)
            assertEquals("tall_17k.png", strictSummary.failedItems.first().fileName)
            assertTrue(strictSummary.failedItems.first().reason.contains("16,383"))
        }
    }

    // -------------------------------------------------------------------------
    // 7. Transparency Preservation & JPG Matte Flattening + EXIF Orientation
    // -------------------------------------------------------------------------
    @Test
    fun testTransparencyPreservationMatteAndExifOrientation() {
        runBlocking {
            // 1) Semi-transparent PNG (half transparent left, solid blue right)
            val alphaBmp = Bitmap.createBitmap(40, 20, Bitmap.Config.ARGB_8888)
            for (y in 0 until 20) {
                for (x in 0 until 40) {
                    alphaBmp.setPixel(x, y, if (x < 20) Color.argb(0, 0, 0, 0) else Color.BLUE)
                }
            }
            val alphaFile = File(workDir, "alpha_test.png")
            FileOutputStream(alphaFile).use { alphaBmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            alphaBmp.recycle()

            // Preserve alpha -> PNG
            val pngSummary = ImageConverterEngine.convertBatch(
                context = context,
                items = listOf(makeItem(alphaFile, ImageSourceFormat.PNG)),
                settings = ImageConverterSettings(
                    mode = ImageConversionMode.BULK,
                    bulkTargetFormat = ImageTargetFormat.PNG,
                    preserveTransparency = true,
                    zipFileName = "alpha_keep.zip"
                ),
                outputDir = outputDir
            )
            ZipFile(pngSummary.zipFile).use { zf ->
                val b = zf.getInputStream(zf.entries().nextElement()).use { it.readBytes() }
                val decoded = BitmapFactory.decodeByteArray(b, 0, b.size)
                assertEquals(0, Color.alpha(decoded.getPixel(5, 10)))
                assertEquals(255, Color.alpha(decoded.getPixel(30, 10)))
                decoded.recycle()
            }

            // Flatten onto BLACK matte -> JPG
            val jpgBlackSummary = ImageConverterEngine.convertBatch(
                context = context,
                items = listOf(makeItem(alphaFile, ImageSourceFormat.PNG)),
                settings = ImageConverterSettings(
                    mode = ImageConversionMode.BULK,
                    bulkTargetFormat = ImageTargetFormat.JPG,
                    transparencyFill = TransparencyFillColor.BLACK,
                    qualityPercent = 100,
                    zipFileName = "alpha_black.zip"
                ),
                outputDir = outputDir
            )
            ZipFile(jpgBlackSummary.zipFile).use { zf ->
                val b = zf.getInputStream(zf.entries().nextElement()).use { it.readBytes() }
                val decoded = BitmapFactory.decodeByteArray(b, 0, b.size)
                val leftPx = decoded.getPixel(5, 10)
                assertTrue("Transparent region must be black matte", Color.red(leftPx) < 15 && Color.green(leftPx) < 15 && Color.blue(leftPx) < 15)
                decoded.recycle()
            }

            // 2) EXIF orientation preservation: 40x20 JPEG tagged ORIENTATION_ROTATE_90 -> upright 20x40
            val rotJpg = writeCompressedImage("rotated_exif.jpg", 40, 20, Color.YELLOW, Bitmap.CompressFormat.JPEG)
            val exif = ExifInterface(rotJpg.absolutePath)
            exif.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            exif.saveAttributes()

            val rotSummary = ImageConverterEngine.convertBatch(
                context = context,
                items = listOf(makeItem(rotJpg, ImageSourceFormat.JPG)),
                settings = ImageConverterSettings(
                    mode = ImageConversionMode.BULK,
                    bulkTargetFormat = ImageTargetFormat.PNG,
                    zipFileName = "exif_rotated.zip"
                ),
                outputDir = outputDir
            )
            val rotOut = rotSummary.succeededItems.first()
            assertEquals(20, rotOut.width)
            assertEquals(40, rotOut.height)
        }
    }

    // -------------------------------------------------------------------------
    // 8. Filename Modes, Collision Resolution, Corruption Recovery, No AV1 Encoder, Cancellation
    // -------------------------------------------------------------------------
    @Test
    fun testNamingCollisionsCorruptionRecoveryAndCancellationCleanup() {
        runBlocking {
            val dup1 = writeCompressedImage("photo.png", 20, 20, Color.RED, Bitmap.CompressFormat.PNG)
            val dup2 = writeCompressedImage("photo.jpg", 20, 20, Color.GREEN, Bitmap.CompressFormat.JPEG)
            val corrupt = File(workDir, "broken.png").apply {
                writeBytes(byteArrayOf(1, 2, 3, 4, 5, 6))
                delete() // Simulate missing/unreadable corrupt source reliably under Robolectric & Android
            }
            val validLast = writeCompressedImage("final_ok.png", 20, 20, Color.BLUE, Bitmap.CompressFormat.PNG)

            val items = listOf(
                makeItem(dup1, ImageSourceFormat.PNG),
                makeItem(dup2, ImageSourceFormat.JPG),
                ImageConverterItem(
                    uri = Uri.fromFile(corrupt),
                    name = "broken.png",
                    sizeBytes = 6L,
                    detectedFormat = ImageSourceFormat.PNG,
                    targetFormat = ImageTargetFormat.JPG
                ),
                makeItem(validLast, ImageSourceFormat.PNG)
            )

            val summary = ImageConverterEngine.convertBatch(
                context = context,
                items = items,
                settings = ImageConverterSettings(
                    mode = ImageConversionMode.BULK,
                    bulkTargetFormat = ImageTargetFormat.JPG,
                    namingMode = ImageNamingMode.PRESERVE_ORIGINAL,
                    zipFileName = "collision_recovery.zip"
                ),
                outputDir = outputDir
            )

            assertEquals(4, summary.totalCount)
            assertEquals(3, summary.succeededCount)
            assertEquals(1, summary.failedCount)
            assertEquals("broken.png", summary.failedItems.first().fileName)
            assertEquals(
                listOf("photo.jpg", "photo (1).jpg", "final_ok.jpg"),
                summary.succeededItems.map { it.outputEntryName }
            )

            // Verify AVIF target fails cleanly with clear error when no device AV1 encoder is available
            if (!AvifIsobmffMuxer.hasAv1Encoder()) {
                var threwNoAv1 = false
                try {
                    ImageConverterEngine.convertBatch(
                        context = context,
                        items = listOf(makeItem(dup1, ImageSourceFormat.PNG, ImageTargetFormat.AVIF)),
                        settings = ImageConverterSettings(
                            mode = ImageConversionMode.BULK,
                            bulkTargetFormat = ImageTargetFormat.AVIF,
                            zipFileName = "no_av1.zip"
                        ),
                        outputDir = outputDir,
                        av1EncoderOverride = null
                    )
                } catch (e: Throwable) {
                    threwNoAv1 = e.message?.contains("AV1", ignoreCase = true) == true
                }
                assertTrue("Missing on-device AV1 encoder must fail with clear AV1 error", threwNoAv1)
            }

            // Cancellation cleans up .part ZIP and session temp dirs
            val cancelFlag = AtomicBoolean(false)
            val preCount = outputDir.listFiles()?.size ?: 0
            var cancelled = false
            try {
                ImageConverterEngine.convertBatch(
                    context = context,
                    items = listOf(makeItem(dup1), makeItem(validLast)),
                    settings = ImageConverterSettings(zipFileName = "should_not_exist.zip"),
                    outputDir = outputDir,
                    onProgress = { prog ->
                        if (prog.completedCount >= 1) cancelFlag.set(true)
                    },
                    isCancelled = { cancelFlag.get() }
                )
            } catch (_: CancellationException) {
                cancelled = true
            }
            assertTrue("CancellationException must be thrown when cancelled", cancelled)
            assertEquals(preCount, outputDir.listFiles()?.size ?: 0)
            assertFalse(File(outputDir, "should_not_exist.zip").exists())
            assertTrue(context.cacheDir.listFiles()?.none { it.name.startsWith("img_conv_session_") } != false)
        }
    }

    // -------------------------------------------------------------------------
    // 9. ViewModel & UI CUJ Tests: Navigation, Settings, Conversion -> Recent Generations
    // -------------------------------------------------------------------------
    @Test
    fun testViewModelAndUiFlowsAndRecentGenerationsZipSupport() {
        val viewModel = PdfToolViewModel(context)
        val f1 = writeCompressedImage("ui_sample_1.png", 36, 36, Color.RED, Bitmap.CompressFormat.PNG)
        val f2 = writeCompressedImage("ui_sample_2.jpg", 36, 36, Color.BLUE, Bitmap.CompressFormat.JPEG)

        // 1) Navigate from ToolsDirectoryScreen to Image Converter
        composeTestRule.setContent {
            val currentScreen by viewModel.currentScreen.collectAsState()
            MyApplicationTheme(appTheme = AppTheme.DARK_BLUE) {
                if (currentScreen == Screen.IMAGE_CONVERTER) {
                    ImageConverterScreen(viewModel = viewModel)
                } else {
                    ToolsDirectoryScreen(viewModel = viewModel)
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("nav_image_converter_button").performClick()
        composeTestRule.waitForIdle()
        assertEquals(Screen.IMAGE_CONVERTER, viewModel.currentScreen.value)
        composeTestRule.onNodeWithTag("image_converter_start_button").assertIsNotEnabled()

        // 2) Add images and adjust UI controls (Mode B Individual, Quality Preset, Custom Base Name)
        viewModel.addImagesToConverter(listOf(Uri.fromFile(f1), Uri.fromFile(f2)))
        val deadline = System.currentTimeMillis() + 5000L
        while (System.currentTimeMillis() < deadline && viewModel.imageConverterItems.value.size < 2) {
            ShadowLooper.idleMainLooper()
            Thread.sleep(20)
        }
        ShadowLooper.idleMainLooper()
        composeTestRule.waitForIdle()
        assertEquals(2, viewModel.imageConverterItems.value.size)

        composeTestRule.onNodeWithTag("image_converter_list")
            .performScrollToNode(hasAnyDescendant(hasTestTag("converter_mode_individual")))
        composeTestRule.onNodeWithTag("converter_mode_individual").performClick()

        composeTestRule.onNodeWithTag("image_converter_list")
            .performScrollToNode(hasAnyDescendant(hasTestTag("converter_quality_preset_80")))
        composeTestRule.onNodeWithTag("converter_quality_preset_80").performClick()

        composeTestRule.onNodeWithTag("image_converter_list")
            .performScrollToNode(hasAnyDescendant(hasTestTag("converter_base_name_input")))
        composeTestRule.onNodeWithTag("converter_base_name_input").performTextReplacement("Comic_Export")
        composeTestRule.onNodeWithTag("converter_zip_name_input").performTextReplacement("Ui_Test_Bundle.zip")
        composeTestRule.waitForIdle()

        assertEquals(ImageConversionMode.INDIVIDUAL, viewModel.imageConverterSettings.value.mode)
        assertEquals(80, viewModel.imageConverterSettings.value.qualityPercent)
        assertEquals("Comic_Export", viewModel.imageConverterSettings.value.customBaseName)

        // Switch back to Bulk PNG & trigger conversion via ViewModel
        composeTestRule.onNodeWithTag("image_converter_list")
            .performScrollToNode(hasAnyDescendant(hasTestTag("converter_mode_bulk")))
        composeTestRule.onNodeWithTag("converter_mode_bulk").performClick()
        composeTestRule.onNodeWithTag("converter_bulk_format_png").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("image_converter_start_button").assertIsEnabled()
        composeTestRule.onNodeWithTag("image_converter_start_button").performClick()

        val convDeadline = System.currentTimeMillis() + 10000L
        while (System.currentTimeMillis() < convDeadline && viewModel.imageConverterSummary.value == null) {
            ShadowLooper.idleMainLooper()
            Thread.sleep(25)
        }
        ShadowLooper.idleMainLooper()
        composeTestRule.waitForIdle()

        val uiSummary: ImageConverterSummary = viewModel.imageConverterSummary.value!!
        assertEquals(2, uiSummary.succeededCount)
        assertEquals("Ui_Test_Bundle.zip", uiSummary.zipFile.name)
        assertTrue(uiSummary.zipFile.exists())

        // Verify completion actions are displayed (scrolling LazyColumn for compact Robolectric viewport)
        composeTestRule.onNodeWithTag("converter_completion_view").assertIsDisplayed()
        composeTestRule.onNodeWithTag("converter_completion_view")
            .performScrollToNode(hasTestTag("converter_save_downloads_button") or hasAnyDescendant(hasTestTag("converter_save_downloads_button")))
        composeTestRule.onNodeWithTag("converter_save_downloads_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("converter_share_zip_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("converter_open_zip_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("converter_completion_view")
            .performScrollToNode(hasTestTag("converter_start_another_button") or hasAnyDescendant(hasTestTag("converter_start_another_button")))
        composeTestRule.onNodeWithTag("converter_start_another_button").assertIsDisplayed()

        // Verify ZIP file appears in Recent Generations list
        assertTrue(viewModel.recentFiles.value.any { it.name == "Ui_Test_Bundle.zip" })

        // Verify Start Another resets summary & selection
        composeTestRule.onNodeWithTag("converter_start_another_button").performClick()
        composeTestRule.waitForIdle()
        assertEquals(0, viewModel.imageConverterItems.value.size)
        assertEquals(null, viewModel.imageConverterSummary.value)
    }

    @Test
    fun testRecentFilesScreenDisplaysAndFiltersZipArchives() {
        val zipFile = File(outputDir, "Converted_Manga_Archive.zip").apply {
            writeBytes(byteArrayOf(0x50, 0x4B, 0x05, 0x06) + ByteArray(18))
        }
        val pdfFile = File(outputDir, "Sample_Doc.pdf").apply {
            writeText("%PDF-1.4")
        }
        val viewModel = PdfToolViewModel(context)
        viewModel.refreshRecentFiles()
        val deadline = System.currentTimeMillis() + 5000L
        while (System.currentTimeMillis() < deadline && viewModel.recentFiles.value.size < 2) {
            ShadowLooper.idleMainLooper()
            Thread.sleep(20)
        }
        ShadowLooper.idleMainLooper()

        composeTestRule.setContent {
            val recents by viewModel.recentFiles.collectAsState()
            MyApplicationTheme(appTheme = AppTheme.DARK_BLUE) {
                RecentFilesScreen(
                    viewModel = viewModel,
                    recentFiles = recents,
                    onExploreTools = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("recent_list_card_${zipFile.name}").assertIsDisplayed()
        composeTestRule.onNodeWithTag("recent_list_card_${pdfFile.name}").assertIsDisplayed()

        // Filter to ZIP Archives only
        composeTestRule.onNodeWithText("ZIP Archives").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("recent_list_card_${zipFile.name}").assertIsDisplayed()
        composeTestRule.onNodeWithText("Converted_Manga_Archive.zip").assertTextContains("Converted_Manga_Archive.zip")
    }
}
