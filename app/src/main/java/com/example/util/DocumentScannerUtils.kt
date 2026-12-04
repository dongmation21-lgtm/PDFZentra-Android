package com.example.util

import android.graphics.Bitmap
import com.example.model.QuadPoints
import com.example.model.ScanAdjustmentParams
import com.example.model.ScanEnhancementMode
import java.io.File

/**
 * Facade delegating document corner detection to [DocumentVisionDetector] and
 * perspective warp + enhancement processing to [DocumentImageProcessor], while preserving
 * existing method signatures used across the app and test suites.
 */
object DocumentScannerUtils {

    fun detectDocumentCorners(bitmap: Bitmap): QuadPoints {
        return DocumentVisionDetector.detectDocumentCorners(bitmap)
    }

    fun detectDocumentCornersOrNull(bitmap: Bitmap): QuadPoints? {
        return DocumentVisionDetector.detectDocumentQuadOrNull(bitmap)?.quad
    }

    fun applyEnhancementFilter(source: Bitmap, mode: ScanEnhancementMode): Bitmap {
        return DocumentImageProcessor.applyEnhancement(source, mode)
    }

    fun applyEnhancementFilter(
        source: Bitmap,
        mode: ScanEnhancementMode,
        adjustments: ScanAdjustmentParams
    ): Bitmap {
        return DocumentImageProcessor.applyEnhancement(source, mode, adjustments)
    }

    fun processAndSaveScannedPage(
        sourceBitmap: Bitmap,
        corners: QuadPoints,
        rotationDegrees: Int,
        mode: ScanEnhancementMode,
        destFile: File
    ): Boolean {
        return DocumentImageProcessor.processAndSaveScannedPage(
            sourceBitmap = sourceBitmap,
            corners = corners,
            rotationDegrees = rotationDegrees,
            mode = mode,
            destFile = destFile
        )
    }

    fun processAndSaveScannedPage(
        sourceBitmap: Bitmap,
        corners: QuadPoints,
        rotationDegrees: Int,
        mode: ScanEnhancementMode,
        adjustments: ScanAdjustmentParams,
        destFile: File,
        warpedMasterDest: File? = null
    ): Boolean {
        return DocumentImageProcessor.processAndSaveScannedPage(
            sourceBitmap = sourceBitmap,
            corners = corners,
            rotationDegrees = rotationDegrees,
            mode = mode,
            destFile = destFile,
            adjustments = adjustments,
            warpedMasterDest = warpedMasterDest
        )
    }
}
