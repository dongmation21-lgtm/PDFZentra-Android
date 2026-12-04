package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.media.MediaMetadataRetriever
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import kotlin.math.max
import kotlin.math.min

object ImageDecoderUtils {

    data class ImageDimensions(
        val width: Int,
        val height: Int,
        val mimeType: String
    )

    data class AnimationMetadata(
        val isAnimated: Boolean = false,
        val frameCount: Int = 1,
        val durationMs: Long = 0L,
        val frameDurationsMs: List<Int> = emptyList(),
        val width: Int = 0,
        val height: Int = 0,
        val formatName: String = ""
    )

    fun isAvifFormat(context: Context, uri: Uri, name: String = "", mimeType: String = ""): Boolean {
        if (mimeType.contains("avif", ignoreCase = true) || name.endsWith(".avif", ignoreCase = true)) {
            return true
        }
        return try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val buf = ByteArray(64)
                val read = stream.read(buf)
                if (read >= 12) {
                    val boxType = String(buf, 4, 4, Charsets.US_ASCII)
                    if (boxType == "ftyp") {
                        val major = String(buf, 8, 4, Charsets.US_ASCII)
                        if (major.equals("avif", ignoreCase = true) || major.equals("avis", ignoreCase = true)) return true
                        var p = 16
                        while (p + 4 <= read) {
                            val comp = String(buf, p, 4, Charsets.US_ASCII)
                            if (comp.equals("avif", ignoreCase = true) || comp.equals("avis", ignoreCase = true)) return true
                            p += 4
                        }
                    }
                }
                false
            } ?: false
        } catch (e: Exception) {
            false
        }
    }

    fun isJpegFormat(context: Context, uri: Uri, name: String = "", mimeType: String = ""): Boolean {
        if (mimeType.contains("jpeg", ignoreCase = true) ||
            mimeType.contains("jpg", ignoreCase = true) ||
            name.endsWith(".jpg", ignoreCase = true) ||
            name.endsWith(".jpeg", ignoreCase = true)
        ) {
            return true
        }
        return try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val b = ByteArray(2)
                if (stream.read(b) == 2) {
                    (b[0] == 0xFF.toByte()) && (b[1] == 0xD8.toByte())
                } else false
            } ?: false
        } catch (e: Exception) {
            false
        }
    }

    fun getImageDimensions(context: Context, uri: Uri, name: String = "", mimeType: String = ""): ImageDimensions {
        var w = 0
        var h = 0
        var detectedMime = mimeType

        try {
            val options = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            context.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input, null, options)
                w = options.outWidth
                h = options.outHeight
                if (!options.outMimeType.isNullOrBlank()) {
                    detectedMime = options.outMimeType
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }

        if (w <= 0 || h <= 0) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                try {
                    val source = ImageDecoder.createSource(context.contentResolver, uri)
                    ImageDecoder.decodeBitmap(source) { _, info, _ ->
                        w = info.size.width
                        h = info.size.height
                    }
                } catch (e: Throwable) {
                    // ignore
                }
            }
        }

        // Adjust for exif rotation
        if (w > 0 && h > 0) {
            try {
                val orientation = getExifOrientation(context, uri)
                if (orientation == 90 || orientation == 270) {
                    val tmp = w
                    w = h
                    h = tmp
                }
            } catch (e: Exception) {
                // ignore
            }
        }

        return ImageDimensions(max(0, w), max(0, h), detectedMime)
    }

    fun getExifOrientation(context: Context, uri: Uri): Int {
        return try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90,
                    ExifInterface.ORIENTATION_TRANSPOSE -> 90
                    ExifInterface.ORIENTATION_ROTATE_180,
                    ExifInterface.ORIENTATION_FLIP_VERTICAL -> 180
                    ExifInterface.ORIENTATION_ROTATE_270,
                    ExifInterface.ORIENTATION_TRANSVERSE -> 270
                    else -> 0
                }
            } ?: 0
        } catch (e: Exception) {
            0
        }
    }

    fun decodeThumbnail(context: Context, uri: Uri, targetWidth: Int = 200, targetHeight: Int = 200): Bitmap? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                try {
                    val source = ImageDecoder.createSource(context.contentResolver, uri)
                    return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                        val srcW = info.size.width
                        val srcH = info.size.height
                        val sample = max(1, min(srcW / targetWidth, srcH / targetHeight))
                        decoder.setTargetSampleSize(sample)
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    }
                } catch (e: Throwable) {
                    // Fallback to BitmapFactory below
                }
            }

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }

            var sample = 1
            while (bounds.outWidth / (sample * 2) >= targetWidth && bounds.outHeight / (sample * 2) >= targetHeight) {
                sample *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            val raw = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return null

            correctExifOrientation(context, uri, raw)
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun decodeFullBitmap(context: Context, uri: Uri, maxDimension: Int? = null): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    if (maxDimension != null && maxDimension > 0) {
                        val srcW = info.size.width
                        val srcH = info.size.height
                        // For extreme manga/manhwa vertical strips (aspect ratio > 2.5), do not crush the width!
                        // Scale proportionally by width if width exceeds maxDimension
                        val aspectRatio = srcH.toFloat() / max(1, srcW).toFloat()
                        if (aspectRatio > 2.5f) {
                            if (srcW > maxDimension) {
                                val ratio = maxDimension.toFloat() / srcW.toFloat()
                                val targetW = maxDimension
                                val targetH = max(1, (srcH * ratio).toInt())
                                decoder.setTargetSize(targetW, targetH)
                            }
                        } else {
                            val maxSide = max(srcW, srcH)
                            if (maxSide > maxDimension) {
                                val ratio = maxDimension.toFloat() / maxSide.toFloat()
                                val targetW = max(1, (srcW * ratio).toInt())
                                val targetH = max(1, (srcH * ratio).toInt())
                                decoder.setTargetSize(targetW, targetH)
                            }
                        }
                    }
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
            } catch (e: Throwable) {
                // Fallback to BitmapFactory below (e.g. on Robolectric, file URIs, or decoder failures)
            }
        }

        return decodeWithBitmapFactory(context, uri, maxDimension)
    }

    private fun decodeWithBitmapFactory(context: Context, uri: Uri, maxDimension: Int? = null): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            } ?: return null

            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sample = 1
            if (maxDimension != null && maxDimension > 0) {
                val srcW = bounds.outWidth
                val srcH = bounds.outHeight
                val aspectRatio = srcH.toFloat() / max(1, srcW).toFloat()
                val limitingSide = if (aspectRatio > 2.5f) srcW else max(srcW, srcH)
                while (limitingSide / (sample * 2) >= maxDimension) {
                    sample *= 2
                }
            }

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val raw = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return null

            correctExifOrientation(context, uri, raw)
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private fun correctExifOrientation(context: Context, uri: Uri, bitmap: Bitmap): Bitmap {
        val rotation = getExifOrientation(context, uri)
        if (rotation == 0) return bitmap
        val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated != bitmap) {
            bitmap.recycle()
        }
        return rotated
    }

    fun compressImage(
        context: Context,
        sourceUri: Uri,
        destFile: File,
        quality: Int,
        format: Bitmap.CompressFormat = Bitmap.CompressFormat.JPEG
    ): Boolean {
        return try {
            val bitmap = decodeFullBitmap(context, sourceUri) ?: return false
            FileOutputStream(destFile).use { out ->
                bitmap.compress(format, quality.coerceIn(1, 100), out)
            }
            bitmap.recycle()
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    fun parseAvifMetadata(stream: InputStream): AnimationMetadata {
        val data = try {
            val buf = ByteArray(262144)
            var total = 0
            while (total < buf.size) {
                val r = stream.read(buf, total, buf.size - total)
                if (r <= 0) break
                total += r
            }
            buf.copyOf(total)
        } catch (e: Exception) {
            return AnimationMetadata()
        }

        if (data.size < 12) return AnimationMetadata()

        var isAvif = false
        var isAvis = false
        var frameCount = 1
        var durationMs = 0L
        var timescale = 1000
        var width = 0
        var height = 0
        val frameDurations = mutableListOf<Int>()
        var hasMoov = false

        var pos = 0
        while (pos + 8 <= data.size) {
            val size32 = ((data[pos].toLong() and 0xFF) shl 24) or
                    ((data[pos + 1].toLong() and 0xFF) shl 16) or
                    ((data[pos + 2].toLong() and 0xFF) shl 8) or
                    (data[pos + 3].toLong() and 0xFF)
            val boxType = String(data, pos + 4, 4, Charsets.US_ASCII)

            var boxSize = size32
            var headerSize = 8
            if (size32 == 1L && pos + 16 <= data.size) {
                headerSize = 16
                boxSize = 0L
                for (k in 8..15) {
                    boxSize = (boxSize shl 8) or (data[pos + k].toLong() and 0xFF)
                }
            } else if (size32 == 0L) {
                boxSize = (data.size - pos).toLong()
            }

            if (boxSize < headerSize) break
            val endPos = minOf(data.size.toLong(), pos + boxSize).toInt()

            if (boxType == "ftyp") {
                if (pos + headerSize + 4 <= endPos) {
                    val majorBrand = String(data, pos + headerSize, 4, Charsets.US_ASCII)
                    if (majorBrand.equals("avis", ignoreCase = true)) {
                        isAvis = true
                        isAvif = true
                    } else if (majorBrand.equals("avif", ignoreCase = true)) {
                        isAvif = true
                    }
                    var cPos = pos + headerSize + 8
                    while (cPos + 4 <= endPos) {
                        val compBrand = String(data, cPos, 4, Charsets.US_ASCII)
                        if (compBrand.equals("avis", ignoreCase = true)) {
                            isAvis = true
                            isAvif = true
                        } else if (compBrand.equals("avif", ignoreCase = true)) {
                            isAvif = true
                        }
                        cPos += 4
                    }
                }
                pos = endPos
            } else if (boxType == "moov" || boxType == "trak" || boxType == "mdia" || boxType == "minf" || boxType == "stbl") {
                if (boxType == "moov") {
                    hasMoov = true
                }
                pos += headerSize
            } else if (boxType == "mvhd") {
                val payload = pos + headerSize
                if (payload < endPos) {
                    val version = data[payload].toInt()
                    if (version == 0 && payload + 20 <= endPos) {
                        val ts = ((data[payload + 12].toInt() and 0xFF) shl 24) or
                                ((data[payload + 13].toInt() and 0xFF) shl 16) or
                                ((data[payload + 14].toInt() and 0xFF) shl 8) or
                                (data[payload + 15].toInt() and 0xFF)
                        val dur = ((data[payload + 16].toLong() and 0xFF) shl 24) or
                                ((data[payload + 17].toLong() and 0xFF) shl 16) or
                                ((data[payload + 18].toLong() and 0xFF) shl 8) or
                                (data[payload + 19].toLong() and 0xFF)
                        if (ts > 0) {
                            timescale = ts
                            durationMs = (dur * 1000) / ts
                        }
                    } else if (version == 1 && payload + 32 <= endPos) {
                        val ts = ((data[payload + 20].toInt() and 0xFF) shl 24) or
                                ((data[payload + 21].toInt() and 0xFF) shl 16) or
                                ((data[payload + 22].toInt() and 0xFF) shl 8) or
                                (data[payload + 23].toInt() and 0xFF)
                        var dur = 0L
                        for (k in 24..31) {
                            dur = (dur shl 8) or (data[payload + k].toLong() and 0xFF)
                        }
                        if (ts > 0) {
                            timescale = ts
                            durationMs = (dur * 1000) / ts
                        }
                    }
                }
                pos = endPos
            } else if (boxType == "tkhd") {
                if (endPos >= 8) {
                    val w = ((data[endPos - 8].toInt() and 0xFF) shl 8) or (data[endPos - 7].toInt() and 0xFF)
                    val h = ((data[endPos - 4].toInt() and 0xFF) shl 8) or (data[endPos - 3].toInt() and 0xFF)
                    if (w > 0 && h > 0) {
                        width = w
                        height = h
                    }
                }
                pos = endPos
            } else if (boxType == "stts") {
                val payload = pos + headerSize
                if (payload + 8 <= endPos) {
                    val entryCount = ((data[payload + 4].toInt() and 0xFF) shl 24) or
                            ((data[payload + 5].toInt() and 0xFF) shl 16) or
                            ((data[payload + 6].toInt() and 0xFF) shl 8) or
                            (data[payload + 7].toInt() and 0xFF)
                    var count = 0
                    var ePos = payload + 8
                    for (e in 0 until minOf(entryCount, 500)) {
                        if (ePos + 8 > endPos) break
                        val sCount = ((data[ePos].toInt() and 0xFF) shl 24) or
                                ((data[ePos + 1].toInt() and 0xFF) shl 16) or
                                ((data[ePos + 2].toInt() and 0xFF) shl 8) or
                                (data[ePos + 3].toInt() and 0xFF)
                        val sDelta = ((data[ePos + 4].toInt() and 0xFF) shl 24) or
                                ((data[ePos + 5].toInt() and 0xFF) shl 16) or
                                ((data[ePos + 6].toInt() and 0xFF) shl 8) or
                                (data[ePos + 7].toInt() and 0xFF)
                        count += sCount
                        val dMs = if (timescale > 0) ((sDelta.toLong() * 1000L) / timescale).toInt() else 40
                        for (k in 0 until minOf(sCount, 100)) {
                            frameDurations.add(dMs)
                        }
                        ePos += 8
                    }
                    if (count > 0) frameCount = count
                }
                pos = endPos
            } else if (boxType == "stsz") {
                val payload = pos + headerSize
                if (payload + 12 <= endPos) {
                    val sCount = ((data[payload + 8].toInt() and 0xFF) shl 24) or
                            ((data[payload + 9].toInt() and 0xFF) shl 16) or
                            ((data[payload + 10].toInt() and 0xFF) shl 8) or
                            (data[payload + 11].toInt() and 0xFF)
                    if (sCount > 1) {
                        frameCount = sCount
                    }
                }
                pos = endPos
            } else {
                pos = endPos
            }
        }

        val animated = isAvis || (hasMoov && frameCount > 1)
        if (animated && durationMs <= 0L && frameDurations.isNotEmpty()) {
            durationMs = frameDurations.sum().toLong()
        }

        return AnimationMetadata(
            isAnimated = animated,
            frameCount = if (animated) maxOf(1, frameCount) else 1,
            durationMs = durationMs,
            frameDurationsMs = frameDurations,
            width = width,
            height = height,
            formatName = if (animated) "Animated AVIF" else "AVIF"
        )
    }

    fun parseWebpMetadata(stream: InputStream): AnimationMetadata {
        val data = try {
            val buf = ByteArray(65536)
            var total = 0
            while (total < buf.size) {
                val r = stream.read(buf, total, buf.size - total)
                if (r <= 0) break
                total += r
            }
            buf.copyOf(total)
        } catch (e: Exception) {
            return AnimationMetadata()
        }

        if (data.size < 30) return AnimationMetadata()
        val riff = String(data, 0, 4, Charsets.US_ASCII)
        val webp = String(data, 8, 4, Charsets.US_ASCII)
        if (riff != "RIFF" || webp != "WEBP") return AnimationMetadata()

        val chunkType = String(data, 12, 4, Charsets.US_ASCII)
        if (chunkType == "VP8X") {
            val flags = data[20].toInt() and 0xFF
            val isAnimated = (flags and 0x02) != 0
            val w = 1 + (data[24].toInt() and 0xFF) or ((data[25].toInt() and 0xFF) shl 8) or ((data[26].toInt() and 0xFF) shl 16)
            val h = 1 + (data[27].toInt() and 0xFF) or ((data[28].toInt() and 0xFF) shl 8) or ((data[29].toInt() and 0xFF) shl 16)

            if (isAnimated) {
                var frameCount = 0
                var totalDuration = 0L
                val durations = mutableListOf<Int>()
                var pos = 30
                while (pos + 8 <= data.size) {
                    val type = String(data, pos, 4, Charsets.US_ASCII)
                    val size = (data[pos + 4].toInt() and 0xFF) or
                            ((data[pos + 5].toInt() and 0xFF) shl 8) or
                            ((data[pos + 6].toInt() and 0xFF) shl 16) or
                            ((data[pos + 7].toInt() and 0xFF) shl 24)
                    if (type == "ANMF") {
                        frameCount++
                        if (pos + 8 + 16 <= data.size) {
                            val d = (data[pos + 8 + 12].toInt() and 0xFF) or
                                    ((data[pos + 8 + 13].toInt() and 0xFF) shl 8) or
                                    ((data[pos + 8 + 14].toInt() and 0xFF) shl 16)
                            durations.add(d)
                            totalDuration += d
                        }
                    }
                    val pad = if (size % 2 == 1) 1 else 0
                    pos += 8 + size + pad
                }
                return AnimationMetadata(
                    isAnimated = true,
                    frameCount = maxOf(1, frameCount),
                    durationMs = totalDuration,
                    frameDurationsMs = durations,
                    width = w,
                    height = h,
                    formatName = "Animated WebP"
                )
            }
        }
        return AnimationMetadata()
    }

    fun getAnimationMetadata(context: Context, uri: Uri, name: String = "", mimeType: String = ""): AnimationMetadata {
        if (isAvifFormat(context, uri, name, mimeType)) {
            val meta = try {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    parseAvifMetadata(stream)
                } ?: AnimationMetadata()
            } catch (e: Exception) {
                AnimationMetadata()
            }
            if (meta.isAnimated) return meta
        }

        if (name.endsWith(".webp", ignoreCase = true) || mimeType.contains("webp", ignoreCase = true)) {
            val meta = try {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    parseWebpMetadata(stream)
                } ?: AnimationMetadata()
            } catch (e: Exception) {
                AnimationMetadata()
            }
            if (meta.isAnimated) return meta
        }

        val dims = getImageDimensions(context, uri, name, mimeType)
        return AnimationMetadata(
            isAnimated = false,
            frameCount = 1,
            durationMs = 0L,
            width = dims.width,
            height = dims.height,
            formatName = if (isAvifFormat(context, uri, name, mimeType)) "AVIF" else if (isJpegFormat(context, uri, name, mimeType)) "JPEG" else "Image"
        )
    }

    fun forEachAnimationFrame(
        context: Context,
        uri: Uri,
        mode: com.example.model.AnimatedContentMode,
        maxDimension: Int? = null,
        onFrame: (frameIndex: Int, totalFrames: Int, bitmap: Bitmap) -> Unit
    ) {
        val meta = getAnimationMetadata(context, uri)
        if (!meta.isAnimated || mode == com.example.model.AnimatedContentMode.POSTER_FRAME) {
            val bitmap = decodeFullBitmap(context, uri, maxDimension)
                ?: throw IllegalStateException("Unable to decode primary image frame")
            try {
                onFrame(0, 1, bitmap)
            } finally {
                bitmap.recycle()
            }
            return
        }

        val totalAvailable = maxOf(1, meta.frameCount)
        val targetIndices: List<Int> = when (mode) {
            com.example.model.AnimatedContentMode.FLIPBOOK_ALL_FRAMES -> {
                (0 until totalAvailable).toList()
            }
            com.example.model.AnimatedContentMode.FLIPBOOK_SMOOTH -> {
                if (totalAvailable <= 12) {
                    (0 until totalAvailable).toList()
                } else {
                    val step = (totalAvailable - 1).toFloat() / 11f
                    (0..11).map { (it * step).toInt().coerceIn(0, totalAvailable - 1) }.distinct()
                }
            }
            com.example.model.AnimatedContentMode.POSTER_FRAME -> {
                listOf(0)
            }
        }

        val retriever = MediaMetadataRetriever()
        var retrieverLoaded = false
        try {
            try {
                retriever.setDataSource(context, uri)
                retrieverLoaded = true
            } catch (ignored: Exception) {
            }

            val durationUs = (meta.durationMs * 1000).coerceAtLeast(1000L)
            var framesProcessed = 0

            for ((outIdx, frameIdx) in targetIndices.withIndex()) {
                var bm: Bitmap? = null

                if (retrieverLoaded) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        try {
                            bm = retriever.getFrameAtIndex(frameIdx)
                        } catch (ignored: Throwable) {
                        }
                    }
                    if (bm == null) {
                        val timeUs = if (totalAvailable > 1) {
                            (frameIdx.toLong() * durationUs) / (totalAvailable - 1)
                        } else 0L
                        try {
                            bm = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
                        } catch (ignored: Throwable) {
                        }
                    }
                }

                if (bm == null) {
                    bm = decodeFullBitmap(context, uri, maxDimension)
                }

                if (bm != null) {
                    try {
                        onFrame(outIdx, targetIndices.size, bm)
                        framesProcessed++
                    } finally {
                        bm.recycle()
                    }
                }
            }

            if (framesProcessed == 0) {
                val fallback = decodeFullBitmap(context, uri, maxDimension)
                    ?: throw IllegalStateException("Failed to extract any animation frames.")
                try {
                    onFrame(0, 1, fallback)
                } finally {
                    fallback.recycle()
                }
            }
        } finally {
            try {
                retriever.release()
            } catch (ignored: Exception) {
            }
        }
    }
}
