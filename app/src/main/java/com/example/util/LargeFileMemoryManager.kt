package com.example.util

import android.content.Context
import android.net.Uri
import com.example.PdfApplication
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * System-Wide Large-File Memory & Storage Architecture.
 *
 * Designed to support 1 GB to 2 GB file operations across all PDF Tool features:
 * 1. Bounded Heap RAM: Offloads heavy object trees and stream buffers to disk scratch files.
 * 2. Pre-flight Storage Checks: Prevents disk exhaustion on massive operations.
 * 3. 64-bit Long arithmetic: Eliminates integer overflow risks on multi-gigabyte files.
 * 4. Incremental / Streaming processing: Never loads all source documents or pages into RAM simultaneously.
 * 5. Prompt Resource Disposal: Closes and deletes scratch buffers and file handles immediately.
 */
object LargeFileMemoryManager {

    private const val DEFAULT_MAIN_MEMORY_MAX_BYTES = 32L * 1024L * 1024L // 32 MB max in RAM heap
    private const val BUFFER_SIZE = 64 * 1024 // 64 KB stream buffer
    private const val SAFETY_MARGIN_BYTES = 50L * 1024L * 1024L // 50 MB safety margin

    /**
     * Dedicated app-private scratch directory for PDFBox disk-backed paging.
     */
    fun getScratchDirectory(context: Context): File {
        val dir = File(context.cacheDir, "pdf_scratch_buffers")
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    fun getScratchBufferDir(context: Context): File = getScratchDirectory(context)

    /**
     * Configures PDFBox MemoryUsageSetting to use bounded RAM (32 MB) and overflow to disk.
     */
    fun getMemoryUsageSetting(context: Context, maxMainMemoryBytes: Long = DEFAULT_MAIN_MEMORY_MAX_BYTES): MemoryUsageSetting {
        PdfApplication.ensurePdfBoxInitialized(context)
        val scratchDir = getScratchDirectory(context)
        return try {
            MemoryUsageSetting.setupMixed(maxMainMemoryBytes).setTempDir(scratchDir)
        } catch (_: Exception) {
            MemoryUsageSetting.setupTempFileOnly().setTempDir(scratchDir)
        }
    }

    /**
     * Pure disk-backed memory setting with zero heap buffering for massive multi-gigabyte files.
     */
    fun getDiskOnlyMemorySetting(context: Context): MemoryUsageSetting {
        PdfApplication.ensurePdfBoxInitialized(context)
        val scratchDir = getScratchDirectory(context)
        return MemoryUsageSetting.setupTempFileOnly().setTempDir(scratchDir)
    }

    /**
     * Ensures sufficient storage space exists before executing large operations.
     */
    fun checkStorageAvailable(context: Context, targetDir: File, estimatedRequiredBytes: Long) {
        val dir = if (targetDir.exists()) targetDir else targetDir.parentFile ?: context.cacheDir
        val usable = dir.usableSpace
        val required = estimatedRequiredBytes + SAFETY_MARGIN_BYTES

        if (usable > 0 && usable < required) {
            throw IOException(
                "Insufficient storage space: Operation requires approximately ${FileUtils.formatFileSize(required)}, " +
                        "but only ${FileUtils.formatFileSize(usable)} is available. Please free up storage and try again."
            )
        }
    }

    /**
     * Loads a PDDocument using bounded disk-backed memory.
     */
    fun loadDocumentSafely(context: Context, file: File, password: String? = null): PDDocument {
        PdfApplication.ensurePdfBoxInitialized(context)

        val memSetting = getMemoryUsageSetting(context)
        return if (!password.isNullOrEmpty()) {
            PDDocument.load(file, password, memSetting)
        } else {
            PDDocument.load(file, memSetting)
        }
    }

    /**
     * Safely opens a PDF document from a content URI or file URI with disk-backed scratch buffers.
     * If a temporary file was created to bridge scoped storage, it is returned in the second pair element.
     */
    fun loadDocumentFromUriSafely(
        context: Context,
        uri: Uri,
        password: String? = null,
        tempFilesTracker: MutableList<File>? = null
    ): Pair<PDDocument, File?> {
        PdfApplication.ensurePdfBoxInitialized(context)

        val memSetting = getMemoryUsageSetting(context)

        // Check if URI is directly a local file
        if (uri.scheme == "file" && uri.path != null) {
            val f = File(uri.path!!)
            if (f.exists() && f.canRead()) {
                val doc = if (!password.isNullOrEmpty()) {
                    PDDocument.load(f, password, memSetting)
                } else {
                    PDDocument.load(f, memSetting)
                }
                return Pair(doc, null)
            }
        }

        // Stream from content resolver to a disk-backed temp file
        val tempFile = FileUtils.createTempFile(context, "stream_src_", ".pdf")
        tempFilesTracker?.add(tempFile)

        val inputStream = context.contentResolver.openInputStream(uri)
            ?: throw IOException("Unable to open stream from URI: $uri")

        inputStream.use { input ->
            FileOutputStream(tempFile).use { output ->
                copyStream(input, output)
            }
        }

        val doc = if (!password.isNullOrEmpty()) {
            PDDocument.load(tempFile, password, memSetting)
        } else {
            PDDocument.load(tempFile, memSetting)
        }

        return Pair(doc, tempFile)
    }

    /**
     * High-speed buffered stream copy with 64-bit progress tracking.
     */
    fun copyStream(
        input: InputStream,
        output: OutputStream,
        bufferSize: Int = BUFFER_SIZE,
        onProgress: ((bytesCopied: Long) -> Unit)? = null
    ): Long {
        val buffer = ByteArray(bufferSize)
        val inBuffered = if (input is BufferedInputStream) input else BufferedInputStream(input, bufferSize)
        val outBuffered = if (output is BufferedOutputStream) output else BufferedOutputStream(output, bufferSize)

        var totalCopied: Long = 0L
        var bytesRead: Int

        while (inBuffered.read(buffer).also { bytesRead = it } != -1) {
            outBuffered.write(buffer, 0, bytesRead)
            totalCopied += bytesRead.toLong()
            onProgress?.invoke(totalCopied)
        }
        outBuffered.flush()
        return totalCopied
    }

    /**
     * Cleans up all orphaned scratch files in the scratch directory.
     */
    fun cleanupScratchBuffers(context: Context) {
        try {
            val dir = getScratchDirectory(context)
            val files = dir.listFiles()
            if (files != null) {
                for (f in files) {
                    try {
                        f.delete()
                    } catch (_: Exception) {}
                }
            }
        } catch (_: Exception) {}
    }
}
