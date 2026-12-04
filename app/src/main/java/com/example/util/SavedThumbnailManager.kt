package com.example.util

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import com.example.model.SavedThumbnailInfo
import com.example.model.ThumbnailSelection
import com.example.model.ThumbnailSlot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import kotlin.math.max

object SavedThumbnailManager {

    private const val PREFS_NAME = "pdf_saved_thumbnails_prefs"
    private const val ASSOC_PREFS_NAME = "pdf_thumbnail_associations"
    private const val THUMBNAILS_DIR = "saved_pdf_thumbnails"

    private val _thumbnailA = MutableStateFlow<SavedThumbnailInfo?>(null)
    val thumbnailA: StateFlow<SavedThumbnailInfo?> = _thumbnailA.asStateFlow()

    private val _thumbnailB = MutableStateFlow<SavedThumbnailInfo?>(null)
    val thumbnailB: StateFlow<SavedThumbnailInfo?> = _thumbnailB.asStateFlow()

    fun init(context: Context) {
        refreshState(context)
    }

    fun refreshState(context: Context) {
        _thumbnailA.value = getThumbnailInfo(context, ThumbnailSlot.SLOT_A)
        _thumbnailB.value = getThumbnailInfo(context, ThumbnailSlot.SLOT_B)
    }

    fun getThumbnailDirectory(context: Context): File {
        val dir = File(context.filesDir, THUMBNAILS_DIR)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    fun getThumbnailFile(context: Context, slot: ThumbnailSlot): File {
        val fileName = if (slot == ThumbnailSlot.SLOT_A) "thumb_a.jpg" else "thumb_b.jpg"
        return File(getThumbnailDirectory(context), fileName)
    }

    fun getThumbnailInfo(context: Context, slot: ThumbnailSlot): SavedThumbnailInfo? {
        val file = getThumbnailFile(context, slot)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val prefix = if (slot == ThumbnailSlot.SLOT_A) "slot_a" else "slot_b"

        if (!file.exists() || file.length() <= 0) {
            return null
        }

        val originalName = prefs.getString("${prefix}_name", "") ?: ""
        val timestamp = prefs.getLong("${prefix}_timestamp", file.lastModified())
        val size = file.length()
        val width = prefs.getInt("${prefix}_width", 0)
        val height = prefs.getInt("${prefix}_height", 0)

        return SavedThumbnailInfo(
            slot = slot,
            file = file,
            originalName = originalName,
            timestampMs = timestamp,
            sizeBytes = size,
            width = width,
            height = height
        )
    }

    /**
     * Safely opens an InputStream from any Android content URI, file URI, or SAF URI.
     * Tries multiple resolution strategies to maximize compatibility across:
     * - Android Photo Picker (content://media/picker_get_content/...)
     * - MediaStore (content://media/external/...)
     * - Storage Access Framework / DocumentsProvider (content://com.android.providers....)
     * - Custom ContentProviders
     * - File URIs (file://...)
     */
    fun openContentInputStream(context: Context, uri: Uri): InputStream? {
        val scheme = uri.scheme

        // Attempt to persist permissions if supported (e.g. SAF/DocumentsProvider)
        if (scheme == "content") {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: SecurityException) {
                // Expected for Android Photo Picker URIs which do not allow persistable grants
            } catch (_: Throwable) {
                // Ignore any other permission errors during persistence attempt
            }
        }

        // Strategy 1: Standard ContentResolver.openInputStream
        try {
            val stream = context.contentResolver.openInputStream(uri)
            if (stream != null) return stream
        } catch (_: Throwable) {}

        // Strategy 2: ContentResolver.openAssetFileDescriptor
        try {
            val afd = context.contentResolver.openAssetFileDescriptor(uri, "r")
            if (afd != null) {
                return afd.createInputStream()
            }
        } catch (_: Throwable) {}

        // Strategy 3: ContentResolver.openFileDescriptor
        try {
            val pfd = context.contentResolver.openFileDescriptor(uri, "r")
            if (pfd != null) {
                return FileInputStream(pfd.fileDescriptor)
            }
        } catch (_: Throwable) {}

        // Strategy 4: If file scheme or path, fallback to direct File reading
        if (scheme == "file" || scheme.isNullOrBlank()) {
            val path = uri.path
            if (!path.isNullOrBlank()) {
                val f = File(path)
                if (f.exists() && f.canRead()) {
                    try {
                        return FileInputStream(f)
                    } catch (_: Throwable) {}
                }
            }
        }

        return null
    }

    /**
     * Inspects magic header bytes to verify if a file is a genuine, supported image format
     * (JPEG, PNG, GIF, BMP, WebP, AVIF, HEIC).
     */
    fun isSupportedImageHeader(file: File): Boolean {
        if (!file.exists() || file.length() < 8) return false
        return try {
            FileInputStream(file).use { input ->
                val header = ByteArray(16)
                val bytesRead = input.read(header)
                if (bytesRead < 4) return false

                // 1. JPEG: FF D8 FF
                if (header[0] == 0xFF.toByte() && header[1] == 0xD8.toByte() && header[2] == 0xFF.toByte()) {
                    return true
                }

                // 2. PNG: 89 50 4E 47 0D 0A 1A 0A
                if (bytesRead >= 8 &&
                    header[0] == 0x89.toByte() && header[1] == 0x50.toByte() &&
                    header[2] == 0x4E.toByte() && header[3] == 0x47.toByte()
                ) {
                    return true
                }

                // 3. GIF: "GIF87a" or "GIF89a"
                if (bytesRead >= 6 &&
                    header[0] == 'G'.code.toByte() && header[1] == 'I'.code.toByte() &&
                    header[2] == 'F'.code.toByte()
                ) {
                    return true
                }

                // 4. BMP: "BM"
                if (header[0] == 'B'.code.toByte() && header[1] == 'M'.code.toByte()) {
                    return true
                }

                // 5. WebP: "RIFF" .... "WEBP"
                if (bytesRead >= 12 &&
                    header[0] == 'R'.code.toByte() && header[1] == 'I'.code.toByte() &&
                    header[2] == 'F'.code.toByte() && header[3] == 'F'.code.toByte() &&
                    header[8] == 'W'.code.toByte() && header[9] == 'E'.code.toByte() &&
                    header[10] == 'B'.code.toByte() && header[11] == 'P'.code.toByte()
                ) {
                    return true
                }

                // 6. AVIF / HEIC: "....ftyp"
                if (bytesRead >= 8 &&
                    header[4] == 'f'.code.toByte() && header[5] == 't'.code.toByte() &&
                    header[6] == 'y'.code.toByte() && header[7] == 'p'.code.toByte()
                ) {
                    return true
                }

                false
            }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Persistently saves a user-selected image into app-private internal storage for the given slot.
     *
     * 1. Copies the selected content stream into an app-private staging file in one sequential pass,
     *    eliminating dependence on temporary picker permissions or remote connection drops.
     * 2. Validates that the file is a genuine, readable image.
     * 3. Handles Exif orientation (e.g., from camera photos) and scales to a high-fidelity preview (~1200px max).
     * 4. Atomically writes the JPEG into internal storage and registers it in persistent preferences.
     */
    fun saveThumbnail(context: Context, slot: ThumbnailSlot, sourceUri: Uri, customTitle: String? = null): Result<SavedThumbnailInfo> {
        val thumbDir = getThumbnailDirectory(context)
        val stagingFile = File(thumbDir, "staging_${slot.name.lowercase()}_${System.currentTimeMillis()}.tmp")

        return try {
            // 1. Open content stream safely across Photo Picker, SAF, MediaStore, or direct files
            val stream = openContentInputStream(context, sourceUri)
                ?: return Result.failure(IllegalStateException("Cannot open image stream for $sourceUri. Please verify the image exists and is accessible."))

            // 2. Stream raw bytes into internal app storage in one sequential pass
            try {
                FileOutputStream(stagingFile).use { out ->
                    stream.use { input ->
                        input.copyTo(out)
                    }
                    out.flush()
                }
            } catch (e: Exception) {
                stagingFile.delete()
                return Result.failure(IllegalStateException("Failed to read image data from $sourceUri: ${e.message}", e))
            }

            if (!stagingFile.exists() || stagingFile.length() <= 0L) {
                stagingFile.delete()
                return Result.failure(IllegalStateException("Selected image file is empty or could not be read."))
            }

            // 3. Validate image format header magic bytes (JPEG, PNG, WebP, GIF, BMP, AVIF, HEIC)
            if (!isSupportedImageHeader(stagingFile)) {
                stagingFile.delete()
                return Result.failure(IllegalArgumentException("The selected file is not a valid or supported image format."))
            }

            // Measure dimensions from the internal staging file
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(stagingFile.absolutePath, boundsOpts)

            var rawWidth = boundsOpts.outWidth
            var rawHeight = boundsOpts.outHeight

            // Fallback to ImageDecoder (API 28+) if BitmapFactory failed (e.g., AVIF, HEIC, WebP)
            if ((rawWidth <= 0 || rawHeight <= 0) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                try {
                    val source = ImageDecoder.createSource(stagingFile)
                    ImageDecoder.decodeBitmap(source) { _, info, _ ->
                        rawWidth = info.size.width
                        rawHeight = info.size.height
                    }
                } catch (_: Throwable) {}
            }

            if (rawWidth <= 0 || rawHeight <= 0) {
                stagingFile.delete()
                return Result.failure(IllegalArgumentException("The selected file is not a valid or supported image format."))
            }

            // 4. Detect Exif orientation (common on mobile photos)
            var orientationDegrees = 0
            try {
                val exif = ExifInterface(stagingFile.absolutePath)
                orientationDegrees = when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90,
                    ExifInterface.ORIENTATION_TRANSPOSE -> 90
                    ExifInterface.ORIENTATION_ROTATE_180,
                    ExifInterface.ORIENTATION_FLIP_VERTICAL -> 180
                    ExifInterface.ORIENTATION_ROTATE_270,
                    ExifInterface.ORIENTATION_TRANSVERSE -> 270
                    else -> 0
                }
            } catch (_: Throwable) {}

            // 5. Compute sample size to bound max dimension to ~1200px for optimal memory and storage
            val maxTarget = 1200
            val maxRaw = max(rawWidth, rawHeight)
            var sampleSize = 1
            while (maxRaw / (sampleSize * 2) >= maxTarget) {
                sampleSize *= 2
            }

            // 6. Decode scaled bitmap from the internal staging file
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            var decodedBitmap = BitmapFactory.decodeFile(stagingFile.absolutePath, decodeOpts)

            if (decodedBitmap == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                try {
                    val source = ImageDecoder.createSource(stagingFile)
                    decodedBitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                        val w = info.size.width
                        val h = info.size.height
                        val maxDim = max(w, h)
                        if (maxDim > maxTarget) {
                            val ratio = maxTarget.toFloat() / maxDim
                            decoder.setTargetSize((w * ratio).toInt().coerceAtLeast(1), (h * ratio).toInt().coerceAtLeast(1))
                        }
                    }
                } catch (_: Throwable) {}
            }

            if (decodedBitmap == null) {
                stagingFile.delete()
                return Result.failure(IllegalStateException("Failed to decode image data into bitmap."))
            }

            // 7. Apply rotation if Exif specified
            val finalBitmap = if (orientationDegrees != 0) {
                val matrix = Matrix().apply { postRotate(orientationDegrees.toFloat()) }
                val rotated = Bitmap.createBitmap(decodedBitmap, 0, 0, decodedBitmap.width, decodedBitmap.height, matrix, true)
                if (rotated != decodedBitmap) {
                    decodedBitmap.recycle()
                }
                rotated
            } else {
                decodedBitmap
            }

            // 8. Save to app-private internal master file atomically
            val targetFile = getThumbnailFile(context, slot)
            val tempFile = File(thumbDir, "${targetFile.name}.tmp")

            try {
                FileOutputStream(tempFile).use { out ->
                    finalBitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
                    out.flush()
                }
            } catch (e: Exception) {
                tempFile.delete()
                stagingFile.delete()
                finalBitmap.recycle()
                return Result.failure(IllegalStateException("Failed to save thumbnail: ${e.message}", e))
            }

            val finalWidth = finalBitmap.width
            val finalHeight = finalBitmap.height
            finalBitmap.recycle()
            stagingFile.delete()

            if (targetFile.exists()) {
                targetFile.delete()
            }
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }

            // 9. Extract original file metadata
            val meta = FileUtils.getFileMeta(context, sourceUri)
            val displayName = customTitle?.takeIf { it.isNotBlank() } ?: meta.name.ifBlank {
                if (slot == ThumbnailSlot.SLOT_A) "Thumbnail A" else "Thumbnail B"
            }

            // 10. Update persistent preferences
            val prefix = if (slot == ThumbnailSlot.SLOT_A) "slot_a" else "slot_b"
            val timestamp = System.currentTimeMillis()
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                .putString("${prefix}_name", displayName)
                .putLong("${prefix}_timestamp", timestamp)
                .putInt("${prefix}_width", finalWidth)
                .putInt("${prefix}_height", finalHeight)
                .apply()

            val info = SavedThumbnailInfo(
                slot = slot,
                file = targetFile,
                originalName = displayName,
                timestampMs = timestamp,
                sizeBytes = targetFile.length(),
                width = finalWidth,
                height = finalHeight
            )

            // 11. Update StateFlow
            if (slot == ThumbnailSlot.SLOT_A) {
                _thumbnailA.value = info
            } else {
                _thumbnailB.value = info
            }

            Result.success(info)
        } catch (e: Exception) {
            stagingFile.delete()
            e.printStackTrace()
            Result.failure(e)
        }
    }

    /**
     * Removes a single thumbnail slot (Thumbnail A or Thumbnail B) and clears its configuration.
     */
    fun removeThumbnail(context: Context, slot: ThumbnailSlot): Boolean {
        return try {
            val file = getThumbnailFile(context, slot)
            if (file.exists()) {
                file.delete()
            }
            val prefix = if (slot == ThumbnailSlot.SLOT_A) "slot_a" else "slot_b"
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                .remove("${prefix}_name")
                .remove("${prefix}_timestamp")
                .remove("${prefix}_width")
                .remove("${prefix}_height")
                .apply()

            if (slot == ThumbnailSlot.SLOT_A) {
                _thumbnailA.value = null
            } else {
                _thumbnailB.value = null
            }
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    /**
     * Resets both Thumbnail A and Thumbnail B to unconfigured states.
     */
    fun resetLibrary(context: Context): Boolean {
        val a = removeThumbnail(context, ThumbnailSlot.SLOT_A)
        val b = removeThumbnail(context, ThumbnailSlot.SLOT_B)
        return a && b
    }

    fun associateThumbnailWithPdf(context: Context, pdfFile: File, selection: ThumbnailSelection): File? {
        return when (selection) {
            ThumbnailSelection.SLOT_A -> associateThumbnailWithPdf(context, pdfFile, ThumbnailSlot.SLOT_A)
            ThumbnailSelection.SLOT_B -> associateThumbnailWithPdf(context, pdfFile, ThumbnailSlot.SLOT_B)
            ThumbnailSelection.NONE -> null
        }
    }

    /**
     * Associates the selected thumbnail with the generated PDF.
     * Writes an external companion thumbnail file alongside the PDF (.thumb.jpg)
     * and records the persistent association for PDF Tool's Recent Files view.
     *
     * STRICT GUARANTEE: Does NOT touch, alter, or watermark the PDF file itself.
     */
    fun associateThumbnailWithPdf(context: Context, pdfFile: File, slot: ThumbnailSlot): File? {
        val sourceThumb = getThumbnailFile(context, slot)
        if (!sourceThumb.exists() || sourceThumb.length() <= 0) {
            return null
        }

        return try {
            // Write companion file: [pdf_name_without_extension].thumb.jpg
            val companionFile = File(pdfFile.parentFile, "${pdfFile.nameWithoutExtension}.thumb.jpg")
            sourceThumb.copyTo(companionFile, overwrite = true)

            // Record association in preferences
            val assocPrefs = context.getSharedPreferences(ASSOC_PREFS_NAME, Context.MODE_PRIVATE)
            assocPrefs.edit()
                .putString(pdfFile.name, companionFile.absolutePath)
                .putString(pdfFile.canonicalPath, companionFile.absolutePath)
                .putString("${pdfFile.name}_slot", slot.name)
                .apply()

            companionFile
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    /**
     * Returns the associated thumbnail file for a given PDF, if one exists.
     * Checks companion files on disk and stored association records.
     */
    fun getAssociatedThumbnail(context: Context, pdfFile: File): File? {
        // 1. Direct companion file convention: <name>.thumb.jpg
        val companion1 = File(pdfFile.parentFile, "${pdfFile.nameWithoutExtension}.thumb.jpg")
        if (companion1.exists() && companion1.length() > 0) {
            return companion1
        }

        // 2. Alternative companion: <name>.pdf.thumb.jpg
        val companion2 = File(pdfFile.parentFile, "${pdfFile.name}.thumb.jpg")
        if (companion2.exists() && companion2.length() > 0) {
            return companion2
        }

        // 3. Stored preferences association
        val assocPrefs = context.getSharedPreferences(ASSOC_PREFS_NAME, Context.MODE_PRIVATE)
        val path1 = assocPrefs.getString(pdfFile.canonicalPath, null)
        if (!path1.isNullOrBlank()) {
            val f = File(path1)
            if (f.exists() && f.length() > 0) return f
        }

        val path2 = assocPrefs.getString(pdfFile.name, null)
        if (!path2.isNullOrBlank()) {
            val f = File(path2)
            if (f.exists() && f.length() > 0) return f
        }

        return null
    }

    /**
     * Called when a PDF is deleted in Recent Files.
     * Deletes the companion thumbnail file and removes the association map entry.
     * The master Thumbnail A and B library remains completely safe and untouched.
     */
    fun onPdfDeleted(context: Context, pdfFile: File) {
        try {
            val companion1 = File(pdfFile.parentFile, "${pdfFile.nameWithoutExtension}.thumb.jpg")
            if (companion1.exists()) {
                companion1.delete()
            }
            val companion2 = File(pdfFile.parentFile, "${pdfFile.name}.thumb.jpg")
            if (companion2.exists()) {
                companion2.delete()
            }
            val assocPrefs = context.getSharedPreferences(ASSOC_PREFS_NAME, Context.MODE_PRIVATE)
            assocPrefs.edit()
                .remove(pdfFile.name)
                .remove(pdfFile.canonicalPath)
                .remove("${pdfFile.name}_slot")
                .apply()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    /**
     * Called when all recent PDFs are deleted.
     */
    fun onAllPdfsDeleted(context: Context) {
        try {
            val outputDir = FileUtils.createOutputDir(context)
            outputDir.listFiles { f -> f.isFile && f.name.endsWith(".thumb.jpg", ignoreCase = true) }
                ?.forEach { it.delete() }
            context.getSharedPreferences(ASSOC_PREFS_NAME, Context.MODE_PRIVATE).edit().clear().apply()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}
