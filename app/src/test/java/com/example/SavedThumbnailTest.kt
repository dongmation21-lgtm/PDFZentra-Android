package com.example

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.model.SavedThumbnailInfo
import com.example.model.ThumbnailSelection
import com.example.model.ThumbnailSlot
import com.example.util.FileUtils
import com.example.util.SavedThumbnailManager
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
class SavedThumbnailTest {

    private lateinit var app: Application

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
        PDFBoxResourceLoader.init(app)
        SavedThumbnailManager.init(app)
        SavedThumbnailManager.resetLibrary(app)
    }

    private fun createSampleImage(name: String, width: Int = 400, height: Int = 300, color: Int = Color.BLUE): File {
        val file = File(app.cacheDir, name)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(color)
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
        }
        bitmap.recycle()
        return file
    }

    private fun createSamplePdf(name: String, pageCount: Int = 2): File {
        val outputDir = FileUtils.createOutputDir(app)
        val file = File(outputDir, name)
        PDDocument().use { doc ->
            for (i in 0 until pageCount) {
                doc.addPage(PDPage(PDRectangle(595f, 842f))) // A4 size
            }
            doc.save(file)
        }
        return file
    }

    @Test
    fun testFileNameSanitization() {
        assertEquals("My_Document.pdf", FileUtils.sanitizeFileName("My_Document"))
        assertEquals("My_Document.pdf", FileUtils.sanitizeFileName("My_Document.pdf"))
        assertEquals("Report_2026.pdf", FileUtils.sanitizeFileName("Report/2026"))
        assertEquals("Doc_Test.pdf", FileUtils.sanitizeFileName("Doc:Test*<?>|"))
        assertEquals("Images_To_PDF.pdf", FileUtils.sanitizeFileName(""))
        assertEquals("Images_To_PDF.pdf", FileUtils.sanitizeFileName("   "))
    }

    @Test
    fun testSaveThumbnailAAndB() {
        val fileA = createSampleImage("image_a.jpg", 600, 400, Color.RED)
        val fileB = createSampleImage("image_b.jpg", 800, 600, Color.GREEN)

        val resultA = SavedThumbnailManager.saveThumbnail(app, ThumbnailSlot.SLOT_A, Uri.fromFile(fileA), "Custom Cover A")
        assertTrue("Slot A save should succeed", resultA.isSuccess)

        val resultB = SavedThumbnailManager.saveThumbnail(app, ThumbnailSlot.SLOT_B, Uri.fromFile(fileB), "Custom Cover B")
        assertTrue("Slot B save should succeed", resultB.isSuccess)

        val thumbA = SavedThumbnailManager.thumbnailA.value
        assertNotNull("Thumbnail A must not be null", thumbA)
        assertEquals("Custom Cover A", thumbA?.title)
        assertTrue("File A must exist in app storage", thumbA?.file?.exists() == true)

        val thumbB = SavedThumbnailManager.thumbnailB.value
        assertNotNull("Thumbnail B must not be null", thumbB)
        assertEquals("Custom Cover B", thumbB?.title)
        assertTrue("File B must exist in app storage", thumbB?.file?.exists() == true)
    }

    @Test
    fun testIndependentReplacement() {
        val fileA1 = createSampleImage("image_a1.jpg", 400, 300, Color.RED)
        val fileB = createSampleImage("image_b.jpg", 500, 500, Color.BLUE)
        val fileA2 = createSampleImage("image_a2.jpg", 700, 700, Color.YELLOW)

        SavedThumbnailManager.saveThumbnail(app, ThumbnailSlot.SLOT_A, Uri.fromFile(fileA1), "Initial A")
        SavedThumbnailManager.saveThumbnail(app, ThumbnailSlot.SLOT_B, Uri.fromFile(fileB), "Stable B")

        // Replace only slot A
        SavedThumbnailManager.saveThumbnail(app, ThumbnailSlot.SLOT_A, Uri.fromFile(fileA2), "Replaced A")

        val thumbA = SavedThumbnailManager.thumbnailA.value
        val thumbB = SavedThumbnailManager.thumbnailB.value

        assertEquals("Replaced A", thumbA?.title)
        assertEquals("Stable B", thumbB?.title)
    }

    @Test
    fun testPersistenceAcrossReload() {
        val fileA = createSampleImage("persist_a.jpg", 640, 480, Color.MAGENTA)
        SavedThumbnailManager.saveThumbnail(app, ThumbnailSlot.SLOT_A, Uri.fromFile(fileA), "Persistent A")

        // Re-initialize manager simulating app restart
        SavedThumbnailManager.init(app)

        val reloadedA = SavedThumbnailManager.thumbnailA.value
        assertNotNull("Thumbnail A must persist across restart", reloadedA)
        assertEquals("Persistent A", reloadedA?.title)
        assertTrue("Persistent file must exist", reloadedA?.file?.exists() == true)
    }

    @Test
    fun testAssociateThumbnailWithPdfWithoutModifyingPdfContents() {
        val imgFile = createSampleImage("cover.jpg", 500, 400, Color.CYAN)
        SavedThumbnailManager.saveThumbnail(app, ThumbnailSlot.SLOT_A, Uri.fromFile(imgFile), "Test Cover")

        val pdfFile = createSamplePdf("SampleDoc.pdf", 3)
        val originalPdfLength = pdfFile.length()

        // Verify PDF before association has 3 pages
        PDDocument.load(pdfFile).use { doc ->
            assertEquals(3, doc.numberOfPages)
            val p0 = doc.getPage(0)
            assertEquals(595f, p0.mediaBox.width, 0.01f)
            assertEquals(842f, p0.mediaBox.height, 0.01f)
        }

        // Associate Thumbnail A
        val companion = SavedThumbnailManager.associateThumbnailWithPdf(
            context = app,
            pdfFile = pdfFile,
            selection = ThumbnailSelection.SLOT_A
        )

        assertNotNull("Companion thumbnail must be generated", companion)
        assertTrue("Companion thumbnail file must exist", companion?.exists() == true)
        assertEquals("SampleDoc.thumb.jpg", companion?.name)

        // STRICT REQUIREMENT VERIFICATION:
        // PDF file content and page count must be 100% UNTOUCHED
        assertEquals(originalPdfLength, pdfFile.length())
        PDDocument.load(pdfFile).use { doc ->
            assertEquals("Page count must remain exactly 3 (zero inserted pages)", 3, doc.numberOfPages)
            val p0 = doc.getPage(0)
            assertEquals(595f, p0.mediaBox.width, 0.01f)
            assertEquals(842f, p0.mediaBox.height, 0.01f)
        }

        // Verify retrieval via getAssociatedThumbnail
        val retrieved = SavedThumbnailManager.getAssociatedThumbnail(app, pdfFile)
        assertNotNull(retrieved)
        assertEquals(companion?.absolutePath, retrieved?.absolutePath)
    }

    @Test
    fun testPdfDeletionCleansCompanionWithoutAffectingMasterLibrary() {
        val imgFile = createSampleImage("master_a.jpg", 400, 400, Color.RED)
        SavedThumbnailManager.saveThumbnail(app, ThumbnailSlot.SLOT_A, Uri.fromFile(imgFile), "Master Cover")

        val pdfFile = createSamplePdf("DeleteTest.pdf", 1)
        val companion = SavedThumbnailManager.associateThumbnailWithPdf(app, pdfFile, ThumbnailSelection.SLOT_A)
        assertNotNull(companion)
        assertTrue(companion!!.exists())

        // Delete the PDF using FileUtils
        FileUtils.deleteGeneratedPdf(app, pdfFile)

        assertFalse("PDF must be deleted", pdfFile.exists())
        assertFalse("Companion thumbnail must be deleted", companion.exists())
        assertNull("Association must be removed", SavedThumbnailManager.getAssociatedThumbnail(app, pdfFile))

        // Master thumbnail library must remain completely unaffected
        val masterA = SavedThumbnailManager.thumbnailA.value
        assertNotNull("Master Thumbnail A must remain intact", masterA)
        assertTrue("Master file must still exist", masterA?.file?.exists() == true)
    }

    @Test
    fun testResetLibrary() {
        val fileA = createSampleImage("reset_a.jpg", 300, 300)
        val fileB = createSampleImage("reset_b.jpg", 300, 300)

        SavedThumbnailManager.saveThumbnail(app, ThumbnailSlot.SLOT_A, Uri.fromFile(fileA), "A")
        SavedThumbnailManager.saveThumbnail(app, ThumbnailSlot.SLOT_B, Uri.fromFile(fileB), "B")

        SavedThumbnailManager.resetLibrary(app)

        assertNull("Slot A should be null after reset", SavedThumbnailManager.thumbnailA.value)
        assertNull("Slot B should be null after reset", SavedThumbnailManager.thumbnailB.value)
    }

    @Test
    fun testInvalidOrNonImageFileFailsGracefully() {
        // Create an invalid/corrupted non-image file
        val textFile = File(app.cacheDir, "not_an_image.txt")
        textFile.writeText("This is plain text and not a JPEG or PNG image.")

        val result = SavedThumbnailManager.saveThumbnail(app, ThumbnailSlot.SLOT_A, Uri.fromFile(textFile), "Bad File")
        assertTrue("Save thumbnail with non-image must fail", result.isFailure)
        val exception = result.exceptionOrNull()
        assertNotNull("Exception must be provided", exception)
        assertTrue(
            "Error message should explain format issue",
            exception?.message?.contains("valid", ignoreCase = true) == true ||
            exception?.message?.contains("image", ignoreCase = true) == true
        )

        // Ensure slot A remains empty / null
        assertNull("Slot A must not be populated by invalid file", SavedThumbnailManager.thumbnailA.value)
    }

    @Test
    fun testSlotBPersistenceAndReplacement() {
        val fileB1 = createSampleImage("b1.jpg", 320, 240, Color.BLACK)
        val fileB2 = createSampleImage("b2.jpg", 480, 360, Color.YELLOW)

        // Save B1
        val res1 = SavedThumbnailManager.saveThumbnail(app, ThumbnailSlot.SLOT_B, Uri.fromFile(fileB1), "Cover B1")
        assertTrue(res1.isSuccess)
        assertEquals("Cover B1", SavedThumbnailManager.thumbnailB.value?.title)

        // Reload simulating app restart
        SavedThumbnailManager.init(app)
        val reloadedB1 = SavedThumbnailManager.thumbnailB.value
        assertNotNull("Slot B must persist across app restart", reloadedB1)
        assertEquals("Cover B1", reloadedB1?.title)

        // Replace with B2
        val res2 = SavedThumbnailManager.saveThumbnail(app, ThumbnailSlot.SLOT_B, Uri.fromFile(fileB2), "Cover B2 Replaced")
        assertTrue(res2.isSuccess)
        val replacedB = SavedThumbnailManager.thumbnailB.value
        assertEquals("Cover B2 Replaced", replacedB?.title)
        assertTrue(replacedB?.file?.exists() == true)

        // Reload again to confirm replacement persists
        SavedThumbnailManager.init(app)
        val reloadedB2 = SavedThumbnailManager.thumbnailB.value
        assertEquals("Cover B2 Replaced", reloadedB2?.title)
    }
}
