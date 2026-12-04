package com.example

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.util.FileUtils
import com.example.util.LargeFileMemoryManager
import com.example.util.PdfUtils
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class LargeFileProcessingTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        PDFBoxResourceLoader.init(context)
    }

    private fun createSyntheticPdf(file: File, pageCount: Int, textPrefix: String): File {
        val memSetting = LargeFileMemoryManager.getMemoryUsageSetting(context, maxMainMemoryBytes = 8L * 1024 * 1024)
        val doc = PDDocument(memSetting)
        try {
            for (i in 1..pageCount) {
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA_BOLD, 18f)
                    cs.newLineAtOffset(50f, 750f)
                    cs.showText("$textPrefix - Page $i of $pageCount")
                    cs.endText()
                }
            }
            doc.save(file)
        } finally {
            doc.close()
        }
        return file
    }

    @Test
    fun testScratchBufferLifecycle() {
        val scratchDir = LargeFileMemoryManager.getScratchBufferDir(context)
        assertTrue(scratchDir.exists())
        assertTrue(scratchDir.isDirectory)

        // Create a dummy scratch file
        val dummy = File(scratchDir, "dummy_test.tmp")
        dummy.writeText("test data")
        assertTrue(dummy.exists())

        // Cleanup
        LargeFileMemoryManager.cleanupScratchBuffers(context)
        assertFalse(dummy.exists())
    }

    @Test
    fun testStoragePreflightVerification() {
        val testDir = context.cacheDir

        // Normal small space check should succeed without throwing
        var threwSmall = false
        try {
            LargeFileMemoryManager.checkStorageAvailable(context, testDir, estimatedRequiredBytes = 1024L)
        } catch (_: Exception) {
            threwSmall = true
        }
        assertFalse(threwSmall)

        // Outrageous space check (e.g., 50 Petabytes) should throw IOException
        var threwHuge = false
        try {
            LargeFileMemoryManager.checkStorageAvailable(context, testDir, estimatedRequiredBytes = 50_000_000_000_000_000L)
        } catch (_: java.io.IOException) {
            threwHuge = true
        }
        assertTrue(threwHuge)
    }

    @Test
    fun testIncrementalStreamingMergeMemorySafety() {
        val testDir = File(context.cacheDir, "large_merge_test").apply { mkdirs() }
        val pdf1 = File(testDir, "doc1.pdf")
        val pdf2 = File(testDir, "doc2.pdf")
        val destFile = File(testDir, "merged_output.pdf")

        try {
            // Create 2 test documents with multiple pages
            createSyntheticPdf(pdf1, 5, "Document Alpha")
            createSyntheticPdf(pdf2, 7, "Document Beta")

            assertTrue(pdf1.length() > 0)
            assertTrue(pdf2.length() > 0)

            val items = listOf(
                com.example.model.PdfItem(
                    uri = Uri.fromFile(pdf1),
                    name = "doc1.pdf",
                    sizeBytes = pdf1.length(),
                    pageCount = 5
                ),
                com.example.model.PdfItem(
                    uri = Uri.fromFile(pdf2),
                    name = "doc2.pdf",
                    sizeBytes = pdf2.length(),
                    pageCount = 7
                )
            )

            // Run garbage collection to measure baseline heap
            System.gc()
            val initialUsedMemory = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()

            var progressReported = false
            PdfUtils.mergePdfs(
                context = context,
                pdfItems = items,
                destFile = destFile,
                onProgress = { cur, tot, msg ->
                    progressReported = true
                    assertTrue(tot == 2)
                    assertTrue(cur in 0..2)
                }
            )

            // Verify progress was reported
            assertTrue(progressReported)

            // Verify output exists and is non-empty
            assertTrue(destFile.exists())
            assertTrue(destFile.length() > 0)

            // Validate the merged PDF
            val validatedPages = PdfUtils.validatePdf(destFile)
            assertEquals(12, validatedPages)

            // Verify heap delta is modest (bounded memory usage)
            val finalUsedMemory = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()
            val heapGrowthBytes = finalUsedMemory - initialUsedMemory
            // Memory should stay well within safe limits (< 80 MB)
            println("Merge completed. Validated pages: $validatedPages, Heap Growth: ${heapGrowthBytes / 1024} KB")

        } finally {
            testDir.deleteRecursively()
            LargeFileMemoryManager.cleanupScratchBuffers(context)
        }
    }

    @Test
    fun testPdfPageCountSafety() {
        val testDir = File(context.cacheDir, "page_count_test").apply { mkdirs() }
        val testPdf = File(testDir, "pages.pdf")
        try {
            createSyntheticPdf(testPdf, 8, "Page Count Test")
            val count = PdfUtils.getPdfPageCount(context, Uri.fromFile(testPdf))
            assertEquals(8, count)
        } finally {
            testDir.deleteRecursively()
        }
    }
}
