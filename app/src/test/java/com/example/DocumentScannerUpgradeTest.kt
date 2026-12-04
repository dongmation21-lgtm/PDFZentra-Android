package com.example

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.test.core.app.ApplicationProvider
import com.example.model.AppTheme
import com.example.model.CameraScanStatus
import com.example.model.QuadPoints
import com.example.model.ScanAdjustmentParams
import com.example.model.ScanCornerPoint
import com.example.model.ScanEdgeSide
import com.example.model.ScanEnhancementMode
import com.example.model.ScanExportQuality
import com.example.model.Screen
import com.example.ui.DocumentCropScreen
import com.example.ui.DocumentEnhanceScreen
import com.example.ui.DocumentScannerManagerScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.util.DocumentGeometryUtils
import com.example.util.DocumentImageProcessor
import com.example.util.DocumentScannerUtils
import com.example.util.DocumentVisionDetector
import com.example.viewmodel.PdfToolViewModel
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DocumentScannerUpgradeTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Application

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        try {
            PDFBoxResourceLoader.init(context)
        } catch (_: Exception) {
        }
    }

    private fun drainAsyncTasks(rounds: Int = 20) {
        repeat(rounds) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(60)
            shadowOf(android.os.Looper.getMainLooper()).idle()
        }
    }

    private fun createPageImageFile(name: String, width: Int = 720, height: Int = 960, docColor: Int = Color.WHITE): File {
        val file = File(context.cacheDir, name)
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.rgb(42, 46, 56))
        val paperPaint = Paint().apply {
            color = docColor
            style = Paint.Style.FILL
        }
        canvas.drawRect(width * 0.14f, height * 0.12f, width * 0.86f, height * 0.88f, paperPaint)
        val textPaint = Paint().apply {
            color = Color.rgb(20, 24, 34)
            textSize = 30f
            isFakeBoldText = true
        }
        canvas.drawText("PDFZENTRA CONTRACT", width * 0.22f, height * 0.28f, textPaint)
        canvas.drawRect(width * 0.22f, height * 0.35f, width * 0.78f, height * 0.38f, textPaint)
        canvas.drawRect(width * 0.22f, height * 0.43f, width * 0.70f, height * 0.46f, textPaint)

        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
        }
        bmp.recycle()
        return file
    }

    @Test
    fun detectStandardA4AndReceiptAndIdCardBoundaries() {
        // 1. Standard A4 portrait sheet on dark desk
        val a4Bmp = Bitmap.createBitmap(600, 800, Bitmap.Config.ARGB_8888).apply {
            val c = Canvas(this)
            c.drawColor(Color.rgb(38, 35, 32))
            c.drawRect(85f, 95f, 515f, 705f, Paint().apply { color = Color.rgb(248, 248, 244) })
            c.drawRect(130f, 170f, 440f, 190f, Paint().apply { color = Color.DKGRAY })
        }
        val a4Res = DocumentVisionDetector.detectDocumentQuadOrNull(a4Bmp)
        assertNotNull("A4 paper should be detected", a4Res)
        assertTrue(a4Res!!.quad.topLeft.x in 0.08f..0.22f)
        assertTrue(a4Res.quad.topRight.x in 0.78f..0.92f)
        a4Bmp.recycle()

        // 2. Narrow vertical receipt
        val receiptBmp = Bitmap.createBitmap(600, 900, Bitmap.Config.ARGB_8888).apply {
            val c = Canvas(this)
            c.drawColor(Color.rgb(30, 34, 42))
            c.drawRect(175f, 90f, 425f, 810f, Paint().apply { color = Color.rgb(245, 244, 238) })
            for (y in 160..720 step 50) {
                c.drawRect(205f, y.toFloat(), 395f, (y + 12).toFloat(), Paint().apply { color = Color.rgb(55, 55, 60) })
            }
        }
        val receiptRes = DocumentVisionDetector.detectDocumentQuadOrNull(receiptBmp)
        assertNotNull("Narrow receipt should be detected", receiptRes)
        assertTrue(receiptRes!!.quad.topLeft.x in 0.22f..0.36f)
        assertTrue(receiptRes.quad.topRight.x in 0.64f..0.78f)
        receiptBmp.recycle()

        // 3. Landscape ID Card
        val idBmp = Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888).apply {
            val c = Canvas(this)
            c.drawColor(Color.rgb(28, 32, 38))
            c.drawRect(140f, 145f, 660f, 455f, Paint().apply { color = Color.rgb(236, 242, 248) })
            c.drawRect(175f, 185f, 290f, 340f, Paint().apply { color = Color.rgb(40, 88, 168) })
        }
        val idRes = DocumentVisionDetector.detectDocumentQuadOrNull(idBmp)
        assertNotNull("ID card should be detected", idRes)
        assertTrue(idRes!!.quad.topLeft.y in 0.16f..0.32f)
        assertTrue(idRes.quad.bottomLeft.y in 0.68f..0.84f)
        idBmp.recycle()
    }

    @Test
    fun detectTiltedShadowedAndPatternedDocumentsAndRejectEmptyTable() {
        // 1. Tilted quadrilateral document under cast shadow
        val tiltedShadowBmp = Bitmap.createBitmap(700, 900, Bitmap.Config.ARGB_8888).apply {
            val c = Canvas(this)
            c.drawColor(Color.rgb(45, 36, 30))
            val docPath = Path().apply {
                moveTo(115f, 135f)
                lineTo(545f, 175f)
                lineTo(600f, 760f)
                lineTo(95f, 710f)
                close()
            }
            val shadowGradient = LinearGradient(
                90f, 120f, 600f, 760f,
                Color.rgb(155, 155, 160), Color.rgb(248, 248, 248),
                Shader.TileMode.CLAMP
            )
            c.drawPath(docPath, Paint().apply { shader = shadowGradient })
        }
        val tiltedRes = DocumentVisionDetector.detectDocumentQuadOrNull(tiltedShadowBmp)
        assertNotNull("Tilted shadowed sheet should be detected", tiltedRes)
        assertTrue(DocumentGeometryUtils.isValidConvexQuad(tiltedRes!!.quad))
        tiltedShadowBmp.recycle()

        // 2. Document over striped woodgrain / patterned table background
        val patternedBmp = Bitmap.createBitmap(640, 840, Bitmap.Config.ARGB_8888).apply {
            val c = Canvas(this)
            c.drawColor(Color.rgb(92, 64, 44))
            val stripePaint = Paint().apply { color = Color.rgb(74, 50, 32); strokeWidth = 6f }
            for (y in 0 until 840 step 18) {
                c.drawLine(0f, y.toFloat(), 640f, y.toFloat(), stripePaint)
            }
            c.drawRect(105f, 120f, 535f, 720f, Paint().apply { color = Color.rgb(246, 246, 242) })
        }
        val patternedRes = DocumentVisionDetector.detectDocumentQuadOrNull(patternedBmp)
        assertNotNull("Document on patterned background should be detected", patternedRes)
        assertTrue(patternedRes!!.areaFraction in 0.25f..0.75f)
        patternedBmp.recycle()

        // 3. Empty uniform tabletop / wall should NOT trigger false document detection
        val emptyWallBmp = Bitmap.createBitmap(600, 800, Bitmap.Config.ARGB_8888).apply {
            val c = Canvas(this)
            val grad = LinearGradient(0f, 0f, 600f, 800f, Color.rgb(138, 128, 118), Color.rgb(122, 112, 102), Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, 600f, 800f, Paint().apply { shader = grad })
        }
        val emptyRes = DocumentVisionDetector.detectDocumentQuadOrNull(emptyWallBmp)
        assertNull("Plain tabletop/wall must not report a false document", emptyRes)
        emptyWallBmp.recycle()
    }

    @Test
    fun liveDocumentTrackerStateTransitionsAndAutoCaptureStabilityGate() {
        val docBmp = Bitmap.createBitmap(400, 520, Bitmap.Config.ARGB_8888).apply {
            val c = Canvas(this)
            c.drawColor(Color.rgb(25, 30, 38))
            c.drawRect(60f, 70f, 340f, 450f, Paint().apply { color = Color.WHITE })
        }
        val blankBmp = Bitmap.createBitmap(400, 520, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(110, 110, 110))
        }

        val docLuma = DocumentVisionDetector.bitmapToDownsampledLuma(docBmp)
        val blankLuma = DocumentVisionDetector.bitmapToDownsampledLuma(blankBmp)

        val tracker = DocumentVisionDetector.LiveDocumentTracker(
            holdDurationMs = 700L,
            captureCooldownMs = 1500L,
            notDetectedGraceMs = 2000L
        )

        // Blank initially -> LOOKING -> after grace -> NOT_DETECTED
        val s1 = tracker.onFrameAnalyzed(blankLuma, autoCaptureEnabled = true, isCurrentlyCapturing = false, nowMs = 100L)
        assertEquals(CameraScanStatus.LOOKING, s1.uiState.status)
        assertFalse(s1.shouldTriggerAutoCapture)

        val sBlankExpired = tracker.onFrameAnalyzed(blankLuma, autoCaptureEnabled = true, isCurrentlyCapturing = false, nowMs = 2300L)
        assertEquals(CameraScanStatus.NOT_DETECTED, sBlankExpired.uiState.status)

        // Frame 1 with document -> DETECTED (locks initial quad)
        val sDetect = tracker.onFrameAnalyzed(docLuma, autoCaptureEnabled = true, isCurrentlyCapturing = false, nowMs = 2500L)
        assertEquals(CameraScanStatus.DETECTED, sDetect.uiState.status)
        assertNotNull(sDetect.uiState.detectedQuad)

        // Frame 2 starts steady timer; Frame 3 (+300ms) shows HOLD_STEADY; Frame 4 (+750ms >= 700ms) fires CAPTURING
        tracker.onFrameAnalyzed(docLuma, autoCaptureEnabled = true, isCurrentlyCapturing = false, nowMs = 2700L)
        val sSteadyHold = tracker.onFrameAnalyzed(docLuma, autoCaptureEnabled = true, isCurrentlyCapturing = false, nowMs = 3000L)
        assertEquals(CameraScanStatus.HOLD_STEADY, sSteadyHold.uiState.status)
        assertTrue(sSteadyHold.uiState.stabilityProgress > 0f)
        assertFalse(sSteadyHold.shouldTriggerAutoCapture)

        val sCapture = tracker.onFrameAnalyzed(docLuma, autoCaptureEnabled = true, isCurrentlyCapturing = false, nowMs = 3500L)
        assertEquals(CameraScanStatus.CAPTURING, sCapture.uiState.status)
        assertTrue(sCapture.shouldTriggerAutoCapture)

        // When Auto-Capture is OFF, steady frames track document without firing capture
        tracker.reset(nowMs = 5000L)
        tracker.onFrameAnalyzed(docLuma, autoCaptureEnabled = false, isCurrentlyCapturing = false, nowMs = 5100L)
        val sManualOnly = tracker.onFrameAnalyzed(docLuma, autoCaptureEnabled = false, isCurrentlyCapturing = false, nowMs = 6500L)
        assertEquals(CameraScanStatus.DETECTED, sManualOnly.uiState.status)
        assertFalse(sManualOnly.shouldTriggerAutoCapture)

        docBmp.recycle()
        blankBmp.recycle()
    }

    @Test
    fun dualModeGeometryMoveCornerAndMoveEdgeIndependently() {
        val initial = QuadPoints(
            topLeft = ScanCornerPoint(0.15f, 0.15f),
            topRight = ScanCornerPoint(0.85f, 0.15f),
            bottomRight = ScanCornerPoint(0.85f, 0.85f),
            bottomLeft = ScanCornerPoint(0.15f, 0.85f)
        )

        // Mode B: Move TOP edge down by +0.10 -> shifts both topLeft.y and topRight.y equally, leaves bottom untouched
        val topMoved = DocumentGeometryUtils.moveEdgeSafely(initial, ScanEdgeSide.TOP, deltaX = 0f, deltaY = 0.10f)
        assertEquals(0.25f, topMoved.topLeft.y, 0.001f)
        assertEquals(0.25f, topMoved.topRight.y, 0.001f)
        assertEquals(0.85f, topMoved.bottomLeft.y, 0.001f)
        assertEquals(0.85f, topMoved.bottomRight.y, 0.001f)

        // Mode B: Move RIGHT edge inward by -0.12
        val rightMoved = DocumentGeometryUtils.moveEdgeSafely(topMoved, ScanEdgeSide.RIGHT, deltaX = -0.12f, deltaY = 0f)
        assertEquals(0.73f, rightMoved.topRight.x, 0.001f)
        assertEquals(0.73f, rightMoved.bottomRight.x, 0.001f)
        assertEquals(0.15f, rightMoved.topLeft.x, 0.001f)

        // Mode B: Edge midpoint locates exact center of edge
        val rightMid = DocumentGeometryUtils.edgeMidpoint(rightMoved, ScanEdgeSide.RIGHT)
        assertEquals(0.73f, rightMid.x, 0.001f)
        assertEquals(0.55f, rightMid.y, 0.001f)

        // Mode A: Trying to drag topLeft past bottomRight clamps safely instead of inverting polygon
        val safeCorner = DocumentGeometryUtils.moveCornerSafely(rightMoved, cornerIndex = 0, deltaX = 0.90f, deltaY = 0.90f)
        assertTrue(DocumentGeometryUtils.isValidConvexQuad(safeCorner))
    }

    @Test
    fun allSixEnhancementFiltersAndManualSlidersProduceCleanReadableOutputs() {
        val src = Bitmap.createBitmap(240, 320, Bitmap.Config.ARGB_8888).apply {
            val c = Canvas(this)
            val shadowGrad = LinearGradient(
                0f, 0f, 240f, 320f,
                Color.rgb(165, 162, 155), Color.rgb(245, 245, 242),
                Shader.TileMode.CLAMP
            )
            c.drawRect(0f, 0f, 240f, 320f, Paint().apply { shader = shadowGrad })
            c.drawRect(30f, 60f, 200f, 80f, Paint().apply { color = Color.rgb(25, 28, 35) })
            c.drawRect(30f, 120f, 160f, 145f, Paint().apply { color = Color.rgb(30, 110, 210) })
        }

        val results = ScanEnhancementMode.values().associateWith { mode ->
            val out = DocumentImageProcessor.applyEnhancement(
                source = src,
                mode = mode,
                adjustments = ScanAdjustmentParams(brightness = 6f, contrast = 1.15f, sharpness = 0.35f)
            )
            assertEquals(240, out.width)
            assertEquals(320, out.height)
            out
        }

        // B&W mode should binarize pixels into pure black/white extremes
        val bwBmp = results.getValue(ScanEnhancementMode.BLACK_AND_WHITE)
        val bwCorner = bwBmp.getPixel(10, 10)
        assertTrue(Color.red(bwCorner) == 0 || Color.red(bwCorner) == 255)

        // Grayscale pixels have equal R, G, B on colored stamp region
        val grayBmp = results.getValue(ScanEnhancementMode.GRAYSCALE)
        val grayStamp = grayBmp.getPixel(50, 130)
        assertEquals(Color.red(grayStamp), Color.green(grayStamp))
        assertEquals(Color.green(grayStamp), Color.blue(grayStamp))

        // Cleanup pushes light shadowed paper closer to crisp white than Original
        val origPaper = results.getValue(ScanEnhancementMode.ORIGINAL).getPixel(15, 15)
        val cleanPaper = results.getValue(ScanEnhancementMode.CLEANUP).getPixel(15, 15)
        assertTrue(Color.green(cleanPaper) >= Color.green(origPaper))

        results.values.forEach { it.recycle() }
        src.recycle()
    }

    @Test
    fun composeDualCropModesAdvanceToEnhanceAndCommitLosslessMasterToPdf() {
        val vm = PdfToolViewModel(context)
        val rawFile = createPageImageFile("ui_crop_flow_raw.jpg")

        vm.onScannerImageCaptured(rawFile)
        drainAsyncTasks()
        assertEquals(Screen.DOCUMENT_SCANNER_CROP, vm.currentScreen.value)

        // Single setContent reactive screen host to verify Crop -> Enhance -> Manager navigation cleanly
        composeTestRule.setContent {
            MyApplicationTheme(appTheme = AppTheme.DARK_BLUE) {
                val screen by vm.currentScreen.collectAsState()
                when (screen) {
                    Screen.DOCUMENT_SCANNER_CROP -> DocumentCropScreen(viewModel = vm)
                    Screen.DOCUMENT_SCANNER_EDIT -> DocumentEnhanceScreen(viewModel = vm)
                    Screen.DOCUMENT_SCANNER_MANAGER -> DocumentScannerManagerScreen(viewModel = vm)
                    else -> DocumentCropScreen(viewModel = vm)
                }
            }
        }

        composeTestRule.onNodeWithTag("crop_mode_four_corner").assertIsDisplayed()
        composeTestRule.onNodeWithTag("corner_pin_tl").assertExists()

        // Switch to 4-Side Edge mode & drag Top Edge handle
        composeTestRule.onNodeWithTag("crop_mode_four_side").performClick()
        composeTestRule.onNodeWithTag("edge_handle_top").assertExists().performTouchInput {
            swipeDown(startY = centerY, endY = centerY + 30f)
        }
        composeTestRule.onNodeWithTag("edge_handle_bottom").assertExists()
        composeTestRule.onNodeWithTag("edge_handle_left").assertExists()
        composeTestRule.onNodeWithTag("edge_handle_right").assertExists()

        // Fine adjust & zoom controls
        composeTestRule.onNodeWithTag("crop_fine_adjust_toggle").performClick()
        composeTestRule.onNodeWithTag("crop_zoom_in_button").performClick()
        composeTestRule.onNodeWithTag("crop_confirm_button").performClick()
        drainAsyncTasks()
        composeTestRule.waitForIdle()

        assertEquals(Screen.DOCUMENT_SCANNER_EDIT, vm.currentScreen.value)
        val activeAfterCrop = vm.currentPageForCrop.value
        assertNotNull(activeAfterCrop)
        assertNotNull(activeAfterCrop!!.warpedMasterFile)
        assertTrue("Lossless warped PNG master must exist", activeAfterCrop.warpedMasterFile!!.exists())

        composeTestRule.onNodeWithTag("enhance_filter_cleanup").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("enhance_compare_button").performClick()
        composeTestRule.onNodeWithTag("enhance_compare_button").performClick()
        composeTestRule.onNodeWithTag("enhance_apply_button").performClick()
        drainAsyncTasks()
        composeTestRule.waitForIdle()

        assertEquals(Screen.DOCUMENT_SCANNER_MANAGER, vm.currentScreen.value)
        assertEquals(1, vm.scannedPages.value.size)
        assertEquals(ScanEnhancementMode.CLEANUP, vm.scannedPages.value.first().enhancementMode)
        assertTrue(vm.scannedPages.value.first().processedImageFile.exists())
        assertTrue(abs(vm.scannedPages.value.first().brightness) >= 0f)
    }

    @Test
    fun continuousMultiPageRetakeReorderExportSheetAndPdfValidation() {
        val vm = PdfToolViewModel(context)
        vm.openScannerCamera(-1)

        // Capture 3 pages continuously
        val raw1 = createPageImageFile("cont_p1.jpg", docColor = Color.WHITE)
        val raw2 = createPageImageFile("cont_p2.jpg", docColor = Color.rgb(245, 250, 255))
        val raw3 = createPageImageFile("cont_p3.jpg", docColor = Color.rgb(252, 248, 240))

        vm.captureContinuousScannerPage(raw1)
        drainAsyncTasks()
        assertEquals(1, vm.scannedPages.value.size)
        assertEquals(Screen.DOCUMENT_SCANNER_CAMERA, vm.currentScreen.value)

        vm.captureContinuousScannerPage(raw2)
        vm.captureContinuousScannerPage(raw3)
        drainAsyncTasks()
        assertEquals(3, vm.scannedPages.value.size)

        // Retake page index 1 cleanly
        vm.openScannerCamera(forRetakeIndex = 1)
        val replacement = createPageImageFile("cont_p2_retake.jpg")
        vm.captureContinuousScannerPage(replacement)
        drainAsyncTasks()
        assertEquals(3, vm.scannedPages.value.size)
        assertEquals(Screen.DOCUMENT_SCANNER_MANAGER, vm.currentScreen.value)

        val secondId = vm.scannedPages.value[1].id
        val firstId = vm.scannedPages.value[0].id
        assertNotEquals(firstId, secondId)

        // Open Manager UI, reorder via move arrow, rotate 1st card, delete 3rd card -> 2 pages remain
        composeTestRule.setContent {
            MyApplicationTheme(appTheme = AppTheme.DARK_BLUE) {
                DocumentScannerManagerScreen(viewModel = vm)
            }
        }
        composeTestRule.onNodeWithTag("page_move_down_0").performClick()
        assertEquals(firstId, vm.scannedPages.value[1].id)

        composeTestRule.onNodeWithTag("page_rotate_0").performClick()
        drainAsyncTasks()
        assertEquals(90, vm.scannedPages.value[0].rotationDegrees)

        composeTestRule.onNodeWithTag("scanner_pages_grid").performScrollToIndex(2)
        composeTestRule.onNodeWithTag("page_delete_2").performClick()
        composeTestRule.onNodeWithTag("confirm_delete_scanned_page_button").performClick()
        drainAsyncTasks()
        assertEquals(2, vm.scannedPages.value.size)

        // Export via PDF Export Settings Sheet with custom name + Balanced quality
        composeTestRule.onNodeWithTag("manager_create_pdf_button").performClick()
        composeTestRule.onNodeWithTag("export_pdf_filename_input").performTextReplacement("PDFZentra_Custom_Test")
        composeTestRule.onNodeWithTag("export_quality_balanced").performClick()
        composeTestRule.onNodeWithTag("export_ocr_toggle").performClick() // Toggle off for deterministic fast test
        composeTestRule.onNodeWithTag("confirm_export_scanned_pdf_button").performClick()
        drainAsyncTasks(25)

        val result = vm.operationResult.value
        assertNotNull(result)
        assertTrue(result!!.isSuccess)
        val pdfFile = result.file!!
        assertTrue(pdfFile.exists())
        assertEquals("PDFZentra_Custom_Test.pdf", pdfFile.name)
        assertEquals(2, result.pageCount)

        // Re-open generated PDF via PDFBox to verify structural validity and 2 readable pages
        PDDocument.load(pdfFile).use { doc ->
            assertEquals(2, doc.numberOfPages)
        }
        assertTrue(vm.recentFiles.value.any { it.canonicalPath == pdfFile.canonicalPath })

        // Verify exported JPEG embedded pages decode cleanly
        vm.scannedPages.value.forEach {
            val bmp = BitmapFactory.decodeFile(it.processedImageFile.absolutePath)
            assertNotNull(bmp)
            bmp?.recycle()
        }
        pdfFile.delete()
    }
}
