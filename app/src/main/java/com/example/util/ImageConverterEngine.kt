package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import com.example.model.ImageConversionMode
import com.example.model.ImageConverterFallbackNote
import com.example.model.ImageConverterFileFailure
import com.example.model.ImageConverterItem
import com.example.model.ImageConverterItemSuccess
import com.example.model.ImageConverterProgress
import com.example.model.ImageConverterSettings
import com.example.model.ImageConverterSummary
import com.example.model.ImageNamingMode
import com.example.model.ImageSourceFormat
import com.example.model.ImageTargetFormat
import com.example.model.OversizedWebpPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.math.max

/**
 * Streaming, high-capacity image conversion engine supporting up to [MAX_BATCH_IMAGES] (1,000)
 * images per job across JPG, PNG, WebP, and AVIF with verified non-recompressing ZIP archiving.
 */
object ImageConverterEngine {

    const val MAX_BATCH_IMAGES = 1000
    private const val STREAM_BUFFER_SIZE = 64 * 1024
    private const val MIN_REQUIRED_FREE_SPACE_BYTES = 32L * 1024L * 1024L

    suspend fun convertBatch(
        context: Context,
        items: List<ImageConverterItem>,
        settings: ImageConverterSettings,
        outputDir: File = FileUtils.createOutputDir(context),
        av1EncoderOverride: AvifIsobmffMuxer.Av1FrameEncoder? = null,
        avifDecoderOverride: ((Context, ImageConverterItem) -> Bitmap)? = null,
        onProgress: (ImageConverterProgress) -> Unit = {},
        isCancelled: () -> Boolean = { false }
    ): ImageConverterSummary {
        if (items.isEmpty()) {
            throw IllegalArgumentException("Please select at least one image to convert.")
        }
        if (items.size > MAX_BATCH_IMAGES) {
            throw IllegalArgumentException("Maximum batch size is $MAX_BATCH_IMAGES images.")
        }

        val startMs = System.currentTimeMillis()
        outputDir.mkdirs()

        val estimatedSpace = max(MIN_REQUIRED_FREE_SPACE_BYTES, items.sumOf { max(0L, it.sizeBytes) } / 2L)
        LargeFileMemoryManager.checkStorageAvailable(context, outputDir, estimatedSpace)

        val sessionTempDir = File(context.cacheDir, "img_conv_session_${UUID.randomUUID()}")
        sessionTempDir.mkdirs()

        val sanitizedZipName = FileUtils.sanitizeFileName(
            rawName = settings.zipFileName,
            defaultName = "My_Converted_Images.zip",
            expectedExtension = "zip"
        )
        val finalZipFile = uniqueZipDestination(outputDir, sanitizedZipName)
        val partZipFile = File(outputDir, "${finalZipFile.name}.part_${System.currentTimeMillis()}")

        val succeededItems = ArrayList<ImageConverterItemSuccess>(items.size)
        val failedItems = mutableListOf<ImageConverterFileFailure>()
        val fallbackNotes = mutableListOf<ImageConverterFallbackNote>()
        val usedEntryNamesLower = HashSet<String>(items.size * 2)
        val ioBuffer = ByteArray(STREAM_BUFFER_SIZE)

        var zos: ZipOutputStream? = null
        try {
            zos = ZipOutputStream(BufferedOutputStream(FileOutputStream(partZipFile), STREAM_BUFFER_SIZE))

            for (index in items.indices) {
                currentCoroutineContext().ensureActive()
                if (isCancelled()) {
                    throw CancellationException("Image conversion cancelled by user.")
                }

                val item = items[index]
                onProgress(
                    ImageConverterProgress(
                        isRunning = true,
                        totalCount = items.size,
                        completedCount = index,
                        succeededCount = succeededItems.size,
                        failedCount = failedItems.size,
                        fallbackCount = fallbackNotes.size,
                        currentFileName = item.name,
                        currentStage = "Decoding",
                        isPackagingZip = false
                    )
                )

                var singleTempOut: File? = null
                var decodedBitmap: Bitmap? = null
                try {
                    // Check low storage periodically during huge batches
                    if (index % 15 == 0) {
                        val freeBytes = outputDir.usableSpace
                        if (freeBytes in 1L until (16L * 1024L * 1024L)) {
                            throw IOException(
                                "Low storage space remaining (${FileUtils.formatFileSize(freeBytes)}). " +
                                    "Aborting cleanly to avoid corrupting the ZIP archive."
                            )
                        }
                    }

                    val sourceFormat = if (item.detectedFormat != ImageSourceFormat.UNKNOWN) {
                        item.detectedFormat
                    } else {
                        ImageFormatDetector.detectFormat(context, item.uri, item.name)
                    }

                    val requestedTarget = when (settings.mode) {
                        ImageConversionMode.BULK -> settings.bulkTargetFormat
                        ImageConversionMode.INDIVIDUAL -> item.targetFormat
                    }

                    // Fail fast before heavy decode if targeting AVIF without an on-device AV1 encoder
                    if (requestedTarget == ImageTargetFormat.AVIF && av1EncoderOverride == null && !AvifIsobmffMuxer.hasAv1Encoder()) {
                        throw IOException(
                            "No on-device AV1 encoder (video/av01) available on this device (API ${Build.VERSION.SDK_INT})."
                        )
                    }

                    decodedBitmap = decodeForConversion(context, item, sourceFormat, avifDecoderOverride)
                    if (isCancelled()) {
                        throw CancellationException("Image conversion cancelled by user.")
                    }

                    val srcW = decodedBitmap.width
                    val srcH = decodedBitmap.height
                    if (srcW <= 0 || srcH <= 0) {
                        throw IOException("Decoded image has invalid dimensions (${srcW}x${srcH}).")
                    }

                    var actualTarget = requestedTarget
                    var qualityToUse = settings.qualityPercent.coerceIn(1, 100)
                    var losslessToUse = settings.losslessPreferred
                    var usedFallback = false

                    if (requestedTarget == ImageTargetFormat.WEBP &&
                        (srcW > ImageTargetFormat.WEBP.maxDimensionPx || srcH > ImageTargetFormat.WEBP.maxDimensionPx)
                    ) {
                        if (settings.oversizedWebpPolicy == OversizedWebpPolicy.FALLBACK_JPG_100) {
                            actualTarget = ImageTargetFormat.JPG
                            qualityToUse = 100
                            losslessToUse = false
                            usedFallback = true
                        } else {
                            throw IOException(
                                "Image dimensions (${srcW}×${srcH}) exceed WebP's 16,383 px maximum dimension limit."
                            )
                        }
                    }

                    onProgress(
                        ImageConverterProgress(
                            isRunning = true,
                            totalCount = items.size,
                            completedCount = index,
                            succeededCount = succeededItems.size,
                            failedCount = failedItems.size,
                            fallbackCount = fallbackNotes.size,
                            currentFileName = item.name,
                            currentStage = "Encoding ${actualTarget.label}",
                            isPackagingZip = false
                        )
                    )

                    val needsOpaqueFlatten = !actualTarget.supportsAlpha || !settings.preserveTransparency
                    if (needsOpaqueFlatten && decodedBitmap.hasAlpha()) {
                        val flattened = flattenToOpaque(decodedBitmap, settings.transparencyFill.argb)
                        if (flattened !== decodedBitmap) {
                            decodedBitmap.recycle()
                            decodedBitmap = flattened
                        }
                    }

                    val entryName = resolveUniqueEntryName(
                        index = index,
                        sourceName = item.name,
                        extension = actualTarget.extension,
                        settings = settings,
                        usedNamesLower = usedEntryNamesLower
                    )

                    singleTempOut = File(sessionTempDir, "conv_${index}.${actualTarget.extension}")
                    encodeBitmapToFile(
                        bitmap = decodedBitmap,
                        destFile = singleTempOut,
                        targetFormat = actualTarget,
                        qualityPercent = qualityToUse,
                        losslessPreferred = losslessToUse,
                        preserveTransparency = settings.preserveTransparency,
                        av1EncoderOverride = av1EncoderOverride,
                        isCancelled = isCancelled
                    )

                    decodedBitmap.recycle()
                    decodedBitmap = null

                    if (!singleTempOut.exists() || singleTempOut.length() <= 0L) {
                        throw IOException("Encoder produced an empty output file for ${item.name}.")
                    }

                    onProgress(
                        ImageConverterProgress(
                            isRunning = true,
                            totalCount = items.size,
                            completedCount = index,
                            succeededCount = succeededItems.size,
                            failedCount = failedItems.size,
                            fallbackCount = fallbackNotes.size,
                            currentFileName = item.name,
                            currentStage = "Adding to ZIP",
                            isPackagingZip = false
                        )
                    )

                    val writtenBytes = writeStoredZipEntry(
                        zos = zos,
                        entryName = entryName,
                        sourceFile = singleTempOut,
                        buffer = ioBuffer,
                        isCancelled = isCancelled
                    )

                    singleTempOut.delete()
                    singleTempOut = null

                    succeededItems.add(
                        ImageConverterItemSuccess(
                            sourceFileName = item.name,
                            outputEntryName = entryName,
                            sourceFormat = sourceFormat,
                            actualFormat = actualTarget,
                            width = srcW,
                            height = srcH,
                            outputSizeBytes = writtenBytes,
                            usedFallback = usedFallback
                        )
                    )
                    if (usedFallback) {
                        fallbackNotes.add(
                            ImageConverterFallbackNote(
                                sourceFileName = item.name,
                                outputEntryName = entryName,
                                requestedFormat = requestedTarget,
                                actualFormat = actualTarget,
                                reason = "Dimensions ${srcW}×${srcH} exceeded WebP's 16,383 px cap; encoded as 100% quality JPG."
                            )
                        )
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (oom: OutOfMemoryError) {
                    System.gc()
                    failedItems.add(
                        ImageConverterFileFailure(
                            fileName = item.name,
                            reason = "Out of memory processing image (${oom.message ?: "image dimensions exceed heap"})."
                        )
                    )
                } catch (io: IOException) {
                    // Storage exhaustion must fail the batch loudly instead of silently dropping remaining files
                    val msg = io.message ?: "I/O error"
                    if (msg.contains("Low storage space", ignoreCase = true) ||
                        msg.contains("No space left", ignoreCase = true) ||
                        msg.contains("ENOSPC", ignoreCase = true)
                    ) {
                        throw io
                    }
                    failedItems.add(ImageConverterFileFailure(fileName = item.name, reason = msg))
                } catch (t: Throwable) {
                    failedItems.add(
                        ImageConverterFileFailure(
                            fileName = item.name,
                            reason = t.message ?: t.javaClass.simpleName
                        )
                    )
                } finally {
                    decodedBitmap?.let { if (!it.isRecycled) it.recycle() }
                    singleTempOut?.delete()
                }

                onProgress(
                    ImageConverterProgress(
                        isRunning = true,
                        totalCount = items.size,
                        completedCount = index + 1,
                        succeededCount = succeededItems.size,
                        failedCount = failedItems.size,
                        fallbackCount = fallbackNotes.size,
                        currentFileName = item.name,
                        currentStage = "Processed ${index + 1}/${items.size}",
                        isPackagingZip = false
                    )
                )

                if (index % 25 == 24) {
                    System.gc()
                }
            }

            if (succeededItems.isEmpty()) {
                val firstReason = failedItems.firstOrNull()?.reason ?: "No images could be converted."
                throw IOException("Conversion failed for all ${items.size} image(s). First error: $firstReason")
            }

            onProgress(
                ImageConverterProgress(
                    isRunning = true,
                    totalCount = items.size,
                    completedCount = items.size,
                    succeededCount = succeededItems.size,
                    failedCount = failedItems.size,
                    fallbackCount = fallbackNotes.size,
                    currentFileName = finalZipFile.name,
                    currentStage = "Finalizing & verifying ZIP archive...",
                    isPackagingZip = true
                )
            )

            zos.flush()
            zos.close()
            zos = null

            verifyZipArchive(partZipFile, succeededItems)

            if (finalZipFile.exists()) finalZipFile.delete()
            if (!partZipFile.renameTo(finalZipFile)) {
                partZipFile.copyTo(finalZipFile, overwrite = true)
                partZipFile.delete()
            }
            if (!finalZipFile.exists() || finalZipFile.length() <= 0L) {
                throw IOException("Final ZIP archive could not be created.")
            }

            val elapsedMs = max(1L, System.currentTimeMillis() - startMs)
            return ImageConverterSummary(
                zipFile = finalZipFile,
                zipSizeBytes = finalZipFile.length(),
                totalCount = items.size,
                succeededCount = succeededItems.size,
                failedCount = failedItems.size,
                fallbackCount = fallbackNotes.size,
                elapsedMs = elapsedMs,
                succeededItems = succeededItems,
                failedItems = failedItems,
                fallbackNotes = fallbackNotes
            )
        } catch (ce: CancellationException) {
            try { zos?.close() } catch (_: Throwable) {}
            partZipFile.delete()
            throw ce
        } catch (t: Throwable) {
            try { zos?.close() } catch (_: Throwable) {}
            partZipFile.delete()
            throw t
        } finally {
            try { zos?.close() } catch (_: Throwable) {}
            sessionTempDir.deleteRecursively()
        }
    }

    internal fun decodeForConversion(
        context: Context,
        item: ImageConverterItem,
        sourceFormat: ImageSourceFormat,
        avifDecoderOverride: ((Context, ImageConverterItem) -> Bitmap)? = null
    ): Bitmap {
        if (sourceFormat == ImageSourceFormat.AVIF) {
            return avifDecoderOverride?.invoke(context, item)
                ?: AvifDecoder.decodeAvif(context, item.uri, item.name).bitmap
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                val source = ImageDecoder.createSource(context.contentResolver, item.uri)
                val decoded = ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    decoder.isMutableRequired = false
                }
                if (decoded.width > 0 && decoded.height > 0) {
                    return if (decoded.config == Bitmap.Config.ARGB_8888) {
                        decoded
                    } else {
                        val copy = decoded.copy(Bitmap.Config.ARGB_8888, false)
                        decoded.recycle()
                        copy ?: throw IOException("Unable to convert decoded bitmap to ARGB_8888.")
                    }
                }
                decoded.recycle()
            } catch (oom: OutOfMemoryError) {
                System.gc()
                throw oom
            } catch (_: Throwable) {
                // Fall through to BitmapFactory path
            }
        }

        val opts = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inScaled = false
        }
        val raw = context.contentResolver.openInputStream(item.uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, opts)
        } ?: throw IOException("Unable to decode image \"${item.name}\" (${sourceFormat.label}). The file may be corrupted or unreadable.")

        val exifOri = ImageFormatDetector.readExifOrientation(context, item.uri)
        return applyExifOrientation(raw, exifOri)
    }

    internal fun applyExifOrientation(bitmap: Bitmap, exifOrientation: Int): Bitmap {
        val matrix = Matrix()
        var needsTransform = true
        when (exifOrientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(270f)
            else -> needsTransform = false
        }
        if (!needsTransform) return bitmap

        val transformed = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (transformed !== bitmap) {
            bitmap.recycle()
        }
        return transformed
    }

    internal fun hasActualTransparency(bitmap: Bitmap): Boolean {
        if (!bitmap.hasAlpha()) return false
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return false
        val row = IntArray(w)
        for (y in 0 until h) {
            bitmap.getPixels(row, 0, w, 0, y, w, 1)
            for (x in 0 until w) {
                if (((row[x] ushr 24) and 0xFF) < 255) return true
            }
        }
        return false
    }

    internal fun flattenToOpaque(source: Bitmap, backgroundArgb: Int): Bitmap {
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        out.setHasAlpha(false)
        val canvas = Canvas(out)
        canvas.drawColor(backgroundArgb)
        canvas.drawBitmap(source, 0f, 0f, null)
        return out
    }

    internal fun encodeBitmapToFile(
        bitmap: Bitmap,
        destFile: File,
        targetFormat: ImageTargetFormat,
        qualityPercent: Int,
        losslessPreferred: Boolean,
        preserveTransparency: Boolean,
        av1EncoderOverride: AvifIsobmffMuxer.Av1FrameEncoder? = null,
        isCancelled: () -> Boolean = { false }
    ) {
        if (targetFormat == ImageTargetFormat.AVIF) {
            AvifIsobmffMuxer.encodeBitmapToAvif(
                bitmap = bitmap,
                destFile = destFile,
                qualityPercent = qualityPercent,
                losslessPreferred = losslessPreferred,
                preserveAlpha = preserveTransparency,
                encoderOverride = av1EncoderOverride,
                isCancelled = isCancelled
            )
            return
        }

        val (compressFmt, compressQuality) = when (targetFormat) {
            ImageTargetFormat.JPG -> Bitmap.CompressFormat.JPEG to qualityPercent.coerceIn(1, 100)
            ImageTargetFormat.PNG -> Bitmap.CompressFormat.PNG to 100
            ImageTargetFormat.WEBP -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    if (losslessPreferred) {
                        Bitmap.CompressFormat.WEBP_LOSSLESS to 100
                    } else {
                        Bitmap.CompressFormat.WEBP_LOSSY to qualityPercent.coerceIn(1, 100)
                    }
                } else {
                    @Suppress("DEPRECATION")
                    val q = if (losslessPreferred) 100 else qualityPercent.coerceIn(1, 100)
                    @Suppress("DEPRECATION")
                    Bitmap.CompressFormat.WEBP to q
                }
            }
            ImageTargetFormat.AVIF -> error("Handled above")
        }

        BufferedOutputStream(FileOutputStream(destFile), STREAM_BUFFER_SIZE).use { out ->
            val ok = bitmap.compress(compressFmt, compressQuality, out)
            if (!ok) {
                throw IOException("Android encoder failed to compress image to ${targetFormat.label}.")
            }
            out.flush()
        }
    }

    internal fun resolveUniqueEntryName(
        index: Int,
        sourceName: String,
        extension: String,
        settings: ImageConverterSettings,
        usedNamesLower: MutableSet<String>
    ): String {
        val cleanBase = when (settings.namingMode) {
            ImageNamingMode.CUSTOM_NUMBERED -> {
                val base = sanitizeSegment(settings.customBaseName, defaultValue = "My_Images")
                val num = String.format(Locale.US, "%03d", index + 1)
                "${base}_$num"
            }
            ImageNamingMode.PRESERVE_ORIGINAL -> {
                val rawNoExt = sourceName.substringBeforeLast('.', sourceName)
                sanitizeSegment(rawNoExt, defaultValue = "Image_${String.format(Locale.US, "%03d", index + 1)}")
            }
        }

        var candidate = "$cleanBase.$extension"
        var suffix = 1
        while (!usedNamesLower.add(candidate.lowercase(Locale.US))) {
            candidate = "$cleanBase ($suffix).$extension"
            suffix++
        }
        return candidate
    }

    private fun sanitizeSegment(raw: String, defaultValue: String): String {
        val cleaned = raw.trim()
            .replace(Regex("[\\\\/:*?\"<>|\\x00]+"), "_")
            .replace(Regex("_+"), "_")
            .trim('_', '.', ' ')
        return cleaned.ifBlank { defaultValue }.take(96)
    }

    private fun uniqueZipDestination(dir: File, fileName: String): File {
        val base = fileName.substringBeforeLast('.', fileName)
        val ext = fileName.substringAfterLast('.', "zip")
        var candidate = File(dir, "$base.$ext")
        var idx = 1
        while (candidate.exists()) {
            candidate = File(dir, "${base}_$idx.$ext")
            idx++
        }
        return candidate
    }

    private fun writeStoredZipEntry(
        zos: ZipOutputStream,
        entryName: String,
        sourceFile: File,
        buffer: ByteArray,
        isCancelled: () -> Boolean
    ): Long {
        val crc = CRC32()
        var totalSize = 0L
        BufferedInputStream(FileInputStream(sourceFile), STREAM_BUFFER_SIZE).use { input ->
            var read: Int
            while (input.read(buffer).also { read = it } != -1) {
                if (isCancelled()) throw CancellationException("Image conversion cancelled by user.")
                crc.update(buffer, 0, read)
                totalSize += read.toLong()
            }
        }

        val entry = ZipEntry(entryName).apply {
            method = ZipEntry.STORED
            size = totalSize
            compressedSize = totalSize
            setCrc(crc.value)
        }
        zos.putNextEntry(entry)

        BufferedInputStream(FileInputStream(sourceFile), STREAM_BUFFER_SIZE).use { input ->
            var read: Int
            while (input.read(buffer).also { read = it } != -1) {
                if (isCancelled()) throw CancellationException("Image conversion cancelled by user.")
                zos.write(buffer, 0, read)
            }
        }
        zos.closeEntry()
        return totalSize
    }

    internal fun verifyZipArchive(
        zipFile: File,
        expectedItems: List<ImageConverterItemSuccess>
    ) {
        if (!zipFile.exists() || zipFile.length() <= 0L) {
            throw IOException("ZIP verification failed: output archive does not exist or is empty.")
        }
        ZipFile(zipFile).use { zf ->
            val entries = zf.entries().toList()
            if (entries.size != expectedItems.size) {
                throw IOException(
                    "ZIP verification failed: expected ${expectedItems.size} entries but found ${entries.size}."
                )
            }
            val verifyBuf = ByteArray(16 * 1024)
            for (i in expectedItems.indices) {
                val entry = entries[i]
                val expected = expectedItems[i]
                if (entry.name != expected.outputEntryName) {
                    throw IOException(
                        "ZIP order verification failed at index $i: expected '${expected.outputEntryName}', got '${entry.name}'."
                    )
                }
                if (entry.size <= 0L || entry.size != expected.outputSizeBytes) {
                    throw IOException(
                        "ZIP entry size mismatch for '${entry.name}': expected ${expected.outputSizeBytes} bytes, got ${entry.size}."
                    )
                }
                // Stream-read entry to verify CRC integrity
                zf.getInputStream(entry).use { input ->
                    var totalRead = 0L
                    var r: Int
                    while (input.read(verifyBuf).also { r = it } != -1) {
                        totalRead += r.toLong()
                    }
                    if (totalRead != entry.size) {
                        throw IOException("ZIP stream truncated for '${entry.name}'.")
                    }
                }
            }
        }
    }
}
