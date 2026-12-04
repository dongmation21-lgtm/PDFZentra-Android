package com.example

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.model.EditorElement
import com.example.model.EditorElementType
import com.example.model.EditorPageItem
import com.example.model.PdfCompressionLevel
import com.example.model.PdfItem
import com.example.model.WatermarkConfig
import com.example.model.WatermarkPosition
import com.example.model.WatermarkType
import com.example.util.FileUtils
import com.example.util.PdfUtils
import com.example.util.ThumbnailManager
import com.example.util.WatermarkPdfUtils
import com.example.viewmodel.PdfToolViewModel
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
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
class AuditRepairsTest {

    private lateinit var context: Application

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        try {
            PDFBoxResourceLoader.init(context)
        } catch (_: Exception) {}
    }

    private fun createSamplePdf(file: File, pageCount: Int = 1): File {
        val doc = PDDocument()
        for (i in 0 until pageCount) {
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA_BOLD, 16f)
                cs.newLineAtOffset(50f, 750f)
                cs.showText("Page ${i + 1} Original Content")
                cs.endText()
            }
        }
        doc.save(file)
        doc.close()
        return file
    }

    @Test
    fun testThumbnailManagerNotifiesOnFailureToPreventInfiniteLoading() {
        val bogusUri = Uri.parse("content://media/non_existent_image_12345.jpg")
        var callbackReceived = false
        var loadedBitmap: Bitmap? = "not_null_flag" as? Bitmap
        val latch = java.util.concurrent.CountDownLatch(1)

        ThumbnailManager.loadThumbnail(context, bogusUri) { bmp ->
            callbackReceived = true
            loadedBitmap = bmp
            latch.countDown()
        }

        var retries = 0
        while (latch.count > 0 && retries < 40) {
            Thread.sleep(50)
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
            retries++
        }

        assertTrue("loadThumbnail callback must be invoked even when image decoding fails", callbackReceived)
        assertTrue("loadedBitmap should be null for non-existent image", loadedBitmap == null)
    }

    @Test
    fun testSanitizeFileNameSupportsExtensionsAndSpecialChars() {
        assertEquals("report.pdf", FileUtils.sanitizeFileName("report"))
        assertEquals("report.pdf", FileUtils.sanitizeFileName("report.pdf"))
        assertEquals("my_safe_doc.pdf", FileUtils.sanitizeFileName("my/safe:doc*"))
        assertEquals("document.docx", FileUtils.sanitizeFileName("document", expectedExtension = "docx"))
        assertEquals("document.docx", FileUtils.sanitizeFileName("document.docx", expectedExtension = "docx"))
        assertEquals("Images_To_PDF.pdf", FileUtils.sanitizeFileName("   ", defaultName = "Images_To_PDF.pdf"))
    }

    @Test
    fun testApplyPdfEditsHandlesCroppedPdfWithNonZeroOrigin() {
        val srcFile = File(context.cacheDir, "cropped_page_test.pdf")
        val doc = PDDocument()
        val page = PDPage(PDRectangle(0f, 0f, 600f, 800f))
        // Set a cropBox with non-zero lowerLeft offset (e.g. 50, 50, 550, 750)
        page.cropBox = PDRectangle(50f, 50f, 500f, 700f)
        doc.addPage(page)
        doc.save(srcFile)
        doc.close()

        val destFile = File(context.cacheDir, "cropped_edited_out.pdf")
        val pageItem = EditorPageItem(
            pageIndex = 0,
            rotation = 0,
            widthPt = 500f,
            heightPt = 700f
        )
        val textElem = EditorElement(
            pageIndex = 0,
            type = EditorElementType.TEXT,
            text = "Annotated Text Inside CropBox",
            normX = 0.2f,
            normY = 0.2f,
            normWidth = 0.4f,
            normHeight = 0.05f
        )

        PdfUtils.applyPdfEdits(
            context = context,
            sourceUri = Uri.fromFile(srcFile),
            destFile = destFile,
            pages = listOf(pageItem),
            elements = listOf(textElem)
        )

        assertTrue(destFile.exists())
        assertTrue(destFile.length() > 0)

        PDDocument.load(destFile).use { resDoc ->
            val text = PDFTextStripper().getText(resDoc)
            assertTrue("Annotated text must exist in the saved PDF", text.contains("Annotated Text Inside CropBox"))
        }

        srcFile.delete()
        destFile.delete()
    }

    @Test
    fun testWatermarkPdfUtilsRecyclesImageBitmapSafely() {
        val srcFile = File(context.cacheDir, "watermark_src_test.pdf")
        createSamplePdf(srcFile, pageCount = 1)

        val bmpFile = File(context.cacheDir, "watermark_logo.png")
        val bmp = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.RED)
        FileOutputStream(bmpFile).use { out -> bmp.compress(Bitmap.CompressFormat.PNG, 100, out) }
        bmp.recycle()

        val destFile = File(context.cacheDir, "watermark_out_test.pdf")
        val config = WatermarkConfig(
            type = WatermarkType.IMAGE,
            imageFile = bmpFile,
            position = WatermarkPosition.CENTER,
            opacity = 0.5f
        )

        val resultFile = WatermarkPdfUtils.applyWatermark(
            context = context,
            sourceUri = Uri.fromFile(srcFile),
            destFile = destFile,
            config = config
        )

        assertTrue(resultFile.exists())
        assertTrue(resultFile.length() > 0)

        srcFile.delete()
        bmpFile.delete()
        destFile.delete()
    }

    @Test
    fun testCompressPdfHandlesDocumentsGracefully() {
        val srcFile = File(context.cacheDir, "compress_test.pdf")
        createSamplePdf(srcFile, pageCount = 2)

        val destFile = File(context.cacheDir, "compressed_out.pdf")
        val result = PdfUtils.compressPdf(
            context = context,
            sourceUri = Uri.fromFile(srcFile),
            destFile = destFile,
            level = PdfCompressionLevel.BALANCED
        )

        assertTrue(result.exists())
        assertTrue(result.length() > 0)

        srcFile.delete()
        destFile.delete()
    }
}
