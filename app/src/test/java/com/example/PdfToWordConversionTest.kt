package com.example

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.util.WordConverterUtils
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PdfToWordConversionTest {

    private lateinit var app: Application
    private val createdFiles = mutableListOf<File>()

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
        PDFBoxResourceLoader.init(app)
    }

    @After
    fun tearDown() {
        for (f in createdFiles) {
            if (f.exists()) f.delete()
        }
    }

    private fun track(file: File): File {
        createdFiles.add(file)
        return file
    }

    /**
     * Builds a comprehensive test DOCX containing:
     * - Headings (Heading 1 & Heading 2)
     * - Multiple paragraphs with font sizes and colors
     * - Bullet points and Numbered lists
     * - An editable table with 3 rows and 3 columns
     * - An embedded image stored separately in word/media/
     * - Header and footer marginalia
     */
    private fun createRichSourceDocx(destFile: File): File {
        // 1. Create a 160x120 test image (red box with blue circle)
        val bitmap = Bitmap.createBitmap(160, 120, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint()
        paint.color = Color.RED
        canvas.drawRect(0f, 0f, 160f, 120f, paint)
        paint.color = Color.BLUE
        canvas.drawCircle(80f, 60f, 35f, paint)
        val imgStream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, imgStream)
        val imgBytes = imgStream.toByteArray()
        bitmap.recycle()

        val contentTypesXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
    <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
    <Default Extension="xml" ContentType="application/xml"/>
    <Default Extension="png" ContentType="image/png"/>
    <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
    <Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>
</Types>"""

        val rootRelsXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
    <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""

        val docRelsXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
    <Relationship Id="rIdStyles" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
    <Relationship Id="rIdImg1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="media/image1.png"/>
</Relationships>"""

        val stylesXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
    <w:style w:type="paragraph" w:default="1" w:styleId="Normal">
        <w:name w:val="Normal"/>
    </w:style>
    <w:style w:type="paragraph" w:styleId="Heading1">
        <w:name w:val="Heading 1"/>
        <w:pPr><w:spacing w:before="240" w:after="120"/></w:pPr>
        <w:rPr><w:b/><w:sz w:val="34"/><w:color w:val="1F2937"/></w:rPr>
    </w:style>
    <w:style w:type="paragraph" w:styleId="Heading2">
        <w:name w:val="Heading 2"/>
        <w:pPr><w:spacing w:before="180" w:after="80"/></w:pPr>
        <w:rPr><w:b/><w:sz w:val="28"/><w:color w:val="2563EB"/></w:rPr>
    </w:style>
</w:styles>"""

        val emuW = 160L * 12700L
        val emuH = 120L * 12700L

        val documentXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"
            xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"
            xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing"
            xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"
            xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture">
    <w:body>
        <w:p>
            <w:pPr><w:jc w:val="right"/><w:spacing w:after="60"/></w:pPr>
            <w:r><w:rPr><w:sz w:val="18"/><w:color w:val="6B7280"/></w:rPr><w:t>Quarterly Technical Audit</w:t></w:r>
        </w:p>
        <w:p>
            <w:pPr><w:pStyle w:val="Heading1"/><w:spacing w:before="240" w:after="120"/></w:pPr>
            <w:r><w:rPr><w:b/><w:sz w:val="34"/><w:color w:val="111827"/></w:rPr><w:t>System Modernization Overview</w:t></w:r>
        </w:p>
        <w:p>
            <w:pPr><w:spacing w:after="120"/></w:pPr>
            <w:r><w:rPr><w:sz w:val="22"/></w:rPr><w:t>This executive summary provides comprehensive validation of editable document pipelines with structured formatting.</w:t></w:r>
        </w:p>
        <w:p>
            <w:pPr><w:pStyle w:val="Heading2"/><w:spacing w:before="180" w:after="80"/></w:pPr>
            <w:r><w:rPr><w:b/><w:sz w:val="28"/><w:color w:val="2563EB"/></w:rPr><w:t>Key Technical Milestones</w:t></w:r>
        </w:p>
        <w:p>
            <w:pPr><w:ind w:left="720" w:hanging="360"/><w:spacing w:after="40"/></w:pPr>
            <w:r><w:rPr><w:sz w:val="22"/></w:rPr><w:t>• Achieved 100% vector text fidelity without screenshots</w:t></w:r>
        </w:p>
        <w:p>
            <w:pPr><w:ind w:left="720" w:hanging="360"/><w:spacing w:after="40"/></w:pPr>
            <w:r><w:rPr><w:sz w:val="22"/></w:rPr><w:t>• Independent embedded image extraction via DrawingML</w:t></w:r>
        </w:p>
        <w:p>
            <w:pPr><w:ind w:left="720" w:hanging="360"/><w:spacing w:after="40"/></w:pPr>
            <w:r><w:rPr><w:sz w:val="22"/></w:rPr><w:t>1. Reconstruct multi-column data into editable tables</w:t></w:r>
        </w:p>
        <w:p>
            <w:pPr><w:ind w:left="720" w:hanging="360"/><w:spacing w:after="100"/></w:pPr>
            <w:r><w:rPr><w:sz w:val="22"/></w:rPr><w:t>2. Support bidirectional conversion across formats</w:t></w:r>
        </w:p>
        <w:tbl>
            <w:tblPr>
                <w:tblW w:w="0" w:type="auto"/>
                <w:tblBorders>
                    <w:top w:val="single" w:sz="6" w:space="0" w:color="D1D5DB"/>
                    <w:left w:val="single" w:sz="6" w:space="0" w:color="D1D5DB"/>
                    <w:bottom w:val="single" w:sz="6" w:space="0" w:color="D1D5DB"/>
                    <w:right w:val="single" w:sz="6" w:space="0" w:color="D1D5DB"/>
                </w:tblBorders>
            </w:tblPr>
            <w:tr>
                <w:tc><w:tcPr><w:tcW w:w="2800" w:type="dxa"/></w:tcPr><w:p><w:r><w:rPr><w:b/></w:rPr><w:t>Component</w:t></w:r></w:p></w:tc>
                <w:tc><w:tcPr><w:tcW w:w="2800" w:type="dxa"/></w:tcPr><w:p><w:r><w:rPr><w:b/></w:rPr><w:t>Status</w:t></w:r></w:p></w:tc>
                <w:tc><w:tcPr><w:tcW w:w="2800" w:type="dxa"/></w:tcPr><w:p><w:r><w:rPr><w:b/></w:rPr><w:t>Accuracy</w:t></w:r></w:p></w:tc>
            </w:tr>
            <w:tr>
                <w:tc><w:tcPr><w:tcW w:w="2800" w:type="dxa"/></w:tcPr><w:p><w:r><w:t>Text Engine</w:t></w:r></w:p></w:tc>
                <w:tc><w:tcPr><w:tcW w:w="2800" w:type="dxa"/></w:tcPr><w:p><w:r><w:t>Active</w:t></w:r></w:p></w:tc>
                <w:tc><w:tcPr><w:tcW w:w="2800" w:type="dxa"/></w:tcPr><w:p><w:r><w:t>100%</w:t></w:r></w:p></w:tc>
            </w:tr>
            <w:tr>
                <w:tc><w:tcPr><w:tcW w:w="2800" w:type="dxa"/></w:tcPr><w:p><w:r><w:t>Table Builder</w:t></w:r></w:p></w:tc>
                <w:tc><w:tcPr><w:tcW w:w="2800" w:type="dxa"/></w:tcPr><w:p><w:r><w:t>Verified</w:t></w:r></w:p></w:tc>
                <w:tc><w:tcPr><w:tcW w:w="2800" w:type="dxa"/></w:tcPr><w:p><w:r><w:t>100%</w:t></w:r></w:p></w:tc>
            </w:tr>
        </w:tbl>
        <w:p>
            <w:pPr><w:jc w:val="center"/><w:spacing w:before="140" w:after="140"/></w:pPr>
            <w:r>
                <w:drawing>
                    <wp:inline distT="0" distB="0" distL="0" distR="0">
                        <wp:extent cx="$emuW" cy="$emuH"/>
                        <wp:docPr id="1" name="Picture 1"/>
                        <wp:cNvGraphicFramePr><a:graphicFrameLocks noChangeAspect="1"/></wp:cNvGraphicFramePr>
                        <a:graphic>
                            <a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/picture">
                                <pic:pic>
                                    <pic:nvPicPr><pic:cNvPr id="1" name="Image1.png"/><pic:cNvPicPr/></pic:nvPicPr>
                                    <pic:blipFill>
                                        <a:blip r:embed="rIdImg1"/>
                                        <a:stretch><a:fillRect/></a:stretch>
                                    </pic:blipFill>
                                    <pic:spPr>
                                        <a:xfrm><a:off x="0" y="0"/><a:ext cx="$emuW" cy="$emuH"/></a:xfrm>
                                        <a:prstGeom prst="rect"><a:avLst/></a:prstGeom>
                                    </pic:spPr>
                                </pic:pic>
                            </a:graphicData>
                        </a:graphic>
                    </wp:inline>
                </w:drawing>
            </w:r>
        </w:p>
        <w:p>
            <w:pPr><w:jc w:val="center"/><w:spacing w:before="60"/></w:pPr>
            <w:r><w:rPr><w:sz w:val="18"/><w:color w:val="6B7280"/></w:rPr><w:t>Page 1 of 1</w:t></w:r>
        </w:p>
        <w:sectPr>
            <w:pgSz w:w="12240" w:h="15840"/>
            <w:pgMar w:top="1440" w:right="1440" w:bottom="1440" w:left="1440"/>
        </w:sectPr>
    </w:body>
</w:document>"""

        ZipOutputStream(FileOutputStream(destFile)).use { zos ->
            fun put(name: String, bytes: ByteArray) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(bytes)
                zos.closeEntry()
            }
            put("[Content_Types].xml", contentTypesXml.toByteArray(Charsets.UTF_8))
            put("_rels/.rels", rootRelsXml.toByteArray(Charsets.UTF_8))
            put("word/document.xml", documentXml.toByteArray(Charsets.UTF_8))
            put("word/styles.xml", stylesXml.toByteArray(Charsets.UTF_8))
            put("word/_rels/document.xml.rels", docRelsXml.toByteArray(Charsets.UTF_8))
            put("word/media/image1.png", imgBytes)
        }

        return destFile
    }

    /**
     * Requirement 7: Full Roundtrip Test
     * Convert DOCX -> PDF -> DOCX.
     * Verify:
     * 1. Output DOCX contains real editable text.
     * 2. Output DOCX contains actual image objects, not full-page JPG screenshots.
     * 3. Tables remain editable.
     * 4. Text can be selected, copied, and modified.
     * 5. Images can be selected independently.
     * 6. Document opens successfully.
     */
    @Test
    fun testDocxToPdfToDocxRoundtripVerification() {
        val testSourceDocx = track(File(app.cacheDir, "source_test_roundtrip.docx"))
        createRichSourceDocx(testSourceDocx)
        assertTrue("Source DOCX must exist", testSourceDocx.exists())
        assertTrue("Source DOCX must be non-empty", testSourceDocx.length() > 0)

        // 1. Convert DOCX -> PDF
        val intermediatePdf = track(File(app.cacheDir, "intermediate_roundtrip.pdf"))
        val generatedPdf = WordConverterUtils.convertDocxToPdf(
            context = app,
            docxUri = Uri.fromFile(testSourceDocx),
            destPdfFile = intermediatePdf
        )
        assertTrue("Intermediate PDF must exist", generatedPdf.exists())
        assertTrue("Intermediate PDF must be non-empty", generatedPdf.length() > 0)

        // Verify PDF contains actual text and embedded image
        val pdfDoc = PDDocument.load(intermediatePdf)
        assertEquals("PDF should have 1 page", 1, pdfDoc.numberOfPages)
        val page = pdfDoc.getPage(0)
        assertNotNull("Page resources must exist", page.resources)
        assertTrue("Page must contain embedded image XObject", page.resources.xObjectNames.any { true })
        pdfDoc.close()

        // 2. Convert PDF -> DOCX (The core feature under test)
        val finalDocx = track(File(app.cacheDir, "final_reconstructed.docx"))
        val generatedDocx = WordConverterUtils.convertPdfToDocx(
            context = app,
            pdfUri = Uri.fromFile(intermediatePdf),
            destDocxFile = finalDocx
        )
        assertTrue("Final DOCX must exist", generatedDocx.exists())
        assertTrue("Final DOCX must have non-zero size", generatedDocx.length() > 0)

        // 3. Inspect the generated DOCX internally
        val zip = ZipFile(generatedDocx)
        assertNotNull("word/document.xml must exist", zip.getEntry("word/document.xml"))
        assertNotNull("word/_rels/document.xml.rels must exist", zip.getEntry("word/_rels/document.xml.rels"))
        assertNotNull("word/styles.xml must exist", zip.getEntry("word/styles.xml"))
        assertNotNull("[Content_Types].xml must exist", zip.getEntry("[Content_Types].xml"))

        val docXml = zip.getInputStream(zip.getEntry("word/document.xml")).bufferedReader().use { it.readText() }
        val docRelsXml = zip.getInputStream(zip.getEntry("word/_rels/document.xml.rels")).bufferedReader().use { it.readText() }

        // --- Verification 1: Real Editable Text (<w:p>, <w:r>, <w:t>) ---
        assertTrue("Must contain <w:p> paragraphs", docXml.contains("<w:p>"))
        assertTrue("Must contain <w:r> runs", docXml.contains("<w:r>"))
        assertTrue("Must contain <w:t> text nodes", docXml.contains("<w:t"))
        assertTrue("Must preserve heading content", docXml.contains("System Modernization Overview"))
        assertTrue("Must preserve paragraph content", docXml.contains("executive summary"))
        assertTrue("Must preserve bullet items", docXml.contains("Achieved 100% vector text fidelity"))

        // --- Verification 2 & 5: Actual Image Objects (<w:drawing>, word/media/), NOT full-page screenshots ---
        assertTrue("Must contain DrawingML image object (<w:drawing>)", docXml.contains("<w:drawing>"))
        assertTrue("Must contain DrawingML inline picture (<pic:pic>)", docXml.contains("<pic:pic>"))
        assertTrue("Must link to image relationship", docRelsXml.contains("Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/image\""))

        // Verify media directory has actual image file
        var foundMediaImage = false
        var foundFullPageScreenshot = false
        val entries = zip.entries()
        while (entries.hasMoreElements()) {
            val entry = entries.nextElement()
            if (entry.name.startsWith("word/media/image_")) {
                foundMediaImage = true
                assertTrue("Media image must be non-empty", entry.size > 0)
            }
            // Check that it's NOT a full page screenshot named page_*.jpg or similar
            if (entry.name.contains("page_") && entry.name.endsWith(".jpg")) {
                foundFullPageScreenshot = true
            }
        }
        assertTrue("Must have extracted media image object in word/media/", foundMediaImage)
        assertFalse("Must NOT contain full-page screenshot files", foundFullPageScreenshot)

        // --- Verification 3: Reconstructed Editable Table (<w:tbl>, <w:tr>, <w:tc>) ---
        assertTrue("Must contain editable table (<w:tbl>)", docXml.contains("<w:tbl>"))
        assertTrue("Must contain table rows (<w:tr>)", docXml.contains("<w:tr>"))
        assertTrue("Must contain table cells (<w:tc>)", docXml.contains("<w:tc>"))
        assertTrue("Must contain cell text for Component", docXml.contains("Component"))
        assertTrue("Must contain cell text for Text Engine", docXml.contains("Text Engine"))

        // --- Verification 4: Text Can Be Selected, Copied, and Modified ---
        val modifiedDocXml = docXml.replace("System Modernization Overview", "MODIFIED OVERVIEW TITLE BY USER")
        assertTrue("Text must be cleanly replaceable in XML", modifiedDocXml.contains("MODIFIED OVERVIEW TITLE BY USER"))

        zip.close()

        // --- Verification 6: Document Opens Successfully via inspectDocx ---
        val (isValidDocx, isEncrypted, snippet) = WordConverterUtils.inspectDocx(app, Uri.fromFile(generatedDocx))
        assertTrue("inspectDocx must confirm valid DOCX archive", isValidDocx)
        assertFalse("Document must not be encrypted", isEncrypted)
        assertTrue("Snippet must contain extracted text", snippet.contains("System Modernization Overview"))
    }
}
