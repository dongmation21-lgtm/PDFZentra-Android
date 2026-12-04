package com.example.util

import android.content.Context
import android.net.Uri
import android.os.StatFs
import com.example.model.ShareFileFormat
import com.example.model.ShareSourceOrigin
import com.example.model.ShareToolDestination
import com.example.model.ShareTransferPayload
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

object ShareToToolManager {

    private const val STAGING_DIR_NAME = "share_staging"

    /**
     * Detects the canonical format of a single file using both extension and header byte signatures
     * so renamed or untyped files are handled accurately without reading entire files into RAM.
     */
    fun detectSingleFileFormat(file: File): ShareFileFormat {
        if (!file.exists() || !file.isFile) return ShareFileFormat.UNSUPPORTED
        val ext = file.extension.lowercase()
        val header = readHeaderBytes(file, 32)

        // Check PDF magic header %PDF-
        if (header.size >= 5 &&
            header[0] == 0x25.toByte() &&
            header[1] == 0x50.toByte() &&
            header[2] == 0x44.toByte() &&
            header[3] == 0x46.toByte() &&
            header[4] == 0x2D.toByte()
        ) {
            return ShareFileFormat.PDF
        }

        // Check ISO-BMFF AVIF box signature ("ftypavif" / "ftypavis")
        if (isAvifHeader(header)) {
            return ShareFileFormat.AVIF
        }

        // Check standard raster image headers
        if (isRasterImageHeader(header)) {
            return ShareFileFormat.RASTER_IMAGE
        }

        return when (ext) {
            "pdf" -> ShareFileFormat.PDF
            "docx" -> ShareFileFormat.DOCX
            "avif", "avifs" -> ShareFileFormat.AVIF
            "jpg", "jpeg", "png", "webp", "bmp", "gif" -> ShareFileFormat.RASTER_IMAGE
            "xlsx", "xls", "csv" -> ShareFileFormat.SPREADSHEET
            else -> ShareFileFormat.UNSUPPORTED
        }
    }

    /**
     * Detects the collective ShareFileFormat across one or more files.
     * Mixed/incompatible collections return UNSUPPORTED unless all are images or all are PDFs.
     */
    fun detectFormat(files: List<File>): ShareFileFormat {
        if (files.isEmpty()) return ShareFileFormat.UNSUPPORTED
        val formats = files.map { detectSingleFileFormat(it) }.distinct()
        return if (formats.size == 1) formats.first() else ShareFileFormat.UNSUPPORTED
    }

    /**
     * Validates that every source file exists, is readable, and non-empty.
     * Returns an error string or null if all checks pass.
     */
    fun validateSourceFiles(files: List<File>): String? {
        if (files.isEmpty()) return "No output files were found to share."
        for (file in files) {
            if (!file.exists()) {
                return "File \"${file.name}\" no longer exists."
            }
            if (!file.isFile || !file.canRead()) {
                return "Cannot read \"${file.name}\". Please regenerate the file and try again."
            }
            if (file.length() <= 0L) {
                return "File \"${file.name}\" is empty or incomplete (0 bytes)."
            }
        }
        return null
    }

    /**
     * Builds an immutable [ShareTransferPayload] inspecting file size, format, and PDF encryption/page count
     * safely without holding large document streams in RAM.
     */
    fun buildPayload(
        context: Context,
        files: List<File>,
        displayNameOverride: String? = null,
        pageCountHint: Int = 0,
        origin: ShareSourceOrigin = ShareSourceOrigin.TOOL_RESULT,
        sourceToolScreen: com.example.model.Screen? = null,
        companionThumbnail: File? = null
    ): Result<ShareTransferPayload> {
        val existingFiles = files.filter { it.exists() && it.isFile }
        val validationError = validateSourceFiles(existingFiles)
        if (validationError != null) {
            return Result.failure(IllegalStateException(validationError))
        }

        val format = detectFormat(existingFiles)
        if (format == ShareFileFormat.UNSUPPORTED) {
            return Result.failure(
                IllegalArgumentException(
                    if (existingFiles.size > 1) {
                        "These files have mixed or unsupported formats for direct tool transfer."
                    } else {
                        "Unsupported file format for \"${existingFiles.first().name}\"."
                    }
                )
            )
        }

        var totalBytes = 0L
        existingFiles.forEach { totalBytes += it.length() }

        var pageCount = pageCountHint
        var isPdfEncrypted = false
        if (format == ShareFileFormat.PDF && existingFiles.size == 1) {
            try {
                val uri = Uri.fromFile(existingFiles.first())
                val (encrypted, pages) = PdfUtils.checkPdfEncryptionStatus(context, uri)
                isPdfEncrypted = encrypted
                if (pages > 0) pageCount = pages
            } catch (_: Exception) {
                // Keep caller's pageCountHint if PDF is encrypted with restrictive permissions
            }
        }

        val resolvedName = displayNameOverride?.takeIf { it.isNotBlank() }
            ?: if (existingFiles.size == 1) {
                existingFiles.first().name
            } else {
                "${existingFiles.size} ${format.badge} files"
            }

        return Result.success(
            ShareTransferPayload(
                files = existingFiles,
                detectedFormat = format,
                displayName = resolvedName,
                totalSizeBytes = totalBytes,
                pageCount = pageCount,
                isPdfEncrypted = isPdfEncrypted,
                origin = origin,
                sourceToolScreen = sourceToolScreen,
                companionThumbnail = companionThumbnail?.takeIf { it.exists() && it.length() > 0L }
            )
        )
    }

    /**
     * Returns only destination tools that can legitimately accept the payload's format and file count.
     * Never returns removed tools (e.g., Mixed to PDF).
     */
    fun getCompatibleDestinations(payload: ShareTransferPayload): List<ShareToolDestination> {
        val format = payload.detectedFormat
        if (format == ShareFileFormat.UNSUPPORTED) return emptyList()
        val isBatch = payload.files.size > 1

        val compatible = ShareToolDestination.values().filter { dest ->
            format in dest.acceptedFormats && (!isBatch || dest.supportsMultiple)
        }

        // Prioritize PDF_UNLOCK near the top when the source PDF is encrypted
        return if (format == ShareFileFormat.PDF && payload.isPdfEncrypted) {
            val unlock = compatible.filter { it == ShareToolDestination.PDF_UNLOCK }
            val others = compatible.filterNot { it == ShareToolDestination.PDF_UNLOCK }
            unlock + others
        } else {
            compatible
        }
    }

    /**
     * Returns direct `file://` URIs for files stored in persistent app directories (`filesDir`),
     * and promotes any volatile `cacheDir` files into a managed `filesDir/share_staging` directory
     * so clearing source tool state or cache never deletes a file still in use by the destination tool.
     */
    fun prepareTransferUris(context: Context, files: List<File>): Result<List<Uri>> {
        val validationError = validateSourceFiles(files)
        if (validationError != null) {
            return Result.failure(IllegalStateException(validationError))
        }

        val cacheRootPath = runCatching { context.cacheDir.canonicalPath }.getOrNull()
        val stagingDir = File(context.filesDir, STAGING_DIR_NAME).apply { mkdirs() }
        val resultUris = ArrayList<Uri>(files.size)

        for (file in files) {
            val canonical = runCatching { file.canonicalPath }.getOrElse { file.absolutePath }
            val isVolatileCache = cacheRootPath != null &&
                (canonical == cacheRootPath || canonical.startsWith("$cacheRootPath${File.separator}"))

            if (!isVolatileCache) {
                resultUris.add(Uri.fromFile(file))
            } else {
                val neededBytes = file.length()
                if (!hasEnoughStorage(stagingDir, neededBytes + 1024L * 1024L)) {
                    return Result.failure(
                        IllegalStateException("Insufficient storage space to prepare \"${file.name}\" for transfer.")
                    )
                }
                val safeName = FileUtils.sanitizeFileName(
                    file.name,
                    defaultName = "transfer_${System.currentTimeMillis()}.${file.extension.ifBlank { "bin" }}",
                    expectedExtension = file.extension.ifBlank { "bin" }
                )
                val stagedFile = buildUniqueTargetFile(stagingDir, safeName)
                FileInputStream(file).use { input ->
                    FileOutputStream(stagedFile).use { output ->
                        input.copyTo(output, bufferSize = 64 * 1024)
                    }
                }
                resultUris.add(Uri.fromFile(stagedFile))
            }
        }
        return Result.success(resultUris)
    }

    fun cleanExpiredStagedFiles(context: Context, maxAgeMs: Long = 24L * 3600L * 1000L) {
        try {
            val stagingDir = File(context.filesDir, STAGING_DIR_NAME)
            if (!stagingDir.exists()) return
            val cutoff = System.currentTimeMillis() - maxAgeMs
            stagingDir.listFiles()?.forEach { file ->
                if (file.isFile && file.lastModified() < cutoff) {
                    file.delete()
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun buildUniqueTargetFile(dir: File, desiredName: String): File {
        var candidate = File(dir, desiredName)
        if (!candidate.exists()) return candidate
        val base = desiredName.substringBeforeLast('.')
        val ext = desiredName.substringAfterLast('.', "")
        var idx = 1
        while (candidate.exists()) {
            val suffixName = if (ext.isNotEmpty()) "${base}_$idx.$ext" else "${base}_$idx"
            candidate = File(dir, suffixName)
            idx++
        }
        return candidate
    }

    private fun hasEnoughStorage(dir: File, requiredBytes: Long): Boolean {
        return try {
            val checkDir = if (dir.exists()) dir else dir.parentFile ?: dir
            val usable = checkDir.usableSpace
            if (usable > 0L) {
                usable >= requiredBytes
            } else {
                val statBytes = StatFs(checkDir.absolutePath).availableBytes
                if (statBytes > 0L) statBytes >= requiredBytes else true
            }
        } catch (_: Exception) {
            true
        }
    }

    private fun readHeaderBytes(file: File, maxBytes: Int): ByteArray {
        return try {
            FileInputStream(file).use { input ->
                val buf = ByteArray(maxBytes)
                val read = input.read(buf)
                if (read <= 0) ByteArray(0) else buf.copyOf(read)
            }
        } catch (_: Exception) {
            ByteArray(0)
        }
    }

    private fun isAvifHeader(header: ByteArray): Boolean {
        if (header.size < 12) return false
        val ftyp = header[4] == 'f'.code.toByte() &&
            header[5] == 't'.code.toByte() &&
            header[6] == 'y'.code.toByte() &&
            header[7] == 'p'.code.toByte()
        if (!ftyp) return false
        val brand = String(header, 8, 4, Charsets.US_ASCII)
        return brand == "avif" || brand == "avis"
    }

    private fun isRasterImageHeader(header: ByteArray): Boolean {
        if (header.size < 4) return false
        // JPEG: FF D8 FF
        if (header[0] == 0xFF.toByte() && header[1] == 0xD8.toByte() && header[2] == 0xFF.toByte()) {
            return true
        }
        // PNG: 89 50 4E 47
        if (header[0] == 0x89.toByte() && header[1] == 0x50.toByte() && header[2] == 0x4E.toByte() && header[3] == 0x47.toByte()) {
            return true
        }
        // GIF: GIF8
        if (header[0] == 'G'.code.toByte() && header[1] == 'I'.code.toByte() && header[2] == 'F'.code.toByte() && header[3] == '8'.code.toByte()) {
            return true
        }
        // BMP: BM
        if (header[0] == 'B'.code.toByte() && header[1] == 'M'.code.toByte()) {
            return true
        }
        // WEBP: RIFF....WEBP
        if (header.size >= 12 &&
            header[0] == 'R'.code.toByte() && header[1] == 'I'.code.toByte() && header[2] == 'F'.code.toByte() && header[3] == 'F'.code.toByte() &&
            header[8] == 'W'.code.toByte() && header[9] == 'E'.code.toByte() && header[10] == 'B'.code.toByte() && header[11] == 'P'.code.toByte()
        ) {
            return true
        }
        return false
    }
}
