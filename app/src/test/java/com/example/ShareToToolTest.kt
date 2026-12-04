package com.example

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.model.AppTheme
import com.example.model.ImageItem
import com.example.model.ImageToPdfMode
import com.example.model.OperationResult
import com.example.model.PdfCompressionLevel
import com.example.model.PdfItem
import com.example.model.Screen
import com.example.model.ShareFileFormat
import com.example.model.ShareSourceOrigin
import com.example.model.ShareToolDestination
import com.example.model.ShareTransferState
import com.example.model.SignatureCreationMode
import com.example.model.SignatureItem
import com.example.model.TypedSignatureStyle
import com.example.model.WatermarkConfig
import com.example.model.WatermarkFont
import com.example.model.WatermarkLayer
import com.example.model.WatermarkPageScope
import com.example.model.WatermarkPosition
import com.example.model.WatermarkType
import com.example.model.WordConversionMode
import com.example.ui.HomeDashboardContent
import com.example.ui.RecentFilesScreen
import com.example.ui.ShareToToolScreen
import com.example.ui.components.OperationResultDialog
import com.example.ui.theme.MyApplicationTheme
import com.example.util.ExcelConverterUtils
import com.example.util.FileUtils
import com.example.util.PdfSignUtils
import com.example.util.PdfUtils
import com.example.util.ShareToToolManager
import com.example.util.WatermarkPdfUtils
import com.example.util.WordConverterUtils
import com.example.viewmodel.PdfToolViewModel
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class ShareToToolTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Application
    private val trackedFiles = mutableListOf<File>()

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        try {
            PDFBoxResourceLoader.init(context)
        } catch (_: Exception) {
        }
    }

    @After
    fun tearDown() {
        trackedFiles.forEach { file ->
            if (file.exists()) {
                file.delete()
            }
        }
        File(context.filesDir, "share_staging").listFiles()?.forEach { it.delete() }
    }

    private fun track(file: File): File {
        trackedFiles.add(file)
        return file
    }

    private fun awaitCondition(timeoutMs: Long = 10_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            ShadowLooper.idleMainLooper()
            if (predicate()) return
            Thread.sleep(25)
        }
        ShadowLooper.idleMainLooper()
        assertTrue("Timed out waiting for async condition", predicate())
    }

    private fun openShareToToolAndWait(
        vm: PdfToolViewModel,
        result: OperationResult
    ) {
        vm.openShareToToolFromOperationResult(result)
        awaitCondition {
            vm.shareToToolPayload.value != null || vm.shareTransferState.value is ShareTransferState.Error
        }
        assertNotNull(
            "Expected valid share payload but got error: ${vm.shareTransferState.value}",
            vm.shareToToolPayload.value
        )
    }

    private fun openShareToToolFilesAndWait(
        vm: PdfToolViewModel,
        files: List<File>,
        origin: ShareSourceOrigin = ShareSourceOrigin.TOOL_RESULT
    ) {
        vm.openShareToToolForFiles(files = files, origin = origin)
        awaitCondition {
            vm.shareToToolPayload.value != null || vm.shareTransferState.value is ShareTransferState.Error
        }
        assertNotNull(
            "Expected valid share payload but got error: ${vm.shareTransferState.value}",
            vm.shareToToolPayload.value
        )
    }

    private fun executeTransferAndWait(
        vm: PdfToolViewModel,
        destination: ShareToolDestination
    ): Boolean {
        val done = AtomicBoolean(false)
        val success = AtomicBoolean(false)
        vm.executeShareToTool(destination) { ok ->
            success.set(ok)
            done.set(true)
        }
        awaitCondition { done.get() }
        return success.get()
    }

    private fun createSampleImageFile(
        dir: File = context.cacheDir,
        name: String,
        width: Int = 800,
        height: Int = 1000,
        format: Bitmap.CompressFormat = Bitmap.CompressFormat.PNG
    ): File {
        val file = track(File(dir, name))
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        val paint = Paint().apply {
            color = Color.BLUE
            style = Paint.Style.FILL
        }
        canvas.drawRect(80f, 80f, (width - 80).toFloat(), (height - 80).toFloat(), paint)
        paint.color = Color.RED
        canvas.drawCircle(width / 2f, height / 2f, minOf(width, height) * 0.25f, paint)
        FileOutputStream(file).use { out ->
            bmp.compress(format, 95, out)
        }
        bmp.recycle()
        return file
    }

    private fun createSamplePdf(
        dir: File = FileUtils.createOutputDir(context),
        name: String,
        pages: List<String> = listOf("PDFZentra Page 1 Content", "PDFZentra Page 2 Content")
    ): File {
        val file = track(File(dir, name))
        PDDocument().use { doc ->
            pages.forEach { text ->
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 14f)
                    cs.newLineAtOffset(60f, 740f)
                    cs.showText(text)
                    cs.endText()
                }
            }
            doc.save(file)
        }
        return file
    }

    private fun createAvifHeaderFile(name: String): File {
        val file = track(File(context.cacheDir, name))
        val header = ByteBuffer.allocate(32).apply {
            putInt(32)
            put("ftyp".toByteArray(Charsets.US_ASCII))
            put("avif".toByteArray(Charsets.US_ASCII))
            putInt(0)
            put("mif1".toByteArray(Charsets.US_ASCII))
        }.array()
        file.writeBytes(header)
        return file
    }

    @Test
    fun testCompatibilityMatrixAndNoMixedToPdf() {
        val outputDir = FileUtils.createOutputDir(context)
        val pdf1 = createSamplePdf(outputDir, "matrix_1.pdf", listOf("Matrix PDF One"))
        val pdf2 = createSamplePdf(outputDir, "matrix_2.pdf", listOf("Matrix PDF Two"))
        val img1 = createSampleImageFile(name = "matrix_img_1.png")
        val img2 = createSampleImageFile(name = "matrix_img_2.jpg", format = Bitmap.CompressFormat.JPEG)
        val avif1 = createAvifHeaderFile("matrix_1.avif")
        val avif2 = createAvifHeaderFile("matrix_2.avif")
        val csvFile = track(File(context.cacheDir, "matrix_sheet.csv")).apply {
            writeText("Name,Value\nAlpha,10\nBeta,20\n")
        }
        val docxFile = track(File(outputDir, "matrix_doc.docx"))
        WordConverterUtils.convertPdfToDocx(context, Uri.fromFile(pdf1), docxFile)

        // Ensure Mixed to PDF never exists anywhere in ShareToolDestination
        assertTrue(ShareToolDestination.values().none { it.title.contains("Mixed", ignoreCase = true) || it.id.contains("mixed", ignoreCase = true) })

        // 1. Single PDF payload
        val singlePdfPayload = ShareToToolManager.buildPayload(context, listOf(pdf1)).getOrThrow()
        assertEquals(ShareFileFormat.PDF, singlePdfPayload.detectedFormat)
        val singlePdfDests = ShareToToolManager.getCompatibleDestinations(singlePdfPayload)
        assertTrue(singlePdfDests.containsAll(
            listOf(
                ShareToolDestination.PDF_COMPRESSION,
                ShareToolDestination.PDF_EDITOR,
                ShareToolDestination.PDF_SIGN,
                ShareToolDestination.WATERMARK_PDF,
                ShareToolDestination.PDF_ORGANIZER,
                ShareToolDestination.PDF_MERGE,
                ShareToolDestination.HYPERLINK_PDF,
                ShareToolDestination.PDF_TO_IMAGES,
                ShareToolDestination.PDF_TO_WORD,
                ShareToolDestination.PDF_PROTECT,
                ShareToolDestination.PDF_UNLOCK
            )
        ))
        assertFalse(singlePdfDests.contains(ShareToolDestination.WORD_TO_PDF))
        assertFalse(singlePdfDests.contains(ShareToolDestination.IMAGES_TO_PDF))
        assertFalse(singlePdfDests.contains(ShareToolDestination.AVIF_TO_PDF))
        assertFalse(singlePdfDests.contains(ShareToolDestination.EXCEL_TO_PDF))

        // 2. Multiple PDFs -> only multi-PDF tools (PDF_MERGE)
        val multiPdfPayload = ShareToToolManager.buildPayload(context, listOf(pdf1, pdf2)).getOrThrow()
        assertEquals(listOf(ShareToolDestination.PDF_MERGE), ShareToToolManager.getCompatibleDestinations(multiPdfPayload))

        // 3. Single DOCX -> only WORD_TO_PDF
        val docxPayload = ShareToToolManager.buildPayload(context, listOf(docxFile)).getOrThrow()
        assertEquals(ShareFileFormat.DOCX, docxPayload.detectedFormat)
        assertEquals(listOf(ShareToolDestination.WORD_TO_PDF), ShareToToolManager.getCompatibleDestinations(docxPayload))

        // 4. Batch raster images -> image destinations only
        val imgPayload = ShareToToolManager.buildPayload(context, listOf(img1, img2)).getOrThrow()
        assertEquals(ShareFileFormat.RASTER_IMAGE, imgPayload.detectedFormat)
        val imgDests = ShareToToolManager.getCompatibleDestinations(imgPayload)
        assertEquals(
            setOf(
                ShareToolDestination.IMAGES_TO_PDF,
                ShareToolDestination.IMAGES_COMPRESSION,
                ShareToolDestination.HYPERLINK_IMAGE,
                ShareToolDestination.DOCUMENT_SCANNER
            ),
            imgDests.toSet()
        )

        // 5. Batch AVIF -> AVIF_TO_PDF only
        val avifPayload = ShareToToolManager.buildPayload(context, listOf(avif1, avif2)).getOrThrow()
        assertEquals(ShareFileFormat.AVIF, avifPayload.detectedFormat)
        assertEquals(listOf(ShareToolDestination.AVIF_TO_PDF), ShareToToolManager.getCompatibleDestinations(avifPayload))

        // 6. Spreadsheet -> EXCEL_TO_PDF only
        val sheetPayload = ShareToToolManager.buildPayload(context, listOf(csvFile)).getOrThrow()
        assertEquals(ShareFileFormat.SPREADSHEET, sheetPayload.detectedFormat)
        assertEquals(listOf(ShareToolDestination.EXCEL_TO_PDF), ShareToToolManager.getCompatibleDestinations(sheetPayload))

        // 7. Mixed PDF + Image rejected cleanly
        val mixedFailure = ShareToToolManager.buildPayload(context, listOf(pdf1, img1))
        assertTrue(mixedFailure.isFailure)
    }

    @Test
    fun testWorkflow1_ImagesToPdfToPdfCompression() {
        val outputDir = FileUtils.createOutputDir(context)
        val img1 = createSampleImageFile(name = "wf1_a.png", width = 1000, height = 1200)
        val img2 = createSampleImageFile(name = "wf1_b.png", width = 1000, height = 1200)
        val generatedPdf = track(File(outputDir, "wf1_images_to_pdf.pdf"))

        PdfUtils.convertImagesToPdf(
            context = context,
            images = listOf(
                ImageItem(uri = Uri.fromFile(img1), name = img1.name, sizeBytes = img1.length(), mimeType = "image/png", width = 1000, height = 1200),
                ImageItem(uri = Uri.fromFile(img2), name = img2.name, sizeBytes = img2.length(), mimeType = "image/png", width = 1000, height = 1200)
            ),
            destFile = generatedPdf,
            mode = ImageToPdfMode.ORIGINAL_NO_COMPRESSION
        )
        assertEquals(2, PdfUtils.validatePdf(generatedPdf))

        val vm = PdfToolViewModel(context)
        vm.navigateTo(Screen.IMAGE_TO_PDF)

        val result = OperationResult(
            title = "PDF Created Successfully",
            message = "Generated 2 pages.",
            isSuccess = true,
            file = generatedPdf,
            fileSizeBytes = generatedPdf.length(),
            pageCount = 2
        )
        openShareToToolAndWait(vm, result)
        assertEquals(Screen.SHARE_TO_TOOL, vm.currentScreen.value)

        assertTrue(executeTransferAndWait(vm, ShareToolDestination.PDF_COMPRESSION))
        assertEquals(Screen.PDF_COMPRESSION, vm.currentScreen.value)

        val compressionItem = vm.pdfCompressionItem.value
        assertNotNull(compressionItem)
        assertEquals(generatedPdf.name, compressionItem!!.name)
        assertEquals(2, compressionItem.pageCount)
        assertEquals(generatedPdf.length(), compressionItem.sizeBytes)

        // Verify actual compression reads the transferred URI cleanly
        val compressedOut = track(File(outputDir, "wf1_compressed.pdf"))
        PdfUtils.compressPdf(
            context = context,
            sourceUri = compressionItem.uri,
            destFile = compressedOut,
            level = PdfCompressionLevel.BALANCED
        )
        assertTrue(compressedOut.exists())
        assertEquals(2, PdfUtils.validatePdf(compressedOut))
    }

    @Test
    fun testWorkflow2And3And4_MergeToEditorToSignToProtectAndUnlockPriority() {
        val outputDir = FileUtils.createOutputDir(context)
        val srcA = createSamplePdf(outputDir, "wf2_a.pdf", listOf("Merge Source A"))
        val srcB = createSamplePdf(outputDir, "wf2_b.pdf", listOf("Merge Source B Page 1", "Merge Source B Page 2"))
        val mergedPdf = track(File(outputDir, "wf2_merged.pdf"))

        PdfUtils.mergePdfs(
            context = context,
            pdfItems = listOf(
                PdfItem(uri = Uri.fromFile(srcA), name = srcA.name, sizeBytes = srcA.length(), pageCount = 1),
                PdfItem(uri = Uri.fromFile(srcB), name = srcB.name, sizeBytes = srcB.length(), pageCount = 2)
            ),
            destFile = mergedPdf
        )
        assertEquals(3, PdfUtils.validatePdf(mergedPdf))

        val vm = PdfToolViewModel(context)
        vm.navigateTo(Screen.MERGE_PDF)

        // Merge -> PDF Editor
        openShareToToolAndWait(
            vm,
            OperationResult("Merged Successfully", "3 pages", true, mergedPdf, mergedPdf.length(), pageCount = 3)
        )
        assertTrue(executeTransferAndWait(vm, ShareToolDestination.PDF_EDITOR))
        assertEquals(Screen.PDF_EDITOR, vm.currentScreen.value)
        assertNotNull(vm.editorWorkingFile.value)
        assertEquals(3, vm.editorPages.value.size)

        // Save edited PDF (or transfer editor output) -> PDF Sign
        val editedOutput = track(File(outputDir, "wf3_edited.pdf"))
        mergedPdf.copyTo(editedOutput, overwrite = true)

        openShareToToolAndWait(
            vm,
            OperationResult("PDF Edited", "Edited output ready", true, editedOutput, editedOutput.length(), pageCount = 3)
        )
        assertTrue(executeTransferAndWait(vm, ShareToolDestination.PDF_SIGN))
        assertEquals(Screen.PDF_SIGN, vm.currentScreen.value)
        assertNotNull(vm.signWorkingFile.value)
        assertEquals(3, vm.signPageCount.value)

        // Actually sign the transferred PDF using PdfSignUtils
        val sigImg = track(
            PdfSignUtils.generateTypedSignature(
                context = context,
                text = "Approved Signer",
                style = TypedSignatureStyle.CURSIVE,
                colorArgb = Color.BLACK
            )
        )
        val signedOutput = track(File(outputDir, "wf4_signed.pdf"))
        PdfSignUtils.signPdfDocument(
            context = context,
            sourceUri = Uri.fromFile(vm.signWorkingFile.value!!),
            destFile = signedOutput,
            signatures = listOf(
                SignatureItem(
                    pageIndex = 0,
                    normX = 0.45f,
                    normY = 0.78f,
                    normWidth = 0.35f,
                    normHeight = 0.12f,
                    bitmapFile = sigImg,
                    mode = SignatureCreationMode.TYPE,
                    label = "Approved Signer"
                )
            )
        )
        assertEquals(3, PdfUtils.validatePdf(signedOutput))

        // PDF Sign -> PDF Protect
        openShareToToolAndWait(
            vm,
            OperationResult("PDF Signed", "Signed successfully", true, signedOutput, signedOutput.length(), pageCount = 3)
        )
        assertTrue(executeTransferAndWait(vm, ShareToolDestination.PDF_PROTECT))
        assertEquals(Screen.PDF_PROTECT, vm.currentScreen.value)

        val protectItem = vm.protectItem.value
        assertNotNull(protectItem)
        assertEquals(signedOutput.name, protectItem!!.name)
        assertFalse(protectItem.isAlreadyEncrypted)

        // Protect via ViewModel
        vm.setProtectPassword("SecretPass#2026")
        vm.setProtectConfirmPassword("SecretPass#2026")
        vm.setProtectCustomFilename("wf4_signed_protected.pdf")
        vm.protectSelectedPdf()
        awaitCondition { vm.operationResult.value != null || vm.errorMessage.value != null }

        val protectResult = vm.operationResult.value
        assertNotNull("Expected protection result, error=${vm.errorMessage.value}", protectResult)
        val protectedFile = track(protectResult!!.file!!)
        assertTrue(protectedFile.exists())

        val (isEncrypted, _) = PdfUtils.checkPdfEncryptionStatus(context, Uri.fromFile(protectedFile))
        assertTrue("Protected PDF must be encrypted", isEncrypted)

        // Encrypted PDF should prioritize PDF_UNLOCK as first destination
        openShareToToolAndWait(vm, protectResult)
        val encryptedPayload = vm.shareToToolPayload.value!!
        assertTrue(encryptedPayload.isPdfEncrypted)
        val destinations = vm.getCompatibleShareDestinations()
        assertEquals(ShareToolDestination.PDF_UNLOCK, destinations.first())
    }

    @Test
    fun testWorkflow5_PdfToWordToWordToPdf() {
        val outputDir = FileUtils.createOutputDir(context)
        val srcPdf = createSamplePdf(outputDir, "wf5_source.pdf", listOf("Quarterly Engineering Summary"))
        val docxFile = track(File(outputDir, "wf5_converted.docx"))

        WordConverterUtils.convertPdfToDocx(
            context = context,
            pdfUri = Uri.fromFile(srcPdf),
            destDocxFile = docxFile
        )
        assertTrue(docxFile.exists() && docxFile.length() > 0)

        val vm = PdfToolViewModel(context)
        vm.navigateTo(Screen.WORD_CONVERTER)

        openShareToToolAndWait(
            vm,
            OperationResult("Word Document Created", "DOCX ready", true, docxFile, docxFile.length())
        )
        assertEquals(ShareFileFormat.DOCX, vm.shareToToolPayload.value?.detectedFormat)
        assertEquals(listOf(ShareToolDestination.WORD_TO_PDF), vm.getCompatibleShareDestinations())

        assertTrue(executeTransferAndWait(vm, ShareToolDestination.WORD_TO_PDF))
        assertEquals(Screen.WORD_CONVERTER, vm.currentScreen.value)
        assertEquals(WordConversionMode.WORD_TO_PDF, vm.wordConversionMode.value)

        val item = vm.wordConverterItem.value
        assertNotNull(item)
        assertTrue(item!!.isDocx)
        assertEquals(docxFile.name, item.name)

        // Convert transferred DOCX back to PDF cleanly
        val roundTripPdf = track(File(outputDir, "wf5_roundtrip.pdf"))
        WordConverterUtils.convertDocxToPdf(context, item.uri, roundTripPdf)
        assertTrue(roundTripPdf.exists())
        assertTrue(PdfUtils.validatePdf(roundTripPdf) >= 1)
        PDDocument.load(roundTripPdf).use { doc ->
            val txt = PDFTextStripper().getText(doc)
            assertTrue("Roundtrip PDF must preserve text", txt.contains("Quarterly Engineering Summary"))
        }
    }

    @Test
    fun testWorkflow6_ContinuousMultiStepChainAndCacheStagingDurability() {
        val outputDir = FileUtils.createOutputDir(context)
        val img = createSampleImageFile(name = "chain_img.png", width = 600, height = 800)
        val step1Pdf = track(File(outputDir, "chain_step1.pdf"))

        // Step 1: Images to PDF
        PdfUtils.convertImagesToPdf(
            context = context,
            images = listOf(ImageItem(uri = Uri.fromFile(img), name = img.name, sizeBytes = img.length(), mimeType = "image/png", width = 600, height = 800)),
            destFile = step1Pdf,
            mode = ImageToPdfMode.ORIGINAL_NO_COMPRESSION
        )

        val vm = PdfToolViewModel(context)
        vm.navigateTo(Screen.IMAGE_TO_PDF)

        // Step 2: Images to PDF -> Watermark PDF
        openShareToToolFilesAndWait(vm, listOf(step1Pdf))
        assertTrue(executeTransferAndWait(vm, ShareToolDestination.WATERMARK_PDF))
        assertEquals(Screen.WATERMARK_PDF, vm.currentScreen.value)
        assertNotNull(vm.watermarkWorkingFile.value)

        val watermarkedPdf = track(File(outputDir, "chain_step2_watermarked.pdf"))
        WatermarkPdfUtils.applyWatermark(
            context = context,
            sourceUri = Uri.fromFile(vm.watermarkWorkingFile.value!!),
            destFile = watermarkedPdf,
            config = WatermarkConfig(
                type = WatermarkType.TEXT,
                text = "PDFZENTRA VERIFIED",
                font = WatermarkFont.HELVETICA_BOLD,
                fontSizePt = 36f,
                colorArgb = 0xFF059669L,
                opacity = 0.35f,
                rotationDeg = 35f,
                position = WatermarkPosition.CENTER,
                layer = WatermarkLayer.IN_FRONT,
                pageScope = WatermarkPageScope.ALL
            )
        )
        assertTrue(watermarkedPdf.exists())

        // Step 3: Watermark PDF -> PDF Organizer
        openShareToToolFilesAndWait(vm, listOf(watermarkedPdf))
        assertTrue(executeTransferAndWait(vm, ShareToolDestination.PDF_ORGANIZER))
        assertEquals(Screen.PDF_ORGANIZE, vm.currentScreen.value)
        assertEquals(1, vm.organizePages.value.size)

        // Step 4: Verify cacheDir staging durability
        // Place a PDF in cacheDir, share to PDF_TO_WORD, then delete the volatile cache source file.
        val volatileCachePdf = track(File(context.cacheDir, "volatile_cache_doc.pdf"))
        watermarkedPdf.copyTo(volatileCachePdf, overwrite = true)

        openShareToToolFilesAndWait(vm, listOf(volatileCachePdf))
        assertTrue(executeTransferAndWait(vm, ShareToolDestination.PDF_TO_WORD))
        assertEquals(Screen.WORD_CONVERTER, vm.currentScreen.value)
        assertEquals(WordConversionMode.PDF_TO_WORD, vm.wordConversionMode.value)

        // Delete volatile source file immediately: destination URI must still point to promoted staging file!
        volatileCachePdf.delete()
        val transferredUri = vm.wordConverterItem.value?.uri
        assertNotNull(transferredUri)
        val stagedFile = File(transferredUri!!.path!!)
        assertTrue("Staged file in filesDir/share_staging must survive cache cleanup", stagedFile.exists())
        assertTrue(stagedFile.absolutePath.contains("share_staging"))
        assertEquals(1, PdfUtils.validatePdf(stagedFile))

        // Whereas persistent files in outputDir should NOT be duplicated unnecessarily
        val directUris = ShareToToolManager.prepareTransferUris(context, listOf(watermarkedPdf)).getOrThrow()
        assertEquals(watermarkedPdf.canonicalPath, File(directUris.first().path!!).canonicalPath)
    }

    @Test
    fun testWorkflow6B_ImageBatchTransferToCompressionAndExcelToPdfChain() {
        val outputDir = FileUtils.createOutputDir(context)
        val extracted1 = createSampleImageFile(outputDir, "extracted_page_1.png", 500, 700)
        val extracted2 = createSampleImageFile(outputDir, "extracted_page_2.png", 500, 700)

        val vm = PdfToolViewModel(context)
        vm.navigateTo(Screen.PDF_TO_IMAGES)

        // Batch from PDF to Images -> Images Compression
        openShareToToolFilesAndWait(vm, listOf(extracted1, extracted2), ShareSourceOrigin.PDF_TO_IMAGES_BATCH)
        assertEquals(ShareFileFormat.RASTER_IMAGE, vm.shareToToolPayload.value?.detectedFormat)
        assertTrue(executeTransferAndWait(vm, ShareToolDestination.IMAGES_COMPRESSION))
        assertEquals(Screen.IMAGE_COMPRESSION, vm.currentScreen.value)
        assertEquals(2, vm.compressionImages.value.size)

        // Compressed batch -> Images to PDF
        openShareToToolAndWait(
            vm,
            OperationResult(
                title = "Images Compressed",
                message = "2 images compressed",
                isSuccess = true,
                file = extracted1,
                compressedFiles = listOf(extracted1, extracted2),
                itemsProcessed = 2
            )
        )
        assertTrue(executeTransferAndWait(vm, ShareToolDestination.IMAGES_TO_PDF))
        assertEquals(Screen.IMAGE_TO_PDF, vm.currentScreen.value)
        assertEquals(2, vm.imageToPdfList.value.size)

        // Spreadsheet -> Excel to PDF -> PDF Sign
        val csv = track(File(context.cacheDir, "report_2026.csv")).apply {
            writeText("Item,Qty,Price\nNotebook,4,12.50\nPen,10,1.25\n")
        }
        openShareToToolFilesAndWait(vm, listOf(csv))
        val excelTransferOk = executeTransferAndWait(vm, ShareToolDestination.EXCEL_TO_PDF)
        assertTrue(
            "EXCEL_TO_PDF transfer failed with state=${vm.shareTransferState.value}",
            excelTransferOk
        )
        assertEquals(Screen.EXCEL_TO_PDF, vm.currentScreen.value)
        assertNotNull(vm.excelWorkbookInfo.value)

        val excelPdf = ExcelConverterUtils.convertExcelToPdf(
            context,
            Uri.fromFile(csv),
            vm.excelConversionSettings.value
        ).getOrThrow().also { track(it) }

        openShareToToolFilesAndWait(vm, listOf(excelPdf), ShareSourceOrigin.EXCEL_RESULT_CARD)
        assertEquals(ShareFileFormat.PDF, vm.shareToToolPayload.value?.detectedFormat)
        assertTrue(executeTransferAndWait(vm, ShareToolDestination.PDF_SIGN))
        assertEquals(Screen.PDF_SIGN, vm.currentScreen.value)
    }

    @Test
    fun testWorkflow7_RecentGenerationsAndErrorStates() {
        val outputDir = FileUtils.createOutputDir(context)
        val recentPdf = createSamplePdf(outputDir, "recent_contract.pdf", listOf("Recent Contract Page 1"))

        val vm = PdfToolViewModel(context)
        vm.refreshRecentFiles()
        awaitCondition { vm.recentFiles.value.any { it.name == "recent_contract.pdf" } }

        // Open Share to Tool from Recent Generations
        openShareToToolFilesAndWait(vm, listOf(recentPdf), ShareSourceOrigin.RECENT_GENERATIONS)
        assertEquals(ShareSourceOrigin.RECENT_GENERATIONS, vm.shareToToolPayload.value?.origin)
        assertTrue(executeTransferAndWait(vm, ShareToolDestination.HYPERLINK_PDF))
        assertEquals(Screen.HYPERLINK_TOOL, vm.currentScreen.value)
        assertEquals("recent_contract.pdf", vm.hyperlinkPdf.value?.name)

        // Error case: deleted / missing file shows clear error state without crash
        val deletedFile = File(outputDir, "missing_deleted.pdf")
        vm.openShareToToolForFiles(listOf(deletedFile), origin = ShareSourceOrigin.RECENT_GENERATIONS)
        awaitCondition { vm.shareTransferState.value is ShareTransferState.Error }
        assertTrue(vm.shareTransferState.value is ShareTransferState.Error)
    }

    @Test
    fun testUiCompletionDialogShareToToolScreenAndRecentButtons() {
        val outputDir = FileUtils.createOutputDir(context)
        val uiPdf = createSamplePdf(outputDir, "ui_share_sample.pdf", listOf("UI Verification Page"))
        var shareToToolClicked = false
        var finished = false

        val result = OperationResult(
            title = "PDF Created Successfully",
            message = "Saved ui_share_sample.pdf",
            isSuccess = true,
            file = uiPdf,
            fileSizeBytes = uiPdf.length(),
            pageCount = 1
        )

        // 1. Completion dialog shows Share to Tool, Download, and Finish cleanly
        composeRule.setContent {
            MyApplicationTheme(appTheme = AppTheme.EMERALD_GRAPHITE) {
                OperationResultDialog(
                    result = result,
                    onShareToTool = { shareToToolClicked = true },
                    onDismiss = { finished = true }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("result_share_to_tool_button").assertIsDisplayed()
        composeRule.onNodeWithTag("result_save_downloads_button").assertIsDisplayed()
        composeRule.onNodeWithTag("result_done_button").assertIsDisplayed()
        composeRule.onNodeWithText("Share to Tool").assertIsDisplayed()
        composeRule.onNodeWithText("Download").assertIsDisplayed()
        composeRule.onNodeWithText("Finish").assertIsDisplayed()

        composeRule.onNodeWithTag("result_share_to_tool_button").performClick()
        assertTrue(shareToToolClicked)
        composeRule.onNodeWithTag("result_done_button").performClick()
        assertTrue(finished)
    }

    @Test
    fun testShareToToolScreenRendersDestinationsWithoutMixedToPdf() {
        val outputDir = FileUtils.createOutputDir(context)
        val uiPdf = createSamplePdf(outputDir, "ui_dest_list.pdf", listOf("Destination Screen Page"))
        val vm = PdfToolViewModel(context)
        vm.setAppTheme(AppTheme.EMERALD_GRAPHITE)
        openShareToToolFilesAndWait(vm, listOf(uiPdf))

        composeRule.setContent {
            val theme by vm.appTheme.collectAsState()
            MyApplicationTheme(appTheme = theme) {
                ShareToToolScreen(viewModel = vm)
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("share_to_tool_source_card").assertIsDisplayed()
        composeRule.onNodeWithText("ui_dest_list.pdf").assertIsDisplayed()
        assertEquals(
            0,
            composeRule.onAllNodesWithText("Mixed to PDF", substring = true, ignoreCase = true)
                .fetchSemanticsNodes().size
        )

        composeRule.onNodeWithTag("share_to_tool_list")
            .performScrollToNode(hasTestTag("share_dest_pdf_protect"))
        composeRule.onNodeWithTag("share_dest_pdf_protect").assertIsDisplayed()
    }

    @Test
    fun testHomeDashboardDisplaysShareToToolAction() {
        val outputDir = FileUtils.createOutputDir(context)
        val recentFile = createSamplePdf(outputDir, "recent_ui_home_doc.pdf", listOf("Recent Home UI Check"))

        val vm = PdfToolViewModel(context)
        vm.refreshRecentFiles()
        awaitCondition { vm.recentFiles.value.any { it.name == "recent_ui_home_doc.pdf" } }

        composeRule.setContent {
            MyApplicationTheme(appTheme = AppTheme.DARK_BLUE) {
                HomeDashboardContent(
                    viewModel = vm,
                    recentFiles = listOf(recentFile),
                    onNavigateToRecent = {},
                    onNavigateToTools = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("recent_share_to_tool_recent_ui_home_doc.pdf").assertIsDisplayed()
    }

    @Test
    fun testRecentFilesScreenDisplaysShareToToolAction() {
        val outputDir = FileUtils.createOutputDir(context)
        val recentFile = createSamplePdf(outputDir, "recent_ui_list_doc.pdf", listOf("Recent List UI Check"))

        val recentVm = PdfToolViewModel(context)
        recentVm.refreshRecentFiles()
        awaitCondition { recentVm.recentFiles.value.any { it.name == "recent_ui_list_doc.pdf" } }

        composeRule.setContent {
            MyApplicationTheme(appTheme = AppTheme.LIGHT_PROFESSIONAL) {
                RecentFilesScreen(
                    viewModel = recentVm,
                    recentFiles = listOf(recentFile),
                    onExploreTools = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("recent_list_share_to_tool_recent_ui_list_doc.pdf").assertIsDisplayed()
    }
}
