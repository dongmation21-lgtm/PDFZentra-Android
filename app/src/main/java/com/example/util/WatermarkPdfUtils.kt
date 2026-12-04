package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.example.model.WatermarkConfig
import com.example.model.WatermarkFont
import com.example.model.WatermarkLayer
import com.example.model.WatermarkPageScope
import com.example.model.WatermarkPosition
import com.example.model.WatermarkType
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.util.Matrix
import java.io.File
import java.io.InputStream
import kotlin.math.max

object WatermarkPdfUtils {

    /**
     * Parses a page range string such as "1-3, 5, 8-10" into a 0-indexed set of page indices.
     */
    fun parsePageRange(rangeStr: String, totalPages: Int): Set<Int> {
        if (rangeStr.isBlank() || totalPages <= 0) return emptySet()
        val result = mutableSetOf<Int>()

        val tokens = rangeStr.split(",")
        for (token in tokens) {
            val trimmed = token.trim()
            if (trimmed.isEmpty()) continue

            if (trimmed.contains("-")) {
                val parts = trimmed.split("-")
                if (parts.size == 2) {
                    val start = parts[0].trim().toIntOrNull()
                    val end = parts[1].trim().toIntOrNull()
                    if (start != null && end != null) {
                        val minP = minOf(start, end).coerceIn(1, totalPages)
                        val maxP = maxOf(start, end).coerceIn(1, totalPages)
                        for (p in minP..maxP) {
                            result.add(p - 1)
                        }
                    }
                }
            } else {
                val page = trimmed.toIntOrNull()
                if (page != null && page in 1..totalPages) {
                    result.add(page - 1)
                }
            }
        }
        return result
    }

    /**
     * Determines which 0-indexed page indices should receive the watermark.
     */
    fun getTargetPages(scope: WatermarkPageScope, customRange: String, totalPages: Int): Set<Int> {
        if (totalPages <= 0) return emptySet()
        return when (scope) {
            WatermarkPageScope.ALL -> (0 until totalPages).toSet()
            WatermarkPageScope.ODD_ONLY -> (0 until totalPages).filter { (it + 1) % 2 != 0 }.toSet()
            WatermarkPageScope.EVEN_ONLY -> (0 until totalPages).filter { (it + 1) % 2 == 0 }.toSet()
            WatermarkPageScope.CUSTOM_RANGE -> {
                val parsed = parsePageRange(customRange, totalPages)
                if (parsed.isEmpty()) (0 until totalPages).toSet() else parsed
            }
        }
    }

    /**
     * Resolves the corresponding PDF standard Type 1 font.
     */
    fun getPDFont(font: WatermarkFont): PDType1Font {
        return when (font) {
            WatermarkFont.HELVETICA -> PDType1Font.HELVETICA
            WatermarkFont.HELVETICA_BOLD -> PDType1Font.HELVETICA_BOLD
            WatermarkFont.TIMES_ROMAN -> PDType1Font.TIMES_ROMAN
            WatermarkFont.TIMES_BOLD -> PDType1Font.TIMES_BOLD
            WatermarkFont.COURIER -> PDType1Font.COURIER
            WatermarkFont.COURIER_BOLD -> PDType1Font.COURIER_BOLD
        }
    }

    /**
     * Applies a text or image watermark to the target pages of a PDF document.
     * Preserves original document text, vector paths, images, and links without rasterization.
     */
    fun applyWatermark(
        context: Context,
        sourceUri: Uri,
        destFile: File,
        config: WatermarkConfig,
        password: String? = null,
        onProgress: (String) -> Unit = {}
    ): File {
        onProgress("Opening source PDF document...")
        var inputStream: InputStream? = null
        var doc: PDDocument? = null
        var imageBitmap: Bitmap? = null

        try {
            inputStream = context.contentResolver.openInputStream(sourceUri)
                ?: throw IllegalStateException("Cannot open input stream for $sourceUri")

            val memSetting = LargeFileMemoryManager.getDiskOnlyMemorySetting(context)
            doc = if (!password.isNullOrBlank()) {
                PDDocument.load(inputStream, password, memSetting)
            } else {
                PDDocument.load(inputStream, memSetting)
            }

            val totalPages = doc.numberOfPages
            if (totalPages <= 0) {
                throw IllegalStateException("The document contains no pages.")
            }

            val targetPages = getTargetPages(config.pageScope, config.customPageRange, totalPages)
            onProgress("Applying watermark to ${targetPages.size} of $totalPages pages...")

            val pdFont = getPDFont(config.font)
            val cleanText = config.text.replace("\r", "").replace("\n", " ").trim()
            val printableText = cleanText.map { if (it.code in 32..126) it else '?' }.joinToString("")
                .ifEmpty { "WATERMARK" }

            val r = ((config.colorArgb shr 16) and 0xFF) / 255f
            val g = ((config.colorArgb shr 8) and 0xFF) / 255f
            val b = (config.colorArgb and 0xFF) / 255f

            // Prepare image bitmap if image watermark is selected
            imageBitmap = if (config.type == WatermarkType.IMAGE) {
                when {
                    config.imageFile != null && config.imageFile.exists() -> {
                        BitmapFactory.decodeFile(config.imageFile.absolutePath)
                    }
                    config.imageUri != null -> {
                        context.contentResolver.openInputStream(config.imageUri)?.use { stream ->
                            BitmapFactory.decodeStream(stream)
                        }
                    }
                    else -> null
                }
            } else null

            for (pageIndex in targetPages) {
                if (pageIndex !in 0 until totalPages) continue

                val page = doc.getPage(pageIndex)
                val cropBox = page.cropBox ?: page.mediaBox ?: PDRectangle.A4
                val rotation = (page.rotation % 360 + 360) % 360

                val pw = cropBox.width
                val ph = cropBox.height

                val visibleW = if (rotation == 90 || rotation == 270) ph else pw
                val visibleH = if (rotation == 90 || rotation == 270) pw else ph

                val appendMode = if (config.layer == WatermarkLayer.BEHIND) {
                    PDPageContentStream.AppendMode.PREPEND
                } else {
                    PDPageContentStream.AppendMode.APPEND
                }

                PDPageContentStream(doc, page, appendMode, true, true).use { cs ->
                    // Set opacity via PDExtendedGraphicsState
                    val gState = PDExtendedGraphicsState().apply {
                        nonStrokingAlphaConstant = config.opacity.coerceIn(0.05f, 1.0f)
                        strokingAlphaConstant = config.opacity.coerceIn(0.05f, 1.0f)
                    }
                    cs.setGraphicsStateParameters(gState)

                    if (config.type == WatermarkType.TEXT) {
                        val fontSize = config.fontSizePt
                        val textWidth = try {
                            pdFont.getStringWidth(printableText) / 1000f * fontSize
                        } catch (e: Exception) {
                            printableText.length * fontSize * 0.5f
                        }
                        val textHeight = fontSize * 0.8f

                        if (config.position == WatermarkPosition.TILE) {
                            // Tiled/Repeated pattern across the page
                            val stepX = max(180f, textWidth * 1.25f)
                            val stepY = max(140f, textHeight * 3.5f)

                            var yVis = stepY * 0.5f
                            while (yVis < visibleH + stepY * 0.5f) {
                                var xVis = stepX * 0.4f
                                while (xVis < visibleW + stepX * 0.5f) {
                                    drawTextWatermarkAt(
                                        cs = cs,
                                        cropBox = cropBox,
                                        rotation = rotation,
                                        visibleW = visibleW,
                                        visibleH = visibleH,
                                        centerVisX = xVis,
                                        centerVisY = yVis,
                                        textWidth = textWidth,
                                        textHeight = textHeight,
                                        rotationDeg = config.rotationDeg,
                                        pdFont = pdFont,
                                        fontSize = fontSize,
                                        r = r, g = g, b = b,
                                        printableText = printableText
                                    )
                                    xVis += stepX
                                }
                                yVis += stepY
                            }
                        } else {
                            // Single placement: Center, Top, or Bottom
                            val (centerVisX, centerVisY) = when (config.position) {
                                WatermarkPosition.TOP -> (visibleW / 2f) to (visibleH * 0.18f)
                                WatermarkPosition.BOTTOM -> (visibleW / 2f) to (visibleH * 0.82f)
                                else -> (visibleW / 2f) to (visibleH / 2f) // CENTER
                            }

                            drawTextWatermarkAt(
                                cs = cs,
                                cropBox = cropBox,
                                rotation = rotation,
                                visibleW = visibleW,
                                visibleH = visibleH,
                                centerVisX = centerVisX,
                                centerVisY = centerVisY,
                                textWidth = textWidth,
                                textHeight = textHeight,
                                rotationDeg = config.rotationDeg,
                                pdFont = pdFont,
                                fontSize = fontSize,
                                r = r, g = g, b = b,
                                printableText = printableText
                            )
                        }
                    } else if (config.type == WatermarkType.IMAGE && imageBitmap != null) {
                        val pdImage = LosslessFactory.createFromImage(doc, imageBitmap)

                        val imgWidthVis = visibleW * config.imageScale.coerceIn(0.1f, 0.95f)
                        val imgHeightVis = imgWidthVis * (imageBitmap.height.toFloat() / imageBitmap.width.toFloat())

                        if (config.position == WatermarkPosition.TILE) {
                            val stepX = max(140f, imgWidthVis * 1.4f)
                            val stepY = max(140f, imgHeightVis * 1.4f)

                            var yVis = stepY * 0.5f
                            while (yVis < visibleH + stepY * 0.5f) {
                                var xVis = stepX * 0.5f
                                while (xVis < visibleW + stepX * 0.5f) {
                                    drawImageWatermarkAt(
                                        cs = cs,
                                        cropBox = cropBox,
                                        rotation = rotation,
                                        visibleW = visibleW,
                                        visibleH = visibleH,
                                        centerVisX = xVis,
                                        centerVisY = yVis,
                                        imgWidthVis = imgWidthVis,
                                        imgHeightVis = imgHeightVis,
                                        rotationDeg = config.rotationDeg,
                                        pdImage = pdImage
                                    )
                                    xVis += stepX
                                }
                                yVis += stepY
                            }
                        } else {
                            val (centerVisX, centerVisY) = when (config.position) {
                                WatermarkPosition.TOP -> (visibleW / 2f) to (visibleH * 0.18f)
                                WatermarkPosition.BOTTOM -> (visibleW / 2f) to (visibleH * 0.82f)
                                else -> (visibleW / 2f) to (visibleH / 2f) // CENTER
                            }

                            drawImageWatermarkAt(
                                cs = cs,
                                cropBox = cropBox,
                                rotation = rotation,
                                visibleW = visibleW,
                                visibleH = visibleH,
                                centerVisX = centerVisX,
                                centerVisY = centerVisY,
                                imgWidthVis = imgWidthVis,
                                imgHeightVis = imgHeightVis,
                                rotationDeg = config.rotationDeg,
                                pdImage = pdImage
                            )
                        }
                    }
                }
            }

            onProgress("Saving watermarked PDF document...")
            destFile.parentFile?.mkdirs()
            doc.save(destFile)

            if (!destFile.exists() || destFile.length() <= 0) {
                throw IllegalStateException("Failed to write watermarked PDF.")
            }

            PdfUtils.validatePdf(destFile)
            return destFile
        } finally {
            try { imageBitmap?.recycle() } catch (ignored: Exception) {}
            try { doc?.close() } catch (ignored: Exception) {}
            try { inputStream?.close() } catch (ignored: Exception) {}
        }
    }

    private fun drawTextWatermarkAt(
        cs: PDPageContentStream,
        cropBox: PDRectangle,
        rotation: Int,
        visibleW: Float,
        visibleH: Float,
        centerVisX: Float,
        centerVisY: Float,
        textWidth: Float,
        textHeight: Float,
        rotationDeg: Float,
        pdFont: PDType1Font,
        fontSize: Float,
        r: Float, g: Float, b: Float,
        printableText: String
    ) {
        val (centerPdfX, centerPdfY, anglePdf) = mapVisibleToPdfCoords(
            cropBox = cropBox,
            rotation = rotation,
            visibleW = visibleW,
            visibleH = visibleH,
            centerVisX = centerVisX,
            centerVisY = centerVisY,
            rotationDeg = rotationDeg
        )

        cs.saveGraphicsState()
        cs.transform(Matrix.getTranslateInstance(centerPdfX, centerPdfY))
        if (anglePdf != 0f) {
            cs.transform(Matrix.getRotateInstance(Math.toRadians(anglePdf.toDouble()), 0f, 0f))
        }

        cs.beginText()
        cs.setFont(pdFont, fontSize)
        cs.setNonStrokingColor(r, g, b)
        // Center text on origin
        cs.newLineAtOffset(-textWidth / 2f, -textHeight / 2f)
        try {
            cs.showText(printableText)
        } catch (ignored: Exception) {
            val safe = printableText.map { if (it.code in 32..126) it else '?' }.joinToString("")
            cs.showText(safe)
        }
        cs.endText()
        cs.restoreGraphicsState()
    }

    private fun drawImageWatermarkAt(
        cs: PDPageContentStream,
        cropBox: PDRectangle,
        rotation: Int,
        visibleW: Float,
        visibleH: Float,
        centerVisX: Float,
        centerVisY: Float,
        imgWidthVis: Float,
        imgHeightVis: Float,
        rotationDeg: Float,
        pdImage: com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
    ) {
        val (centerPdfX, centerPdfY, anglePdf) = mapVisibleToPdfCoords(
            cropBox = cropBox,
            rotation = rotation,
            visibleW = visibleW,
            visibleH = visibleH,
            centerVisX = centerVisX,
            centerVisY = centerVisY,
            rotationDeg = rotationDeg
        )

        cs.saveGraphicsState()
        cs.transform(Matrix.getTranslateInstance(centerPdfX, centerPdfY))
        if (anglePdf != 0f) {
            cs.transform(Matrix.getRotateInstance(Math.toRadians(anglePdf.toDouble()), 0f, 0f))
        }
        cs.drawImage(pdImage, -imgWidthVis / 2f, -imgHeightVis / 2f, imgWidthVis, imgHeightVis)
        cs.restoreGraphicsState()
    }

    private fun mapVisibleToPdfCoords(
        cropBox: PDRectangle,
        rotation: Int,
        visibleW: Float,
        visibleH: Float,
        centerVisX: Float,
        centerVisY: Float,
        rotationDeg: Float
    ): Triple<Float, Float, Float> {
        val centerPdfX: Float
        val centerPdfY: Float
        val anglePdf: Float

        when (rotation) {
            0 -> {
                centerPdfX = cropBox.lowerLeftX + centerVisX
                centerPdfY = cropBox.lowerLeftY + (visibleH - centerVisY)
                anglePdf = -rotationDeg
            }
            90 -> {
                centerPdfX = cropBox.lowerLeftX + centerVisY
                centerPdfY = cropBox.lowerLeftY + centerVisX
                anglePdf = -rotationDeg - 90f
            }
            180 -> {
                centerPdfX = cropBox.lowerLeftX + (visibleW - centerVisX)
                centerPdfY = cropBox.lowerLeftY + centerVisY
                anglePdf = -rotationDeg - 180f
            }
            270 -> {
                centerPdfX = cropBox.lowerLeftX + (visibleH - centerVisY)
                centerPdfY = cropBox.lowerLeftY + (visibleW - centerVisX)
                anglePdf = -rotationDeg - 270f
            }
            else -> {
                centerPdfX = cropBox.lowerLeftX + centerVisX
                centerPdfY = cropBox.lowerLeftY + (visibleH - centerVisY)
                anglePdf = -rotationDeg
            }
        }

        return Triple(centerPdfX, centerPdfY, anglePdf)
    }
}
