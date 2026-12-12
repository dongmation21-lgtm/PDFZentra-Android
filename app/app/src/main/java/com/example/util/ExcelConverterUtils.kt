package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.rendering.PDFRenderer
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.apache.poi.xssf.usermodel.XSSFWorkbook
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.Date

data class TableCell(
    val text: String,
    val columnIndex: Int,
    val isNumeric: Boolean = false,
    val numericValue: Double? = null
)

data class TableRow(
    val rowIndex: Int,
    val cells: List<TableCell>
)

data class ExtractedTable(
    val tableName: String,
    val rows: List<TableRow>
)

enum class WorksheetOrganization(val label: String) {
    COMBINED("Combine All Tables in One Worksheet"),
    SEPARATE_WORKHEETS("Create Separate Worksheet per Table/Page"),
    PRESERVE_PAGES("Preserve Page-Based Worksheets")
}

object ExcelConverterUtils {
    private const val TAG = "ExcelConverterUtils"

    fun convertPdfToExcel(
        context: Context,
        pdfUri: Uri,
        outputFile: File,
        selectedPages: List<Int>? = null,
        organization: WorksheetOrganization = WorksheetOrganization.COMBINED,
        onProgress: (Float, String) -> Unit
    ): File {
        PDFBoxResourceLoader.init(context)
        onProgress(0.05f, "Opening PDF document...")

        val inputStream: InputStream = context.contentResolver.openInputStream(pdfUri)
            ?: throw IllegalArgumentException("Cannot open input stream for URI")

        val document = PDDocument.load(inputStream)
        val workbook = XSSFWorkbook()

        try {
            val totalPages = document.numberOfPages
            val pagesToProcess = selectedPages?.filter { it in 0 until totalPages }
                ?: (0 until totalPages).toList()

            if (pagesToProcess.isEmpty()) {
                throw IllegalStateException("No valid pages selected for conversion.")
            }

            val pdfRenderer = PDFRenderer(document)
            val allExtractedTables = mutableListOf<ExtractedTable>()

            for ((index, pageIndex) in pagesToProcess.withIndex()) {
                val progressVal = 0.1f + (0.6f * index / pagesToProcess.size)
                onProgress(progressVal, "Processing page ${pageIndex + 1} of $totalPages...")

                // 1. Try digital text extraction first
                val pageTables = extractTablesFromPageText(document, pageIndex)
                if (pageTables.isNotEmpty()) {
                    allExtractedTables.addAll(pageTables)
                } else {
                    // 2. Fallback to OCR if page has no extractable text or tables
                    onProgress(progressVal, "Running OCR on page ${pageIndex + 1}...")
                    val ocrTables = extractTablesViaOcr(context, pdfRenderer, pageIndex)
                    if (ocrTables.isNotEmpty()) {
                        allExtractedTables.addAll(ocrTables)
                    } else {
                        // 3. Fallback: raw text lines as single column table
                        val fallbackTable = extractRawTextAsTable(document, pageIndex)
                        allExtractedTables.add(fallbackTable)
                    }
                }
            }

            onProgress(0.75f, "Generating Excel workbook structure...")
            buildExcelWorkbook(workbook, allExtractedTables, organization)

            onProgress(0.9f, "Saving Excel file (.xlsx)...")
            FileOutputStream(outputFile).use { fos ->
                workbook.write(fos)
            }

            onProgress(1.0f, "Conversion completed successfully!")
            return outputFile
        } finally {
            try { document.close() } catch (_: Exception) {}
            try { workbook.close() } catch (_: Exception) {}
            try { inputStream.close() } catch (_: Exception) {}
        }
    }

    private fun extractTablesFromPageText(document: PDDocument, pageIndex: Int): List<ExtractedTable> {
        val stripper = object : PDFTextStripper() {
            init {
                startPage = pageIndex + 1
                endPage = pageIndex + 1
            }
        }
        val text = stripper.getText(document)
        if (text.isBlank()) return emptyList()

        val lines = text.split("\n").map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return emptyList()

        val rows = mutableListOf<TableRow>()
        for ((rIdx, line) in lines.withIndex()) {
            // Split by tabs, multiple spaces, or pipes
            val tokens = line.split(Regex("\\s{2,}|\\t+|\\|")).map { it.trim() }.filter { it.isNotEmpty() }
            if (tokens.isNotEmpty()) {
                val cells = tokens.mapIndexed { cIdx, token ->
                    val numVal = parseNumeric(token)
                    TableCell(
                        text = token,
                        columnIndex = cIdx,
                        isNumeric = numVal != null,
                        numericValue = numVal
                    )
                }
                rows.add(TableRow(rIdx, cells))
            }
        }

        if (rows.isEmpty()) return emptyList()
        return listOf(ExtractedTable("Page_${pageIndex + 1}_Table", rows))
    }

    private fun extractRawTextAsTable(document: PDDocument, pageIndex: Int): ExtractedTable {
        val stripper = object : PDFTextStripper() {
            init {
                startPage = pageIndex + 1
                endPage = pageIndex + 1
            }
        }
        val text = stripper.getText(document)
        val lines = text.split("\n").map { it.trim() }.filter { it.isNotEmpty() }
        val rows = lines.mapIndexed { rIdx, line ->
            TableRow(rIdx, listOf(TableCell(line, 0)))
        }
        return ExtractedTable("Page_${pageIndex + 1}_Text", rows.ifEmpty { listOf(TableRow(0, listOf(TableCell("(Empty Page)", 0)))) })
    }

    private fun extractTablesViaOcr(context: Context, pdfRenderer: PDFRenderer, pageIndex: Int): List<ExtractedTable> {
        return try {
            val bitmap = pdfRenderer.renderImageWithDPI(pageIndex, 150f, PDFRenderer.ImageType.RGB)
            val image = InputImage.fromBitmap(bitmap, 0)
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            val visionText = Tasks.await(recognizer.process(image))

            val lines = mutableListOf<String>()
            for (block in visionText.textBlocks) {
                for (line in block.lines) {
                    val text = line.text.trim()
                    if (text.isNotEmpty()) {
                        lines.add(text)
                    }
                }
            }

            if (lines.isEmpty()) return emptyList()

            val rows = lines.mapIndexed { rIdx, line ->
                val tokens = line.split(Regex("\\s{2,}|\\t+")).map { it.trim() }.filter { it.isNotEmpty() }
                val cells = tokens.mapIndexed { cIdx, token ->
                    val numVal = parseNumeric(token)
                    TableCell(token, cIdx, numVal != null, numVal)
                }
                TableRow(rIdx, cells)
            }

            listOf(ExtractedTable("Page_${pageIndex + 1}_OCR", rows))
        } catch (e: Exception) {
            Log.e(TAG, "OCR failed for page $pageIndex", e)
            emptyList()
        }
    }

    private fun parseNumeric(str: String): Double? {
        val cleaned = str.replace(Regex("[$,€£¥\\s]"), "").replace(",", "")
        return cleaned.toDoubleOrNull()
    }

    private fun buildExcelWorkbook(
        workbook: XSSFWorkbook,
        tables: List<ExtractedTable>,
        organization: WorksheetOrganization
    ) {
        if (tables.isEmpty()) {
            val sheet = workbook.createSheet("Sheet1")
            val row = sheet.createRow(0)
            row.createCell(0).setCellValue("No tabular data extracted.")
            return
        }

        when (organization) {
            WorksheetOrganization.COMBINED -> {
                val sheet = workbook.createSheet("Extracted Data")
                var currentRowIndex = 0

                for (table in tables) {
                    // Table header title
                    val titleRow = sheet.createRow(currentRowIndex++)
                    titleRow.createCell(0).setCellValue(table.tableName)
                    currentRowIndex++ // blank spacing

                    for (row in table.rows) {
                        val excelRow = sheet.createRow(currentRowIndex++)
                        for (cell in row.cells) {
                            val excelCell = excelRow.createCell(cell.columnIndex)
                            if (cell.isNumeric && cell.numericValue != null) {
                                excelCell.setCellValue(cell.numericValue)
                            } else {
                                excelCell.setCellValue(cell.text)
                            }
                        }
                    }
                    currentRowIndex += 2 // spacing between tables
                }
            }
            WorksheetOrganization.SEPARATE_WORKHEETS, WorksheetOrganization.PRESERVE_PAGES -> {
                for ((index, table) in tables.withIndex()) {
                    var sheetName = table.tableName.take(31).replace(Regex("[\\\\/?*[\\]:]"), "_")
                    if (sheetName.isEmpty()) sheetName = "Sheet_${index + 1}"
                    // Ensure unique sheet name
                    var uniqueName = sheetName
                    var counter = 1
                    while (workbook.getSheet(uniqueName) != null) {
                        uniqueName = "${sheetName.take(28)}_$counter"
                        counter++
                    }

                    val sheet = workbook.createSheet(uniqueName)
                    var currentRowIndex = 0

                    for (row in table.rows) {
                        val excelRow = sheet.createRow(currentRowIndex++)
                        for (cell in row.cells) {
                            val excelCell = excelRow.createCell(cell.columnIndex)
                            if (cell.isNumeric && cell.numericValue != null) {
                                excelCell.setCellValue(cell.numericValue)
                            } else {
                                excelCell.setCellValue(cell.text)
                            }
                        }
                    }
                }
            }
        }
    }
}
