package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.example.model.OrganizePageItem
import com.tom_roush.pdfbox.pdmodel.PDDocument
import java.io.File
import kotlin.math.max

object PdfOrganizeUtils {

    /**
     * Renders a lightweight thumbnail of a specific page for smooth UI rendering in a grid/list.
     */
    fun renderPageThumbnail(
        context: Context,
        file: File,
        pageIndex: Int,
        rotationOffset: Int = 0,
        targetWidth: Int = 280
    ): Bitmap? {
        if (!file.exists() || file.length() <= 0) return null
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        return try {
            pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            renderer = PdfRenderer(pfd)
            if (pageIndex < 0 || pageIndex >= renderer.pageCount) return null

            val page = renderer.openPage(pageIndex)
            val ratio = targetWidth.toFloat() / max(1, page.width).toFloat()
            val targetHeight = max(1, (page.height * ratio).toInt())
            val bitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(bitmap)
            canvas.drawColor(android.graphics.Color.WHITE)

            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            page.close()

            if (rotationOffset % 360 != 0) {
                val matrix = Matrix().apply { postRotate(rotationOffset.toFloat()) }
                val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
                if (rotated != bitmap) {
                    bitmap.recycle()
                }
                rotated
            } else {
                bitmap
            }
        } catch (_: Throwable) {
            null
        } finally {
            try { renderer?.close() } catch (_: Throwable) {}
            try { pfd?.close() } catch (_: Throwable) {}
        }
    }

    /**
     * Reorganizes, rotates, and deletes pages from the source PDF, creating a new PDF.
     * Preserves all original text, vector graphics, images, links, annotations, and page dimensions
     * without any rasterization.
     */
    fun saveOrganizedPdf(
        sourceFile: File,
        pages: List<OrganizePageItem>,
        destFile: File,
        password: String? = null,
        onProgress: (Int, Int, String) -> Unit = { _, _, _ -> },
        isCancelled: () -> Boolean = { false }
    ): File {
        if (pages.isEmpty()) {
            throw IllegalArgumentException("Cannot save an empty PDF. Please keep at least one page.")
        }
        if (!sourceFile.exists()) {
            throw IllegalStateException("Source PDF file does not exist.")
        }

        var sourceDoc: PDDocument? = null
        var newDoc: PDDocument? = null

        try {
            com.example.PdfApplication.ensurePdfBoxInitialized()
            val memSetting = com.tom_roush.pdfbox.io.MemoryUsageSetting.setupTempFileOnly()
            sourceDoc = if (!password.isNullOrBlank()) {
                PDDocument.load(sourceFile, password, memSetting)
            } else {
                PDDocument.load(sourceFile, memSetting)
            }

            val totalSourcePages = sourceDoc.numberOfPages
            newDoc = PDDocument(memSetting)

            val total = pages.size
            for (i in pages.indices) {
                if (isCancelled()) throw java.util.concurrent.CancellationException("Operation cancelled")
                val item = pages[i]
                val origIdx = item.originalPageIndex

                if (origIdx in 0 until totalSourcePages) {
                    onProgress(i + 1, total, "Organizing page ${i + 1} of $total...")
                    val srcPage = sourceDoc.getPage(origIdx)
                    val importedPage = newDoc.importPage(srcPage)

                    if (item.rotationOffset % 360 != 0) {
                        val currentRotation = importedPage.rotation
                        val newRotation = (currentRotation + item.rotationOffset % 360 + 360) % 360
                        importedPage.rotation = newRotation
                    }
                }
            }

            if (newDoc.numberOfPages <= 0) {
                throw IllegalStateException("No valid pages were included in the organized PDF.")
            }

            destFile.parentFile?.mkdirs()
            newDoc.save(destFile)

            if (!destFile.exists() || destFile.length() <= 0) {
                throw IllegalStateException("Failed to write organized PDF.")
            }

            PdfUtils.validatePdf(destFile)
            return destFile
        } finally {
            try { newDoc?.close() } catch (ignored: Exception) {}
            try { sourceDoc?.close() } catch (ignored: Exception) {}
        }
    }

    /**
     * Extracts selected pages into a new standalone PDF document.
     */
    fun extractPages(
        sourceFile: File,
        selectedPages: List<OrganizePageItem>,
        destFile: File,
        password: String? = null,
        onProgress: (Int, Int, String) -> Unit = { _, _, _ -> },
        isCancelled: () -> Boolean = { false }
    ): File {
        return saveOrganizedPdf(sourceFile, selectedPages, destFile, password, onProgress, isCancelled)
    }
}
