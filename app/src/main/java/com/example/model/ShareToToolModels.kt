package com.example.model

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.BrandingWatermark
import androidx.compose.material.icons.automirrored.filled.CallMerge
import androidx.compose.material.icons.filled.AddLink
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import java.io.File

enum class ShareFileFormat(val label: String, val badge: String) {
    PDF("PDF Document", "PDF"),
    DOCX("Microsoft Word Document", "DOCX"),
    RASTER_IMAGE("Image File", "IMAGE"),
    AVIF("AVIF Image", "AVIF"),
    SPREADSHEET("Spreadsheet", "SHEET"),
    UNSUPPORTED("Unsupported Format", "UNKNOWN")
}

enum class ShareSourceOrigin(val label: String) {
    TOOL_RESULT("Completed Tool Output"),
    PDF_TO_IMAGES_BATCH("PDF to Images Output"),
    PDF_TO_IMAGES_SINGLE("Extracted Image"),
    EXCEL_RESULT_CARD("Excel to PDF Output"),
    RECENT_GENERATIONS("Recent Generations")
}

enum class ShareToolDestination(
    val id: String,
    val title: String,
    val subtitle: String,
    val badge: String,
    val badgeColor: Color,
    val icon: ImageVector,
    val iconTint: Color,
    val acceptedFormats: Set<ShareFileFormat>,
    val supportsMultiple: Boolean,
    val targetScreen: Screen
) {
    PDF_COMPRESSION(
        id = "pdf_compression",
        title = "PDF Compression",
        subtitle = "Shrink PDF size cleanly while keeping links & readability",
        badge = "Smart Shrink",
        badgeColor = Color(0xFF8B5CF6),
        icon = Icons.Default.Compress,
        iconTint = Color(0xFF8B5CF6),
        acceptedFormats = setOf(ShareFileFormat.PDF),
        supportsMultiple = false,
        targetScreen = Screen.PDF_COMPRESSION
    ),
    PDF_EDITOR(
        id = "pdf_editor",
        title = "PDF Editor",
        subtitle = "Add text, images, drawings, highlights, shapes & whiteout",
        badge = "Full Suite",
        badgeColor = Color(0xFF06B6D4),
        icon = Icons.Default.EditNote,
        iconTint = Color(0xFF06B6D4),
        acceptedFormats = setOf(ShareFileFormat.PDF),
        supportsMultiple = false,
        targetScreen = Screen.PDF_EDITOR
    ),
    PDF_SIGN(
        id = "pdf_sign",
        title = "PDF Sign",
        subtitle = "Draw, type calligraphic signatures or stamp transparent seals",
        badge = "Vector Stamp",
        badgeColor = Color(0xFFF43F5E),
        icon = Icons.Default.Draw,
        iconTint = Color(0xFFF43F5E),
        acceptedFormats = setOf(ShareFileFormat.PDF),
        supportsMultiple = false,
        targetScreen = Screen.PDF_SIGN
    ),
    WATERMARK_PDF(
        id = "watermark_pdf",
        title = "Watermark PDF",
        subtitle = "Stamp text or logo watermarks with opacity, angle & page rules",
        badge = "Text & Image",
        badgeColor = Color(0xFF0D9488),
        icon = Icons.AutoMirrored.Filled.BrandingWatermark,
        iconTint = Color(0xFF0D9488),
        acceptedFormats = setOf(ShareFileFormat.PDF),
        supportsMultiple = false,
        targetScreen = Screen.WATERMARK_PDF
    ),
    PDF_ORGANIZER(
        id = "pdf_organize",
        title = "PDF Organizer",
        subtitle = "Reorder, rotate 90°, delete or extract individual PDF pages",
        badge = "Organize",
        badgeColor = Color(0xFF6366F1),
        icon = Icons.Default.GridView,
        iconTint = Color(0xFF6366F1),
        acceptedFormats = setOf(ShareFileFormat.PDF),
        supportsMultiple = false,
        targetScreen = Screen.PDF_ORGANIZE
    ),
    PDF_MERGE(
        id = "merge_pdf",
        title = "PDF Merge",
        subtitle = "Combine with other PDFs while preserving text & vector links",
        badge = "Multi-file",
        badgeColor = Color(0xFFEF4444),
        icon = Icons.AutoMirrored.Filled.CallMerge,
        iconTint = Color(0xFFEF4444),
        acceptedFormats = setOf(ShareFileFormat.PDF),
        supportsMultiple = true,
        targetScreen = Screen.MERGE_PDF
    ),
    HYPERLINK_PDF(
        id = "hyperlink_pdf",
        title = "Hyperlink",
        subtitle = "Place interactive clickable URL links onto PDF pages",
        badge = "Interactive",
        badgeColor = Color(0xFF0284C7),
        icon = Icons.Default.AddLink,
        iconTint = Color(0xFF0284C7),
        acceptedFormats = setOf(ShareFileFormat.PDF),
        supportsMultiple = false,
        targetScreen = Screen.HYPERLINK_TOOL
    ),
    PDF_TO_IMAGES(
        id = "pdf_to_images",
        title = "PDF to Images",
        subtitle = "Extract embedded original images or render pages to PNG/JPG",
        badge = "Extract + PNG",
        badgeColor = Color(0xFF06B6D4),
        icon = Icons.Default.PhotoLibrary,
        iconTint = Color(0xFF06B6D4),
        acceptedFormats = setOf(ShareFileFormat.PDF),
        supportsMultiple = false,
        targetScreen = Screen.PDF_TO_IMAGES
    ),
    PDF_TO_WORD(
        id = "pdf_to_word",
        title = "PDF to Word",
        subtitle = "Convert this PDF into an editable Word (.docx) document",
        badge = "PDF → DOCX",
        badgeColor = Color(0xFF3B82F6),
        icon = Icons.Default.SwapHoriz,
        iconTint = Color(0xFF3B82F6),
        acceptedFormats = setOf(ShareFileFormat.PDF),
        supportsMultiple = false,
        targetScreen = Screen.WORD_CONVERTER
    ),
    PDF_PROTECT(
        id = "pdf_protect",
        title = "PDF Protect",
        subtitle = "Encrypt with AES-256 opening password protection",
        badge = "AES-256",
        badgeColor = Color(0xFF10B981),
        icon = Icons.Default.Security,
        iconTint = Color(0xFF10B981),
        acceptedFormats = setOf(ShareFileFormat.PDF),
        supportsMultiple = false,
        targetScreen = Screen.PDF_PROTECT
    ),
    PDF_UNLOCK(
        id = "pdf_unlock",
        title = "PDF Unlock",
        subtitle = "Remove password protection & security restrictions",
        badge = "Unlock",
        badgeColor = Color(0xFFF59E0B),
        icon = Icons.Default.LockOpen,
        iconTint = Color(0xFFF59E0B),
        acceptedFormats = setOf(ShareFileFormat.PDF),
        supportsMultiple = false,
        targetScreen = Screen.PDF_UNLOCK
    ),
    WORD_TO_PDF(
        id = "word_to_pdf",
        title = "Word to PDF",
        subtitle = "Convert Microsoft Word (.docx) file into a standard PDF",
        badge = "DOCX → PDF",
        badgeColor = Color(0xFF3B82F6),
        icon = Icons.Default.SwapHoriz,
        iconTint = Color(0xFF3B82F6),
        acceptedFormats = setOf(ShareFileFormat.DOCX),
        supportsMultiple = false,
        targetScreen = Screen.WORD_CONVERTER
    ),
    IMAGES_TO_PDF(
        id = "image_to_pdf",
        title = "Images to PDF",
        subtitle = "Convert image(s) into a PDF preserving original resolution",
        badge = "Lossless",
        badgeColor = Color(0xFF10B981),
        icon = Icons.Default.Image,
        iconTint = Color(0xFF10B981),
        acceptedFormats = setOf(ShareFileFormat.RASTER_IMAGE),
        supportsMultiple = true,
        targetScreen = Screen.IMAGE_TO_PDF
    ),
    IMAGES_COMPRESSION(
        id = "image_compression",
        title = "Images Compression",
        subtitle = "Compress image(s) cleanly with adjustable quality settings",
        badge = "Batch",
        badgeColor = Color(0xFF6366F1),
        icon = Icons.Default.Compress,
        iconTint = Color(0xFF6366F1),
        acceptedFormats = setOf(ShareFileFormat.RASTER_IMAGE),
        supportsMultiple = true,
        targetScreen = Screen.IMAGE_COMPRESSION
    ),
    HYPERLINK_IMAGE(
        id = "hyperlink_image",
        title = "Hyperlink (Clickable Image)",
        subtitle = "Turn image(s) into clickable links inside a PDF",
        badge = "Interactive",
        badgeColor = Color(0xFF0284C7),
        icon = Icons.Default.AddLink,
        iconTint = Color(0xFF0284C7),
        acceptedFormats = setOf(ShareFileFormat.RASTER_IMAGE),
        supportsMultiple = true,
        targetScreen = Screen.HYPERLINK_TOOL
    ),
    DOCUMENT_SCANNER(
        id = "doc_scanner",
        title = "Document Scanner",
        subtitle = "Apply 4-corner perspective warp & crisp document filters",
        badge = "Warp & Filter",
        badgeColor = Color(0xFF14B8A6),
        icon = Icons.Default.DocumentScanner,
        iconTint = Color(0xFF14B8A6),
        acceptedFormats = setOf(ShareFileFormat.RASTER_IMAGE),
        supportsMultiple = true,
        targetScreen = Screen.DOCUMENT_SCANNER_MANAGER
    ),
    AVIF_TO_PDF(
        id = "avif_to_pdf",
        title = "AVIF to PDF",
        subtitle = "Decode & convert AVIF image(s) into high-quality PDF pages",
        badge = "AVIF 700+",
        badgeColor = Color(0xFFD97706),
        icon = Icons.Default.Collections,
        iconTint = Color(0xFFD97706),
        acceptedFormats = setOf(ShareFileFormat.AVIF),
        supportsMultiple = true,
        targetScreen = Screen.AVIF_TO_PDF
    ),
    EXCEL_TO_PDF(
        id = "excel_to_pdf",
        title = "Excel to PDF",
        subtitle = "Convert spreadsheet (.xlsx, .xls, .csv) to clean vector PDF",
        badge = "XLSX + CSV",
        badgeColor = Color(0xFF10B981),
        icon = Icons.Default.TableChart,
        iconTint = Color(0xFF10B981),
        acceptedFormats = setOf(ShareFileFormat.SPREADSHEET),
        supportsMultiple = false,
        targetScreen = Screen.EXCEL_TO_PDF
    )
}

data class ShareTransferPayload(
    val files: List<File>,
    val detectedFormat: ShareFileFormat,
    val displayName: String,
    val totalSizeBytes: Long,
    val pageCount: Int = 0,
    val isPdfEncrypted: Boolean = false,
    val origin: ShareSourceOrigin = ShareSourceOrigin.TOOL_RESULT,
    val sourceToolScreen: Screen? = null,
    val companionThumbnail: File? = null
) {
    val fileCount: Int get() = files.size
    val primaryFile: File? get() = files.firstOrNull()
}

sealed interface ShareTransferState {
    data object Idle : ShareTransferState
    data class Preparing(val message: String = "Validating file...") : ShareTransferState
    data class Transferring(val destination: ShareToolDestination) : ShareTransferState
    data class Error(val message: String) : ShareTransferState
}
