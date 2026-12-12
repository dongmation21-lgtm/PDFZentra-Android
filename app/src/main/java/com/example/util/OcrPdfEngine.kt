package com.example.util

import android.content.Context
import android.net.Uri
import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import com.tom_roush.pdfbox.rendering.ImageType
import com.tom_roush.pdfbox.rendering.PDFRenderer
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import java.io.InputStream
import kotlin.math.max

object OcrPdfEngine {
    private const val TAG = "OcrPdfEngine"

    fun convertToSearchablePdf(
        context: Context,
        pdfUri: Uri,
        outputFile: File,
        forceOcr: Boolean = false,
        selectedLanguage: String = "English",
        onProgress: (Float, String) -> Unit
    ): Pair<File, String> {
        PDFBoxResourceLoader.init(context)
        onProgress(0.05f, "Opening PDF document...")

        val inputStream: InputStream = context.contentResolver.openInputStream(pdfUri)
            ?: throw IllegalArgumentException("Cannot open input stream for URI")

        val document = PDDocument.load(inputStream)
        val textBuilder = StringBuilder()
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

        try {
            val totalPages = document.numberOfPages
            val pdfRenderer = PDFRenderer(document)

            for (i in 0 until totalPages) {
                val progressVal = 0.1f + (0.7f * i / totalPages)
                onProgress(progressVal, "Analyzing page ${i + 1} of $totalPages...")

                val page = document.getPage(i)
                val hasText = hasUsableText(document, i)

                if (!hasText || forceOcr) {
                    onProgress(progressVal, "Performing OCR on page ${i + 1}...")
                    val bitmap = pdfRenderer.renderImageWithDPI(i, 150f, ImageType.RGB)
                    val image = InputImage.fromBitmap(bitmap, 0)
                    val visionText = Tasks.await(recognizer.process(image))

                    val mediaBox = page.mediaBox
                    val pageWidth = mediaBox.width
                    val pageHeight = mediaBox.height
                    val bitmapWidth = bitmap.width.toFloat()
                    val bitmapHeight = bitmap.height.toFloat()

                    val scaleX = if (bitmapWidth > 0f) pageWidth / bitmapWidth else 1f
                    val scaleY = if (bitmapHeight > 0f) pageHeight / bitmapHeight else 1f

                    val contentStream = PDPageContentStream(
                        document,
                        page,
                        PDPageContentStream.AppendMode.APPEND,
                        true,
                        true
                    )

                    contentStream.saveGraphicsState()
                    // Set rendering mode NEITHER (invisible text layer for search/selection)
                    contentStream.setRenderingMode(RenderingMode.NEITHER)
                    val font = PDType1Font.HELVETICA

                    for (block in visionText.textBlocks) {
                        for (line in block.lines) {
                            val text = line.text.trim()
                            if (text.isNotEmpty()) {
                                textBuilder.append(text).append(" ")
                                val box = line.boundingBox
                                if (box != null) {
                                    val x = box.left * scaleX
                                    val y = pageHeight - (box.bottom * scaleY)
                                    val boxHeight = max(8f, (box.height() * scaleY).toFloat())
                                    val fontSize = boxHeight * 0.85f

                                    contentStream.beginText()
                                    contentStream.setFont(font, fontSize)
                                    contentStream.newLineAtOffset(x, y)
                                    contentStream.showText(text)
                                    contentStream.endText()
                                }
                            }
                        }
                    }

                    contentStream.restoreGraphicsState()
                    contentStream.close()
                    try { bitmap.recycle() } catch (_: Exception) {}
                } else {
                    onProgress(progressVal, "Extracting existing text from page ${i + 1}...")
                    val stripper = object : PDFTextStripper() {
                        init {
                            startPage = i + 1
                            endPage = i + 1
                        }
                    }
                    textBuilder.append(stripper.getText(document)).append("\n")
                }
            }

            onProgress(0.9f, "Saving searchable PDF document...")
            document.save(outputFile)
            onProgress(1.0f, "OCR completed successfully!")
            return Pair(outputFile, textBuilder.toString().trim())
        } finally {
            try { document.close() } catch (_: Exception) {}
            try { inputStream.close() } catch (_: Exception) {}
        }
    }

    private fun hasUsableText(document: PDDocument, pageIndex: Int): Boolean {
        return try {
            val stripper = object : PDFTextStripper() {
                init {
                    startPage = pageIndex + 1
                    endPage = pageIndex + 1
                }
            }
            val text = stripper.getText(document)
            text.trim().length > 20
        } catch (e: Exception) {
            false
        }
    }
}
