package com.example

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.model.SignatureCreationMode
import com.example.model.SignatureItem
import com.example.model.TypedSignatureStyle
import com.example.util.PdfSignUtils
import com.example.util.PdfUtils
import com.example.viewmodel.PdfToolViewModel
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
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PdfSignTest {

    private lateinit var context: Application

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        try {
            PDFBoxResourceLoader.init(context)
        } catch (ignored: Exception) {}
    }

    private fun createSamplePdf(file: File, pageCount: Int = 2): File {
        val doc = PDDocument()
        for (i in 0 until pageCount) {
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 14f)
                cs.newLineAtOffset(50f, 750f)
                cs.showText("Sample Document Page ${i + 1} - Preserved Original Text")
                cs.endText()
            }
        }
        doc.save(file)
        doc.close()
        return file
    }

    @Test
    fun testGenerateTypedSignature() {
        val sigFile = PdfSignUtils.generateTypedSignature(
            context = context,
            text = "Jane Doe",
            style = TypedSignatureStyle.CURSIVE,
            colorArgb = Color.BLACK
        )

        assertTrue("Generated signature file must exist", sigFile.exists())
        assertTrue("Generated signature file must have content", sigFile.length() > 0)
    }

    @Test
    fun testGenerateDateStampSignature() {
        val sigFile = PdfSignUtils.generateTypedSignature(
            context = context,
            text = "John Smith",
            style = TypedSignatureStyle.DATE_STAMP,
            colorArgb = Color.BLUE
        )

        assertTrue("Date stamp signature file must exist", sigFile.exists())
        assertTrue("Date stamp signature file must have content", sigFile.length() > 0)
    }

    @Test
    fun testSaveDrawnSignature() {
        val bmp = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint().apply {
            color = Color.BLACK
            strokeWidth = 6f
        }
        canvas.drawLine(50f, 100f, 350f, 100f, paint)

        val sigFile = PdfSignUtils.saveDrawnSignature(context, bmp)
        assertTrue("Drawn signature file must exist", sigFile.exists())
        assertTrue("Drawn signature file must have content", sigFile.length() > 0)
    }

    @Test
    fun testSignPdfDocumentPreservesOriginalTextAndPages() {
        val srcFile = File(context.cacheDir, "test_source.pdf")
        createSamplePdf(srcFile, pageCount = 3)

        val sigFile1 = PdfSignUtils.generateTypedSignature(
            context = context,
            text = "Alice Director",
            style = TypedSignatureStyle.CALLIGRAPHY,
            colorArgb = Color.BLACK
        )

        val sigFile2 = PdfSignUtils.generateTypedSignature(
            context = context,
            text = "Bob Manager",
            style = TypedSignatureStyle.DATE_STAMP,
            colorArgb = Color.DKGRAY
        )

        val signatures = listOf(
            SignatureItem(
                pageIndex = 0,
                normX = 0.5f,
                normY = 0.8f,
                normWidth = 0.35f,
                normHeight = 0.12f,
                bitmapFile = sigFile1,
                mode = SignatureCreationMode.TYPE,
                label = "Alice Signature"
            ),
            SignatureItem(
                pageIndex = 2,
                normX = 0.1f,
                normY = 0.85f,
                normWidth = 0.35f,
                normHeight = 0.12f,
                bitmapFile = sigFile2,
                mode = SignatureCreationMode.TYPE,
                label = "Bob Date Stamp"
            )
        )

        val destFile = File(context.cacheDir, "test_signed_output.pdf")
        val signedFile = PdfSignUtils.signPdfDocument(
            context = context,
            sourceUri = Uri.fromFile(srcFile),
            destFile = destFile,
            signatures = signatures
        )

        assertTrue("Signed PDF must exist", signedFile.exists())
        assertTrue("Signed PDF must not be empty", signedFile.length() > 0)

        // Verify with PDFBox that all 3 pages exist and original text is 100% intact
        val resultDoc = PDDocument.load(signedFile)
        assertEquals("Signed document must retain all 3 pages", 3, resultDoc.numberOfPages)

        val stripper = PDFTextStripper()
        val extractedText = stripper.getText(resultDoc)
        assertTrue("Must preserve Page 1 text", extractedText.contains("Sample Document Page 1 - Preserved Original Text"))
        assertTrue("Must preserve Page 2 text", extractedText.contains("Sample Document Page 2 - Preserved Original Text"))
        assertTrue("Must preserve Page 3 text", extractedText.contains("Sample Document Page 3 - Preserved Original Text"))

        resultDoc.close()
    }

    @Test
    fun testViewModelPdfSignWorkflow() {
        val srcFile = File(context.cacheDir, "vm_test_source.pdf")
        createSamplePdf(srcFile, pageCount = 2)

        val viewModel = PdfToolViewModel(context)
        viewModel.loadPdfForSigning(Uri.fromFile(srcFile))

        // Await asynchronous IO load
        var retries = 0
        while (viewModel.signPageCount.value == 0 && retries < 40) {
            Thread.sleep(50)
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
            retries++
        }

        assertEquals(2, viewModel.signPageCount.value)
        assertEquals(0, viewModel.signCurrentPageIndex.value)

        val sigFile = PdfSignUtils.generateTypedSignature(
            context = context,
            text = "Test Signer",
            style = TypedSignatureStyle.CURSIVE,
            colorArgb = Color.BLACK
        )

        viewModel.addSignatureToDocument(sigFile, SignatureCreationMode.TYPE, "Test Signer")
        assertEquals(1, viewModel.signSignatures.value.size)

        val placed = viewModel.signSignatures.value[0]
        assertEquals(0, placed.pageIndex)

        // Test duplicate
        viewModel.duplicateSignature(placed.id)
        assertEquals(2, viewModel.signSignatures.value.size)

        // Test remove
        val dupId = viewModel.signSignatures.value[1].id
        viewModel.removeSignature(dupId)
        assertEquals(1, viewModel.signSignatures.value.size)
    }
}
