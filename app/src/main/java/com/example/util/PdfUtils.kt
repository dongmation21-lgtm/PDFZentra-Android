package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.example.model.AnimatedContentMode
import com.example.model.ClickableImageItem
import com.example.model.EditorElement
import com.example.model.EditorElementType
import com.example.model.EditorPageItem
import com.example.model.EditorShapeType
import com.example.model.ImageItem
import com.example.model.ImageToPdfMode
import com.example.model.ImageToPdfPageSize
import com.example.model.PdfCompressionLevel
import com.example.model.PdfHyperlink
import com.example.model.PdfItem
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionURI
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDBorderStyleDictionary
import com.tom_roush.pdfbox.util.Matrix
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.CancellationException
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

object PdfUtils {

    const val MAX_PDF_SIZE_BYTES: Long = 15 * 1024 * 1024 // 15 MB threshold for compression advice

    fun getPdfPageCount(context: Context, uri: Uri): Int {
        val rendererCount = try {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                val renderer = PdfRenderer(pfd)
                val count = renderer.pageCount
                renderer.close()
                count
            } ?: 0
        } catch (_: Throwable) {
            0
        }
        if (rendererCount > 0) {
            return rendererCount
        }

        val tempTracker = mutableListOf<File>()
        return try {
            val (doc, temp) = LargeFileMemoryManager.loadDocumentFromUriSafely(context, uri, tempFilesTracker = tempTracker)
            val count = doc.numberOfPages
            doc.close()
            temp?.delete()
            max(1, count)
        } catch (_: Exception) {
            1
        } finally {
            tempTracker.forEach { it.delete() }
        }
    }

    fun checkPdfEncryptionStatus(context: Context, uri: Uri): Pair<Boolean, Int> {
        val tempTracker = mutableListOf<File>()
        return try {
            var isEncrypted = false
            var pageCount = 0
            try {
                val (doc, temp) = LargeFileMemoryManager.loadDocumentFromUriSafely(context, uri, tempFilesTracker = tempTracker)
                isEncrypted = doc.isEncrypted
                pageCount = doc.numberOfPages
                doc.close()
                temp?.delete()
            } catch (e: Exception) {
                isEncrypted = true
            }
            Pair(isEncrypted, max(1, pageCount))
        } catch (_: Exception) {
            Pair(false, 1)
        } finally {
            tempTracker.forEach { it.delete() }
        }
    }

    fun convertImagesToPdf(
        context: Context,
        images: List<ImageItem>,
        destFile: File,
        mode: ImageToPdfMode,
        compressionQuality: Int = 75,
        onProgress: (Int, Int, String) -> Unit = { _, _, _ -> },
        isCancelled: () -> Boolean = { false },
        pageSize: ImageToPdfPageSize = ImageToPdfPageSize.ORIGINAL_DIMENSIONS,
        animatedContentMode: AnimatedContentMode = AnimatedContentMode.FLIPBOOK_SMOOTH
    ): File {
        return StreamingPdfWriter.createPdf(
            context = context,
            images = images,
            destFile = destFile,
            mode = mode,
            compressionQuality = compressionQuality,
            onProgress = onProgress,
            isCancelled = isCancelled,
            pageSize = pageSize,
            animatedContentMode = animatedContentMode
        )
    }

    /**
     * Incremental, streaming Merge PDF engine designed for 1 GB to 2 GB workloads.
     *
     * Architectural guarantees:
     * - Only ONE source document is open in memory at any given time.
     * - All source document scratch memory and file descriptors are closed before the next file begins.
     * - Pre-flight storage verification checks that target directory has sufficient free disk space.
     * - Atomic destination file writing prevents partially corrupted outputs.
     */
    fun mergePdfs(
        context: Context,
        pdfItems: List<PdfItem>,
        destFile: File,
        onProgress: (Int, Int, String) -> Unit = { _, _, _ -> },
        isCancelled: () -> Boolean = { false }
    ): File {
        val total = pdfItems.size
        if (total < 2) throw IllegalArgumentException("At least two PDF files are required for merging.")

        // 1. Pre-flight storage verification
        val totalInputSize = pdfItems.sumOf { it.sizeBytes }
        val targetDir = destFile.parentFile ?: context.filesDir
        LargeFileMemoryManager.checkStorageAvailable(context, targetDir, totalInputSize + 30L * 1024L * 1024L)

        // 2. Prepare destination file and memory setting
        val memSetting = if (totalInputSize > 400L * 1024L * 1024L) {
            LargeFileMemoryManager.getDiskOnlyMemorySetting(context)
        } else {
            LargeFileMemoryManager.getMemoryUsageSetting(context)
        }

        val tempDestFile = File(targetDir, "${destFile.name}.part_${System.currentTimeMillis()}")
        val tempFilesTracker = mutableListOf<File>()

        try {
            val merger = PDFMergerUtility()
            merger.destinationFileName = tempDestFile.absolutePath

            for (i in pdfItems.indices) {
                if (isCancelled()) throw CancellationException("Operation cancelled by user")
                val item = pdfItems[i]
                onProgress(i + 1, total, "Preparing ${item.name} (${FileUtils.formatFileSize(item.sizeBytes)})...")

                val sourceFile: File
                if (item.uri.scheme == "file") {
                    sourceFile = File(item.uri.path!!)
                } else {
                    val temp = FileUtils.createTempFile(context, "merge_src_${i}_", ".pdf")
                    tempFilesTracker.add(temp)
                    context.contentResolver.openInputStream(item.uri)?.use { inStream ->
                        FileOutputStream(temp).use { outStream ->
                            LargeFileMemoryManager.copyStream(inStream, outStream)
                        }
                    } ?: throw IOException("Cannot read input stream for ${item.name}")
                    sourceFile = temp
                }
                merger.addSource(sourceFile)
            }

            if (isCancelled()) throw CancellationException("Operation cancelled by user")
            onProgress(total, total, "Merging documents (${FileUtils.formatFileSize(totalInputSize)})...")

            merger.mergeDocuments(memSetting)

            if (!tempDestFile.exists() || tempDestFile.length() <= 0) {
                throw IOException("Failed to create merged output file.")
            }

            if (destFile.exists()) {
                destFile.delete()
            }
            if (!tempDestFile.renameTo(destFile)) {
                tempDestFile.copyTo(destFile, overwrite = true)
                tempDestFile.delete()
            }

            validatePdf(destFile)
            return destFile
        } catch (e: Exception) {
            tempDestFile.delete()
            throw e
        } finally {
            if (tempDestFile.exists()) {
                tempDestFile.delete()
            }
            tempFilesTracker.forEach { it.delete() }
            LargeFileMemoryManager.cleanupScratchBuffers(context)
        }
    }

    fun addHyperlinksToPdf(
        context: Context,
        sourceUri: Uri,
        hyperlinks: List<PdfHyperlink>,
        destFile: File,
        onProgress: (String) -> Unit = {}
    ): File {
        onProgress("Loading PDF document...")
        val targetDir = destFile.parentFile ?: context.filesDir
        val meta = FileUtils.getFileMeta(context, sourceUri)
        LargeFileMemoryManager.checkStorageAvailable(context, targetDir, meta.sizeBytes + 20L * 1024L * 1024L)

        val tempTracker = mutableListOf<File>()
        val (doc, temp) = LargeFileMemoryManager.loadDocumentFromUriSafely(context, sourceUri, tempFilesTracker = tempTracker)
        val tempDest = File(targetDir, "${destFile.name}.part_${System.currentTimeMillis()}")

        try {
            val totalPages = doc.numberOfPages
            val linksByPage = hyperlinks.groupBy { it.pageIndex }

            for ((pageIdx, links) in linksByPage) {
                if (pageIdx < 0 || pageIdx >= totalPages) continue
                val page = doc.getPage(pageIdx)
                val pWidth = page.mediaBox.width
                val pHeight = page.mediaBox.height
                val annotations = page.annotations

                for (link in links) {
                    val rect = PDRectangle(
                        link.xPercent * pWidth,
                        (1f - link.yPercent - link.heightPercent) * pHeight,
                        link.widthPercent * pWidth,
                        link.heightPercent * pHeight
                    )

                    val linkAnnotation = PDAnnotationLink().apply {
                        rectangle = rect
                        val uriAction = PDActionURI().apply { uri = normalizeUrl(link.url) }
                        action = uriAction
                        borderStyle = PDBorderStyleDictionary().apply { width = 0f }
                    }
                    annotations.add(linkAnnotation)
                }
            }

            onProgress("Saving PDF with active hyperlinks...")
            doc.save(tempDest)
            doc.close()

            if (destFile.exists()) destFile.delete()
            if (!tempDest.renameTo(destFile)) {
                tempDest.copyTo(destFile, overwrite = true)
                tempDest.delete()
            }
            return destFile
        } finally {
            try { doc.close() } catch (_: Exception) {}
            temp?.delete()
            tempDest.delete()
            tempTracker.forEach { it.delete() }
        }
    }

    fun createClickableImagePdf(
        context: Context,
        clickableImages: List<ClickableImageItem>,
        destFile: File,
        quality: Int = 80,
        maxDimension: Int = 2000,
        onProgress: (Int, Int, String) -> Unit = { _, _, _ -> },
        isCancelled: () -> Boolean = { false }
    ): File {
        val total = clickableImages.size
        val doc = PDDocument(LargeFileMemoryManager.getMemoryUsageSetting(context))
        try {
            for (i in clickableImages.indices) {
                if (isCancelled()) throw CancellationException("Operation cancelled")
                val item = clickableImages[i]
                onProgress(i + 1, total, item.name)

                val bitmap = ImageDecoderUtils.decodeFullBitmap(context, item.uri, maxDimension) ?: continue
                val pdImage = JPEGFactory.createFromImage(doc, bitmap, quality / 100f)
                val pWidth = pdImage.width.toFloat()
                val pHeight = pdImage.height.toFloat()
                val page = PDPage(PDRectangle(pWidth, pHeight))
                doc.addPage(page)

                PDPageContentStream(doc, page).use { cs ->
                    cs.drawImage(pdImage, 0f, 0f, pWidth, pHeight)
                }

                if (item.url.isNotBlank()) {
                    val rect = PDRectangle(
                        item.xPercent * pWidth,
                        (1f - item.yPercent - item.heightPercent) * pHeight,
                        item.widthPercent * pWidth,
                        item.heightPercent * pHeight
                    )
                    val linkAnnotation = PDAnnotationLink().apply {
                        rectangle = rect
                        action = PDActionURI().apply { uri = normalizeUrl(item.url) }
                        borderStyle = PDBorderStyleDictionary().apply { width = 0f }
                    }
                    page.annotations.add(linkAnnotation)
                }
                bitmap.recycle()
            }

            if (isCancelled()) throw CancellationException("Operation cancelled")
            doc.save(destFile)
            return destFile
        } finally {
            doc.close()
        }
    }

    fun reduceClickableImagePdfSize(
        context: Context,
        clickableImages: List<ClickableImageItem>,
        targetFile: File,
        onProgress: (Int, Int, String) -> Unit = { _, _, _ -> },
        isCancelled: () -> Boolean = { false }
    ): File {
        return createClickableImagePdf(context, clickableImages, targetFile, quality = 50, maxDimension = 1200, onProgress, isCancelled)
    }

    fun verifyHyperlinksInPdf(file: File, expectedUrls: List<String>): Boolean {
        if (!file.exists()) return false
        com.example.PdfApplication.ensurePdfBoxInitialized()
        val doc = PDDocument.load(file, com.tom_roush.pdfbox.io.MemoryUsageSetting.setupTempFileOnly())
        try {
            val foundUrls = mutableListOf<String>()
            for (page in doc.pages) {
                for (annot in page.annotations) {
                    if (annot is PDAnnotationLink) {
                        val action = annot.action
                        if (action is PDActionURI) {
                            foundUrls.add(action.uri)
                        }
                    }
                }
            }
            return expectedUrls.all { it in foundUrls }
        } finally {
            doc.close()
        }
    }

    fun compressPdf(
        context: Context,
        sourceUri: Uri,
        destFile: File,
        level: PdfCompressionLevel,
        onProgress: (Int, Int, String) -> Unit = { _, _, _ -> },
        isCancelled: () -> Boolean = { false }
    ): File {
        val targetDir = destFile.parentFile ?: context.filesDir
        val meta = FileUtils.getFileMeta(context, sourceUri)
        LargeFileMemoryManager.checkStorageAvailable(context, targetDir, meta.sizeBytes + 20L * 1024L * 1024L)

        val tempTracker = mutableListOf<File>()
        val (doc, temp) = LargeFileMemoryManager.loadDocumentFromUriSafely(context, sourceUri, tempFilesTracker = tempTracker)
        val tempDest = File(targetDir, "${destFile.name}.part_${System.currentTimeMillis()}")

        try {
            val totalPages = doc.numberOfPages
            for (i in 0 until totalPages) {
                if (isCancelled()) throw CancellationException("Operation cancelled")
                onProgress(i + 1, totalPages, "Compressing page ${i + 1} of $totalPages...")

                val page = doc.getPage(i)
                val resources = page.resources ?: continue
                for (name in resources.xObjectNames) {
                    val xObject = resources.getXObject(name)
                    if (xObject is PDImageXObject) {
                        val origWidth = xObject.width
                        val origHeight = xObject.height
                        val maxDim = level.maxImageDimension
                        val maxOrig = max(origWidth, origHeight)
                        val scale = if (maxOrig > maxDim) maxDim.toFloat() / maxOrig else 1.0f
                        val targetW = max(1, (origWidth * scale).toInt())
                        val targetH = max(1, (origHeight * scale).toInt())

                        try {
                            val rawBitmap = xObject.image ?: continue
                            val scaledBitmap = if (targetW != origWidth || targetH != origHeight) {
                                val s = Bitmap.createScaledBitmap(rawBitmap, targetW, targetH, true)
                                if (s != rawBitmap) rawBitmap.recycle()
                                s
                            } else {
                                rawBitmap
                            }

                            val compressedImage = JPEGFactory.createFromImage(doc, scaledBitmap, level.imageQuality / 100f)
                            resources.put(name, compressedImage)
                            scaledBitmap.recycle()
                        } catch (_: Exception) {
                            // If an individual embedded image cannot be decoded (e.g. DeviceN/CMYK/JPEG2000),
                            // keep the original image intact and continue compressing the remaining document images.
                        }
                    }
                }
            }

            if (isCancelled()) throw CancellationException("Operation cancelled")
            doc.save(tempDest)
            doc.close()

            if (destFile.exists()) destFile.delete()
            if (!tempDest.renameTo(destFile)) {
                tempDest.copyTo(destFile, overwrite = true)
                tempDest.delete()
            }
            return destFile
        } finally {
            try { doc.close() } catch (_: Exception) {}
            temp?.delete()
            tempDest.delete()
            tempTracker.forEach { it.delete() }
        }
    }

    fun protectPdf(
        context: Context,
        sourceUri: Uri,
        destFile: File,
        userPassword: String,
        ownerPassword: String? = null,
        existingPassword: String? = null,
        keyLength: Int = 128,
        onProgress: (String) -> Unit = {}
    ): File {
        onProgress("Loading PDF for encryption...")
        val targetDir = destFile.parentFile ?: context.filesDir
        val meta = FileUtils.getFileMeta(context, sourceUri)
        LargeFileMemoryManager.checkStorageAvailable(context, targetDir, meta.sizeBytes + 20L * 1024L * 1024L)

        val tempTracker = mutableListOf<File>()
        val (doc, temp) = LargeFileMemoryManager.loadDocumentFromUriSafely(
            context,
            sourceUri,
            existingPassword,
            tempFilesTracker = tempTracker
        )
        val tempDest = File(targetDir, "${destFile.name}.part_${System.currentTimeMillis()}")

        try {
            onProgress("Applying password protection...")
            val ap = AccessPermission()
            val ownerPw = if (!ownerPassword.isNullOrEmpty()) ownerPassword else userPassword
            val spp = StandardProtectionPolicy(ownerPw, userPassword, ap).apply {
                encryptionKeyLength = keyLength
            }
            doc.protect(spp)
            doc.save(tempDest)
            doc.close()

            if (destFile.exists()) destFile.delete()
            if (!tempDest.renameTo(destFile)) {
                tempDest.copyTo(destFile, overwrite = true)
                tempDest.delete()
            }
            onProgress("PDF protected successfully!")
            return destFile
        } finally {
            try { doc.close() } catch (_: Exception) {}
            temp?.delete()
            tempDest.delete()
            tempTracker.forEach { it.delete() }
        }
    }

    fun unlockPdf(
        context: Context,
        sourceUri: Uri,
        destFile: File,
        password: String,
        onProgress: (String) -> Unit = {}
    ): File {
        onProgress("Authenticating and decrypting document...")
        val targetDir = destFile.parentFile ?: context.filesDir
        val meta = FileUtils.getFileMeta(context, sourceUri)
        LargeFileMemoryManager.checkStorageAvailable(context, targetDir, meta.sizeBytes + 20L * 1024L * 1024L)

        val (isEncrypted, _) = checkPdfEncryptionStatus(context, sourceUri)
        if (!isEncrypted) {
            throw IllegalStateException("Document is already unlocked and has no password protection.")
        }

        val tempTracker = mutableListOf<File>()
        val doc = try {
            val (loadedDoc, _) = LargeFileMemoryManager.loadDocumentFromUriSafely(
                context,
                sourceUri,
                password,
                tempFilesTracker = tempTracker
            )
            loadedDoc
        } catch (e: Exception) {
            tempTracker.forEach { it.delete() }
            if (e.message?.contains("password", ignoreCase = true) == true) {
                throw IllegalStateException("Incorrect password or unable to decrypt PDF with provided credentials.")
            }
            throw e
        }

        val tempDest = File(targetDir, "${destFile.name}.part_${System.currentTimeMillis()}")
        try {
            onProgress("Removing security restrictions...")
            doc.isAllSecurityToBeRemoved = true
            doc.save(tempDest)
            doc.close()

            if (destFile.exists()) destFile.delete()
            if (!tempDest.renameTo(destFile)) {
                tempDest.copyTo(destFile, overwrite = true)
                tempDest.delete()
            }
            onProgress("Document unlocked successfully!")
            return destFile
        } finally {
            try { doc.close() } catch (_: Exception) {}
            tempDest.delete()
            tempTracker.forEach { it.delete() }
        }
    }

    fun applyPdfEdits(
        context: Context,
        sourceUri: Uri,
        destFile: File,
        pages: List<EditorPageItem>,
        elements: List<EditorElement>,
        password: String? = null,
        onProgress: (String) -> Unit = {}
    ): File {
        onProgress("Loading PDF editor session...")
        val targetDir = destFile.parentFile ?: context.filesDir
        val meta = FileUtils.getFileMeta(context, sourceUri)
        LargeFileMemoryManager.checkStorageAvailable(context, targetDir, meta.sizeBytes + 30L * 1024L * 1024L)

        val tempTracker = mutableListOf<File>()
        val (sourceDoc, tempSrc) = LargeFileMemoryManager.loadDocumentFromUriSafely(
            context,
            sourceUri,
            password,
            tempFilesTracker = tempTracker
        )

        val outDoc = PDDocument(LargeFileMemoryManager.getMemoryUsageSetting(context))
        val tempDest = File(targetDir, "${destFile.name}.part_${System.currentTimeMillis()}")

        try {
            for (pItem in pages) {
                if (pItem.isDeleted) continue

                val pdPage = if (pItem.isNewlyInserted) {
                    val newP = PDPage(PDRectangle(pItem.widthPt, pItem.heightPt))
                    if (pItem.rotation != 0) {
                        newP.rotation = ((pItem.rotation % 360) + 360) % 360
                    }
                    outDoc.addPage(newP)
                    if (pItem.insertedImageFile != null && pItem.insertedImageFile.exists()) {
                        val bm = decodeEditorImageBitmap(pItem.insertedImageFile)
                        if (bm != null) {
                            val imgObj = if (bm.hasAlpha() || pItem.insertedImageFile.extension.equals("png", ignoreCase = true)) {
                                LosslessFactory.createFromImage(outDoc, bm)
                            } else {
                                JPEGFactory.createFromImage(outDoc, bm, 0.92f)
                            }
                            PDPageContentStream(outDoc, newP).use { cs ->
                                cs.drawImage(imgObj, 0f, 0f, pItem.widthPt, pItem.heightPt)
                            }
                            bm.recycle()
                        }
                    }
                    newP
                } else {
                    val imported = outDoc.importPage(sourceDoc.getPage(pItem.pageIndex))
                    if (pItem.rotation != 0) {
                        imported.rotation = (((imported.rotation + pItem.rotation) % 360) + 360) % 360
                    }
                    imported
                }

                // Match elements by unique pageId when present, falling back to pageIndex for legacy callers
                val pageElements = elements.filter { elem ->
                    if (!elem.isVisible) return@filter false
                    if (elem.pageId.isNotBlank()) {
                        elem.pageId == pItem.pageId
                    } else {
                        !pItem.isNewlyInserted && elem.pageIndex == pItem.pageIndex
                    }
                }

                if (pageElements.isNotEmpty()) {
                    val pageBox = pdPage.cropBox ?: pdPage.mediaBox ?: PDRectangle.A4
                    val rawW = pageBox.width
                    val rawH = pageBox.height
                    val originX = pageBox.lowerLeftX
                    val originY = pageBox.lowerLeftY
                    val totalRot = ((pdPage.rotation % 360) + 360) % 360
                    val visW = if (totalRot == 90 || totalRot == 270) rawH else rawW
                    val visH = if (totalRot == 90 || totalRot == 270) rawW else rawH

                    PDPageContentStream(outDoc, pdPage, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                        // Transform visual top-down-page-aligned user space [0..visW]x[0..visH] into raw rotated PDF page space
                        cs.saveGraphicsState()
                        val pageMatrix = when (totalRot) {
                            90 -> Matrix(0f, 1f, -1f, 0f, originX + rawW, originY)
                            180 -> Matrix(-1f, 0f, 0f, -1f, originX + rawW, originY + rawH)
                            270 -> Matrix(0f, -1f, 1f, 0f, originX, originY + rawH)
                            else -> Matrix(1f, 0f, 0f, 1f, originX, originY)
                        }
                        cs.transform(pageMatrix)

                        for (elem in pageElements) {
                            val u = elem.normX * visW
                            val vBottom = (1f - elem.normY - elem.normHeight) * visH
                            val w = elem.normWidth * visW
                            val h = elem.normHeight * visH

                            cs.saveGraphicsState()

                            // Apply element opacity cleanly
                            val alpha = elem.opacity.coerceIn(0f, 1f)
                            if (alpha < 0.999f) {
                                val gs = PDExtendedGraphicsState().apply {
                                    nonStrokingAlphaConstant = alpha
                                    strokingAlphaConstant = alpha
                                }
                                cs.setGraphicsStateParameters(gs)
                            }

                            // Apply element rotation around its visual center (except DRAW_PATH whose points already encode shape, unless rotated)
                            if (kotlin.math.abs(elem.rotationDeg) > 0.01f) {
                                val cx = u + w / 2f
                                val cy = vBottom + h / 2f
                                cs.transform(Matrix.getTranslateInstance(cx, cy))
                                cs.transform(Matrix.getRotateInstance(-Math.toRadians(elem.rotationDeg.toDouble()), 0f, 0f))
                                cs.transform(Matrix.getTranslateInstance(-cx, -cy))
                            }

                            when (elem.type) {
                                EditorElementType.TEXT -> {
                                    if (elem.text.isNotBlank()) {
                                        drawStyledWrappedText(cs, elem, u, vBottom, w, h)
                                    }
                                }

                                EditorElementType.DRAW_PATH -> {
                                    if (elem.pathPoints.size >= 2) {
                                        setRgbStroke(cs, elem.colorArgb)
                                        cs.setLineWidth(elem.strokeWidthPt.coerceAtLeast(0.5f))
                                        cs.setLineCapStyle(1) // Round cap
                                        cs.setLineJoinStyle(1) // Round join
                                        val first = elem.pathPoints[0]
                                        cs.moveTo(first.x * visW, (1f - first.y) * visH)
                                        for (i in 1 until elem.pathPoints.size) {
                                            val pt = elem.pathPoints[i]
                                            cs.lineTo(pt.x * visW, (1f - pt.y) * visH)
                                        }
                                        cs.stroke()
                                    }
                                }

                                EditorElementType.HIGHLIGHT -> {
                                    setRgbFill(cs, elem.colorArgb)
                                    val highlightAlpha = elem.opacity.coerceIn(0.05f, 0.95f)
                                    val gs = PDExtendedGraphicsState().apply {
                                        nonStrokingAlphaConstant = highlightAlpha
                                    }
                                    cs.setGraphicsStateParameters(gs)
                                    cs.addRect(u, vBottom, w, h)
                                    cs.fill()
                                }

                                EditorElementType.WHITEOUT -> {
                                    val fillCol = elem.fillColorArgb ?: 0xFFFFFFFFL
                                    setRgbFill(cs, fillCol)
                                    cs.addRect(u, vBottom, w, h)
                                    cs.fill()
                                }

                                EditorElementType.UNDERLINE, EditorElementType.STRIKETHROUGH -> {
                                    setRgbStroke(cs, elem.colorArgb)
                                    cs.setLineWidth(elem.strokeWidthPt.coerceAtLeast(0.75f))
                                    cs.setLineCapStyle(1)
                                    val midY = vBottom + h / 2f
                                    cs.moveTo(u, midY)
                                    cs.lineTo(u + w, midY)
                                    cs.stroke()
                                }

                                EditorElementType.SHAPE -> {
                                    drawVectorShape(cs, elem, u, vBottom, w, h)
                                }

                                EditorElementType.IMAGE -> {
                                    val imgFile = elem.imageFile
                                    if (imgFile != null && imgFile.exists()) {
                                        val bm = decodeEditorImageBitmap(imgFile)
                                        if (bm != null) {
                                            val imgObj = if (bm.hasAlpha() || imgFile.extension.equals("png", ignoreCase = true)) {
                                                LosslessFactory.createFromImage(outDoc, bm)
                                            } else {
                                                JPEGFactory.createFromImage(outDoc, bm, 0.95f)
                                            }
                                            cs.drawImage(imgObj, u, vBottom, w, h)
                                            bm.recycle()
                                        }
                                    }
                                }

                                EditorElementType.HYPERLINK -> {
                                    if (elem.targetUrl.isNotBlank()) {
                                        val rawRect = PdfEditorGeometry.visualNormRectToRawPdfRect(
                                            normX = elem.normX,
                                            normY = elem.normY,
                                            normW = elem.normWidth,
                                            normH = elem.normHeight,
                                            rawBox = pageBox,
                                            totalRotationDeg = totalRot
                                        )
                                        val linkAnnotation = PDAnnotationLink().apply {
                                            rectangle = rawRect
                                            action = PDActionURI().apply { uri = normalizeUrl(elem.targetUrl) }
                                            borderStyle = PDBorderStyleDictionary().apply { width = 0f }
                                        }
                                        pdPage.annotations.add(linkAnnotation)
                                    }
                                }
                            }

                            cs.restoreGraphicsState()
                        }

                        cs.restoreGraphicsState()
                    }
                }
            }

            onProgress("Saving updated PDF...")
            outDoc.save(tempDest)
            outDoc.close()
            sourceDoc.close()

            if (destFile.exists()) destFile.delete()
            if (!tempDest.renameTo(destFile)) {
                tempDest.copyTo(destFile, overwrite = true)
                tempDest.delete()
            }
            return destFile
        } finally {
            try { outDoc.close() } catch (_: Exception) {}
            try { sourceDoc.close() } catch (_: Exception) {}
            tempSrc?.delete()
            tempDest.delete()
            tempTracker.forEach { it.delete() }
        }
    }

    private fun setRgbStroke(cs: PDPageContentStream, argb: Long) {
        val c = argb.toInt()
        val r = ((c shr 16) and 0xFF) / 255f
        val g = ((c shr 8) and 0xFF) / 255f
        val b = (c and 0xFF) / 255f
        cs.setStrokingColor(r, g, b)
    }

    private fun setRgbFill(cs: PDPageContentStream, argb: Long) {
        val c = argb.toInt()
        val r = ((c shr 16) and 0xFF) / 255f
        val g = ((c shr 8) and 0xFF) / 255f
        val b = (c and 0xFF) / 255f
        cs.setNonStrokingColor(r, g, b)
    }

    private fun sanitizeWinAnsi(text: String, font: PDFont): String {
        val sb = StringBuilder(text.length)
        for (ch in text) {
            if (ch == '\r') continue
            if (ch == '\t') {
                sb.append("    ")
                continue
            }
            val candidate = when (ch) {
                '\u2018', '\u2019' -> '\''
                '\u201C', '\u201D' -> '"'
                '\u2013', '\u2014' -> '-'
                '\u2022' -> '*'
                else -> ch
            }
            val s = candidate.toString()
            val ok = try {
                font.getStringWidth(s)
                true
            } catch (_: Exception) {
                false
            }
            sb.append(if (ok) candidate else if (candidate.code in 32..255) candidate else '?')
        }
        return sb.toString()
    }

    private fun drawStyledWrappedText(
        cs: PDPageContentStream,
        elem: EditorElement,
        u: Float,
        vBottom: Float,
        w: Float,
        h: Float
    ) {
        val font = when {
            elem.isBold && elem.isItalic -> PDType1Font.HELVETICA_BOLD_OBLIQUE
            elem.isBold -> PDType1Font.HELVETICA_BOLD
            elem.isItalic -> PDType1Font.HELVETICA_OBLIQUE
            else -> PDType1Font.HELVETICA
        }
        val fontSize = elem.fontSizePt.coerceIn(6f, 120f)
        val lineHeight = fontSize * 1.25f
        val maxLineW = max(20f, w)

        val paragraphs = elem.text.split('\n')
        val wrappedLines = mutableListOf<String>()
        for (para in paragraphs) {
            val cleanPara = sanitizeWinAnsi(para, font)
            if (cleanPara.isEmpty()) {
                wrappedLines.add("")
                continue
            }
            val words = cleanPara.split(' ')
            var current = StringBuilder()
            for (word in words) {
                val candidate = if (current.isEmpty()) word else "$current $word"
                val candWidth = try {
                    font.getStringWidth(candidate) / 1000f * fontSize
                } catch (_: Exception) {
                    candidate.length * fontSize * 0.55f
                }
                if (candWidth <= maxLineW || current.isEmpty()) {
                    current = StringBuilder(candidate)
                } else {
                    wrappedLines.add(current.toString())
                    current = StringBuilder(word)
                }
            }
            if (current.isNotEmpty()) wrappedLines.add(current.toString())
        }

        setRgbFill(cs, elem.colorArgb)
        setRgbStroke(cs, elem.colorArgb)

        val vTop = vBottom + h
        var baselineY = vTop - fontSize * 0.9f

        for (line in wrappedLines) {
            val lineWidth = if (line.isEmpty()) 0f else try {
                font.getStringWidth(line) / 1000f * fontSize
            } catch (_: Exception) {
                line.length * fontSize * 0.55f
            }

            val lineX = when (elem.textAlign.uppercase()) {
                "CENTER" -> u + max(0f, (w - lineWidth) / 2f)
                "RIGHT" -> u + max(0f, w - lineWidth)
                else -> u
            }

            if (line.isNotEmpty()) {
                cs.beginText()
                cs.setFont(font, fontSize)
                cs.newLineAtOffset(lineX, baselineY)
                cs.showText(line)
                cs.endText()

                if (elem.isUnderline) {
                    val uy = baselineY - fontSize * 0.14f
                    cs.setLineWidth(max(0.75f, fontSize * 0.06f))
                    cs.moveTo(lineX, uy)
                    cs.lineTo(lineX + lineWidth, uy)
                    cs.stroke()
                }
                if (elem.isStrikethrough) {
                    val sy = baselineY + fontSize * 0.30f
                    cs.setLineWidth(max(0.75f, fontSize * 0.06f))
                    cs.moveTo(lineX, sy)
                    cs.lineTo(lineX + lineWidth, sy)
                    cs.stroke()
                }
            }

            baselineY -= lineHeight
        }
    }

    private fun drawVectorShape(
        cs: PDPageContentStream,
        elem: EditorElement,
        u: Float,
        vBottom: Float,
        w: Float,
        h: Float
    ) {
        val hasFill = elem.fillColorArgb != null
        if (hasFill) setRgbFill(cs, elem.fillColorArgb!!)
        setRgbStroke(cs, elem.colorArgb)
        cs.setLineWidth(elem.strokeWidthPt.coerceAtLeast(0.75f))
        cs.setLineCapStyle(1)
        cs.setLineJoinStyle(1)

        when (elem.shapeType) {
            EditorShapeType.RECTANGLE -> {
                cs.addRect(u, vBottom, w, h)
                if (hasFill) cs.fillAndStroke() else cs.stroke()
            }

            EditorShapeType.CIRCLE -> {
                val r = min(w, h) / 2f
                val cx = u + w / 2f
                val cy = vBottom + h / 2f
                appendBezierEllipse(cs, cx, cy, r, r)
                if (hasFill) cs.fillAndStroke() else cs.stroke()
            }

            EditorShapeType.ELLIPSE -> {
                val rx = w / 2f
                val ry = h / 2f
                val cx = u + rx
                val cy = vBottom + ry
                appendBezierEllipse(cs, cx, cy, rx, ry)
                if (hasFill) cs.fillAndStroke() else cs.stroke()
            }

            EditorShapeType.LINE -> {
                cs.moveTo(u, vBottom)
                cs.lineTo(u + w, vBottom + h)
                cs.stroke()
            }

            EditorShapeType.ARROW -> {
                val x1 = u
                val y1 = vBottom
                val x2 = u + w
                val y2 = vBottom + h
                val len = hypot(x2 - x1, y2 - y1)
                if (len < 1f) return
                val headLen = max(10f, elem.strokeWidthPt * 4.5f).coerceAtMost(len * 0.45f)
                val angle = atan2((y2 - y1).toDouble(), (x2 - x1).toDouble())
                val wingAngle = Math.toRadians(28.0)

                val shaftEndX = x2 - (cos(angle) * headLen * 0.72).toFloat()
                val shaftEndY = y2 - (sin(angle) * headLen * 0.72).toFloat()
                cs.moveTo(x1, y1)
                cs.lineTo(shaftEndX, shaftEndY)
                cs.stroke()

                val wx1 = x2 - (headLen * cos(angle - wingAngle)).toFloat()
                val wy1 = y2 - (headLen * sin(angle - wingAngle)).toFloat()
                val wx2 = x2 - (headLen * cos(angle + wingAngle)).toFloat()
                val wy2 = y2 - (headLen * sin(angle + wingAngle)).toFloat()

                setRgbFill(cs, elem.colorArgb)
                cs.moveTo(x2, y2)
                cs.lineTo(wx1, wy1)
                cs.lineTo(wx2, wy2)
                cs.closePath()
                cs.fill()
            }
        }
    }

    private fun appendBezierEllipse(
        cs: PDPageContentStream,
        cx: Float,
        cy: Float,
        rx: Float,
        ry: Float
    ) {
        val k = 0.55228475f
        val ox = rx * k
        val oy = ry * k

        cs.moveTo(cx - rx, cy)
        cs.curveTo(cx - rx, cy + oy, cx - ox, cy + ry, cx, cy + ry)
        cs.curveTo(cx + ox, cy + ry, cx + rx, cy + oy, cx + rx, cy)
        cs.curveTo(cx + rx, cy - oy, cx + ox, cy - ry, cx, cy - ry)
        cs.curveTo(cx - ox, cy - ry, cx - rx, cy - oy, cx - rx, cy)
        cs.closePath()
    }

    private fun decodeEditorImageBitmap(file: File): Bitmap? {
        val raw = android.graphics.BitmapFactory.decodeFile(file.absolutePath) ?: return null
        return try {
            val exif = androidx.exifinterface.media.ExifInterface(file.absolutePath)
            val orientation = exif.getAttributeInt(
                androidx.exifinterface.media.ExifInterface.TAG_ORIENTATION,
                androidx.exifinterface.media.ExifInterface.ORIENTATION_NORMAL
            )
            val rotDeg = when (orientation) {
                androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
            if (rotDeg == 0f) {
                raw
            } else {
                val mat = android.graphics.Matrix().apply { postRotate(rotDeg) }
                val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, mat, true)
                if (rotated !== raw) raw.recycle()
                rotated
            }
        } catch (_: Exception) {
            raw
        }
    }

    fun renderPdfPageToBitmap(
        context: Context,
        uri: Uri,
        pageIndex: Int,
        password: String? = null,
        targetWidth: Int = 800
    ): Bitmap? {
        val tempTracker = mutableListOf<File>()
        return try {
            val pfd = if (uri.scheme == "file" && uri.path != null) {
                ParcelFileDescriptor.open(File(uri.path!!), ParcelFileDescriptor.MODE_READ_ONLY)
            } else {
                val temp = FileUtils.createTempFile(context, "render_page_", ".pdf")
                tempTracker.add(temp)
                FileUtils.copyToTempFile(context, uri, temp)
                ParcelFileDescriptor.open(temp, ParcelFileDescriptor.MODE_READ_ONLY)
            }

            pfd.use { descriptor ->
                var renderer: PdfRenderer? = null
                var page: PdfRenderer.Page? = null
                try {
                    renderer = PdfRenderer(descriptor)
                    if (pageIndex < 0 || pageIndex >= renderer.pageCount) {
                        return null
                    }
                    page = renderer.openPage(pageIndex)
                    val ratio = targetWidth.toFloat() / page.width.toFloat()
                    val targetHeight = max(1, (page.height * ratio).toInt())
                    val bitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap
                } finally {
                    try { page?.close() } catch (_: Exception) {}
                    try { renderer?.close() } catch (_: Exception) {}
                }
            }
        } catch (_: Exception) {
            null
        } finally {
            tempTracker.forEach { it.delete() }
        }
    }

    fun validatePdf(file: File): Int {
        if (!file.exists() || file.length() <= 0) {
            throw IllegalStateException("File does not exist or is empty")
        }
        com.example.PdfApplication.ensurePdfBoxInitialized()
        val doc = PDDocument.load(file, com.tom_roush.pdfbox.io.MemoryUsageSetting.setupTempFileOnly())
        val pages = doc.numberOfPages
        doc.close()
        if (pages <= 0) {
            throw IllegalStateException("PDF contains 0 pages")
        }
        return pages
    }

    fun isValidUrl(url: String): Boolean {
        if (url.isBlank()) return false
        val normalized = normalizeUrl(url)
        return try {
            val uri = Uri.parse(normalized)
            uri.scheme != null && uri.host != null && uri.host!!.contains(".")
        } catch (_: Exception) {
            false
        }
    }

    fun normalizeUrl(url: String): String {
        val trimmed = url.trim()
        return if (!trimmed.startsWith("http://", ignoreCase = true) && !trimmed.startsWith("https://", ignoreCase = true)) {
            "https://$trimmed"
        } else {
            trimmed
        }
    }
}
