package com.example.model

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.Immutable
import java.io.File
import java.util.UUID

@Immutable
data class RecentFileMeta(
    val lastModified: Long,
    val sizeBytes: Long,
    val formattedSize: String,
    val formattedDate: String,
    val formattedDateTime: String
)

data class ImageItem(
    val id: String = UUID.randomUUID().toString(),
    val uri: Uri,
    val name: String,
    val sizeBytes: Long,
    val mimeType: String,
    val width: Int = 0,
    val height: Int = 0,
    val isAnimated: Boolean = false,
    val frameCount: Int = 1,
    val durationMs: Long = 0L
)

data class PdfItem(
    val id: String = UUID.randomUUID().toString(),
    val uri: Uri,
    val name: String,
    val sizeBytes: Long,
    val pageCount: Int
)

data class PdfHyperlink(
    val id: String = UUID.randomUUID().toString(),
    val pageIndex: Int,
    val url: String,
    val xPercent: Float, // 0.0 .. 1.0 from left
    val yPercent: Float, // 0.0 .. 1.0 from top
    val widthPercent: Float, // 0.0 .. 1.0
    val heightPercent: Float // 0.0 .. 1.0
)

data class OperationProgress(
    val isRunning: Boolean = false,
    val title: String = "",
    val current: Int = 0,
    val total: Int = 0,
    val detail: String = ""
) {
    val progressFraction: Float
        get() = if (total > 0) (current.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
}

data class OperationResult(
    val title: String,
    val message: String,
    val isSuccess: Boolean,
    val file: File? = null,
    val fileSizeBytes: Long = 0L,
    val originalSizeBytes: Long = 0L,
    val pageCount: Int = 0,
    val itemsProcessed: Int = 0,
    val compressedFiles: List<File> = emptyList(),
    val companionThumbnail: File? = null
)

enum class ThumbnailSlot(val key: String, val displayName: String) {
    SLOT_A("slot_a", "Thumbnail A"),
    SLOT_B("slot_b", "Thumbnail B")
}

enum class ThumbnailSelection {
    NONE,
    SLOT_A,
    SLOT_B
}

data class SavedThumbnailInfo(
    val slot: ThumbnailSlot,
    val file: File?,
    val originalName: String = "",
    val timestampMs: Long = 0L,
    val sizeBytes: Long = 0L,
    val width: Int = 0,
    val height: Int = 0
) {
    val isConfigured: Boolean
        get() = file != null && file.exists() && file.length() > 0

    val title: String
        get() = originalName.ifEmpty { if (slot == ThumbnailSlot.SLOT_A) "Thumbnail A" else "Thumbnail B" }

    val timestamp: Long
        get() = timestampMs
}

enum class Screen {
    SPLASH,
    MAIN,
    IMAGE_TO_PDF,
    IMAGE_COMPRESSION,
    MERGE_PDF,
    HYPERLINK_TOOL,
    DOCUMENT_SCANNER_CAMERA,
    DOCUMENT_SCANNER_CROP,
    DOCUMENT_SCANNER_EDIT,
    DOCUMENT_SCANNER_MANAGER,
    PDF_COMPRESSION,
    PDF_PROTECT,
    PDF_UNLOCK,
    PDF_EDITOR,
    WORD_CONVERTER,
    PDF_SIGN,
    WATERMARK_PDF,
    PDF_ORGANIZE,
    EXCEL_TO_PDF,
    PDF_TO_IMAGES,
    AVIF_TO_PDF,
    IMAGE_CONVERTER,
    SHARE_TO_TOOL,
    PDF_TO_EXCEL,
    OCR_PDF,
    ADD_PAGE_NUMBERS
}

enum class ExcelPageOrientation(val label: String) {
    AUTO("Auto Orientation"),
    PORTRAIT("Portrait"),
    LANDSCAPE("Landscape")
}

enum class ExcelPageSize(val label: String, val widthPt: Float, val heightPt: Float) {
    A4("A4 (210 × 297 mm)", 595.28f, 841.89f),
    A3("A3 (297 × 420 mm)", 841.89f, 1190.55f),
    LETTER("Letter (8.5 × 11 in)", 612.0f, 792.0f),
    LEGAL("Legal (8.5 × 14 in)", 612.0f, 1008.0f)
}

enum class ExcelPageScaling(val label: String, val description: String) {
    FIT_COLUMNS_ON_ONE_PAGE("Fit Columns to Page", "Fit all columns across one page width"),
    FIT_SHEET_ON_ONE_PAGE("Fit Entire Sheet", "Fit full worksheet onto a single page"),
    FIT_TO_PAGE_WIDTH("Fit to Page Width", "Scale columns to fit, rows flow across pages"),
    PRESERVE_ORIGINAL("Original Scale", "Preserve 100% cell dimensions and proportions")
}

enum class ExcelMarginOption(val label: String, val leftPt: Float, val topPt: Float, val rightPt: Float, val bottomPt: Float) {
    NORMAL("Normal", 36f, 36f, 36f, 36f),
    NARROW("Narrow", 18f, 18f, 18f, 18f),
    WIDE("Wide", 54f, 54f, 54f, 54f)
}

enum class ExcelPageNumberPosition(val label: String) {
    NONE("None"),
    BOTTOM_CENTER("Bottom Center"),
    BOTTOM_RIGHT("Bottom Right"),
    TOP_RIGHT("Top Right")
}

data class ExcelSheetInfo(
    val sheetIndex: Int,
    val name: String,
    val rowCount: Int,
    val colCount: Int,
    val isSelected: Boolean = true
)

data class ExcelConversionSettings(
    val selectedSheets: Set<Int> = emptySet(),
    val orientation: ExcelPageOrientation = ExcelPageOrientation.AUTO,
    val pageSize: ExcelPageSize = ExcelPageSize.A4,
    val scaling: ExcelPageScaling = ExcelPageScaling.FIT_COLUMNS_ON_ONE_PAGE,
    val marginOption: ExcelMarginOption = ExcelMarginOption.NORMAL,
    val includeGridlines: Boolean = true,
    val includeHeadings: Boolean = false,
    val repeatHeaderRows: Boolean = true,
    val headerRowCount: Int = 1,
    val pageNumberPosition: ExcelPageNumberPosition = ExcelPageNumberPosition.BOTTOM_CENTER,
    val customFilename: String = ""
)

data class ExcelWorkbookInfo(
    val id: String = UUID.randomUUID().toString(),
    val uri: Uri,
    val name: String,
    val sizeBytes: Long,
    val format: String,
    val sheets: List<ExcelSheetInfo> = emptyList(),
    val isEncrypted: Boolean = false
)

enum class WordConversionMode(val title: String, val subtitle: String) {
    PDF_TO_WORD("PDF to Word", "Convert PDF documents into editable Microsoft Word (.docx) files"),
    WORD_TO_PDF("Word to PDF", "Convert Microsoft Word (.docx) documents into PDF files")
}

data class WordConverterItem(
    val id: String = UUID.randomUUID().toString(),
    val uri: Uri,
    val name: String,
    val sizeBytes: Long,
    val pageCount: Int = 0,
    val isDocx: Boolean = false,
    val isEncrypted: Boolean = false,
    val isScannedPdf: Boolean = false
)

enum class EditorTool(val label: String) {
    VIEW("Navigate"),
    SELECT("Select"),
    TEXT("Text"),
    IMAGE("Image"),
    DRAW("Draw"),
    HIGHLIGHT("Highlight"),
    UNDERLINE("Underline"),
    STRIKETHROUGH("Strike"),
    SHAPE("Shapes"),
    WHITEOUT("Whiteout"),
    HYPERLINK("Link")
}

enum class EditorShapeType(val label: String) {
    RECTANGLE("Rectangle"),
    CIRCLE("Circle"),
    ELLIPSE("Ellipse"),
    LINE("Line"),
    ARROW("Arrow")
}

enum class EditorElementType {
    TEXT,
    IMAGE,
    DRAW_PATH,
    HIGHLIGHT,
    UNDERLINE,
    STRIKETHROUGH,
    SHAPE,
    WHITEOUT,
    HYPERLINK
}

data class PointF2D(val x: Float, val y: Float)

data class EditorElement(
    val id: String = UUID.randomUUID().toString(),
    val pageIndex: Int,
    val type: EditorElementType,
    val normX: Float,
    val normY: Float,
    val normWidth: Float = 0.3f,
    val normHeight: Float = 0.08f,
    val rotationDeg: Float = 0f,

    // Text properties
    val text: String = "",
    val fontSizePt: Float = 14f,
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val isUnderline: Boolean = false,
    val isStrikethrough: Boolean = false,
    val textAlign: String = "LEFT", // LEFT, CENTER, RIGHT

    // Styling & Colors
    val colorArgb: Long = 0xFF000000L,
    val fillColorArgb: Long? = null,
    val strokeWidthPt: Float = 2f,
    val opacity: Float = 1.0f,

    // Image properties
    val imageUri: Uri? = null,
    val imageFile: File? = null,

    // Drawing paths (normalized points 0..1 relative to page width/height)
    val pathPoints: List<PointF2D> = emptyList(),

    // Shape properties
    val shapeType: EditorShapeType = EditorShapeType.RECTANGLE,

    // Hyperlink target
    val targetUrl: String = "",

    // Stable page binding & Layer controls
    val pageId: String = "",
    val isVisible: Boolean = true,
    val isLocked: Boolean = false
)

sealed interface EditorCommand {
    data class AddElement(val element: EditorElement) : EditorCommand
    data class RemoveElement(val element: EditorElement) : EditorCommand
    data class ModifyElement(val before: EditorElement, val after: EditorElement) : EditorCommand
    data class ReorderElements(val before: List<EditorElement>, val after: List<EditorElement>) : EditorCommand
    data class RotatePage(val pageIndex: Int, val oldRot: Int, val newRot: Int, val pageId: String = "") : EditorCommand
    data class DeletePage(val pageIndex: Int, val pageId: String = "") : EditorCommand
    data class RestorePage(val pageIndex: Int, val pageId: String = "") : EditorCommand
    data class InsertPage(val atIndex: Int, val isBlank: Boolean, val imageFile: File? = null, val pageId: String = "") : EditorCommand
    data class DuplicatePage(val sourcePageIndex: Int, val newPageIndex: Int, val pageId: String = "") : EditorCommand
    data class PageSnapshot(
        val beforePages: List<EditorPageItem>,
        val afterPages: List<EditorPageItem>,
        val beforeElements: List<EditorElement>,
        val afterElements: List<EditorElement>,
        val beforePageIndex: Int,
        val afterPageIndex: Int
    ) : EditorCommand
}

data class EditorPageItem(
    val pageIndex: Int,
    val rotation: Int = 0,
    val widthPt: Float = 595.275f,
    val heightPt: Float = 841.889f,
    val isDeleted: Boolean = false,
    val isNewlyInserted: Boolean = false,
    val insertedImageFile: File? = null,
    val pageId: String = UUID.randomUUID().toString(),
    val baseRotation: Int = 0
)

data class PdfUnlockItem(
    val id: String = UUID.randomUUID().toString(),
    val uri: Uri,
    val name: String,
    val sizeBytes: Long,
    val pageCount: Int = 0,
    val isEncrypted: Boolean = true
)

data class PdfProtectItem(
    val id: String = UUID.randomUUID().toString(),
    val uri: Uri,
    val name: String,
    val sizeBytes: Long,
    val pageCount: Int,
    val isAlreadyEncrypted: Boolean = false
)

enum class PdfCompressionLevel(
    val label: String,
    val description: String,
    val imageQuality: Int,
    val maxImageDimension: Int
) {
    LOW(
        label = "High Quality",
        description = "Light compression. Best visual fidelity (85% image quality).",
        imageQuality = 85,
        maxImageDimension = 2400
    ),
    BALANCED(
        label = "Balanced",
        description = "Recommended. Practical balance between size & quality (65% quality).",
        imageQuality = 65,
        maxImageDimension = 1800
    ),
    HIGH(
        label = "Smallest Size",
        description = "Maximum compression. Aggressive size reduction (45% quality).",
        imageQuality = 45,
        maxImageDimension = 1200
    )
}

enum class ScanEnhancementMode(val label: String) {
    ORIGINAL("Original"),
    AUTO_DOCUMENT("Auto Enhance"),
    COLOR("Color"),
    GRAYSCALE("Grayscale"),
    BLACK_AND_WHITE("B & W"),
    CLEANUP("Cleanup")
}

enum class CropAdjustmentMode(val label: String) {
    FOUR_CORNER("4-Corner"),
    FOUR_SIDE("4-Side")
}

enum class ScanEdgeSide {
    TOP,
    BOTTOM,
    LEFT,
    RIGHT
}

enum class ScanExportQuality(
    val label: String,
    val description: String,
    val jpegQuality: Int,
    val maxDimension: Int
) {
    HIGH("High", "Crisp text & details (2400px, 95%)", 95, 2400),
    BALANCED("Balanced", "Sharp & smaller file (1800px, 82%)", 82, 1800),
    COMPACT("Compact", "Compact sharing size (1280px, 68%)", 68, 1280)
}

enum class CameraScanStatus(val message: String) {
    LOOKING("Looking for document..."),
    DETECTED("Document detected."),
    HOLD_STEADY("Hold steady..."),
    CAPTURING("Capturing..."),
    NOT_DETECTED("Document not detected. Try manual capture.")
}

data class ScanCornerPoint(
    val x: Float, // Normalized 0f .. 1f
    val y: Float  // Normalized 0f .. 1f
)

data class QuadPoints(
    val topLeft: ScanCornerPoint = ScanCornerPoint(0.08f, 0.08f),
    val topRight: ScanCornerPoint = ScanCornerPoint(0.92f, 0.08f),
    val bottomRight: ScanCornerPoint = ScanCornerPoint(0.92f, 0.92f),
    val bottomLeft: ScanCornerPoint = ScanCornerPoint(0.08f, 0.92f)
)

data class LiveDocumentDetectionState(
    val status: CameraScanStatus = CameraScanStatus.LOOKING,
    val detectedQuad: QuadPoints? = null,
    val confidence: Float = 0f,
    val stabilityProgress: Float = 0f,
    val isDocumentLocked: Boolean = false
)

data class ScanAdjustmentParams(
    val brightness: Float = 0f,   // -80f .. +80f
    val contrast: Float = 1.0f,   // 0.5f .. 2.0f
    val sharpness: Float = 0f     // 0f .. 1.0f
)

data class ScannedPageItem(
    val id: String = UUID.randomUUID().toString(),
    val rawImageFile: File,
    val processedImageFile: File,
    val warpedMasterFile: File? = null,
    val corners: QuadPoints = QuadPoints(),
    val autoDetectedCorners: QuadPoints? = null,
    val rotationDegrees: Int = 0,
    val enhancementMode: ScanEnhancementMode = ScanEnhancementMode.AUTO_DOCUMENT,
    val brightness: Float = 0f,
    val contrast: Float = 1.0f,
    val sharpness: Float = 0f,
    val width: Int = 0,
    val height: Int = 0
)

enum class AppTheme(
    val title: String,
    val subtitle: String,
    val colorHex: Long,
    val previewBgHex: Long,
    val secondaryHex: Long,
    val isDark: Boolean
) {
    DARK_BLUE(
        title = "Dark Blue",
        subtitle = "Deep Navy & Royal Blue",
        colorHex = 0xFF2864E8,
        previewBgHex = 0xFF0D1830,
        secondaryHex = 0xFF3B82F6,
        isDark = true
    ),
    LIGHT_PROFESSIONAL(
        title = "Light Professional",
        subtitle = "Clean White & Cobalt Blue",
        colorHex = 0xFF1D4ED8,
        previewBgHex = 0xFFF1F5F9,
        secondaryHex = 0xFF0284C7,
        isDark = false
    ),
    GOLD_RED(
        title = "Gold & Red",
        subtitle = "Obsidian & Luxury Gold",
        colorHex = 0xFFF59E0B,
        previewBgHex = 0xFF1A1313,
        secondaryHex = 0xFFDC2626,
        isDark = true
    ),
    EMERALD_GRAPHITE(
        title = "Emerald Graphite",
        subtitle = "Deep Charcoal & Refined Emerald",
        colorHex = 0xFF059669,
        previewBgHex = 0xFF161B19,
        secondaryHex = 0xFF14B8A6,
        isDark = true
    );

    val displayName: String get() = title
}

enum class ImageToPdfMode {
    ORIGINAL_NO_COMPRESSION,
    COMPRESSED
}

enum class ImageToPdfPageSize(val label: String, val description: String) {
    ORIGINAL_DIMENSIONS("Same size as image", "Original image dimensions, perfect for Manga, Comics, and mixed aspect ratios"),
    A4("A4 Standard", "Fit to standard A4 (210 × 297 mm) paper size"),
    US_LETTER("US Letter", "Fit to standard US Letter (8.5 × 11 in) paper size")
}

enum class AnimatedContentMode(val label: String, val description: String) {
    FLIPBOOK_SMOOTH(
        "Flipbook (Smooth / Balanced)",
        "Sample up to 12 frames per animation. Keeps PDF compact while maintaining fluid motion."
    ),
    FLIPBOOK_ALL_FRAMES(
        "Flipbook (All Frames)",
        "Convert every animation frame into consecutive PDF pages. Reading/swiping through displays full motion."
    ),
    POSTER_FRAME(
        "Poster (First Frame Only)",
        "Convert only the first frame into a single static PDF page."
    )
}

data class OrganizePageItem(
    val id: String = UUID.randomUUID().toString(),
    val originalPageIndex: Int,
    val rotationOffset: Int = 0, // 0, 90, 180, 270
    val isSelected: Boolean = false,
    val thumbnail: Bitmap? = null
)

enum class CompressionQualityPreset(val label: String, val quality: Int) {
    LOW("Small Size (40%)", 40),
    MEDIUM("Balanced (65%)", 65),
    HIGH("High Quality (80%)", 80),
    MAXIMUM("Max Quality (92%)", 92)
}

enum class HyperlinkToolMode(val label: String) {
    ADD_HYPERLINK("Add Hyperlink"),
    MAKE_IMAGE_CLICKABLE("Make Image Clickable")
}

data class ClickableImageItem(
    val id: String = UUID.randomUUID().toString(),
    val uri: Uri,
    val name: String,
    val sizeBytes: Long,
    val url: String = "https://",
    val xPercent: Float = 0f,
    val yPercent: Float = 0f,
    val widthPercent: Float = 1f,
    val heightPercent: Float = 1f
)

data class OversizedPdfState(
    val file: File,
    val sizeBytes: Long,
    val isClickableImages: Boolean = true
)

enum class SignatureCreationMode(val label: String) {
    DRAW("Draw Signature"),
    TYPE("Type Signature"),
    IMAGE("Import Signature Image")
}

enum class TypedSignatureStyle(val displayName: String) {
    CURSIVE("Cursive Script"),
    CALLIGRAPHY("Formal Calligraphy"),
    CASUAL("Casual Monoline"),
    DATE_STAMP("Name & Date Stamp")
}

data class SignatureItem(
    val id: String = UUID.randomUUID().toString(),
    val pageIndex: Int,
    val normX: Float, // 0.0 .. 1.0 from left of visible page
    val normY: Float, // 0.0 .. 1.0 from top of visible page
    val normWidth: Float = 0.35f, // 0.0 .. 1.0 of visible page width
    val normHeight: Float = 0.12f, // 0.0 .. 1.0 of visible page height
    val rotationDeg: Float = 0f,
    val bitmapFile: File,
    val mode: SignatureCreationMode,
    val label: String = "Signature"
)

data class SavedSignature(
    val id: String = UUID.randomUUID().toString(),
    val file: File,
    val mode: SignatureCreationMode,
    val label: String,
    val timestamp: Long = System.currentTimeMillis()
)

enum class WatermarkType {
    TEXT,
    IMAGE
}

enum class WatermarkLayer(val label: String) {
    IN_FRONT("In Front"),
    BEHIND("Behind")
}

enum class WatermarkPageScope(val label: String) {
    ALL("All Pages"),
    ODD_ONLY("Odd Pages"),
    EVEN_ONLY("Even Pages"),
    CUSTOM_RANGE("Custom Range")
}

enum class WatermarkPosition(val label: String) {
    CENTER("Center"),
    TOP("Top"),
    BOTTOM("Bottom"),
    TILE("Tiled")
}

enum class WatermarkFont(val label: String) {
    HELVETICA("Helvetica"),
    HELVETICA_BOLD("Helvetica Bold"),
    TIMES_ROMAN("Times Roman"),
    TIMES_BOLD("Times Bold"),
    COURIER("Courier"),
    COURIER_BOLD("Courier Bold")
}

data class WatermarkConfig(
    val type: WatermarkType = WatermarkType.TEXT,
    val text: String = "CONFIDENTIAL",
    val font: WatermarkFont = WatermarkFont.HELVETICA_BOLD,
    val fontSizePt: Float = 54f,
    val colorArgb: Long = 0xFFDC2626L, // Crimson Primary Red by default
    val opacity: Float = 0.35f, // 0.1 .. 1.0
    val rotationDeg: Float = 45f, // -180 .. 180
    val position: WatermarkPosition = WatermarkPosition.CENTER,
    val layer: WatermarkLayer = WatermarkLayer.IN_FRONT,
    val imageUri: Uri? = null,
    val imageFile: File? = null,
    val imageScale: Float = 0.45f, // 0.1 .. 0.9 of page width
    val pageScope: WatermarkPageScope = WatermarkPageScope.ALL,
    val customPageRange: String = ""
)

data class BulkDeleteResult(
    val requestedCount: Int,
    val deletedFiles: List<File>,
    val missingFiles: List<File> = emptyList(),
    val failedFiles: List<Pair<File, String>> = emptyList(),
    val message: String
) {
    val deletedCount: Int get() = deletedFiles.size
    val failedCount: Int get() = failedFiles.size
    val hasFailures: Boolean get() = failedFiles.isNotEmpty()
    val isFullSuccess: Boolean get() = failedFiles.isEmpty() && (deletedFiles.isNotEmpty() || missingFiles.isNotEmpty())
}

enum class PdfToImagesMode(
    val label: String,
    val badge: String,
    val description: String
) {
    EXTRACT_ORIGINAL_IMAGES(
        label = "Original Image Extraction",
        badge = "Zero Re-encoding",
        description = "Inspects PDF image objects directly and extracts embedded JPEGs byte-for-byte without downscaling or recompression."
    ),
    FULL_PAGE_TO_IMAGES(
        label = "Full Page to Images",
        badge = "Complete Page Render",
        description = "Renders every complete PDF page including text, vector graphics, backgrounds, and mixed media at full aspect ratio."
    )
}

enum class PdfToImagesFormat(
    val label: String,
    val extension: String,
    val mimeType: String
) {
    PNG("PNG (Lossless)", "png", "image/png"),
    JPG("JPG", "jpg", "image/jpeg"),
    JPEG("JPEG", "jpeg", "image/jpeg")
}

enum class PdfToImagesResolution(
    val label: String,
    val dpi: Int,
    val description: String
) {
    STANDARD_150("150 DPI", 150, "Fast export & crisp screen viewing"),
    HIGH_200("200 DPI", 200, "Balanced sharpness & reading detail"),
    PRINT_300("300 DPI", 300, "High-definition print & archival quality"),
    ULTRA_450("450 DPI", 450, "Maximum vector & small-text clarity")
}

data class PdfToImagesSourceInfo(
    val id: String = UUID.randomUUID().toString(),
    val uri: Uri,
    val name: String,
    val sizeBytes: Long,
    val pageCount: Int,
    val isEncrypted: Boolean = false
)

data class PdfToImagesSettings(
    val mode: PdfToImagesMode = PdfToImagesMode.EXTRACT_ORIGINAL_IMAGES,
    val format: PdfToImagesFormat = PdfToImagesFormat.PNG,
    val jpegQuality: Int = 98,
    val resolution: PdfToImagesResolution = PdfToImagesResolution.HIGH_200,
    val customFolderUri: Uri? = null,
    val customFolderLabel: String = "App Storage (Pictures/PDFZentra on Save)",
    val password: String = ""
)

data class ExtractedPdfImageResult(
    val id: String = UUID.randomUUID().toString(),
    val file: File,
    val fileName: String,
    val pageNumber: Int,
    val width: Int,
    val height: Int,
    val sizeBytes: Long,
    val mimeType: String,
    val formatLabel: String,
    val isExtractedEmbedded: Boolean,
    val originalFilter: String = ""
)

data class PdfToImagesSummary(
    val mode: PdfToImagesMode,
    val sourceName: String,
    val sourcePageCount: Int,
    val processedPagesCount: Int,
    val outputCount: Int,
    val totalOutputBytes: Long,
    val elapsedMs: Long,
    val outputDirectory: File,
    val customFolderUri: Uri? = null,
    val customFolderLabel: String = "",
    val savedToCustomFolderCount: Int = 0,
    val skippedUnsupportedCount: Int = 0,
    val warningNote: String? = null,
    val images: List<ExtractedPdfImageResult> = emptyList()
) {
    val isExtractedEmbeddedResult: Boolean
        get() = mode == PdfToImagesMode.EXTRACT_ORIGINAL_IMAGES
}

enum class AvifPageSize(val label: String, val widthPt: Float, val heightPt: Float, val subtitle: String) {
    ORIGINAL_IMAGE_SIZE("Original Size", 0f, 0f, "Match image's physical dimensions via DPI"),
    A4("A4", 595.28f, 841.89f, "210 × 297 mm"),
    A3("A3", 841.89f, 1190.55f, "297 × 420 mm"),
    LETTER("Letter", 612f, 792f, "8.5 × 11 in"),
    LEGAL("Legal", 612f, 1008f, "8.5 × 14 in"),
    CUSTOM("Custom", 595.28f, 841.89f, "Custom width & height")
}

enum class AvifDimensionUnit(val label: String, val pointsPerUnit: Float) {
    MILLIMETERS("mm", 72f / 25.4f),
    POINTS("pt", 1f),
    INCHES("in", 72f)
}

enum class AvifImagePlacement(val title: String, val description: String) {
    ORIGINAL_DIMENSIONS("Original Dimensions", "Keep physical DPI size without stretching"),
    FIT_TO_PAGE("Fit to Page", "Scale proportionally to fit inside margins"),
    FILL_PAGE("Fill Page", "Scale proportionally to fill margins cleanly")
}

enum class AvifMargin(val title: String, val defaultPt: Float) {
    NONE("No Margin", 0f),
    SMALL("Small Margin", 18f),
    CUSTOM("Custom Margin", 36f)
}

enum class AvifSourceDpi(val label: String, val dpi: Float) {
    AUTO_96("Auto / 96 DPI", 96f),
    DPI_72("72 DPI (1px=1pt)", 72f),
    DPI_150("150 DPI", 150f),
    DPI_300("300 DPI", 300f)
}

data class AvifPdfSettings(
    val pageSize: AvifPageSize = AvifPageSize.ORIGINAL_IMAGE_SIZE,
    val customWidth: Float = 210f,
    val customHeight: Float = 297f,
    val customUnit: AvifDimensionUnit = AvifDimensionUnit.MILLIMETERS,
    val placement: AvifImagePlacement = AvifImagePlacement.FIT_TO_PAGE,
    val margin: AvifMargin = AvifMargin.NONE,
    val customMarginPt: Float = 24f,
    val sourceDpi: AvifSourceDpi = AvifSourceDpi.AUTO_96,
    val outputFileName: String = "AVIF_Converted.pdf"
)

data class AvifDecodeErrorPrompt(
    val imageIndex: Int,
    val totalImages: Int,
    val fileName: String,
    val reason: String
)

enum class AvifErrorAction {
    SKIP,
    CANCEL
}

enum class CompletionDialogThemeMode(val label: String) {
    AUTOMATIC("Automatic"),
    DARK_BLUE("Dark Blue"),
    LIGHT_PROFESSIONAL("Light Professional"),
    GOLD_RED("Gold & Red"),
    EMERALD_GRAPHITE("Emerald Graphite")
}

enum class CompletionDialogPosition(val label: String) {
    CENTER("Center"),
    TOP("Top"),
    BOTTOM("Bottom")
}

enum class CompletionDialogButtonStyle(val label: String) {
    MIXED("Mixed"),
    FILLED("Filled"),
    OUTLINED("Outlined")
}

data class CompletionDialogConfig(
    val themeMode: CompletionDialogThemeMode = CompletionDialogThemeMode.AUTOMATIC,
    val backgroundOpacityPercent: Int = 88,
    val backgroundBlurPercent: Int = 35,
    val widthPercent: Int = 88,
    val preferredHeightDp: Int = 400,
    val cornerRadiusDp: Int = 26,
    val position: CompletionDialogPosition = CompletionDialogPosition.CENTER,
    val buttonStyle: CompletionDialogButtonStyle = CompletionDialogButtonStyle.MIXED,
    val compactSpacing: Boolean = false,
    val showSuccessTitle: Boolean = true,
    val showFileInfo: Boolean = true
)

enum class ImageSourceFormat(val label: String, val mimeType: String) {
    JPG("JPG", "image/jpeg"),
    PNG("PNG", "image/png"),
    WEBP("WebP", "image/webp"),
    AVIF("AVIF", "image/avif"),
    UNKNOWN("Image", "application/octet-stream");

    fun toTargetFormat(): ImageTargetFormat? = when (this) {
        JPG -> ImageTargetFormat.JPG
        PNG -> ImageTargetFormat.PNG
        WEBP -> ImageTargetFormat.WEBP
        AVIF -> ImageTargetFormat.AVIF
        UNKNOWN -> null
    }
}

enum class ImageTargetFormat(
    val label: String,
    val extension: String,
    val mimeType: String,
    val supportsAlpha: Boolean,
    val supportsLosslessToggle: Boolean,
    val alwaysLossless: Boolean = false,
    val maxDimensionPx: Int = Int.MAX_VALUE
) {
    JPG("JPG", "jpg", "image/jpeg", supportsAlpha = false, supportsLosslessToggle = false),
    PNG("PNG", "png", "image/png", supportsAlpha = true, supportsLosslessToggle = false, alwaysLossless = true),
    WEBP("WebP", "webp", "image/webp", supportsAlpha = true, supportsLosslessToggle = true, maxDimensionPx = 16383),
    AVIF("AVIF", "avif", "image/avif", supportsAlpha = true, supportsLosslessToggle = true)
}

enum class ImageConversionMode(val label: String, val description: String) {
    BULK("Bulk (All Same)", "Apply one target format to every selected image"),
    INDIVIDUAL("Individual (Per Image)", "Assign a separate output format per image")
}

enum class ImageNamingMode(val label: String, val description: String) {
    CUSTOM_NUMBERED("Custom Name + Number", "Sequential zero-padded filenames (e.g., My_Images_001.jpg)"),
    PRESERVE_ORIGINAL("Keep Original Names", "Reuse original filenames with automatic collision suffix")
}

enum class TransparencyFillColor(val label: String, val argb: Int) {
    WHITE("White", android.graphics.Color.WHITE),
    BLACK("Black", android.graphics.Color.BLACK),
    LIGHT_GRAY("Light Gray", android.graphics.Color.rgb(241, 245, 249))
}

enum class OversizedWebpPolicy(val label: String, val description: String) {
    FALLBACK_JPG_100("100% Quality JPG Fallback", "Convert images >16,383 px to 100% JPG instead of failing"),
    STRICT_ERROR("Strict Format Limit", "Report an error when dimensions exceed WebP's 16,383 px cap")
}

data class ImageConverterItem(
    val id: String = UUID.randomUUID().toString(),
    val uri: Uri,
    val name: String,
    val sizeBytes: Long,
    val detectedFormat: ImageSourceFormat = ImageSourceFormat.UNKNOWN,
    val width: Int = 0,
    val height: Int = 0,
    val targetFormat: ImageTargetFormat = ImageTargetFormat.JPG
)

data class ImageConverterSettings(
    val mode: ImageConversionMode = ImageConversionMode.BULK,
    val bulkTargetFormat: ImageTargetFormat = ImageTargetFormat.JPG,
    val qualityPercent: Int = 90,
    val losslessPreferred: Boolean = false,
    val preserveTransparency: Boolean = true,
    val transparencyFill: TransparencyFillColor = TransparencyFillColor.WHITE,
    val oversizedWebpPolicy: OversizedWebpPolicy = OversizedWebpPolicy.FALLBACK_JPG_100,
    val namingMode: ImageNamingMode = ImageNamingMode.CUSTOM_NUMBERED,
    val customBaseName: String = "My_Images",
    val zipFileName: String = "My_Converted_Images.zip"
)

data class ImageConverterProgress(
    val isRunning: Boolean = false,
    val totalCount: Int = 0,
    val completedCount: Int = 0,
    val succeededCount: Int = 0,
    val failedCount: Int = 0,
    val fallbackCount: Int = 0,
    val currentFileName: String = "",
    val currentStage: String = "",
    val isPackagingZip: Boolean = false
) {
    val remainingCount: Int
        get() = (totalCount - completedCount).coerceAtLeast(0)

    val progressFraction: Float
        get() = if (totalCount > 0) (completedCount.toFloat() / totalCount.toFloat()).coerceIn(0f, 1f) else 0f
}

data class ImageConverterFileFailure(
    val fileName: String,
    val reason: String
)

data class ImageConverterFallbackNote(
    val sourceFileName: String,
    val outputEntryName: String,
    val requestedFormat: ImageTargetFormat,
    val actualFormat: ImageTargetFormat,
    val reason: String
)

data class ImageConverterItemSuccess(
    val sourceFileName: String,
    val outputEntryName: String,
    val sourceFormat: ImageSourceFormat,
    val actualFormat: ImageTargetFormat,
    val width: Int,
    val height: Int,
    val outputSizeBytes: Long,
    val usedFallback: Boolean = false
)

data class ImageConverterSummary(
    val zipFile: File,
    val zipSizeBytes: Long,
    val totalCount: Int,
    val succeededCount: Int,
    val failedCount: Int,
    val fallbackCount: Int,
    val elapsedMs: Long,
    val succeededItems: List<ImageConverterItemSuccess>,
    val failedItems: List<ImageConverterFileFailure>,
    val fallbackNotes: List<ImageConverterFallbackNote>,
    val savedToDownloadsUri: Uri? = null
)

data class PdfToExcelItem(
    val uri: Uri,
    val fileName: String,
    val fileSize: Long,
    val pageCount: Int,
    val selectedPages: List<Int> = emptyList(),
    val worksheetOrganization: com.example.util.WorksheetOrganization = com.example.util.WorksheetOrganization.COMBINED,
    val customFilename: String = "",
    val isConverting: Boolean = false,
    val progress: Float = 0f,
    val progressMessage: String = "",
    val outputExcelFile: File? = null
)

data class OcrPdfItem(
    val uri: Uri,
    val fileName: String,
    val fileSize: Long,
    val pageCount: Int,
    val selectedPages: List<Int> = emptyList(),
    val forceOcr: Boolean = false,
    val selectedLanguage: String = "English",
    val customFilename: String = "",
    val isConverting: Boolean = false,
    val progress: Float = 0f,
    val progressMessage: String = "",
    val outputPdfFile: File? = null,
    val recognizedTextSummary: String = ""
)

data class AddPageNumbersItem(
    val uri: Uri,
    val fileName: String,
    val fileSize: Long,
    val pageCount: Int,
    val settings: com.example.util.PageNumberSettings = com.example.util.PageNumberSettings(),
    val isConverting: Boolean = false,
    val progress: Float = 0f,
    val progressMessage: String = "",
    val outputPdfFile: File? = null
)





