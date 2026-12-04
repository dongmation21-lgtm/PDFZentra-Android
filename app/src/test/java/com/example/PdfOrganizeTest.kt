package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.model.OrganizePageItem
import com.example.util.PdfOrganizeUtils
import com.example.util.PdfUtils
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PdfOrganizeTest {

    private lateinit var context: Application

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        try {
            PDFBoxResourceLoader.init(context)
        } catch (ignored: Exception) {}
    }

    private fun createSamplePdf(file: File, pageCount: Int = 4): File {
        val doc = PDDocument()
        for (i in 0 until pageCount) {
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA_BOLD, 16f)
                cs.newLineAtOffset(50f, 750f)
                cs.showText("Original Page Content #${i + 1}")
                cs.endText()
            }
        }
        doc.save(file)
        doc.close()
        return file
    }

    @Test
    fun testReorderPages() {
        val srcFile = File(context.cacheDir, "test_reorder_src.pdf")
        createSamplePdf(srcFile, pageCount = 4)

        val destFile = File(context.cacheDir, "test_reorder_out.pdf")
        // Reverse order: 3, 2, 1, 0 (corresponds to pages 4, 3, 2, 1)
        val reorderedPages = listOf(
            OrganizePageItem(originalPageIndex = 3),
            OrganizePageItem(originalPageIndex = 2),
            OrganizePageItem(originalPageIndex = 1),
            OrganizePageItem(originalPageIndex = 0)
        )

        PdfOrganizeUtils.saveOrganizedPdf(
            sourceFile = srcFile,
            pages = reorderedPages,
            destFile = destFile
        )

        assertTrue("Output PDF must exist", destFile.exists())
        assertEquals(4, PdfUtils.validatePdf(destFile))

        val doc = PDDocument.load(destFile)
        val stripper = PDFTextStripper()
        stripper.startPage = 1
        stripper.endPage = 1
        val firstPageText = stripper.getText(doc)
        assertTrue("First page must be original page 4", firstPageText.contains("Original Page Content #4"))

        stripper.startPage = 4
        stripper.endPage = 4
        val lastPageText = stripper.getText(doc)
        assertTrue("Last page must be original page 1", lastPageText.contains("Original Page Content #1"))

        doc.close()
        destFile.delete()
        srcFile.delete()
    }

    @Test
    fun testRotatePages() {
        val srcFile = File(context.cacheDir, "test_rotate_src.pdf")
        createSamplePdf(srcFile, pageCount = 2)

        val destFile = File(context.cacheDir, "test_rotate_out.pdf")
        val pages = listOf(
            OrganizePageItem(originalPageIndex = 0, rotationOffset = 90),
            OrganizePageItem(originalPageIndex = 1, rotationOffset = 180)
        )

        PdfOrganizeUtils.saveOrganizedPdf(
            sourceFile = srcFile,
            pages = pages,
            destFile = destFile
        )

        assertTrue(destFile.exists())
        val doc = PDDocument.load(destFile)
        assertEquals(2, doc.numberOfPages)
        assertEquals(90, doc.getPage(0).rotation)
        assertEquals(180, doc.getPage(1).rotation)

        doc.close()
        destFile.delete()
        srcFile.delete()
    }

    @Test
    fun testDeletePages() {
        val srcFile = File(context.cacheDir, "test_delete_src.pdf")
        createSamplePdf(srcFile, pageCount = 4)

        val destFile = File(context.cacheDir, "test_delete_out.pdf")
        // Keep only pages 1 and 3 (0-indexed 0 and 2)
        val pages = listOf(
            OrganizePageItem(originalPageIndex = 0),
            OrganizePageItem(originalPageIndex = 2)
        )

        PdfOrganizeUtils.saveOrganizedPdf(
            sourceFile = srcFile,
            pages = pages,
            destFile = destFile
        )

        assertTrue(destFile.exists())
        assertEquals(2, PdfUtils.validatePdf(destFile))

        val doc = PDDocument.load(destFile)
        val stripper = PDFTextStripper()
        val text = stripper.getText(doc)
        assertTrue(text.contains("Original Page Content #1"))
        assertTrue(text.contains("Original Page Content #3"))
        assertTrue(!text.contains("Original Page Content #2"))
        assertTrue(!text.contains("Original Page Content #4"))

        doc.close()
        destFile.delete()
        srcFile.delete()
    }

    @Test
    fun testExtractPages() {
        val srcFile = File(context.cacheDir, "test_extract_src.pdf")
        createSamplePdf(srcFile, pageCount = 5)

        val destFile = File(context.cacheDir, "test_extract_out.pdf")
        val selectedPages = listOf(
            OrganizePageItem(originalPageIndex = 1),
            OrganizePageItem(originalPageIndex = 3)
        )

        PdfOrganizeUtils.extractPages(
            sourceFile = srcFile,
            selectedPages = selectedPages,
            destFile = destFile
        )

        assertTrue(destFile.exists())
        assertEquals(2, PdfUtils.validatePdf(destFile))

        val doc = PDDocument.load(destFile)
        val stripper = PDFTextStripper()
        val text = stripper.getText(doc)
        assertTrue(text.contains("Original Page Content #2"))
        assertTrue(text.contains("Original Page Content #4"))

        doc.close()
        destFile.delete()
        srcFile.delete()
    }

    @Test(expected = IllegalArgumentException::class)
    fun testPreventEmptyPdfSave() {
        val srcFile = File(context.cacheDir, "test_empty_src.pdf")
        createSamplePdf(srcFile, pageCount = 2)
        val destFile = File(context.cacheDir, "test_empty_out.pdf")

        try {
            PdfOrganizeUtils.saveOrganizedPdf(
                sourceFile = srcFile,
                pages = emptyList(),
                destFile = destFile
            )
        } finally {
            srcFile.delete()
            destFile.delete()
        }
    }
}
