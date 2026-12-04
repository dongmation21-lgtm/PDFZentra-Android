package com.example

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.net.Uri
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.example.model.AppTheme
import com.example.model.EditorElement
import com.example.model.EditorElementType
import com.example.model.EditorPageItem
import com.example.model.EditorShapeType
import com.example.model.EditorTool
import com.example.model.PointF2D
import com.example.ui.PdfEditorScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.util.EditorHandle
import com.example.util.PdfEditorGeometry
import com.example.util.PdfUtils
import com.example.viewmodel.PdfToolViewModel
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionURI
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.text.PDFTextStripper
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
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PdfEditorEngineTest {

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

    private fun drainAsync(cycles: Int = 10) {
        repeat(cycles) {
            Thread.sleep(30)
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        }
    }

    private fun createSamplePdf(
        name: String,
        pages: List<Pair<PDRectangle, Int>> = listOf(PDRectangle.A4 to 0),
        bodyTextPrefix: String = "Existing PDF Content"
    ): File {
        val file = File(context.cacheDir, name)
        PDDocument().use { doc ->
            pages.forEachIndexed { idx, (rect, rot) ->
                val p = PDPage(rect)
                p.rotation = rot
                doc.addPage(p)
                PDPageContentStream(doc, p).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 12f)
                    cs.newLineAtOffset(50f, rect.height - 60f)
                    cs.showText("$bodyTextPrefix Page ${idx + 1}")
                    cs.endText()
                }
            }
            doc.save(file)
        }
        return file
    }

    private fun createSamplePng(name: String, w: Int = 160, h: Int = 80, color: Int = AndroidColor.CYAN): File {
        val file = File(context.cacheDir, name)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(color)
        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
        return file
    }

    // 1. Coordinate Mapping Across Zoom, Pan & Rotated/Landscape Pages
    @Test
    fun coordinateMappingRoundTripsAcrossZoomAndPan() {
        val viewport = Size(1080f, 1600f)
        val landscapePage = EditorPageItem(
            pageIndex = 0,
            widthPt = 842f,
            heightPt = 595f,
            baseRotation = 0,
            rotation = 0
        )
        val (visW, visH) = PdfEditorGeometry.visualPageSizePt(landscapePage)
        assertEquals(842f, visW, 0.01f)
        assertEquals(595f, visH, 0.01f)

        val baseSize = PdfEditorGeometry.fitPageInViewport(viewport.width, viewport.height, visW / visH)
        assertEquals(1080f, baseSize.width, 0.1f)

        val zoom = 2.5f
        val pan = Offset(120f, -85f)
        val targetNorm = PointF2D(0.37f, 0.64f)

        val screenPt = PdfEditorGeometry.normalizedPdfToScreen(targetNorm, viewport, baseSize, zoom, pan)
        val backNorm = PdfEditorGeometry.screenToNormalizedPdf(screenPt, viewport, baseSize, zoom, pan)

        assertEquals(targetNorm.x, backNorm.x, 0.001f)
        assertEquals(targetNorm.y, backNorm.y, 0.001f)

        // Rotated page swaps visual aspect
        val rotatedPage = landscapePage.copy(rotation = 90)
        val (rotW, rotH) = PdfEditorGeometry.visualPageSizePt(rotatedPage)
        assertEquals(595f, rotW, 0.01f)
        assertEquals(842f, rotH, 0.01f)
    }

    // 2. Selection, Move Clamping, Resize (Corner Aspect-Lock + Edge Wrap), Rotation & Draw Bounds
    @Test
    fun selectionDragResizeRotationAndBoundsClampingWorkAccurately() {
        val baseSize = Size(600f, 840f)
        val pageAspect = 600f / 840f

        val bottomLayer = EditorElement(
            id = "bottom",
            pageIndex = 0,
            type = EditorElementType.SHAPE,
            normX = 0.2f,
            normY = 0.2f,
            normWidth = 0.3f,
            normHeight = 0.2f
        )
        val topLayer = EditorElement(
            id = "top",
            pageIndex = 0,
            type = EditorElementType.TEXT,
            normX = 0.25f,
            normY = 0.25f,
            normWidth = 0.3f,
            normHeight = 0.1f,
            text = "Top Text"
        )

        // Reverse Z-order selects topLayer at overlapping center
        val hit = PdfEditorGeometry.hitTestElements(
            normPt = PointF2D(0.35f, 0.28f),
            pageElements = listOf(bottomLayer, topLayer),
            pageBaseSize = baseSize,
            zoomScale = 1f
        )
        assertEquals("top", hit?.id)

        // Hidden layer is skipped
        val hitAfterHide = PdfEditorGeometry.hitTestElements(
            normPt = PointF2D(0.35f, 0.28f),
            pageElements = listOf(bottomLayer, topLayer.copy(isVisible = false)),
            pageBaseSize = baseSize,
            zoomScale = 1f
        )
        assertEquals("bottom", hitAfterHide?.id)

        // Moving clamps cleanly inside [0f..1f]
        val movedPastRight = PdfEditorGeometry.moveElement(topLayer, 2.0f, 2.0f)
        assertEquals(0.7f, movedPastRight.normX, 0.001f)
        assertEquals(0.9f, movedPastRight.normY, 0.001f)

        // Locked object does not move or expose active handles
        val lockedElem = topLayer.copy(isLocked = true)
        assertEquals(lockedElem, PdfEditorGeometry.moveElement(lockedElem, 0.1f, 0.1f))
        assertNull(
            PdfEditorGeometry.hitTestSelectedHandle(
                normPt = PointF2D(lockedElem.normX, lockedElem.normY),
                elem = lockedElem,
                pageBaseSize = baseSize,
                zoomScale = 1f,
                touchRadiusScreenPx = 30f
            )
        )

        // Corner resize of IMAGE preserves aspect ratio
        val imgElem = EditorElement(
            pageIndex = 0,
            type = EditorElementType.IMAGE,
            normX = 0.2f,
            normY = 0.2f,
            normWidth = 0.4f,
            normHeight = 0.2f
        )
        val initialAspect = (imgElem.normWidth * pageAspect) / imgElem.normHeight
        val resizedImg = PdfEditorGeometry.resizeElement(
            elem = imgElem,
            handle = EditorHandle.BOTTOM_RIGHT,
            dragDeltaNormX = 0.1f,
            dragDeltaNormY = 0.01f,
            pageAspectRatio = pageAspect
        )
        val newAspect = (resizedImg.normWidth * pageAspect) / resizedImg.normHeight
        assertEquals(initialAspect, newAspect, 0.02f)

        // DRAW_PATH bounding box & move translation
        val pts = listOf(PointF2D(0.1f, 0.2f), PointF2D(0.3f, 0.4f), PointF2D(0.4f, 0.25f))
        val drawBounds = PdfEditorGeometry.computeDrawPathBounds(pts)
        val drawElem = EditorElement(
            pageIndex = 0,
            type = EditorElementType.DRAW_PATH,
            normX = drawBounds.normX,
            normY = drawBounds.normY,
            normWidth = drawBounds.normWidth,
            normHeight = drawBounds.normHeight,
            pathPoints = pts
        )
        val movedDraw = PdfEditorGeometry.moveElement(drawElem, 0.2f, 0.1f)
        assertEquals(0.3f, movedDraw.pathPoints.first().x, 0.001f)
        assertEquals(0.3f, movedDraw.pathPoints.first().y, 0.001f)
    }

    // 3. Full Export Parity: Text, Lossless PNG Image, Translucent Highlight, Shapes (Circle/Ellipse/Arrow), Draw, Strike, Whiteout
    @Test
    fun exportBakesAllObjectTypesAndExtendedGraphicsStatesCleanly() {
        val srcPdf = createSamplePdf("full_export_src.pdf")
        val pngImg = createSamplePng("stamp_alpha.png", 120, 80, AndroidColor.argb(180, 0, 180, 255))
        val destPdf = File(context.cacheDir, "full_export_out.pdf")

        val pageId = "page-unique-1"
        val pages = listOf(EditorPageItem(pageIndex = 0, rotation = 0, pageId = pageId))
        val elements = listOf(
            EditorElement(
                pageIndex = 0,
                pageId = pageId,
                type = EditorElementType.TEXT,
                normX = 0.1f,
                normY = 0.15f,
                normWidth = 0.5f,
                normHeight = 0.15f,
                text = "Multi-line Bold Italic Export Verification",
                fontSizePt = 14f,
                isBold = true,
                isItalic = true,
                isUnderline = true,
                isStrikethrough = true,
                textAlign = "CENTER",
                colorArgb = 0xFF1E3A8AL,
                opacity = 0.9f
            ),
            EditorElement(
                pageIndex = 0,
                pageId = pageId,
                type = EditorElementType.IMAGE,
                normX = 0.55f,
                normY = 0.2f,
                normWidth = 0.3f,
                normHeight = 0.15f,
                rotationDeg = 15f,
                imageFile = pngImg,
                opacity = 0.85f
            ),
            EditorElement(
                pageIndex = 0,
                pageId = pageId,
                type = EditorElementType.HIGHLIGHT,
                normX = 0.1f,
                normY = 0.35f,
                normWidth = 0.4f,
                normHeight = 0.04f,
                colorArgb = 0xFFFACC15L,
                opacity = 0.40f
            ),
            EditorElement(
                pageIndex = 0,
                pageId = pageId,
                type = EditorElementType.DRAW_PATH,
                normX = 0.1f,
                normY = 0.45f,
                normWidth = 0.25f,
                normHeight = 0.12f,
                pathPoints = listOf(PointF2D(0.1f, 0.45f), PointF2D(0.22f, 0.55f), PointF2D(0.35f, 0.48f)),
                colorArgb = 0xFFEF4444L,
                strokeWidthPt = 3f
            ),
            EditorElement(
                pageIndex = 0,
                pageId = pageId,
                type = EditorElementType.UNDERLINE,
                normX = 0.1f,
                normY = 0.6f,
                normWidth = 0.3f,
                normHeight = 0.02f,
                colorArgb = 0xFF10B981L
            ),
            EditorElement(
                pageIndex = 0,
                pageId = pageId,
                type = EditorElementType.STRIKETHROUGH,
                normX = 0.1f,
                normY = 0.65f,
                normWidth = 0.3f,
                normHeight = 0.02f,
                colorArgb = 0xFFEF4444L
            ),
            EditorElement(
                pageIndex = 0,
                pageId = pageId,
                type = EditorElementType.SHAPE,
                normX = 0.45f,
                normY = 0.45f,
                normWidth = 0.2f,
                normHeight = 0.15f,
                shapeType = EditorShapeType.CIRCLE,
                colorArgb = 0xFF2864E8L,
                fillColorArgb = 0xFF10B981L
            ),
            EditorElement(
                pageIndex = 0,
                pageId = pageId,
                type = EditorElementType.SHAPE,
                normX = 0.68f,
                normY = 0.45f,
                normWidth = 0.22f,
                normHeight = 0.15f,
                shapeType = EditorShapeType.ARROW,
                colorArgb = 0xFFEF4444L,
                strokeWidthPt = 3f
            ),
            EditorElement(
                pageIndex = 0,
                pageId = pageId,
                type = EditorElementType.TEXT,
                normX = 0.1f,
                normY = 0.8f,
                normWidth = 0.3f,
                normHeight = 0.05f,
                text = "HIDDEN SHOULD NOT EXPORT",
                isVisible = false
            )
        )

        PdfUtils.applyPdfEdits(
            context = context,
            sourceUri = Uri.fromFile(srcPdf),
            destFile = destPdf,
            pages = pages,
            elements = elements
        )

        assertTrue(destPdf.exists())
        PDDocument.load(destPdf).use { outDoc ->
            assertEquals(1, outDoc.numberOfPages)
            val page = outDoc.getPage(0)
            val text = PDFTextStripper().getText(outDoc)
            assertTrue("Original PDF text must be preserved", text.contains("Existing PDF Content Page 1"))
            assertTrue("Added styled text must export", text.contains("Multi-line Bold Italic Export"))
            assertFalse("Hidden layers must not export", text.contains("HIDDEN SHOULD NOT EXPORT"))

            // Verify image XObject is embedded on the page
            val xObjNames = page.resources.xObjectNames.toList()
            assertTrue("Image XObject must be embedded", xObjNames.isNotEmpty())

            // Verify ExtGState alpha dictionary exists for transparent highlight/opacity
            val extGStateNames = page.resources.extGStateNames.toList()
            assertTrue("PDExtendedGraphicsState must be written for transparency", extGStateNames.isNotEmpty())
        }

        srcPdf.delete()
        pngImg.delete()
        destPdf.delete()
    }

    // 4. Rotated Page & Hyperlink Annotation Alignment
    @Test
    fun hyperlinksAndTextExportAccuratelyOnRotatedPages() {
        val srcPdf = createSamplePdf(
            name = "rotated_link_src.pdf",
            pages = listOf(PDRectangle.A4 to 90)
        )
        val destPdf = File(context.cacheDir, "rotated_link_out.pdf")
        val pageId = "rot-p0"

        // User rotates an extra 90 deg (total 180) and adds a hyperlink + text
        val pages = listOf(EditorPageItem(pageIndex = 0, rotation = 90, baseRotation = 90, pageId = pageId))
        val elements = listOf(
            EditorElement(
                pageIndex = 0,
                pageId = pageId,
                type = EditorElementType.HYPERLINK,
                normX = 0.15f,
                normY = 0.25f,
                normWidth = 0.35f,
                normHeight = 0.08f,
                targetUrl = "https://pdfzentra.example.com/docs"
            ),
            EditorElement(
                pageIndex = 0,
                pageId = pageId,
                type = EditorElementType.TEXT,
                normX = 0.15f,
                normY = 0.40f,
                normWidth = 0.4f,
                normHeight = 0.1f,
                text = "ROTATED PAGE LABEL"
            )
        )

        PdfUtils.applyPdfEdits(
            context = context,
            sourceUri = Uri.fromFile(srcPdf),
            destFile = destPdf,
            pages = pages,
            elements = elements
        )

        PDDocument.load(destPdf).use { outDoc ->
            val page = outDoc.getPage(0)
            assertEquals(180, page.rotation)
            val link = page.annotations.filterIsInstance<PDAnnotationLink>().firstOrNull()
            assertNotNull(link)
            assertEquals("https://pdfzentra.example.com/docs", (link!!.action as? PDActionURI)?.uri)
            val rect = link.rectangle
            // Verify link rect falls cleanly inside page MediaBox
            val box = page.cropBox ?: page.mediaBox
            assertTrue(rect.lowerLeftX >= box.lowerLeftX - 1f && rect.upperRightX <= box.upperRightX + 1f)
            assertTrue(rect.lowerLeftY >= box.lowerLeftY - 1f && rect.upperRightY <= box.upperRightY + 1f)

            val txt = PDFTextStripper().getText(outDoc)
            assertTrue(txt.contains("ROTATED PAGE LABEL"))
        }

        srcPdf.delete()
        destPdf.delete()
    }

    // 5. Scanned / Image-Backed Multi-Page PDF + ViewModel Layer/Page/Undo/Redo Isolation
    @Test
    fun viewModelLayersDuplicateBlankPagesAndUndoRedoStayIsolated() {
        // Create scanned-style image-backed 2-page PDF
        val scanImg = createSamplePng("scanned_page_bg.jpg", 300, 420, AndroidColor.LTGRAY)
        val scannedPdf = File(context.cacheDir, "scanned_src.pdf")
        PDDocument().use { doc ->
            repeat(2) {
                val p = PDPage(PDRectangle.A4)
                doc.addPage(p)
                val bm = android.graphics.BitmapFactory.decodeFile(scanImg.absolutePath)
                val xImg = JPEGFactory.createFromImage(doc, bm, 0.9f)
                PDPageContentStream(doc, p).use { cs ->
                    cs.drawImage(xImg, 0f, 0f, PDRectangle.A4.width, PDRectangle.A4.height)
                }
                bm.recycle()
            }
            doc.save(scannedPdf)
        }

        val vm = PdfToolViewModel(context)
        vm.selectPdfForEditor(Uri.fromFile(scannedPdf))
        drainAsync()
        assertEquals(2, vm.editorPages.value.size)

        // Insert aspect-correct image element on Page 0
        vm.insertImageEditorElement(Uri.fromFile(scanImg))
        drainAsync()
        assertEquals(1, vm.editorElements.value.size)
        val insertedImg = vm.editorElements.value.first()
        assertNotNull("Image must be copied to local cache file", insertedImg.imageFile)
        assertTrue(insertedImg.imageFile!!.exists())

        // Add Text element on Page 0 above Image
        val textElem = EditorElement(
            pageIndex = 0,
            pageId = vm.editorPages.value[0].pageId,
            type = EditorElementType.TEXT,
            normX = 0.2f,
            normY = 0.2f,
            text = "Overlay Title"
        )
        vm.addEditorElement(textElem)
        assertEquals(2, vm.editorElements.value.size)

        // Send Text backward behind Image, then Undo & Redo layer reorder
        vm.moveEditorElementLayer(textElem.id, -1)
        assertEquals(textElem.id, vm.editorElements.value.first().id)
        vm.undoEditorAction()
        assertEquals(textElem.id, vm.editorElements.value.last().id)
        vm.redoEditorAction()
        assertEquals(textElem.id, vm.editorElements.value.first().id)

        // Duplicate Page 0 -> creates distinct pageId with cloned elements; editing Page 0 must NOT alter duplicate!
        vm.duplicateEditorPageAt(0)
        assertEquals(3, vm.editorPages.value.size)
        val p0Id = vm.editorPages.value[0].pageId
        val pDupId = vm.editorPages.value[1].pageId
        assertNotEquals(p0Id, pDupId)
        assertEquals(2, vm.editorElements.value.count { it.pageId == pDupId })

        // Insert Blank Page -> must stay completely blank (0 elements!)
        vm.insertBlankEditorPage(2)
        val blankPage = vm.editorPages.value[2]
        assertTrue(blankPage.isNewlyInserted)
        assertEquals(0, vm.editorElements.value.count { it.pageId == blankPage.pageId })

        // Save final document
        vm.saveEditedPdf()
        drainAsync(20)
        val res = vm.operationResult.value
        assertNotNull(res)
        assertTrue(res!!.isSuccess)
        val outFile = res.file!!
        PDDocument.load(outFile).use { outDoc ->
            assertEquals(4, outDoc.numberOfPages)
            val page0Text = PDFTextStripper().apply { startPage = 1; endPage = 1 }.getText(outDoc)
            val page3Text = PDFTextStripper().apply { startPage = 3; endPage = 3 }.getText(outDoc)
            assertTrue(page0Text.contains("Overlay Title"))
            assertFalse("Inserted blank page must remain free of Page 0 annotations", page3Text.contains("Overlay Title"))
        }

        vm.deleteRecentFile(outFile) { _, _ -> }
        drainAsync()
        vm.clearEditorSession()
        scannedPdf.delete()
        scanImg.delete()
    }

    // 6. Compose UI Test: Floating Contextual Dock, Live Text Editing, Tool Bar & Unified Layers/Pages Sheet
    @Test
    fun editorScreenShowsAllToolsFloatingTextDockAndUnifiedLayersSheet() {
        val srcPdf = createSamplePdf("compose_editor_ui.pdf", listOf(PDRectangle.A4 to 0, PDRectangle.A4 to 0))
        val vm = PdfToolViewModel(context)
        vm.selectPdfForEditor(Uri.fromFile(srcPdf))
        drainAsync()

        composeTestRule.setContent {
            MyApplicationTheme(appTheme = AppTheme.DARK_BLUE) {
                PdfEditorScreen(viewModel = vm)
            }
        }
        composeTestRule.waitForIdle()

        // Verify workspace & bottom tools render cleanly
        composeTestRule.onNodeWithTag("pdf_editor_workspace").assertIsDisplayed()
        composeTestRule.onNodeWithTag("editor_tool_select").assertIsDisplayed()
        composeTestRule.onNodeWithTag("editor_tool_text").assertIsDisplayed()
        composeTestRule.onNodeWithTag("editor_tool_image").assertIsDisplayed()
        composeTestRule.onNodeWithTag("editor_tool_draw").assertIsDisplayed()

        // Add a text element & verify floating dock appears with live text field
        val page0Id = vm.editorPages.value[0].pageId
        vm.addEditorElement(
            EditorElement(
                pageIndex = 0,
                pageId = page0Id,
                type = EditorElementType.TEXT,
                normX = 0.2f,
                normY = 0.3f,
                text = "Initial"
            )
        )
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("editor_floating_dock").assertIsDisplayed()
        composeTestRule.onNodeWithTag("dock_text_input").performTextReplacement("Live Updated Text")
        composeTestRule.waitForIdle()
        assertEquals("Live Updated Text", vm.editorSelectedElement.value?.text)

        // Open Unified Layers & Pages sheet and switch between tabs
        composeTestRule.onNodeWithTag("pdf_editor_page_manager_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("sheet_tab_layers").assertIsDisplayed()
        composeTestRule.onNodeWithTag("sheet_tab_pages").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Page 1").assertIsDisplayed()
        composeTestRule.onNodeWithText("Page 2").assertIsDisplayed()

        vm.clearEditorSession()
        srcPdf.delete()
    }
}
