package com.example.util

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.DecimalFormat

object FileUtils {

    private val SIZE_UNITS = arrayOf("B", "KB", "MB", "GB")
    private val LOG10_1024 = kotlin.math.log10(1024.0)
    private val FILE_SIZE_FORMATTER = object : ThreadLocal<DecimalFormat>() {
        override fun initialValue(): DecimalFormat = DecimalFormat("#,##0.#")
    }

    data class FileMeta(
        val name: String,
        val sizeBytes: Long,
        val mimeType: String
    )

    fun getFileMeta(context: Context, uri: Uri): FileMeta {
        var name = "file_${System.currentTimeMillis()}"
        var size: Long = 0
        var mimeType = context.contentResolver.getType(uri) ?: "application/octet-stream"

        try {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex("_display_name")
                val sizeIndex = cursor.getColumnIndex("_size")
                if (cursor.moveToFirst()) {
                    if (nameIndex != -1 && !cursor.isNull(nameIndex)) {
                        name = cursor.getString(nameIndex)
                    }
                    if (sizeIndex != -1 && !cursor.isNull(sizeIndex)) {
                        size = cursor.getLong(sizeIndex)
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }

        if (name.startsWith("file_")) {
            val lastSegment = uri.lastPathSegment
            if (!lastSegment.isNullOrBlank()) {
                name = lastSegment
            }
        }

        if (size <= 0) {
            try {
                if (uri.scheme == "file" && uri.path != null) {
                    val f = File(uri.path!!)
                    if (f.exists()) {
                        size = f.length()
                        if (name.startsWith("file_")) {
                            name = f.name
                        }
                    }
                } else {
                    context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                        size = pfd.statSize
                    }
                }
            } catch (e: Exception) {
                // ignore
            }
        }

        return FileMeta(name, size, mimeType)
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0) return "0 B"
        val digitGroups = (kotlin.math.log10(bytes.toDouble()) / LOG10_1024)
            .toInt()
            .coerceIn(0, SIZE_UNITS.lastIndex)
        val value = bytes / Math.pow(1024.0, digitGroups.toDouble())
        val formatter = FILE_SIZE_FORMATTER.get() ?: DecimalFormat("#,##0.#")
        return "${formatter.format(value)} ${SIZE_UNITS[digitGroups]}"
    }

    fun createTempFile(context: Context, prefix: String, extension: String): File {
        val dir = File(context.cacheDir, "pdf_tool_temp")
        dir.mkdirs()
        return File.createTempFile(prefix, extension, dir)
    }

    fun createOutputDir(context: Context): File {
        val dir = File(context.filesDir, "generated_pdfs")
        dir.mkdirs()
        return dir
    }

    fun isInsideGeneratedOutputDir(context: Context, file: File): Boolean {
        return try {
            val outputDir = createOutputDir(context).canonicalFile
            val target = file.canonicalFile
            target.path.startsWith(outputDir.path + File.separator)
        } catch (_: Exception) {
            false
        }
    }

    fun deleteGeneratedPdf(context: Context, file: File): Boolean {
        return try {
            val outputDir = createOutputDir(context).canonicalFile
            val target = file.canonicalFile
            if (!target.path.startsWith(outputDir.path + File.separator)) {
                throw SecurityException("Security check failed: Cannot delete files outside generated PDFs directory")
            }
            if (target.exists() && !target.isFile) {
                return false
            }
            SavedThumbnailManager.onPdfDeleted(context, target)
            if (target.exists()) target.delete() else true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    fun renameGeneratedFile(context: Context, file: File, newName: String): File? {
        return try {
            val outputDir = createOutputDir(context).canonicalFile
            val target = file.canonicalFile
            if (!target.path.startsWith(outputDir.path + File.separator)) {
                throw SecurityException("Security check failed: Cannot rename files outside generated PDFs directory")
            }
            val originalExt = if (target.name.contains('.')) target.name.substringAfterLast('.') else "pdf"
            val sanitized = newName.trim().replace(Regex("[/\\\\:*?\"<>|]"), "_")
            if (sanitized.isBlank()) return null
            val finalName = if (sanitized.endsWith(".$originalExt", ignoreCase = true)) sanitized else "$sanitized.$originalExt"
            val destFile = File(outputDir, finalName)
            if (destFile.canonicalPath == target.canonicalPath) return target
            if (destFile.exists()) return null

            val renamed = target.renameTo(destFile)
            if (renamed) {
                val oldThumb = SavedThumbnailManager.getAssociatedThumbnail(context, target)
                if (oldThumb != null && oldThumb.exists()) {
                    val newThumb = File(oldThumb.parentFile, "${finalName}.thumb.jpg")
                    oldThumb.renameTo(newThumb)
                }
                destFile
            } else {
                null
            }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun deleteAllGeneratedPdfs(context: Context): Int {
        val outputDir = createOutputDir(context)
        var count = 0
        try {
            SavedThumbnailManager.onAllPdfsDeleted(context)
            val list = outputDir.listFiles { f -> f.isFile && f.name.endsWith(".pdf", ignoreCase = true) }
            if (list != null) {
                for (file in list) {
                    if (deleteGeneratedPdf(context, file)) {
                        count++
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return count
    }

    fun sanitizeFileName(rawName: String, defaultName: String = "Images_To_PDF.pdf", expectedExtension: String = "pdf"): String {
        var cleaned = rawName.trim()
        // Replace illegal filesystem characters \ / : * ? " < > | with _
        cleaned = cleaned.replace(Regex("[\\\\/:*?\"<>|\\x00]"), "_")
        cleaned = cleaned.replace(Regex("_+"), "_").trim('_', ' ')
        val extWithDot = if (expectedExtension.startsWith(".")) expectedExtension else ".$expectedExtension"
        if (cleaned.isBlank()) {
            cleaned = defaultName.removeSuffix(extWithDot)
        }
        if (!cleaned.endsWith(extWithDot, ignoreCase = true)) {
            cleaned += extWithDot
        }
        return cleaned
    }

    fun isValidFileName(name: String): Boolean {
        if (name.isBlank()) return false
        val trimmed = name.trim()
        val illegalChars = charArrayOf('\\', '/', ':', '*', '?', '"', '<', '>', '|', '\u0000')
        return !trimmed.any { it in illegalChars }
    }

    fun copyToTempFile(context: Context, uri: Uri, targetFile: File) {
        val inputStream = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Unable to open input stream for $uri")
        inputStream.use { input ->
            FileOutputStream(targetFile).use { output ->
                input.copyTo(output)
            }
        }
    }

    fun saveToDownloads(context: Context, sourceFile: File, mimeType: String, displayName: String): Uri? {
        return try {
            val pdfUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val contentValues = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                    put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/PDFTool")
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, contentValues) ?: return null
                resolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(sourceFile).use { input ->
                        input.copyTo(out)
                    }
                }
                uri
            } else {
                val targetDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "PDFTool")
                targetDir.mkdirs()
                val targetFile = File(targetDir, displayName)
                FileInputStream(sourceFile).use { input ->
                    FileOutputStream(targetFile).use { output ->
                        input.copyTo(output)
                    }
                }
                Uri.fromFile(targetFile)
            }

            // Also export companion thumbnail alongside the PDF if one was associated
            val companionThumb = SavedThumbnailManager.getAssociatedThumbnail(context, sourceFile)
            if (companionThumb != null && companionThumb.exists() && companionThumb.length() > 0) {
                val thumbDisplayName = "${displayName.removeSuffix(".pdf")}.thumb.jpg"
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val thumbValues = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, thumbDisplayName)
                        put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                        put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/PDFTool")
                    }
                    val thumbUri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, thumbValues)
                    if (thumbUri != null) {
                        context.contentResolver.openOutputStream(thumbUri)?.use { out ->
                            FileInputStream(companionThumb).use { input -> input.copyTo(out) }
                        }
                    }
                } else {
                    val targetDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "PDFTool")
                    val targetThumb = File(targetDir, thumbDisplayName)
                    FileInputStream(companionThumb).use { input ->
                        FileOutputStream(targetThumb).use { output -> input.copyTo(output) }
                    }
                }
            }

            pdfUri
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun getShareIntent(context: Context, file: File, mimeType: String): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun getViewIntent(context: Context, file: File, mimeType: String): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun cleanTempFiles(context: Context) {
        try {
            val dir = File(context.cacheDir, "pdf_tool_temp")
            if (dir.exists()) {
                dir.listFiles()?.forEach { file ->
                    if (System.currentTimeMillis() - file.lastModified() > 3600000) {
                        file.delete()
                    }
                }
            }
        } catch (e: Exception) {
            // ignore
        }
    }
}
