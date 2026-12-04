package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.example.model.AnimatedContentMode
import com.example.model.ImageItem
import com.example.model.ImageToPdfMode
import com.example.model.ImageToPdfPageSize
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.util.Locale
import java.util.concurrent.CancellationException
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import kotlin.math.max

object StreamingPdfWriter {

    private class CountingOutputStream(private val wrapped: BufferedOutputStream) : OutputStream() {
        var bytesWrittenTotal: Long = 0L
            private set

        override fun write(b: Int) {
            wrapped.write(b)
            bytesWrittenTotal++
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            wrapped.write(b, off, len)
            bytesWrittenTotal += len
        }

        override fun flush() {
            wrapped.flush()
        }

        override fun close() {
            wrapped.close()
        }
    }

    private fun CountingOutputStream.writeAscii(str: String) {
        val bytes = str.toByteArray(Charsets.US_ASCII)
        write(bytes, 0, bytes.size)
    }

    data class PageLayout(
        val pageWidth: Float,
        val pageHeight: Float,
        val drawW: Float,
        val drawH: Float,
        val drawX: Float,
        val drawY: Float
    )

    fun createPdf(
        context: Context,
        images: List<ImageItem>,
        destFile: File,
        mode: ImageToPdfMode,
        compressionQuality: Int = 75,
        onProgress: (current: Int, total: Int, itemMessage: String) -> Unit = { _, _, _ -> },
        isCancelled: () -> Boolean = { false },
        pageSize: ImageToPdfPageSize = ImageToPdfPageSize.ORIGINAL_DIMENSIONS,
        animatedContentMode: AnimatedContentMode = AnimatedContentMode.FLIPBOOK_SMOOTH
    ): File {
        val total = images.size
        if (total == 0) throw IllegalArgumentException("No images selected for conversion")

        // 1. Storage Space Check
        val targetDir = destFile.parentFile ?: context.cacheDir
        if (!targetDir.exists()) {
            targetDir.mkdirs()
        }
        val usableSpace = targetDir.usableSpace
        var estimatedRequiredSpace = 0L
        for (img in images) {
            estimatedRequiredSpace += if (img.sizeBytes > 0) img.sizeBytes else 2_000_000L
        }
        val minSafetyMargin = 20L * 1024 * 1024 // 20 MB safety margin
        val requiredSafetySpace = if (mode == ImageToPdfMode.COMPRESSED) {
            max(minSafetyMargin, estimatedRequiredSpace / 2 + minSafetyMargin)
        } else {
            estimatedRequiredSpace + minSafetyMargin
        }

        if (usableSpace > 0 && usableSpace < requiredSafetySpace) {
            throw IOException(
                "Insufficient storage space: Converting ${images.size} images requires approximately " +
                        "${FileUtils.formatFileSize(requiredSafetySpace)}, but only ${FileUtils.formatFileSize(usableSpace)} " +
                        "is available on your device. Please free up space and try again."
            )
        }

        // 2. Atomic Temporary File
        val tempFile = File(targetDir, "${destFile.name}.tmp_${System.currentTimeMillis()}")
        val fos = FileOutputStream(tempFile)
        val cos = CountingOutputStream(BufferedOutputStream(fos, 65536))

        // Dynamic offset table for indirect objects
        // Index 0 unused, index i holds byte offset of object i
        val offsets = ArrayList<Long>()
        offsets.add(0L) // dummy 0th entry

        var nextObjId = 1
        fun registerObject(): Int {
            val id = nextObjId++
            while (offsets.size <= id) {
                offsets.add(0L)
            }
            offsets[id] = cos.bytesWrittenTotal
            return id
        }

        val pageObjectIds = ArrayList<Int>(total)

        try {
            // PDF Header (%PDF-1.4 with binary comment ensuring binary mode handling)
            cos.writeAscii("%PDF-1.4\n%\u00E2\u00E3\u00CF\u00D3\n")

            // Reserve Object ID for Pages root (which will be written after all pages succeed)
            val pagesRootObjId = 1
            nextObjId = 2 // Content and Page objects will start at ID 2

            // 3. Process each image sequentially (strictly bounded O(1) memory)
            for (i in 0 until total) {
                if (isCancelled()) throw CancellationException("Operation cancelled by user")

                val item = images[i]
                val currentNum = i + 1

                onProgress(i, total, "Processing image $currentNum of $total: ${item.name}")

                val animMeta = ImageDecoderUtils.getAnimationMetadata(context, item.uri, item.name, item.mimeType)
                if (animMeta.isAnimated && animatedContentMode != AnimatedContentMode.POSTER_FRAME) {
                    var frameCounter = 0
                    ImageDecoderUtils.forEachAnimationFrame(context, item.uri, animatedContentMode) { frameIdx, totalFrames, frameBitmap ->
                        if (isCancelled()) throw CancellationException("Operation cancelled by user")
                        frameCounter++
                        val pageObjId = registerObject()
                        val contentObjId = registerObject()
                        val imageObjId = registerObject()
                        val lengthObjId = registerObject()

                        pageObjectIds.add(pageObjId)

                        val frameW = frameBitmap.width.toFloat()
                        val frameH = frameBitmap.height.toFloat()
                        val layout = calculatePageLayout(pageSize, frameW, frameH, frameW, frameH)

                        offsets[pageObjId] = cos.bytesWrittenTotal
                        cos.writeAscii(
                            "$pageObjId 0 obj\n" +
                                    "<< /Type /Page /Parent $pagesRootObjId 0 R " +
                                    "/MediaBox [0 0 ${layout.pageWidth} ${layout.pageHeight}] " +
                                    "/Contents $contentObjId 0 R " +
                                    "/Resources << /XObject << /Im$pageObjId $imageObjId 0 R >> >> >>\n" +
                                    "endobj\n"
                        )

                        val contentStreamStr = "q\n${layout.drawW} 0 0 ${layout.drawH} ${layout.drawX} ${layout.drawY} cm\n/Im$pageObjId Do\nQ\n"
                        val contentBytes = contentStreamStr.toByteArray(Charsets.US_ASCII)

                        offsets[contentObjId] = cos.bytesWrittenTotal
                        cos.writeAscii(
                            "$contentObjId 0 obj\n" +
                                    "<< /Length ${contentBytes.size} >>\n" +
                                    "stream\n"
                        )
                        cos.write(contentBytes, 0, contentBytes.size)
                        cos.writeAscii("\nendstream\nendobj\n")

                        offsets[imageObjId] = cos.bytesWrittenTotal
                        if (mode == ImageToPdfMode.ORIGINAL_NO_COMPRESSION) {
                            cos.writeAscii(
                                "$imageObjId 0 obj\n" +
                                        "<< /Type /XObject /Subtype /Image /Width ${frameBitmap.width} /Height ${frameBitmap.height} " +
                                        "/ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /FlateDecode /Length $lengthObjId 0 R >>\n" +
                                        "stream\n"
                            )
                            val bytesBefore = cos.bytesWrittenTotal
                            streamFlatePixelsDirectly(frameBitmap, cos)
                            val bytesStreamed = cos.bytesWrittenTotal - bytesBefore
                            cos.writeAscii("\nendstream\nendobj\n")
                            offsets[lengthObjId] = cos.bytesWrittenTotal
                            cos.writeAscii("$lengthObjId 0 obj\n$bytesStreamed\nendobj\n")
                        } else {
                            cos.writeAscii(
                                "$imageObjId 0 obj\n" +
                                        "<< /Type /XObject /Subtype /Image /Width ${frameBitmap.width} /Height ${frameBitmap.height} " +
                                        "/ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length $lengthObjId 0 R >>\n" +
                                        "stream\n"
                            )
                            val bytesBefore = cos.bytesWrittenTotal
                            frameBitmap.compress(Bitmap.CompressFormat.JPEG, compressionQuality.coerceIn(10, 98), cos)
                            cos.flush()
                            val bytesStreamed = cos.bytesWrittenTotal - bytesBefore
                            cos.writeAscii("\nendstream\nendobj\n")
                            offsets[lengthObjId] = cos.bytesWrittenTotal
                            cos.writeAscii("$lengthObjId 0 obj\n$bytesStreamed\nendobj\n")
                        }
                    }
                } else {
                    val isJpeg = ImageDecoderUtils.isJpegFormat(context, item.uri, item.name, item.mimeType)
                    val pageObjId = registerObject()
                    val contentObjId = registerObject()
                    val imageObjId = registerObject()
                    val lengthObjId = registerObject()

                    pageObjectIds.add(pageObjId)

                if (mode == ImageToPdfMode.ORIGINAL_NO_COMPRESSION && isJpeg) {
                    val dims = getImageDimensionsAndRotation(context, item.uri, item.name, item.mimeType)
                    val rawW = dims.rawWidth.toFloat()
                    val rawH = dims.rawHeight.toFloat()
                    val rotation = dims.rotation

                    val isRotated90or270 = (rotation == 90 || rotation == 270)
                    val displayW = if (isRotated90or270) rawH else rawW
                    val displayH = if (isRotated90or270) rawW else rawH

                    if (pageSize == ImageToPdfPageSize.ORIGINAL_DIMENSIONS) {
                        // ZERO-COPY STREAMING FOR JPEG (ORIGINAL_DIMENSIONS):
                        // Stream raw DCT bytes from ContentResolver directly to disk.
                        // No Bitmap is allocated. 100% bit-exact original quality.
                        offsets[pageObjId] = cos.bytesWrittenTotal
                        val rotateAttr = if (rotation != 0) " /Rotate $rotation" else ""
                        cos.writeAscii(
                            "$pageObjId 0 obj\n" +
                                    "<< /Type /Page /Parent $pagesRootObjId 0 R " +
                                    "/MediaBox [0 0 $rawW $rawH]$rotateAttr " +
                                    "/Contents $contentObjId 0 R " +
                                    "/Resources << /XObject << /Im$i $imageObjId 0 R >> >> >>\n" +
                                    "endobj\n"
                        )

                        val contentStreamStr = "q\n$rawW 0 0 $rawH 0 0 cm\n/Im$i Do\nQ\n"
                        val contentBytes = contentStreamStr.toByteArray(Charsets.US_ASCII)

                        offsets[contentObjId] = cos.bytesWrittenTotal
                        cos.writeAscii(
                            "$contentObjId 0 obj\n" +
                                    "<< /Length ${contentBytes.size} >>\n" +
                                    "stream\n"
                        )
                        cos.write(contentBytes, 0, contentBytes.size)
                        cos.writeAscii("\nendstream\nendobj\n")

                        offsets[imageObjId] = cos.bytesWrittenTotal
                        cos.writeAscii(
                            "$imageObjId 0 obj\n" +
                                    "<< /Type /XObject /Subtype /Image /Width ${dims.rawWidth} /Height ${dims.rawHeight} " +
                                    "/ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length $lengthObjId 0 R >>\n" +
                                    "stream\n"
                        )

                        var bytesStreamed = 0L
                        try {
                            context.contentResolver.openInputStream(item.uri)?.use { inStream ->
                                val buf = ByteArray(65536)
                                var read: Int
                                while (inStream.read(buf).also { read = it } != -1) {
                                    cos.write(buf, 0, read)
                                    bytesStreamed += read
                                }
                            } ?: throw IOException("Could not open input stream")
                        } catch (e: Exception) {
                            throw IllegalStateException("Failed to read image #${currentNum} (${item.name}): ${e.localizedMessage ?: "File inaccessible"}", e)
                        }

                        cos.writeAscii("\nendstream\nendobj\n")

                        offsets[lengthObjId] = cos.bytesWrittenTotal
                        cos.writeAscii("$lengthObjId 0 obj\n$bytesStreamed\nendobj\n")

                    } else {
                        // JPEG placed into A4 or US_LETTER
                        if (rotation == 0) {
                            // Upright JPEG: Zero-copy scaling into page dimensions
                            val layout = calculatePageLayout(pageSize, rawW, rawH, rawW, rawH)

                            offsets[pageObjId] = cos.bytesWrittenTotal
                            cos.writeAscii(
                                "$pageObjId 0 obj\n" +
                                        "<< /Type /Page /Parent $pagesRootObjId 0 R " +
                                        "/MediaBox [0 0 ${layout.pageWidth} ${layout.pageHeight}] " +
                                        "/Contents $contentObjId 0 R " +
                                        "/Resources << /XObject << /Im$i $imageObjId 0 R >> >> >>\n" +
                                        "endobj\n"
                            )

                            val contentStreamStr = "q\n${layout.drawW} 0 0 ${layout.drawH} ${layout.drawX} ${layout.drawY} cm\n/Im$i Do\nQ\n"
                            val contentBytes = contentStreamStr.toByteArray(Charsets.US_ASCII)

                            offsets[contentObjId] = cos.bytesWrittenTotal
                            cos.writeAscii(
                                "$contentObjId 0 obj\n" +
                                        "<< /Length ${contentBytes.size} >>\n" +
                                        "stream\n"
                            )
                            cos.write(contentBytes, 0, contentBytes.size)
                            cos.writeAscii("\nendstream\nendobj\n")

                            offsets[imageObjId] = cos.bytesWrittenTotal
                            cos.writeAscii(
                                "$imageObjId 0 obj\n" +
                                        "<< /Type /XObject /Subtype /Image /Width ${dims.rawWidth} /Height ${dims.rawHeight} " +
                                        "/ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length $lengthObjId 0 R >>\n" +
                                        "stream\n"
                            )

                            var bytesStreamed = 0L
                            try {
                                context.contentResolver.openInputStream(item.uri)?.use { inStream ->
                                    val buf = ByteArray(65536)
                                    var read: Int
                                    while (inStream.read(buf).also { read = it } != -1) {
                                        cos.write(buf, 0, read)
                                        bytesStreamed += read
                                    }
                                } ?: throw IOException("Could not open input stream")
                            } catch (e: Exception) {
                                throw IllegalStateException("Failed to read image #${currentNum} (${item.name}): ${e.localizedMessage ?: "File inaccessible"}", e)
                            }

                            cos.writeAscii("\nendstream\nendobj\n")

                            offsets[lengthObjId] = cos.bytesWrittenTotal
                            cos.writeAscii("$lengthObjId 0 obj\n$bytesStreamed\nendobj\n")

                        } else {
                            // Rotated JPEG placed into A4/Letter: Decode upright bitmap, stream losslessly to page
                            val bitmap = try {
                                ImageDecoderUtils.decodeFullBitmap(context, item.uri, null)
                            } catch (e: Throwable) {
                                throw IllegalStateException("Failed to decode image #${currentNum} (${item.name})", e)
                            } ?: throw IllegalStateException("Failed to decode image #${currentNum} (${item.name}): Corrupted file.")

                            try {
                                val bW = bitmap.width.toFloat()
                                val bH = bitmap.height.toFloat()
                                val layout = calculatePageLayout(pageSize, bW, bH, bW, bH)

                                offsets[pageObjId] = cos.bytesWrittenTotal
                                cos.writeAscii(
                                    "$pageObjId 0 obj\n" +
                                            "<< /Type /Page /Parent $pagesRootObjId 0 R " +
                                            "/MediaBox [0 0 ${layout.pageWidth} ${layout.pageHeight}] " +
                                            "/Contents $contentObjId 0 R " +
                                            "/Resources << /XObject << /Im$i $imageObjId 0 R >> >> >>\n" +
                                            "endobj\n"
                                )

                                val contentStreamStr = "q\n${layout.drawW} 0 0 ${layout.drawH} ${layout.drawX} ${layout.drawY} cm\n/Im$i Do\nQ\n"
                                val contentBytes = contentStreamStr.toByteArray(Charsets.US_ASCII)

                                offsets[contentObjId] = cos.bytesWrittenTotal
                                cos.writeAscii(
                                    "$contentObjId 0 obj\n" +
                                            "<< /Length ${contentBytes.size} >>\n" +
                                            "stream\n"
                                )
                                cos.write(contentBytes, 0, contentBytes.size)
                                cos.writeAscii("\nendstream\nendobj\n")

                                offsets[imageObjId] = cos.bytesWrittenTotal
                                cos.writeAscii(
                                    "$imageObjId 0 obj\n" +
                                            "<< /Type /XObject /Subtype /Image /Width ${bitmap.width} /Height ${bitmap.height} " +
                                            "/ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length $lengthObjId 0 R >>\n" +
                                            "stream\n"
                                )

                                val bytesBefore = cos.bytesWrittenTotal
                                bitmap.compress(Bitmap.CompressFormat.JPEG, 95, cos)
                                cos.flush()
                                val bytesStreamed = cos.bytesWrittenTotal - bytesBefore

                                cos.writeAscii("\nendstream\nendobj\n")

                                offsets[lengthObjId] = cos.bytesWrittenTotal
                                cos.writeAscii("$lengthObjId 0 obj\n$bytesStreamed\nendobj\n")

                            } finally {
                                bitmap.recycle()
                            }
                        }
                    }

                } else if (mode == ImageToPdfMode.ORIGINAL_NO_COMPRESSION) {
                    // LOSSLESS FLATEDECODE FOR PNG / WEBP / AVIF:
                    // Decode ONE image at full original resolution, stream raw RGB into DeflaterOutputStream,
                    // and recycle bitmap immediately.
                    val bitmap = try {
                        ImageDecoderUtils.decodeFullBitmap(context, item.uri, null)
                    } catch (e: Throwable) {
                        throw IllegalStateException("Failed to decode image #${currentNum} (${item.name}): Out of memory or corrupted file", e)
                    } ?: throw IllegalStateException("Failed to decode image #${currentNum} (${item.name}): The image is unreadable or corrupted.")

                    try {
                        val imgW = bitmap.width.toFloat()
                        val imgH = bitmap.height.toFloat()
                        val layout = calculatePageLayout(pageSize, imgW, imgH, imgW, imgH)

                        offsets[pageObjId] = cos.bytesWrittenTotal
                        cos.writeAscii(
                            "$pageObjId 0 obj\n" +
                                    "<< /Type /Page /Parent $pagesRootObjId 0 R " +
                                    "/MediaBox [0 0 ${layout.pageWidth} ${layout.pageHeight}] " +
                                    "/Contents $contentObjId 0 R " +
                                    "/Resources << /XObject << /Im$i $imageObjId 0 R >> >> >>\n" +
                                    "endobj\n"
                        )

                        val contentStreamStr = "q\n${layout.drawW} 0 0 ${layout.drawH} ${layout.drawX} ${layout.drawY} cm\n/Im$i Do\nQ\n"
                        val contentBytes = contentStreamStr.toByteArray(Charsets.US_ASCII)

                        offsets[contentObjId] = cos.bytesWrittenTotal
                        cos.writeAscii(
                            "$contentObjId 0 obj\n" +
                                    "<< /Length ${contentBytes.size} >>\n" +
                                    "stream\n"
                        )
                        cos.write(contentBytes, 0, contentBytes.size)
                        cos.writeAscii("\nendstream\nendobj\n")

                        offsets[imageObjId] = cos.bytesWrittenTotal
                        cos.writeAscii(
                            "$imageObjId 0 obj\n" +
                                    "<< /Type /XObject /Subtype /Image /Width ${bitmap.width} /Height ${bitmap.height} " +
                                    "/ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /FlateDecode /Length $lengthObjId 0 R >>\n" +
                                    "stream\n"
                        )

                        val bytesBefore = cos.bytesWrittenTotal
                        streamFlatePixelsDirectly(bitmap, cos)
                        val bytesStreamed = cos.bytesWrittenTotal - bytesBefore

                        cos.writeAscii("\nendstream\nendobj\n")

                        offsets[lengthObjId] = cos.bytesWrittenTotal
                        cos.writeAscii("$lengthObjId 0 obj\n$bytesStreamed\nendobj\n")

                    } finally {
                        bitmap.recycle() // Recycle immediately to guarantee O(1) memory
                    }

                } else {
                    // COMPRESSED MODE:
                    // Decode ONE image with appropriate dimension bounds, compress to JPEG directly into the stream,
                    // and recycle bitmap immediately.
                    val maxDim = when {
                        compressionQuality <= 50 -> 1400
                        compressionQuality <= 75 -> 2000
                        else -> 2800
                    }
                    val bitmap = try {
                        ImageDecoderUtils.decodeFullBitmap(context, item.uri, maxDim)
                    } catch (e: Throwable) {
                        throw IllegalStateException("Failed to decode image #${currentNum} (${item.name}) for compression: Out of memory or corrupted file", e)
                    } ?: throw IllegalStateException("Failed to decode image #${currentNum} (${item.name}): The image is unreadable or corrupted.")

                    try {
                        val imgW = bitmap.width.toFloat()
                        val imgH = bitmap.height.toFloat()
                        val layout = calculatePageLayout(pageSize, imgW, imgH, imgW, imgH)

                        offsets[pageObjId] = cos.bytesWrittenTotal
                        cos.writeAscii(
                            "$pageObjId 0 obj\n" +
                                    "<< /Type /Page /Parent $pagesRootObjId 0 R " +
                                    "/MediaBox [0 0 ${layout.pageWidth} ${layout.pageHeight}] " +
                                    "/Contents $contentObjId 0 R " +
                                    "/Resources << /XObject << /Im$i $imageObjId 0 R >> >> >>\n" +
                                    "endobj\n"
                        )

                        val contentStreamStr = "q\n${layout.drawW} 0 0 ${layout.drawH} ${layout.drawX} ${layout.drawY} cm\n/Im$i Do\nQ\n"
                        val contentBytes = contentStreamStr.toByteArray(Charsets.US_ASCII)

                        offsets[contentObjId] = cos.bytesWrittenTotal
                        cos.writeAscii(
                            "$contentObjId 0 obj\n" +
                                    "<< /Length ${contentBytes.size} >>\n" +
                                    "stream\n"
                        )
                        cos.write(contentBytes, 0, contentBytes.size)
                        cos.writeAscii("\nendstream\nendobj\n")

                        offsets[imageObjId] = cos.bytesWrittenTotal
                        cos.writeAscii(
                            "$imageObjId 0 obj\n" +
                                    "<< /Type /XObject /Subtype /Image /Width ${bitmap.width} /Height ${bitmap.height} " +
                                    "/ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length $lengthObjId 0 R >>\n" +
                                    "stream\n"
                        )

                        val bytesBefore = cos.bytesWrittenTotal
                        bitmap.compress(Bitmap.CompressFormat.JPEG, compressionQuality.coerceIn(10, 98), cos)
                        cos.flush()
                        val bytesStreamed = cos.bytesWrittenTotal - bytesBefore

                        cos.writeAscii("\nendstream\nendobj\n")

                        offsets[lengthObjId] = cos.bytesWrittenTotal
                        cos.writeAscii("$lengthObjId 0 obj\n$bytesStreamed\nendobj\n")

                    } finally {
                        bitmap.recycle() // Recycle immediately to guarantee O(1) memory
                    }
                }
                }

                // Explicit GC hint every 50 items to keep native memory completely flat
                if (currentNum % 50 == 0) {
                    System.gc()
                }

                onProgress(currentNum, total, "Processed image $currentNum of $total: ${item.name}")
            }

            if (isCancelled()) throw CancellationException("Operation cancelled by user")
            if (pageObjectIds.isEmpty()) throw IllegalStateException("No valid pages were written to the PDF.")

            // 4. Object 1: Pages Root Dictionary
            offsets[pagesRootObjId] = cos.bytesWrittenTotal
            val kidsBuilder = StringBuilder()
            for (pId in pageObjectIds) {
                kidsBuilder.append("$pId 0 R ")
            }
            cos.writeAscii(
                "$pagesRootObjId 0 obj\n" +
                        "<< /Type /Pages /Kids [ $kidsBuilder] /Count ${pageObjectIds.size} >>\n" +
                        "endobj\n"
            )

            // 5. Catalog Object
            val catalogObjId = registerObject()
            offsets[catalogObjId] = cos.bytesWrittenTotal
            cos.writeAscii(
                "$catalogObjId 0 obj\n" +
                        "<< /Type /Catalog /Pages $pagesRootObjId 0 R >>\n" +
                        "endobj\n"
            )

            // 6. Cross-Reference (xref) Table
            val totalObjects = nextObjId - 1
            val xrefOffset = cos.bytesWrittenTotal
            cos.writeAscii("xref\n0 ${totalObjects + 1}\n0000000000 65535 f \n")
            for (k in 1..totalObjects) {
                val off = offsets[k]
                val offsetStr = String.format(Locale.US, "%010d 00000 n \n", off)
                cos.writeAscii(offsetStr)
            }

            // 7. Trailer
            cos.writeAscii(
                "trailer\n" +
                        "<<\n" +
                        "  /Size ${totalObjects + 1}\n" +
                        "  /Root $catalogObjId 0 R\n" +
                        ">>\n" +
                        "startxref\n" +
                        "$xrefOffset\n" +
                        "%%EOF\n"
            )

            cos.flush()
            fos.fd.sync() // Ensure all bytes are safely written to physical disk
            cos.close()

            // 8. Atomic Validation and Publication
            val writtenPages = PdfUtils.validatePdf(tempFile)
            if (writtenPages != pageObjectIds.size) {
                throw IllegalStateException("Validation mismatch: Expected ${pageObjectIds.size} pages but generated PDF has $writtenPages pages.")
            }

            // Atomic rename or replace
            if (destFile.exists()) {
                destFile.delete()
            }
            val renamed = tempFile.renameTo(destFile)
            if (!renamed) {
                tempFile.inputStream().use { input ->
                    destFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
                tempFile.delete()
            }

            return destFile

        } catch (e: Exception) {
            try {
                cos.close()
            } catch (ignored: Exception) {
            }
            tempFile.delete()
            throw e
        }
    }

    private fun calculatePageLayout(
        pageSize: ImageToPdfPageSize,
        displayW: Float,
        displayH: Float,
        imgW: Float,
        imgH: Float
    ): PageLayout {
        return when (pageSize) {
            ImageToPdfPageSize.ORIGINAL_DIMENSIONS -> {
                PageLayout(
                    pageWidth = imgW,
                    pageHeight = imgH,
                    drawW = imgW,
                    drawH = imgH,
                    drawX = 0f,
                    drawY = 0f
                )
            }
            ImageToPdfPageSize.A4 -> {
                // A4 dimensions in points: 595.276f x 841.890f
                val (paperW, paperH) = if (displayW > displayH) {
                    841.890f to 595.276f // Landscape
                } else {
                    595.276f to 841.890f // Portrait
                }
                val scale = minOf(paperW / displayW, paperH / displayH)
                val drawW = displayW * scale
                val drawH = displayH * scale
                val drawX = (paperW - drawW) / 2f
                val drawY = (paperH - drawH) / 2f
                PageLayout(
                    pageWidth = paperW,
                    pageHeight = paperH,
                    drawW = drawW,
                    drawH = drawH,
                    drawX = drawX,
                    drawY = drawY
                )
            }
            ImageToPdfPageSize.US_LETTER -> {
                // US Letter dimensions in points: 612.0f x 792.0f
                val (paperW, paperH) = if (displayW > displayH) {
                    792.0f to 612.0f // Landscape
                } else {
                    612.0f to 792.0f // Portrait
                }
                val scale = minOf(paperW / displayW, paperH / displayH)
                val drawW = displayW * scale
                val drawH = displayH * scale
                val drawX = (paperW - drawW) / 2f
                val drawY = (paperH - drawH) / 2f
                PageLayout(
                    pageWidth = paperW,
                    pageHeight = paperH,
                    drawW = drawW,
                    drawH = drawH,
                    drawX = drawX,
                    drawY = drawY
                )
            }
        }
    }

    private fun streamFlatePixelsDirectly(
        bitmap: Bitmap,
        cos: CountingOutputStream
    ) {
        val width = bitmap.width
        val height = bitmap.height
        val deflater = Deflater(Deflater.BEST_SPEED)
        val deflaterOut = DeflaterOutputStream(cos, deflater, 65536)
        val rowPixels = IntArray(width)
        val rgbRow = ByteArray(width * 3)

        for (y in 0 until height) {
            bitmap.getPixels(rowPixels, 0, width, 0, y, width, 1)
            var p = 0
            for (x in 0 until width) {
                val pixel = rowPixels[x]
                val alpha = (pixel shr 24) and 0xFF
                if (alpha < 255) {
                    // Composite over clean white background for transparent pixels
                    val r = (pixel shr 16) and 0xFF
                    val g = (pixel shr 8) and 0xFF
                    val b = pixel and 0xFF
                    val invA = 255 - alpha
                    rgbRow[p++] = ((r * alpha + 255 * invA) / 255).toByte()
                    rgbRow[p++] = ((g * alpha + 255 * invA) / 255).toByte()
                    rgbRow[p++] = ((b * alpha + 255 * invA) / 255).toByte()
                } else {
                    rgbRow[p++] = ((pixel shr 16) and 0xFF).toByte() // Red
                    rgbRow[p++] = ((pixel shr 8) and 0xFF).toByte()  // Green
                    rgbRow[p++] = (pixel and 0xFF).toByte()         // Blue
                }
            }
            deflaterOut.write(rgbRow, 0, width * 3)
        }
        deflaterOut.finish()
        deflaterOut.flush()
        deflater.end()
    }

    data class RawImageDimensionsAndRotation(
        val rawWidth: Int,
        val rawHeight: Int,
        val rotation: Int
    )

    private fun getImageDimensionsAndRotation(
        context: Context,
        uri: Uri,
        name: String,
        mimeType: String
    ): RawImageDimensionsAndRotation {
        var rawW = 0
        var rawH = 0

        // InJustDecodeBounds always returns the raw un-swapped dimensions from JPEG header
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
                rawW = bounds.outWidth
                rawH = bounds.outHeight
            }
        } catch (ignored: Exception) {
        }

        if (rawW <= 0 || rawH <= 0) {
            val fallback = ImageDecoderUtils.getImageDimensions(context, uri, name, mimeType)
            rawW = if (fallback.width > 0) fallback.width else 1000
            rawH = if (fallback.height > 0) fallback.height else 1000
        }

        var rot = 0
        try {
            rot = ImageDecoderUtils.getExifOrientation(context, uri)
        } catch (ignored: Exception) {
        }

        return RawImageDimensionsAndRotation(rawWidth = rawW, rawHeight = rawH, rotation = rot)
    }
}
