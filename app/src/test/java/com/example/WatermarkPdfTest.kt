package com.example

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.model.WatermarkConfig
import com.example.model.WatermarkFont
import com.example.model.WatermarkLayer
import com.example.model.WatermarkPageScope
import com.example.model.WatermarkPosition
import com.example.model.WatermarkType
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
class WatermarkPdfTest {

    private lateinit var context: Application

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        try {
            PDFBoxResourceLoader.init(context)
        } catch (ignored: Exception) {}
    }

    private fun createSamplePdf(file: File, pageCount: Int = 3): File {
        val doc = PDDocument()
        for (i in 0 until pageCount) {
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 14f)
                cs.newLineAtOffset(50f, 750f)
                cs.showText("Original Document Page ${i + 1} - Preserved Header and Content")
                cs.endText()
            }
        }
        doc.save(file)
        doc.close()
        return file
    }

    @Test
    fun testParsePageRange() {
        val range1 = WatermarkPdfUtils.parsePageRange("1-3, 5", 6)
        assertEquals(setOf(0, 1, 2, 4), range1)

        val range2 = WatermarkPdfUtils.parsePageRange("2, 4", 5)
        assertEquals(setOf(1, 3), range2)

        val rangeEmpty = WatermarkPdfUtils.parsePageRange("", 5)
        assertTrue(rangeEmpty.isEmpty())
    }

    @Test
    fun testGetTargetPages() {
        val total = 4
        val all = WatermarkPdfUtils.getTargetPages(WatermarkPageScope.ALL, "", total)
        assertEquals(setOf(0, 1, 2, 3), all)

        val odd = WatermarkPdfUtils.getTargetPages(WatermarkPageScope.ODD_ONLY, "", total)
        assertEquals(setOf(0, 2), odd) // Pages 1 and 3 (0-indexed 0, 2)

        val even = WatermarkPdfUtils.getTargetPages(WatermarkPageScope.EVEN_ONLY, "", total)
        assertEquals(setOf(1, 3), even) // Pages 2 and 4 (0-indexed 1, 3)

        val custom = WatermarkPdfUtils.getTargetPages(WatermarkPageScope.CUSTOM_RANGE, "2-3", total)
        assertEquals(setOf(1, 2), custom)
    }

    @Test
    fun testApplyTextWatermarkPreservesOriginalText() {
        val srcFile = File(context.cacheDir, "test_watermark_src.pdf")
        createSamplePdf(srcFile, pageCount = 3)

        val destFile = File(context.cacheDir, "test_watermark_output.pdf")
        val config = WatermarkConfig(
            type = WatermarkType.TEXT,
            text = "CONFIDENTIAL",
            font = WatermarkFont.HELVETICA_BOLD,
            fontSizePt = 50f,
            colorArgb = 0xFFDC2626L,
            opacity = 0.3f,
            rotationDeg = 45f,
            position = WatermarkPosition.CENTER,
            layer = WatermarkLayer.IN_FRONT,
            pageScope = WatermarkPageScope.ALL
        )

        val resultFile = WatermarkPdfUtils.applyWatermark(
            context = context,
            sourceUri = Uri.fromFile(srcFile),
            destFile = destFile,
            config = config
        )

        assertTrue("Output watermarked PDF must exist", resultFile.exists())
        assertTrue("Output watermarked PDF must not be empty", resultFile.length() > 0)

        // Verify with PDFBox
        val doc = PDDocument.load(resultFile)
        assertEquals(3, doc.numberOfPages)

        val stripper = PDFTextStripper()
        val extracted = stripper.getText(doc)
        assertTrue("Original Page 1 content preserved", extracted.contains("Original Document Page 1 - Preserved Header and Content"))
        assertTrue("Original Page 2 content preserved", extracted.contains("Original Document Page 2 - Preserved Header and Content"))
        assertTrue("Original Page 3 content preserved", extracted.contains("Original Document Page 3 - Preserved Header and Content"))
        assertTrue("Watermark text was embedded", extracted.contains("CONFIDENTIAL"))

        doc.close()
    }

    @Test
    fun testApplyWatermarkBehindContent() {
        val srcFile = File(context.cacheDir, "test_behind_src.pdf")
        createSamplePdf(srcFile, pageCount = 2)

        val destFile = File(context.cacheDir, "test_behind_output.pdf")
        val config = WatermarkConfig(
            type = WatermarkType.TEXT,
            text = "DRAFT",
            font = WatermarkFont.TIMES_BOLD,
            fontSizePt = 60f,
            colorArgb = 0xFF1E40AFL,
            opacity = 0.25f,
            rotationDeg = -45f,
            position = WatermarkPosition.CENTER,
            layer = WatermarkLayer.BEHIND,
            pageScope = WatermarkPageScope.ALL
        )

        val resultFile = WatermarkPdfUtils.applyWatermark(
            context = context,
            sourceUri = Uri.fromFile(srcFile),
            destFile = destFile,
            config = config
        )

        assertTrue(resultFile.exists())
        assertTrue(resultFile.length() > 0)

        val doc = PDDocument.load(resultFile)
        assertEquals(2, doc.numberOfPages)
        doc.close()
    }

    @Test
    fun testApplyImageWatermark() {
        val srcFile = File(context.cacheDir, "test_img_wm_src.pdf")
        createSamplePdf(srcFile, pageCount = 2)

        val logoFile = File(context.cacheDir, "sample_logo.png")
        val bmp = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint().apply { color = Color.BLUE }
        canvas.drawCircle(100f, 100f, 80f, paint)
        FileOutputStream(logoFile).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }

        val destFile = File(context.cacheDir, "test_img_wm_output.pdf")
        val config = WatermarkConfig(
            type = WatermarkType.IMAGE,
            imageFile = logoFile,
            imageScale = 0.4f,
            opacity = 0.5f,
            rotationDeg = 0f,
            position = WatermarkPosition.CENTER,
            layer = WatermarkLayer.IN_FRONT,
            pageScope = WatermarkPageScope.ODD_ONLY
        )

        val resultFile = WatermarkPdfUtils.applyWatermark(
            context = context,
            sourceUri = Uri.fromFile(srcFile),
            destFile = destFile,
            config = config
        )

        assertTrue(resultFile.exists())
        assertTrue(resultFile.length() > 0)

        val doc = PDDocument.load(resultFile)
        assertEquals(2, doc.numberOfPages)
        doc.close()
    }

    @Test
    fun testViewModelWatermarkWorkflow() {
        val srcFile = File(context.cacheDir, "vm_wm_src.pdf")
        createSamplePdf(srcFile, pageCount = 2)

        val viewModel = PdfToolViewModel(context)
        viewModel.loadPdfForWatermark(Uri.fromFile(srcFile))

        var retries = 0
        while (viewModel.watermarkPageCount.value == 0 && retries < 40) {
            Thread.sleep(50)
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
            retries++
        }

        assertEquals(2, viewModel.watermarkPageCount.value)
        assertEquals(0, viewModel.watermarkCurrentPageIndex.value)

        // Update config
        val newConfig = WatermarkConfig(text = "TOP SECRET", fontSizePt = 72f)
        viewModel.updateWatermarkConfig(newConfig)
        assertEquals("TOP SECRET", viewModel.watermarkConfig.value.text)
    }
}
