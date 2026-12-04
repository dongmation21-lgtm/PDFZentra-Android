package com.example

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.model.ExcelConversionSettings
import com.example.model.ExcelMarginOption
import com.example.model.ExcelPageNumberPosition
import com.example.model.ExcelPageOrientation
import com.example.model.ExcelPageScaling
import com.example.model.ExcelPageSize
import com.example.util.ExcelConverterUtils
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExcelConverterTest {

    private lateinit var app: Application

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
        PDFBoxResourceLoader.init(app)
    }

    @Test
    fun testCsvInspectionAndVectorPdfConversion() {
        val csvFile = File(app.cacheDir, "sample_financials.csv")
        csvFile.writeText(
            """
            Department,Q1 Revenue,Q2 Revenue,Q3 Revenue,Q4 Revenue,Total
            Sales,125000,142000,165000,198000,630000
            Marketing,45000,52000,48000,61000,206000
            Engineering,210000,225000,240000,265000,940000
            Operations,85000,90000,92000,98000,365000
            """.trimIndent()
        )

        val uri = Uri.fromFile(csvFile)

        // 1. Inspect
        val inspectResult = ExcelConverterUtils.inspectWorkbook(app, uri)
        assertTrue("Inspection should succeed", inspectResult.isSuccess)
        val info = inspectResult.getOrThrow()
        assertEquals("csv", info.format.lowercase())
        assertEquals(1, info.sheets.size)
        assertEquals("sample_financials", info.sheets[0].name)
        assertTrue(info.sheets[0].rowCount >= 5)

        // 2. Convert to PDF
        val settings = ExcelConversionSettings(
            selectedSheets = setOf(0),
            orientation = ExcelPageOrientation.AUTO,
            pageSize = ExcelPageSize.A4,
            scaling = ExcelPageScaling.FIT_COLUMNS_ON_ONE_PAGE,
            marginOption = ExcelMarginOption.NORMAL,
            includeGridlines = true,
            includeHeadings = true,
            repeatHeaderRows = true,
            pageNumberPosition = ExcelPageNumberPosition.BOTTOM_CENTER
        )

        val convertResult = ExcelConverterUtils.convertExcelToPdf(app, uri, settings)
        assertTrue("Conversion should succeed: ${convertResult.exceptionOrNull()?.message}", convertResult.isSuccess)
        val pdfFile = convertResult.getOrThrow()
        assertTrue("PDF file must exist", pdfFile.exists())
        assertTrue("PDF file must have content", pdfFile.length() > 0L)

        // 3. Verify vector text selectable with PDFBox
        PDDocument.load(pdfFile).use { doc ->
            assertTrue("PDF must contain at least 1 page", doc.numberOfPages >= 1)
            val stripper = PDFTextStripper()
            val text = stripper.getText(doc)
            assertTrue("PDF must contain Department text", text.contains("Department"))
            assertTrue("PDF must contain Engineering text", text.contains("Engineering"))
            assertTrue("PDF must contain Revenue numbers", text.contains("630000"))
        }

        csvFile.delete()
        pdfFile.delete()
    }

    @Test
    fun testAutoOrientationDetectsWideColumns() {
        // Create wide CSV with 12 columns
        val wideCsvFile = File(app.cacheDir, "wide_inventory.csv")
        val header = (1..12).joinToString(",") { "Month_$it" }
        val row1 = (1..12).joinToString(",") { "${it * 100}" }
        wideCsvFile.writeText("$header\n$row1")

        val uri = Uri.fromFile(wideCsvFile)
        val settings = ExcelConversionSettings(
            selectedSheets = setOf(0),
            orientation = ExcelPageOrientation.AUTO,
            pageSize = ExcelPageSize.A4
        )

        val convertResult = ExcelConverterUtils.convertExcelToPdf(app, uri, settings)
        assertTrue(convertResult.isSuccess)
        val pdfFile = convertResult.getOrThrow()

        PDDocument.load(pdfFile).use { doc ->
            val page = doc.getPage(0)
            val mediaBox = page.mediaBox
            // Auto orientation should have chosen landscape because width needed exceeds portrait
            assertTrue(
                "Auto orientation for 12 columns should be landscape: width=${mediaBox.width}, height=${mediaBox.height}",
                mediaBox.width >= mediaBox.height
            )
        }

        wideCsvFile.delete()
        pdfFile.delete()
    }

    @Test
    fun testMinimalOpenXmlXlsxConversion() {
        val xlsxFile = File(app.cacheDir, "test_workbook.xlsx")
        createMinimalXlsx(xlsxFile)

        val uri = Uri.fromFile(xlsxFile)

        // 1. Inspect
        val inspectResult = ExcelConverterUtils.inspectWorkbook(app, uri)
        assertTrue("XLSX inspection should succeed", inspectResult.isSuccess)
        val info = inspectResult.getOrThrow()
        assertEquals("xlsx", info.format.lowercase())
        assertTrue(info.sheets.isNotEmpty())
        assertEquals("Sheet1", info.sheets[0].name)

        // 2. Convert
        val settings = ExcelConversionSettings(
            selectedSheets = setOf(0),
            includeGridlines = true,
            includeHeadings = false
        )
        val convertResult = ExcelConverterUtils.convertExcelToPdf(app, uri, settings)
        assertTrue("XLSX conversion should succeed: ${convertResult.exceptionOrNull()?.message}", convertResult.isSuccess)
        val pdfFile = convertResult.getOrThrow()

        PDDocument.load(pdfFile).use { doc ->
            val stripper = PDFTextStripper()
            val text = stripper.getText(doc)
            assertTrue("PDF must contain parsed XLSX text 'Product'", text.contains("Product"))
            assertTrue("PDF must contain parsed XLSX text 'Widget'", text.contains("Widget"))
        }

        xlsxFile.delete()
        pdfFile.delete()
    }

    @Test
    fun testEmptyOrInvalidSpreadsheetFailsGracefully() {
        val emptyFile = File(app.cacheDir, "empty.xlsx")
        emptyFile.createNewFile()
        val uri = Uri.fromFile(emptyFile)

        val inspectResult = ExcelConverterUtils.inspectWorkbook(app, uri)
        assertFalse("Inspecting empty file should fail gracefully", inspectResult.isSuccess)

        val convertResult = ExcelConverterUtils.convertExcelToPdf(app, uri, ExcelConversionSettings())
        assertFalse("Converting empty file should fail gracefully", convertResult.isSuccess)

        emptyFile.delete()
    }

    private fun createMinimalXlsx(outFile: File) {
        ZipOutputStream(FileOutputStream(outFile)).use { zip ->
            // [Content_Types].xml
            zip.putNextEntry(ZipEntry("[Content_Types].xml"))
            zip.write(
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                  <Default Extension="xml" ContentType="application/xml"/>
                  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
                  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
                  <Override PartName="/xl/sharedStrings.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sharedStrings+xml"/>
                </Types>""".toByteArray()
            )
            zip.closeEntry()

            // _rels/.rels
            zip.putNextEntry(ZipEntry("_rels/.rels"))
            zip.write(
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
                </Relationships>""".toByteArray()
            )
            zip.closeEntry()

            // xl/_rels/workbook.xml.rels
            zip.putNextEntry(ZipEntry("xl/_rels/workbook.xml.rels"))
            zip.write(
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
                  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/sharedStrings" Target="sharedStrings.xml"/>
                </Relationships>""".toByteArray()
            )
            zip.closeEntry()

            // xl/workbook.xml
            zip.putNextEntry(ZipEntry("xl/workbook.xml"))
            zip.write(
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                  <sheets>
                    <sheet name="Sheet1" sheetId="1" r:id="rId1"/>
                  </sheets>
                </workbook>""".toByteArray()
            )
            zip.closeEntry()

            // xl/sharedStrings.xml
            zip.putNextEntry(ZipEntry("xl/sharedStrings.xml"))
            zip.write(
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" count="4" uniqueCount="4">
                  <si><t>Product</t></si>
                  <si><t>Price</t></si>
                  <si><t>Widget</t></si>
                  <si><t>Gadget</t></si>
                </sst>""".toByteArray()
            )
            zip.closeEntry()

            // xl/worksheets/sheet1.xml
            zip.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
            zip.write(
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                  <sheetData>
                    <row r="1">
                      <c r="A1" t="s"><v>0</v></c>
                      <c r="B1" t="s"><v>1</v></c>
                    </row>
                    <row r="2">
                      <c r="A2" t="s"><v>2</v></c>
                      <c r="B2"><v>19.99</v></c>
                    </row>
                    <row r="3">
                      <c r="A3" t="s"><v>3</v></c>
                      <c r="B3"><v>49.99</v></c>
                    </row>
                  </sheetData>
                </worksheet>""".toByteArray()
            )
            zip.closeEntry()
        }
    }
}
