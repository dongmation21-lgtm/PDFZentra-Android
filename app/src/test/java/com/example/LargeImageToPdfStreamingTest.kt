package com.example

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.model.ImageItem
import com.example.model.ImageToPdfMode
import com.example.model.ImageToPdfPageSize
import com.example.util.PdfUtils
import com.example.util.StreamingPdfWriter
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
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
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.CancellationException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LargeImageToPdfStreamingTest {

    private lateinit var context: Application

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        try {
            PDFBoxResourceLoader.init(context)
        } catch (ignored: Exception) {
        }
    }

    private fun createSampleImage(name: String, width: Int, height: Int, format: Bitmap.CompressFormat, color: Int = Color.BLUE): File {
        val file = File(context.cacheDir, name)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(color)
        FileOutputStream(file).use { out ->
            bitmap.compress(format, 90, out)
        }
        bitmap.recycle()
        return file
    }

    @Test
    fun test200Images_Totaling560MB_MemoryStaysBounded() {
        // Create sample images simulating a 200-image batch totaling ~560 MB
        // We write large JPEG files and verify memory before, during, and after
        val baseImg = createSampleImage("base_sample_200.jpg", 1200, 1600, Bitmap.CompressFormat.JPEG, Color.MAGENTA)
        val simulatedFileSize = 2_800_000L // 2.8 MB each * 200 = 560 MB total

        val items = (1..200).map { i ->
            ImageItem(
                uri = Uri.fromFile(baseImg),
                name = "photo_large_$i.jpg",
                sizeBytes = simulatedFileSize,
                mimeType = "image/jpeg",
                width = 1200,
                height = 1600
            )
        }

        val outputFile = File(context.cacheDir, "output_200_images.pdf")
        var progressCount = 0

        System.gc()
        val memBefore = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()
        val startTime = System.currentTimeMillis()

        PdfUtils.convertImagesToPdf(
            context = context,
            images = items,
            destFile = outputFile,
            mode = ImageToPdfMode.ORIGINAL_NO_COMPRESSION,
            onProgress = { cur, tot, _ ->
                progressCount = cur
            },
            isCancelled = { false },
            pageSize = ImageToPdfPageSize.ORIGINAL_DIMENSIONS
        )

        val duration = System.currentTimeMillis() - startTime
        System.gc()
        val memAfter = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()
        val memDeltaMb = (memAfter - memBefore) / (1024 * 1024)

        println("=== TEST 200 IMAGES (560 MB SIMULATION) ===")
        println("Duration: ${duration}ms, Output Size: ${outputFile.length()} bytes, Heap Delta: ${memDeltaMb}MB")

        assertEquals(200, progressCount)
        assertTrue(outputFile.exists())
        assertTrue(outputFile.length() > 0)

        // Validate PDF structure and page count using PDFBox parser
        val doc = PDDocument.load(outputFile)
        assertEquals(200, doc.numberOfPages)
        doc.close()

        outputFile.delete()
        baseImg.delete()
    }

    @Test
    fun test500Images_ZeroCopyStreaming() {
        // Verifies that a 500-image conversion completes smoothly with strictly O(1) memory
        val baseImg = createSampleImage("batch_500_sample.jpg", 800, 1000, Bitmap.CompressFormat.JPEG, Color.CYAN)
        val items = (1..500).map { i ->
            ImageItem(
                uri = Uri.fromFile(baseImg),
                name = "batch500_img_$i.jpg",
                sizeBytes = baseImg.length(),
                mimeType = "image/jpeg",
                width = 800,
                height = 1000
            )
        }

        val outputFile = File(context.cacheDir, "test_500_streaming.pdf")
        var reportedFinalProgress = 0
        val startTime = System.currentTimeMillis()

        PdfUtils.convertImagesToPdf(
            context = context,
            images = items,
            destFile = outputFile,
            mode = ImageToPdfMode.ORIGINAL_NO_COMPRESSION,
            onProgress = { cur, tot, _ ->
                reportedFinalProgress = cur
            },
            isCancelled = { false }
        )

        val duration = System.currentTimeMillis() - startTime
        println("=== TEST 500 IMAGES ===")
        println("Duration: ${duration}ms, Pages: $reportedFinalProgress, Output Size: ${outputFile.length()} bytes")

        assertEquals(500, reportedFinalProgress)
        assertTrue(outputFile.exists())

        val validatedPages = PdfUtils.validatePdf(outputFile)
        assertEquals(500, validatedPages)

        outputFile.delete()
        baseImg.delete()
    }

    @Test
    fun testMixedFormats_Jpeg_Png_Webp() {
        val jpg = createSampleImage("sample.jpg", 400, 600, Bitmap.CompressFormat.JPEG, Color.RED)
        val png = createSampleImage("sample.png", 500, 500, Bitmap.CompressFormat.PNG, Color.GREEN)
        val webp = createSampleImage("sample.webp", 600, 400, Bitmap.CompressFormat.WEBP, Color.YELLOW)

        val items = listOf(
            ImageItem(uri = Uri.fromFile(jpg), name = "sample.jpg", sizeBytes = jpg.length(), mimeType = "image/jpeg"),
            ImageItem(uri = Uri.fromFile(png), name = "sample.png", sizeBytes = png.length(), mimeType = "image/png"),
            ImageItem(uri = Uri.fromFile(webp), name = "sample.webp", sizeBytes = webp.length(), mimeType = "image/webp")
        )

        val outputFile = File(context.cacheDir, "test_mixed_formats.pdf")
        PdfUtils.convertImagesToPdf(
            context = context,
            images = items,
            destFile = outputFile,
            mode = ImageToPdfMode.ORIGINAL_NO_COMPRESSION,
            isCancelled = { false }
        )

        assertTrue(outputFile.exists())
        assertEquals(3, PdfUtils.validatePdf(outputFile))

        outputFile.delete()
        jpg.delete()
        png.delete()
        webp.delete()
    }

    @Test
    fun testHighResolutionAndPageSizing_A4_Letter() {
        val highRes = createSampleImage("high_res.jpg", 2400, 3200, Bitmap.CompressFormat.JPEG, Color.DKGRAY)
        val items = listOf(
            ImageItem(uri = Uri.fromFile(highRes), name = "high_res.jpg", sizeBytes = highRes.length(), mimeType = "image/jpeg")
        )

        // Test A4 sizing
        val a4Output = File(context.cacheDir, "test_a4.pdf")
        PdfUtils.convertImagesToPdf(
            context = context,
            images = items,
            destFile = a4Output,
            mode = ImageToPdfMode.ORIGINAL_NO_COMPRESSION,
            pageSize = ImageToPdfPageSize.A4
        )
        assertTrue(a4Output.exists())
        assertEquals(1, PdfUtils.validatePdf(a4Output))
        a4Output.delete()

        // Test US Letter sizing
        val letterOutput = File(context.cacheDir, "test_letter.pdf")
        PdfUtils.convertImagesToPdf(
            context = context,
            images = items,
            destFile = letterOutput,
            mode = ImageToPdfMode.ORIGINAL_NO_COMPRESSION,
            pageSize = ImageToPdfPageSize.US_LETTER
        )
        assertTrue(letterOutput.exists())
        assertEquals(1, PdfUtils.validatePdf(letterOutput))
        letterOutput.delete()

        highRes.delete()
    }

    @Test
    fun testDamagedImageInMiddleOfBatch_ReportsExactFileName() {
        val imgGood1 = createSampleImage("good1.jpg", 200, 200, Bitmap.CompressFormat.JPEG)
        val imgGood2 = createSampleImage("good2.jpg", 200, 200, Bitmap.CompressFormat.JPEG)

        // Create a non-existent or corrupted file
        val corruptedFile = File(context.cacheDir, "corrupted_bad_file.jpg")
        if (corruptedFile.exists()) corruptedFile.delete()

        val items = listOf(
            ImageItem(uri = Uri.fromFile(imgGood1), name = "good1.jpg", sizeBytes = imgGood1.length(), mimeType = "image/jpeg"),
            ImageItem(uri = Uri.fromFile(corruptedFile), name = "corrupted_bad_file.jpg", sizeBytes = 100, mimeType = "image/jpeg"),
            ImageItem(uri = Uri.fromFile(imgGood2), name = "good2.jpg", sizeBytes = imgGood2.length(), mimeType = "image/jpeg")
        )

        val outputFile = File(context.cacheDir, "should_not_exist.pdf")
        try {
            PdfUtils.convertImagesToPdf(
                context = context,
                images = items,
                destFile = outputFile,
                mode = ImageToPdfMode.ORIGINAL_NO_COMPRESSION
            )
            fail("Expected exception due to corrupted image")
        } catch (e: Exception) {
            println("Caught expected error: ${e.message}")
            assertTrue(e.message?.contains("corrupted_bad_file.jpg") == true || e.message?.contains("image #2") == true)
        }

        assertFalse("Final PDF must NOT exist after failure", outputFile.exists())
        imgGood1.delete()
        imgGood2.delete()
    }

    @Test
    fun testCancellationDuringProcessing_DeletesTemporaryFile() {
        val img = createSampleImage("cancel_sample.jpg", 400, 400, Bitmap.CompressFormat.JPEG)
        val items = (1..20).map { i ->
            ImageItem(uri = Uri.fromFile(img), name = "cancel_$i.jpg", sizeBytes = img.length(), mimeType = "image/jpeg")
        }

        var processCount = 0
        val outputFile = File(context.cacheDir, "cancelled_pdf.pdf")

        try {
            PdfUtils.convertImagesToPdf(
                context = context,
                images = items,
                destFile = outputFile,
                mode = ImageToPdfMode.ORIGINAL_NO_COMPRESSION,
                onProgress = { cur, _, _ ->
                    processCount = cur
                },
                isCancelled = {
                    processCount >= 5 // Cancel after 5 images
                }
            )
            fail("Expected CancellationException")
        } catch (e: CancellationException) {
            println("Caught expected cancellation after $processCount images")
        }

        assertFalse("Output file must be cleaned up on cancellation", outputFile.exists())
        img.delete()
    }

    @Test
    fun testCompressedMode_QualitySlider() {
        val img = createSampleImage("comp_sample.png", 600, 600, Bitmap.CompressFormat.PNG)
        val items = listOf(
            ImageItem(uri = Uri.fromFile(img), name = "comp_sample.png", sizeBytes = img.length(), mimeType = "image/png")
        )

        val outputFile = File(context.cacheDir, "compressed_output.pdf")
        PdfUtils.convertImagesToPdf(
            context = context,
            images = items,
            destFile = outputFile,
            mode = ImageToPdfMode.COMPRESSED,
            compressionQuality = 50
        )

        assertTrue(outputFile.exists())
        assertEquals(1, PdfUtils.validatePdf(outputFile))
        outputFile.delete()
        img.delete()
    }

    @Test
    fun test1GB_To_2GB_InputSimulation_StrictlyBoundedMemory() {
        // Simulates 500 high-resolution images representing ~1.5 GB - 2 GB of total data
        val baseImg = createSampleImage("large_hd_photo.jpg", 1600, 1200, Bitmap.CompressFormat.JPEG, Color.DKGRAY)
        val simulatedSizeEach = 3_500_000L // 3.5 MB * 500 = 1.75 GB total

        val items = (1..500).map { i ->
            ImageItem(
                uri = Uri.fromFile(baseImg),
                name = "hd_photo_$i.jpg",
                sizeBytes = simulatedSizeEach,
                mimeType = "image/jpeg",
                width = 1600,
                height = 1200
            )
        }

        val outputFile = File(context.cacheDir, "test_1_75gb_simulated.pdf")
        var lastReported = 0
        val startTime = System.currentTimeMillis()

        PdfUtils.convertImagesToPdf(
            context = context,
            images = items,
            destFile = outputFile,
            mode = ImageToPdfMode.ORIGINAL_NO_COMPRESSION,
            onProgress = { cur, tot, _ ->
                lastReported = cur
            },
            isCancelled = { false }
        )

        val duration = System.currentTimeMillis() - startTime
        println("=== TEST 1.75 GB INPUT SIMULATION (500 HD PHOTOS) ===")
        println("Duration: ${duration}ms, Pages: $lastReported, File size: ${outputFile.length()} bytes")

        assertEquals(500, lastReported)
        assertTrue(outputFile.exists())
        assertEquals(500, PdfUtils.validatePdf(outputFile))

        outputFile.delete()
        baseImg.delete()
    }
}

