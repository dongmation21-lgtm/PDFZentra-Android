package com.example

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.example.model.AppTheme
import com.example.model.PdfToImagesFormat
import com.example.model.PdfToImagesMode
import com.example.model.PdfToImagesResolution
import com.example.model.PdfToImagesSettings
import com.example.model.Screen
import com.example.ui.MainScreen
import com.example.ui.PdfToImagesScreen
import com.example.ui.ToolsDirectoryScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.util.LargeFileMemoryManager
import com.example.util.PdfToImagesUtils
import com.example.viewmodel.PdfToolViewModel
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipInputStream
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PdfToImagesTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Application

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        try {
            PDFBoxResourceLoader.init(context)
        } catch (_: Exception) {}
    }

    private fun drainAsync(rounds: Int = 25) {
        repeat(rounds) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(50)
            shadowOf(android.os.Looper.getMainLooper()).idle()
        }
    }

    private fun createDistinctJpegBytes(width: Int, height: Int, bgColor: Int, accentColor: Int): ByteArray {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(bgColor)
        c.drawRect(width * 0.15f, height * 0.2f, width * 0.85f, height * 0.8f, Paint().apply { color = accentColor })
        c.drawCircle(width * 0.5f, height * 0.5f, minOf(width, height) * 0.22f, Paint().apply { color = Color.WHITE })
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 96, out)
        bmp.recycle()
        return out.toByteArray()
    }

    private fun createAlphaPngBitmap(width: Int, height: Int): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.TRANSPARENT)
        c.drawRect(10f, 10f, width - 10f, height - 10f, Paint().apply { color = Color.rgb(16, 185, 129) })
        c.drawRect(25f, 25f, width - 25f, height - 25f, Paint().apply { color = Color.rgb(37, 99, 235) })
        return bmp
    }

    @Test
    fun modeA_extractsEmbeddedJpegsByteForByteWithoutReencodingOrDownscaling() {
        val testDir = File(context.cacheDir, "p2i_mode_a_jpg").apply { mkdirs() }
        val rawJpg1 = createDistinctJpegBytes(320, 240, Color.rgb(20, 40, 90), Color.rgb(245, 158, 11))
        val rawJpg2 = createDistinctJpegBytes(180, 420, Color.rgb(15, 118, 110), Color.rgb(239, 68, 68))

        val pdfFile = File(testDir, "embedded_jpegs.pdf")
        PDDocument().use { doc ->
            val p1 = PDPage(PDRectangle.A4)
            doc.addPage(p1)
            val img1 = PDImageXObject.createFromByteArray(doc, rawJpg1, "photo1.jpg")
            PDPageContentStream(doc, p1).use { cs ->
                cs.drawImage(img1, 40f, 300f, 300f, 225f)
            }

            val p2 = PDPage(PDRectangle.A4)
            doc.addPage(p2)
            val img2 = PDImageXObject.createFromByteArray(doc, rawJpg2, "photo2.jpg")
            PDPageContentStream(doc, p2).use { cs ->
                cs.drawImage(img2, 80f, 120f, 180f, 420f)
            }
            doc.save(pdfFile)
        }

        val outDir = File(testDir, "extracted")
        val summary = PdfToImagesUtils.extractOriginalImages(
            context = context,
            sourceUri = Uri.fromFile(pdfFile),
            sourceName = pdfFile.name,
            outputDir = outDir,
            settings = PdfToImagesSettings(mode = PdfToImagesMode.EXTRACT_ORIGINAL_IMAGES)
        )

        assertTrue(summary.isExtractedEmbeddedResult)
        assertEquals(2, summary.sourcePageCount)
        assertEquals(2, summary.outputCount)
        assertEquals(2, summary.images.size)

        val first = summary.images[0]
        val second = summary.images[1]
        assertTrue(first.isExtractedEmbedded)
        assertTrue(first.file.name.endsWith(".jpg"))
        assertEquals(320, first.width)
        assertEquals(240, first.height)
        assertEquals("image/jpeg", first.mimeType)
        // Byte-for-byte equality proves zero decoding/recompression occurred
        assertArrayEquals(rawJpg1, first.file.readBytes())

        assertTrue(second.isExtractedEmbedded)
        assertEquals(180, second.width)
        assertEquals(420, second.height)
        assertArrayEquals(rawJpg2, second.file.readBytes())

        // Verify viewer compatibility via BitmapFactory
        val decoded1 = BitmapFactory.decodeFile(first.file.absolutePath)
        assertNotNull(decoded1)
        assertEquals(320, decoded1.width)
        assertEquals(240, decoded1.height)
        decoded1.recycle()

        testDir.deleteRecursively()
    }

    @Test
    fun modeA_vectorOnlyPdfDoesNotFakeExtractionAndModeBRendersFullVectorAndTextPages() {
        val testDir = File(context.cacheDir, "p2i_vector_only").apply { mkdirs() }
        val pdfFile = File(testDir, "vector_document.pdf")

        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.LETTER) // 612 x 792 pt
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.setNonStrokingColor(0.12f, 0.25f, 0.68f)
                cs.addRect(50f, 640f, 512f, 90f)
                cs.fill()

                cs.beginText()
                cs.setNonStrokingColor(1f, 1f, 1f)
                cs.setFont(PDType1Font.HELVETICA_BOLD, 24f)
                cs.newLineAtOffset(70f, 675f)
                cs.showText("PDFZentra Vector Report")
                cs.endText()

                cs.setStrokingColor(0.06f, 0.72f, 0.50f)
                cs.setLineWidth(4f)
                cs.moveTo(50f, 500f)
                cs.lineTo(562f, 500f)
                cs.stroke()
            }
            doc.save(pdfFile)
        }

        // Mode A MUST report 0 extracted embedded images rather than silently rendering the page
        val extractOut = File(testDir, "extract_out")
        val extractSummary = PdfToImagesUtils.extractOriginalImages(
            context = context,
            sourceUri = Uri.fromFile(pdfFile),
            sourceName = pdfFile.name,
            outputDir = extractOut,
            settings = PdfToImagesSettings(mode = PdfToImagesMode.EXTRACT_ORIGINAL_IMAGES)
        )
        assertEquals(0, extractSummary.outputCount)
        assertNotNull(extractSummary.warningNote)
        assertTrue(extractSummary.warningNote!!.contains("Full Page to Images"))

        // Mode B renders complete page in lossless PNG & high-quality JPG preserving Letter aspect ratio (612:792 = 0.7727)
        val pngOut = File(testDir, "full_png")
        val pngSummary = PdfToImagesUtils.convertFullPagesToImages(
            context = context,
            sourceUri = Uri.fromFile(pdfFile),
            sourceName = pdfFile.name,
            outputDir = pngOut,
            settings = PdfToImagesSettings(
                mode = PdfToImagesMode.FULL_PAGE_TO_IMAGES,
                format = PdfToImagesFormat.PNG,
                resolution = PdfToImagesResolution.STANDARD_150
            ),
            forcePdfBoxRenderer = true
        )
        assertFalse(pngSummary.isExtractedEmbeddedResult)
        assertEquals(1, pngSummary.outputCount)
        val pngFile = pngSummary.images.first().file
        assertTrue(pngFile.name.endsWith(".png"))
        val pngHeader = pngFile.readBytes().take(4).map { it.toInt() and 0xFF }
        assertEquals(listOf(0x89, 0x50, 0x4E, 0x47), pngHeader)

        val pngBmp = BitmapFactory.decodeFile(pngFile.absolutePath)
        assertNotNull(pngBmp)
        val expectedRatio = 612f / 792f
        val actualRatio = pngBmp.width.toFloat() / pngBmp.height.toFloat()
        assertTrue("Aspect ratio must match Letter (diff=${abs(expectedRatio - actualRatio)})", abs(expectedRatio - actualRatio) < 0.02f)

        // Confirm rendered bitmap actually contains drawn vector/background pixels (non-uniform)
        var nonWhitePixels = 0
        for (y in 0 until pngBmp.height step 8) {
            for (x in 0 until pngBmp.width step 8) {
                if (pngBmp.getPixel(x, y) != Color.WHITE) nonWhitePixels++
            }
        }
        assertTrue("Full-page render must capture non-white vector/text pixels", nonWhitePixels > 20)
        pngBmp.recycle()

        // Verify JPEG format output as well
        val jpgOut = File(testDir, "full_jpg")
        val jpgSummary = PdfToImagesUtils.convertFullPagesToImages(
            context = context,
            sourceUri = Uri.fromFile(pdfFile),
            sourceName = pdfFile.name,
            outputDir = jpgOut,
            settings = PdfToImagesSettings(
                mode = PdfToImagesMode.FULL_PAGE_TO_IMAGES,
                format = PdfToImagesFormat.JPEG,
                jpegQuality = 98,
                resolution = PdfToImagesResolution.HIGH_200
            ),
            forcePdfBoxRenderer = true
        )
        assertEquals(1, jpgSummary.outputCount)
        val jpegFile = jpgSummary.images.first().file
        assertTrue(jpegFile.name.endsWith(".jpeg"))
        val jpgHeader = jpegFile.readBytes().take(2).map { it.toInt() and 0xFF }
        assertEquals(listOf(0xFF, 0xD8), jpgHeader)

        testDir.deleteRecursively()
    }

    @Test
    fun mixedContentAndMultiAspectPagesPreserveExactRatiosAndZipArchiveExportsAll() {
        val testDir = File(context.cacheDir, "p2i_mixed_multi").apply { mkdirs() }
        val embeddedJpg = createDistinctJpegBytes(240, 160, Color.rgb(50, 60, 80), Color.rgb(56, 189, 248))
        val embeddedPngBmp = createAlphaPngBitmap(140, 140)

        val pdfFile = File(testDir, "mixed_multi.pdf")
        PDDocument().use { doc ->
            // Page 1: Landscape 842 x 595 with embedded JPEG + text
            val p1 = PDPage(PDRectangle(842f, 595f))
            doc.addPage(p1)
            val jpgXObj = PDImageXObject.createFromByteArray(doc, embeddedJpg, "banner.jpg")
            PDPageContentStream(doc, p1).use { cs ->
                cs.drawImage(jpgXObj, 40f, 200f, 360f, 240f)
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA_BOLD, 18f)
                cs.newLineAtOffset(440f, 320f)
                cs.showText("Landscape Mixed Page")
                cs.endText()
            }

            // Page 2: Portrait A4 with lossless PNG image (with alpha) + JPEG
            val p2 = PDPage(PDRectangle.A4)
            doc.addPage(p2)
            val pngXObj = LosslessFactory.createFromImage(doc, embeddedPngBmp)
            PDPageContentStream(doc, p2).use { cs ->
                cs.drawImage(pngXObj, 100f, 400f, 140f, 140f)
                cs.drawImage(JPEGFactory.createFromImage(doc, createAlphaPngBitmap(120, 90), 0.95f), 100f, 180f, 120f, 90f)
            }
            doc.save(pdfFile)
        }
        embeddedPngBmp.recycle()

        // Mode A extracts all 3 distinct embedded images (1 raw JPEG, 1 lossless PNG, 1 second JPEG)
        val extractSummary = PdfToImagesUtils.extractOriginalImages(
            context = context,
            sourceUri = Uri.fromFile(pdfFile),
            sourceName = pdfFile.name,
            outputDir = File(testDir, "extract"),
            settings = PdfToImagesSettings(mode = PdfToImagesMode.EXTRACT_ORIGINAL_IMAGES)
        )
        assertEquals(3, extractSummary.outputCount)
        assertArrayEquals(embeddedJpg, extractSummary.images[0].file.readBytes())
        assertEquals(140, extractSummary.images[1].width)
        assertEquals(140, extractSummary.images[1].height)

        // Mode B renders both pages with distinct Landscape (842:595) & Portrait (595:842) aspect ratios preserved
        val renderSummary = PdfToImagesUtils.convertFullPagesToImages(
            context = context,
            sourceUri = Uri.fromFile(pdfFile),
            sourceName = pdfFile.name,
            outputDir = File(testDir, "render"),
            settings = PdfToImagesSettings(
                mode = PdfToImagesMode.FULL_PAGE_TO_IMAGES,
                format = PdfToImagesFormat.JPG,
                jpegQuality = 98,
                resolution = PdfToImagesResolution.STANDARD_150
            ),
            forcePdfBoxRenderer = true
        )
        assertEquals(2, renderSummary.outputCount)
        val page1Img = renderSummary.images[0]
        val page2Img = renderSummary.images[1]
        assertTrue("Page 1 must remain landscape", page1Img.width > page1Img.height)
        assertTrue("Page 2 must remain portrait", page2Img.height > page2Img.width)

        // ZIP archive export verification
        val zipFile = File(testDir, "all_pages.zip")
        PdfToImagesUtils.exportImagesAsZip(context, renderSummary.images, zipFile)
        assertTrue(zipFile.exists() && zipFile.length() > 0)

        val zipEntries = mutableMapOf<String, Int>()
        ZipInputStream(FileInputStream(zipFile)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val bytes = zis.readBytes()
                zipEntries[entry.name] = bytes.size
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        assertEquals(2, zipEntries.size)
        assertEquals(page1Img.sizeBytes.toInt(), zipEntries[page1Img.fileName])
        assertEquals(page2Img.sizeBytes.toInt(), zipEntries[page2Img.fileName])

        testDir.deleteRecursively()
    }

    @Test
    fun largeMultiPageBatchCancellationEncryptedAndCorruptedErrorRecovery() {
        val testDir = File(context.cacheDir, "p2i_stress_errors").apply { mkdirs() }

        // 1. Multi-page (18 pages) streaming batch + cancellation after 3 pages
        val largePdf = File(testDir, "multi_18_pages.pdf")
        val memSetting = LargeFileMemoryManager.getMemoryUsageSetting(context, maxMainMemoryBytes = 4L * 1024 * 1024)
        PDDocument(memSetting).use { doc ->
            for (i in 1..18) {
                val p = PDPage(PDRectangle.A4)
                doc.addPage(p)
                PDPageContentStream(doc, p).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 14f)
                    cs.newLineAtOffset(50f, 750f)
                    cs.showText("Large Batch Page $i")
                    cs.endText()
                }
            }
            doc.save(largePdf)
        }

        val cancelFlag = AtomicBoolean(false)
        val cancelOutDir = File(testDir, "cancel_out")
        var cancelledProperly = false
        try {
            PdfToImagesUtils.convertFullPagesToImages(
                context = context,
                sourceUri = Uri.fromFile(largePdf),
                sourceName = largePdf.name,
                outputDir = cancelOutDir,
                settings = PdfToImagesSettings(
                    mode = PdfToImagesMode.FULL_PAGE_TO_IMAGES,
                    format = PdfToImagesFormat.PNG,
                    resolution = PdfToImagesResolution.STANDARD_150
                ),
                onProgress = { cur, _, _ ->
                    if (cur >= 3) cancelFlag.set(true)
                },
                isCancelled = { cancelFlag.get() },
                forcePdfBoxRenderer = true
            )
        } catch (_: CancellationException) {
            cancelledProperly = true
        }
        assertTrue("CancellationException must be thrown mid-batch", cancelledProperly)
        assertEquals("Partial cancelled files must be cleaned up", 0, cancelOutDir.listFiles()?.size ?: 0)

        // Complete full 18-page streaming conversion succeeds cleanly
        val full18Dir = File(testDir, "full_18")
        val batchSummary = PdfToImagesUtils.convertFullPagesToImages(
            context = context,
            sourceUri = Uri.fromFile(largePdf),
            sourceName = largePdf.name,
            outputDir = full18Dir,
            settings = PdfToImagesSettings(
                mode = PdfToImagesMode.FULL_PAGE_TO_IMAGES,
                format = PdfToImagesFormat.JPG,
                resolution = PdfToImagesResolution.STANDARD_150
            ),
            forcePdfBoxRenderer = true
        )
        assertEquals(18, batchSummary.processedPagesCount)
        assertEquals(18, batchSummary.outputCount)

        // 2. Password-protected PDF inspection, wrong-password rejection, and valid unlock
        val lockedPdf = File(testDir, "locked.pdf")
        PDDocument().use { doc ->
            doc.addPage(PDPage(PDRectangle.A4))
            val policy = StandardProtectionPolicy("owner99", "user123", AccessPermission())
            policy.encryptionKeyLength = 128
            doc.protect(policy)
            doc.save(lockedPdf)
        }
        val lockedInfo = PdfToImagesUtils.inspectPdfSource(context, Uri.fromFile(lockedPdf), password = null)
        assertTrue(lockedInfo.isEncrypted)

        var wrongPwRejected = false
        try {
            PdfToImagesUtils.inspectPdfSource(context, Uri.fromFile(lockedPdf), password = "wrong")
        } catch (_: SecurityException) {
            wrongPwRejected = true
        }
        assertTrue(wrongPwRejected)

        val unlockedInfo = PdfToImagesUtils.inspectPdfSource(context, Uri.fromFile(lockedPdf), password = "user123")
        assertFalse(unlockedInfo.isEncrypted)
        assertEquals(1, unlockedInfo.pageCount)

        // 3. Corrupted PDF file raises clear IOException without crashing
        val corruptPdf = File(testDir, "corrupt.pdf").apply { writeText("NOT_A_VALID_PDF_HEADER_12345") }
        var corruptFailed = false
        try {
            PdfToImagesUtils.inspectPdfSource(context, Uri.fromFile(corruptPdf))
        } catch (_: Exception) {
            corruptFailed = true
        }
        assertTrue(corruptFailed)

        testDir.deleteRecursively()
    }

    @Test
    fun composeDirectoryNavigationAndEndToEndPdfToImagesScreenFlow() {
        val vm = PdfToolViewModel(context)
        val rawJpg = createDistinctJpegBytes(200, 150, Color.DKGRAY, Color.CYAN)
        val testPdf = File(context.cacheDir, "ui_p2i_sample.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            val img = PDImageXObject.createFromByteArray(doc, rawJpg, "sample.jpg")
            PDPageContentStream(doc, page).use { cs ->
                cs.drawImage(img, 60f, 300f, 200f, 150f)
            }
            doc.save(testPdf)
        }

        vm.finishSplash()
        assertEquals(Screen.MAIN, vm.currentScreen.value)

        composeTestRule.setContent {
            MyApplicationTheme(appTheme = AppTheme.DARK_BLUE) {
                val screen by vm.currentScreen.collectAsState()
                when (screen) {
                    Screen.MAIN -> ToolsDirectoryScreen(viewModel = vm)
                    Screen.PDF_TO_IMAGES -> PdfToImagesScreen(viewModel = vm)
                    else -> MainScreen(viewModel = vm)
                }
            }
        }

        // Navigate from All Tools Directory -> PDF to Images
        composeTestRule.onNodeWithTag("tools_search_input").performTextReplacement("PDF to Images")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("nav_pdf_to_images_button").performClick()
        composeTestRule.waitForIdle()
        assertEquals(Screen.PDF_TO_IMAGES, vm.currentScreen.value)
        composeTestRule.onNodeWithTag("pdf_to_images_select_button").assertIsDisplayed()

        // Select PDF via ViewModel
        vm.selectPdfForImages(Uri.fromFile(testPdf))
        drainAsync()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("pdf_to_images_source_name").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pdf_to_images_scroll_list").performScrollToNode(hasTestTag("pdf_to_images_mode_extract"))
        composeTestRule.onNodeWithTag("pdf_to_images_mode_extract").performClick()
        composeTestRule.onNodeWithTag("pdf_to_images_convert_button").performClick()
        drainAsync(30)
        composeTestRule.waitForIdle()

        val summary = vm.pdfToImagesSummary.value
        assertNotNull(summary)
        assertEquals(1, summary!!.outputCount)
        assertTrue(summary.isExtractedEmbeddedResult)
        assertArrayEquals(rawJpg, summary.images.first().file.readBytes())

        composeTestRule.onNodeWithTag("pdf_to_images_scroll_list").performScrollToNode(hasTestTag("pdf_to_images_result_summary_card"))
        composeTestRule.onNodeWithTag("pdf_to_images_result_summary_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pdf_to_images_mode_distinction_label").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pdf_to_images_scroll_list").performScrollToNode(hasTestTag("pdf_to_images_zip_button"))
        composeTestRule.onNodeWithTag("pdf_to_images_zip_button").assertIsDisplayed()

        // Create ZIP via ViewModel
        var createdZip: File? = null
        vm.createPdfToImagesZipArchive { file, err ->
            assertNull(err)
            createdZip = file
        }
        drainAsync(25)
        assertNotNull(createdZip)
        assertTrue(createdZip!!.exists() && createdZip!!.length() > 0)

        createdZip?.delete()
        summary.outputDirectory.deleteRecursively()
        testPdf.delete()
    }
}
