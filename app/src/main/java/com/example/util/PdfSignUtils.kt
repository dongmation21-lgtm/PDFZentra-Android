package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.net.Uri
import com.example.model.SignatureCreationMode
import com.example.model.SignatureItem
import com.example.model.TypedSignatureStyle
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.util.Matrix
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.max
import kotlin.math.min

object PdfSignUtils {

    /**
     * Directory for temporary and reusable signature bitmaps.
     */
    fun getSignaturesDir(context: Context): File {
        return File(context.filesDir, "signatures").apply { mkdirs() }
    }

    /**
     * Trims transparent borders around a bitmap so that the bounding box tightly wraps the signature strokes.
     */
    fun trimTransparentBorders(bitmap: Bitmap, paddingPx: Int = 16): Bitmap {
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

        var minX = width
        var minY = height
        var maxX = -1
        var maxY = -1

        for (y in 0 until height) {
            val rowOffset = y * width
            for (x in 0 until width) {
                val alpha = (pixels[rowOffset + x] ushr 24) and 0xFF
                if (alpha > 15) { // threshold for visible ink
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }

        if (maxX < minX || maxY < minY) {
            // Entirely empty bitmap; return original
            return bitmap
        }

        val cropLeft = max(0, minX - paddingPx)
        val cropTop = max(0, minY - paddingPx)
        val cropRight = min(width, maxX + paddingPx + 1)
        val cropBottom = min(height, maxY + paddingPx + 1)
        val cropWidth = cropRight - cropLeft
        val cropHeight = cropBottom - cropTop

        return Bitmap.createBitmap(bitmap, cropLeft, cropTop, cropWidth, cropHeight)
    }

    /**
     * Saves a drawn signature bitmap to a transparent PNG file.
     */
    fun saveDrawnSignature(context: Context, rawBitmap: Bitmap): File {
        val trimmed = trimTransparentBorders(rawBitmap, paddingPx = 20)
        val file = File(getSignaturesDir(context), "drawn_sig_${UUID.randomUUID()}.png")
        FileOutputStream(file).use { out ->
            trimmed.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        if (trimmed != rawBitmap) {
            trimmed.recycle()
        }
        return file
    }

    /**
     * Renders a typed signature into a transparent PNG with calligraphic/cursive typography.
     */
    fun generateTypedSignature(
        context: Context,
        text: String,
        style: TypedSignatureStyle,
        colorArgb: Int
    ): File {
        val cleanText = text.trim().ifEmpty { "Signature" }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            color = colorArgb
            textSize = 100f
        }

        when (style) {
            TypedSignatureStyle.CURSIVE -> {
                paint.typeface = Typeface.create("cursive", Typeface.ITALIC)
            }
            TypedSignatureStyle.CALLIGRAPHY -> {
                paint.typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD_ITALIC)
            }
            TypedSignatureStyle.CASUAL -> {
                paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.ITALIC)
            }
            TypedSignatureStyle.DATE_STAMP -> {
                paint.typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
                paint.textSize = 72f
            }
        }

        val textBounds = Rect()
        paint.getTextBounds(cleanText, 0, cleanText.length, textBounds)

        val dateStr = if (style == TypedSignatureStyle.DATE_STAMP) {
            val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
            "Digitally Signed • ${sdf.format(Date())}"
        } else null

        val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorArgb
            textSize = 36f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            alpha = 180
        }

        val dateBounds = Rect()
        if (dateStr != null) {
            datePaint.getTextBounds(dateStr, 0, dateStr.length, dateBounds)
        }

        val contentWidth = max(textBounds.width(), dateBounds.width()) + 80
        val contentHeight = textBounds.height() + (if (dateStr != null) dateBounds.height() + 50 else 0) + 80

        val bitmap = Bitmap.createBitmap(contentWidth, contentHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val textX = 40f
        val textY = 40f + textBounds.height()
        canvas.drawText(cleanText, textX, textY, paint)

        if (dateStr != null) {
            // Draw a subtle line between signature and date
            val lineY = textY + 20f
            val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = colorArgb
                strokeWidth = 3f
                alpha = 120
            }
            canvas.drawLine(textX, lineY, textX + contentWidth - 80f, lineY, linePaint)
            canvas.drawText(dateStr, textX, lineY + 35f, datePaint)
        }

        val trimmed = trimTransparentBorders(bitmap, paddingPx = 16)
        val file = File(getSignaturesDir(context), "typed_sig_${UUID.randomUUID()}.png")
        FileOutputStream(file).use { out ->
            trimmed.compress(Bitmap.CompressFormat.PNG, 100, out)
        }

        if (trimmed != bitmap) {
            trimmed.recycle()
        }
        bitmap.recycle()

        return file
    }

    /**
     * Imports an image signature and optionally removes light/white background to create clean transparency.
     */
    fun processImportedSignature(
        context: Context,
        inputUri: Uri,
        makeTransparent: Boolean
    ): File {
        val originalBitmap = context.contentResolver.openInputStream(inputUri)?.use { stream ->
            BitmapFactory.decodeStream(stream)
        } ?: throw IllegalArgumentException("Cannot decode image from $inputUri")

        val processedBitmap: Bitmap
        if (makeTransparent) {
            val width = originalBitmap.width
            val height = originalBitmap.height
            val pixels = IntArray(width * height)
            originalBitmap.getPixels(pixels, 0, width, 0, 0, width, height)

            for (i in pixels.indices) {
                val color = pixels[i]
                val r = (color shr 16) and 0xFF
                val g = (color shr 8) and 0xFF
                val b = color and 0xFF

                // Relative luminance formula
                val luminance = (0.299 * r + 0.587 * g + 0.114 * b).toInt()

                if (luminance >= 225) {
                    // Light paper/white background -> completely transparent
                    pixels[i] = 0x00000000
                } else if (luminance > 160) {
                    // Gradual feathering for smooth ink antialiasing
                    val alphaRatio = (225 - luminance) / 65f
                    val newAlpha = (alphaRatio * 255).toInt().coerceIn(0, 255)
                    pixels[i] = (newAlpha shl 24) or (r shl 16) or (g shl 8) or b
                }
            }

            processedBitmap = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
        } else {
            processedBitmap = originalBitmap.copy(Bitmap.Config.ARGB_8888, true)
        }

        val trimmed = trimTransparentBorders(processedBitmap, paddingPx = 16)
        val file = File(getSignaturesDir(context), "imported_sig_${UUID.randomUUID()}.png")
        FileOutputStream(file).use { out ->
            trimmed.compress(Bitmap.CompressFormat.PNG, 100, out)
        }

        if (trimmed != processedBitmap) {
            trimmed.recycle()
        }
        if (processedBitmap != originalBitmap) {
            processedBitmap.recycle()
        }
        originalBitmap.recycle()

        return file
    }

    /**
     * Signs the specified PDF document by writing signatures directly onto the PDF stream.
     * Preserves original vector streams, page dimensions, text, hyperlinks, and structure.
     * Does NOT rasterize the document.
     */
    fun signPdfDocument(
        context: Context,
        sourceUri: Uri,
        destFile: File,
        signatures: List<SignatureItem>,
        password: String? = null,
        onProgress: (String) -> Unit = {}
    ): File {
        if (signatures.isEmpty()) {
            throw IllegalArgumentException("At least one signature is required to sign the PDF.")
        }

        onProgress("Loading source PDF document...")
        var inputStream: InputStream? = null
        var doc: PDDocument? = null

        try {
            inputStream = context.contentResolver.openInputStream(sourceUri)
                ?: throw IllegalStateException("Cannot open source PDF stream from $sourceUri")

            val memSetting = LargeFileMemoryManager.getDiskOnlyMemorySetting(context)
            doc = if (!password.isNullOrBlank()) {
                PDDocument.load(inputStream, password, memSetting)
            } else {
                PDDocument.load(inputStream, memSetting)
            }

            val pageCount = doc.numberOfPages
            if (pageCount <= 0) {
                throw IllegalStateException("The document contains no pages.")
            }

            onProgress("Embedding signatures into document...")
            val signaturesByPage = signatures.groupBy { it.pageIndex }

            for ((pageIndex, pageSignatures) in signaturesByPage) {
                if (pageIndex !in 0 until pageCount) continue

                val page = doc.getPage(pageIndex)
                val cropBox = page.cropBox ?: page.mediaBox ?: PDRectangle.A4
                val rotation = (page.rotation % 360 + 360) % 360

                // Physical page dimensions in points
                val pw = cropBox.width
                val ph = cropBox.height

                // Visible dimensions on screen (accounting for page rotation)
                val visibleW = if (rotation == 90 || rotation == 270) ph else pw
                val visibleH = if (rotation == 90 || rotation == 270) pw else ph

                PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                    for (sigItem in pageSignatures) {
                        if (!sigItem.bitmapFile.exists()) continue

                        val sigBitmap = BitmapFactory.decodeFile(sigItem.bitmapFile.absolutePath)
                            ?: continue

                        val pdImage = LosslessFactory.createFromImage(doc, sigBitmap)

                        // Visible dimensions of the signature box in points
                        val wVis = sigItem.normWidth * visibleW
                        val hVis = sigItem.normHeight * visibleH

                        // Center of the signature box in visible screen coordinates
                        val centerVisX = (sigItem.normX + sigItem.normWidth / 2f) * visibleW
                        val centerVisY = (sigItem.normY + sigItem.normHeight / 2f) * visibleH

                        // Map screen center (0,0 top-left) to unrotated PDF space (0,0 bottom-left of cropBox)
                        val centerPdfX: Float
                        val centerPdfY: Float
                        val anglePdf: Float

                        when (rotation) {
                            0 -> {
                                centerPdfX = cropBox.lowerLeftX + centerVisX
                                centerPdfY = cropBox.lowerLeftY + (visibleH - centerVisY)
                                anglePdf = -sigItem.rotationDeg
                            }
                            90 -> {
                                centerPdfX = cropBox.lowerLeftX + centerVisY
                                centerPdfY = cropBox.lowerLeftY + centerVisX
                                anglePdf = -sigItem.rotationDeg - 90f
                            }
                            180 -> {
                                centerPdfX = cropBox.lowerLeftX + (visibleW - centerVisX)
                                centerPdfY = cropBox.lowerLeftY + centerVisY
                                anglePdf = -sigItem.rotationDeg - 180f
                            }
                            270 -> {
                                centerPdfX = cropBox.lowerLeftX + (visibleH - centerVisY)
                                centerPdfY = cropBox.lowerLeftY + (visibleW - centerVisX)
                                anglePdf = -sigItem.rotationDeg - 270f
                            }
                            else -> {
                                centerPdfX = cropBox.lowerLeftX + centerVisX
                                centerPdfY = cropBox.lowerLeftY + (visibleH - centerVisY)
                                anglePdf = -sigItem.rotationDeg
                            }
                        }

                        cs.saveGraphicsState()
                        // Apply transform matrix: translate to center, rotate, then draw image centered
                        cs.transform(Matrix.getTranslateInstance(centerPdfX, centerPdfY))
                        if (anglePdf != 0f) {
                            cs.transform(Matrix.getRotateInstance(Math.toRadians(anglePdf.toDouble()), 0f, 0f))
                        }
                        cs.drawImage(pdImage, -wVis / 2f, -hVis / 2f, wVis, hVis)
                        cs.restoreGraphicsState()

                        sigBitmap.recycle()
                    }
                }
            }

            onProgress("Saving signed PDF document...")
            destFile.parentFile?.mkdirs()
            doc.save(destFile)

            // Validate that the output file exists and is greater than 0 bytes
            if (!destFile.exists() || destFile.length() <= 0) {
                throw IllegalStateException("Failed to write signed PDF to destination file.")
            }

            return destFile
        } finally {
            try {
                doc?.close()
            } catch (ignored: Exception) {}
            try {
                inputStream?.close()
            } catch (ignored: Exception) {}
        }
    }
}
