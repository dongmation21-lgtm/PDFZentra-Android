package com.example

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.model.ClickableImageItem
import com.example.model.EditorElement
import com.example.model.EditorElementType
import com.example.model.EditorPageItem
import com.example.model.EditorShapeType
import com.example.model.EditorTool
import com.example.model.HyperlinkToolMode
import com.example.model.ImageItem
import com.example.model.ImageToPdfMode
import com.example.model.ImageToPdfPageSize
import com.example.model.PdfCompressionLevel
import com.example.model.PdfHyperlink
import com.example.model.PdfItem
import com.example.model.PointF2D
import com.example.model.QuadPoints
import com.example.model.ScanCornerPoint
import com.example.model.ScanEnhancementMode
import com.example.model.ScannedPageItem
import com.example.model.WordConversionMode
import com.example.model.WordConverterItem
import com.example.util.DocumentScannerUtils
import com.example.util.FileUtils
import com.example.util.ImageDecoderUtils
import com.example.util.PdfUtils
import com.example.util.StreamingPdfWriter
import com.example.util.ThumbnailManager
import com.example.util.WordConverterUtils
import com.example.viewmodel.PdfToolViewModel
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionURI
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PdfToolLogicTest {

    private lateinit var context: Application

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        try {
            PDFBoxResourceLoader.init(context)
        } catch (ignored: Exception) {
        }
    }

    private fun createSampleImageFile(name: String, width: Int, height: Int): File {
        val file = File(context.cacheDir, name)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.BLUE)
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
        }
        bitmap.recycle()
        return file
    }

    @Test
    fun testAppName() {
        val appName = context.getString(R.string.app_name)
        assertEquals("PDFZentra", appName)
    }

    @Test
    fun testImageToPdfWithDifferentAspectRatios() {
        val img1 = createSampleImageFile("portrait.jpg", 1080, 1920)
        val img2 = createSampleImageFile("landscape.jpg", 1920, 1080)
        val img3 = createSampleImageFile("square.jpg", 1000, 1000)

        val imageItems = listOf(
            ImageItem(uri = Uri.fromFile(img1), name = "portrait.jpg", sizeBytes = img1.length(), mimeType = "image/jpeg", width = 1080, height = 1920),
            ImageItem(uri = Uri.fromFile(img2), name = "landscape.jpg", sizeBytes = img2.length(), mimeType = "image/jpeg", width = 1920, height = 1080),
            ImageItem(uri = Uri.fromFile(img3), name = "square.jpg", sizeBytes = img3.length(), mimeType = "image/jpeg", width = 1000, height = 1000)
        )

        val outputFile = File(context.cacheDir, "test_output_original.pdf")
        PdfUtils.convertImagesToPdf(
            context = context,
            images = imageItems,
            destFile = outputFile,
            mode = ImageToPdfMode.ORIGINAL_NO_COMPRESSION,
            onProgress = { _, _, _ -> },
            isCancelled = { false }
        )

        assertTrue(outputFile.exists())
        assertTrue(outputFile.length() > 0)

        PDDocument.load(outputFile).use { doc ->
            assertEquals(3, doc.numberOfPages)
            val p1 = doc.getPage(0).mediaBox
            assertEquals(1080f, p1.width, 1f)
            assertEquals(1920f, p1.height, 1f)

            val p2 = doc.getPage(1).mediaBox
            assertEquals(1920f, p2.width, 1f)
            assertEquals(1080f, p2.height, 1f)

            val p3 = doc.getPage(2).mediaBox
            assertEquals(1000f, p3.width, 1f)
            assertEquals(1000f, p3.height, 1f)
        }

        outputFile.delete()
        img1.delete()
        img2.delete()
        img3.delete()
    }

    @Test
    fun testMangaManhwaMixedCollection_ConsistentPageDimensions() {
        // Create mixed manga collection:
        // Page 1: Standard manga portrait page (1200 x 1800)
        // Page 2: Double-page landscape spread (2400 x 1800)
        // Page 3: Very tall vertical manhwa strip (1200 x 7200)
        // Page 4: Another tall manhwa strip (1200 x 9600)
        val m1 = createSampleImageFile("manga_p1.jpg", 1200, 1800)
        val m2 = createSampleImageFile("manga_p2_spread.jpg", 2400, 1800)
        val m3 = createSampleImageFile("manhwa_strip_1.jpg", 1200, 7200)
        val m4 = createSampleImageFile("manhwa_strip_2.jpg", 1200, 9600)

        val imageItems = listOf(
            ImageItem(uri = Uri.fromFile(m1), name = "manga_p1.jpg", sizeBytes = m1.length(), mimeType = "image/jpeg", width = 1200, height = 1800),
            ImageItem(uri = Uri.fromFile(m2), name = "manga_p2_spread.jpg", sizeBytes = m2.length(), mimeType = "image/jpeg", width = 2400, height = 1800),
            ImageItem(uri = Uri.fromFile(m3), name = "manhwa_strip_1.jpg", sizeBytes = m3.length(), mimeType = "image/jpeg", width = 1200, height = 7200),
            ImageItem(uri = Uri.fromFile(m4), name = "manhwa_strip_2.jpg", sizeBytes = m4.length(), mimeType = "image/jpeg", width = 1200, height = 9600)
        )

        // 1. Test in COMPRESSED mode (75% default quality)
        val compressedOutput = File(context.cacheDir, "test_manga_compressed.pdf")
        PdfUtils.convertImagesToPdf(
            context = context,
            images = imageItems,
            destFile = compressedOutput,
            mode = ImageToPdfMode.COMPRESSED,
            compressionQuality = 75,
            pageSize = ImageToPdfPageSize.ORIGINAL_DIMENSIONS
        )

        assertTrue(compressedOutput.exists())
        PDDocument.load(compressedOutput).use { doc ->
            assertEquals(4, doc.numberOfPages)

            val p1 = doc.getPage(0).mediaBox
            assertEquals(1200f, p1.width, 1f)
            assertEquals(1800f, p1.height, 1f)

            val p2 = doc.getPage(1).mediaBox
            assertEquals(2400f, p2.width, 1f)
            assertEquals(1800f, p2.height, 1f)

            val p3 = doc.getPage(2).mediaBox
            assertEquals(1200f, p3.width, 1f)
            assertEquals(7200f, p3.height, 1f)

            val p4 = doc.getPage(3).mediaBox
            assertEquals(1200f, p4.width, 1f)
            assertEquals(9600f, p4.height, 1f)

            // Verify consistent panel widths: Pages 1, 3, and 4 must all have identical width
            assertEquals(p1.width, p3.width, 0.1f)
            assertEquals(p1.width, p4.width, 0.1f)
        }

        // 2. Test in ORIGINAL_NO_COMPRESSION mode
        val originalOutput = File(context.cacheDir, "test_manga_original.pdf")
        PdfUtils.convertImagesToPdf(
            context = context,
            images = imageItems,
            destFile = originalOutput,
            mode = ImageToPdfMode.ORIGINAL_NO_COMPRESSION,
            pageSize = ImageToPdfPageSize.ORIGINAL_DIMENSIONS
        )

        assertTrue(originalOutput.exists())
        PDDocument.load(originalOutput).use { doc ->
            assertEquals(4, doc.numberOfPages)

            val p1 = doc.getPage(0).mediaBox
            assertEquals(1200f, p1.width, 1f)
            assertEquals(1800f, p1.height, 1f)

            val p2 = doc.getPage(1).mediaBox
            assertEquals(2400f, p2.width, 1f)
            assertEquals(1800f, p2.height, 1f)

            val p3 = doc.getPage(2).mediaBox
            assertEquals(1200f, p3.width, 1f)
            assertEquals(7200f, p3.height, 1f)

            val p4 = doc.getPage(3).mediaBox
            assertEquals(1200f, p4.width, 1f)
            assertEquals(9600f, p4.height, 1f)

            assertEquals(p1.width, p3.width, 0.1f)
            assertEquals(p1.width, p4.width, 0.1f)
        }

        compressedOutput.delete()
        originalOutput.delete()
        m1.delete()
        m2.delete()
        m3.delete()
        m4.delete()
    }

    @Test
    fun testUnsupportedImage_ThrowsInformativeError() {
        val nonExistentUri = Uri.parse("file:///invalid/path/to/corrupt_image.jpg")

        val badItem = ImageItem(
            uri = nonExistentUri,
            name = "corrupt_image.jpg",
            sizeBytes = 1234L,
            mimeType = "image/jpeg"
        )

        val outputFile = File(context.cacheDir, "bad_image_output.pdf")
        try {
            PdfUtils.convertImagesToPdf(
                context = context,
                images = listOf(badItem),
                destFile = outputFile,
                mode = ImageToPdfMode.COMPRESSED
            )
            fail("Expected IllegalStateException for corrupt image")
        } catch (e: IllegalStateException) {
            assertTrue(e.message?.contains("corrupt_image.jpg") == true)
        } finally {
            outputFile.delete()
        }
    }

    @Test
    fun testExact102ImagesBatch_NoCrashAroundPage63() {
        // Specifically reproduces user's case of 102 images
        // Verifies the counter passes 63, completes 102/102, and creates a valid 102-page PDF
        val baseImg = createSampleImageFile("batch_102.jpg", 400, 600)
        val items = (1..102).map { i ->
            ImageItem(
                uri = Uri.fromFile(baseImg),
                name = "image_$i.jpg",
                sizeBytes = baseImg.length(),
                mimeType = "image/jpeg",
                width = 400,
                height = 600
            )
        }

        var maxProgressReported = 0
        val outputFile = File(context.cacheDir, "test_102_images.pdf")
        PdfUtils.convertImagesToPdf(
            context = context,
            images = items,
            destFile = outputFile,
            mode = ImageToPdfMode.ORIGINAL_NO_COMPRESSION,
            onProgress = { current, total, _ ->
                if (current > maxProgressReported) {
                    maxProgressReported = current
                }
            },
            isCancelled = { false }
        )

        assertEquals(102, maxProgressReported)
        assertTrue(outputFile.exists())
        assertEquals(102, PdfUtils.validatePdf(outputFile))

        outputFile.delete()
        baseImg.delete()
    }

    @Test
    fun testLargeBatch500Images_IncrementalStreaming() {
        // Verifies streaming architecture with 500 images
        val baseImg = createSampleImageFile("batch_500.jpg", 300, 400)
        val items = (1..500).map { i ->
            ImageItem(
                uri = Uri.fromFile(baseImg),
                name = "img_500_$i.jpg",
                sizeBytes = baseImg.length(),
                mimeType = "image/jpeg",
                width = 300,
                height = 400
            )
        }

        var completedCount = 0
        val outputFile = File(context.cacheDir, "test_500_images.pdf")
        PdfUtils.convertImagesToPdf(
            context = context,
            images = items,
            destFile = outputFile,
            mode = ImageToPdfMode.ORIGINAL_NO_COMPRESSION,
            onProgress = { current, _, _ ->
                completedCount = current
            },
            isCancelled = { false }
        )

        assertEquals(500, completedCount)
        assertTrue(outputFile.exists())
        assertEquals(500, PdfUtils.validatePdf(outputFile))

        outputFile.delete()
        baseImg.delete()
    }

    @Test
    fun testRepeatedConversionsWithoutLeak() {
        // Verifies repeated conversions don't exhaust memory
        val baseImg = createSampleImageFile("repeat_img.jpg", 400, 400)
        val items = (1..50).map { i ->
            ImageItem(
                uri = Uri.fromFile(baseImg),
                name = "repeat_$i.jpg",
                sizeBytes = baseImg.length(),
                mimeType = "image/jpeg"
            )
        }

        for (run in 1..3) {
            val outputFile = File(context.cacheDir, "repeat_output_$run.pdf")
            PdfUtils.convertImagesToPdf(
                context = context,
                images = items,
                destFile = outputFile,
                mode = ImageToPdfMode.ORIGINAL_NO_COMPRESSION,
                onProgress = { _, _, _ -> },
                isCancelled = { false }
            )
            assertTrue(outputFile.exists())
            assertEquals(50, PdfUtils.validatePdf(outputFile))
            outputFile.delete()
        }

        baseImg.delete()
    }

    @Test
    fun testPdfMergeOrderAndPreservation() {
        val imgA = createSampleImageFile("imgA.jpg", 500, 500)
        val imgB = createSampleImageFile("imgB.jpg", 600, 400)
        val pdfAFile = File(context.cacheDir, "pdfA.pdf")
        val pdfBFile = File(context.cacheDir, "pdfB.pdf")

        PdfUtils.convertImagesToPdf(
            context,
            listOf(ImageItem(uri = Uri.fromFile(imgA), name = "a", sizeBytes = imgA.length(), mimeType = "image/jpeg")),
            pdfAFile,
            ImageToPdfMode.ORIGINAL_NO_COMPRESSION,
            onProgress = { _, _, _ -> },
            isCancelled = { false }
        )

        PdfUtils.convertImagesToPdf(
            context,
            listOf(ImageItem(uri = Uri.fromFile(imgB), name = "b", sizeBytes = imgB.length(), mimeType = "image/jpeg")),
            pdfBFile,
            ImageToPdfMode.ORIGINAL_NO_COMPRESSION,
            onProgress = { _, _, _ -> },
            isCancelled = { false }
        )

        val pdfItems = listOf(
            PdfItem(uri = Uri.fromFile(pdfAFile), name = "PDF A", sizeBytes = pdfAFile.length(), pageCount = 1),
            PdfItem(uri = Uri.fromFile(pdfBFile), name = "PDF B", sizeBytes = pdfBFile.length(), pageCount = 1)
        )

        val mergedFile = File(context.cacheDir, "merged_output.pdf")
        PdfUtils.mergePdfs(
            context = context,
            pdfItems = pdfItems,
            destFile = mergedFile,
            onProgress = { _, _, _ -> },
            isCancelled = { false }
        )

        assertTrue(mergedFile.exists())
        assertEquals(2, PdfUtils.validatePdf(mergedFile))

        assertTrue(pdfAFile.exists())
        assertTrue(pdfBFile.exists())

        mergedFile.delete()
        pdfAFile.delete()
        pdfBFile.delete()
        imgA.delete()
        imgB.delete()
    }

    @Test
    fun testPdfHyperlinkCreation() {
        val img = createSampleImageFile("hl_source.jpg", 800, 1000)
        val basePdf = File(context.cacheDir, "hl_base.pdf")
        PdfUtils.convertImagesToPdf(
            context,
            listOf(ImageItem(uri = Uri.fromFile(img), name = "s", sizeBytes = img.length(), mimeType = "image/jpeg", width = 800, height = 1000)),
            basePdf,
            ImageToPdfMode.ORIGINAL_NO_COMPRESSION,
            onProgress = { _, _, _ -> },
            isCancelled = { false }
        )

        val links = listOf(
            PdfHyperlink(pageIndex = 0, url = "https://example.com/test", xPercent = 0.1f, yPercent = 0.2f, widthPercent = 0.5f, heightPercent = 0.1f),
            PdfHyperlink(pageIndex = 0, url = "https://android.com", xPercent = 0.1f, yPercent = 0.5f, widthPercent = 0.4f, heightPercent = 0.08f)
        )

        val outputPdf = File(context.cacheDir, "hl_output.pdf")
        PdfUtils.addHyperlinksToPdf(
            context = context,
            sourceUri = Uri.fromFile(basePdf),
            hyperlinks = links,
            destFile = outputPdf,
            onProgress = {}
        )

        assertTrue(outputPdf.exists())
        assertEquals(1, PdfUtils.validatePdf(outputPdf))

        PDDocument.load(outputPdf).use { doc ->
            val page = doc.getPage(0)
            val linkAnnotations = page.annotations.filterIsInstance<PDAnnotationLink>()
            assertEquals(2, linkAnnotations.size)

            val uris = linkAnnotations.mapNotNull { (it.action as? PDActionURI)?.uri }
            assertTrue(uris.contains("https://example.com/test"))
            assertTrue(uris.contains("https://android.com"))
        }

        outputPdf.delete()
        basePdf.delete()
        img.delete()
    }

    @Test
    fun testThumbnailManagerLRU() {
        val img = createSampleImageFile("thumb_test.jpg", 800, 800)
        val uri = Uri.fromFile(img)

        ThumbnailManager.loadThumbnail(context, uri) { bmp ->
            assertNotNull(bmp)
            assertTrue(bmp!!.width <= 200)
            assertTrue(bmp!!.height <= 200)
        }

        img.delete()
    }

    @Test
    fun testViewModelStateOperations() {
        val vm = PdfToolViewModel(context)
        assertEquals(com.example.model.Screen.SPLASH, vm.currentScreen.value)

        vm.navigateTo(com.example.model.Screen.MAIN)
        assertEquals(com.example.model.Screen.MAIN, vm.currentScreen.value)

        vm.navigateTo(com.example.model.Screen.IMAGE_TO_PDF)
        assertEquals(com.example.model.Screen.IMAGE_TO_PDF, vm.currentScreen.value)

        assertTrue(vm.navigateBack())
        assertEquals(com.example.model.Screen.MAIN, vm.currentScreen.value)
    }

    private fun drainAsyncTasks(times: Int = 10) {
        for (i in 0 until times) {
            ShadowLooper.idleMainLooper()
            Thread.sleep(25)
            ShadowLooper.idleMainLooper()
        }
    }

    @Test
    fun testRecentFileSingleDeletion() {
        // TEST 1: Generate one PDF -> Appears in recent -> Delete it -> File deleted on disk & list updated
        val img = createSampleImageFile("test_single_del.jpg", 400, 400)
        val outputDir = FileUtils.createOutputDir(context)
        val generatedPdf = File(outputDir, "test_single_del_output.pdf")

        PdfUtils.convertImagesToPdf(
            context = context,
            images = listOf(ImageItem(uri = Uri.fromFile(img), name = "img", sizeBytes = img.length(), mimeType = "image/jpeg")),
            destFile = generatedPdf,
            mode = ImageToPdfMode.ORIGINAL_NO_COMPRESSION,
            onProgress = { _, _, _ -> },
            isCancelled = { false }
        )

        assertTrue(generatedPdf.exists())

        val vm = PdfToolViewModel(context)
        vm.refreshRecentFiles()
        drainAsyncTasks()

        // Delete using ViewModel
        var callbackSuccess = false
        vm.deleteRecentFile(generatedPdf) { success, _ ->
            callbackSuccess = success
        }
        drainAsyncTasks()

        assertTrue(callbackSuccess)
        assertTrue(!generatedPdf.exists())
        assertTrue(!vm.recentFiles.value.any { it.canonicalPath == generatedPdf.canonicalPath })

        img.delete()
    }

    @Test
    fun testRecentFileDeleteOnlySelected() {
        // TEST 2: Generate two PDFs -> Delete only the first -> First deleted, second remains and is openable
        val img1 = createSampleImageFile("test_sel_1.jpg", 300, 300)
        val img2 = createSampleImageFile("test_sel_2.jpg", 300, 300)
        val outputDir = FileUtils.createOutputDir(context)
        val pdf1 = File(outputDir, "pdf_1.pdf")
        val pdf2 = File(outputDir, "pdf_2.pdf")

        PdfUtils.convertImagesToPdf(
            context,
            listOf(ImageItem(uri = Uri.fromFile(img1), name = "1", sizeBytes = img1.length(), mimeType = "image/jpeg")),
            pdf1,
            ImageToPdfMode.ORIGINAL_NO_COMPRESSION,
            onProgress = { _, _, _ -> },
            isCancelled = { false }
        )

        PdfUtils.convertImagesToPdf(
            context,
            listOf(ImageItem(uri = Uri.fromFile(img2), name = "2", sizeBytes = img2.length(), mimeType = "image/jpeg")),
            pdf2,
            ImageToPdfMode.ORIGINAL_NO_COMPRESSION,
            onProgress = { _, _, _ -> },
            isCancelled = { false }
        )

        assertTrue(pdf1.exists())
        assertTrue(pdf2.exists())

        val vm = PdfToolViewModel(context)
        vm.deleteRecentFile(pdf1)
        drainAsyncTasks()

        // Verify first is deleted
        assertTrue(!pdf1.exists())
        // Verify second remains untouched and valid
        assertTrue(pdf2.exists())
        assertEquals(1, PdfUtils.validatePdf(pdf2))

        pdf2.delete()
        img1.delete()
        img2.delete()
    }

    @Test
    fun testRecentFileDeleteMiddleItem() {
        // TEST 3: Generate several PDFs -> Delete one in the middle -> Only selected deleted, others remain
        val outputDir = FileUtils.createOutputDir(context)
        val img = createSampleImageFile("test_mid.jpg", 200, 200)

        val pdfA = File(outputDir, "mid_A.pdf")
        val pdfB = File(outputDir, "mid_B.pdf")
        val pdfC = File(outputDir, "mid_C.pdf")

        listOf(pdfA, pdfB, pdfC).forEach { target ->
            PdfUtils.convertImagesToPdf(
                context,
                listOf(ImageItem(uri = Uri.fromFile(img), name = "m", sizeBytes = img.length(), mimeType = "image/jpeg")),
                target,
                ImageToPdfMode.ORIGINAL_NO_COMPRESSION,
                onProgress = { _, _, _ -> },
                isCancelled = { false }
            )
        }

        assertTrue(pdfA.exists())
        assertTrue(pdfB.exists())
        assertTrue(pdfC.exists())

        val vm = PdfToolViewModel(context)
        vm.deleteRecentFile(pdfB)
        drainAsyncTasks()

        // Only middle item (pdfB) is deleted
        assertTrue(pdfA.exists())
        assertTrue(!pdfB.exists())
        assertTrue(pdfC.exists())

        pdfA.delete()
        pdfC.delete()
        img.delete()
    }

    @Test
    fun testOriginalImagesUntouchedOnPdfDelete() {
        // TEST 4: Delete a generated PDF -> Original images remain completely untouched
        val originalImage1 = createSampleImageFile("orig_preserve_1.jpg", 400, 400)
        val originalImage2 = createSampleImageFile("orig_preserve_2.jpg", 500, 500)
        val origLen1 = originalImage1.length()
        val origLen2 = originalImage2.length()

        val outputDir = FileUtils.createOutputDir(context)
        val generatedPdf = File(outputDir, "generated_from_photos.pdf")

        PdfUtils.convertImagesToPdf(
            context,
            listOf(
                ImageItem(uri = Uri.fromFile(originalImage1), name = "p1", sizeBytes = origLen1, mimeType = "image/jpeg"),
                ImageItem(uri = Uri.fromFile(originalImage2), name = "p2", sizeBytes = origLen2, mimeType = "image/jpeg")
            ),
            generatedPdf,
            ImageToPdfMode.ORIGINAL_NO_COMPRESSION,
            onProgress = { _, _, _ -> },
            isCancelled = { false }
        )

        assertTrue(generatedPdf.exists())

        val vm = PdfToolViewModel(context)
        vm.deleteRecentFile(generatedPdf)
        drainAsyncTasks()

        // Verify generated PDF is deleted
        assertTrue(!generatedPdf.exists())

        // Verify original images are 100% intact and untouched
        assertTrue(originalImage1.exists())
        assertEquals(origLen1, originalImage1.length())
        assertTrue(originalImage2.exists())
        assertEquals(origLen2, originalImage2.length())

        originalImage1.delete()
        originalImage2.delete()
    }

    @Test
    fun testOriginalPdfsUntouchedOnMergedPdfDelete() {
        // TEST 5: Delete a generated merged PDF -> Original source PDFs remain untouched
        val img1 = createSampleImageFile("m_src1.jpg", 300, 300)
        val img2 = createSampleImageFile("m_src2.jpg", 300, 300)
        val sourcePdf1 = File(context.cacheDir, "source1.pdf")
        val sourcePdf2 = File(context.cacheDir, "source2.pdf")

        PdfUtils.convertImagesToPdf(context, listOf(ImageItem(uri = Uri.fromFile(img1), name = "1", sizeBytes = img1.length(), mimeType = "image/jpeg")), sourcePdf1, ImageToPdfMode.ORIGINAL_NO_COMPRESSION, onProgress = { _, _, _ -> }, isCancelled = { false })
        PdfUtils.convertImagesToPdf(context, listOf(ImageItem(uri = Uri.fromFile(img2), name = "2", sizeBytes = img2.length(), mimeType = "image/jpeg")), sourcePdf2, ImageToPdfMode.ORIGINAL_NO_COMPRESSION, onProgress = { _, _, _ -> }, isCancelled = { false })

        val srcLen1 = sourcePdf1.length()
        val srcLen2 = sourcePdf2.length()

        val outputDir = FileUtils.createOutputDir(context)
        val mergedPdf = File(outputDir, "merged_output_test.pdf")

        PdfUtils.mergePdfs(
            context,
            listOf(
                PdfItem(uri = Uri.fromFile(sourcePdf1), name = "s1", sizeBytes = srcLen1, pageCount = 1),
                PdfItem(uri = Uri.fromFile(sourcePdf2), name = "s2", sizeBytes = srcLen2, pageCount = 1)
            ),
            mergedPdf,
            onProgress = { _, _, _ -> },
            isCancelled = { false }
        )

        assertTrue(mergedPdf.exists())

        val vm = PdfToolViewModel(context)
        vm.deleteRecentFile(mergedPdf)
        drainAsyncTasks()

        // Verify merged PDF deleted
        assertTrue(!mergedPdf.exists())

        // Verify original source PDFs are completely untouched
        assertTrue(sourcePdf1.exists())
        assertEquals(srcLen1, sourcePdf1.length())
        assertEquals(1, PdfUtils.validatePdf(sourcePdf1))

        assertTrue(sourcePdf2.exists())
        assertEquals(srcLen2, sourcePdf2.length())
        assertEquals(1, PdfUtils.validatePdf(sourcePdf2))

        sourcePdf1.delete()
        sourcePdf2.delete()
        img1.delete()
        img2.delete()
    }

    @Test
    fun testDeleteFileAlreadyRemovedExternally() {
        // TEST 6: Attempt to delete a file already removed externally -> No crash, recent list cleaned up
        val outputDir = FileUtils.createOutputDir(context)
        val ghostPdf = File(outputDir, "ghost.pdf")
        ghostPdf.writeText("fake content")
        assertTrue(ghostPdf.exists())

        val vm = PdfToolViewModel(context)
        vm.refreshRecentFiles()
        drainAsyncTasks()

        // Delete externally
        ghostPdf.delete()
        assertTrue(!ghostPdf.exists())

        // Attempt deletion via ViewModel
        var reportedSuccess = false
        vm.deleteRecentFile(ghostPdf) { success, _ ->
            reportedSuccess = success
        }
        drainAsyncTasks()

        assertTrue(reportedSuccess)
        assertTrue(!vm.recentFiles.value.any { it.canonicalPath == ghostPdf.canonicalPath })
    }

    @Test
    fun testGenerateDeleteGenerateWorkflow() {
        // TEST 7: Generate PDF -> Delete PDF -> Generate another PDF -> Normal continuation
        val img = createSampleImageFile("flow_img.jpg", 300, 300)
        val outputDir = FileUtils.createOutputDir(context)
        val pdf1 = File(outputDir, "flow_pdf1.pdf")
        val pdf2 = File(outputDir, "flow_pdf2.pdf")

        val vm = PdfToolViewModel(context)

        // 1. Generate PDF 1
        PdfUtils.convertImagesToPdf(context, listOf(ImageItem(uri = Uri.fromFile(img), name = "i", sizeBytes = img.length(), mimeType = "image/jpeg")), pdf1, ImageToPdfMode.ORIGINAL_NO_COMPRESSION, onProgress = { _, _, _ -> }, isCancelled = { false })
        assertTrue(pdf1.exists())

        // 2. Delete PDF 1
        vm.deleteRecentFile(pdf1)
        drainAsyncTasks()
        assertTrue(!pdf1.exists())

        // 3. Generate PDF 2
        PdfUtils.convertImagesToPdf(context, listOf(ImageItem(uri = Uri.fromFile(img), name = "i", sizeBytes = img.length(), mimeType = "image/jpeg")), pdf2, ImageToPdfMode.ORIGINAL_NO_COMPRESSION, onProgress = { _, _, _ -> }, isCancelled = { false })
        assertTrue(pdf2.exists())
        assertEquals(1, PdfUtils.validatePdf(pdf2))

        pdf2.delete()
        img.delete()
    }

    @Test
    fun testDeleteAllRecentFiles() {
        // TEST 8: Delete All functionality cleans all generated files without touching other files
        val outputDir = FileUtils.createOutputDir(context)
        val f1 = File(outputDir, "del_all_1.pdf").apply { writeText("pdf1") }
        val f2 = File(outputDir, "del_all_2.pdf").apply { writeText("pdf2") }
        val externalFile = File(context.cacheDir, "keep_me.jpg").apply { writeText("image") }

        val vm = PdfToolViewModel(context)
        var count = 0
        vm.deleteAllRecentFiles { c ->
            count = c
        }
        drainAsyncTasks()

        assertTrue(count >= 2)
        assertTrue(!f1.exists())
        assertTrue(!f2.exists())
        assertTrue(externalFile.exists()) // Untouched

        externalFile.delete()
    }

    @Test
    fun testMixedImageFormatDetection() {
        // Test JPEG detection
        val jpgFile = createSampleImageFile("detect_test.jpg", 100, 100)
        val jpgUri = Uri.fromFile(jpgFile)
        assertTrue(ImageDecoderUtils.isJpegFormat(context, jpgUri, "detect_test.jpg", "image/jpeg"))

        // Test AVIF detection via MIME and extension
        val avifUri = Uri.parse("file:///dummy/photo.avif")
        assertTrue(ImageDecoderUtils.isAvifFormat(context, avifUri, "photo.avif", "image/avif"))
        assertTrue(ImageDecoderUtils.isAvifFormat(context, avifUri, "photo.avif", ""))

        // Test AVIF header detection with ftyp box
        val avifHeaderFile = File(context.cacheDir, "sample_header.avif")
        FileOutputStream(avifHeaderFile).use { out ->
            val header = ByteArray(32)
            // Box size: 32 bytes (big endian)
            header[3] = 32
            // "ftyp"
            header[4] = 'f'.code.toByte()
            header[5] = 't'.code.toByte()
            header[6] = 'y'.code.toByte()
            header[7] = 'p'.code.toByte()
            // major brand "avif"
            header[8] = 'a'.code.toByte()
            header[9] = 'v'.code.toByte()
            header[10] = 'i'.code.toByte()
            header[11] = 'f'.code.toByte()
            out.write(header)
        }
        val headerUri = Uri.fromFile(avifHeaderFile)
        assertTrue(ImageDecoderUtils.isAvifFormat(context, headerUri, "sample_header.bin", "application/octet-stream"))

        jpgFile.delete()
        avifHeaderFile.delete()
    }

    @Test
    fun testDocumentScannerEdgeDetection() {
        // Create an image with a clear document shape (white rectangle on dark background)
        val bitmap = Bitmap.createBitmap(800, 1000, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        canvas.drawColor(android.graphics.Color.DKGRAY)

        val docPaint = android.graphics.Paint().apply {
            color = android.graphics.Color.WHITE
            style = android.graphics.Paint.Style.FILL
        }
        // Draw document from (100, 120) to (700, 880)
        canvas.drawRect(100f, 120f, 700f, 880f, docPaint)

        val corners = DocumentScannerUtils.detectDocumentCorners(bitmap)

        // Verify valid normalized coordinates
        assertTrue(corners.topLeft.x in 0.05f..0.35f)
        assertTrue(corners.topLeft.y in 0.05f..0.35f)
        assertTrue(corners.topRight.x in 0.65f..0.98f)
        assertTrue(corners.topRight.y in 0.05f..0.35f)
        assertTrue(corners.bottomRight.x in 0.65f..0.98f)
        assertTrue(corners.bottomRight.y in 0.65f..0.98f)
        assertTrue(corners.bottomLeft.x in 0.05f..0.35f)
        assertTrue(corners.bottomLeft.y in 0.65f..0.98f)

        bitmap.recycle()
    }

    @Test
    fun testDocumentScannerPerspectiveWarpAndEnhance() {
        val srcBitmap = Bitmap.createBitmap(800, 1000, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(srcBitmap)
        canvas.drawColor(android.graphics.Color.WHITE)

        val textPaint = android.graphics.Paint().apply {
            color = android.graphics.Color.BLACK
            textSize = 32f
        }
        canvas.drawText("SAMPLE CONTRACT DOCUMENT", 100f, 200f, textPaint)

        val destFile = File(context.cacheDir, "test_warped_page.jpg")
        val corners = QuadPoints(
            topLeft = ScanCornerPoint(0.1f, 0.1f),
            topRight = ScanCornerPoint(0.9f, 0.15f),
            bottomRight = ScanCornerPoint(0.85f, 0.9f),
            bottomLeft = ScanCornerPoint(0.12f, 0.88f)
        )

        val success = DocumentScannerUtils.processAndSaveScannedPage(
            sourceBitmap = srcBitmap,
            corners = corners,
            rotationDegrees = 0,
            mode = ScanEnhancementMode.AUTO_DOCUMENT,
            destFile = destFile
        )

        assertTrue(success)
        assertTrue(destFile.exists())
        assertTrue(destFile.length() > 0)

        // Verify result is a valid decodable image
        val resultBmp = android.graphics.BitmapFactory.decodeFile(destFile.absolutePath)
        assertNotNull(resultBmp)
        assertTrue(resultBmp.width > 200)
        assertTrue(resultBmp.height > 200)

        resultBmp.recycle()
        srcBitmap.recycle()
        destFile.delete()
    }

    @Test
    fun testDocumentScannerEnhancementModes() {
        val src = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
        src.eraseColor(android.graphics.Color.LTGRAY)

        for (mode in ScanEnhancementMode.values()) {
            val enhanced = DocumentScannerUtils.applyEnhancementFilter(src, mode)
            assertNotNull(enhanced)
            assertEquals(200, enhanced.width)
            assertEquals(200, enhanced.height)
            enhanced.recycle()
        }

        src.recycle()
    }

    @Test
    fun testDocumentScannerMultiPageAndPdfExport() {
        val vm = PdfToolViewModel(context)
        vm.navigateTo(com.example.model.Screen.MAIN)

        // Verify initial Document Scanner navigation
        vm.startDocumentScanner()
        assertEquals(com.example.model.Screen.DOCUMENT_SCANNER_CAMERA, vm.currentScreen.value)

        // Capture 3 pages
        val raw1 = createSampleImageFile("scan_raw_1.jpg", 600, 800)
        val raw2 = createSampleImageFile("scan_raw_2.jpg", 600, 800)
        val raw3 = createSampleImageFile("scan_raw_3.jpg", 600, 800)

        val proc1 = File(context.cacheDir, "scan_proc_1.jpg")
        val proc2 = File(context.cacheDir, "scan_proc_2.jpg")
        val proc3 = File(context.cacheDir, "scan_proc_3.jpg")

        DocumentScannerUtils.processAndSaveScannedPage(android.graphics.BitmapFactory.decodeFile(raw1.path), QuadPoints(), 0, ScanEnhancementMode.AUTO_DOCUMENT, proc1)
        DocumentScannerUtils.processAndSaveScannedPage(android.graphics.BitmapFactory.decodeFile(raw2.path), QuadPoints(), 0, ScanEnhancementMode.BLACK_AND_WHITE, proc2)
        DocumentScannerUtils.processAndSaveScannedPage(android.graphics.BitmapFactory.decodeFile(raw3.path), QuadPoints(), 0, ScanEnhancementMode.GRAYSCALE, proc3)

        // Simulate confirmed crop additions
        val p1 = ScannedPageItem(id = "p1", rawImageFile = raw1, processedImageFile = proc1)
        val p2 = ScannedPageItem(id = "p2", rawImageFile = raw2, processedImageFile = proc2)
        val p3 = ScannedPageItem(id = "p3", rawImageFile = raw3, processedImageFile = proc3)

        // Manually setup pages in ViewModel for multi-page test
        vm.openScannerCamera(-1)
        // Add 3 pages through confirmCropAndSave simulation
        vm.onScannerImageCaptured(raw1)
        drainAsyncTasks()
        vm.confirmCropAndSave(QuadPoints(), 0, ScanEnhancementMode.AUTO_DOCUMENT)
        drainAsyncTasks()

        vm.onScannerImageCaptured(raw2)
        drainAsyncTasks()
        vm.confirmCropAndSave(QuadPoints(), 0, ScanEnhancementMode.BLACK_AND_WHITE)
        drainAsyncTasks()

        vm.onScannerImageCaptured(raw3)
        drainAsyncTasks()
        vm.confirmCropAndSave(QuadPoints(), 0, ScanEnhancementMode.GRAYSCALE)
        drainAsyncTasks()

        assertEquals(3, vm.scannedPages.value.size)
        assertEquals(com.example.model.Screen.DOCUMENT_SCANNER_MANAGER, vm.currentScreen.value)

        // Test reordering: move page 0 to index 1
        val origPage1Id = vm.scannedPages.value[0].id
        vm.reorderScannedPages(0, 1)
        assertEquals(origPage1Id, vm.scannedPages.value[1].id)

        // Test deleting 1 page
        val toDeleteId = vm.scannedPages.value[0].id
        vm.deleteScannedPage(toDeleteId)
        assertEquals(2, vm.scannedPages.value.size)

        // Export remaining 2 pages to PDF
        vm.exportScannedPagesToPdf()
        drainAsyncTasks(20)

        // Verify PDF was generated
        val result = vm.operationResult.value
        assertNotNull(result)
        assertTrue(result!!.isSuccess)
        assertNotNull(result.file)
        assertTrue(result.file!!.exists())
        assertEquals(2, result.pageCount)

        // Verify PDF appears in Recent Generated Files
        vm.refreshRecentFiles()
        drainAsyncTasks()
        assertTrue(vm.recentFiles.value.any { it.canonicalPath == result.file!!.canonicalPath })

        // Verify deleting the generated PDF via existing delete feature
        val generatedPdf = result.file!!
        var deletedSuccess = false
        vm.deleteRecentFile(generatedPdf) { success, _ ->
            deletedSuccess = success
        }
        drainAsyncTasks()
        assertTrue(deletedSuccess)
        assertTrue(!generatedPdf.exists())
        assertTrue(!vm.recentFiles.value.any { it.canonicalPath == generatedPdf.canonicalPath })

        // Clean up
        vm.clearScannedPages()
        assertTrue(vm.scannedPages.value.isEmpty())

        raw1.delete()
        raw2.delete()
        raw3.delete()
        proc1.delete()
        proc2.delete()
        proc3.delete()
    }

    @Test
    fun testUrlValidationAndNormalization() {
        assertTrue(PdfUtils.isValidUrl("https://example.com"))
        assertTrue(PdfUtils.isValidUrl("http://example.com"))
        assertTrue(PdfUtils.isValidUrl("www.example.com"))
        assertTrue(PdfUtils.isValidUrl("example.com"))
        assertTrue(PdfUtils.isValidUrl("example.com/subpage?id=123#anchor"))

        assertEquals("https://example.com", PdfUtils.normalizeUrl("https://example.com"))
        assertEquals("https://example.com", PdfUtils.normalizeUrl("example.com"))
        assertEquals("http://test.org", PdfUtils.normalizeUrl("http://test.org"))

        assertTrue(!PdfUtils.isValidUrl(""))
        assertTrue(!PdfUtils.isValidUrl("   "))
        assertTrue(!PdfUtils.isValidUrl("https://"))
        assertTrue(!PdfUtils.isValidUrl("http://"))
        assertTrue(!PdfUtils.isValidUrl("not a valid url"))
    }

    @Test
    fun testClickableImagePdfGenerationSingleAndMultiple() {
        val img1 = createSampleImageFile("test_click_1.jpg", 500, 400)
        val img2 = createSampleImageFile("test_click_2.jpg", 600, 600)
        val img3 = createSampleImageFile("test_click_3.jpg", 400, 800)

        val items = listOf(
            ClickableImageItem(id = "1", uri = Uri.fromFile(img1), name = "img1.jpg", sizeBytes = img1.length(), url = "https://example.com"),
            ClickableImageItem(id = "2", uri = Uri.fromFile(img2), name = "img2.jpg", sizeBytes = img2.length(), url = "https://google.com"),
            ClickableImageItem(id = "3", uri = Uri.fromFile(img3), name = "img3.jpg", sizeBytes = img3.length(), url = "https://example.org")
        )

        val destFile = File(context.cacheDir, "test_clickable_output.pdf")
        val result = PdfUtils.createClickableImagePdf(
            context = context,
            clickableImages = items,
            destFile = destFile,
            quality = 90
        )

        assertTrue(result.exists())
        assertTrue(result.length() > 0)
        assertTrue(result.length() <= PdfUtils.MAX_PDF_SIZE_BYTES)

        // Inspect PDF structure and verify real PDF link annotations covering image bounds
        PDDocument.load(result, com.tom_roush.pdfbox.io.MemoryUsageSetting.setupTempFileOnly()).use { doc ->
            assertEquals(3, doc.numberOfPages)

            // Page 1
            val page1 = doc.getPage(0)
            assertEquals(1, page1.annotations.size)
            val annot1 = page1.annotations[0] as PDAnnotationLink
            val action1 = annot1.action as PDActionURI
            assertEquals("https://example.com", action1.uri)
            assertTrue(annot1.rectangle.width > 400f)
            assertTrue(annot1.rectangle.height > 300f)

            // Page 2
            val page2 = doc.getPage(1)
            assertEquals(1, page2.annotations.size)
            val annot2 = page2.annotations[0] as PDAnnotationLink
            val action2 = annot2.action as PDActionURI
            assertEquals("https://google.com", action2.uri)

            // Page 3
            val page3 = doc.getPage(2)
            assertEquals(1, page3.annotations.size)
            val annot3 = page3.annotations[0] as PDAnnotationLink
            val action3 = annot3.action as PDActionURI
            assertEquals("https://example.org", action3.uri)
        }

        assertTrue(PdfUtils.verifyHyperlinksInPdf(result, items.map { it.url }))

        destFile.delete()
        img1.delete()
        img2.delete()
        img3.delete()
    }

    @Test
    fun testClickableImagePdf15MbLimitAndProgressiveReduction() {
        val img1 = createSampleImageFile("test_large_1.jpg", 1200, 1600)
        val items = listOf(
            ClickableImageItem(id = "1", uri = Uri.fromFile(img1), name = "large.jpg", sizeBytes = img1.length(), url = "https://example.com/target")
        )

        val targetFile = File(context.cacheDir, "test_reduced_output.pdf")
        val result = PdfUtils.reduceClickableImagePdfSize(
            context = context,
            clickableImages = items,
            targetFile = targetFile
        )

        assertTrue(result.exists())
        assertTrue(result.length() > 0)
        assertTrue(result.length() <= PdfUtils.MAX_PDF_SIZE_BYTES)

        // Verify hyperlink was fully preserved during compression
        assertTrue(PdfUtils.verifyHyperlinksInPdf(result, listOf("https://example.com/target")))

        targetFile.delete()
        img1.delete()
    }

    @Test
    fun testClickableImageViewModelWorkflow() {
        val vm = PdfToolViewModel(context)
        vm.navigateTo(com.example.model.Screen.MAIN)
        vm.navigateTo(com.example.model.Screen.HYPERLINK_TOOL)

        // Select MAKE_IMAGE_CLICKABLE mode
        vm.setHyperlinkToolMode(HyperlinkToolMode.MAKE_IMAGE_CLICKABLE)
        assertEquals(HyperlinkToolMode.MAKE_IMAGE_CLICKABLE, vm.hyperlinkToolMode.value)

        val imgA = createSampleImageFile("vm_click_a.jpg", 400, 500)
        val imgB = createSampleImageFile("vm_click_b.jpg", 400, 500)

        vm.addClickableImages(listOf(Uri.fromFile(imgA), Uri.fromFile(imgB)))
        drainAsyncTasks()
        assertEquals(2, vm.clickableImages.value.size)

        // Update URLs
        val idA = vm.clickableImages.value[0].id
        val idB = vm.clickableImages.value[1].id
        vm.updateClickableImageUrl(idA, "https://apple.com")
        vm.updateClickableImageUrl(idB, "https://android.com")

        assertEquals("https://apple.com", vm.clickableImages.value[0].url)
        assertEquals("https://android.com", vm.clickableImages.value[1].url)

        // Reorder images
        vm.reorderClickableImages(0, 1)
        assertEquals("https://android.com", vm.clickableImages.value[0].url)
        assertEquals("https://apple.com", vm.clickableImages.value[1].url)

        // Create PDF
        vm.createClickableImagePdf()
        drainAsyncTasks(20)

        val res = vm.operationResult.value
        assertNotNull(res)
        assertTrue(res!!.isSuccess)
        assertNotNull(res.file)
        assertTrue(res.file!!.exists())
        assertTrue(res.file!!.length() <= PdfUtils.MAX_PDF_SIZE_BYTES)
        assertEquals(2, res.pageCount)

        // Verify added to Recent Files
        vm.refreshRecentFiles()
        drainAsyncTasks()
        assertTrue(vm.recentFiles.value.any { it.canonicalPath == res.file!!.canonicalPath })

        // Clean up
        val createdFile = res.file!!
        vm.deleteRecentFile(createdFile) { _, _ -> }
        drainAsyncTasks()
        assertTrue(!createdFile.exists())

        vm.clearClickableImages()
        assertTrue(vm.clickableImages.value.isEmpty())

        imgA.delete()
        imgB.delete()
    }

    @Test
    fun testPdfCompressionHighBalancedLow() {
        // Create a 2-page PDF:
        // Page 1: Text content
        // Page 2: High resolution image
        val sourcePdf = File(context.cacheDir, "test_uncompressed_source.pdf")
        val doc = PDDocument()

        // Page 1: Text
        val page1 = com.tom_roush.pdfbox.pdmodel.PDPage(com.tom_roush.pdfbox.pdmodel.common.PDRectangle.A4)
        doc.addPage(page1)
        val cs1 = com.tom_roush.pdfbox.pdmodel.PDPageContentStream(doc, page1)
        cs1.beginText()
        cs1.setFont(com.tom_roush.pdfbox.pdmodel.font.PDType1Font.HELVETICA_BOLD, 18f)
        cs1.newLineAtOffset(100f, 700f)
        cs1.showText("CONFIDENTIAL SAMPLE REPORT")
        cs1.endText()
        cs1.close()

        // Page 2: Large image (800x1000)
        val page2 = com.tom_roush.pdfbox.pdmodel.PDPage(com.tom_roush.pdfbox.pdmodel.common.PDRectangle.A4)
        doc.addPage(page2)
        val bmp = Bitmap.createBitmap(800, 1000, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        canvas.drawColor(android.graphics.Color.WHITE)
        val paint = android.graphics.Paint().apply { color = android.graphics.Color.BLUE; strokeWidth = 5f }
        for (i in 0..50) {
            canvas.drawLine(0f, (i * 20).toFloat(), 800f, (i * 20).toFloat(), paint)
        }
        val baos = java.io.ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, baos) // Save as large uncompressed PNG stream
        val imgBytes = baos.toByteArray()
        bmp.recycle()

        val pdImg = com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory.createFromStream(doc, java.io.ByteArrayInputStream(imgBytes))
        val cs2 = com.tom_roush.pdfbox.pdmodel.PDPageContentStream(doc, page2)
        cs2.drawImage(pdImg, 50f, 50f, 500f, 700f)
        cs2.close()

        doc.save(sourcePdf)
        doc.close()

        val originalSize = sourcePdf.length()
        assertTrue(originalSize > 0)

        // 1. Test High Compression (Smallest Size)
        val compressedHigh = File(context.cacheDir, "test_compressed_high.pdf")
        PdfUtils.compressPdf(
            context = context,
            sourceUri = Uri.fromFile(sourcePdf),
            destFile = compressedHigh,
            level = PdfCompressionLevel.HIGH,
            onProgress = { _, _, _ -> },
            isCancelled = { false }
        )
        assertTrue(compressedHigh.exists())
        assertEquals(2, PdfUtils.validatePdf(compressedHigh))
        assertTrue(compressedHigh.length() < originalSize)

        // 2. Test Balanced Compression
        val compressedBalanced = File(context.cacheDir, "test_compressed_balanced.pdf")
        PdfUtils.compressPdf(
            context = context,
            sourceUri = Uri.fromFile(sourcePdf),
            destFile = compressedBalanced,
            level = PdfCompressionLevel.BALANCED,
            onProgress = { _, _, _ -> },
            isCancelled = { false }
        )
        assertTrue(compressedBalanced.exists())
        assertEquals(2, PdfUtils.validatePdf(compressedBalanced))

        // 3. Test Low Compression (High Quality)
        val compressedLow = File(context.cacheDir, "test_compressed_low.pdf")
        PdfUtils.compressPdf(
            context = context,
            sourceUri = Uri.fromFile(sourcePdf),
            destFile = compressedLow,
            level = PdfCompressionLevel.LOW,
            onProgress = { _, _, _ -> },
            isCancelled = { false }
        )
        assertTrue(compressedLow.exists())
        assertEquals(2, PdfUtils.validatePdf(compressedLow))

        // Verify text was preserved and is selectable!
        PDDocument.load(compressedHigh, com.tom_roush.pdfbox.io.MemoryUsageSetting.setupTempFileOnly()).use { checkDoc ->
            val stripper = PDFTextStripper()
            val extractedText = stripper.getText(checkDoc)
            assertTrue(extractedText.contains("CONFIDENTIAL SAMPLE REPORT"))
        }

        sourcePdf.delete()
        compressedHigh.delete()
        compressedBalanced.delete()
        compressedLow.delete()
    }

    @Test
    fun testPdfCompressionViewModelWorkflow() {
        val vm = PdfToolViewModel(context)
        vm.navigateTo(com.example.model.Screen.MAIN)
        vm.navigateTo(com.example.model.Screen.PDF_COMPRESSION)
        assertEquals(com.example.model.Screen.PDF_COMPRESSION, vm.currentScreen.value)

        // Create sample source PDF with image
        val sourcePdf = File(context.cacheDir, "vm_source_comp.pdf")
        val doc = PDDocument()
        val page = com.tom_roush.pdfbox.pdmodel.PDPage()
        doc.addPage(page)
        val bmp = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(android.graphics.Color.YELLOW)
        val baos = java.io.ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 100, baos)
        val pdImg = com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory.createFromStream(doc, java.io.ByteArrayInputStream(baos.toByteArray()))
        bmp.recycle()
        val cs = com.tom_roush.pdfbox.pdmodel.PDPageContentStream(doc, page)
        cs.drawImage(pdImg, 50f, 50f, 300f, 500f)
        cs.close()
        doc.save(sourcePdf)
        doc.close()

        // Select PDF
        vm.selectPdfForCompression(Uri.fromFile(sourcePdf))
        drainAsyncTasks()
        assertNotNull(vm.pdfCompressionItem.value)
        assertEquals(1, vm.pdfCompressionItem.value?.pageCount)

        // Set compression level
        vm.setPdfCompressionLevel(PdfCompressionLevel.HIGH)
        assertEquals(PdfCompressionLevel.HIGH, vm.pdfCompressionLevel.value)

        // Run compression
        vm.compressSelectedPdf()
        drainAsyncTasks(20)

        val res = vm.operationResult.value
        assertNotNull(res)
        assertTrue(res!!.isSuccess)
        assertNotNull(res.file)
        assertTrue(res.file!!.exists())

        // Verify added to Recent Files
        vm.refreshRecentFiles()
        drainAsyncTasks()
        assertTrue(vm.recentFiles.value.any { it.canonicalPath == res.file!!.canonicalPath })

        // Clean up
        val createdFile = res.file!!
        vm.deleteRecentFile(createdFile) { _, _ -> }
        drainAsyncTasks()
        assertTrue(!createdFile.exists())

        vm.clearPdfCompressionSelection()
        assertTrue(vm.pdfCompressionItem.value == null)

        sourcePdf.delete()
    }

    @Test
    fun testPdfProtectEncryptionAndVerification() {
        // Create source PDF with text
        val sourcePdf = File(context.cacheDir, "test_protect_source.pdf")
        val doc = PDDocument()
        val page1 = com.tom_roush.pdfbox.pdmodel.PDPage()
        doc.addPage(page1)
        val cs1 = com.tom_roush.pdfbox.pdmodel.PDPageContentStream(doc, page1)
        cs1.beginText()
        cs1.setFont(com.tom_roush.pdfbox.pdmodel.font.PDType1Font.HELVETICA, 14f)
        cs1.newLineAtOffset(100f, 700f)
        cs1.showText("TOP SECRET FINANCIAL STATEMENT")
        cs1.endText()
        cs1.close()

        val page2 = com.tom_roush.pdfbox.pdmodel.PDPage()
        doc.addPage(page2)
        doc.save(sourcePdf)
        doc.close()

        val protectedFile = File(context.cacheDir, "test_protect_output.pdf")
        val secretPassword = "MySecurePassword123!"

        val result = PdfUtils.protectPdf(
            context = context,
            sourceUri = Uri.fromFile(sourcePdf),
            destFile = protectedFile,
            userPassword = secretPassword
        )

        assertTrue(result.exists())
        assertTrue(result.length() > 0)

        // 1. Opening without password must fail
        var openWithoutPasswordFailed = false
        try {
            PDDocument.load(result, com.tom_roush.pdfbox.io.MemoryUsageSetting.setupTempFileOnly()).use {
                if (!it.isEncrypted) {
                    openWithoutPasswordFailed = false
                }
            }
        } catch (e: InvalidPasswordException) {
            openWithoutPasswordFailed = true
        } catch (e: Exception) {
            openWithoutPasswordFailed = true
        }
        assertTrue(openWithoutPasswordFailed)

        // 2. Opening with correct password succeeds and decrypts
        PDDocument.load(result, secretPassword, com.tom_roush.pdfbox.io.MemoryUsageSetting.setupTempFileOnly()).use { decDoc ->
            assertTrue(decDoc.isEncrypted)
            assertEquals(2, decDoc.numberOfPages)

            // Verify content
            val text = PDFTextStripper().getText(decDoc)
            assertTrue(text.contains("TOP SECRET FINANCIAL STATEMENT"))
        }

        // 3. Opening with wrong password fails
        var openWithWrongPasswordFailed = false
        try {
            PDDocument.load(result, "WrongPassword999!", com.tom_roush.pdfbox.io.MemoryUsageSetting.setupTempFileOnly()).use {
                openWithWrongPasswordFailed = false
            }
        } catch (e: InvalidPasswordException) {
            openWithWrongPasswordFailed = true
        } catch (e: Exception) {
            openWithWrongPasswordFailed = true
        }
        assertTrue(openWithWrongPasswordFailed)

        sourcePdf.delete()
        protectedFile.delete()
    }

    @Test
    fun testPdfProtectAlreadyEncryptedWorkflow() {
        // Create an encrypted PDF
        val initialEncryptedFile = File(context.cacheDir, "test_initial_encrypted.pdf")
        val doc = PDDocument()
        doc.addPage(com.tom_roush.pdfbox.pdmodel.PDPage())
        val initialPassword = "OldPassword123!"
        val spp = com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy(initialPassword + "_admin", initialPassword, com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission())
        spp.encryptionKeyLength = 256
        doc.protect(spp)
        doc.save(initialEncryptedFile)
        doc.close()

        val reProtectedFile = File(context.cacheDir, "test_reprotected.pdf")
        val newPassword = "NewSecretPassword456!"

        // Re-protect supplying the old password
        val result = PdfUtils.protectPdf(
            context = context,
            sourceUri = Uri.fromFile(initialEncryptedFile),
            destFile = reProtectedFile,
            userPassword = newPassword,
            existingPassword = initialPassword
        )

        assertTrue(result.exists())

        // Verify it opens with newPassword and does NOT open with initialPassword
        PDDocument.load(result, newPassword, com.tom_roush.pdfbox.io.MemoryUsageSetting.setupTempFileOnly()).use { vDoc ->
            assertTrue(vDoc.isEncrypted)
            assertEquals(1, vDoc.numberOfPages)
        }

        var oldPasswordRejected = false
        try {
            PDDocument.load(result, initialPassword, com.tom_roush.pdfbox.io.MemoryUsageSetting.setupTempFileOnly()).use {
            }
        } catch (e: InvalidPasswordException) {
            oldPasswordRejected = true
        } catch (e: Exception) {
            oldPasswordRejected = true
        }
        assertTrue(oldPasswordRejected)

        initialEncryptedFile.delete()
        reProtectedFile.delete()
    }

    @Test
    fun testPdfProtectViewModelWorkflow() {
        val vm = PdfToolViewModel(context)
        vm.navigateTo(com.example.model.Screen.MAIN)
        vm.navigateTo(com.example.model.Screen.PDF_PROTECT)
        assertEquals(com.example.model.Screen.PDF_PROTECT, vm.currentScreen.value)

        val samplePdf = File(context.cacheDir, "vm_protect_sample.pdf")
        val doc = PDDocument()
        doc.addPage(com.tom_roush.pdfbox.pdmodel.PDPage())
        doc.save(samplePdf)
        doc.close()

        vm.selectPdfForProtect(Uri.fromFile(samplePdf))
        drainAsyncTasks()
        assertNotNull(vm.protectItem.value)

        val testPass = "SecretKey789!"
        vm.setProtectPassword(testPass)
        vm.setProtectConfirmPassword(testPass)
        assertEquals(testPass, vm.protectPassword.value)
        assertEquals(testPass, vm.protectConfirmPassword.value)

        vm.protectSelectedPdf()
        drainAsyncTasks(20)

        val res = vm.operationResult.value
        assertNotNull(res)
        assertTrue(res!!.isSuccess)
        assertNotNull(res.file)
        assertTrue(res.file!!.exists())

        // Verify passwords cleared for security/privacy
        assertEquals("", vm.protectPassword.value)
        assertEquals("", vm.protectConfirmPassword.value)

        // Verify added to Recent Files
        vm.refreshRecentFiles()
        drainAsyncTasks()
        assertTrue(vm.recentFiles.value.any { it.canonicalPath == res.file!!.canonicalPath })

        // Clean up
        val createdFile = res.file!!
        vm.deleteRecentFile(createdFile) { _, _ -> }
        drainAsyncTasks()
        assertTrue(!createdFile.exists())

        samplePdf.delete()
    }

    @Test
    fun testPdfUnlockWithCorrectPassword() {
        // 1. Create and protect a 2-page PDF
        val protectedPdf = File(context.cacheDir, "test_unlock_source_prot.pdf")
        val doc = PDDocument()
        val p1 = com.tom_roush.pdfbox.pdmodel.PDPage()
        doc.addPage(p1)
        val cs = com.tom_roush.pdfbox.pdmodel.PDPageContentStream(doc, p1)
        cs.beginText()
        cs.setFont(com.tom_roush.pdfbox.pdmodel.font.PDType1Font.HELVETICA_BOLD, 16f)
        cs.newLineAtOffset(50f, 700f)
        cs.showText("UNLOCKED DOCUMENT VERIFICATION CONTENT")
        cs.endText()
        cs.close()

        val p2 = com.tom_roush.pdfbox.pdmodel.PDPage()
        doc.addPage(p2)

        val pass = "PasswordToUnlock123!"
        val spp = com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy(pass + "_admin", pass, com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission())
        spp.encryptionKeyLength = 256
        doc.protect(spp)
        doc.save(protectedPdf)
        doc.close()

        val unlockedPdf = File(context.cacheDir, "test_unlock_output_clean.pdf")

        // 2. Perform PDF Unlock
        val result = PdfUtils.unlockPdf(
            context = context,
            sourceUri = Uri.fromFile(protectedPdf),
            destFile = unlockedPdf,
            password = pass
        )

        assertTrue(result.exists())
        assertTrue(result.length() > 0L)

        // 3. Verify output document opens without password and is not encrypted
        PDDocument.load(result, com.tom_roush.pdfbox.io.MemoryUsageSetting.setupTempFileOnly()).use { cleanDoc ->
            assertTrue(!cleanDoc.isEncrypted)
            assertEquals(2, cleanDoc.numberOfPages)

            val text = PDFTextStripper().getText(cleanDoc)
            assertTrue(text.contains("UNLOCKED DOCUMENT VERIFICATION CONTENT"))
        }

        // 4. Verify original protected PDF remains unchanged and encrypted
        var originalStillEncrypted = false
        try {
            PDDocument.load(protectedPdf, com.tom_roush.pdfbox.io.MemoryUsageSetting.setupTempFileOnly()).use {
                originalStillEncrypted = it.isEncrypted
            }
        } catch (e: InvalidPasswordException) {
            originalStillEncrypted = true
        }
        assertTrue(originalStillEncrypted)

        protectedPdf.delete()
        unlockedPdf.delete()
    }

    @Test
    fun testPdfUnlockWithIncorrectPassword() {
        // Create protected PDF
        val protectedPdf = File(context.cacheDir, "test_wrong_pass_source.pdf")
        val doc = PDDocument()
        doc.addPage(com.tom_roush.pdfbox.pdmodel.PDPage())
        val actualPass = "CorrectPass123!"
        val spp = com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy(actualPass + "_admin", actualPass, com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission())
        spp.encryptionKeyLength = 256
        doc.protect(spp)
        doc.save(protectedPdf)
        doc.close()

        val unlockedPdf = File(context.cacheDir, "test_should_fail_unlock.pdf")

        var caughtIncorrectPass = false
        try {
            PdfUtils.unlockPdf(
                context = context,
                sourceUri = Uri.fromFile(protectedPdf),
                destFile = unlockedPdf,
                password = "WrongPassword999!"
            )
        } catch (e: IllegalStateException) {
            if (e.message?.contains("Incorrect password", ignoreCase = true) == true) {
                caughtIncorrectPass = true
            }
        }
        assertTrue(caughtIncorrectPass)
        assertTrue(!unlockedPdf.exists())

        protectedPdf.delete()
    }

    @Test
    fun testPdfUnlockAlreadyUnlockedDetection() {
        val plainPdf = File(context.cacheDir, "test_already_unlocked.pdf")
        val doc = PDDocument()
        doc.addPage(com.tom_roush.pdfbox.pdmodel.PDPage())
        doc.save(plainPdf)
        doc.close()

        val (isEncrypted, _) = PdfUtils.checkPdfEncryptionStatus(context, Uri.fromFile(plainPdf))
        assertTrue(!isEncrypted)

        var caughtAlreadyUnlocked = false
        try {
            PdfUtils.unlockPdf(
                context = context,
                sourceUri = Uri.fromFile(plainPdf),
                destFile = File(context.cacheDir, "dest_fail.pdf"),
                password = "any_password"
            )
        } catch (e: IllegalStateException) {
            if (e.message?.contains("already unlocked", ignoreCase = true) == true) {
                caughtAlreadyUnlocked = true
            }
        }
        assertTrue(caughtAlreadyUnlocked)

        plainPdf.delete()
    }

    @Test
    fun testPdfUnlockViewModelWorkflow() {
        val vm = PdfToolViewModel(context)
        vm.navigateTo(com.example.model.Screen.MAIN)
        vm.navigateTo(com.example.model.Screen.PDF_UNLOCK)
        assertEquals(com.example.model.Screen.PDF_UNLOCK, vm.currentScreen.value)

        // Create protected PDF
        val protectedPdf = File(context.cacheDir, "vm_unlock_prot.pdf")
        val doc = PDDocument()
        doc.addPage(com.tom_roush.pdfbox.pdmodel.PDPage())
        val pass = "VmUnlockPass123!"
        val spp = com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy(pass + "_admin", pass, com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission())
        spp.encryptionKeyLength = 256
        doc.protect(spp)
        doc.save(protectedPdf)
        doc.close()

        vm.selectPdfForUnlock(Uri.fromFile(protectedPdf))
        drainAsyncTasks()
        assertNotNull(vm.unlockItem.value)
        assertTrue(vm.unlockItem.value!!.isEncrypted)

        vm.setUnlockPassword(pass)
        assertEquals(pass, vm.unlockPassword.value)

        vm.unlockSelectedPdf()
        drainAsyncTasks(20)

        val res = vm.operationResult.value
        assertNotNull(res)
        assertTrue(res!!.isSuccess)
        assertNotNull(res.file)
        assertTrue(res.file!!.exists())

        // Verify password cleared from memory
        assertEquals("", vm.unlockPassword.value)

        // Verify added to Recent Files
        vm.refreshRecentFiles()
        drainAsyncTasks()
        assertTrue(vm.recentFiles.value.any { it.canonicalPath == res.file!!.canonicalPath })

        // Clean up
        val createdFile = res.file!!
        vm.deleteRecentFile(createdFile) { _, _ -> }
        drainAsyncTasks()
        assertTrue(!createdFile.exists())

        vm.clearUnlockSelection()
        assertTrue(vm.unlockItem.value == null)

        protectedPdf.delete()
    }

    @Test
    fun testPdfEditorTextAndImageAndDrawingExport() {
        // Create 2-page source PDF
        val srcPdf = File(context.cacheDir, "editor_test_source.pdf")
        val doc = PDDocument()
        doc.addPage(com.tom_roush.pdfbox.pdmodel.PDPage())
        doc.addPage(com.tom_roush.pdfbox.pdmodel.PDPage())
        doc.save(srcPdf)
        doc.close()

        val destPdf = File(context.cacheDir, "editor_test_output.pdf")

        // Create sample image
        val imgFile = File(context.cacheDir, "editor_test_img.jpg")
        val bmp = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        imgFile.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }

        val pages = listOf(
            EditorPageItem(pageIndex = 0, rotation = 0),
            EditorPageItem(pageIndex = 1, rotation = 0)
        )

        val elements = listOf(
            EditorElement(
                pageIndex = 0,
                type = EditorElementType.TEXT,
                normX = 0.1f,
                normY = 0.2f,
                normWidth = 0.4f,
                normHeight = 0.05f,
                text = "SPECIAL EDITED ANNOTATION",
                fontSizePt = 16f,
                isBold = true,
                isUnderline = true
            ),
            EditorElement(
                pageIndex = 0,
                type = EditorElementType.DRAW_PATH,
                normX = 0f,
                normY = 0f,
                pathPoints = listOf(PointF2D(0.1f, 0.5f), PointF2D(0.2f, 0.6f), PointF2D(0.3f, 0.5f))
            ),
            EditorElement(
                pageIndex = 0,
                type = EditorElementType.HYPERLINK,
                normX = 0.1f,
                normY = 0.3f,
                normWidth = 0.3f,
                normHeight = 0.05f,
                targetUrl = "https://example.com/editor"
            ),
            EditorElement(
                pageIndex = 0,
                type = EditorElementType.WHITEOUT,
                normX = 0.5f,
                normY = 0.5f,
                normWidth = 0.2f,
                normHeight = 0.1f
            ),
            EditorElement(
                pageIndex = 1,
                type = EditorElementType.IMAGE,
                normX = 0.1f,
                normY = 0.1f,
                normWidth = 0.4f,
                normHeight = 0.4f,
                imageFile = imgFile
            ),
            EditorElement(
                pageIndex = 1,
                type = EditorElementType.SHAPE,
                normX = 0.6f,
                normY = 0.6f,
                normWidth = 0.3f,
                normHeight = 0.2f,
                shapeType = EditorShapeType.RECTANGLE,
                fillColorArgb = 0xFF10B981L
            )
        )

        val result = PdfUtils.applyPdfEdits(
            context = context,
            sourceUri = Uri.fromFile(srcPdf),
            destFile = destPdf,
            pages = pages,
            elements = elements
        )

        assertTrue(result.exists())
        assertTrue(result.length() > 0L)

        // Verify output PDF content
        PDDocument.load(result, com.tom_roush.pdfbox.io.MemoryUsageSetting.setupTempFileOnly()).use { outDoc ->
            assertEquals(2, outDoc.numberOfPages)

            // Verify added text
            val text = PDFTextStripper().getText(outDoc)
            assertTrue(text.contains("SPECIAL EDITED ANNOTATION"))

            // Verify hyperlink annotation exists on page 0
            val page0 = outDoc.getPage(0)
            val hasHyperlink = page0.annotations.any { annot ->
                annot is PDAnnotationLink && (annot.action as? PDActionURI)?.uri == "https://example.com/editor"
            }
            assertTrue(hasHyperlink)
        }

        srcPdf.delete()
        destPdf.delete()
        imgFile.delete()
        bmp.recycle()
    }

    @Test
    fun testPdfEditorPageManagementOperations() {
        val srcPdf = File(context.cacheDir, "editor_pages_source.pdf")
        val doc = PDDocument()
        doc.addPage(com.tom_roush.pdfbox.pdmodel.PDPage())
        doc.addPage(com.tom_roush.pdfbox.pdmodel.PDPage())
        doc.addPage(com.tom_roush.pdfbox.pdmodel.PDPage())
        doc.save(srcPdf)
        doc.close()

        val destPdf = File(context.cacheDir, "editor_pages_output.pdf")

        // Page 0: rotate 90
        // Page 1: delete
        // Page 2: keep normal
        // Plus 1 blank inserted page
        val pages = listOf(
            EditorPageItem(pageIndex = 0, rotation = 90),
            EditorPageItem(pageIndex = 1, isDeleted = true),
            EditorPageItem(pageIndex = 2, rotation = 0),
            EditorPageItem(pageIndex = -1, isNewlyInserted = true)
        )

        val result = PdfUtils.applyPdfEdits(
            context = context,
            sourceUri = Uri.fromFile(srcPdf),
            destFile = destPdf,
            pages = pages,
            elements = emptyList()
        )

        assertTrue(result.exists())

        PDDocument.load(result, com.tom_roush.pdfbox.io.MemoryUsageSetting.setupTempFileOnly()).use { outDoc ->
            assertEquals(3, outDoc.numberOfPages)
            assertEquals(90, outDoc.getPage(0).rotation)
        }

        srcPdf.delete()
        destPdf.delete()
    }

    @Test
    fun testPdfEditorViewModelUndoRedoAndWorkflow() {
        val vm = PdfToolViewModel(context)
        vm.navigateTo(com.example.model.Screen.MAIN)
        vm.navigateTo(com.example.model.Screen.PDF_EDITOR)
        assertEquals(com.example.model.Screen.PDF_EDITOR, vm.currentScreen.value)

        val srcPdf = File(context.cacheDir, "vm_editor_source.pdf")
        val doc = PDDocument()
        doc.addPage(com.tom_roush.pdfbox.pdmodel.PDPage())
        doc.addPage(com.tom_roush.pdfbox.pdmodel.PDPage())
        doc.save(srcPdf)
        doc.close()

        vm.selectPdfForEditor(Uri.fromFile(srcPdf))
        drainAsyncTasks()

        assertEquals(2, vm.editorPages.value.size)

        // Add element
        val elem = EditorElement(
            pageIndex = 0,
            type = EditorElementType.TEXT,
            normX = 0.1f,
            normY = 0.1f,
            text = "Undoable Text"
        )
        vm.addEditorElement(elem)
        assertEquals(1, vm.editorElements.value.size)
        assertEquals(1, vm.editorUndoStack.value.size)

        // Test Undo
        vm.undoEditorAction()
        assertEquals(0, vm.editorElements.value.size)
        assertEquals(1, vm.editorRedoStack.value.size)

        // Test Redo
        vm.redoEditorAction()
        assertEquals(1, vm.editorElements.value.size)
        assertEquals(0, vm.editorRedoStack.value.size)

        // Test Page rotation
        vm.rotateCurrentEditorPage(90)
        assertEquals(90, vm.editorPages.value[0].rotation)

        // Save
        vm.saveEditedPdf()
        drainAsyncTasks(20)

        val res = vm.operationResult.value
        assertNotNull(res)
        assertTrue(res!!.isSuccess)
        assertNotNull(res.file)
        assertTrue(res.file!!.exists())

        // Verify in Recent Files
        vm.refreshRecentFiles()
        drainAsyncTasks()
        assertTrue(vm.recentFiles.value.any { it.canonicalPath == res.file!!.canonicalPath })

        // Clean up
        val createdFile = res.file!!
        vm.deleteRecentFile(createdFile) { _, _ -> }
        drainAsyncTasks()
        assertTrue(!createdFile.exists())

        vm.clearEditorSession()
        srcPdf.delete()
    }

    @Test
    fun testPdfToDocxConversionAndContentVerification() {
        // 1. Create a sample PDF with heading, paragraph, and table content
        val samplePdf = File(context.cacheDir, "test_word_conv_source.pdf")
        val doc = PDDocument()
        val page = PDPage(PDRectangle.A4)
        doc.addPage(page)

        val cs = PDPageContentStream(doc, page)
        cs.beginText()
        cs.setFont(com.tom_roush.pdfbox.pdmodel.font.PDType1Font.HELVETICA_BOLD, 18f)
        cs.newLineAtOffset(54f, 750f)
        cs.showText("CONVERSION VERIFICATION HEADING")
        cs.endText()

        cs.beginText()
        cs.setFont(com.tom_roush.pdfbox.pdmodel.font.PDType1Font.HELVETICA, 12f)
        cs.newLineAtOffset(54f, 710f)
        cs.showText("This is an editable paragraph in our document converter.")
        cs.endText()

        // Table rows
        cs.beginText()
        cs.setFont(com.tom_roush.pdfbox.pdmodel.font.PDType1Font.HELVETICA, 11f)
        cs.newLineAtOffset(54f, 650f)
        cs.showText("Item Name   Quantity   Price")
        cs.endText()

        cs.beginText()
        cs.setFont(com.tom_roush.pdfbox.pdmodel.font.PDType1Font.HELVETICA, 11f)
        cs.newLineAtOffset(54f, 630f)
        cs.showText("Widget Alpha   10   $25.00")
        cs.endText()

        cs.close()
        doc.save(samplePdf)
        doc.close()

        val destDocx = File(context.cacheDir, "test_word_conv_output.docx")

        // 2. Perform PDF to DOCX conversion
        val result = WordConverterUtils.convertPdfToDocx(
            context = context,
            pdfUri = Uri.fromFile(samplePdf),
            destDocxFile = destDocx
        )

        assertTrue(result.exists())
        assertTrue(result.length() > 0L)

        // 3. Verify DOCX structure using inspectDocx
        val (isValidDocx, isEncrypted, snippet) = WordConverterUtils.inspectDocx(context, Uri.fromFile(result))
        assertTrue(isValidDocx)
        assertFalse(isEncrypted)
        assertTrue(snippet.contains("CONVERSION VERIFICATION HEADING") || snippet.contains("editable paragraph"))

        samplePdf.delete()
        destDocx.delete()
    }

    @Test
    fun testDocxToPdfConversionAndContentVerification() {
        // 1. First generate a valid DOCX file
        val tempPdf = File(context.cacheDir, "temp_for_docx.pdf")
        val doc = PDDocument()
        val page = PDPage(PDRectangle.A4)
        doc.addPage(page)
        val cs = PDPageContentStream(doc, page)
        cs.beginText()
        cs.setFont(com.tom_roush.pdfbox.pdmodel.font.PDType1Font.HELVETICA_BOLD, 16f)
        cs.newLineAtOffset(54f, 750f)
        cs.showText("WORD TO PDF VERIFICATION TITLE")
        cs.endText()
        cs.beginText()
        cs.setFont(com.tom_roush.pdfbox.pdmodel.font.PDType1Font.HELVETICA, 12f)
        cs.newLineAtOffset(54f, 720f)
        cs.showText("Word document paragraph being transformed back into PDF format.")
        cs.endText()
        cs.close()
        doc.save(tempPdf)
        doc.close()

        val sourceDocx = File(context.cacheDir, "source_doc_for_pdf.docx")
        WordConverterUtils.convertPdfToDocx(context, Uri.fromFile(tempPdf), sourceDocx)
        assertTrue(sourceDocx.exists())

        val destPdf = File(context.cacheDir, "converted_back_result.pdf")

        // 2. Perform Word to PDF conversion
        val resultPdf = WordConverterUtils.convertDocxToPdf(
            context = context,
            docxUri = Uri.fromFile(sourceDocx),
            destPdfFile = destPdf
        )

        assertTrue(resultPdf.exists())
        assertTrue(resultPdf.length() > 0L)

        // 3. Verify output PDF
        PDDocument.load(resultPdf, com.tom_roush.pdfbox.io.MemoryUsageSetting.setupTempFileOnly()).use { vDoc ->
            assertTrue(vDoc.numberOfPages >= 1)
            val extracted = PDFTextStripper().getText(vDoc)
            assertTrue(extracted.contains("WORD TO PDF VERIFICATION TITLE"))
        }

        tempPdf.delete()
        sourceDocx.delete()
        destPdf.delete()
    }

    @Test
    fun testWordConverterViewModelWorkflow() {
        val vm = PdfToolViewModel(context)
        vm.navigateTo(com.example.model.Screen.MAIN)
        vm.navigateTo(com.example.model.Screen.WORD_CONVERTER)
        assertEquals(com.example.model.Screen.WORD_CONVERTER, vm.currentScreen.value)

        // 1. PDF to Word workflow
        val testPdf = File(context.cacheDir, "vm_word_test.pdf")
        val doc = PDDocument()
        val page = PDPage(PDRectangle.A4)
        doc.addPage(page)
        val cs = PDPageContentStream(doc, page)
        cs.beginText()
        cs.setFont(com.tom_roush.pdfbox.pdmodel.font.PDType1Font.HELVETICA, 14f)
        cs.newLineAtOffset(54f, 700f)
        cs.showText("ViewModel Word Conversion Test Content")
        cs.endText()
        cs.close()
        doc.save(testPdf)
        doc.close()

        vm.setWordConversionMode(WordConversionMode.PDF_TO_WORD)
        assertEquals(WordConversionMode.PDF_TO_WORD, vm.wordConversionMode.value)

        vm.selectDocumentForWordConverter(Uri.fromFile(testPdf))
        drainAsyncTasks()
        assertNotNull(vm.wordConverterItem.value)
        assertFalse(vm.wordConverterItem.value!!.isDocx)

        vm.convertWordOrPdf()
        drainAsyncTasks(20)

        val res = vm.operationResult.value
        assertNotNull(res)
        assertTrue(res!!.isSuccess)
        assertNotNull(res.file)
        assertTrue(res.file!!.exists())
        assertTrue(res.file!!.name.endsWith(".docx"))

        // Verify in Recent Files
        vm.refreshRecentFiles()
        drainAsyncTasks()
        assertTrue(vm.recentFiles.value.any { it.canonicalPath == res.file!!.canonicalPath })

        // Clean up
        val createdDocx = res.file!!
        vm.deleteRecentFile(createdDocx) { _, _ -> }
        drainAsyncTasks()
        assertTrue(!createdDocx.exists())

        testPdf.delete()
        vm.clearWordConverterSelection()
        assertTrue(vm.wordConverterItem.value == null)
    }
}
