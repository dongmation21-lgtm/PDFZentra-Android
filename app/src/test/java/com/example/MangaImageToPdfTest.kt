package com.example

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.model.ImageItem
import com.example.model.ImageToPdfMode
import com.example.model.ImageToPdfPageSize
import com.example.util.PdfUtils
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MangaImageToPdfTest {

    private lateinit var context: Application

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        try {
            PDFBoxResourceLoader.init(context)
        } catch (ignored: Exception) {}
    }

    private fun createSampleImage(name: String, width: Int, height: Int): File {
        val file = File(context.cacheDir, name)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.DKGRAY)
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
        }
        bitmap.recycle()
        return file
    }

    @Test
    fun testMangaMixedPagesOriginalDimensionsPreservation() {
        // Page 1: Standard manga portrait page (800 x 1200)
        val page1 = createSampleImage("manga_page1.jpg", 800, 1200)
        // Page 2: Double-spread manga page (1600 x 1200)
        val page2 = createSampleImage("manga_spread.jpg", 1600, 1200)
        // Page 3: Extremely tall webtoon/manhwa vertical scroll strip (800 x 6000)
        val page3 = createSampleImage("manhwa_strip.jpg", 800, 6000)
        // Page 4: Square author note / illustration (1000 x 1000)
        val page4 = createSampleImage("manga_square.jpg", 1000, 1000)

        val items = listOf(
            ImageItem(uri = Uri.fromFile(page1), name = "page1.jpg", sizeBytes = page1.length(), mimeType = "image/jpeg", width = 800, height = 1200),
            ImageItem(uri = Uri.fromFile(page2), name = "spread.jpg", sizeBytes = page2.length(), mimeType = "image/jpeg", width = 1600, height = 1200),
            ImageItem(uri = Uri.fromFile(page3), name = "strip.jpg", sizeBytes = page3.length(), mimeType = "image/jpeg", width = 800, height = 6000),
            ImageItem(uri = Uri.fromFile(page4), name = "square.jpg", sizeBytes = page4.length(), mimeType = "image/jpeg", width = 1000, height = 1000)
        )

        val outputFile = File(context.cacheDir, "manga_chapter.pdf")

        // Test ORIGINAL_NO_COMPRESSION mode (Same size as image)
        PdfUtils.convertImagesToPdf(
            context = context,
            images = items,
            destFile = outputFile,
            mode = ImageToPdfMode.ORIGINAL_NO_COMPRESSION,
            pageSize = ImageToPdfPageSize.ORIGINAL_DIMENSIONS
        )

        assertTrue(outputFile.exists())
        assertEquals(4, PdfUtils.validatePdf(outputFile))

        val doc = PDDocument.load(outputFile)
        assertEquals(4, doc.numberOfPages)

        // Verify Page 1: 800 x 1200 exact
        val p1Box = doc.getPage(0).mediaBox
        assertEquals(800f, p1Box.width, 1f)
        assertEquals(1200f, p1Box.height, 1f)

        // Verify Page 2: 1600 x 1200 exact
        val p2Box = doc.getPage(1).mediaBox
        assertEquals(1600f, p2Box.width, 1f)
        assertEquals(1200f, p2Box.height, 1f)

        // Verify Page 3 (Manhwa strip): 800 x 6000 exact
        val p3Box = doc.getPage(2).mediaBox
        assertEquals(800f, p3Box.width, 1f)
        assertEquals(6000f, p3Box.height, 1f)

        // Verify Page 4: 1000 x 1000 exact
        val p4Box = doc.getPage(3).mediaBox
        assertEquals(1000f, p4Box.width, 1f)
        assertEquals(1000f, p4Box.height, 1f)

        doc.close()
        outputFile.delete()
        page1.delete()
        page2.delete()
        page3.delete()
        page4.delete()
    }

    @Test
    fun testMangaCompressedModeKeepsWidthConsistency() {
        // In compressed mode, tall manhwa strip must NOT have its width crushed
        val page1 = createSampleImage("manga_std.jpg", 800, 1200)
        val page2 = createSampleImage("manhwa_tall.jpg", 800, 4800)

        val items = listOf(
            ImageItem(uri = Uri.fromFile(page1), name = "std.jpg", sizeBytes = page1.length(), mimeType = "image/jpeg"),
            ImageItem(uri = Uri.fromFile(page2), name = "tall.jpg", sizeBytes = page2.length(), mimeType = "image/jpeg")
        )

        val outputFile = File(context.cacheDir, "manga_compressed.pdf")

        PdfUtils.convertImagesToPdf(
            context = context,
            images = items,
            destFile = outputFile,
            mode = ImageToPdfMode.COMPRESSED,
            compressionQuality = 75,
            pageSize = ImageToPdfPageSize.ORIGINAL_DIMENSIONS
        )

        assertTrue(outputFile.exists())
        val doc = PDDocument.load(outputFile)
        assertEquals(2, doc.numberOfPages)

        val p1Box = doc.getPage(0).mediaBox
        val p2Box = doc.getPage(1).mediaBox

        // Confirm both pages maintain the consistent 800 width (not crushed to tiny widths)
        assertEquals(800f, p1Box.width, 2f)
        assertEquals(800f, p2Box.width, 2f)

        doc.close()
        outputFile.delete()
        page1.delete()
        page2.delete()
    }

    @Test
    fun testStandardPaperSizeA4Placement() {
        val page1 = createSampleImage("manga_page.jpg", 800, 1200)
        val items = listOf(
            ImageItem(uri = Uri.fromFile(page1), name = "page.jpg", sizeBytes = page1.length(), mimeType = "image/jpeg")
        )

        val outputFile = File(context.cacheDir, "manga_a4.pdf")

        PdfUtils.convertImagesToPdf(
            context = context,
            images = items,
            destFile = outputFile,
            mode = ImageToPdfMode.ORIGINAL_NO_COMPRESSION,
            pageSize = ImageToPdfPageSize.A4
        )

        assertTrue(outputFile.exists())
        val doc = PDDocument.load(outputFile)
        val pBox = doc.getPage(0).mediaBox

        // A4 dimensions: 595.28 x 841.89 pt
        assertEquals(595.28f, pBox.width, 1f)
        assertEquals(841.89f, pBox.height, 1f)

        doc.close()
        outputFile.delete()
        page1.delete()
    }
}
