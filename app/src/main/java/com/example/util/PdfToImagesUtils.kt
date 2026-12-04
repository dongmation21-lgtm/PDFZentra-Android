package com.example.util

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.MediaStore
import com.example.model.ExtractedPdfImageResult
import com.example.model.PdfToImagesFormat
import com.example.model.PdfToImagesMode
import com.example.model.PdfToImagesSettings
import com.example.model.PdfToImagesSourceInfo
import com.example.model.PdfToImagesSummary
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.contentstream.PDFStreamEngine
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImage
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDInlineImage
import com.tom_roush.pdfbox.pdmodel.graphics.pattern.PDTilingPattern
import com.tom_roush.pdfbox.rendering.ImageType
import com.tom_roush.pdfbox.rendering.PDFRenderer
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Collections
import java.util.Date
import java.util.IdentityHashMap
import java.util.Locale
import java.util.concurrent.CancellationException
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

object PdfToImagesUtils {

    private const val STREAM_BUFFER_SIZE = 64 * 1024
    private const val MAX_SINGLE_PAGE_PIXELS = 16_000_000L // ~64 MB max ARGB_8888 single page frame
    private const val MAX_SINGLE_EDGE_PX = 6000

    fun createSessionOutputDir(context: Context, sourceName: String): File {
        val root = File(context.filesDir, "pdf_to_images_outputs")
        root.mkdirs()
        val cleanBase = sanitizeBaseName(sourceName).take(40)
        val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
        val sessionDir = File(root, "${cleanBase}_$ts")
        sessionDir.mkdirs()
        return sessionDir
    }

    fun sanitizeBaseName(fileName: String): String {
        val withoutExt = fileName.substringBeforeLast('.', fileName)
        val cleaned = withoutExt.trim()
            .replace(Regex("[\\\\/:*?\"<>|\\x00\\s]+"), "_")
            .replace(Regex("_+"), "_")
            .trim('_')
        return cleaned.ifBlank { "PDFZentra_Document" }
    }

    /**
     * Inspects a PDF URI using zero-copy file descriptors when possible and disk-paged PDFBox fallback.
     * Supports 1–2 GB PDFs without loading them into heap.
     */
    fun inspectPdfSource(
        context: Context,
        uri: Uri,
        password: String? = null
    ): PdfToImagesSourceInfo {
        initPdfBox(context)
        val meta = FileUtils.getFileMeta(context, uri)
        val displayName = meta.name.ifBlank { "Selected_Document.pdf" }

        // 1. Try fast, zero-copy PdfRenderer inspection if no password required yet
        if (password.isNullOrEmpty()) {
            try {
                openSeekablePfd(context, uri)?.use { pfd ->
                    val renderer = PdfRenderer(pfd)
                    val count = renderer.pageCount
                    renderer.close()
                    if (count > 0) {
                        return PdfToImagesSourceInfo(
                            uri = uri,
                            name = displayName,
                            sizeBytes = meta.sizeBytes,
                            pageCount = count,
                            isEncrypted = false
                        )
                    }
                }
            } catch (sec: SecurityException) {
                return PdfToImagesSourceInfo(
                    uri = uri,
                    name = displayName,
                    sizeBytes = meta.sizeBytes,
                    pageCount = 0,
                    isEncrypted = true
                )
            } catch (_: Throwable) {
                // Fall through to disk-paged PDFBox inspection
            }
        }

        // 2. Fallback to disk-backed PDFBox stream/file load
        val tempTracker = mutableListOf<File>()
        try {
            val doc = loadDocumentDiskBacked(context, uri, password, tempTracker)
            try {
                if (doc.isEncrypted && password.isNullOrEmpty()) {
                    // PDFBox may open owner-encrypted PDFs without user password; still readable!
                }
                val pages = doc.numberOfPages
                if (pages <= 0) {
                    throw IOException("This PDF document has 0 readable pages.")
                }
                return PdfToImagesSourceInfo(
                    uri = uri,
                    name = displayName,
                    sizeBytes = meta.sizeBytes,
                    pageCount = pages,
                    isEncrypted = false
                )
            } finally {
                try { doc.close() } catch (_: Exception) {}
            }
        } catch (e: Exception) {
            if (isPasswordError(e)) {
                if (!password.isNullOrEmpty()) {
                    throw SecurityException("Incorrect PDF password. Please check and try again.")
                }
                return PdfToImagesSourceInfo(
                    uri = uri,
                    name = displayName,
                    sizeBytes = meta.sizeBytes,
                    pageCount = 0,
                    isEncrypted = true
                )
            }
            throw IOException("Unable to read PDF file: ${e.message ?: "Corrupted or unsupported PDF"}", e)
        } finally {
            tempTracker.forEach { it.delete() }
            LargeFileMemoryManager.cleanupScratchBuffers(context)
        }
    }

    /**
     * Mode A: Original Image Extraction.
     * Inspects embedded PDF image objects (XObjects across pages, nested Form XObjects, Tiling Patterns,
     * and inline images) and extracts original raster data directly without full-page rendering.
     * Raw RGB/Gray JPEG (DCTDecode) streams are copied byte-for-byte without decoding or recompression.
     */
    fun extractOriginalImages(
        context: Context,
        sourceUri: Uri,
        sourceName: String,
        outputDir: File,
        settings: PdfToImagesSettings,
        onProgress: (currentPage: Int, totalPages: Int, status: String) -> Unit = { _, _, _ -> },
        isCancelled: () -> Boolean = { false }
    ): PdfToImagesSummary {
        initPdfBox(context)
        val startMs = System.currentTimeMillis()
        outputDir.mkdirs()

        val meta = FileUtils.getFileMeta(context, sourceUri)
        val estimatedSpace = min(max(meta.sizeBytes / 2L, 10L * 1024L * 1024L), 150L * 1024L * 1024L)
        LargeFileMemoryManager.checkStorageAvailable(context, outputDir, estimatedSpace)

        val tempTracker = mutableListOf<File>()
        val results = mutableListOf<ExtractedPdfImageResult>()
        val seenStreams = Collections.newSetFromMap(IdentityHashMap<COSStream, Boolean>())
        var skippedUnsupported = 0
        var savedCustomCount = 0
        var totalOutputBytes = 0L
        var totalPages = 0
        var processedPages = 0

        var doc: PDDocument? = null
        try {
            onProgress(0, 1, "Opening PDF with disk-backed streaming...")
            doc = loadDocumentDiskBacked(
                context = context,
                uri = sourceUri,
                password = settings.password.ifBlank { null },
                tempFilesTracker = tempTracker
            )

            totalPages = doc.numberOfPages
            if (totalPages <= 0) {
                throw IOException("PDF contains no pages to inspect.")
            }

            val baseName = sanitizeBaseName(sourceName)

            for (pageIndex in 0 until totalPages) {
                if (isCancelled()) throw CancellationException("Image extraction cancelled by user.")

                val pageNum = pageIndex + 1
                processedPages = pageNum
                onProgress(pageNum, totalPages, "Inspecting page $pageNum of $totalPages for embedded images...")

                val page = doc.getPage(pageIndex)
                var pageImageCounter = 0

                // 1. Traverse PDResources recursively (Images, nested Form XObjects, Tiling Patterns)
                val xObjects = mutableListOf<PDImageXObject>()
                collectImageXObjects(page.resources, seenStreams, xObjects, mutableSetOf())

                for (imgObj in xObjects) {
                    if (isCancelled()) throw CancellationException("Image extraction cancelled by user.")
                    pageImageCounter++
                    val extracted = writeExtractedImageXObject(
                        image = imgObj,
                        outputDir = outputDir,
                        filePrefix = "${baseName}_img_p${String.format(Locale.US, "%03d", pageNum)}_${pageImageCounter}",
                        pageNumber = pageNum
                    )
                    if (extracted != null) {
                        results.add(extracted)
                        totalOutputBytes += extracted.sizeBytes
                        if (settings.customFolderUri != null) {
                            if (copyFileToSafTree(context, settings.customFolderUri, extracted.file, extracted.mimeType) != null) {
                                savedCustomCount++
                            }
                        }
                    } else {
                        skippedUnsupported++
                    }
                }

                // 2. Also inspect inline images inside the page content stream (BI ... ID ... EI)
                val inlineImages = collectInlineImages(page)
                for (inlineImg in inlineImages) {
                    if (isCancelled()) throw CancellationException("Image extraction cancelled by user.")
                    pageImageCounter++
                    val extracted = writeLosslessPngFromPdImage(
                        image = inlineImg,
                        outputDir = outputDir,
                        filePrefix = "${baseName}_inline_p${String.format(Locale.US, "%03d", pageNum)}_${pageImageCounter}",
                        pageNumber = pageNum,
                        filterTag = "Inline Image (Lossless PNG)"
                    )
                    if (extracted != null) {
                        results.add(extracted)
                        totalOutputBytes += extracted.sizeBytes
                        if (settings.customFolderUri != null) {
                            if (copyFileToSafTree(context, settings.customFolderUri, extracted.file, extracted.mimeType) != null) {
                                savedCustomCount++
                            }
                        }
                    } else {
                        skippedUnsupported++
                    }
                }

                if (pageIndex % 25 == 24) {
                    System.gc()
                }
            }

            val elapsedMs = max(1L, System.currentTimeMillis() - startMs)
            val warning = when {
                results.isEmpty() && skippedUnsupported > 0 ->
                    "Found $skippedUnsupported image object(s), but none used a readable raster encoding. Try Full Page to Images mode to render the document visually."
                results.isEmpty() ->
                    "No embedded raster images were found in this PDF (this document likely contains vector text or graphics only). Switch to 'Full Page to Images' mode to convert pages into images."
                skippedUnsupported > 0 ->
                    "$skippedUnsupported embedded image(s) used an unsupported color/compression format and were skipped."
                else -> null
            }

            return PdfToImagesSummary(
                mode = PdfToImagesMode.EXTRACT_ORIGINAL_IMAGES,
                sourceName = sourceName,
                sourcePageCount = totalPages,
                processedPagesCount = processedPages,
                outputCount = results.size,
                totalOutputBytes = totalOutputBytes,
                elapsedMs = elapsedMs,
                outputDirectory = outputDir,
                customFolderUri = settings.customFolderUri,
                customFolderLabel = settings.customFolderLabel,
                savedToCustomFolderCount = savedCustomCount,
                skippedUnsupportedCount = skippedUnsupported,
                warningNote = warning,
                images = results
            )
        } catch (ce: CancellationException) {
            cleanupCreatedResults(results)
            throw ce
        } catch (e: Exception) {
            if (results.isEmpty()) {
                cleanupCreatedResults(results)
            }
            if (isPasswordError(e)) {
                throw SecurityException("This PDF is password-protected. Please enter the correct password.")
            }
            throw e
        } finally {
            try { doc?.close() } catch (_: Exception) {}
            tempTracker.forEach { it.delete() }
            LargeFileMemoryManager.cleanupScratchBuffers(context)
        }
    }

    /**
     * Mode B: Full Page to Images.
     * Converts every complete PDF page into JPG, JPEG, or lossless PNG while preserving exact page
     * aspect ratios, text, vector graphics, images, and backgrounds without cropping or distortion.
     * Processes incrementally page-by-page using disk storage to support 1–2 GB documents.
     */
    fun convertFullPagesToImages(
        context: Context,
        sourceUri: Uri,
        sourceName: String,
        outputDir: File,
        settings: PdfToImagesSettings,
        onProgress: (currentPage: Int, totalPages: Int, status: String) -> Unit = { _, _, _ -> },
        isCancelled: () -> Boolean = { false },
        forcePdfBoxRenderer: Boolean = false
    ): PdfToImagesSummary {
        initPdfBox(context)
        val startMs = System.currentTimeMillis()
        outputDir.mkdirs()

        val meta = FileUtils.getFileMeta(context, sourceUri)
        val estSpace = max(25L * 1024L * 1024L, min(meta.sizeBytes / 2L, 200L * 1024L * 1024L))
        LargeFileMemoryManager.checkStorageAvailable(context, outputDir, estSpace)

        val tempTracker = mutableListOf<File>()
        val results = mutableListOf<ExtractedPdfImageResult>()
        val baseName = sanitizeBaseName(sourceName)

        var pfd: ParcelFileDescriptor? = null
        var nativeRenderer: PdfRenderer? = null
        var pdfBoxDoc: PDDocument? = null
        var pdfBoxRenderer: PDFRenderer? = null
        var savedCustomCount = 0
        var totalOutputBytes = 0L
        var totalPages = 0
        var processedPages = 0

        try {
            onProgress(0, 1, "Initializing page renderer...")

            var useNative = !forcePdfBoxRenderer
            if (useNative) {
                try {
                    pfd = openSeekablePfd(context, sourceUri)
                    if (pfd != null) {
                        nativeRenderer = PdfRenderer(pfd)
                    } else {
                        val tempCopy = FileUtils.createTempFile(context, "p2i_src_", ".pdf")
                        tempTracker.add(tempCopy)
                        FileUtils.copyToTempFile(context, sourceUri, tempCopy)
                        pfd = ParcelFileDescriptor.open(tempCopy, ParcelFileDescriptor.MODE_READ_ONLY)
                        nativeRenderer = PdfRenderer(pfd)
                    }
                } catch (sec: SecurityException) {
                    try { nativeRenderer?.close() } catch (_: Exception) {}
                    try { pfd?.close() } catch (_: Exception) {}
                    nativeRenderer = null
                    pfd = null

                    val pw = settings.password
                    if (pw.isBlank()) {
                        throw SecurityException("This PDF is password-protected. Please enter the password to render pages.")
                    }
                    // Decrypt once to disk-backed scratch file so native PdfRenderer can render encrypted PDFs
                    val decryptedTemp = FileUtils.createTempFile(context, "p2i_dec_", ".pdf")
                    tempTracker.add(decryptedTemp)
                    val loaded = loadDocumentDiskBacked(context, sourceUri, pw, tempTracker)
                    try {
                        loaded.isAllSecurityToBeRemoved = true
                        loaded.save(decryptedTemp)
                    } finally {
                        try { loaded.close() } catch (_: Exception) {}
                    }
                    pfd = ParcelFileDescriptor.open(decryptedTemp, ParcelFileDescriptor.MODE_READ_ONLY)
                    nativeRenderer = PdfRenderer(pfd)
                } catch (_: Throwable) {
                    try { nativeRenderer?.close() } catch (_: Exception) {}
                    try { pfd?.close() } catch (_: Exception) {}
                    nativeRenderer = null
                    pfd = null
                    useNative = false
                }
            }

            if (nativeRenderer != null) {
                totalPages = nativeRenderer.pageCount
            } else {
                pdfBoxDoc = loadDocumentDiskBacked(
                    context = context,
                    uri = sourceUri,
                    password = settings.password.ifBlank { null },
                    tempFilesTracker = tempTracker
                )
                pdfBoxRenderer = PDFRenderer(pdfBoxDoc)
                totalPages = pdfBoxDoc.numberOfPages
            }

            if (totalPages <= 0) {
                throw IOException("PDF contains 0 readable pages.")
            }

            for (pageIndex in 0 until totalPages) {
                if (isCancelled()) throw CancellationException("Conversion cancelled by user.")

                val pageNum = pageIndex + 1
                processedPages = pageNum
                onProgress(
                    pageNum,
                    totalPages,
                    "Rendering page $pageNum of $totalPages (${settings.resolution.label}, ${settings.format.extension.uppercase()})..."
                )

                var pageBitmap: Bitmap? = null
                try {
                    pageBitmap = if (nativeRenderer != null) {
                        val page = nativeRenderer.openPage(pageIndex)
                        try {
                            val (targetW, targetH) = computeAspectPreservingDimensions(
                                widthPt = page.width.toFloat(),
                                heightPt = page.height.toFloat(),
                                targetDpi = settings.resolution.dpi
                            )
                            val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                            Canvas(bmp).drawColor(Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                            bmp
                        } finally {
                            try { page.close() } catch (_: Exception) {}
                        }
                    } else {
                        val doc = pdfBoxDoc!!
                        val renderer = pdfBoxRenderer!!
                        val pdPage = doc.getPage(pageIndex)
                        val box = pdPage.cropBox ?: pdPage.mediaBox
                        val wPt = max(1f, box?.width ?: 595f)
                        val hPt = max(1f, box?.height ?: 842f)
                        val (_, _) = computeAspectPreservingDimensions(wPt, hPt, settings.resolution.dpi)
                        val maxSafeDpi = computeSafeDpiForPage(wPt, hPt, settings.resolution.dpi.toFloat())
                        val rendered = renderer.renderImageWithDPI(pageIndex, maxSafeDpi, ImageType.RGB)
                        rendered
                    }

                    if (isCancelled()) {
                        pageBitmap.recycle()
                        throw CancellationException("Conversion cancelled by user.")
                    }

                    val ext = settings.format.extension
                    val padded = String.format(Locale.US, "%04d", pageNum)
                    val outFile = File(outputDir, "${baseName}_page_$padded.$ext")
                    val partFile = File(outputDir, "${outFile.name}.part_${System.currentTimeMillis()}")

                    val compressFormat = when (settings.format) {
                        PdfToImagesFormat.PNG -> Bitmap.CompressFormat.PNG
                        PdfToImagesFormat.JPG, PdfToImagesFormat.JPEG -> Bitmap.CompressFormat.JPEG
                    }
                    val encodeQuality = if (settings.format == PdfToImagesFormat.PNG) 100 else settings.jpegQuality.coerceIn(85, 100)

                    BufferedOutputStream(FileOutputStream(partFile), STREAM_BUFFER_SIZE).use { out ->
                        if (!pageBitmap.compress(compressFormat, encodeQuality, out)) {
                            throw IOException("Failed to encode page $pageNum as ${settings.format.label}")
                        }
                        out.flush()
                    }

                    if (outFile.exists()) outFile.delete()
                    if (!partFile.renameTo(outFile)) {
                        partFile.copyTo(outFile, overwrite = true)
                        partFile.delete()
                    }

                    val outW = pageBitmap.width
                    val outH = pageBitmap.height
                    pageBitmap.recycle()
                    pageBitmap = null

                    val fileSize = outFile.length()
                    totalOutputBytes += fileSize

                    val item = ExtractedPdfImageResult(
                        file = outFile,
                        fileName = outFile.name,
                        pageNumber = pageNum,
                        width = outW,
                        height = outH,
                        sizeBytes = fileSize,
                        mimeType = settings.format.mimeType,
                        formatLabel = if (settings.format == PdfToImagesFormat.PNG) {
                            "Full Page PNG (Lossless)"
                        } else {
                            "Full Page ${settings.format.label} (${encodeQuality}%)"
                        },
                        isExtractedEmbedded = false,
                        originalFilter = "Page Render (${settings.resolution.label})"
                    )
                    results.add(item)

                    if (settings.customFolderUri != null) {
                        if (copyFileToSafTree(context, settings.customFolderUri, outFile, item.mimeType) != null) {
                            savedCustomCount++
                        }
                    }

                    if (pageIndex % 20 == 19) {
                        System.gc()
                    }
                } catch (e: OutOfMemoryError) {
                    pageBitmap?.recycle()
                    throw IOException("Device memory limit reached on page $pageNum. Try a lower DPI preset (e.g., 150 DPI).", e)
                } finally {
                    pageBitmap?.recycle()
                }
            }

            val elapsedMs = max(1L, System.currentTimeMillis() - startMs)
            return PdfToImagesSummary(
                mode = PdfToImagesMode.FULL_PAGE_TO_IMAGES,
                sourceName = sourceName,
                sourcePageCount = totalPages,
                processedPagesCount = processedPages,
                outputCount = results.size,
                totalOutputBytes = totalOutputBytes,
                elapsedMs = elapsedMs,
                outputDirectory = outputDir,
                customFolderUri = settings.customFolderUri,
                customFolderLabel = settings.customFolderLabel,
                savedToCustomFolderCount = savedCustomCount,
                skippedUnsupportedCount = 0,
                warningNote = null,
                images = results
            )
        } catch (ce: CancellationException) {
            cleanupCreatedResults(results)
            throw ce
        } catch (e: Exception) {
            if (isPasswordError(e)) {
                cleanupCreatedResults(results)
                throw SecurityException("This PDF requires a valid password to open.")
            }
            throw e
        } finally {
            try { nativeRenderer?.close() } catch (_: Exception) {}
            try { pfd?.close() } catch (_: Exception) {}
            try { pdfBoxDoc?.close() } catch (_: Exception) {}
            tempTracker.forEach { it.delete() }
            LargeFileMemoryManager.cleanupScratchBuffers(context)
        }
    }

    /**
     * Streams all generated images into a single ZIP archive on disk using bounded 64 KB buffers.
     */
    fun exportImagesAsZip(
        context: Context,
        images: List<ExtractedPdfImageResult>,
        destZipFile: File,
        onProgress: (Int, Int, String) -> Unit = { _, _, _ -> },
        isCancelled: () -> Boolean = { false }
    ): File {
        if (images.isEmpty()) {
            throw IllegalArgumentException("No images available to archive.")
        }
        val validImages = images.filter { it.file.exists() && it.file.length() > 0L }
        if (validImages.isEmpty()) {
            throw IOException("Output image files are missing from disk.")
        }

        val totalBytes = validImages.sumOf { it.sizeBytes }
        val targetDir = destZipFile.parentFile ?: context.filesDir
        targetDir.mkdirs()
        LargeFileMemoryManager.checkStorageAvailable(context, targetDir, totalBytes + 16L * 1024L * 1024L)

        val tempZip = File(targetDir, "${destZipFile.name}.part_${System.currentTimeMillis()}")
        val buffer = ByteArray(STREAM_BUFFER_SIZE)
        val usedNames = mutableSetOf<String>()

        try {
            ZipOutputStream(BufferedOutputStream(FileOutputStream(tempZip), STREAM_BUFFER_SIZE)).use { zos ->
                // JPEG and PNG are already compressed; fast level avoids CPU bottleneck on huge batches
                zos.setLevel(Deflater.BEST_SPEED)

                for (i in validImages.indices) {
                    if (isCancelled()) throw CancellationException("ZIP creation cancelled.")
                    val item = validImages[i]
                    onProgress(i + 1, validImages.size, "Archiving ${item.fileName}...")

                    var entryName = item.fileName
                    var suffix = 1
                    while (!usedNames.add(entryName)) {
                        val base = item.fileName.substringBeforeLast('.')
                        val ext = item.fileName.substringAfterLast('.', "png")
                        entryName = "${base}_$suffix.$ext"
                        suffix++
                    }

                    zos.putNextEntry(ZipEntry(entryName))
                    BufferedInputStream(FileInputStream(item.file), STREAM_BUFFER_SIZE).use { input ->
                        var read: Int
                        while (input.read(buffer).also { read = it } != -1) {
                            if (isCancelled()) throw CancellationException("ZIP creation cancelled.")
                            zos.write(buffer, 0, read)
                        }
                    }
                    zos.closeEntry()
                }
                zos.flush()
            }

            if (destZipFile.exists()) destZipFile.delete()
            if (!tempZip.renameTo(destZipFile)) {
                tempZip.copyTo(destZipFile, overwrite = true)
                tempZip.delete()
            }
            if (!destZipFile.exists() || destZipFile.length() <= 0L) {
                throw IOException("Generated ZIP archive is empty.")
            }
            return destZipFile
        } catch (e: Exception) {
            tempZip.delete()
            throw e
        }
    }

    /**
     * Zero-permission save of an individual image to Pictures/PDFZentra via MediaStore (API 29+).
     */
    fun saveImageToGallery(
        context: Context,
        imageFile: File,
        mimeType: String,
        displayName: String = imageFile.name
    ): Uri? {
        if (!imageFile.exists() || imageFile.length() <= 0L) return null
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                    put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/PDFZentra")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
                resolver.openOutputStream(uri)?.use { out ->
                    BufferedInputStream(FileInputStream(imageFile), STREAM_BUFFER_SIZE).use { input ->
                        input.copyTo(out, STREAM_BUFFER_SIZE)
                    }
                } ?: return null

                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                uri
            } else {
                val targetDir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                    "PDFZentra"
                )
                targetDir.mkdirs()
                val dest = uniqueFileInDir(targetDir, displayName)
                FileInputStream(imageFile).use { input ->
                    FileOutputStream(dest).use { output ->
                        input.copyTo(output, STREAM_BUFFER_SIZE)
                    }
                }
                Uri.fromFile(dest)
            }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    /**
     * Copies a generated file into a user-selected Storage Access Framework directory URI.
     */
    fun copyFileToSafTree(
        context: Context,
        treeUri: Uri,
        sourceFile: File,
        mimeType: String
    ): Uri? {
        if (!sourceFile.exists() || sourceFile.length() <= 0L) return null
        return try {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            val createdUri = DocumentsContract.createDocument(
                context.contentResolver,
                parentDocUri,
                mimeType,
                sourceFile.name
            ) ?: return null

            context.contentResolver.openOutputStream(createdUri)?.use { out ->
                BufferedInputStream(FileInputStream(sourceFile), STREAM_BUFFER_SIZE).use { input ->
                    input.copyTo(out, STREAM_BUFFER_SIZE)
                }
            } ?: return null
            createdUri
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Builds a share Intent for one or multiple extracted/rendered images via FileProvider.
     */
    fun buildShareImagesIntent(context: Context, images: List<ExtractedPdfImageResult>): Intent? {
        val valid = images.filter { it.file.exists() && it.file.length() > 0L }
        if (valid.isEmpty()) return null

        val authority = "${context.packageName}.fileprovider"
        if (valid.size == 1) {
            val single = valid.first()
            return FileUtils.getShareIntent(context, single.file, single.mimeType)
        }

        val uris = ArrayList<Uri>(valid.size)
        for (item in valid) {
            val uri = androidx.core.content.FileProvider.getUriForFile(context, authority, item.file)
            uris.add(uri)
        }
        val commonMime = if (valid.all { it.mimeType == valid.first().mimeType }) {
            valid.first().mimeType
        } else {
            "image/*"
        }
        return Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = commonMime
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    /**
     * Computes exact aspect-preserving output pixel dimensions for a PDF page at target DPI,
     * safely bounded for high-DPI poster-sized pages to avoid OutOfMemoryError.
     */
    fun computeAspectPreservingDimensions(
        widthPt: Float,
        heightPt: Float,
        targetDpi: Int
    ): Pair<Int, Int> {
        val safeW = max(1f, widthPt)
        val safeH = max(1f, heightPt)
        val scale = targetDpi.toFloat() / 72f
        var w = max(1f, safeW * scale)
        var h = max(1f, safeH * scale)

        val maxDim = max(w, h)
        if (maxDim > MAX_SINGLE_EDGE_PX) {
            val factor = MAX_SINGLE_EDGE_PX.toFloat() / maxDim
            w *= factor
            h *= factor
        }

        val totalPixels = w.toDouble() * h.toDouble()
        if (totalPixels > MAX_SINGLE_PAGE_PIXELS.toDouble()) {
            val factor = sqrt(MAX_SINGLE_PAGE_PIXELS.toDouble() / totalPixels).toFloat()
            w *= factor
            h *= factor
        }

        return Pair(max(1, w.roundToInt()), max(1, h.roundToInt()))
    }

    private fun computeSafeDpiForPage(widthPt: Float, heightPt: Float, desiredDpi: Float): Float {
        val (targetW, _) = computeAspectPreservingDimensions(widthPt, heightPt, desiredDpi.roundToInt())
        return (targetW.toFloat() * 72f) / max(1f, widthPt)
    }

    private fun collectImageXObjects(
        resources: PDResources?,
        seenStreams: MutableSet<COSStream>,
        outImages: MutableList<PDImageXObject>,
        visitedResources: MutableSet<PDResources>
    ) {
        if (resources == null || !visitedResources.add(resources)) return

        try {
            for (name in resources.xObjectNames) {
                try {
                    val xObj = resources.getXObject(name)
                    when (xObj) {
                        is PDImageXObject -> {
                            val cosStream = xObj.cosObject
                            if (seenStreams.add(cosStream)) {
                                outImages.add(xObj)
                            }
                        }
                        is PDFormXObject -> {
                            collectImageXObjects(xObj.resources, seenStreams, outImages, visitedResources)
                        }
                    }
                } catch (_: Exception) {
                    // Continue inspecting other objects if one XObject is malformed
                }
            }
        } catch (_: Exception) {}

        try {
            for (patName in resources.patternNames) {
                try {
                    val pattern = resources.getPattern(patName)
                    if (pattern is PDTilingPattern) {
                        collectImageXObjects(pattern.resources, seenStreams, outImages, visitedResources)
                    }
                } catch (_: Exception) {}
            }
        } catch (_: Exception) {}
    }

    private fun collectInlineImages(page: PDPage): List<PDInlineImage> {
        val found = mutableListOf<PDInlineImage>()
        try {
            val engine = object : PDFStreamEngine() {
                override fun processOperator(operator: Operator, operands: MutableList<COSBase>?) {
                    if (operator.name == "ID") {
                        try {
                            val inline = PDInlineImage(operator.imageParameters, operator.imageData, resources)
                            if (inline.width > 1 && inline.height > 1) {
                                found.add(inline)
                            }
                        } catch (_: Exception) {}
                    } else {
                        super.processOperator(operator, operands)
                    }
                }
            }
            engine.processPage(page)
        } catch (_: Exception) {
            // Content stream parsing error should not fail XObject extraction
        }
        return found
    }

    private fun writeExtractedImageXObject(
        image: PDImageXObject,
        outputDir: File,
        filePrefix: String,
        pageNumber: Int
    ): ExtractedPdfImageResult? {
        // Check if this embedded object is a pure JPEG (DCTDecode) safe to extract directly byte-for-byte
        if (canExtractRawJpegDirectly(image)) {
            val rawJpg = tryExtractRawJpegStream(image, outputDir, filePrefix, pageNumber)
            if (rawJpg != null) return rawJpg
        }

        // Otherwise decode ONLY this individual embedded image object at full native dimensions and save lossless PNG
        val filterDesc = resolveFilterDescription(image)
        return writeLosslessPngFromPdImage(
            image = image,
            outputDir = outputDir,
            filePrefix = filePrefix,
            pageNumber = pageNumber,
            filterTag = filterDesc
        )
    }

    private fun canExtractRawJpegDirectly(image: PDImageXObject): Boolean {
        val suffix = image.suffix ?: return false
        if (!suffix.equals("jpg", ignoreCase = true) && !suffix.equals("jpeg", ignoreCase = true)) {
            return false
        }
        // If there is an alpha soft mask, stencil mask, or non-RGB/Gray color space (e.g. CMYK),
        // decode cleanly to PNG so Android Gallery viewers render true colors & transparency properly.
        return try {
            if (image.isStencil) return false
            if (image.softMask != null || image.mask != null) return false
            val csName = image.colorSpace?.name?.lowercase(Locale.US) ?: ""
            if (csName.contains("cmyk") || csName.contains("separation") || csName.contains("devicen")) {
                return false
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun tryExtractRawJpegStream(
        image: PDImageXObject,
        outputDir: File,
        filePrefix: String,
        pageNumber: Int
    ): ExtractedPdfImageResult? {
        val targetFile = uniqueFileInDir(outputDir, "$filePrefix.jpg")
        val partFile = File(outputDir, "${targetFile.name}.part_${System.currentTimeMillis()}")
        return try {
            val rawStream = image.createInputStream(listOf(COSName.DCT_DECODE.name))
            var firstTwoValid = false
            var totalWritten = 0L

            rawStream.use { input ->
                BufferedOutputStream(FileOutputStream(partFile), STREAM_BUFFER_SIZE).use { output ->
                    val buffer = ByteArray(STREAM_BUFFER_SIZE)
                    var read: Int
                    var checkedHeader = false
                    while (input.read(buffer).also { read = it } != -1) {
                        if (!checkedHeader && read >= 2) {
                            firstTwoValid = (buffer[0].toInt() and 0xFF) == 0xFF &&
                                (buffer[1].toInt() and 0xFF) == 0xD8
                            checkedHeader = true
                            if (!firstTwoValid) break
                        }
                        output.write(buffer, 0, read)
                        totalWritten += read.toLong()
                    }
                    output.flush()
                }
            }

            if (!firstTwoValid || totalWritten < 32L) {
                partFile.delete()
                return null
            }

            if (!partFile.renameTo(targetFile)) {
                partFile.copyTo(targetFile, overwrite = true)
                partFile.delete()
            }

            ExtractedPdfImageResult(
                file = targetFile,
                fileName = targetFile.name,
                pageNumber = pageNumber,
                width = max(1, image.width),
                height = max(1, image.height),
                sizeBytes = targetFile.length(),
                mimeType = "image/jpeg",
                formatLabel = "Original JPEG (Zero Re-encoding)",
                isExtractedEmbedded = true,
                originalFilter = "DCTDecode (Original Stream)"
            )
        } catch (_: Exception) {
            partFile.delete()
            null
        }
    }

    private fun writeLosslessPngFromPdImage(
        image: PDImage,
        outputDir: File,
        filePrefix: String,
        pageNumber: Int,
        filterTag: String
    ): ExtractedPdfImageResult? {
        var bitmap: Bitmap? = null
        val targetFile = uniqueFileInDir(outputDir, "$filePrefix.png")
        val partFile = File(outputDir, "${targetFile.name}.part_${System.currentTimeMillis()}")
        return try {
            bitmap = image.image ?: return null
            if (bitmap.width <= 0 || bitmap.height <= 0) return null

            BufferedOutputStream(FileOutputStream(partFile), STREAM_BUFFER_SIZE).use { out ->
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                    throw IOException("PNG encoding failed")
                }
                out.flush()
            }

            if (!partFile.renameTo(targetFile)) {
                partFile.copyTo(targetFile, overwrite = true)
                partFile.delete()
            }

            ExtractedPdfImageResult(
                file = targetFile,
                fileName = targetFile.name,
                pageNumber = pageNumber,
                width = bitmap.width,
                height = bitmap.height,
                sizeBytes = targetFile.length(),
                mimeType = "image/png",
                formatLabel = "Original Embedded PNG (Lossless)",
                isExtractedEmbedded = true,
                originalFilter = filterTag
            )
        } catch (_: Throwable) {
            partFile.delete()
            null
        } finally {
            bitmap?.recycle()
        }
    }

    private fun resolveFilterDescription(image: PDImageXObject): String {
        return when (image.suffix?.lowercase(Locale.US)) {
            "jpg", "jpeg" -> "DCTDecode (Lossless PNG View)"
            "jp2" -> "JPXDecode (Lossless PNG)"
            "tif", "tiff" -> "CCITTFaxDecode (Lossless PNG)"
            else -> "Flate/Raster (Lossless PNG)"
        }
    }

    private fun openSeekablePfd(context: Context, uri: Uri): ParcelFileDescriptor? {
        return try {
            if (uri.scheme == ContentResolver.SCHEME_FILE && uri.path != null) {
                ParcelFileDescriptor.open(File(uri.path!!), ParcelFileDescriptor.MODE_READ_ONLY)
            } else {
                context.contentResolver.openFileDescriptor(uri, "r")
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun loadDocumentDiskBacked(
        context: Context,
        uri: Uri,
        password: String?,
        tempFilesTracker: MutableList<File>
    ): PDDocument {
        val memSetting = MemoryUsageSetting.setupTempFileOnly()
            .setTempDir(LargeFileMemoryManager.getScratchDirectory(context))

        if (uri.scheme == ContentResolver.SCHEME_FILE && uri.path != null) {
            val file = File(uri.path!!)
            if (file.exists() && file.canRead()) {
                return if (!password.isNullOrEmpty()) {
                    PDDocument.load(file, password, memSetting)
                } else {
                    PDDocument.load(file, memSetting)
                }
            }
        }

        val inputStream = context.contentResolver.openInputStream(uri)
            ?: throw IOException("Unable to open PDF input stream.")
        return inputStream.use { stream ->
            val buffered = BufferedInputStream(stream, STREAM_BUFFER_SIZE)
            if (!password.isNullOrEmpty()) {
                PDDocument.load(buffered, password, memSetting)
            } else {
                PDDocument.load(buffered, memSetting)
            }
        }
    }

    private fun isPasswordError(error: Throwable): Boolean {
        val msg = error.message?.lowercase(Locale.US) ?: ""
        val cls = error.javaClass.simpleName.lowercase(Locale.US)
        return cls.contains("invalidpassword") ||
            msg.contains("password") ||
            msg.contains("encrypted") ||
            msg.contains("cannot decrypt")
    }

    private fun uniqueFileInDir(dir: File, fileName: String): File {
        var candidate = File(dir, fileName)
        if (!candidate.exists()) return candidate
        val base = fileName.substringBeforeLast('.')
        val ext = fileName.substringAfterLast('.', "")
        var idx = 1
        while (candidate.exists()) {
            val nextName = if (ext.isNotEmpty()) "${base}_$idx.$ext" else "${base}_$idx"
            candidate = File(dir, nextName)
            idx++
        }
        return candidate
    }

    private fun cleanupCreatedResults(results: List<ExtractedPdfImageResult>) {
        results.forEach {
            try { it.file.delete() } catch (_: Exception) {}
        }
    }

    private fun initPdfBox(context: Context) {
        try {
            PDFBoxResourceLoader.init(context.applicationContext)
        } catch (_: Exception) {}
    }
}
