package com.example.util

import android.content.Context
import android.net.Uri
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import java.io.File
import java.io.InputStream

enum class PageNumberPosition(val label: String) {
    TOP_LEFT("Top Left"),
    TOP_CENTER("Top Center"),
    TOP_RIGHT("Top Right"),
    BOTTOM_LEFT("Bottom Left"),
    BOTTOM_CENTER("Bottom Center"),
    BOTTOM_RIGHT("Bottom Right")
}

enum class PageNumberFormat(val label: String) {
    NUMBERS("1, 2, 3..."),
    ZERO_PADDED("01, 02, 03..."),
    PREFIXED("Page 1, Page 2..."),
    PAGE_X_OF_Y("Page 1 of 20"),
    X_SLASH_Y("1 / 20")
}

enum class PageNumberSelection(val label: String) {
    ALL("All Pages"),
    EXCLUDE_FIRST("All Pages Except First"),
    EXCLUDE_LAST("All Pages Except Last"),
    CUSTOM_RANGE("Custom Page Range")
}

data class PageNumberSettings(
    val position: PageNumberPosition = PageNumberPosition.BOTTOM_CENTER,
    val format: PageNumberFormat = PageNumberFormat.NUMBERS,
    val selection: PageNumberSelection = PageNumberSelection.ALL,
    val customRange: String = "",
    val prefix: String = "",
    val suffix: String = "",
    val startingNumber: Int = 1,
    val fontSize: Float = 10f,
    val fontColorArgb: Long = 0xFF333333,
    val marginHorizontal: Float = 36f,
    val marginVertical: Float = 24f,
    val customFilename: String = ""
)

object AddPageNumbersEngine {
    fun addPageNumbers(
        context: Context,
        pdfUri: Uri,
        outputFile: File,
        settings: PageNumberSettings,
        onProgress: (Float, String) -> Unit
    ): File {
        PDFBoxResourceLoader.init(context)
        onProgress(0.05f, "Opening PDF document...")

        val inputStream: InputStream = context.contentResolver.openInputStream(pdfUri)
            ?: throw IllegalArgumentException("Cannot open input stream for URI")

        val document = PDDocument.load(inputStream)

        try {
            val totalPages = document.numberOfPages
            val targetPages = parsePageSelection(totalPages, settings.selection, settings.customRange)
            val numberingScopeTotal = targetPages.size

            var numberedCount = 0
            for (i in 0 until totalPages) {
                val progressVal = 0.1f + (0.8f * i / totalPages)
                onProgress(progressVal, "Processing page ${i + 1} of $totalPages...")

                if (i in targetPages) {
                    numberedCount++
                    val page = document.getPage(i)
                    val mediaBox = page.mediaBox
                    val pageWidth = mediaBox.width
                    val pageHeight = mediaBox.height
                    val rotation = page.rotation

                    val currentNumber = settings.startingNumber + numberedCount - 1
                    val numberText = formatNumberText(currentNumber, numberingScopeTotal, settings)

                    val font = PDType1Font.HELVETICA
                    val textWidth = font.getStringWidth(numberText) / 1000f * settings.fontSize
                    val textHeight = settings.fontSize

                    val (x, y) = calculateCoordinates(
                        pageWidth = pageWidth,
                        pageHeight = pageHeight,
                        rotation = rotation,
                        position = settings.position,
                        marginH = settings.marginHorizontal,
                        marginV = settings.marginVertical,
                        textWidth = textWidth,
                        textHeight = textHeight
                    )

                    PDPageContentStream(
                        document,
                        page,
                        PDPageContentStream.AppendMode.APPEND,
                        true,
                        true
                    ).use { cs ->
                        cs.beginText()
                        cs.setFont(font, settings.fontSize)
                        val r = ((settings.fontColorArgb shr 16) and 0xFF) / 255f
                        val g = ((settings.fontColorArgb shr 8) and 0xFF) / 255f
                        val b = (settings.fontColorArgb and 0xFF) / 255f
                        cs.setNonStrokingColor(r, g, b)
                        cs.newLineAtOffset(x, y)
                        cs.showText(numberText)
                        cs.endText()
                    }
                }
            }

            onProgress(0.95f, "Saving numbered PDF...")
            document.save(outputFile)
            onProgress(1.0f, "Page numbering completed successfully!")
            return outputFile
        } finally {
            try { document.close() } catch (_: Exception) {}
            try { inputStream.close() } catch (_: Exception) {}
        }
    }

    private fun parsePageSelection(totalPages: Int, selection: PageNumberSelection, customRange: String): Set<Int> {
        val all = (0 until totalPages).toSet()
        return when (selection) {
            PageNumberSelection.ALL -> all
            PageNumberSelection.EXCLUDE_FIRST -> if (totalPages > 1) (1 until totalPages).toSet() else emptySet()
            PageNumberSelection.EXCLUDE_LAST -> if (totalPages > 1) (0 until totalPages - 1).toSet() else emptySet()
            PageNumberSelection.CUSTOM_RANGE -> {
                if (customRange.isBlank()) return all
                val pages = mutableSetOf<Int>()
                val parts = customRange.split(",")
                for (part in parts) {
                    val trimmed = part.trim()
                    if (trimmed.contains("-")) {
                        val rangeParts = trimmed.split("-")
                        if (rangeParts.size == 2) {
                            val start = rangeParts[0].trim().toIntOrNull() ?: continue
                            val end = rangeParts[1].trim().toIntOrNull() ?: continue
                            for (p in start..end) {
                                val idx = p - 1
                                if (idx in 0 until totalPages) pages.add(idx)
                            }
                        }
                    } else {
                        val p = trimmed.toIntOrNull() ?: continue
                        val idx = p - 1
                        if (idx in 0 until totalPages) pages.add(idx)
                    }
                }
                pages.ifEmpty { all }
            }
        }
    }

    private fun formatNumberText(currentNum: Int, totalScope: Int, settings: PageNumberSettings): String {
        val core = when (settings.format) {
            PageNumberFormat.NUMBERS -> currentNum.toString()
            PageNumberFormat.ZERO_PADDED -> String.format("%02d", currentNum)
            PageNumberFormat.PREFIXED -> "Page $currentNum"
            PageNumberFormat.PAGE_X_OF_Y -> "Page $currentNum of $totalScope"
            PageNumberFormat.X_SLASH_Y -> "$currentNum / $totalScope"
        }
        return "${settings.prefix}$core${settings.suffix}"
    }

    private fun calculateCoordinates(
        pageWidth: Float,
        pageHeight: Float,
        rotation: Int,
        position: PageNumberPosition,
        marginH: Float,
        marginV: Float,
        textWidth: Float,
        textHeight: Float
    ): Pair<Float, Float> {
        var x = marginH
        var y = marginV

        when (position) {
            PageNumberPosition.TOP_LEFT -> {
                x = marginH
                y = pageHeight - marginV - textHeight
            }
            PageNumberPosition.TOP_CENTER -> {
                x = (pageWidth - textWidth) / 2f
                y = pageHeight - marginV - textHeight
            }
            PageNumberPosition.TOP_RIGHT -> {
                x = pageWidth - marginH - textWidth
                y = pageHeight - marginV - textHeight
            }
            PageNumberPosition.BOTTOM_LEFT -> {
                x = marginH
                y = marginV
            }
            PageNumberPosition.BOTTOM_CENTER -> {
                x = (pageWidth - textWidth) / 2f
                y = marginV
            }
            PageNumberPosition.BOTTOM_RIGHT -> {
                x = pageWidth - marginH - textWidth
                y = marginV
            }
        }
        return Pair(x, y)
    }
}
