package com.example.util

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import com.example.model.ImageSourceFormat
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import kotlin.math.max

/**
 * Inspects actual image file signatures (magic bytes) and dimensions without loading full
 * bitmaps into RAM, avoiding reliance on filename extensions alone.
 */
object ImageFormatDetector {

    data class ProbedImageInfo(
        val format: ImageSourceFormat,
        val width: Int,
        val height: Int,
        val exifOrientationRaw: Int = ExifInterface.ORIENTATION_NORMAL
    )

    fun detectFormatFromHeader(header: ByteArray, length: Int = header.size, fallbackName: String = "", fallbackMime: String = ""): ImageSourceFormat {
        if (length >= 3 &&
            (header[0].toInt() and 0xFF) == 0xFF &&
            (header[1].toInt() and 0xFF) == 0xD8 &&
            (header[2].toInt() and 0xFF) == 0xFF
        ) {
            return ImageSourceFormat.JPG
        }

        if (length >= 8 &&
            (header[0].toInt() and 0xFF) == 0x89 &&
            header[1] == 0x50.toByte() &&
            header[2] == 0x4E.toByte() &&
            header[3] == 0x47.toByte() &&
            header[4] == 0x0D.toByte() &&
            header[5] == 0x0A.toByte() &&
            header[6] == 0x1A.toByte() &&
            header[7] == 0x0A.toByte()
        ) {
            return ImageSourceFormat.PNG
        }

        if (length >= 12 &&
            header[0] == 'R'.code.toByte() &&
            header[1] == 'I'.code.toByte() &&
            header[2] == 'F'.code.toByte() &&
            header[3] == 'F'.code.toByte() &&
            header[8] == 'W'.code.toByte() &&
            header[9] == 'E'.code.toByte() &&
            header[10] == 'B'.code.toByte() &&
            header[11] == 'P'.code.toByte()
        ) {
            return ImageSourceFormat.WEBP
        }

        if (length >= 12 &&
            header[4] == 'f'.code.toByte() &&
            header[5] == 't'.code.toByte() &&
            header[6] == 'y'.code.toByte() &&
            header[7] == 'p'.code.toByte()
        ) {
            val major = String(header, 8, 4, Charsets.US_ASCII).lowercase()
            if (major == "avif" || major == "avis") {
                return ImageSourceFormat.AVIF
            }
            var pos = 16
            while (pos + 4 <= length) {
                val brand = String(header, pos, 4, Charsets.US_ASCII).lowercase()
                if (brand == "avif" || brand == "avis") {
                    return ImageSourceFormat.AVIF
                }
                pos += 4
            }
            if (major == "mif1" || major == "msf1") {
                // Ambiguous MIAF container without explicit avif brand in first 64 bytes; inspect name/mime hint
                if (fallbackMime.contains("avif", ignoreCase = true) || fallbackName.endsWith(".avif", ignoreCase = true)) {
                    return ImageSourceFormat.AVIF
                }
            }
        }

        return when {
            fallbackMime.contains("avif", ignoreCase = true) || fallbackName.endsWith(".avif", ignoreCase = true) || fallbackName.endsWith(".avifs", ignoreCase = true) -> ImageSourceFormat.AVIF
            fallbackMime.contains("webp", ignoreCase = true) || fallbackName.endsWith(".webp", ignoreCase = true) -> ImageSourceFormat.WEBP
            fallbackMime.contains("png", ignoreCase = true) || fallbackName.endsWith(".png", ignoreCase = true) -> ImageSourceFormat.PNG
            fallbackMime.contains("jpeg", ignoreCase = true) || fallbackMime.contains("jpg", ignoreCase = true) ||
                fallbackName.endsWith(".jpg", ignoreCase = true) || fallbackName.endsWith(".jpeg", ignoreCase = true) -> ImageSourceFormat.JPG
            else -> ImageSourceFormat.UNKNOWN
        }
    }

    fun detectFormat(context: Context, uri: Uri, fallbackName: String = "", fallbackMime: String = ""): ImageSourceFormat {
        val header = ByteArray(128)
        var read = 0
        try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                read = readUpTo(stream, header)
            }
        } catch (_: Throwable) {
        }
        val detected = detectFormatFromHeader(header, read, fallbackName, fallbackMime)
        if (detected != ImageSourceFormat.UNKNOWN) return detected

        // Fallback to AvifIsobmffParser header check for large ftyp boxes (>128 bytes)
        try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                if (AvifIsobmffParser.inspectContainerHeader(stream).first) {
                    return ImageSourceFormat.AVIF
                }
            }
        } catch (_: Throwable) {
        }
        return ImageSourceFormat.UNKNOWN
    }

    fun detectFormat(file: File): ImageSourceFormat {
        if (!file.exists() || !file.isFile) return ImageSourceFormat.UNKNOWN
        val header = ByteArray(128)
        var read = 0
        try {
            FileInputStream(file).use { stream ->
                read = readUpTo(stream, header)
            }
        } catch (_: Throwable) {
        }
        val detected = detectFormatFromHeader(header, read, file.name, "")
        if (detected != ImageSourceFormat.UNKNOWN) return detected
        return try {
            FileInputStream(file).use { stream ->
                if (AvifIsobmffParser.inspectContainerHeader(stream).first) ImageSourceFormat.AVIF else ImageSourceFormat.UNKNOWN
            }
        } catch (_: Throwable) {
            ImageSourceFormat.UNKNOWN
        }
    }

    fun probeImage(context: Context, uri: Uri, name: String = "", mimeType: String = ""): ProbedImageInfo {
        val format = detectFormat(context, uri, name, mimeType)

        if (format == ImageSourceFormat.AVIF) {
            val avifInfo = probeAvifBounds(context, uri)
            if (avifInfo != null && avifInfo.width > 0 && avifInfo.height > 0) {
                return avifInfo
            }
        }

        var w = 0
        var h = 0
        var resolvedMime = ""
        try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)
                w = opts.outWidth
                h = opts.outHeight
                resolvedMime = opts.outMimeType ?: ""
            }
        } catch (_: Throwable) {
        }

        if ((w <= 0 || h <= 0) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { _, info, _ ->
                    w = info.size.width
                    h = info.size.height
                    // Abort full pixel decode cleanly after reading bounds
                    throw HeaderProbeDone()
                }
            } catch (_: HeaderProbeDone) {
            } catch (_: Throwable) {
            }
        }

        val exifOri = readExifOrientation(context, uri)
        if (w > 0 && h > 0 && needsDimensionSwap(exifOri)) {
            val tmp = w
            w = h
            h = tmp
        }

        val finalFmt = if (format != ImageSourceFormat.UNKNOWN) {
            format
        } else {
            when {
                resolvedMime.contains("jpeg", ignoreCase = true) || resolvedMime.contains("jpg", ignoreCase = true) -> ImageSourceFormat.JPG
                resolvedMime.contains("png", ignoreCase = true) -> ImageSourceFormat.PNG
                resolvedMime.contains("webp", ignoreCase = true) -> ImageSourceFormat.WEBP
                resolvedMime.contains("avif", ignoreCase = true) -> ImageSourceFormat.AVIF
                else -> ImageSourceFormat.UNKNOWN
            }
        }

        return ProbedImageInfo(
            format = finalFmt,
            width = max(0, w),
            height = max(0, h),
            exifOrientationRaw = exifOri
        )
    }

    private fun probeAvifBounds(context: Context, uri: Uri): ProbedImageInfo? {
        var tempFile: File? = null
        return try {
            tempFile = File.createTempFile("avif_probe_", ".avif", context.cacheDir)
            context.contentResolver.openInputStream(uri)?.use { input ->
                tempFile.outputStream().use { output -> input.copyTo(output, 32 * 1024) }
            } ?: return null

            val container = AvifIsobmffParser.parseIsobmffMeta(tempFile)
            var w = container.gridInfo?.outputWidth?.takeIf { it > 0 } ?: container.width
            var h = container.gridInfo?.outputHeight?.takeIf { it > 0 } ?: container.height
            val clapRect = if (w > 0 && h > 0) container.clapInfo?.computeCropRect(w, h) else null
            if (clapRect != null) {
                w = clapRect.width()
                h = clapRect.height()
            }
            if (container.rotationDegrees == 90 || container.rotationDegrees == 270) {
                val tmp = w
                w = h
                h = tmp
            }
            if (w > 0 && h > 0) {
                ProbedImageInfo(format = ImageSourceFormat.AVIF, width = w, height = h)
            } else {
                null
            }
        } catch (_: Throwable) {
            null
        } finally {
            tempFile?.delete()
        }
    }

    fun readExifOrientation(context: Context, uri: Uri): Int {
        return try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (_: Throwable) {
            ExifInterface.ORIENTATION_NORMAL
        }
    }

    fun needsDimensionSwap(exifOrientation: Int): Boolean = when (exifOrientation) {
        ExifInterface.ORIENTATION_ROTATE_90,
        ExifInterface.ORIENTATION_ROTATE_270,
        ExifInterface.ORIENTATION_TRANSPOSE,
        ExifInterface.ORIENTATION_TRANSVERSE -> true
        else -> false
    }

    private fun readUpTo(stream: InputStream, dest: ByteArray): Int {
        var total = 0
        while (total < dest.size) {
            val r = stream.read(dest, total, dest.size - total)
            if (r <= 0) break
            total += r
        }
        return total
    }

    private class HeaderProbeDone : RuntimeException()
}
