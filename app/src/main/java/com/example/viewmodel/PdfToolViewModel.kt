package com.example.viewmodel

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.PdfApplication
import com.example.model.AppTheme
import com.example.model.RecentFileMeta
import com.example.model.BulkDeleteResult
import com.example.model.ClickableImageItem
import com.example.model.CompletionDialogButtonStyle
import com.example.model.CompletionDialogConfig
import com.example.model.CompletionDialogPosition
import com.example.model.CompletionDialogThemeMode
import com.example.model.CompressionQualityPreset
import com.example.model.EditorCommand
import com.example.model.EditorElement
import com.example.model.EditorElementType
import com.example.model.EditorPageItem
import com.example.model.EditorShapeType
import com.example.model.AnimatedContentMode
import com.example.model.AvifDecodeErrorPrompt
import com.example.model.AvifDimensionUnit
import com.example.model.AvifErrorAction
import com.example.model.AvifImagePlacement
import com.example.model.AvifMargin
import com.example.model.AvifPageSize
import com.example.model.AvifPdfSettings
import com.example.model.AvifSourceDpi
import com.example.model.EditorTool
import com.example.model.HyperlinkToolMode
import com.example.model.ImageItem
import com.example.model.ImageToPdfMode
import com.example.model.ImageToPdfPageSize
import com.example.model.OperationProgress
import com.example.model.OperationResult
import com.example.model.OrganizePageItem
import com.example.model.OversizedPdfState
import com.example.model.PdfCompressionLevel
import com.example.model.PdfHyperlink
import com.example.model.PdfItem
import com.example.model.PdfProtectItem
import com.example.model.PdfUnlockItem
import com.example.model.PointF2D
import com.example.model.QuadPoints
import com.example.model.SavedSignature
import com.example.model.ScanCornerPoint
import com.example.model.ScanEnhancementMode
import com.example.model.ScannedPageItem
import com.example.model.Screen
import com.example.model.SignatureCreationMode
import com.example.model.SignatureItem
import com.example.model.TypedSignatureStyle
import com.example.model.WatermarkConfig
import com.example.model.WatermarkFont
import com.example.model.WatermarkLayer
import com.example.model.WatermarkPageScope
import com.example.model.WatermarkPosition
import com.example.model.ThumbnailSelection
import com.example.model.ThumbnailSlot
import com.example.model.SavedThumbnailInfo
import com.example.model.WatermarkType
import com.example.model.WordConversionMode
import com.example.model.WordConverterItem
import com.example.model.PdfToExcelItem
import com.example.model.OcrPdfItem
import com.example.model.AddPageNumbersItem
import com.example.util.PdfExcelConverterEngine
import com.example.util.OcrPdfEngine
import com.example.util.AddPageNumbersEngine
import com.example.util.PageNumberSettings
import com.example.util.RewardedAdManager
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import android.util.Log
import com.example.model.ExcelConversionSettings
import com.example.model.ExcelMarginOption
import com.example.model.ExcelPageNumberPosition
import com.example.model.ExcelPageOrientation
import com.example.model.ExcelPageScaling
import com.example.model.ExcelPageSize
import com.example.model.ExcelSheetInfo
import com.example.model.ExcelWorkbookInfo
import com.example.model.LiveDocumentDetectionState
import com.example.model.ExtractedPdfImageResult
import com.example.model.PdfToImagesMode
import com.example.model.PdfToImagesSettings
import com.example.model.PdfToImagesSourceInfo
import com.example.model.PdfToImagesSummary
import com.example.model.ScanAdjustmentParams
import com.example.model.ScanExportQuality
import com.example.model.ShareFileFormat
import com.example.model.ShareSourceOrigin
import com.example.model.ShareToolDestination
import com.example.model.ShareTransferPayload
import com.example.model.ShareTransferState
import com.example.model.ImageConversionMode
import com.example.model.ImageConverterItem
import com.example.model.ImageConverterProgress
import com.example.model.ImageConverterSettings
import com.example.model.ImageConverterSummary
import com.example.model.ImageSourceFormat
import com.example.model.ImageTargetFormat
import com.example.util.AvifToPdfEngine
import com.example.util.ShareToToolManager
import com.example.util.DocumentGeometryUtils
import com.example.util.DocumentImageProcessor
import com.example.util.DocumentScannerUtils
import com.example.util.DocumentVisionDetector
import com.example.util.ExcelConverterUtils
import com.example.util.FileUtils
import com.example.util.ImageConverterEngine
import com.example.util.ImageDecoderUtils
import com.example.util.ImageFormatDetector
import com.example.util.LargeFileMemoryManager
import com.example.util.PdfOrganizeUtils
import com.example.util.PdfSignUtils
import com.example.util.PdfToImagesUtils
import com.example.util.PdfUtils
import com.example.util.SavedThumbnailManager
import com.example.util.StreamingPdfWriter
import com.example.ui.prewarmToolsDirectory
import com.example.util.WatermarkPdfUtils
import com.example.util.WordConverterUtils
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

class PdfToolViewModel(application: Application) : AndroidViewModel(application) {

    private val context get() = getApplication<Application>()

    private val _currentScreen = MutableStateFlow(Screen.MAIN)
    val currentScreen: StateFlow<Screen> = _currentScreen.asStateFlow()

    private val _screenStack = mutableListOf<Screen>()

    // Global Operation State
    private val _progress = MutableStateFlow(OperationProgress())
    val progress: StateFlow<OperationProgress> = _progress.asStateFlow()

    private val _operationResult = MutableStateFlow<OperationResult?>(null)
    val operationResult: StateFlow<OperationResult?> = _operationResult.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _recentFiles = MutableStateFlow<List<File>>(emptyList())
    val recentFiles: StateFlow<List<File>> = _recentFiles.asStateFlow()

    private val _recentFileMetadata = MutableStateFlow<Map<String, RecentFileMeta>>(emptyMap())
    val recentFileMetadata: StateFlow<Map<String, RecentFileMeta>> = _recentFileMetadata.asStateFlow()

    private val _isDeletingRecentFiles = MutableStateFlow(false)
    val isDeletingRecentFiles: StateFlow<Boolean> = _isDeletingRecentFiles.asStateFlow()

    private var activeJob: Job? = null
    @Volatile
    private var isCancellationRequested = false

    // Universal Share to Tool State
    private val _shareToToolPayload = MutableStateFlow<ShareTransferPayload?>(null)
    val shareToToolPayload: StateFlow<ShareTransferPayload?> = _shareToToolPayload.asStateFlow()

    private val _shareTransferState = MutableStateFlow<ShareTransferState>(ShareTransferState.Idle)
    val shareTransferState: StateFlow<ShareTransferState> = _shareTransferState.asStateFlow()

    private var shareTransferJob: Job? = null

    // Image to PDF State
    private val _imageToPdfList = MutableStateFlow<List<ImageItem>>(emptyList())
    val imageToPdfList: StateFlow<List<ImageItem>> = _imageToPdfList.asStateFlow()

    private val _imageToPdfMode = MutableStateFlow(ImageToPdfMode.ORIGINAL_NO_COMPRESSION)
    val imageToPdfMode: StateFlow<ImageToPdfMode> = _imageToPdfMode.asStateFlow()

    private val _imageToPdfPageSize = MutableStateFlow(ImageToPdfPageSize.ORIGINAL_DIMENSIONS)
    val imageToPdfPageSize: StateFlow<ImageToPdfPageSize> = _imageToPdfPageSize.asStateFlow()

    private val _imageToPdfQuality = MutableStateFlow(75)
    val imageToPdfQuality: StateFlow<Int> = _imageToPdfQuality.asStateFlow()

    private val _animatedContentMode = MutableStateFlow(AnimatedContentMode.FLIPBOOK_SMOOTH)
    val animatedContentMode: StateFlow<AnimatedContentMode> = _animatedContentMode.asStateFlow()

    // Custom PDF Filename for Image to PDF
    private val _customPdfFileName = MutableStateFlow("Images_To_PDF.pdf")
    val customPdfFileName: StateFlow<String> = _customPdfFileName.asStateFlow()

    private fun requireRewardOrNotify(): Boolean {
        if (!RewardedAdManager.hasValidCredits()) {
            _errorMessage.value = "Your rewarded uses have been exhausted. Watch an advertisement to unlock 5 more tool uses."
            return false
        }
        return true
    }

    // Selected Saved Thumbnail for Image to PDF Conversion
    private val _selectedThumbnailForConversion = MutableStateFlow(ThumbnailSelection.NONE)
    val selectedThumbnailForConversion: StateFlow<ThumbnailSelection> = _selectedThumbnailForConversion.asStateFlow()

    // Saved PDF Thumbnails
    val savedThumbnailA: StateFlow<SavedThumbnailInfo?> = SavedThumbnailManager.thumbnailA
    val savedThumbnailB: StateFlow<SavedThumbnailInfo?> = SavedThumbnailManager.thumbnailB

    // Image Compression State
    private val _compressionImages = MutableStateFlow<List<ImageItem>>(emptyList())
    val compressionImages: StateFlow<List<ImageItem>> = _compressionImages.asStateFlow()

    private val _compressionQuality = MutableStateFlow(65)
    val compressionQuality: StateFlow<Int> = _compressionQuality.asStateFlow()

    // Merge PDF State
    private val _mergePdfList = MutableStateFlow<List<PdfItem>>(emptyList())
    val mergePdfList: StateFlow<List<PdfItem>> = _mergePdfList.asStateFlow()

    // AVIF to PDF State
    private val _avifToPdfList = MutableStateFlow<List<ImageItem>>(emptyList())
    val avifToPdfList: StateFlow<List<ImageItem>> = _avifToPdfList.asStateFlow()

    private val _avifPdfSettings = MutableStateFlow(AvifPdfSettings())
    val avifPdfSettings: StateFlow<AvifPdfSettings> = _avifPdfSettings.asStateFlow()

    private val _avifDecodeErrorPrompt = MutableStateFlow<AvifDecodeErrorPrompt?>(null)
    val avifDecodeErrorPrompt: StateFlow<AvifDecodeErrorPrompt?> = _avifDecodeErrorPrompt.asStateFlow()

    private var avifErrorDeferred: CompletableDeferred<AvifErrorAction>? = null

    // Image Converter State (up to 1,000 mixed images -> verified ZIP)
    private val _imageConverterItems = MutableStateFlow<List<ImageConverterItem>>(emptyList())
    val imageConverterItems: StateFlow<List<ImageConverterItem>> = _imageConverterItems.asStateFlow()

    private val _imageConverterSettings = MutableStateFlow(ImageConverterSettings())
    val imageConverterSettings: StateFlow<ImageConverterSettings> = _imageConverterSettings.asStateFlow()

    private val _imageConverterProgress = MutableStateFlow(ImageConverterProgress())
    val imageConverterProgress: StateFlow<ImageConverterProgress> = _imageConverterProgress.asStateFlow()

    private val _imageConverterSummary = MutableStateFlow<ImageConverterSummary?>(null)
    val imageConverterSummary: StateFlow<ImageConverterSummary?> = _imageConverterSummary.asStateFlow()

    private val _imageConverterInfoBanner = MutableStateFlow<String?>(null)
    val imageConverterInfoBanner: StateFlow<String?> = _imageConverterInfoBanner.asStateFlow()

    private var imageConverterJob: Job? = null
    @Volatile
    private var imageConverterCancelled = false

    // Hyperlink Tool State
    private val _hyperlinkPdf = MutableStateFlow<PdfItem?>(null)
    val hyperlinkPdf: StateFlow<PdfItem?> = _hyperlinkPdf.asStateFlow()

    private val _hyperlinks = MutableStateFlow<List<PdfHyperlink>>(emptyList())
    val hyperlinks: StateFlow<List<PdfHyperlink>> = _hyperlinks.asStateFlow()

    private val _hyperlinkCurrentPage = MutableStateFlow(0)
    val hyperlinkCurrentPage: StateFlow<Int> = _hyperlinkCurrentPage.asStateFlow()

    private val _hyperlinkToolMode = MutableStateFlow(HyperlinkToolMode.ADD_HYPERLINK)
    val hyperlinkToolMode: StateFlow<HyperlinkToolMode> = _hyperlinkToolMode.asStateFlow()

    private val _clickableImages = MutableStateFlow<List<ClickableImageItem>>(emptyList())
    val clickableImages: StateFlow<List<ClickableImageItem>> = _clickableImages.asStateFlow()

    private val _oversizedPdf = MutableStateFlow<OversizedPdfState?>(null)
    val oversizedPdf: StateFlow<OversizedPdfState?> = _oversizedPdf.asStateFlow()

    // PDF Compression State
    private val _pdfCompressionItem = MutableStateFlow<PdfItem?>(null)
    val pdfCompressionItem: StateFlow<PdfItem?> = _pdfCompressionItem.asStateFlow()

    private val _pdfCompressionLevel = MutableStateFlow(PdfCompressionLevel.BALANCED)
    val pdfCompressionLevel: StateFlow<PdfCompressionLevel> = _pdfCompressionLevel.asStateFlow()

    // PDF Protect State
    private val _protectItem = MutableStateFlow<PdfProtectItem?>(null)
    val protectItem: StateFlow<PdfProtectItem?> = _protectItem.asStateFlow()

    private val _protectPassword = MutableStateFlow("")
    val protectPassword: StateFlow<String> = _protectPassword.asStateFlow()

    private val _protectConfirmPassword = MutableStateFlow("")
    val protectConfirmPassword: StateFlow<String> = _protectConfirmPassword.asStateFlow()

    private val _protectExistingPassword = MutableStateFlow("")
    val protectExistingPassword: StateFlow<String> = _protectExistingPassword.asStateFlow()

    private val _protectCustomFilename = MutableStateFlow("")
    val protectCustomFilename: StateFlow<String> = _protectCustomFilename.asStateFlow()

    // PDF Unlock State
    private val _unlockItem = MutableStateFlow<PdfUnlockItem?>(null)
    val unlockItem: StateFlow<PdfUnlockItem?> = _unlockItem.asStateFlow()

    private val _unlockPassword = MutableStateFlow("")
    val unlockPassword: StateFlow<String> = _unlockPassword.asStateFlow()

    private val _unlockCustomFilename = MutableStateFlow("")
    val unlockCustomFilename: StateFlow<String> = _unlockCustomFilename.asStateFlow()

    // PDF Editor State
    private val _editorSourceUri = MutableStateFlow<Uri?>(null)
    val editorSourceUri: StateFlow<Uri?> = _editorSourceUri.asStateFlow()

    private val _editorWorkingFile = MutableStateFlow<File?>(null)
    val editorWorkingFile: StateFlow<File?> = _editorWorkingFile.asStateFlow()

    private val _editorPdfName = MutableStateFlow("")
    val editorPdfName: StateFlow<String> = _editorPdfName.asStateFlow()

    private val _editorPdfSizeBytes = MutableStateFlow(0L)
    val editorPdfSizeBytes: StateFlow<Long> = _editorPdfSizeBytes.asStateFlow()

    private val _editorPages = MutableStateFlow<List<EditorPageItem>>(emptyList())
    val editorPages: StateFlow<List<EditorPageItem>> = _editorPages.asStateFlow()

    private val _editorCurrentPageIndex = MutableStateFlow(0)
    val editorCurrentPageIndex: StateFlow<Int> = _editorCurrentPageIndex.asStateFlow()

    private val _editorActiveTool = MutableStateFlow(EditorTool.SELECT)
    val editorActiveTool: StateFlow<EditorTool> = _editorActiveTool.asStateFlow()

    private val _editorElements = MutableStateFlow<List<EditorElement>>(emptyList())
    val editorElements: StateFlow<List<EditorElement>> = _editorElements.asStateFlow()

    private val _editorSelectedElement = MutableStateFlow<EditorElement?>(null)
    val editorSelectedElement: StateFlow<EditorElement?> = _editorSelectedElement.asStateFlow()

    private val _editorUndoStack = MutableStateFlow<List<EditorCommand>>(emptyList())
    val editorUndoStack: StateFlow<List<EditorCommand>> = _editorUndoStack.asStateFlow()

    private val _editorRedoStack = MutableStateFlow<List<EditorCommand>>(emptyList())
    val editorRedoStack: StateFlow<List<EditorCommand>> = _editorRedoStack.asStateFlow()

    private val _editorCurrentPageBitmap = MutableStateFlow<Bitmap?>(null)
    val editorCurrentPageBitmap: StateFlow<Bitmap?> = _editorCurrentPageBitmap.asStateFlow()

    private val _editorCustomFilename = MutableStateFlow("")
    val editorCustomFilename: StateFlow<String> = _editorCustomFilename.asStateFlow()

    private val _editorIsEncrypted = MutableStateFlow(false)
    val editorIsEncrypted: StateFlow<Boolean> = _editorIsEncrypted.asStateFlow()

    private val _editorPassword = MutableStateFlow("")
    val editorPassword: StateFlow<String> = _editorPassword.asStateFlow()

    private val _editorZoomScale = MutableStateFlow(1f)
    val editorZoomScale: StateFlow<Float> = _editorZoomScale.asStateFlow()

    // Word Converter State
    private val _wordConversionMode = MutableStateFlow(WordConversionMode.PDF_TO_WORD)
    val wordConversionMode: StateFlow<WordConversionMode> = _wordConversionMode.asStateFlow()

    private val _wordConverterItem = MutableStateFlow<WordConverterItem?>(null)
    val wordConverterItem: StateFlow<WordConverterItem?> = _wordConverterItem.asStateFlow()

    private val _wordConverterPassword = MutableStateFlow("")
    val wordConverterPassword: StateFlow<String> = _wordConverterPassword.asStateFlow()

    private val _wordConverterCustomFilename = MutableStateFlow("")
    val wordConverterCustomFilename: StateFlow<String> = _wordConverterCustomFilename.asStateFlow()

    // PDF to Excel State
    private val _pdfToExcelItem = MutableStateFlow<PdfToExcelItem?>(null)
    val pdfToExcelItem: StateFlow<PdfToExcelItem?> = _pdfToExcelItem.asStateFlow()

    // Document Scanner State
    private val _scannedPages = MutableStateFlow<List<ScannedPageItem>>(emptyList())
    val scannedPages: StateFlow<List<ScannedPageItem>> = _scannedPages.asStateFlow()

    private val _currentPageForCrop = MutableStateFlow<ScannedPageItem?>(null)
    val currentPageForCrop: StateFlow<ScannedPageItem?> = _currentPageForCrop.asStateFlow()

    private val _retakeTargetIndex = MutableStateFlow(-1)
    val retakeTargetIndex: StateFlow<Int> = _retakeTargetIndex.asStateFlow()

    private val _liveScannerDetection = MutableStateFlow(LiveDocumentDetectionState())
    val liveScannerDetection: StateFlow<LiveDocumentDetectionState> = _liveScannerDetection.asStateFlow()

    private val _autoCaptureEnabled = MutableStateFlow(true)
    val autoCaptureEnabled: StateFlow<Boolean> = _autoCaptureEnabled.asStateFlow()

    // PDF Sign State
    private val _signSourceUri = MutableStateFlow<Uri?>(null)
    val signSourceUri: StateFlow<Uri?> = _signSourceUri.asStateFlow()

    private val _signWorkingFile = MutableStateFlow<File?>(null)
    val signWorkingFile: StateFlow<File?> = _signWorkingFile.asStateFlow()

    private val _signPdfName = MutableStateFlow("")
    val signPdfName: StateFlow<String> = _signPdfName.asStateFlow()

    private val _signPdfSizeBytes = MutableStateFlow(0L)
    val signPdfSizeBytes: StateFlow<Long> = _signPdfSizeBytes.asStateFlow()

    private val _signPageCount = MutableStateFlow(0)
    val signPageCount: StateFlow<Int> = _signPageCount.asStateFlow()

    private val _signCurrentPageIndex = MutableStateFlow(0)
    val signCurrentPageIndex: StateFlow<Int> = _signCurrentPageIndex.asStateFlow()

    private val _signCurrentPageBitmap = MutableStateFlow<Bitmap?>(null)
    val signCurrentPageBitmap: StateFlow<Bitmap?> = _signCurrentPageBitmap.asStateFlow()

    private val _signSignatures = MutableStateFlow<List<SignatureItem>>(emptyList())
    val signSignatures: StateFlow<List<SignatureItem>> = _signSignatures.asStateFlow()

    private val _signSelectedSignatureId = MutableStateFlow<String?>(null)
    val signSelectedSignatureId: StateFlow<String?> = _signSelectedSignatureId.asStateFlow()

    private val _signIsEncrypted = MutableStateFlow(false)
    val signIsEncrypted: StateFlow<Boolean> = _signIsEncrypted.asStateFlow()

    private val _signPassword = MutableStateFlow("")
    val signPassword: StateFlow<String> = _signPassword.asStateFlow()

    private val _signCustomFilename = MutableStateFlow("")
    val signCustomFilename: StateFlow<String> = _signCustomFilename.asStateFlow()

    private val _signSavedSignatures = MutableStateFlow<List<SavedSignature>>(emptyList())
    val signSavedSignatures: StateFlow<List<SavedSignature>> = _signSavedSignatures.asStateFlow()

    // Watermark PDF State
    private val _watermarkSourceUri = MutableStateFlow<Uri?>(null)
    val watermarkSourceUri: StateFlow<Uri?> = _watermarkSourceUri.asStateFlow()

    private val _watermarkWorkingFile = MutableStateFlow<File?>(null)
    val watermarkWorkingFile: StateFlow<File?> = _watermarkWorkingFile.asStateFlow()

    private val _watermarkPdfName = MutableStateFlow("")
    val watermarkPdfName: StateFlow<String> = _watermarkPdfName.asStateFlow()

    private val _watermarkPdfSizeBytes = MutableStateFlow(0L)
    val watermarkPdfSizeBytes: StateFlow<Long> = _watermarkPdfSizeBytes.asStateFlow()

    private val _watermarkPageCount = MutableStateFlow(0)
    val watermarkPageCount: StateFlow<Int> = _watermarkPageCount.asStateFlow()

    private val _watermarkCurrentPageIndex = MutableStateFlow(0)
    val watermarkCurrentPageIndex: StateFlow<Int> = _watermarkCurrentPageIndex.asStateFlow()

    private val _watermarkCurrentPageBitmap = MutableStateFlow<Bitmap?>(null)
    val watermarkCurrentPageBitmap: StateFlow<Bitmap?> = _watermarkCurrentPageBitmap.asStateFlow()

    private val _watermarkConfig = MutableStateFlow(WatermarkConfig())
    val watermarkConfig: StateFlow<WatermarkConfig> = _watermarkConfig.asStateFlow()

    private val _watermarkIsEncrypted = MutableStateFlow(false)
    val watermarkIsEncrypted: StateFlow<Boolean> = _watermarkIsEncrypted.asStateFlow()

    private val _watermarkPassword = MutableStateFlow("")
    val watermarkPassword: StateFlow<String> = _watermarkPassword.asStateFlow()

    private val _watermarkCustomFilename = MutableStateFlow("")
    val watermarkCustomFilename: StateFlow<String> = _watermarkCustomFilename.asStateFlow()

    // Organize PDF State
    private val _organizeSourceUri = MutableStateFlow<Uri?>(null)
    val organizeSourceUri: StateFlow<Uri?> = _organizeSourceUri.asStateFlow()

    private val _organizeWorkingFile = MutableStateFlow<File?>(null)
    val organizeWorkingFile: StateFlow<File?> = _organizeWorkingFile.asStateFlow()

    private val _organizePdfName = MutableStateFlow("")
    val organizePdfName: StateFlow<String> = _organizePdfName.asStateFlow()

    private val _organizePdfSizeBytes = MutableStateFlow(0L)
    val organizePdfSizeBytes: StateFlow<Long> = _organizePdfSizeBytes.asStateFlow()

    private val _organizePages = MutableStateFlow<List<OrganizePageItem>>(emptyList())
    val organizePages: StateFlow<List<OrganizePageItem>> = _organizePages.asStateFlow()

    private val _organizeThumbnails = MutableStateFlow<Map<Int, Bitmap>>(emptyMap())
    val organizeThumbnails: StateFlow<Map<Int, Bitmap>> = _organizeThumbnails.asStateFlow()

    private val _organizeIsEncrypted = MutableStateFlow(false)
    val organizeIsEncrypted: StateFlow<Boolean> = _organizeIsEncrypted.asStateFlow()

    private val _organizePassword = MutableStateFlow("")
    val organizePassword: StateFlow<String> = _organizePassword.asStateFlow()

    private val _organizeCustomFilename = MutableStateFlow("")
    val organizeCustomFilename: StateFlow<String> = _organizeCustomFilename.asStateFlow()

    // Excel to PDF State
    private val _excelWorkbookInfo = MutableStateFlow<ExcelWorkbookInfo?>(null)
    val excelWorkbookInfo: StateFlow<ExcelWorkbookInfo?> = _excelWorkbookInfo.asStateFlow()

    private val _excelConversionSettings = MutableStateFlow(ExcelConversionSettings())
    val excelConversionSettings: StateFlow<ExcelConversionSettings> = _excelConversionSettings.asStateFlow()

    private val _excelConvertedPdf = MutableStateFlow<File?>(null)
    val excelConvertedPdf: StateFlow<File?> = _excelConvertedPdf.asStateFlow()

    private val _excelPreviewBitmap = MutableStateFlow<Bitmap?>(null)
    val excelPreviewBitmap: StateFlow<Bitmap?> = _excelPreviewBitmap.asStateFlow()

    // PDF to Images State
    private val _pdfToImagesSource = MutableStateFlow<PdfToImagesSourceInfo?>(null)
    val pdfToImagesSource: StateFlow<PdfToImagesSourceInfo?> = _pdfToImagesSource.asStateFlow()

    private val _pdfToImagesSettings = MutableStateFlow(PdfToImagesSettings())
    val pdfToImagesSettings: StateFlow<PdfToImagesSettings> = _pdfToImagesSettings.asStateFlow()

    private val _pdfToImagesProgress = MutableStateFlow(OperationProgress())
    val pdfToImagesProgress: StateFlow<OperationProgress> = _pdfToImagesProgress.asStateFlow()

    private val _pdfToImagesSummary = MutableStateFlow<PdfToImagesSummary?>(null)
    val pdfToImagesSummary: StateFlow<PdfToImagesSummary?> = _pdfToImagesSummary.asStateFlow()

    private val _pdfToImagesZipFile = MutableStateFlow<File?>(null)
    val pdfToImagesZipFile: StateFlow<File?> = _pdfToImagesZipFile.asStateFlow()

    private var pdfToImagesJob: Job? = null
    @Volatile
    private var pdfToImagesCancelled = false

    // App Theme State & Persistence
    private val themePrefs by lazy { context.getSharedPreferences("pdf_tool_theme_prefs", Context.MODE_PRIVATE) }
    private val _appTheme = MutableStateFlow(loadSavedAppTheme())
    val appTheme: StateFlow<AppTheme> = _appTheme.asStateFlow()

    private fun loadSavedAppTheme(): AppTheme {
        val saved = themePrefs.getString("selected_app_theme", null)
        return when (saved) {
            null -> AppTheme.DARK_BLUE
            else -> try {
                AppTheme.valueOf(saved)
            } catch (_: Exception) {
                AppTheme.DARK_BLUE
            }
        }
    }

    fun setAppTheme(theme: AppTheme) {
        _appTheme.value = theme
        themePrefs.edit().putString("selected_app_theme", theme.name).apply()
    }

    // Completion Dialog Appearance Config (Clean Hybrid Glass defaults preserved)
    private val completionDialogPrefs by lazy {
        context.getSharedPreferences("pdf_tool_completion_dialog_prefs", Context.MODE_PRIVATE)
    }
    private val _completionDialogConfig by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        MutableStateFlow(loadSavedCompletionDialogConfig())
    }
    val completionDialogConfig: StateFlow<CompletionDialogConfig> by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        _completionDialogConfig.asStateFlow()
    }

    private fun loadSavedCompletionDialogConfig(): CompletionDialogConfig {
        val defaults = CompletionDialogConfig()
        val themeMode = completionDialogPrefs.getString("theme_mode", null)?.let { raw ->
            runCatching { CompletionDialogThemeMode.valueOf(raw) }.getOrNull()
        } ?: defaults.themeMode
        val position = completionDialogPrefs.getString("position", null)?.let { raw ->
            runCatching { CompletionDialogPosition.valueOf(raw) }.getOrNull()
        } ?: defaults.position
        val buttonStyle = completionDialogPrefs.getString("button_style", null)?.let { raw ->
            runCatching { CompletionDialogButtonStyle.valueOf(raw) }.getOrNull()
        } ?: defaults.buttonStyle

        return CompletionDialogConfig(
            themeMode = themeMode,
            backgroundOpacityPercent = completionDialogPrefs.getInt("bg_opacity_pct", defaults.backgroundOpacityPercent).coerceIn(55, 100),
            backgroundBlurPercent = completionDialogPrefs.getInt("bg_blur_pct", defaults.backgroundBlurPercent).coerceIn(0, 100),
            widthPercent = completionDialogPrefs.getInt("width_pct", defaults.widthPercent).coerceIn(70, 96),
            preferredHeightDp = completionDialogPrefs.getInt("preferred_height_dp", defaults.preferredHeightDp).coerceIn(320, 560),
            cornerRadiusDp = completionDialogPrefs.getInt("corner_radius_dp", defaults.cornerRadiusDp).coerceIn(8, 36),
            position = position,
            buttonStyle = buttonStyle,
            compactSpacing = completionDialogPrefs.getBoolean("compact_spacing", defaults.compactSpacing),
            showSuccessTitle = completionDialogPrefs.getBoolean("show_success_title", defaults.showSuccessTitle),
            showFileInfo = completionDialogPrefs.getBoolean("show_file_info", defaults.showFileInfo)
        )
    }

    fun updateCompletionDialogConfig(transform: (CompletionDialogConfig) -> CompletionDialogConfig) {
        val updated = transform(_completionDialogConfig.value)
        _completionDialogConfig.value = updated
        saveCompletionDialogConfig(updated)
    }

    fun resetCompletionDialogConfig() {
        val defaults = CompletionDialogConfig()
        _completionDialogConfig.value = defaults
        saveCompletionDialogConfig(defaults)
    }

    private fun saveCompletionDialogConfig(config: CompletionDialogConfig) {
        completionDialogPrefs.edit()
            .putString("theme_mode", config.themeMode.name)
            .putInt("bg_opacity_pct", config.backgroundOpacityPercent)
            .putInt("bg_blur_pct", config.backgroundBlurPercent)
            .putInt("width_pct", config.widthPercent)
            .putInt("preferred_height_dp", config.preferredHeightDp)
            .putInt("corner_radius_dp", config.cornerRadiusDp)
            .putString("position", config.position.name)
            .putString("button_style", config.buttonStyle.name)
            .putBoolean("compact_spacing", config.compactSpacing)
            .putBoolean("show_success_title", config.showSuccessTitle)
            .putBoolean("show_file_info", config.showFileInfo)
            .apply()
    }

    private val firstFrameTasksStarted = AtomicBoolean(false)

    init {
        refreshRecentFiles()
    }

    /**
     * Staggers deferred startup work off the main thread so the Home screen stays immediately
     * interactive right after rendering. Heavy SDKs (AdMob/WebView, Firebase auth/sync, disk
     * cleanup) are spaced past the initial interaction window, while PDFBox stays strictly lazy
     * until a user opens a PDF tool or executes a PDF operation.
     */
    fun onFirstFrameRendered() {
        if (!firstFrameTasksStarted.compareAndSet(false, true)) return
        val appContext = context

        // Stage 1: Pure Kotlin tool metadata + vector icon warm-up off the main thread so the
        // first tap on the Tools tab is smooth with zero icon classloading hitch.
        viewModelScope.launch(Dispatchers.Default) {
            delay(150L)
            try {
                prewarmToolsDirectory()
            } catch (t: Throwable) {
                Log.w("PdfToolViewModel", "Tools prewarm skipped: ${t.localizedMessage}")
            }
        }

        // Stage 2: Lightweight preferences and staggered network/SDK/housekeeping initialization.
        viewModelScope.launch(Dispatchers.IO) {
            delay(250L)
            try {
                _completionDialogConfig.value
                SavedThumbnailManager.init(appContext)
            } catch (e: Exception) {
                Log.e("PdfToolViewModel", "Preference warm-up failed", e)
            }

            // Defer Firebase Auth/Firestore sync slightly so early Home/Tools taps aren't delayed;
            // RewardedAdManager remains fail-closed at 0 credits and also triggers on tool navigation.
            delay(550L)
            RewardedAdManager.ensureSignedInAndSync(appContext)

            // Defer AdMob/WebView initialization past the initial interaction window because first
            // rewarded-ad load executes on the main thread; Watch Ad triggers it immediately if tapped early.
            delay(700L)
            RewardedAdManager.ensureAdsInitializedAndLoad(appContext)

            // Housekeeping disk scans run last, well after initial navigation settles.
            delay(1000L)
            try {
                FileUtils.cleanTempFiles(appContext)
                ShareToToolManager.cleanExpiredStagedFiles(appContext)
            } catch (e: Exception) {
                Log.e("PdfToolViewModel", "Background cache cleanup failed", e)
            }
        }
    }

    private fun prewarmPdfBoxForScreen(screen: Screen) {
        if (screen != Screen.MAIN && screen != Screen.SPLASH) {
            val appContext = context
            viewModelScope.launch(Dispatchers.IO) {
                PdfApplication.ensurePdfBoxInitialized(appContext)
            }
            // Ensure auth/reward sync starts promptly if the user enters a tool before Stage 2 fires.
            RewardedAdManager.ensureSignedInAndSync(appContext)
        }
    }

    // Navigation
    fun navigateTo(screen: Screen) {
        prewarmPdfBoxForScreen(screen)
        if (_currentScreen.value != screen) {
            if (_currentScreen.value != Screen.SPLASH) {
                _screenStack.add(_currentScreen.value)
            }
            _currentScreen.value = screen
        }
    }

    private fun navigateReplacingSharePicker(targetScreen: Screen) {
        prewarmPdfBoxForScreen(targetScreen)
        _screenStack.removeAll { it == Screen.SHARE_TO_TOOL }
        if (_currentScreen.value != Screen.SHARE_TO_TOOL && _currentScreen.value != Screen.SPLASH && _currentScreen.value != targetScreen) {
            _screenStack.add(_currentScreen.value)
        }
        _currentScreen.value = targetScreen
    }

    fun finishSplash() {
        if (_currentScreen.value == Screen.SPLASH) {
            _screenStack.removeAll { it == Screen.SPLASH }
            _currentScreen.value = Screen.MAIN
        }
    }

    fun navigateBack(): Boolean {
        return if (_screenStack.isNotEmpty()) {
            val prev = _screenStack.removeAt(_screenStack.lastIndex)
            _currentScreen.value = prev
            true
        } else if (_currentScreen.value != Screen.MAIN && _currentScreen.value != Screen.SPLASH) {
            _currentScreen.value = Screen.MAIN
            true
        } else {
            false
        }
    }

    fun dismissResult() {
        _operationResult.value = null
    }

    fun dismissError() {
        _errorMessage.value = null
    }

    fun cancelOperation() {
        isCancellationRequested = true
        pdfToImagesCancelled = true
        imageConverterCancelled = true
        avifErrorDeferred?.complete(AvifErrorAction.CANCEL)
        _avifDecodeErrorPrompt.value = null
        activeJob?.cancel()
        pdfToImagesJob?.cancel()
        imageConverterJob?.cancel()
        _progress.value = OperationProgress(isRunning = false)
        _pdfToImagesProgress.value = OperationProgress(isRunning = false)
        _imageConverterProgress.value = ImageConverterProgress(isRunning = false)
        _errorMessage.value = "Operation was cancelled."
    }

    private fun scanRecentFilesWithMetadata(): Pair<List<File>, Map<String, RecentFileMeta>> {
        val dir = FileUtils.createOutputDir(context)
        val rawFiles = dir.listFiles { f ->
            f.isFile && (
                f.name.endsWith(".pdf", ignoreCase = true) ||
                    f.name.endsWith(".docx", ignoreCase = true) ||
                    f.name.endsWith(".zip", ignoreCase = true)
                )
        } ?: return emptyList<File>() to emptyMap()

        if (rawFiles.isEmpty()) return emptyList<File>() to emptyMap()

        val locale = Locale.getDefault()
        val dateFormat = SimpleDateFormat("MMM d, yyyy", locale)
        val dateTimeFormat = SimpleDateFormat("MMM d, yyyy • h:mm a", locale)
        val entries = ArrayList<Pair<File, RecentFileMeta>>(rawFiles.size)
        for (file in rawFiles) {
            val lastMod = file.lastModified()
            val sizeBytes = file.length()
            val date = Date(lastMod)
            entries.add(
                file to RecentFileMeta(
                    lastModified = lastMod,
                    sizeBytes = sizeBytes,
                    formattedSize = FileUtils.formatFileSize(sizeBytes),
                    formattedDate = dateFormat.format(date),
                    formattedDateTime = dateTimeFormat.format(date)
                )
            )
        }
        entries.sortByDescending { it.second.lastModified }
        val sortedFiles = ArrayList<File>(entries.size)
        val metaMap = HashMap<String, RecentFileMeta>(entries.size)
        for ((file, meta) in entries) {
            sortedFiles.add(file)
            metaMap[file.absolutePath] = meta
        }
        return sortedFiles to metaMap
    }

    private fun updateRecentFilesFromDisk() {
        val (files, metadata) = scanRecentFilesWithMetadata()
        _recentFileMetadata.value = metadata
        _recentFiles.value = files
    }

    fun refreshRecentFiles() {
        viewModelScope.launch(Dispatchers.IO) {
            updateRecentFilesFromDisk()
        }
    }

    /**
     * Permanently deletes an individual generated PDF/DOCX file from storage and updates the recent files list.
     * Original photos, source PDFs, and other device files are strictly protected.
     */
    fun deleteRecentFile(file: File, onComplete: ((success: Boolean, message: String) -> Unit)? = null) {
        if (!_isDeletingRecentFiles.compareAndSet(false, true)) {
            onComplete?.invoke(false, "A deletion operation is already in progress.")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val fileName = file.name
            try {
                if (!FileUtils.isInsideGeneratedOutputDir(context, file)) {
                    _isDeletingRecentFiles.value = false
                    withContext(Dispatchers.Main) {
                        onComplete?.invoke(false, "Protected original or external files cannot be deleted.")
                    }
                    return@launch
                }

                if (!file.exists()) {
                    // File was already removed externally
                    SavedThumbnailManager.onPdfDeleted(context, file)
                    val canonicalTarget = runCatching { file.canonicalPath }.getOrElse { file.absolutePath }
                    _recentFileMetadata.update { it - file.absolutePath }
                    _recentFiles.update { current ->
                        current.filterNot { existing ->
                            runCatching { existing.canonicalPath }.getOrElse { existing.absolutePath } == canonicalTarget
                        }
                    }
                    updateRecentFilesFromDisk()
                    _isDeletingRecentFiles.value = false
                    withContext(Dispatchers.Main) {
                        onComplete?.invoke(true, "File was already removed.")
                    }
                    return@launch
                }

                val deleted = FileUtils.deleteGeneratedPdf(context, file)
                if (deleted) {
                    val canonicalTarget = runCatching { file.canonicalPath }.getOrElse { file.absolutePath }
                    // Remove immediately from memory state so the UI updates with zero lag
                    _recentFileMetadata.update { it - file.absolutePath }
                    _recentFiles.update { current ->
                        current.filterNot { existing ->
                            runCatching { existing.canonicalPath }.getOrElse { existing.absolutePath } == canonicalTarget
                        }
                    }
                    updateRecentFilesFromDisk()
                    _isDeletingRecentFiles.value = false
                    withContext(Dispatchers.Main) {
                        onComplete?.invoke(true, "Permanently deleted $fileName")
                    }
                } else {
                    _isDeletingRecentFiles.value = false
                    withContext(Dispatchers.Main) {
                        onComplete?.invoke(false, "Unable to delete $fileName.")
                    }
                }
            } catch (e: Exception) {
                _isDeletingRecentFiles.value = false
                withContext(Dispatchers.Main) {
                    onComplete?.invoke(false, "Unable to delete this file: ${e.message ?: "Unknown error"}")
                }
            } finally {
                _isDeletingRecentFiles.value = false
            }
        }
    }

    /**
     * Permanently deletes multiple selected app-generated files from the Recent directory together.
     * Original photos, source PDFs, and any files outside the app's generated_pdfs directory are strictly protected.
     * Prevents duplicate concurrent deletion runs and reports partial/total failures gracefully while retaining failed files.
     */
    fun deleteRecentFiles(
        files: Collection<File>,
        onComplete: ((BulkDeleteResult) -> Unit)? = null
    ) {
        if (files.isEmpty()) {
            onComplete?.invoke(
                BulkDeleteResult(
                    requestedCount = 0,
                    deletedFiles = emptyList(),
                    missingFiles = emptyList(),
                    failedFiles = emptyList(),
                    message = "No files selected for deletion."
                )
            )
            return
        }

        if (!_isDeletingRecentFiles.compareAndSet(false, true)) {
            onComplete?.invoke(
                BulkDeleteResult(
                    requestedCount = files.size,
                    deletedFiles = emptyList(),
                    missingFiles = emptyList(),
                    failedFiles = files.map { it to "Another deletion operation is already in progress." },
                    message = "A deletion operation is already in progress. Please wait."
                )
            )
            return
        }

        val uniqueTargets = files.distinctBy { target ->
            runCatching { target.canonicalPath }.getOrElse { target.absolutePath }
        }

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val deletedFiles = mutableListOf<File>()
                val missingFiles = mutableListOf<File>()
                val failedFiles = mutableListOf<Pair<File, String>>()

                for (file in uniqueTargets) {
                    val canonicalFile = runCatching { file.canonicalFile }.getOrNull()
                    if (canonicalFile == null || !FileUtils.isInsideGeneratedOutputDir(context, canonicalFile)) {
                        failedFiles.add(file to "Protected file outside generated documents cannot be deleted.")
                        continue
                    }

                    if (!canonicalFile.exists()) {
                        // Already missing on disk — clean up stale metadata and remove from Recent
                        SavedThumbnailManager.onPdfDeleted(context, canonicalFile)
                        missingFiles.add(file)
                        continue
                    }

                    if (!canonicalFile.isFile) {
                        failedFiles.add(file to "${file.name} is not a deletable file.")
                        continue
                    }

                    val deleted = FileUtils.deleteGeneratedPdf(context, canonicalFile)
                    if (deleted && !canonicalFile.exists()) {
                        deletedFiles.add(file)
                    } else {
                        failedFiles.add(file to "Unable to delete ${file.name}.")
                    }
                }

                val removedPaths = (deletedFiles + missingFiles)
                    .map { target -> runCatching { target.canonicalPath }.getOrElse { target.absolutePath } }
                    .toSet()

                if (removedPaths.isNotEmpty()) {
                    val removedAbsolutePaths = (deletedFiles + missingFiles).map { it.absolutePath }.toSet()
                    _recentFileMetadata.update { it - removedAbsolutePaths }
                    _recentFiles.update { current ->
                        current.filterNot { existing ->
                            val existingPath = runCatching { existing.canonicalPath }.getOrElse { existing.absolutePath }
                            existingPath in removedPaths
                        }
                    }
                }

                // Reconcile state with disk while preserving any failed entries that remain on disk
                updateRecentFilesFromDisk()

                val message = buildString {
                    when {
                        failedFiles.isEmpty() && missingFiles.isEmpty() -> {
                            append("Permanently deleted ${deletedFiles.size} ")
                            append(if (deletedFiles.size == 1) "file." else "files.")
                        }
                        failedFiles.isEmpty() && deletedFiles.isEmpty() -> {
                            append("${missingFiles.size} selected ")
                            append(if (missingFiles.size == 1) "file was" else "files were")
                            append(" already removed from storage.")
                        }
                        failedFiles.isEmpty() -> {
                            append("Deleted ${deletedFiles.size} ")
                            append(if (deletedFiles.size == 1) "file" else "files")
                            append(" (${missingFiles.size} already removed from storage).")
                        }
                        deletedFiles.isEmpty() && missingFiles.isEmpty() -> {
                            append("Unable to delete ${failedFiles.size} selected ")
                            append(if (failedFiles.size == 1) "file" else "files")
                            append(": ${failedFiles.first().second}")
                        }
                        else -> {
                            val removedCount = deletedFiles.size + missingFiles.size
                            append("Removed $removedCount of ${uniqueTargets.size} files. ")
                            append("Failed to delete ${failedFiles.size}: ${failedFiles.joinToString { it.first.name }}")
                        }
                    }
                }

                val result = BulkDeleteResult(
                    requestedCount = uniqueTargets.size,
                    deletedFiles = deletedFiles,
                    missingFiles = missingFiles,
                    failedFiles = failedFiles,
                    message = message
                )

                _isDeletingRecentFiles.value = false
                withContext(Dispatchers.Main) {
                    onComplete?.invoke(result)
                }
            } catch (e: Exception) {
                val result = BulkDeleteResult(
                    requestedCount = uniqueTargets.size,
                    deletedFiles = emptyList(),
                    missingFiles = emptyList(),
                    failedFiles = uniqueTargets.map { it to (e.message ?: "Unexpected error") },
                    message = "Bulk delete failed: ${e.message ?: "Unknown error"}"
                )
                _isDeletingRecentFiles.value = false
                withContext(Dispatchers.Main) {
                    onComplete?.invoke(result)
                }
            } finally {
                _isDeletingRecentFiles.value = false
            }
        }
    }

    /**
     * Renames an existing generated PDF or DOCX file, preserving associations.
     */
    fun renameRecentFile(file: File, newName: String, onComplete: ((success: Boolean, message: String) -> Unit)? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val renamed = FileUtils.renameGeneratedFile(context, file, newName)
                if (renamed != null) {
                    refreshRecentFiles()
                    withContext(Dispatchers.Main) {
                        onComplete?.invoke(true, "Renamed to ${renamed.name}")
                    }
                } else {
                    withContext(Dispatchers.Main) {
                        onComplete?.invoke(false, "A file with that name already exists or the name is invalid.")
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    onComplete?.invoke(false, "Rename failed: ${e.message ?: "Unknown error"}")
                }
            }
        }
    }

    /**
     * Permanently deletes all generated PDFs in the app's output directory.
     * All original user photos and documents are left completely untouched.
     */
    fun deleteAllRecentFiles(onComplete: ((deletedCount: Int) -> Unit)? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val count = FileUtils.deleteAllGeneratedPdfs(context)
                _recentFileMetadata.value = emptyMap()
                _recentFiles.value = emptyList()
                updateRecentFilesFromDisk()
                withContext(Dispatchers.Main) {
                    onComplete?.invoke(count)
                }
            } catch (e: Exception) {
                refreshRecentFiles()
                withContext(Dispatchers.Main) {
                    onComplete?.invoke(0)
                }
            }
        }
    }

    // ==========================================
    // 1. IMAGE TO PDF
    // ==========================================
    fun setImageToPdfMode(mode: ImageToPdfMode) {
        _imageToPdfMode.value = mode
    }

    fun setImageToPdfPageSize(size: ImageToPdfPageSize) {
        _imageToPdfPageSize.value = size
    }

    fun setImageToPdfQuality(quality: Int) {
        _imageToPdfQuality.value = quality
    }

    fun setAnimatedContentMode(mode: AnimatedContentMode) {
        _animatedContentMode.value = mode
    }

    fun addImagesToPdfList(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            withContext(Dispatchers.Main) {
                _progress.value = OperationProgress(
                    isRunning = true,
                    title = "Importing selected files...",
                    current = 0,
                    total = uris.size,
                    detail = "Preparing to import ${uris.size} file(s)..."
                )
            }
            val batch = mutableListOf<ImageItem>()
            var processed = 0
            for (uri in uris) {
                try {
                    val meta = FileUtils.getFileMeta(context, uri)
                    val animMeta = ImageDecoderUtils.getAnimationMetadata(context, uri, meta.name, meta.mimeType)
                    val width = if (animMeta.width > 0) animMeta.width else 0
                    val height = if (animMeta.height > 0) animMeta.height else 0
                    batch.add(
                        ImageItem(
                            uri = uri,
                            name = meta.name,
                            sizeBytes = meta.sizeBytes,
                            mimeType = meta.mimeType,
                            width = width,
                            height = height,
                            isAnimated = animMeta.isAnimated,
                            frameCount = animMeta.frameCount,
                            durationMs = animMeta.durationMs
                        )
                    )
                    processed++
                    val currentProcessed = processed
                    withContext(Dispatchers.Main) {
                        _progress.value = OperationProgress(
                            isRunning = true,
                            title = "Importing selected files...",
                            current = currentProcessed,
                            total = uris.size,
                            detail = "Importing ${meta.name}..."
                        )
                    }
                    if (batch.size >= 50) {
                        val toAdd = batch.toList()
                        batch.clear()
                        withContext(Dispatchers.Main) {
                            _imageToPdfList.update { it + toAdd }
                        }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                    processed++
                }
            }
            if (batch.isNotEmpty()) {
                val remaining = batch.toList()
                withContext(Dispatchers.Main) {
                    _imageToPdfList.update { it + remaining }
                }
            }
            withContext(Dispatchers.Main) {
                _progress.value = OperationProgress(isRunning = false)
            }
        }
    }

    fun removeImageFromPdfList(id: String) {
        _imageToPdfList.update { list -> list.filterNot { it.id == id } }
    }

    fun moveImageInPdfList(fromIndex: Int, toIndex: Int) {
        _imageToPdfList.update { list ->
            if (fromIndex in list.indices && toIndex in list.indices) {
                val mutable = list.toMutableList()
                val item = mutable.removeAt(fromIndex)
                mutable.add(toIndex, item)
                mutable
            } else list
        }
    }

    fun clearImageToPdfList() {
        _imageToPdfList.value = emptyList()
    }

    fun convertImagesToPdf() {
        val images = _imageToPdfList.value
        if (images.isEmpty()) {
            _errorMessage.value = "Please select at least one image."
            return
        }

        // Prevent duplicate conversion jobs from starting accidentally
        if (_progress.value.isRunning || activeJob?.isActive == true) {
            return
        }

        isCancellationRequested = false
        _progress.value = OperationProgress(
            isRunning = true,
            title = "Creating PDF",
            current = 0,
            total = images.size,
            detail = "Initializing ${images.size} image(s)..."
        )

        val selectedThumb = _selectedThumbnailForConversion.value
        val rawName = _customPdfFileName.value.trim().ifEmpty { "Images_To_PDF.pdf" }
        val cleanName = FileUtils.sanitizeFileName(rawName)

        activeJob = viewModelScope.launch(Dispatchers.IO) {
            val reservationId = RewardedAdManager.reserveCredit()
            if (reservationId == null) {
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _errorMessage.value = "Your rewarded uses have been exhausted. Watch an advertisement to unlock 5 more tool uses."
                }
                return@launch
            }

            val mode = _imageToPdfMode.value
            val destFile = File(FileUtils.createOutputDir(context), cleanName)

            var totalOriginalBytes = 0L
            images.forEach { totalOriginalBytes += it.sizeBytes }

            var lastProgressTime = 0L

            try {
                PdfUtils.convertImagesToPdf(
                    context = context,
                    images = images,
                    destFile = destFile,
                    mode = mode,
                    compressionQuality = _imageToPdfQuality.value,
                    pageSize = _imageToPdfPageSize.value,
                    onProgress = { current, total, msg ->
                        val now = System.currentTimeMillis()
                        if (now - lastProgressTime >= 50 || current == total || current == 0) {
                            lastProgressTime = now
                            _progress.value = OperationProgress(
                                isRunning = true,
                                title = "Creating PDF",
                                current = current,
                                total = total,
                                detail = msg
                            )
                        }
                    },
                    isCancelled = { isCancellationRequested }
                )

                val pageCount = PdfUtils.validatePdf(destFile)

                // Associate custom thumbnail if chosen (Thumbnail A or Thumbnail B)
                // Zero page modifications to the PDF - standalone companion thumbnail
                val companionThumb = SavedThumbnailManager.associateThumbnailWithPdf(
                    context = context,
                    pdfFile = destFile,
                    selection = selectedThumb
                )

                refreshRecentFiles()

                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    // Reset selected thumbnail for next conversion so it is asked every time
                    _selectedThumbnailForConversion.value = ThumbnailSelection.NONE

                    val thumbNote = when (selectedThumb) {
                        ThumbnailSelection.SLOT_A -> "\nAssociated Thumbnail: Thumbnail A"
                        ThumbnailSelection.SLOT_B -> "\nAssociated Thumbnail: Thumbnail B"
                        ThumbnailSelection.NONE -> ""
                    }

                    _operationResult.value = OperationResult(
                        title = "PDF Created Successfully",
                        message = "Converted ${images.size} image(s) into $pageCount page(s).\nSaved to: ${destFile.name}$thumbNote",
                        isSuccess = true,
                        file = destFile,
                        fileSizeBytes = destFile.length(),
                        originalSizeBytes = totalOriginalBytes,
                        pageCount = pageCount,
                        itemsProcessed = images.size,
                        companionThumbnail = companionThumb
                    )
                }
            } catch (e: CancellationException) {
                destFile.delete()
                RewardedAdManager.releaseReservation(reservationId)
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                }
            } catch (e: Exception) {
                destFile.delete()
                RewardedAdManager.releaseReservation(reservationId)
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _errorMessage.value = "Failed to create PDF: ${e.message ?: "Unknown error"}"
                }
            }
        }
    }

    fun setCustomPdfFileName(name: String) {
        _customPdfFileName.value = name
    }

    fun resetCustomPdfFileName() {
        _customPdfFileName.value = "Images_To_PDF.pdf"
    }

    fun setSelectedThumbnailForConversion(selection: ThumbnailSelection) {
        _selectedThumbnailForConversion.value = selection
    }

    fun doesPdfFileNameExist(fileName: String): Boolean {
        val sanitized = FileUtils.sanitizeFileName(fileName)
        val file = File(FileUtils.createOutputDir(context), sanitized)
        return file.exists()
    }

    fun saveCustomThumbnail(
        slot: ThumbnailSlot,
        uri: Uri,
        customTitle: String? = null,
        callingContext: Context? = null,
        onResult: (Boolean, String?) -> Unit
    ) {
        val targetContext = callingContext ?: context
        viewModelScope.launch(Dispatchers.IO) {
            val result = SavedThumbnailManager.saveThumbnail(targetContext, slot, uri, customTitle)
            withContext(Dispatchers.Main) {
                if (result.isSuccess) {
                    onResult(true, null)
                } else {
                    onResult(false, result.exceptionOrNull()?.message ?: "Failed to save thumbnail")
                }
            }
        }
    }

    fun removeCustomThumbnail(slot: ThumbnailSlot) {
        SavedThumbnailManager.removeThumbnail(context, slot)
    }

    fun resetSavedThumbnailLibrary() {
        SavedThumbnailManager.resetLibrary(context)
    }

    // ==========================================
    // 2. IMAGE COMPRESSION
    // ==========================================
    fun setCompressionQuality(quality: Int) {
        _compressionQuality.value = quality.coerceIn(5, 95)
    }

    fun addImagesToCompressionList(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            withContext(Dispatchers.Main) {
                _progress.value = OperationProgress(
                    isRunning = true,
                    title = "Importing selected files...",
                    current = 0,
                    total = uris.size,
                    detail = "Preparing to import ${uris.size} image(s)..."
                )
            }
            val batch = mutableListOf<ImageItem>()
            var processed = 0
            for (uri in uris) {
                try {
                    val meta = FileUtils.getFileMeta(context, uri)
                    batch.add(
                        ImageItem(
                            uri = uri,
                            name = meta.name,
                            sizeBytes = meta.sizeBytes,
                            mimeType = meta.mimeType,
                            width = 0,
                            height = 0
                        )
                    )
                    processed++
                    val currentProcessed = processed
                    withContext(Dispatchers.Main) {
                        _progress.value = OperationProgress(
                            isRunning = true,
                            title = "Importing selected files...",
                            current = currentProcessed,
                            total = uris.size,
                            detail = "Importing ${meta.name}..."
                        )
                    }
                    if (batch.size >= 50) {
                        val toAdd = batch.toList()
                        batch.clear()
                        withContext(Dispatchers.Main) {
                            _compressionImages.update { it + toAdd }
                        }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                    processed++
                }
            }
            if (batch.isNotEmpty()) {
                val remaining = batch.toList()
                withContext(Dispatchers.Main) {
                    _compressionImages.update { it + remaining }
                }
            }
            withContext(Dispatchers.Main) {
                _progress.value = OperationProgress(isRunning = false)
            }
        }
    }

    fun removeCompressionImage(id: String) {
        _compressionImages.update { list -> list.filterNot { it.id == id } }
    }

    fun clearCompressionImages() {
        _compressionImages.value = emptyList()
    }

    fun compressImages() {
        val images = _compressionImages.value
        if (images.isEmpty()) {
            _errorMessage.value = "Please select images to compress."
            return
        }

        isCancellationRequested = false
        _progress.value = OperationProgress(
            isRunning = true,
            title = "Compressing Images",
            current = 0,
            total = images.size,
            detail = "Starting compression..."
        )

        activeJob = viewModelScope.launch(Dispatchers.IO) {
            val reservationId = RewardedAdManager.reserveCredit()
            if (reservationId == null) {
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _errorMessage.value = "Your rewarded uses have been exhausted. Watch an advertisement to unlock 5 more tool uses."
                }
                return@launch
            }

            val quality = _compressionQuality.value
            val compressedFiles = mutableListOf<File>()
            var originalTotal = 0L
            var compressedTotal = 0L
            val outDir = File(context.filesDir, "compressed_images").apply { mkdirs() }

            try {
                for ((index, item) in images.withIndex()) {
                    if (isCancellationRequested) throw CancellationException("Cancelled by user")

                    _progress.value = OperationProgress(
                        isRunning = true,
                        title = "Compressing Images",
                        current = index,
                        total = images.size,
                        detail = "Compressing ${item.name} (${index + 1}/${images.size})"
                    )

                    originalTotal += item.sizeBytes
                    val cleanBaseName = item.name.substringBeforeLast(".")
                    val targetFile = File(outDir, "${cleanBaseName}_compressed_${System.currentTimeMillis() % 10000}.jpg")

                    val success = ImageDecoderUtils.compressImage(
                        context = context,
                        sourceUri = item.uri,
                        destFile = targetFile,
                        quality = quality
                    )

                    if (success && targetFile.exists() && targetFile.length() > 0) {
                        compressedFiles.add(targetFile)
                        compressedTotal += targetFile.length()
                    }

                    _progress.value = OperationProgress(
                        isRunning = true,
                        title = "Compressing Images",
                        current = index + 1,
                        total = images.size,
                        detail = "Compressed ${item.name} (${index + 1}/${images.size})"
                    )
                }

                val savedBytes = (originalTotal - compressedTotal).coerceAtLeast(0L)
                val savingsPercent = if (originalTotal > 0) {
                    ((savedBytes.toDouble() / originalTotal.toDouble()) * 100).toInt()
                } else 0

                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _operationResult.value = OperationResult(
                        title = "Compression Complete",
                        message = "Processed ${compressedFiles.size} of ${images.size} images.\nSaved ${FileUtils.formatFileSize(savedBytes)} ($savingsPercent% reduction).",
                        isSuccess = true,
                        file = compressedFiles.firstOrNull(),
                        fileSizeBytes = compressedTotal,
                        originalSizeBytes = originalTotal,
                        itemsProcessed = compressedFiles.size,
                        compressedFiles = compressedFiles
                    )
                }
            } catch (e: CancellationException) {
                RewardedAdManager.releaseReservation(reservationId)
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                }
            } catch (e: Exception) {
                RewardedAdManager.releaseReservation(reservationId)
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _errorMessage.value = "Compression failed: ${e.message ?: "Unknown error"}"
                }
            }
        }
    }

    // ==========================================
    // 3. MERGE PDF
    // ==========================================
    fun addPdfsToMergeList(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            withContext(Dispatchers.Main) {
                _progress.value = OperationProgress(
                    isRunning = true,
                    title = "Importing selected files...",
                    current = 0,
                    total = uris.size,
                    detail = "Preparing to import ${uris.size} PDF(s)..."
                )
            }
            val newItems = mutableListOf<PdfItem>()
            val failedFiles = mutableListOf<String>()
            var processed = 0
            for (uri in uris) {
                var metaName = "Document.pdf"
                try {
                    val meta = FileUtils.getFileMeta(context, uri)
                    metaName = meta.name
                    val pages = PdfUtils.getPdfPageCount(context, uri)
                    newItems.add(
                        PdfItem(
                            uri = uri,
                            name = meta.name,
                            sizeBytes = meta.sizeBytes,
                            pageCount = pages
                        )
                    )
                    processed++
                    val currentProcessed = processed
                    withContext(Dispatchers.Main) {
                        _progress.value = OperationProgress(
                            isRunning = true,
                            title = "Importing selected files...",
                            current = currentProcessed,
                            total = uris.size,
                            detail = "Importing $metaName..."
                        )
                    }
                } catch (e: Exception) {
                    failedFiles.add(metaName)
                    processed++
                }
            }

            withContext(Dispatchers.Main) {
                _progress.value = OperationProgress(isRunning = false)
                if (newItems.isNotEmpty()) {
                    _mergePdfList.update { it + newItems }
                }
                if (failedFiles.isNotEmpty()) {
                    _errorMessage.value = "Unable to process ${failedFiles.joinToString(", ")}. The PDF may be corrupted or unsupported."
                }
            }
        }
    }

    fun removePdfFromMergeList(id: String) {
        _mergePdfList.update { list -> list.filterNot { it.id == id } }
    }

    fun movePdfInMergeList(fromIndex: Int, toIndex: Int) {
        _mergePdfList.update { list ->
            if (fromIndex in list.indices && toIndex in list.indices) {
                val mutable = list.toMutableList()
                val item = mutable.removeAt(fromIndex)
                mutable.add(toIndex, item)
                mutable
            } else list
        }
    }

    fun clearMergePdfList() {
        _mergePdfList.value = emptyList()
    }

    fun mergePdfs() {
        val pdfs = _mergePdfList.value
        if (pdfs.size < 2) {
            _errorMessage.value = "Please select at least 2 PDF files to merge."
            return
        }

        isCancellationRequested = false
        _progress.value = OperationProgress(
            isRunning = true,
            title = "Merging PDFs",
            current = 0,
            total = pdfs.size,
            detail = "Starting merge..."
        )

        activeJob = viewModelScope.launch(Dispatchers.IO) {
            val reservationId = RewardedAdManager.reserveCredit()
            if (reservationId == null) {
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _errorMessage.value = "Your rewarded uses have been exhausted. Watch an advertisement to unlock 5 more tool uses."
                }
                return@launch
            }

            val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
            val destFile = File(FileUtils.createOutputDir(context), "Merged_$timeStamp.pdf")
            var expectedPages = 0
            var originalTotalBytes = 0L
            pdfs.forEach {
                expectedPages += it.pageCount
                originalTotalBytes += it.sizeBytes
            }

            try {
                PdfUtils.mergePdfs(
                    context = context,
                    pdfItems = pdfs,
                    destFile = destFile,
                    onProgress = { current, total, msg ->
                        _progress.value = OperationProgress(
                            isRunning = true,
                            title = "Merging PDFs",
                            current = current,
                            total = total,
                            detail = msg
                        )
                    },
                    isCancelled = { isCancellationRequested }
                )

                val actualPages = PdfUtils.validatePdf(destFile)
                refreshRecentFiles()

                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _operationResult.value = OperationResult(
                        title = "PDFs Merged Successfully",
                        message = "Merged ${pdfs.size} PDFs into a single $actualPages-page document.\nOriginal PDFs were kept untouched.",
                        isSuccess = true,
                        file = destFile,
                        fileSizeBytes = destFile.length(),
                        originalSizeBytes = originalTotalBytes,
                        pageCount = actualPages,
                        itemsProcessed = pdfs.size
                    )
                }
            } catch (e: CancellationException) {
                destFile.delete()
                RewardedAdManager.releaseReservation(reservationId)
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                }
            } catch (e: Exception) {
                destFile.delete()
                RewardedAdManager.releaseReservation(reservationId)
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _errorMessage.value = "Failed to merge PDFs: ${e.message ?: "Unknown error"}"
                }
            }
        }
    }

    // ==========================================
    // 4. HYPERLINK TOOL
    // ==========================================
    fun selectHyperlinkPdf(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val meta = FileUtils.getFileMeta(context, uri)
                val pages = PdfUtils.getPdfPageCount(context, uri)
                if (pages <= 0) {
                    withContext(Dispatchers.Main) {
                        _errorMessage.value = "Selected file is not a valid PDF or has 0 pages."
                    }
                    return@launch
                }
                withContext(Dispatchers.Main) {
                    _hyperlinkPdf.value = PdfItem(
                        uri = uri,
                        name = meta.name,
                        sizeBytes = meta.sizeBytes,
                        pageCount = pages
                    )
                    _hyperlinks.value = emptyList()
                    _hyperlinkCurrentPage.value = 0
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    _errorMessage.value = "Could not open PDF: ${e.message}"
                }
            }
        }
    }

    fun setHyperlinkPage(page: Int) {
        val total = _hyperlinkPdf.value?.pageCount ?: 1
        _hyperlinkCurrentPage.value = page.coerceIn(0, total - 1)
    }

    fun addHyperlink(url: String, xPercent: Float, yPercent: Float, widthPercent: Float, heightPercent: Float) {
        if (url.isBlank()) {
            _errorMessage.value = "Please enter a valid URL."
            return
        }
        val newLink = PdfHyperlink(
            pageIndex = _hyperlinkCurrentPage.value,
            url = url.trim(),
            xPercent = xPercent.coerceIn(0.01f, 0.95f),
            yPercent = yPercent.coerceIn(0.01f, 0.95f),
            widthPercent = widthPercent.coerceIn(0.05f, 0.95f),
            heightPercent = heightPercent.coerceIn(0.02f, 0.5f)
        )
        _hyperlinks.update { it + newLink }
    }

    fun removeHyperlink(id: String) {
        _hyperlinks.update { list -> list.filterNot { it.id == id } }
    }

    fun clearHyperlinks() {
        _hyperlinks.value = emptyList()
    }

    fun savePdfWithLinks() {
        val pdf = _hyperlinkPdf.value
        if (pdf == null) {
            _errorMessage.value = "No PDF selected."
            return
        }
        val links = _hyperlinks.value
        if (links.isEmpty()) {
            _errorMessage.value = "Please add at least one hyperlink before saving."
            return
        }

        _progress.value = OperationProgress(
            isRunning = true,
            title = "Adding Hyperlinks",
            current = 0,
            total = links.size,
            detail = "Applying links..."
        )

        activeJob = viewModelScope.launch(Dispatchers.IO) {
            val reservationId = RewardedAdManager.reserveCredit()
            if (reservationId == null) {
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _errorMessage.value = "Your rewarded uses have been exhausted. Watch an advertisement to unlock 5 more tool uses."
                }
                return@launch
            }

            val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
            val cleanName = pdf.name.substringBeforeLast(".")
            val destFile = File(FileUtils.createOutputDir(context), "${cleanName}_with_links_$timeStamp.pdf")

            try {
                PdfUtils.addHyperlinksToPdf(
                    context = context,
                    sourceUri = pdf.uri,
                    hyperlinks = links,
                    destFile = destFile,
                    onProgress = { msg ->
                        _progress.value = OperationProgress(
                            isRunning = true,
                            title = "Adding Hyperlinks",
                            current = links.size,
                            total = links.size,
                            detail = msg
                        )
                    }
                )

                val fileSize = destFile.length()
                if (fileSize > PdfUtils.MAX_PDF_SIZE_BYTES) {
                    RewardedAdManager.releaseReservation(reservationId)
                    withContext(Dispatchers.Main) {
                        _progress.value = OperationProgress(isRunning = false)
                        _oversizedPdf.value = OversizedPdfState(
                            file = destFile,
                            sizeBytes = fileSize,
                            isClickableImages = false
                        )
                    }
                    return@launch
                }

                val pageCount = PdfUtils.validatePdf(destFile)
                refreshRecentFiles()

                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _operationResult.value = OperationResult(
                        title = "Hyperlinks Added Successfully",
                        message = "Saved new PDF with ${links.size} clickable hyperlink(s).\nOriginal PDF remained unchanged.\nSize: ${FileUtils.formatFileSize(fileSize)} (Under 15 MB limit)",
                        isSuccess = true,
                        file = destFile,
                        fileSizeBytes = fileSize,
                        originalSizeBytes = pdf.sizeBytes,
                        pageCount = pageCount,
                        itemsProcessed = links.size
                    )
                }
            } catch (e: Exception) {
                destFile.delete()
                RewardedAdManager.releaseReservation(reservationId)
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _errorMessage.value = "Failed to add hyperlinks: ${e.message ?: "Unknown error"}"
                }
            }
        }
    }

    // Clickable Image Mode Methods
    fun setHyperlinkToolMode(mode: HyperlinkToolMode) {
        _hyperlinkToolMode.value = mode
    }

    fun addClickableImages(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val newItems = mutableListOf<ClickableImageItem>()
            for (uri in uris) {
                try {
                    val meta = FileUtils.getFileMeta(context, uri)
                    newItems.add(
                        ClickableImageItem(
                            uri = uri,
                            name = meta.name,
                            sizeBytes = meta.sizeBytes,
                            url = "https://"
                        )
                    )
                } catch (ignored: Exception) {
                }
            }
            withContext(Dispatchers.Main) {
                if (newItems.isNotEmpty()) {
                    _clickableImages.update { it + newItems }
                }
            }
        }
    }

    fun removeClickableImage(id: String) {
        _clickableImages.update { list -> list.filterNot { it.id == id } }
    }

    fun updateClickableImageUrl(id: String, newUrl: String) {
        _clickableImages.update { list ->
            list.map { if (it.id == id) it.copy(url = newUrl) else it }
        }
    }

    fun updateClickableImageBounds(id: String, x: Float, y: Float, w: Float, h: Float) {
        _clickableImages.update { list ->
            list.map {
                if (it.id == id) {
                    it.copy(
                        xPercent = x.coerceIn(0f, 0.95f),
                        yPercent = y.coerceIn(0f, 0.95f),
                        widthPercent = w.coerceIn(0.05f, 1f),
                        heightPercent = h.coerceIn(0.05f, 1f)
                    )
                } else it
            }
        }
    }

    fun reorderClickableImages(fromIndex: Int, toIndex: Int) {
        _clickableImages.update { list ->
            if (fromIndex in list.indices && toIndex in list.indices) {
                val mutable = list.toMutableList()
                val item = mutable.removeAt(fromIndex)
                mutable.add(toIndex, item)
                mutable
            } else list
        }
    }

    fun clearClickableImages() {
        _clickableImages.value = emptyList()
    }

    fun dismissOversizedPdf() {
        _oversizedPdf.value?.file?.delete()
        _oversizedPdf.value = null
    }

    fun keepOversizedPdf() {
        val oversized = _oversizedPdf.value ?: return
        val targetFile = oversized.file
        val fileSize = targetFile.length()
        val pageCount = PdfUtils.validatePdf(targetFile)
        refreshRecentFiles()
        _oversizedPdf.value = null
        _operationResult.value = OperationResult(
            title = "PDF Created Successfully",
            message = "Saved PDF: ${FileUtils.formatFileSize(fileSize)}.\nAll hyperlinks and images preserved intact.",
            isSuccess = true,
            file = targetFile,
            fileSizeBytes = fileSize,
            originalSizeBytes = oversized.sizeBytes,
            pageCount = pageCount,
            itemsProcessed = 1
        )
    }

    fun createClickableImagePdf() {
        val images = _clickableImages.value
        if (images.isEmpty()) {
            _errorMessage.value = "Please select at least one image."
            return
        }

        // Validate URLs
        val invalidUrls = images.filter { !PdfUtils.isValidUrl(it.url) }
        if (invalidUrls.isNotEmpty()) {
            _errorMessage.value = "Please enter a valid website URL for all images (e.g. https://example.com)."
            return
        }

        isCancellationRequested = false
        _progress.value = OperationProgress(
            isRunning = true,
            title = "Creating Clickable Image PDF",
            current = 0,
            total = images.size,
            detail = "Starting generation..."
        )

        activeJob = viewModelScope.launch(Dispatchers.IO) {
            val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
            val destFile = File(FileUtils.createOutputDir(context), "Clickable_Images_$timeStamp.pdf")

            try {
                PdfUtils.createClickableImagePdf(
                    context = context,
                    clickableImages = images,
                    destFile = destFile,
                    quality = 92,
                    maxDimension = 2600,
                    onProgress = { cur, tot, msg ->
                        _progress.value = OperationProgress(
                            isRunning = true,
                            title = "Creating Clickable Image PDF",
                            current = cur,
                            total = tot,
                            detail = msg
                        )
                    },
                    isCancelled = { isCancellationRequested }
                )

                val fileSize = destFile.length()

                // Check 15 MB limit
                if (fileSize > PdfUtils.MAX_PDF_SIZE_BYTES) {
                    withContext(Dispatchers.Main) {
                        _progress.value = OperationProgress(isRunning = false)
                        _oversizedPdf.value = OversizedPdfState(
                            file = destFile,
                            sizeBytes = fileSize,
                            isClickableImages = true
                        )
                    }
                    return@launch
                }

                val pageCount = PdfUtils.validatePdf(destFile)
                refreshRecentFiles()

                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _operationResult.value = OperationResult(
                        title = "PDF Created Successfully",
                        message = "Created $pageCount-page PDF with ${images.size} clickable image link(s).\nSize: ${FileUtils.formatFileSize(fileSize)} (Under 15 MB limit)",
                        isSuccess = true,
                        file = destFile,
                        fileSizeBytes = fileSize,
                        originalSizeBytes = images.sumOf { it.sizeBytes },
                        pageCount = pageCount,
                        itemsProcessed = images.size
                    )
                }
            } catch (e: CancellationException) {
                destFile.delete()
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                }
            } catch (e: Exception) {
                destFile.delete()
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _errorMessage.value = "Creation failed: ${e.message ?: "Unknown error"}"
                }
            }
        }
    }

    fun reduceOversizedPdf() {
        val oversized = _oversizedPdf.value ?: return
        val images = _clickableImages.value
        if (images.isEmpty()) return

        isCancellationRequested = false
        _progress.value = OperationProgress(
            isRunning = true,
            title = "Reducing PDF Size",
            current = 0,
            total = 4,
            detail = "Compressing to reach under 15 MB while preserving visual quality..."
        )

        activeJob = viewModelScope.launch(Dispatchers.IO) {
            val targetFile = oversized.file
            try {
                PdfUtils.reduceClickableImagePdfSize(
                    context = context,
                    clickableImages = images,
                    targetFile = targetFile,
                    onProgress = { cur, tot, msg ->
                        _progress.value = OperationProgress(
                            isRunning = true,
                            title = "Reducing PDF Size",
                            current = cur,
                            total = tot,
                            detail = msg
                        )
                    },
                    isCancelled = { isCancellationRequested }
                )

                val newSize = targetFile.length()
                if (newSize > PdfUtils.MAX_PDF_SIZE_BYTES) {
                    withContext(Dispatchers.Main) {
                        _progress.value = OperationProgress(isRunning = false)
                        _errorMessage.value = "Unable to reduce this PDF below 15 MB while maintaining acceptable quality.\nCurrent size: ${FileUtils.formatFileSize(newSize)} (Max: 15 MB). Please reduce image dimensions or choose fewer images."
                    }
                    return@launch
                }

                val pageCount = PdfUtils.validatePdf(targetFile)
                refreshRecentFiles()

                withContext(Dispatchers.Main) {
                    _oversizedPdf.value = null
                    _progress.value = OperationProgress(isRunning = false)
                    _operationResult.value = OperationResult(
                        title = "PDF Created Successfully",
                        message = "Optimized PDF to ${FileUtils.formatFileSize(newSize)} (<= 15 MB limit).\nAll ${images.size} clickable image hyperlink(s) preserved intact.",
                        isSuccess = true,
                        file = targetFile,
                        fileSizeBytes = newSize,
                        originalSizeBytes = oversized.sizeBytes,
                        pageCount = pageCount,
                        itemsProcessed = images.size
                    )
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _errorMessage.value = "Size reduction failed: ${e.message}"
                }
            }
        }
    }

    // ==========================================
    // AVIF TO PDF CONVERSION
    // ==========================================
    fun setAvifPageSize(size: AvifPageSize) {
        _avifPdfSettings.update { current ->
            val adjustedPlacement = if (size == AvifPageSize.ORIGINAL_IMAGE_SIZE &&
                current.placement == AvifImagePlacement.FILL_PAGE
            ) {
                AvifImagePlacement.ORIGINAL_DIMENSIONS
            } else {
                current.placement
            }
            current.copy(pageSize = size, placement = adjustedPlacement)
        }
    }

    fun setAvifCustomPageSize(width: Float, height: Float, unit: AvifDimensionUnit) {
        _avifPdfSettings.update {
            it.copy(
                pageSize = AvifPageSize.CUSTOM,
                customWidth = width.coerceIn(1f, 5000f),
                customHeight = height.coerceIn(1f, 5000f),
                customUnit = unit
            )
        }
    }

    fun setAvifPlacement(placement: AvifImagePlacement) {
        _avifPdfSettings.update { it.copy(placement = placement) }
    }

    fun setAvifMargin(margin: AvifMargin) {
        _avifPdfSettings.update { it.copy(margin = margin) }
    }

    fun setAvifCustomMarginPt(marginPt: Float) {
        _avifPdfSettings.update { it.copy(margin = AvifMargin.CUSTOM, customMarginPt = marginPt.coerceIn(0f, 360f)) }
    }

    fun setAvifSourceDpi(dpi: AvifSourceDpi) {
        _avifPdfSettings.update { it.copy(sourceDpi = dpi) }
    }

    fun setAvifOutputFileName(name: String) {
        _avifPdfSettings.update { it.copy(outputFileName = name) }
    }

    fun resolveAvifDecodeError(action: AvifErrorAction) {
        _avifDecodeErrorPrompt.value = null
        avifErrorDeferred?.complete(action)
    }

    fun addAvifImagesToPdfList(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val maxImages = AvifToPdfEngine.MAX_AVIF_IMAGES
        viewModelScope.launch(Dispatchers.IO) {
            val batch = mutableListOf<ImageItem>()
            var hitLimit = false
            for (uri in uris) {
                if (_avifToPdfList.value.size + batch.size >= maxImages) {
                    hitLimit = true
                    break
                }
                try {
                    val meta = FileUtils.getFileMeta(context, uri)
                    batch.add(
                        ImageItem(
                            uri = uri,
                            name = meta.name,
                            sizeBytes = meta.sizeBytes,
                            mimeType = if (meta.mimeType == "application/octet-stream" || meta.mimeType.isBlank()) "image/avif" else meta.mimeType,
                            width = 0,
                            height = 0
                        )
                    )
                    if (batch.size >= 50) {
                        val toAdd = batch.toList()
                        batch.clear()
                        withContext(Dispatchers.Main) {
                            _avifToPdfList.update { current ->
                                val remainingCap = (maxImages - current.size).coerceAtLeast(0)
                                if (toAdd.size > remainingCap) hitLimit = true
                                current + toAdd.take(remainingCap)
                            }
                        }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
            if (batch.isNotEmpty()) {
                val remaining = batch.toList()
                withContext(Dispatchers.Main) {
                    _avifToPdfList.update { current ->
                        val remainingCap = (maxImages - current.size).coerceAtLeast(0)
                        if (remaining.size > remainingCap) hitLimit = true
                        current + remaining.take(remainingCap)
                    }
                }
            }
            if (hitLimit) {
                withContext(Dispatchers.Main) {
                    _errorMessage.value = "Selection limit reached: Up to $maxImages AVIF images are supported per conversion session."
                }
            }
        }
    }

    fun removeAvifImageFromPdfList(id: String) {
        _avifToPdfList.update { list -> list.filterNot { it.id == id } }
    }

    fun moveAvifImageInPdfList(fromIndex: Int, toIndex: Int) {
        _avifToPdfList.update { list ->
            if (fromIndex in list.indices && toIndex in list.indices && fromIndex != toIndex) {
                val mutable = list.toMutableList()
                val item = mutable.removeAt(fromIndex)
                mutable.add(toIndex, item)
                mutable
            } else list
        }
    }

    fun clearAvifImagesList() {
        _avifToPdfList.value = emptyList()
    }

    fun convertAvifImagesToPdf() {
        val images = _avifToPdfList.value
        if (images.isEmpty()) {
            _errorMessage.value = "Please select at least one AVIF image."
            return
        }

        if (_progress.value.isRunning || activeJob?.isActive == true) {
            return
        }

        val settingsSnapshot = _avifPdfSettings.value
        isCancellationRequested = false
        _avifDecodeErrorPrompt.value = null

        _progress.value = OperationProgress(
            isRunning = true,
            title = "Converting AVIF Images",
            current = 0,
            total = images.size,
            detail = "Image 1 of ${images.size} • Initializing streaming PDF..."
        )

        activeJob = viewModelScope.launch(Dispatchers.IO) {
            val reservationId = RewardedAdManager.reserveCredit()
            if (reservationId == null) {
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _errorMessage.value = "Your rewarded uses have been exhausted. Watch an advertisement to unlock 5 more tool uses."
                }
                return@launch
            }

            val sanitizedName = FileUtils.sanitizeFileName(
                rawName = settingsSnapshot.outputFileName,
                defaultName = "AVIF_Converted.pdf"
            )
            val destFile = File(FileUtils.createOutputDir(context), sanitizedName)
            var totalOriginalBytes = 0L
            images.forEach { totalOriginalBytes += it.sizeBytes }

            var lastProgressTime = 0L

            try {
                val summary = AvifToPdfEngine.convertAvifImagesToPdf(
                    context = context,
                    images = images,
                    destFile = destFile,
                    settings = settingsSnapshot,
                    onProgress = { current, total, detailMsg ->
                        val now = System.currentTimeMillis()
                        if (now - lastProgressTime >= 35 || current == total || current == 0) {
                            lastProgressTime = now
                            _progress.value = OperationProgress(
                                isRunning = true,
                                title = "Converting AVIF Images",
                                current = current,
                                total = total,
                                detail = detailMsg
                            )
                        }
                    },
                    isCancelled = { isCancellationRequested },
                    onImageError = { prompt ->
                        val deferred = CompletableDeferred<AvifErrorAction>()
                        avifErrorDeferred = deferred
                        withContext(Dispatchers.Main) {
                            _avifDecodeErrorPrompt.value = prompt
                        }
                        val decision = try {
                            deferred.await()
                        } finally {
                            avifErrorDeferred = null
                            withContext(Dispatchers.Main) {
                                _avifDecodeErrorPrompt.value = null
                            }
                        }
                        decision
                    }
                )

                refreshRecentFiles()

                val skippedNote = if (summary.skippedFiles.isNotEmpty()) {
                    "\nSkipped: ${summary.skippedFiles.size} corrupted/unsupported file(s)"
                } else ""
                val alphaNote = if (summary.transparentPagesCount > 0) {
                    "\nTransparency preserved on ${summary.transparentPagesCount} page(s)"
                } else ""

                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _operationResult.value = OperationResult(
                        title = "AVIF to PDF Complete",
                        message = "Converted ${summary.convertedCount} of ${summary.totalInputCount} AVIF image(s) into a ${summary.pageCount}-page PDF.$alphaNote$skippedNote\nSaved: ${destFile.name} (${FileUtils.formatFileSize(summary.outputSizeBytes)})",
                        isSuccess = true,
                        file = destFile,
                        fileSizeBytes = summary.outputSizeBytes,
                        originalSizeBytes = totalOriginalBytes,
                        pageCount = summary.pageCount,
                        itemsProcessed = summary.convertedCount
                    )
                }
            } catch (e: CancellationException) {
                destFile.delete()
                RewardedAdManager.releaseReservation(reservationId)
                withContext(Dispatchers.Main) {
                    _avifDecodeErrorPrompt.value = null
                    _progress.value = OperationProgress(isRunning = false)
                }
            } catch (e: Throwable) {
                destFile.delete()
                RewardedAdManager.releaseReservation(reservationId)
                withContext(Dispatchers.Main) {
                    _avifDecodeErrorPrompt.value = null
                    _progress.value = OperationProgress(isRunning = false)
                    _errorMessage.value = e.message ?: "Failed to convert AVIF images to PDF."
                }
            }
        }
    }

    // ==========================================
    // 5B. HIGH-CAPACITY IMAGE CONVERTER (UP TO 1,000 IMAGES -> ZIP)
    // ==========================================
    fun addImagesToConverter(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val maxImages = ImageConverterEngine.MAX_BATCH_IMAGES
        _imageConverterInfoBanner.value = null
        viewModelScope.launch(Dispatchers.IO) {
            val batch = mutableListOf<ImageConverterItem>()
            var hitLimit = false
            val defaultTarget = _imageConverterSettings.value.bulkTargetFormat
            val existingSize = _imageConverterItems.value.size

            for (uri in uris) {
                if (existingSize + batch.size >= maxImages) {
                    hitLimit = true
                    break
                }
                try {
                    val meta = FileUtils.getFileMeta(context, uri)
                    val probed = ImageFormatDetector.probeImage(context, uri, meta.name, meta.mimeType)
                    batch.add(
                        ImageConverterItem(
                            uri = uri,
                            name = meta.name,
                            sizeBytes = meta.sizeBytes,
                            detectedFormat = probed.format,
                            width = probed.width,
                            height = probed.height,
                            targetFormat = defaultTarget
                        )
                    )
                    if (batch.size >= 25) {
                        val toAdd = batch.toList()
                        batch.clear()
                        withContext(Dispatchers.Main) {
                            _imageConverterItems.update { current ->
                                val remainingCap = (maxImages - current.size).coerceAtLeast(0)
                                if (toAdd.size > remainingCap) hitLimit = true
                                current + toAdd.take(remainingCap)
                            }
                        }
                    }
                } catch (_: Exception) {
                }
            }
            if (batch.isNotEmpty()) {
                val remaining = batch.toList()
                withContext(Dispatchers.Main) {
                    _imageConverterItems.update { current ->
                        val remainingCap = (maxImages - current.size).coerceAtLeast(0)
                        if (remaining.size > remainingCap) hitLimit = true
                        current + remaining.take(remainingCap)
                    }
                }
            }
            if (hitLimit) {
                withContext(Dispatchers.Main) {
                    _errorMessage.value = "Selection limit reached: Up to $maxImages images can be processed in a single conversion batch."
                }
            }
        }
    }

    fun removeConverterImage(id: String) {
        _imageConverterItems.update { list -> list.filterNot { it.id == id } }
    }

    fun clearConverterImages() {
        _imageConverterItems.value = emptyList()
        _imageConverterInfoBanner.value = null
    }

    fun setConverterItemTargetFormat(id: String, format: ImageTargetFormat) {
        _imageConverterItems.update { list ->
            list.map { item -> if (item.id == id) item.copy(targetFormat = format) else item }
        }
    }

    fun applyTargetFormatToAllConverterItems(format: ImageTargetFormat) {
        _imageConverterItems.update { list ->
            list.map { item -> item.copy(targetFormat = format) }
        }
        _imageConverterSettings.update { it.copy(bulkTargetFormat = format) }
    }

    fun updateImageConverterSettings(transform: (ImageConverterSettings) -> ImageConverterSettings) {
        _imageConverterSettings.update { current ->
            val updated = transform(current)
            updated.copy(qualityPercent = updated.qualityPercent.coerceIn(1, 100))
        }
    }

    fun startImageConversion() {
        val items = _imageConverterItems.value
        if (items.isEmpty()) {
            _errorMessage.value = "Please select at least one image to convert."
            return
        }
        if (_imageConverterProgress.value.isRunning || imageConverterJob?.isActive == true) {
            return
        }

        val settingsSnapshot = _imageConverterSettings.value
        imageConverterCancelled = false
        _imageConverterSummary.value = null
        _imageConverterInfoBanner.value = null
        _imageConverterProgress.value = ImageConverterProgress(
            isRunning = true,
            totalCount = items.size,
            completedCount = 0,
            succeededCount = 0,
            failedCount = 0,
            fallbackCount = 0,
            currentFileName = items.first().name,
            currentStage = "Preparing conversion..."
        )

        imageConverterJob = viewModelScope.launch(Dispatchers.IO) {
            val reservationId = RewardedAdManager.reserveCredit()
            if (reservationId == null) {
                withContext(Dispatchers.Main) {
                    _imageConverterProgress.value = ImageConverterProgress(isRunning = false)
                    _errorMessage.value = "Your rewarded uses have been exhausted. Watch an advertisement to unlock 5 more tool uses."
                }
                return@launch
            }

            var lastUiPushMs = 0L
            try {
                val summary = ImageConverterEngine.convertBatch(
                    context = context,
                    items = items,
                    settings = settingsSnapshot,
                    onProgress = { prog ->
                        val now = System.currentTimeMillis()
                        if (now - lastUiPushMs >= 35L || prog.completedCount == prog.totalCount || prog.isPackagingZip || prog.completedCount == 0) {
                            lastUiPushMs = now
                            _imageConverterProgress.value = prog
                        }
                    },
                    isCancelled = { imageConverterCancelled }
                )

                refreshRecentFiles()

                withContext(Dispatchers.Main) {
                    _imageConverterProgress.value = ImageConverterProgress(isRunning = false)
                    _imageConverterSummary.value = summary
                }
            } catch (ce: CancellationException) {
                RewardedAdManager.releaseReservation(reservationId)
                withContext(Dispatchers.Main) {
                    _imageConverterProgress.value = ImageConverterProgress(isRunning = false)
                    _imageConverterInfoBanner.value = "Conversion cancelled. Temporary files were cleaned up."
                }
            } catch (t: Throwable) {
                RewardedAdManager.releaseReservation(reservationId)
                withContext(Dispatchers.Main) {
                    _imageConverterProgress.value = ImageConverterProgress(isRunning = false)
                    _errorMessage.value = t.message ?: "Image conversion failed."
                }
            }
        }
    }

    fun cancelImageConversion() {
        imageConverterCancelled = true
        imageConverterJob?.cancel()
        _imageConverterProgress.value = ImageConverterProgress(isRunning = false)
        _imageConverterInfoBanner.value = "Conversion cancelled."
    }

    fun saveConvertedZipToDownloads() {
        val currentSummary = _imageConverterSummary.value ?: return
        if (!currentSummary.zipFile.exists()) {
            _errorMessage.value = "ZIP archive is no longer on disk."
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val savedUri = FileUtils.saveToDownloads(
                context = context,
                sourceFile = currentSummary.zipFile,
                mimeType = "application/zip",
                displayName = currentSummary.zipFile.name
            )
            withContext(Dispatchers.Main) {
                if (savedUri != null) {
                    _imageConverterSummary.value = currentSummary.copy(savedToDownloadsUri = savedUri)
                    _imageConverterInfoBanner.value = "Saved ${currentSummary.zipFile.name} to Downloads/PDFTool."
                } else {
                    _errorMessage.value = "Unable to save ZIP archive to Downloads."
                }
            }
        }
    }

    fun dismissImageConverterBanner() {
        _imageConverterInfoBanner.value = null
    }

    fun startNewImageConversion(clearSelection: Boolean = true) {
        _imageConverterSummary.value = null
        _imageConverterInfoBanner.value = null
        _imageConverterProgress.value = ImageConverterProgress(isRunning = false)
        if (clearSelection) {
            _imageConverterItems.value = emptyList()
        }
    }


    // ==========================================
    // 6. DOCUMENT SCANNER
    // ==========================================
    fun startDocumentScanner() {
        _retakeTargetIndex.value = -1
        _liveScannerDetection.value = LiveDocumentDetectionState()
        if (_scannedPages.value.isEmpty()) {
            navigateTo(Screen.DOCUMENT_SCANNER_CAMERA)
        } else {
            navigateTo(Screen.DOCUMENT_SCANNER_MANAGER)
        }
    }

    fun openScannerCamera(forRetakeIndex: Int = -1) {
        _retakeTargetIndex.value = forRetakeIndex
        _liveScannerDetection.value = LiveDocumentDetectionState()
        navigateTo(Screen.DOCUMENT_SCANNER_CAMERA)
    }

    fun setAutoCaptureEnabled(enabled: Boolean) {
        _autoCaptureEnabled.value = enabled
    }

    fun updateLiveScannerDetection(state: LiveDocumentDetectionState) {
        _liveScannerDetection.value = state
    }

    /**
     * Continuous multi-page capture handler for Adobe Scan-style capture tray.
     * Detects document corners via CV engine, generates lossless PNG warped master
     * + Auto Enhance preview, and either appends to the capture tray or replaces a retaken page.
     */
    fun captureContinuousScannerPage(file: File, detectedQuadHint: QuadPoints? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val rawBmp = ImageDecoderUtils.decodeFullBitmap(context, Uri.fromFile(file), maxDimension = 2600)
                    ?: throw IllegalStateException("Could not decode captured photo")

                val autoCorners = detectedQuadHint?.takeIf { DocumentGeometryUtils.isValidConvexQuad(it) }
                    ?: DocumentVisionDetector.detectDocumentQuadOrNull(rawBmp)?.quad
                    ?: DocumentGeometryUtils.defaultMarginQuad()

                val ts = System.currentTimeMillis()
                val masterFile = File(context.cacheDir, "scan_master_${ts}_${file.nameWithoutExtension}.png")
                val procFile = File(context.cacheDir, "scan_proc_${ts}_${file.name}")

                val success = DocumentScannerUtils.processAndSaveScannedPage(
                    sourceBitmap = rawBmp,
                    corners = autoCorners,
                    rotationDegrees = 0,
                    mode = ScanEnhancementMode.AUTO_DOCUMENT,
                    adjustments = ScanAdjustmentParams(),
                    destFile = procFile,
                    warpedMasterDest = masterFile
                )
                val finalW = rawBmp.width
                val finalH = rawBmp.height
                rawBmp.recycle()

                if (!success) throw IllegalStateException("Failed to process scanned page")

                val item = ScannedPageItem(
                    rawImageFile = file,
                    processedImageFile = procFile,
                    warpedMasterFile = masterFile,
                    corners = autoCorners,
                    autoDetectedCorners = autoCorners,
                    rotationDegrees = 0,
                    enhancementMode = ScanEnhancementMode.AUTO_DOCUMENT,
                    width = finalW,
                    height = finalH
                )

                withContext(Dispatchers.Main) {
                    val retakeIdx = _retakeTargetIndex.value
                    if (retakeIdx in _scannedPages.value.indices) {
                        val oldItem = _scannedPages.value[retakeIdx]
                        val list = _scannedPages.value.toMutableList()
                        list[retakeIdx] = item
                        _scannedPages.value = list
                        _retakeTargetIndex.value = -1
                        cleanupPageFiles(oldItem)
                        navigateTo(Screen.DOCUMENT_SCANNER_MANAGER)
                    } else {
                        _scannedPages.value = _scannedPages.value + item
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    _errorMessage.value = "Failed to process captured image: ${e.message}"
                }
            }
        }
    }

    fun onScannerImageCaptured(file: File) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val bmp = ImageDecoderUtils.decodeFullBitmap(context, Uri.fromFile(file), maxDimension = 1600)
                val corners = if (bmp != null) {
                    val detected = DocumentScannerUtils.detectDocumentCorners(bmp)
                    bmp.recycle()
                    detected
                } else {
                    QuadPoints()
                }

                val ts = System.currentTimeMillis()
                val masterFile = File(context.cacheDir, "scan_master_${ts}.png")
                val procFile = File(context.cacheDir, "scan_proc_${ts}_${file.name}")
                val item = ScannedPageItem(
                    rawImageFile = file,
                    processedImageFile = procFile,
                    warpedMasterFile = masterFile,
                    corners = corners,
                    autoDetectedCorners = corners,
                    rotationDegrees = 0,
                    enhancementMode = ScanEnhancementMode.AUTO_DOCUMENT
                )

                withContext(Dispatchers.Main) {
                    _currentPageForCrop.value = item
                    navigateTo(Screen.DOCUMENT_SCANNER_CROP)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    _errorMessage.value = "Failed to process captured image: ${e.message}"
                }
            }
        }
    }

    fun importImageForScanner(uri: Uri) {
        importImagesForScanner(listOf(uri))
    }

    fun importImagesForScanner(uris: List<Uri>) {
        if (uris.isEmpty()) return

        if (uris.size == 1) {
            val uri = uris.first()
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    val ts = System.currentTimeMillis()
                    val tempRawFile = File(context.cacheDir, "scan_raw_import_${ts}.jpg")
                    context.contentResolver.openInputStream(uri)?.use { inStream ->
                        java.io.FileOutputStream(tempRawFile).use { outStream ->
                            inStream.copyTo(outStream)
                        }
                    } ?: throw IllegalStateException("Could not read selected photo")

                    val bmp = ImageDecoderUtils.decodeFullBitmap(context, Uri.fromFile(tempRawFile), maxDimension = 1600)
                    val corners = if (bmp != null) {
                        val detected = DocumentScannerUtils.detectDocumentCorners(bmp)
                        bmp.recycle()
                        detected
                    } else {
                        QuadPoints()
                    }

                    val masterFile = File(context.cacheDir, "scan_master_${ts}.png")
                    val procFile = File(context.cacheDir, "scan_proc_${ts}.jpg")
                    val item = ScannedPageItem(
                        rawImageFile = tempRawFile,
                        processedImageFile = procFile,
                        warpedMasterFile = masterFile,
                        corners = corners,
                        autoDetectedCorners = corners,
                        rotationDegrees = 0,
                        enhancementMode = ScanEnhancementMode.AUTO_DOCUMENT
                    )

                    withContext(Dispatchers.Main) {
                        _currentPageForCrop.value = item
                        navigateTo(Screen.DOCUMENT_SCANNER_CROP)
                    }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) {
                        _errorMessage.value = "Failed to import image: ${e.message}"
                    }
                }
            }
            return
        }

        // Batch gallery import: detect corners, warp lossless master, enhance each page cleanly
        _progress.value = OperationProgress(
            isRunning = true,
            title = "Importing Scanned Pages",
            current = 0,
            total = uris.size,
            detail = "Detecting document edges..."
        )
        viewModelScope.launch(Dispatchers.IO) {
            val newItems = mutableListOf<ScannedPageItem>()
            try {
                uris.forEachIndexed { idx, uri ->
                    withContext(Dispatchers.Main) {
                        _progress.value = OperationProgress(
                            isRunning = true,
                            title = "Importing Scanned Pages",
                            current = idx,
                            total = uris.size,
                            detail = "Processing photo ${idx + 1} of ${uris.size}..."
                        )
                    }
                    val ts = System.currentTimeMillis() + idx
                    val tempRawFile = File(context.cacheDir, "scan_raw_import_${ts}.jpg")
                    context.contentResolver.openInputStream(uri)?.use { inStream ->
                        java.io.FileOutputStream(tempRawFile).use { outStream ->
                            inStream.copyTo(outStream)
                        }
                    } ?: return@forEachIndexed

                    val bmp = ImageDecoderUtils.decodeFullBitmap(context, Uri.fromFile(tempRawFile), maxDimension = 2600)
                        ?: return@forEachIndexed
                    val corners = DocumentScannerUtils.detectDocumentCorners(bmp)
                    val masterFile = File(context.cacheDir, "scan_master_${ts}.png")
                    val procFile = File(context.cacheDir, "scan_proc_${ts}.jpg")

                    val ok = DocumentScannerUtils.processAndSaveScannedPage(
                        sourceBitmap = bmp,
                        corners = corners,
                        rotationDegrees = 0,
                        mode = ScanEnhancementMode.AUTO_DOCUMENT,
                        adjustments = ScanAdjustmentParams(),
                        destFile = procFile,
                        warpedMasterDest = masterFile
                    )
                    bmp.recycle()
                    if (ok) {
                        newItems.add(
                            ScannedPageItem(
                                rawImageFile = tempRawFile,
                                processedImageFile = procFile,
                                warpedMasterFile = masterFile,
                                corners = corners,
                                autoDetectedCorners = corners,
                                rotationDegrees = 0,
                                enhancementMode = ScanEnhancementMode.AUTO_DOCUMENT
                            )
                        )
                    }
                }

                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    if (newItems.isNotEmpty()) {
                        _scannedPages.value = _scannedPages.value + newItems
                        _retakeTargetIndex.value = -1
                        navigateTo(Screen.DOCUMENT_SCANNER_MANAGER)
                    } else {
                        _errorMessage.value = "Could not import selected photos."
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _errorMessage.value = "Failed to import images: ${e.message}"
                }
            }
        }
    }

    /**
     * Commits geometric perspective crop to lossless PNG warped master and opens the dedicated
     * Document Enhancement Studio for filter selection and brightness/contrast/sharpness tuning.
     */
    fun cropAndAdvanceToEnhance(
        corners: QuadPoints,
        rotationDegrees: Int
    ) {
        val currentItem = _currentPageForCrop.value ?: return

        _progress.value = OperationProgress(
            isRunning = true,
            title = "Applying Perspective Crop",
            current = 0,
            total = 1,
            detail = "Straightening document boundaries..."
        )

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val rawBmp = ImageDecoderUtils.decodeFullBitmap(context, Uri.fromFile(currentItem.rawImageFile), maxDimension = 2600)
                    ?: throw IllegalStateException("Could not load original image for perspective warping")

                val masterFile = currentItem.warpedMasterFile ?: File(
                    context.cacheDir,
                    "scan_master_${System.currentTimeMillis()}.png"
                )
                val adjustments = ScanAdjustmentParams(
                    brightness = currentItem.brightness,
                    contrast = currentItem.contrast,
                    sharpness = currentItem.sharpness
                )

                val success = DocumentScannerUtils.processAndSaveScannedPage(
                    sourceBitmap = rawBmp,
                    corners = corners,
                    rotationDegrees = rotationDegrees,
                    mode = currentItem.enhancementMode,
                    adjustments = adjustments,
                    destFile = currentItem.processedImageFile,
                    warpedMasterDest = masterFile
                )
                rawBmp.recycle()

                if (!success) throw IllegalStateException("Perspective processing failed")

                val updatedItem = currentItem.copy(
                    warpedMasterFile = masterFile,
                    corners = corners,
                    rotationDegrees = rotationDegrees
                )

                withContext(Dispatchers.Main) {
                    _currentPageForCrop.value = updatedItem
                    val existingIdx = _retakeTargetIndex.value
                    if (existingIdx in _scannedPages.value.indices) {
                        val list = _scannedPages.value.toMutableList()
                        list[existingIdx] = updatedItem
                        _scannedPages.value = list
                    }
                    _progress.value = OperationProgress(isRunning = false)
                    navigateTo(Screen.DOCUMENT_SCANNER_EDIT)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _errorMessage.value = "Crop failed: ${e.message}"
                }
            }
        }
    }

    /**
     * Warps, enhances, saves, and commits the active crop page directly to Scanned Pages Manager.
     */
    fun confirmCropAndSave(
        corners: QuadPoints,
        rotationDegrees: Int,
        mode: ScanEnhancementMode,
        onComplete: (() -> Unit)? = null
    ) {
        val currentItem = _currentPageForCrop.value ?: return

        _progress.value = OperationProgress(
            isRunning = true,
            title = "Processing Document",
            current = 0,
            total = 1,
            detail = "Applying perspective warp and ${mode.label} enhancement..."
        )

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val rawBmp = ImageDecoderUtils.decodeFullBitmap(context, Uri.fromFile(currentItem.rawImageFile), maxDimension = 2600)
                    ?: throw IllegalStateException("Could not load original image for perspective warping")

                val masterFile = currentItem.warpedMasterFile ?: File(
                    context.cacheDir,
                    "scan_master_${System.currentTimeMillis()}.png"
                )
                val adjustments = ScanAdjustmentParams(
                    brightness = currentItem.brightness,
                    contrast = currentItem.contrast,
                    sharpness = currentItem.sharpness
                )
                val procFile = currentItem.processedImageFile
                val success = DocumentScannerUtils.processAndSaveScannedPage(
                    sourceBitmap = rawBmp,
                    corners = corners,
                    rotationDegrees = rotationDegrees,
                    mode = mode,
                    adjustments = adjustments,
                    destFile = procFile,
                    warpedMasterDest = masterFile
                )
                rawBmp.recycle()

                if (!success) throw IllegalStateException("Perspective processing failed")

                val updatedItem = currentItem.copy(
                    warpedMasterFile = masterFile,
                    corners = corners,
                    rotationDegrees = rotationDegrees,
                    enhancementMode = mode
                )

                withContext(Dispatchers.Main) {
                    val retakeIdx = _retakeTargetIndex.value
                    if (retakeIdx in _scannedPages.value.indices) {
                        val list = _scannedPages.value.toMutableList()
                        list[retakeIdx] = updatedItem
                        _scannedPages.value = list
                    } else {
                        _scannedPages.value = _scannedPages.value + updatedItem
                    }
                    _retakeTargetIndex.value = -1
                    _currentPageForCrop.value = null
                    _progress.value = OperationProgress(isRunning = false)
                    onComplete?.invoke()
                    navigateTo(Screen.DOCUMENT_SCANNER_MANAGER)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _errorMessage.value = "Processing failed: ${e.message}"
                }
            }
        }
    }

    /**
     * Applies filter and manual brightness/contrast/sharpness edits from the lossless warped master
     * without repeated JPEG degradation, then commits to the page list.
     */
    fun applyEnhancementEdits(
        mode: ScanEnhancementMode,
        brightness: Float,
        contrast: Float,
        sharpness: Float,
        extraRotationDegrees: Int = 0
    ) {
        val currentItem = _currentPageForCrop.value ?: return

        _progress.value = OperationProgress(
            isRunning = true,
            title = "Applying Document Enhancement",
            current = 0,
            total = 1,
            detail = "Rendering ${mode.label}..."
        )

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val masterFile = currentItem.warpedMasterFile ?: File(
                    context.cacheDir,
                    "scan_master_${System.currentTimeMillis()}.png"
                )
                val masterExists = masterFile.exists() && masterFile.length() > 0L

                val masterBmp = if (masterExists) {
                    ImageDecoderUtils.decodeFullBitmap(context, Uri.fromFile(masterFile), maxDimension = 2600)
                } else {
                    val rawBmp = ImageDecoderUtils.decodeFullBitmap(context, Uri.fromFile(currentItem.rawImageFile), maxDimension = 2600)
                    if (rawBmp != null) {
                        val warped = DocumentImageProcessor.warpPerspective(rawBmp, currentItem.corners, currentItem.rotationDegrees)
                        rawBmp.recycle()
                        java.io.FileOutputStream(masterFile).use { out ->
                            warped.compress(Bitmap.CompressFormat.PNG, 100, out)
                        }
                        warped
                    } else null
                } ?: throw IllegalStateException("Could not load warped document image")

                val normExtra = ((extraRotationDegrees % 360) + 360) % 360
                val orientedMaster = if (normExtra != 0) {
                    val rot = DocumentImageProcessor.rotateBitmapClean(masterBmp, normExtra)
                    if (rot !== masterBmp) masterBmp.recycle()
                    java.io.FileOutputStream(masterFile).use { out ->
                        rot.compress(Bitmap.CompressFormat.PNG, 100, out)
                    }
                    rot
                } else {
                    masterBmp
                }

                val newTotalRot = ((currentItem.rotationDegrees + normExtra) % 360 + 360) % 360
                val adjustments = ScanAdjustmentParams(
                    brightness = brightness,
                    contrast = contrast,
                    sharpness = sharpness
                )

                val ok = DocumentImageProcessor.applyEnhancementFromMasterAndSave(
                    masterBitmap = orientedMaster,
                    mode = mode,
                    adjustments = adjustments,
                    rotationDeltaDegrees = 0,
                    destFile = currentItem.processedImageFile
                )
                orientedMaster.recycle()

                if (!ok) throw IllegalStateException("Enhancement rendering failed")

                val updatedItem = currentItem.copy(
                    warpedMasterFile = masterFile,
                    rotationDegrees = newTotalRot,
                    enhancementMode = mode,
                    brightness = brightness,
                    contrast = contrast,
                    sharpness = sharpness
                )

                withContext(Dispatchers.Main) {
                    val targetIdx = _retakeTargetIndex.value
                    if (targetIdx in _scannedPages.value.indices) {
                        val list = _scannedPages.value.toMutableList()
                        list[targetIdx] = updatedItem
                        _scannedPages.value = list
                    } else {
                        val existingById = _scannedPages.value.indexOfFirst { it.id == updatedItem.id }
                        if (existingById != -1) {
                            val list = _scannedPages.value.toMutableList()
                            list[existingById] = updatedItem
                            _scannedPages.value = list
                        } else {
                            _scannedPages.value = _scannedPages.value + updatedItem
                        }
                    }
                    _retakeTargetIndex.value = -1
                    _currentPageForCrop.value = null
                    _progress.value = OperationProgress(isRunning = false)
                    navigateTo(Screen.DOCUMENT_SCANNER_MANAGER)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _errorMessage.value = "Failed to enhance document: ${e.message}"
                }
            }
        }
    }

    /**
     * Opens the dedicated Enhancement Studio for a page in the manager grid.
     */
    fun openEnhancePage(pageIndex: Int) {
        val list = _scannedPages.value
        if (pageIndex in list.indices) {
            _retakeTargetIndex.value = pageIndex
            _currentPageForCrop.value = list[pageIndex]
            navigateTo(Screen.DOCUMENT_SCANNER_EDIT)
        }
    }

    /**
     * Opens Crop & Perspective Boundary adjustment for an existing page.
     */
    fun editScannedPage(pageIndex: Int) {
        val list = _scannedPages.value
        if (pageIndex in list.indices) {
            _retakeTargetIndex.value = pageIndex
            _currentPageForCrop.value = list[pageIndex]
            navigateTo(Screen.DOCUMENT_SCANNER_CROP)
        }
    }

    fun openActiveCropScreen() {
        if (_currentPageForCrop.value != null) {
            navigateTo(Screen.DOCUMENT_SCANNER_CROP)
        }
    }

    fun cancelActiveScannerEdit() {
        _currentPageForCrop.value = null
        _retakeTargetIndex.value = -1
        if (_scannedPages.value.isNotEmpty()) {
            navigateTo(Screen.DOCUMENT_SCANNER_MANAGER)
        } else {
            navigateTo(Screen.DOCUMENT_SCANNER_CAMERA)
        }
    }

    fun deleteScannedPage(id: String) {
        val item = _scannedPages.value.find { it.id == id }
        _scannedPages.update { list -> list.filterNot { it.id == id } }
        cleanupPageFiles(item)
    }

    fun reorderScannedPages(fromIndex: Int, toIndex: Int) {
        _scannedPages.update { list ->
            if (fromIndex in list.indices && toIndex in list.indices && fromIndex != toIndex) {
                val mutable = list.toMutableList()
                val item = mutable.removeAt(fromIndex)
                mutable.add(toIndex, item)
                mutable
            } else list
        }
    }

    fun rotateScannedPageQuick(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val list = _scannedPages.value.toMutableList()
            val idx = list.indexOfFirst { it.id == id }
            if (idx != -1) {
                val item = list[idx]
                val newRot = (item.rotationDegrees + 90) % 360
                val rawBmp = ImageDecoderUtils.decodeFullBitmap(context, Uri.fromFile(item.rawImageFile), maxDimension = 2600)
                if (rawBmp != null) {
                    val masterFile = item.warpedMasterFile ?: File(
                        context.cacheDir,
                        "scan_master_${System.currentTimeMillis()}.png"
                    )
                    DocumentScannerUtils.processAndSaveScannedPage(
                        sourceBitmap = rawBmp,
                        corners = item.corners,
                        rotationDegrees = newRot,
                        mode = item.enhancementMode,
                        adjustments = ScanAdjustmentParams(
                            brightness = item.brightness,
                            contrast = item.contrast,
                            sharpness = item.sharpness
                        ),
                        destFile = item.processedImageFile,
                        warpedMasterDest = masterFile
                    )
                    rawBmp.recycle()
                    withContext(Dispatchers.Main) {
                        val currentList = _scannedPages.value.toMutableList()
                        val curIdx = currentList.indexOfFirst { it.id == id }
                        if (curIdx != -1) {
                            currentList[curIdx] = currentList[curIdx].copy(
                                rotationDegrees = newRot,
                                warpedMasterFile = masterFile
                            )
                            _scannedPages.value = currentList
                        }
                    }
                }
            }
        }
    }

    fun clearScannedPages() {
        val pages = _scannedPages.value
        _scannedPages.value = emptyList()
        viewModelScope.launch(Dispatchers.IO) {
            for (p in pages) {
                cleanupPageFiles(p)
            }
        }
    }

    private fun cleanupPageFiles(item: ScannedPageItem?) {
        if (item == null) return
        try {
            item.processedImageFile.delete()
            item.rawImageFile.delete()
            item.warpedMasterFile?.delete()
        } catch (_: Exception) {
        }
    }

    fun exportScannedPagesToPdf(
        customFilename: String? = null,
        quality: ScanExportQuality = ScanExportQuality.HIGH,
        enableOcr: Boolean = false
    ) {
        val pages = _scannedPages.value
        if (pages.isEmpty()) {
            _errorMessage.value = "No scanned pages to export."
            return
        }

        isCancellationRequested = false
        _progress.value = OperationProgress(
            isRunning = true,
            title = "Creating Scanned PDF",
            current = 0,
            total = pages.size,
            detail = "Starting document PDF generation (${quality.label})..."
        )

        activeJob = viewModelScope.launch(Dispatchers.IO) {
            val reservationId = RewardedAdManager.reserveCredit()
            if (reservationId == null) {
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _errorMessage.value = "Your rewarded uses have been exhausted. Watch an advertisement to unlock 5 more tool uses."
                }
                return@launch
            }

            val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
            val rawName = customFilename?.trim()?.takeIf { it.isNotEmpty() } ?: "Scan_$timeStamp"
            val sanitizedBase = rawName.replace(Regex("[\\\\/:*?\"<>|]"), "_").removeSuffix(".pdf")
            val finalFileName = "${sanitizedBase.ifBlank { "Scan_$timeStamp" }}.pdf"
            val destFile = File(FileUtils.createOutputDir(context), finalFileName)

            var totalBytes = 0L
            pages.forEach { totalBytes += it.processedImageFile.length() }

            try {
                val outcome = DocumentImageProcessor.exportScannedPagesToPdf(
                    context = context,
                    pages = pages,
                    destFile = destFile,
                    quality = quality,
                    enableOcr = enableOcr,
                    onProgress = { cur, tot, msg ->
                        _progress.value = OperationProgress(
                            isRunning = true,
                            title = "Creating Scanned PDF",
                            current = cur,
                            total = tot,
                            detail = msg
                        )
                    },
                    isCancelled = { isCancellationRequested }
                )

                refreshRecentFiles()

                val ocrNote = when {
                    !outcome.ocrRequested -> ""
                    outcome.ocrAppliedPages > 0 -> "\nSearchable OCR text embedded on ${outcome.ocrAppliedPages}/${outcome.pageCount} page(s)."
                    else -> "\nSearchable OCR was requested, but no selectable text was detected or OCR engine was unavailable."
                }

                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _operationResult.value = OperationResult(
                        title = "PDF Created Successfully",
                        message = "Saved ${outcome.pageCount} scanned document page(s) (${quality.label} quality).$ocrNote\nAdded to Recent Generated Files.",
                        isSuccess = true,
                        file = outcome.file,
                        fileSizeBytes = outcome.file.length(),
                        originalSizeBytes = totalBytes,
                        pageCount = outcome.pageCount,
                        itemsProcessed = pages.size
                    )
                }
            } catch (e: CancellationException) {
                destFile.delete()
                RewardedAdManager.releaseReservation(reservationId)
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                }
            } catch (e: Exception) {
                destFile.delete()
                RewardedAdManager.releaseReservation(reservationId)
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _errorMessage.value = "Failed to export PDF: ${e.message ?: "Unknown error"}"
                }
            }
        }
    }

    // ==========================================
    // 7. PDF COMPRESSION
    // ==========================================
    fun selectPdfForCompression(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val meta = FileUtils.getFileMeta(context, uri)
                val pages = PdfUtils.getPdfPageCount(context, uri)
                if (pages <= 0) {
                    withContext(Dispatchers.Main) {
                        _errorMessage.value = "Selected file is not a valid PDF or has 0 pages."
                    }
                    return@launch
                }
                withContext(Dispatchers.Main) {
                    _pdfCompressionItem.value = PdfItem(
                        uri = uri,
                        name = meta.name,
                        sizeBytes = meta.sizeBytes,
                        pageCount = pages
                    )
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    _errorMessage.value = "Could not read selected PDF: ${e.message}"
                }
            }
        }
    }

    fun setPdfCompressionLevel(level: PdfCompressionLevel) {
        _pdfCompressionLevel.value = level
    }

    fun clearPdfCompressionSelection() {
        _pdfCompressionItem.value = null
    }

    fun compressSelectedPdf() {
        val item = _pdfCompressionItem.value
        if (item == null) {
            _errorMessage.value = "Please select a PDF file first."
            return
        }

        val level = _pdfCompressionLevel.value
        isCancellationRequested = false

        _progress.value = OperationProgress(
            isRunning = true,
            title = "Compressing PDF",
            current = 0,
            total = item.pageCount,
            detail = "Starting compression (${level.label})..."
        )

        activeJob = viewModelScope.launch(Dispatchers.IO) {
            val reservationId = RewardedAdManager.reserveCredit()
            if (reservationId == null) {
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _errorMessage.value = "Your rewarded uses have been exhausted. Watch an advertisement to unlock 5 more tool uses."
                }
                return@launch
            }

            val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
            val cleanBaseName = item.name.substringBeforeLast(".")
            val destFile = File(FileUtils.createOutputDir(context), "${cleanBaseName}_compressed_$timeStamp.pdf")

            try {
                PdfUtils.compressPdf(
                    context = context,
                    sourceUri = item.uri,
                    destFile = destFile,
                    level = level,
                    onProgress = { cur, tot, msg ->
                        _progress.value = OperationProgress(
                            isRunning = true,
                            title = "Compressing PDF",
                            current = cur,
                            total = tot,
                            detail = msg
                        )
                    },
                    isCancelled = { isCancellationRequested }
                )

                val originalSize = if (item.sizeBytes > 0) item.sizeBytes else {
                    try {
                        context.contentResolver.openFileDescriptor(item.uri, "r")?.use { it.statSize } ?: 0L
                    } catch (_: Exception) { 0L }
                }
                val compressedSize = destFile.length()

                if (originalSize > 0 && compressedSize >= originalSize) {
                    // PDF was already optimized
                    destFile.delete()
                    RewardedAdManager.releaseReservation(reservationId)
                    withContext(Dispatchers.Main) {
                        _progress.value = OperationProgress(isRunning = false)
                        _errorMessage.value = "This PDF is already optimized. Further compression would reduce quality without meaningfully reducing file size (${FileUtils.formatFileSize(originalSize)})."
                    }
                    return@launch
                }

                val savedBytes = (originalSize - compressedSize).coerceAtLeast(0L)
                val savingsPercent = if (originalSize > 0) {
                    ((savedBytes.toDouble() / originalSize.toDouble()) * 100).toInt()
                } else 0

                val pageCount = PdfUtils.validatePdf(destFile)
                refreshRecentFiles()

                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _operationResult.value = OperationResult(
                        title = "Compression Complete",
                        message = "Reduced from ${FileUtils.formatFileSize(originalSize)} to ${FileUtils.formatFileSize(compressedSize)}.\nSaved ${FileUtils.formatFileSize(savedBytes)} ($savingsPercent% reduction).\nAdded to Recent Generated Files.",
                        isSuccess = true,
                        file = destFile,
                        fileSizeBytes = compressedSize,
                        originalSizeBytes = originalSize,
                        pageCount = pageCount,
                        itemsProcessed = 1
                    )
                }
            } catch (e: CancellationException) {
                destFile.delete()
                RewardedAdManager.releaseReservation(reservationId)
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                }
            } catch (e: Exception) {
                destFile.delete()
                RewardedAdManager.releaseReservation(reservationId)
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _errorMessage.value = e.message ?: "Failed to compress PDF."
                }
            }
        }
    }

    // ==========================================
    // 8. PDF PROTECT (PASSWORD & SECURITY)
    // ==========================================
    fun selectPdfForProtect(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val meta = FileUtils.getFileMeta(context, uri)
                val (isEncrypted, pages) = PdfUtils.checkPdfEncryptionStatus(context, uri)
                withContext(Dispatchers.Main) {
                    val defaultName = meta.name.substringBeforeLast(".") + "_protected.pdf"
                    _protectItem.value = PdfProtectItem(
                        uri = uri,
                        name = meta.name,
                        sizeBytes = meta.sizeBytes,
                        pageCount = pages,
                        isAlreadyEncrypted = isEncrypted
                    )
                    _protectCustomFilename.value = defaultName
                    _protectPassword.value = ""
                    _protectConfirmPassword.value = ""
                    _protectExistingPassword.value = ""
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    _errorMessage.value = "Could not inspect selected PDF: ${e.message}"
                }
            }
        }
    }

    fun setProtectPassword(pw: String) {
        _protectPassword.value = pw
    }

    fun setProtectConfirmPassword(pw: String) {
        _protectConfirmPassword.value = pw
    }

    fun setProtectExistingPassword(pw: String) {
        _protectExistingPassword.value = pw
    }

    fun setProtectCustomFilename(name: String) {
        _protectCustomFilename.value = name
    }

    fun clearProtectSelection() {
        _protectItem.value = null
        _protectPassword.value = ""
        _protectConfirmPassword.value = ""
        _protectExistingPassword.value = ""
        _protectCustomFilename.value = ""
    }

    fun protectSelectedPdf() {
        val item = _protectItem.value
        if (item == null) {
            _errorMessage.value = "Please select a PDF file first."
            return
        }

        val password = _protectPassword.value
        val confirm = _protectConfirmPassword.value
        val existing = _protectExistingPassword.value

        if (password.length < 8) {
            _errorMessage.value = "Password must be at least 8 characters long."
            return
        }

        if (password != confirm) {
            _errorMessage.value = "Passwords do not match. Please re-enter confirmation password."
            return
        }

        if (item.isAlreadyEncrypted && existing.isBlank()) {
            _errorMessage.value = "This document is already password-protected. Please enter the current password to unlock and re-protect it."
            return
        }

        val outName = if (_protectCustomFilename.value.isNotBlank()) {
            val n = _protectCustomFilename.value.trim()
            if (n.endsWith(".pdf", ignoreCase = true)) n else "$n.pdf"
        } else {
            val clean = item.name.substringBeforeLast(".")
            "${clean}_protected.pdf"
        }

        isCancellationRequested = false
        _progress.value = OperationProgress(
            isRunning = true,
            title = "Protecting PDF",
            current = 0,
            total = 100,
            detail = "Applying standards-compliant AES-256 encryption..."
        )

        activeJob = viewModelScope.launch(Dispatchers.IO) {
            val reservationId = RewardedAdManager.reserveCredit()
            if (reservationId == null) {
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _errorMessage.value = "Your rewarded uses have been exhausted. Watch an advertisement to unlock 5 more tool uses."
                }
                return@launch
            }

            val outDir = FileUtils.createOutputDir(context)
            val destFile = File(outDir, outName)

            try {
                PdfUtils.protectPdf(
                    context = context,
                    sourceUri = item.uri,
                    destFile = destFile,
                    userPassword = password,
                    existingPassword = if (item.isAlreadyEncrypted) existing else null,
                    keyLength = 256,
                    onProgress = { msg ->
                        _progress.value = OperationProgress(
                            isRunning = true,
                            title = "Protecting PDF",
                            current = 50,
                            total = 100,
                            detail = msg
                        )
                    }
                )

                val originalSize = item.sizeBytes
                val protectedSize = destFile.length()
                val pageCount = try {
                    PDDocument.load(destFile, password, MemoryUsageSetting.setupTempFileOnly()).use { it.numberOfPages }
                } catch (ignored: Exception) {
                    item.pageCount
                }

                refreshRecentFiles()

                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    // Clear password from state for privacy/security
                    _protectPassword.value = ""
                    _protectConfirmPassword.value = ""
                    _protectExistingPassword.value = ""

                    _operationResult.value = OperationResult(
                        title = "PDF Protected Successfully",
                        message = "Genuine AES-256 opening-password protection applied to ${destFile.name}.\nSize: ${FileUtils.formatFileSize(protectedSize)}\n\nOpening this document in any external reader will require the password.",
                        isSuccess = true,
                        file = destFile,
                        fileSizeBytes = protectedSize,
                        originalSizeBytes = originalSize,
                        pageCount = pageCount,
                        itemsProcessed = 1
                    )
                }
            } catch (e: CancellationException) {
                destFile.delete()
                RewardedAdManager.releaseReservation(reservationId)
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                }
            } catch (e: Exception) {
                destFile.delete()
                RewardedAdManager.releaseReservation(reservationId)
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _errorMessage.value = e.message ?: "Failed to protect PDF."
                }
            }
        }
    }

    // ==========================================
    // 9. PDF UNLOCK (REMOVE PASSWORD & RESTRICTIONS)
    // ==========================================
    fun selectPdfForUnlock(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val meta = FileUtils.getFileMeta(context, uri)
                val (isEncrypted, pages) = PdfUtils.checkPdfEncryptionStatus(context, uri)
                val defaultName = meta.name.substringBeforeLast(".") + "_unlocked.pdf"

                withContext(Dispatchers.Main) {
                    _unlockItem.value = PdfUnlockItem(
                        uri = uri,
                        name = meta.name,
                        sizeBytes = meta.sizeBytes,
                        pageCount = pages,
                        isEncrypted = isEncrypted
                    )
                    _unlockCustomFilename.value = defaultName
                    _unlockPassword.value = ""

                    if (!isEncrypted) {
                        _errorMessage.value = "This PDF is already unlocked. No password or security restrictions are present."
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    _errorMessage.value = "Could not inspect selected PDF: ${e.message}"
                }
            }
        }
    }

    fun setUnlockPassword(pw: String) {
        _unlockPassword.value = pw
    }

    fun setUnlockCustomFilename(name: String) {
        _unlockCustomFilename.value = name
    }

    fun clearUnlockSelection() {
        _unlockItem.value = null
        _unlockPassword.value = ""
        _unlockCustomFilename.value = ""
    }

    fun unlockSelectedPdf() {
        val item = _unlockItem.value
        if (item == null) {
            _errorMessage.value = "Please select a PDF file first."
            return
        }

        if (!item.isEncrypted) {
            _errorMessage.value = "This PDF is already unlocked."
            return
        }

        val password = _unlockPassword.value
        if (password.isBlank()) {
            _errorMessage.value = "Please enter the password used to protect this PDF."
            return
        }

        val outName = if (_unlockCustomFilename.value.isNotBlank()) {
            val n = _unlockCustomFilename.value.trim()
            if (n.endsWith(".pdf", ignoreCase = true)) n else "$n.pdf"
        } else {
            val clean = item.name.substringBeforeLast(".")
            "${clean}_unlocked.pdf"
        }

        isCancellationRequested = false
        _progress.value = OperationProgress(
            isRunning = true,
            title = "Unlocking PDF",
            current = 0,
            total = 100,
            detail = "Authenticating and removing security restrictions..."
        )

        activeJob = viewModelScope.launch(Dispatchers.IO) {
            val reservationId = RewardedAdManager.reserveCredit()
            if (reservationId == null) {
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _errorMessage.value = "Your rewarded uses have been exhausted. Watch an advertisement to unlock 5 more tool uses."
                }
                return@launch
            }

            val outDir = FileUtils.createOutputDir(context)
            val destFile = File(outDir, outName)

            try {
                PdfUtils.unlockPdf(
                    context = context,
                    sourceUri = item.uri,
                    destFile = destFile,
                    password = password,
                    onProgress = { msg ->
                        _progress.value = OperationProgress(
                            isRunning = true,
                            title = "Unlocking PDF",
                            current = 50,
                            total = 100,
                            detail = msg
                        )
                    }
                )

                val originalSize = item.sizeBytes
                val unlockedSize = destFile.length()
                val pageCount = try {
                    PDDocument.load(destFile, MemoryUsageSetting.setupTempFileOnly()).use { it.numberOfPages }
                } catch (ignored: Exception) {
                    item.pageCount
                }

                refreshRecentFiles()

                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    // Clear password from memory immediately for privacy
                    _unlockPassword.value = ""

                    _operationResult.value = OperationResult(
                        title = "PDF Unlocked Successfully",
                        message = "All passwords and security restrictions removed from ${destFile.name}.\nSize: ${FileUtils.formatFileSize(unlockedSize)}\n\nThe document can now be opened freely in any PDF reader without a password.",
                        isSuccess = true,
                        file = destFile,
                        fileSizeBytes = unlockedSize,
                        originalSizeBytes = originalSize,
                        pageCount = pageCount,
                        itemsProcessed = 1
                    )
                }
            } catch (e: CancellationException) {
                destFile.delete()
                RewardedAdManager.releaseReservation(reservationId)
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                }
            } catch (e: Exception) {
                destFile.delete()
                RewardedAdManager.releaseReservation(reservationId)
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _errorMessage.value = e.message ?: "Failed to unlock PDF."
                }
            }
        }
    }

    // ==========================================
    // 10. PDF EDITOR (EDIT TEXT, IMAGES & PAGES)
    // ==========================================
    fun selectPdfForEditor(uri: Uri, password: String? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val meta = FileUtils.getFileMeta(context, uri)
                val (isEncrypted, _) = PdfUtils.checkPdfEncryptionStatus(context, uri)

                // Copy source to a local working file in cache
                val cacheFile = File(context.cacheDir, "editor_working_${System.currentTimeMillis()}.pdf")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    cacheFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                } ?: throw IllegalStateException("Cannot read selected PDF")

                if (isEncrypted && password.isNullOrBlank()) {
                    withContext(Dispatchers.Main) {
                        _editorSourceUri.value = uri
                        _editorWorkingFile.value = cacheFile
                        _editorPdfName.value = meta.name
                        _editorPdfSizeBytes.value = meta.sizeBytes
                        _editorIsEncrypted.value = true
                        _editorCustomFilename.value = meta.name.substringBeforeLast(".") + "_edited.pdf"
                    }
                    return@launch
                }

                PdfApplication.ensurePdfBoxInitialized(context)
                val doc = if (!password.isNullOrBlank()) {
                    PDDocument.load(cacheFile, password, MemoryUsageSetting.setupTempFileOnly())
                } else {
                    PDDocument.load(cacheFile, MemoryUsageSetting.setupTempFileOnly())
                }

                // If decrypted with password, write an unencrypted working copy so PdfRenderer displays pages cleanly
                if (!password.isNullOrBlank() && doc.isEncrypted) {
                    doc.isAllSecurityToBeRemoved = true
                    val unlockedTmp = File(context.cacheDir, "editor_unlocked_${System.currentTimeMillis()}.pdf")
                    doc.save(unlockedTmp)
                    unlockedTmp.copyTo(cacheFile, overwrite = true)
                    unlockedTmp.delete()
                }

                val count = doc.numberOfPages
                val pagesList = (0 until count).map { i ->
                    val page = doc.getPage(i)
                    val box = page.cropBox ?: page.mediaBox ?: PDRectangle.A4
                    val baseRot = ((page.rotation % 360) + 360) % 360
                    EditorPageItem(
                        pageIndex = i,
                        rotation = 0,
                        widthPt = box.width,
                        heightPt = box.height,
                        isDeleted = false,
                        pageId = UUID.randomUUID().toString(),
                        baseRotation = baseRot
                    )
                }
                doc.close()

                withContext(Dispatchers.Main) {
                    _editorSourceUri.value = uri
                    _editorWorkingFile.value = cacheFile
                    _editorPdfName.value = meta.name
                    _editorPdfSizeBytes.value = meta.sizeBytes
                    _editorPages.value = pagesList
                    _editorCurrentPageIndex.value = 0
                    _editorActiveTool.value = EditorTool.SELECT
                    _editorElements.value = emptyList()
                    _editorSelectedElement.value = null
                    _editorUndoStack.value = emptyList()
                    _editorRedoStack.value = emptyList()
                    _editorCustomFilename.value = meta.name.substringBeforeLast(".") + "_edited.pdf"
                    _editorIsEncrypted.value = false
                    _editorPassword.value = ""
                    _editorZoomScale.value = 1f

                    renderEditorPage(0)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    _errorMessage.value = "Failed to load PDF in Editor: ${e.message}"
                }
            }
        }
    }

    fun renderEditorPage(index: Int) {
        val file = _editorWorkingFile.value ?: return
        val pages = _editorPages.value.filter { !it.isDeleted }
        val targetItem = pages.getOrNull(index) ?: return

        viewModelScope.launch(Dispatchers.IO) {
            try {
                if (targetItem.isNewlyInserted) {
                    val bmp = if (targetItem.insertedImageFile != null && targetItem.insertedImageFile.exists()) {
                        val raw = BitmapFactory.decodeFile(targetItem.insertedImageFile.absolutePath)
                        if (raw != null && targetItem.rotation % 360 != 0) {
                            val mat = android.graphics.Matrix().apply { postRotate(targetItem.rotation.toFloat()) }
                            val rotBmp = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, mat, true)
                            if (rotBmp !== raw) raw.recycle()
                            rotBmp
                        } else {
                            raw
                        }
                    } else {
                        val (vw, vh) = com.example.util.PdfEditorGeometry.visualPageSizePt(targetItem)
                        val scale = (1200f / maxOf(vw, vh)).coerceIn(1.0f, 2.2f)
                        val blank = Bitmap.createBitmap(
                            (vw * scale).toInt().coerceAtLeast(100),
                            (vh * scale).toInt().coerceAtLeast(100),
                            Bitmap.Config.ARGB_8888
                        )
                        blank.eraseColor(android.graphics.Color.WHITE)
                        blank
                    }
                    withContext(Dispatchers.Main) {
                        _editorCurrentPageBitmap.value = bmp
                    }
                    return@launch
                }

                val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                val renderer = PdfRenderer(pfd)
                if (targetItem.pageIndex in 0 until renderer.pageCount) {
                    val page = renderer.openPage(targetItem.pageIndex)
                    val scale = (1400f / maxOf(page.width, page.height)).coerceIn(1.0f, 3.0f)
                    val bw = (page.width * scale).toInt().coerceAtLeast(1)
                    val bh = (page.height * scale).toInt().coerceAtLeast(1)
                    val rawBitmap = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
                    val canvas = android.graphics.Canvas(rawBitmap)
                    canvas.drawColor(android.graphics.Color.WHITE)
                    page.render(rawBitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    page.close()
                    renderer.close()
                    pfd.close()

                    val finalBitmap = if (targetItem.rotation % 360 != 0) {
                        val mat = android.graphics.Matrix().apply { postRotate(targetItem.rotation.toFloat()) }
                        val rotated = Bitmap.createBitmap(rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, mat, true)
                        if (rotated !== rawBitmap) rawBitmap.recycle()
                        rotated
                    } else {
                        rawBitmap
                    }

                    withContext(Dispatchers.Main) {
                        _editorCurrentPageBitmap.value = finalBitmap
                    }
                } else {
                    renderer.close()
                    pfd.close()
                }
            } catch (_: Throwable) {
                // Fallback paper bitmap when native PdfRenderer is unavailable (e.g. JVM Robolectric or restricted PDFs)
                val (vw, vh) = com.example.util.PdfEditorGeometry.visualPageSizePt(targetItem)
                val scale = (1000f / maxOf(vw, vh)).coerceIn(0.5f, 2.0f)
                val fallback = Bitmap.createBitmap(
                    (vw * scale).toInt().coerceAtLeast(100),
                    (vh * scale).toInt().coerceAtLeast(100),
                    Bitmap.Config.ARGB_8888
                )
                fallback.eraseColor(android.graphics.Color.WHITE)
                withContext(Dispatchers.Main) {
                    _editorCurrentPageBitmap.value = fallback
                }
            }
        }
    }

    fun currentActiveEditorPage(): EditorPageItem? {
        val activePages = _editorPages.value.filter { !it.isDeleted }
        return activePages.getOrNull(_editorCurrentPageIndex.value)
    }

    fun setEditorCurrentPage(index: Int) {
        val pages = _editorPages.value.filter { !it.isDeleted }
        if (index in pages.indices) {
            _editorCurrentPageIndex.value = index
            _editorSelectedElement.value = null
            renderEditorPage(index)
        }
    }

    fun setEditorActiveTool(tool: EditorTool) {
        _editorActiveTool.value = tool
        if (tool != EditorTool.SELECT && tool != EditorTool.TEXT) {
            // Keep selected only when switching to SELECT or inline editing text
            if (tool == EditorTool.VIEW) {
                _editorSelectedElement.value = null
            }
        }
    }

    fun setEditorSelectedElement(element: EditorElement?) {
        _editorSelectedElement.value = element
    }

    fun setEditorZoomScale(zoom: Float) {
        _editorZoomScale.value = zoom.coerceIn(
            com.example.util.PdfEditorGeometry.MIN_ZOOM,
            com.example.util.PdfEditorGeometry.MAX_ZOOM
        )
    }

    fun setEditorCustomFilename(name: String) {
        _editorCustomFilename.value = name
    }

    fun setEditorPassword(pw: String) {
        _editorPassword.value = pw
    }

    fun addEditorElement(element: EditorElement, selectAfterAdd: Boolean = true) {
        val activePages = _editorPages.value.filter { !it.isDeleted }
        val resolvedPage = activePages.getOrNull(element.pageIndex) ?: activePages.getOrNull(_editorCurrentPageIndex.value)
        val boundElement = if (element.pageId.isBlank() && resolvedPage != null) {
            element.copy(pageId = resolvedPage.pageId)
        } else {
            element
        }
        _editorElements.value = _editorElements.value + boundElement
        if (selectAfterAdd) {
            _editorSelectedElement.value = boundElement
        }
        _editorUndoStack.value = _editorUndoStack.value + EditorCommand.AddElement(boundElement)
        _editorRedoStack.value = emptyList()
    }

    fun removeEditorElement(element: EditorElement) {
        _editorElements.value = _editorElements.value.filter { it.id != element.id }
        if (_editorSelectedElement.value?.id == element.id) {
            _editorSelectedElement.value = null
        }
        _editorUndoStack.value = _editorUndoStack.value + EditorCommand.RemoveElement(element)
        _editorRedoStack.value = emptyList()
    }

    /**
     * Live in-place update during continuous drag/resize/slider without flooding Undo history.
     */
    fun updateEditorElementLive(updated: EditorElement) {
        _editorElements.value = _editorElements.value.map { if (it.id == updated.id) updated else it }
        if (_editorSelectedElement.value?.id == updated.id) {
            _editorSelectedElement.value = updated
        }
    }

    /**
     * Commits an already live-updated element change onto the Undo stack.
     */
    fun commitEditorElementChange(before: EditorElement, after: EditorElement) {
        if (before == after) return
        _editorElements.value = _editorElements.value.map { if (it.id == after.id) after else it }
        if (_editorSelectedElement.value?.id == after.id) {
            _editorSelectedElement.value = after
        }
        _editorUndoStack.value = _editorUndoStack.value + EditorCommand.ModifyElement(before, after)
        _editorRedoStack.value = emptyList()
    }

    fun modifyEditorElement(before: EditorElement, after: EditorElement) {
        if (before == after) return
        _editorElements.value = _editorElements.value.map { if (it.id == before.id) after else it }
        if (_editorSelectedElement.value?.id == before.id) {
            _editorSelectedElement.value = after
        }
        _editorUndoStack.value = _editorUndoStack.value + EditorCommand.ModifyElement(before, after)
        _editorRedoStack.value = emptyList()
    }

    fun duplicateEditorElement(element: EditorElement) {
        val shifted = com.example.util.PdfEditorGeometry.moveElement(element, 0.03f, 0.03f)
        val clone = shifted.copy(
            id = UUID.randomUUID().toString(),
            isLocked = false
        )
        addEditorElement(clone, selectAfterAdd = true)
    }

    fun toggleEditorElementVisibility(elementId: String) {
        val target = _editorElements.value.find { it.id == elementId } ?: return
        val updated = target.copy(isVisible = !target.isVisible)
        modifyEditorElement(target, updated)
        if (!updated.isVisible && _editorSelectedElement.value?.id == elementId) {
            _editorSelectedElement.value = null
        }
    }

    fun toggleEditorElementLock(elementId: String) {
        val target = _editorElements.value.find { it.id == elementId } ?: return
        modifyEditorElement(target, target.copy(isLocked = !target.isLocked))
    }

    fun moveEditorElementLayer(elementId: String, direction: Int) {
        val current = _editorElements.value
        val target = current.find { it.id == elementId } ?: return
        val pageId = target.pageId
        val pageIndices = current.indices.filter { idx ->
            val e = current[idx]
            if (pageId.isNotBlank()) e.pageId == pageId else e.pageIndex == target.pageIndex
        }
        val posInPage = pageIndices.indexOfFirst { current[it].id == elementId }
        if (posInPage < 0) return

        val swapPagePos = when {
            direction > 0 -> (posInPage + 1).coerceAtMost(pageIndices.lastIndex)
            direction < 0 -> (posInPage - 1).coerceAtLeast(0)
            else -> posInPage
        }
        if (swapPagePos == posInPage) return

        val fromGlobal = pageIndices[posInPage]
        val toGlobal = pageIndices[swapPagePos]
        val reordered = current.toMutableList()
        val item = reordered.removeAt(fromGlobal)
        reordered.add(toGlobal, item)

        _editorElements.value = reordered
        _editorUndoStack.value = _editorUndoStack.value + EditorCommand.ReorderElements(current, reordered)
        _editorRedoStack.value = emptyList()
    }

    fun insertImageEditorElement(
        uri: Uri,
        targetNormCenterX: Float? = null,
        targetNormCenterY: Float? = null
    ) {
        val activePage = currentActiveEditorPage() ?: return
        val activeIdx = _editorCurrentPageIndex.value

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val mime = context.contentResolver.getType(uri) ?: ""
                val ext = if (mime.contains("png", ignoreCase = true)) "png" else "jpg"
                val cacheImg = File(context.cacheDir, "editor_elem_img_${UUID.randomUUID()}.$ext")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    cacheImg.outputStream().use { output ->
                        input.copyTo(output)
                    }
                } ?: throw IllegalStateException("Cannot read selected image")

                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(cacheImg.absolutePath, opts)
                var imgW = opts.outWidth.coerceAtLeast(1)
                var imgH = opts.outHeight.coerceAtLeast(1)
                try {
                    val exif = androidx.exifinterface.media.ExifInterface(cacheImg.absolutePath)
                    val orientation = exif.getAttributeInt(
                        androidx.exifinterface.media.ExifInterface.TAG_ORIENTATION,
                        androidx.exifinterface.media.ExifInterface.ORIENTATION_NORMAL
                    )
                    if (orientation == androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_90 ||
                        orientation == androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_270
                    ) {
                        val tmp = imgW
                        imgW = imgH
                        imgH = tmp
                    }
                } catch (_: Exception) {}

                val (visPageW, visPageH) = com.example.util.PdfEditorGeometry.visualPageSizePt(activePage)
                val pageAspect = (visPageW / visPageH).coerceAtLeast(0.1f)
                val imgAspect = imgW.toFloat() / imgH.toFloat()

                // Size image naturally at ~42% of page width (or height-constrained if tall) preserving true aspect ratio
                var normW = 0.42f
                var normH = normW * (pageAspect / imgAspect)
                if (normH > 0.52f) {
                    normH = 0.52f
                    normW = (normH * (imgAspect / pageAspect)).coerceIn(0.08f, 0.85f)
                }
                normW = normW.coerceIn(0.08f, 0.85f)
                normH = normH.coerceIn(0.06f, 0.85f)

                val cx = (targetNormCenterX ?: 0.5f).coerceIn(normW / 2f, 1f - normW / 2f)
                val cy = (targetNormCenterY ?: 0.5f).coerceIn(normH / 2f, 1f - normH / 2f)

                val element = EditorElement(
                    pageIndex = activeIdx,
                    pageId = activePage.pageId,
                    type = EditorElementType.IMAGE,
                    normX = (cx - normW / 2f).coerceIn(0f, 1f - normW),
                    normY = (cy - normH / 2f).coerceIn(0f, 1f - normH),
                    normWidth = normW,
                    normHeight = normH,
                    imageUri = uri,
                    imageFile = cacheImg
                )

                withContext(Dispatchers.Main) {
                    addEditorElement(element, selectAfterAdd = true)
                    _editorActiveTool.value = EditorTool.SELECT
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    _errorMessage.value = "Failed to insert image: ${e.message}"
                }
            }
        }
    }

    fun rotateCurrentEditorPage(degrees: Int = 90) {
        rotateEditorPageAt(_editorCurrentPageIndex.value, degrees)
    }

    fun rotateEditorPageAt(activeIndex: Int, degrees: Int = 90) {
        val activePages = _editorPages.value.filter { !it.isDeleted }
        val item = activePages.getOrNull(activeIndex) ?: return

        val oldRot = item.rotation
        val newRot = (((oldRot + degrees) % 360) + 360) % 360

        _editorPages.value = _editorPages.value.map {
            if (it.pageId == item.pageId) it.copy(rotation = newRot) else it
        }
        _editorUndoStack.value = _editorUndoStack.value + EditorCommand.RotatePage(item.pageIndex, oldRot, newRot, item.pageId)
        _editorRedoStack.value = emptyList()
        if (activeIndex == _editorCurrentPageIndex.value) {
            renderEditorPage(activeIndex)
        }
    }

    fun deleteCurrentEditorPage() {
        deleteEditorPageAt(_editorCurrentPageIndex.value)
    }

    fun deleteEditorPageAt(activeIndex: Int) {
        val activePages = _editorPages.value.filter { !it.isDeleted }
        if (activePages.size <= 1) {
            _errorMessage.value = "Cannot delete page: PDF must retain at least 1 page."
            return
        }

        val item = activePages.getOrNull(activeIndex) ?: return
        val beforePages = _editorPages.value
        val afterPages = beforePages.map {
            if (it.pageId == item.pageId) it.copy(isDeleted = true) else it
        }
        val newActiveCount = afterPages.count { !it.isDeleted }
        val beforeIndex = _editorCurrentPageIndex.value
        val afterIndex = beforeIndex.coerceAtMost((newActiveCount - 1).coerceAtLeast(0))

        _editorPages.value = afterPages
        _editorSelectedElement.value = null
        _editorCurrentPageIndex.value = afterIndex
        _editorUndoStack.value = _editorUndoStack.value + EditorCommand.PageSnapshot(
            beforePages = beforePages,
            afterPages = afterPages,
            beforeElements = _editorElements.value,
            afterElements = _editorElements.value,
            beforePageIndex = beforeIndex,
            afterPageIndex = afterIndex
        )
        _editorRedoStack.value = emptyList()
        renderEditorPage(afterIndex)
    }

    fun duplicateCurrentEditorPage() {
        duplicateEditorPageAt(_editorCurrentPageIndex.value)
    }

    fun duplicateEditorPageAt(activeIndex: Int) {
        val activePages = _editorPages.value.filter { !it.isDeleted }
        val item = activePages.getOrNull(activeIndex) ?: return

        val beforePages = _editorPages.value
        val beforeElements = _editorElements.value
        val newPageId = UUID.randomUUID().toString()
        val duplicate = item.copy(pageId = newPageId)

        val currentList = beforePages.toMutableList()
        val insertPos = currentList.indexOfFirst { it.pageId == item.pageId } + 1
        currentList.add(insertPos, duplicate)

        // Clone page elements onto the duplicated page's unique pageId
        val clonedElements = beforeElements.filter {
            (it.pageId.isNotBlank() && it.pageId == item.pageId) ||
                (it.pageId.isBlank() && !item.isNewlyInserted && it.pageIndex == item.pageIndex)
        }.map { elem ->
            elem.copy(
                id = UUID.randomUUID().toString(),
                pageId = newPageId
            )
        }
        val afterElements = beforeElements + clonedElements
        val beforeIndex = _editorCurrentPageIndex.value
        val afterIndex = activeIndex + 1

        _editorPages.value = currentList
        _editorElements.value = afterElements
        _editorSelectedElement.value = null
        _editorCurrentPageIndex.value = afterIndex
        _editorUndoStack.value = _editorUndoStack.value + EditorCommand.PageSnapshot(
            beforePages = beforePages,
            afterPages = currentList,
            beforeElements = beforeElements,
            afterElements = afterElements,
            beforePageIndex = beforeIndex,
            afterPageIndex = afterIndex
        )
        _editorRedoStack.value = emptyList()
        renderEditorPage(afterIndex)
    }

    fun moveEditorPage(fromActiveIndex: Int, toActiveIndex: Int) {
        val beforePages = _editorPages.value
        val activePages = beforePages.filter { !it.isDeleted }.toMutableList()
        if (fromActiveIndex !in activePages.indices || toActiveIndex !in activePages.indices || fromActiveIndex == toActiveIndex) {
            return
        }
        val moved = activePages.removeAt(fromActiveIndex)
        activePages.add(toActiveIndex, moved)
        val deletedPages = beforePages.filter { it.isDeleted }
        val afterPages = activePages + deletedPages

        val beforeIndex = _editorCurrentPageIndex.value
        val afterIndex = when (beforeIndex) {
            fromActiveIndex -> toActiveIndex
            in (minOf(fromActiveIndex, toActiveIndex)..maxOf(fromActiveIndex, toActiveIndex)) -> {
                if (fromActiveIndex < toActiveIndex) beforeIndex - 1 else beforeIndex + 1
            }
            else -> beforeIndex
        }

        _editorPages.value = afterPages
        _editorCurrentPageIndex.value = afterIndex
        _editorUndoStack.value = _editorUndoStack.value + EditorCommand.PageSnapshot(
            beforePages = beforePages,
            afterPages = afterPages,
            beforeElements = _editorElements.value,
            afterElements = _editorElements.value,
            beforePageIndex = beforeIndex,
            afterPageIndex = afterIndex
        )
        _editorRedoStack.value = emptyList()
        renderEditorPage(afterIndex)
    }

    fun insertBlankEditorPage(atIndex: Int) {
        val beforePages = _editorPages.value
        val beforeIndex = _editorCurrentPageIndex.value
        val activePages = beforePages.filter { !it.isDeleted }
        val insertAfterTarget = activePages.getOrNull(atIndex - 1)
        val rawInsertPos = if (insertAfterTarget != null) {
            beforePages.indexOfFirst { it.pageId == insertAfterTarget.pageId } + 1
        } else {
            0
        }

        val newPage = EditorPageItem(
            pageIndex = -1,
            rotation = 0,
            widthPt = 595.275f,
            heightPt = 841.889f,
            isNewlyInserted = true,
            pageId = UUID.randomUUID().toString(),
            baseRotation = 0
        )
        val afterPages = beforePages.toMutableList().apply {
            add(rawInsertPos.coerceIn(0, size), newPage)
        }
        val afterIndex = atIndex.coerceIn(0, afterPages.count { !it.isDeleted } - 1)

        _editorPages.value = afterPages
        _editorSelectedElement.value = null
        _editorCurrentPageIndex.value = afterIndex
        _editorUndoStack.value = _editorUndoStack.value + EditorCommand.PageSnapshot(
            beforePages = beforePages,
            afterPages = afterPages,
            beforeElements = _editorElements.value,
            afterElements = _editorElements.value,
            beforePageIndex = beforeIndex,
            afterPageIndex = afterIndex
        )
        _editorRedoStack.value = emptyList()
        renderEditorPage(afterIndex)
    }

    fun insertImageEditorPage(uri: Uri, atIndex: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val mime = context.contentResolver.getType(uri) ?: ""
                val ext = if (mime.contains("png", ignoreCase = true)) "png" else "jpg"
                val tempImg = File(context.cacheDir, "editor_page_img_${UUID.randomUUID()}.$ext")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    tempImg.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(tempImg.absolutePath, opts)
                val w = opts.outWidth.coerceAtLeast(1).toFloat()
                val h = opts.outHeight.coerceAtLeast(1).toFloat()
                // Scale into sensible PDF points (preserve aspect ratio anchored around 595pt width)
                val targetW = 595.275f
                val targetH = targetW * (h / w)

                val newPage = EditorPageItem(
                    pageIndex = -1,
                    rotation = 0,
                    widthPt = targetW,
                    heightPt = targetH,
                    isNewlyInserted = true,
                    insertedImageFile = tempImg,
                    pageId = UUID.randomUUID().toString(),
                    baseRotation = 0
                )

                withContext(Dispatchers.Main) {
                    val beforePages = _editorPages.value
                    val beforeIndex = _editorCurrentPageIndex.value
                    val activePages = beforePages.filter { !it.isDeleted }
                    val insertAfterTarget = activePages.getOrNull(atIndex - 1)
                    val rawInsertPos = if (insertAfterTarget != null) {
                        beforePages.indexOfFirst { it.pageId == insertAfterTarget.pageId } + 1
                    } else {
                        0
                    }

                    val afterPages = beforePages.toMutableList().apply {
                        add(rawInsertPos.coerceIn(0, size), newPage)
                    }
                    val afterIndex = atIndex.coerceIn(0, afterPages.count { !it.isDeleted } - 1)

                    _editorPages.value = afterPages
                    _editorSelectedElement.value = null
                    _editorCurrentPageIndex.value = afterIndex
                    _editorUndoStack.value = _editorUndoStack.value + EditorCommand.PageSnapshot(
                        beforePages = beforePages,
                        afterPages = afterPages,
                        beforeElements = _editorElements.value,
                        afterElements = _editorElements.value,
                        beforePageIndex = beforeIndex,
                        afterPageIndex = afterIndex
                    )
                    _editorRedoStack.value = emptyList()
                    renderEditorPage(afterIndex)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    _errorMessage.value = "Failed to insert image page: ${e.message}"
                }
            }
        }
    }

    fun undoEditorAction() {
        val undoList = _editorUndoStack.value
        if (undoList.isEmpty()) return

        val lastCmd = undoList.last()
        _editorUndoStack.value = undoList.dropLast(1)
        _editorRedoStack.value = _editorRedoStack.value + lastCmd

        when (lastCmd) {
            is EditorCommand.AddElement -> {
                _editorElements.value = _editorElements.value.filter { it.id != lastCmd.element.id }
                if (_editorSelectedElement.value?.id == lastCmd.element.id) {
                    _editorSelectedElement.value = null
                }
            }
            is EditorCommand.RemoveElement -> {
                _editorElements.value = _editorElements.value + lastCmd.element
            }
            is EditorCommand.ModifyElement -> {
                _editorElements.value = _editorElements.value.map { if (it.id == lastCmd.after.id) lastCmd.before else it }
                if (_editorSelectedElement.value?.id == lastCmd.after.id) {
                    _editorSelectedElement.value = lastCmd.before
                }
            }
            is EditorCommand.ReorderElements -> {
                _editorElements.value = lastCmd.before
            }
            is EditorCommand.PageSnapshot -> {
                _editorPages.value = lastCmd.beforePages
                _editorElements.value = lastCmd.beforeElements
                _editorCurrentPageIndex.value = lastCmd.beforePageIndex
                _editorSelectedElement.value = null
                renderEditorPage(lastCmd.beforePageIndex)
            }
            is EditorCommand.RotatePage -> {
                _editorPages.value = _editorPages.value.map {
                    val match = if (lastCmd.pageId.isNotBlank()) it.pageId == lastCmd.pageId else it.pageIndex == lastCmd.pageIndex
                    if (match) it.copy(rotation = lastCmd.oldRot) else it
                }
                renderEditorPage(_editorCurrentPageIndex.value)
            }
            is EditorCommand.DeletePage -> {
                _editorPages.value = _editorPages.value.map {
                    val match = if (lastCmd.pageId.isNotBlank()) it.pageId == lastCmd.pageId else it.pageIndex == lastCmd.pageIndex
                    if (match) it.copy(isDeleted = false) else it
                }
                renderEditorPage(_editorCurrentPageIndex.value)
            }
            is EditorCommand.RestorePage -> {
                _editorPages.value = _editorPages.value.map {
                    val match = if (lastCmd.pageId.isNotBlank()) it.pageId == lastCmd.pageId else it.pageIndex == lastCmd.pageIndex
                    if (match) it.copy(isDeleted = true) else it
                }
                renderEditorPage(_editorCurrentPageIndex.value)
            }
            is EditorCommand.DuplicatePage -> {
                val current = _editorPages.value.toMutableList()
                if (lastCmd.newPageIndex in current.indices) {
                    current.removeAt(lastCmd.newPageIndex)
                    _editorPages.value = current
                }
            }
            is EditorCommand.InsertPage -> {
                val current = _editorPages.value.toMutableList()
                if (lastCmd.atIndex in current.indices) {
                    current.removeAt(lastCmd.atIndex)
                    _editorPages.value = current
                }
            }
        }
    }

    fun redoEditorAction() {
        val redoList = _editorRedoStack.value
        if (redoList.isEmpty()) return

        val cmd = redoList.last()
        _editorRedoStack.value = redoList.dropLast(1)
        _editorUndoStack.value = _editorUndoStack.value + cmd

        when (cmd) {
            is EditorCommand.AddElement -> {
                _editorElements.value = _editorElements.value + cmd.element
            }
            is EditorCommand.RemoveElement -> {
                _editorElements.value = _editorElements.value.filter { it.id != cmd.element.id }
                if (_editorSelectedElement.value?.id == cmd.element.id) {
                    _editorSelectedElement.value = null
                }
            }
            is EditorCommand.ModifyElement -> {
                _editorElements.value = _editorElements.value.map { if (it.id == cmd.before.id) cmd.after else it }
                if (_editorSelectedElement.value?.id == cmd.before.id) {
                    _editorSelectedElement.value = cmd.after
                }
            }
            is EditorCommand.ReorderElements -> {
                _editorElements.value = cmd.after
            }
            is EditorCommand.PageSnapshot -> {
                _editorPages.value = cmd.afterPages
                _editorElements.value = cmd.afterElements
                _editorCurrentPageIndex.value = cmd.afterPageIndex
                _editorSelectedElement.value = null
                renderEditorPage(cmd.afterPageIndex)
            }
            is EditorCommand.RotatePage -> {
                _editorPages.value = _editorPages.value.map {
                    val match = if (cmd.pageId.isNotBlank()) it.pageId == cmd.pageId else it.pageIndex == cmd.pageIndex
                    if (match) it.copy(rotation = cmd.newRot) else it
                }
                renderEditorPage(_editorCurrentPageIndex.value)
            }
            is EditorCommand.DeletePage -> {
                _editorPages.value = _editorPages.value.map {
                    val match = if (cmd.pageId.isNotBlank()) it.pageId == cmd.pageId else it.pageIndex == cmd.pageIndex
                    if (match) it.copy(isDeleted = true) else it
                }
                renderEditorPage(_editorCurrentPageIndex.value)
            }
            is EditorCommand.RestorePage -> {
                _editorPages.value = _editorPages.value.map {
                    val match = if (cmd.pageId.isNotBlank()) it.pageId == cmd.pageId else it.pageIndex == cmd.pageIndex
                    if (match) it.copy(isDeleted = false) else it
                }
                renderEditorPage(_editorCurrentPageIndex.value)
            }
            is EditorCommand.DuplicatePage -> {
                val current = _editorPages.value.toMutableList()
                val orig = current.find { it.pageIndex == cmd.sourcePageIndex }
                if (orig != null && cmd.newPageIndex in 0..current.size) {
                    current.add(cmd.newPageIndex, orig.copy(pageId = UUID.randomUUID().toString()))
                    _editorPages.value = current
                }
            }
            is EditorCommand.InsertPage -> {
                val current = _editorPages.value.toMutableList()
                val newPage = EditorPageItem(
                    pageIndex = -1,
                    rotation = 0,
                    isNewlyInserted = true,
                    insertedImageFile = cmd.imageFile,
                    pageId = cmd.pageId.ifBlank { UUID.randomUUID().toString() }
                )
                if (cmd.atIndex in 0..current.size) {
                    current.add(cmd.atIndex, newPage)
                    _editorPages.value = current
                }
            }
        }
    }

    fun clearEditorSession() {
        _editorWorkingFile.value?.delete()
        _editorWorkingFile.value = null
        _editorSourceUri.value = null
        _editorPdfName.value = ""
        _editorPages.value = emptyList()
        _editorElements.value = emptyList()
        _editorSelectedElement.value = null
        _editorUndoStack.value = emptyList()
        _editorRedoStack.value = emptyList()
        _editorCurrentPageBitmap.value?.recycle()
        _editorCurrentPageBitmap.value = null
        _editorPassword.value = ""
        _editorZoomScale.value = 1f
    }

    fun saveEditedPdf() {
        val workingFile = _editorWorkingFile.value
        val sourceUri = _editorSourceUri.value
        if (workingFile == null || sourceUri == null) {
            _errorMessage.value = "No active PDF document in Editor."
            return
        }

        val activePages = _editorPages.value.filter { !it.isDeleted }
        if (activePages.isEmpty()) {
            _errorMessage.value = "Cannot save: at least one page is required."
            return
        }

        val outName = if (_editorCustomFilename.value.isNotBlank()) {
            val n = _editorCustomFilename.value.trim()
            if (n.endsWith(".pdf", ignoreCase = true)) n else "$n.pdf"
        } else {
            val clean = _editorPdfName.value.substringBeforeLast(".")
            "${clean}_edited.pdf"
        }

        isCancellationRequested = false
        _progress.value = OperationProgress(
            isRunning = true,
            title = "Saving Edited PDF",
            current = 0,
            total = 100,
            detail = "Baking text, images, shapes and annotations into document..."
        )

        activeJob = viewModelScope.launch(Dispatchers.IO) {
            val reservationId = RewardedAdManager.reserveCredit()
            if (reservationId == null) {
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _errorMessage.value = "Your rewarded uses have been exhausted. Watch an advertisement to unlock 5 more tool uses."
                }
                return@launch
            }

            val outDir = FileUtils.createOutputDir(context)
            val destFile = File(outDir, outName)

            try {
                PdfUtils.applyPdfEdits(
                    context = context,
                    sourceUri = Uri.fromFile(workingFile),
                    destFile = destFile,
                    pages = _editorPages.value,
                    elements = _editorElements.value,
                    password = if (_editorIsEncrypted.value) _editorPassword.value else null,
                    onProgress = { msg ->
                        _progress.value = OperationProgress(
                            isRunning = true,
                            title = "Saving Edited PDF",
                            current = 50,
                            total = 100,
                            detail = msg
                        )
                    }
                )

                val originalSize = _editorPdfSizeBytes.value
                val editedSize = destFile.length()
                val pageCount = activePages.size

                refreshRecentFiles()

                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _operationResult.value = OperationResult(
                        title = "PDF Edited Successfully",
                        message = "All text, images, shapes, annotations, and page modifications saved to ${destFile.name}.\nSize: ${FileUtils.formatFileSize(editedSize)}\n\nYour original PDF remains completely untouched.",
                        isSuccess = true,
                        file = destFile,
                        fileSizeBytes = editedSize,
                        originalSizeBytes = originalSize,
                        pageCount = pageCount,
                        itemsProcessed = 1
                    )
                }
            } catch (e: CancellationException) {
                destFile.delete()
                RewardedAdManager.releaseReservation(reservationId)
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                }
            } catch (e: Exception) {
                destFile.delete()
                RewardedAdManager.releaseReservation(reservationId)
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _errorMessage.value = e.message ?: "Failed to save edited PDF."
                }
            }
        }
    }

    // ==========================================
    // 11. WORD CONVERTER (PDF <-> WORD)
    // ==========================================
    fun setWordConversionMode(mode: WordConversionMode) {
        _wordConversionMode.value = mode
        clearWordConverterSelection()
    }

    fun selectDocumentForWordConverter(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val meta = FileUtils.getFileMeta(context, uri)
                val isDocx = meta.name.endsWith(".docx", ignoreCase = true)
                val isPdf = meta.name.endsWith(".pdf", ignoreCase = true)

                val currentMode = _wordConversionMode.value
                if (currentMode == WordConversionMode.PDF_TO_WORD && !isPdf) {
                    withContext(Dispatchers.Main) {
                        _errorMessage.value = "Please select a valid PDF file for PDF to Word conversion."
                    }
                    return@launch
                }

                if (currentMode == WordConversionMode.WORD_TO_PDF) {
                    if (meta.name.endsWith(".doc", ignoreCase = true) && !isDocx) {
                        withContext(Dispatchers.Main) {
                            _errorMessage.value = "Please select a modern DOCX Word document (.docx). Legacy .doc is not supported."
                        }
                        return@launch
                    }
                    if (!isDocx) {
                        withContext(Dispatchers.Main) {
                            _errorMessage.value = "Please select a valid Microsoft Word document (.docx)."
                        }
                        return@launch
                    }
                }

                if (isPdf) {
                    val (isEncrypted, pages) = PdfUtils.checkPdfEncryptionStatus(context, uri)
                    val defaultName = meta.name.substringBeforeLast(".") + "_converted.docx"
                    withContext(Dispatchers.Main) {
                        _wordConverterItem.value = WordConverterItem(
                            uri = uri,
                            name = meta.name,
                            sizeBytes = meta.sizeBytes,
                            pageCount = pages,
                            isDocx = false,
                            isEncrypted = isEncrypted
                        )
                        _wordConverterCustomFilename.value = defaultName
                        _wordConverterPassword.value = ""
                    }
                } else {
                    val (isValidDocx, isEncrypted, _) = WordConverterUtils.inspectDocx(context, uri)
                    if (!isValidDocx) {
                        withContext(Dispatchers.Main) {
                            _errorMessage.value = "Invalid or corrupted Word (.docx) document."
                        }
                        return@launch
                    }
                    val defaultName = meta.name.substringBeforeLast(".") + "_converted.pdf"
                    withContext(Dispatchers.Main) {
                        _wordConverterItem.value = WordConverterItem(
                            uri = uri,
                            name = meta.name,
                            sizeBytes = meta.sizeBytes,
                            isDocx = true,
                            isEncrypted = isEncrypted
                        )
                        _wordConverterCustomFilename.value = defaultName
                        _wordConverterPassword.value = ""
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    _errorMessage.value = "Failed to inspect selected document: ${e.message}"
                }
            }
        }
    }

    fun setWordConverterPassword(pw: String) {
        _wordConverterPassword.value = pw
    }

    fun setWordConverterCustomFilename(name: String) {
        _wordConverterCustomFilename.value = name
    }

    fun clearWordConverterSelection() {
        _wordConverterItem.value = null
        _wordConverterPassword.value = ""
        _wordConverterCustomFilename.value = ""
    }

    fun convertWordOrPdf() {
        val item = _wordConverterItem.value
        if (item == null) {
            _errorMessage.value = "Please select a document first."
            return
        }

        val mode = _wordConversionMode.value
        val outName = if (_wordConverterCustomFilename.value.isNotBlank()) {
            val n = _wordConverterCustomFilename.value.trim()
            val expectedExt = if (mode == WordConversionMode.PDF_TO_WORD) ".docx" else ".pdf"
            if (n.endsWith(expectedExt, ignoreCase = true)) n else "$n$expectedExt"
        } else {
            val clean = item.name.substringBeforeLast(".")
            if (mode == WordConversionMode.PDF_TO_WORD) "${clean}_converted.docx" else "${clean}_converted.pdf"
        }

        isCancellationRequested = false
        val opTitle = if (mode == WordConversionMode.PDF_TO_WORD) "Converting PDF to Word" else "Converting Word to PDF"
        _progress.value = OperationProgress(
            isRunning = true,
            title = opTitle,
            current = 0,
            total = 100,
            detail = "Starting conversion..."
        )

        activeJob = viewModelScope.launch(Dispatchers.IO) {
            val reservationId = RewardedAdManager.reserveCredit()
            if (reservationId == null) {
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _errorMessage.value = "Your rewarded uses have been exhausted. Watch an advertisement to unlock 5 more tool uses."
                }
                return@launch
            }

            val outDir = FileUtils.createOutputDir(context)
            val destFile = File(outDir, outName)

            try {
                if (mode == WordConversionMode.PDF_TO_WORD) {
                    WordConverterUtils.convertPdfToDocx(
                        context = context,
                        pdfUri = item.uri,
                        destDocxFile = destFile,
                        password = if (item.isEncrypted) _wordConverterPassword.value else null,
                        onProgress = { msg ->
                            _progress.value = OperationProgress(
                                isRunning = true,
                                title = opTitle,
                                current = 50,
                                total = 100,
                                detail = msg
                            )
                        }
                    )
                } else {
                    WordConverterUtils.convertDocxToPdf(
                        context = context,
                        docxUri = item.uri,
                        destPdfFile = destFile,
                        onProgress = { msg ->
                            _progress.value = OperationProgress(
                                isRunning = true,
                                title = opTitle,
                                current = 50,
                                total = 100,
                                detail = msg
                            )
                        }
                    )
                }

                val convertedSize = destFile.length()
                val pageCount = if (mode == WordConversionMode.WORD_TO_PDF) {
                    try {
                        PDDocument.load(destFile, MemoryUsageSetting.setupTempFileOnly()).use { it.numberOfPages }
                    } catch (ignored: Exception) { 1 }
                } else {
                    item.pageCount
                }

                refreshRecentFiles()

                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _wordConverterPassword.value = ""

                    val successMsg = if (mode == WordConversionMode.PDF_TO_WORD) {
                        "Successfully converted PDF to Microsoft Word (.docx).\nFile: ${destFile.name}\nSize: ${FileUtils.formatFileSize(convertedSize)}\n\nThe Word document contains editable text paragraphs, formatting, images, and tables."
                    } else {
                        "Successfully converted Word document to PDF.\nFile: ${destFile.name}\nSize: ${FileUtils.formatFileSize(convertedSize)}\nPages: $pageCount\n\nThe resulting PDF can be opened in any standard viewer."
                    }

                    _operationResult.value = OperationResult(
                        title = "Conversion Successful",
                        message = successMsg,
                        isSuccess = true,
                        file = destFile,
                        fileSizeBytes = convertedSize,
                        originalSizeBytes = item.sizeBytes,
                        pageCount = pageCount,
                        itemsProcessed = 1
                    )
                }
            } catch (e: CancellationException) {
                destFile.delete()
                RewardedAdManager.releaseReservation(reservationId)
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                }
            } catch (e: Exception) {
                destFile.delete()
                RewardedAdManager.releaseReservation(reservationId)
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _errorMessage.value = e.message ?: "Conversion failed."
                }
            }
        }
    }

    // ==========================================
    // PDF Sign Feature Methods
    // ==========================================

    fun loadPdfForSigning(uri: Uri, password: String? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val meta = FileUtils.getFileMeta(context, uri)
                val (encrypted, _) = PdfUtils.checkPdfEncryptionStatus(context, uri)

                if (encrypted && password.isNullOrBlank()) {
                    withContext(Dispatchers.Main) {
                        _signSourceUri.value = uri
                        _signPdfName.value = meta.name
                        _signPdfSizeBytes.value = meta.sizeBytes
                        _signIsEncrypted.value = true
                        _signPassword.value = ""
                    }
                    return@launch
                }

                val cacheFile = FileUtils.createTempFile(context, "sign_src_", ".pdf")
                FileUtils.copyToTempFile(context, uri, cacheFile)

                // Verify decryption and get page count
                val pageCount: Int
                var doc: PDDocument? = null
                try {
                    doc = LargeFileMemoryManager.loadDocumentSafely(context, cacheFile, password)
                    pageCount = doc.numberOfPages
                } catch (e: Exception) {
                    if (encrypted) {
                        withContext(Dispatchers.Main) {
                            _signSourceUri.value = uri
                            _signPdfName.value = meta.name
                            _signPdfSizeBytes.value = meta.sizeBytes
                            _signIsEncrypted.value = true
                            _signPassword.value = ""
                            _errorMessage.value = "Incorrect document password."
                        }
                        return@launch
                    } else {
                        throw e
                    }
                } finally {
                    try { doc?.close() } catch (ignored: Exception) {}
                }

                val baseName = meta.name.substringBeforeLast(".")
                val defaultSaveName = "Signed_${baseName}_${System.currentTimeMillis() % 10000}.pdf"

                withContext(Dispatchers.Main) {
                    _signSourceUri.value = uri
                    _signWorkingFile.value = cacheFile
                    _signPdfName.value = meta.name
                    _signPdfSizeBytes.value = meta.sizeBytes
                    _signPageCount.value = pageCount
                    _signCurrentPageIndex.value = 0
                    _signSignatures.value = emptyList()
                    _signSelectedSignatureId.value = null
                    _signIsEncrypted.value = false
                    _signPassword.value = password ?: ""
                    _signCustomFilename.value = defaultSaveName

                    renderSignCurrentPage(0)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    _errorMessage.value = "Failed to load PDF for signing: ${e.message}"
                }
            }
        }
    }

    fun renderSignCurrentPage(index: Int) {
        val file = _signWorkingFile.value ?: return
        val total = _signPageCount.value
        if (index !in 0 until total) return

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                val renderer = PdfRenderer(pfd)
                if (index < renderer.pageCount) {
                    val page = renderer.openPage(index)
                    val scale = (1400f / maxOf(page.width, page.height)).coerceIn(1.0f, 3.0f)
                    val bw = (page.width * scale).toInt()
                    val bh = (page.height * scale).toInt()
                    val bitmap = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
                    val canvas = android.graphics.Canvas(bitmap)
                    canvas.drawColor(android.graphics.Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    page.close()
                    renderer.close()
                    pfd.close()

                    withContext(Dispatchers.Main) {
                        _signCurrentPageBitmap.value = bitmap
                    }
                } else {
                    renderer.close()
                    pfd.close()
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
            }
        }
    }

    fun setSignCurrentPage(index: Int) {
        val total = _signPageCount.value
        if (index in 0 until total) {
            _signCurrentPageIndex.value = index
            _signSelectedSignatureId.value = null
            renderSignCurrentPage(index)
        }
    }

    fun addSignatureToDocument(file: File, mode: SignatureCreationMode, label: String) {
        val currentIdx = _signCurrentPageIndex.value
        val newSig = SignatureItem(
            pageIndex = currentIdx,
            normX = 0.325f,
            normY = 0.44f,
            normWidth = 0.35f,
            normHeight = 0.12f,
            rotationDeg = 0f,
            bitmapFile = file,
            mode = mode,
            label = label
        )
        _signSignatures.update { it + newSig }
        _signSelectedSignatureId.value = newSig.id

        // Also add to saved signatures for reusable re-stamping
        val saved = SavedSignature(file = file, mode = mode, label = label)
        _signSavedSignatures.update { current ->
            if (current.none { it.file.absolutePath == file.absolutePath }) {
                current + saved
            } else current
        }
    }

    fun addSavedSignatureToDocument(saved: SavedSignature) {
        addSignatureToDocument(saved.file, saved.mode, saved.label)
    }

    fun updateSignature(updated: SignatureItem) {
        _signSignatures.update { list ->
            list.map { if (it.id == updated.id) updated else it }
        }
    }

    fun removeSignature(signatureId: String) {
        _signSignatures.update { list -> list.filterNot { it.id == signatureId } }
        if (_signSelectedSignatureId.value == signatureId) {
            _signSelectedSignatureId.value = null
        }
    }

    fun duplicateSignature(signatureId: String) {
        val item = _signSignatures.value.find { it.id == signatureId } ?: return
        val duplicate = item.copy(
            id = java.util.UUID.randomUUID().toString(),
            normX = (item.normX + 0.04f).coerceAtMost(0.65f),
            normY = (item.normY + 0.04f).coerceAtMost(0.85f)
        )
        _signSignatures.update { it + duplicate }
        _signSelectedSignatureId.value = duplicate.id
    }

    fun rotateSignature(signatureId: String, deltaDeg: Float) {
        val item = _signSignatures.value.find { it.id == signatureId } ?: return
        val newRot = (item.rotationDeg + deltaDeg) % 360f
        updateSignature(item.copy(rotationDeg = newRot))
    }

    fun selectSignature(id: String?) {
        _signSelectedSignatureId.value = id
    }

    fun setSignCustomFilename(name: String) {
        _signCustomFilename.value = name
    }

    fun setSignPassword(pw: String) {
        _signPassword.value = pw
    }

    fun clearSignDocument() {
        _signSourceUri.value = null
        _signWorkingFile.value = null
        _signPdfName.value = ""
        _signPdfSizeBytes.value = 0L
        _signPageCount.value = 0
        _signCurrentPageIndex.value = 0
        _signCurrentPageBitmap.value = null
        _signSignatures.value = emptyList()
        _signSelectedSignatureId.value = null
        _signIsEncrypted.value = false
        _signPassword.value = ""
        _signCustomFilename.value = ""
    }

    fun saveSignedPdf(customName: String? = null) {
        val uri = _signSourceUri.value ?: return
        val signatures = _signSignatures.value
        if (signatures.isEmpty()) {
            _errorMessage.value = "Please place at least one signature before saving."
            return
        }

        val rawName = customName?.trim()?.ifEmpty { null }
            ?: _signCustomFilename.value.trim().ifEmpty { null }
            ?: "Signed_${_signPdfName.value.substringBeforeLast(".")}_${System.currentTimeMillis() % 10000}.pdf"

        val finalName = if (rawName.endsWith(".pdf", ignoreCase = true)) rawName else "$rawName.pdf"
        val destFile = File(FileUtils.createOutputDir(context), finalName)

        val pw = _signPassword.value.ifEmpty { null }

        isCancellationRequested = false
        activeJob = viewModelScope.launch(Dispatchers.IO) {
            val reservationId = RewardedAdManager.reserveCredit()
            if (reservationId == null) {
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _errorMessage.value = "Your rewarded uses have been exhausted. Watch an advertisement to unlock 5 more tool uses."
                }
                return@launch
            }

            withContext(Dispatchers.Main) {
                _progress.value = OperationProgress(
                    isRunning = true,
                    title = "Signing PDF Document",
                    detail = "Embedding signatures...",
                    current = 1,
                    total = 3
                )
            }

            try {
                PdfSignUtils.signPdfDocument(
                    context = context,
                    sourceUri = uri,
                    destFile = destFile,
                    signatures = signatures,
                    password = pw,
                    onProgress = { msg ->
                        _progress.update { it.copy(detail = msg) }
                    }
                )

                refreshRecentFiles()

                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _operationResult.value = OperationResult(
                        title = "PDF Signed Successfully",
                        message = "Your signed PDF has been generated and saved.\n\nFile: ${destFile.name}\nSize: ${FileUtils.formatFileSize(destFile.length())}\nSignatures Applied: ${signatures.size} across ${_signPageCount.value} pages.\n\nOriginal document was preserved without rasterization.",
                        isSuccess = true,
                        file = destFile,
                        fileSizeBytes = destFile.length(),
                        originalSizeBytes = _signPdfSizeBytes.value,
                        pageCount = _signPageCount.value,
                        itemsProcessed = signatures.size
                    )
                }
            } catch (e: CancellationException) {
                destFile.delete()
                RewardedAdManager.releaseReservation(reservationId)
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                }
            } catch (e: Exception) {
                destFile.delete()
                RewardedAdManager.releaseReservation(reservationId)
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _errorMessage.value = "Failed to sign PDF: ${e.message}"
                }
            }
        }
    }

    // ==========================================
    // Watermark PDF Feature Methods
    // ==========================================

    fun loadPdfForWatermark(uri: Uri, password: String? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val meta = FileUtils.getFileMeta(context, uri)
                val (encrypted, _) = PdfUtils.checkPdfEncryptionStatus(context, uri)

                if (encrypted && password.isNullOrBlank()) {
                    withContext(Dispatchers.Main) {
                        _watermarkSourceUri.value = uri
                        _watermarkPdfName.value = meta.name
                        _watermarkPdfSizeBytes.value = meta.sizeBytes
                        _watermarkIsEncrypted.value = true
                        _watermarkPassword.value = ""
                    }
                    return@launch
                }

                val cacheFile = FileUtils.createTempFile(context, "watermark_src_", ".pdf")
                FileUtils.copyToTempFile(context, uri, cacheFile)

                val pageCount: Int
                var doc: PDDocument? = null
                try {
                    doc = LargeFileMemoryManager.loadDocumentSafely(context, cacheFile, password)
                    pageCount = doc.numberOfPages
                } catch (e: Exception) {
                    if (encrypted) {
                        withContext(Dispatchers.Main) {
                            _watermarkSourceUri.value = uri
                            _watermarkPdfName.value = meta.name
                            _watermarkPdfSizeBytes.value = meta.sizeBytes
                            _watermarkIsEncrypted.value = true
                            _watermarkPassword.value = ""
                            _errorMessage.value = "Incorrect document password."
                        }
                        return@launch
                    } else {
                        throw e
                    }
                } finally {
                    try { doc?.close() } catch (ignored: Exception) {}
                }

                val baseName = meta.name.substringBeforeLast(".")
                val defaultSaveName = "${baseName}_watermarked.pdf"

                withContext(Dispatchers.Main) {
                    _watermarkSourceUri.value = uri
                    _watermarkWorkingFile.value = cacheFile
                    _watermarkPdfName.value = meta.name
                    _watermarkPdfSizeBytes.value = meta.sizeBytes
                    _watermarkPageCount.value = pageCount
                    _watermarkCurrentPageIndex.value = 0
                    _watermarkIsEncrypted.value = false
                    _watermarkPassword.value = password ?: ""
                    _watermarkCustomFilename.value = defaultSaveName

                    renderWatermarkCurrentPage(0)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    _errorMessage.value = "Failed to load PDF for watermarking: ${e.message}"
                }
            }
        }
    }

    fun renderWatermarkCurrentPage(index: Int) {
        val file = _watermarkWorkingFile.value ?: return
        val total = _watermarkPageCount.value
        if (index !in 0 until total) return

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                val renderer = PdfRenderer(pfd)
                if (index < renderer.pageCount) {
                    val page = renderer.openPage(index)
                    val scale = (1400f / maxOf(page.width, page.height)).coerceIn(1.0f, 3.0f)
                    val bw = (page.width * scale).toInt()
                    val bh = (page.height * scale).toInt()
                    val bitmap = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
                    val canvas = android.graphics.Canvas(bitmap)
                    canvas.drawColor(android.graphics.Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    page.close()
                    renderer.close()
                    pfd.close()

                    withContext(Dispatchers.Main) {
                        _watermarkCurrentPageBitmap.value = bitmap
                    }
                } else {
                    renderer.close()
                    pfd.close()
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
            }
        }
    }

    fun setWatermarkCurrentPage(index: Int) {
        val total = _watermarkPageCount.value
        if (index in 0 until total) {
            _watermarkCurrentPageIndex.value = index
            renderWatermarkCurrentPage(index)
        }
    }

    fun updateWatermarkConfig(config: WatermarkConfig) {
        _watermarkConfig.value = config
    }

    fun setWatermarkImageUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val cacheImg = FileUtils.createTempFile(context, "watermark_img_", ".png")
                FileUtils.copyToTempFile(context, uri, cacheImg)
                withContext(Dispatchers.Main) {
                    _watermarkConfig.update {
                        it.copy(
                            type = WatermarkType.IMAGE,
                            imageUri = uri,
                            imageFile = cacheImg
                        )
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    _errorMessage.value = "Failed to load watermark image: ${e.message}"
                }
            }
        }
    }

    fun setWatermarkCustomFilename(name: String) {
        _watermarkCustomFilename.value = name
    }

    fun setWatermarkPassword(pw: String) {
        _watermarkPassword.value = pw
    }

    fun clearWatermarkDocument() {
        _watermarkSourceUri.value = null
        _watermarkWorkingFile.value = null
        _watermarkPdfName.value = ""
        _watermarkPdfSizeBytes.value = 0L
        _watermarkPageCount.value = 0
        _watermarkCurrentPageIndex.value = 0
        _watermarkCurrentPageBitmap.value = null
        _watermarkConfig.value = WatermarkConfig()
        _watermarkIsEncrypted.value = false
        _watermarkPassword.value = ""
        _watermarkCustomFilename.value = ""
    }

    fun applyWatermark(customName: String? = null) {
        val uri = _watermarkSourceUri.value ?: return
        val config = _watermarkConfig.value

        if (config.type == WatermarkType.TEXT && config.text.isBlank()) {
            _errorMessage.value = "Please enter watermark text."
            return
        }

        if (config.type == WatermarkType.IMAGE && config.imageFile == null && config.imageUri == null) {
            _errorMessage.value = "Please select a watermark image."
            return
        }

        val baseName = _watermarkPdfName.value.substringBeforeLast(".")
        val rawName = customName?.trim()?.ifEmpty { null }
            ?: _watermarkCustomFilename.value.trim().ifEmpty { null }
            ?: "${baseName}_watermarked.pdf"

        val finalName = if (rawName.endsWith(".pdf", ignoreCase = true)) rawName else "$rawName.pdf"
        
        // Ensure unique filename if already exists
        var destFile = File(FileUtils.createOutputDir(context), finalName)
        var counter = 1
        while (destFile.exists()) {
            val nameWithoutExt = finalName.substringBeforeLast(".pdf")
            destFile = File(FileUtils.createOutputDir(context), "${nameWithoutExt}_$counter.pdf")
            counter++
        }

        val pw = _watermarkPassword.value.ifEmpty { null }

        isCancellationRequested = false
        activeJob = viewModelScope.launch(Dispatchers.IO) {
            val reservationId = RewardedAdManager.reserveCredit()
            if (reservationId == null) {
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _errorMessage.value = "Your rewarded uses have been exhausted. Watch an advertisement to unlock 5 more tool uses."
                }
                return@launch
            }

            withContext(Dispatchers.Main) {
                _progress.value = OperationProgress(
                    isRunning = true,
                    title = "Applying Watermark",
                    detail = "Processing pages...",
                    current = 1,
                    total = 3
                )
            }

            try {
                WatermarkPdfUtils.applyWatermark(
                    context = context,
                    sourceUri = uri,
                    destFile = destFile,
                    config = config,
                    password = pw,
                    onProgress = { msg ->
                        _progress.update { it.copy(detail = msg) }
                    }
                )

                refreshRecentFiles()

                val targetPagesCount = WatermarkPdfUtils.getTargetPages(
                    config.pageScope,
                    config.customPageRange,
                    _watermarkPageCount.value
                ).size

                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _operationResult.value = OperationResult(
                        title = "Watermark Applied Successfully",
                        message = "Your watermarked PDF has been created.\n\nFile: ${destFile.name}\nSize: ${FileUtils.formatFileSize(destFile.length())}\nApplied to $targetPagesCount of ${_watermarkPageCount.value} page(s).\n\nOriginal document content and quality were fully preserved.",
                        isSuccess = true,
                        file = destFile,
                        fileSizeBytes = destFile.length(),
                        originalSizeBytes = _watermarkPdfSizeBytes.value,
                        pageCount = _watermarkPageCount.value,
                        itemsProcessed = targetPagesCount
                    )
                }
            } catch (e: CancellationException) {
                destFile.delete()
                RewardedAdManager.releaseReservation(reservationId)
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                }
            } catch (e: Exception) {
                destFile.delete()
                RewardedAdManager.releaseReservation(reservationId)
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _errorMessage.value = "Failed to apply watermark: ${e.message}"
                }
            }
        }
    }

    // ==========================================
    // PDF Organize Feature Methods
    // ==========================================

    fun loadPdfForOrganize(uri: Uri, password: String? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val meta = FileUtils.getFileMeta(context, uri)
                val (encrypted, _) = PdfUtils.checkPdfEncryptionStatus(context, uri)

                if (encrypted && password.isNullOrBlank()) {
                    withContext(Dispatchers.Main) {
                        _organizeSourceUri.value = uri
                        _organizePdfName.value = meta.name
                        _organizePdfSizeBytes.value = meta.sizeBytes
                        _organizeIsEncrypted.value = true
                        _organizePassword.value = ""
                    }
                    return@launch
                }

                val cacheFile = FileUtils.createTempFile(context, "organize_src_", ".pdf")
                FileUtils.copyToTempFile(context, uri, cacheFile)

                val pageCount: Int
                var doc: PDDocument? = null
                try {
                    doc = LargeFileMemoryManager.loadDocumentSafely(context, cacheFile, password)
                    pageCount = doc.numberOfPages
                } catch (e: Exception) {
                    if (encrypted) {
                        withContext(Dispatchers.Main) {
                            _organizeSourceUri.value = uri
                            _organizePdfName.value = meta.name
                            _organizePdfSizeBytes.value = meta.sizeBytes
                            _organizeIsEncrypted.value = true
                            _organizePassword.value = ""
                            _errorMessage.value = "Incorrect document password."
                        }
                        return@launch
                    } else {
                        throw e
                    }
                } finally {
                    try { doc?.close() } catch (ignored: Exception) {}
                }

                if (pageCount <= 0) {
                    throw IllegalStateException("The PDF contains no pages.")
                }

                val baseName = meta.name.substringBeforeLast(".")
                val defaultSaveName = "${baseName}_organized.pdf"

                val initialPages = (0 until pageCount).map {
                    OrganizePageItem(originalPageIndex = it)
                }

                withContext(Dispatchers.Main) {
                    _organizeSourceUri.value = uri
                    _organizeWorkingFile.value = cacheFile
                    _organizePdfName.value = meta.name
                    _organizePdfSizeBytes.value = meta.sizeBytes
                    _organizePages.value = initialPages
                    _organizeThumbnails.value = emptyMap()
                    _organizeIsEncrypted.value = false
                    _organizePassword.value = password ?: ""
                    _organizeCustomFilename.value = defaultSaveName
                }

                // Lazily load thumbnails in background
                loadOrganizeThumbnails(cacheFile, pageCount)
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    _errorMessage.value = "Failed to load PDF for organizing: ${e.message}"
                }
            }
        }
    }

    private fun loadOrganizeThumbnails(file: File, totalPages: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            for (p in 0 until totalPages) {
                val bmp = PdfOrganizeUtils.renderPageThumbnail(context, file, p)
                if (bmp != null) {
                    withContext(Dispatchers.Main) {
                        _organizeThumbnails.update { it + (p to bmp) }
                    }
                }
            }
        }
    }

    fun reorderOrganizePages(fromIndex: Int, toIndex: Int) {
        val current = _organizePages.value.toMutableList()
        if (fromIndex in current.indices && toIndex in current.indices && fromIndex != toIndex) {
            val item = current.removeAt(fromIndex)
            current.add(toIndex, item)
            _organizePages.value = current
        }
    }

    fun moveOrganizePage(index: Int, direction: Int) {
        val current = _organizePages.value.toMutableList()
        val targetIndex = index + direction
        if (index in current.indices && targetIndex in current.indices) {
            val item = current.removeAt(index)
            current.add(targetIndex, item)
            _organizePages.value = current
        }
    }

    fun rotateOrganizePage(index: Int, deltaDegrees: Int = 90) {
        val current = _organizePages.value.toMutableList()
        if (index in current.indices) {
            val item = current[index]
            val newRot = (item.rotationOffset + deltaDegrees % 360 + 360) % 360
            current[index] = item.copy(rotationOffset = newRot)
            _organizePages.value = current
        }
    }

    fun rotateSelectedOrganizePages(deltaDegrees: Int = 90) {
        val current = _organizePages.value.map { item ->
            if (item.isSelected) {
                val newRot = (item.rotationOffset + deltaDegrees % 360 + 360) % 360
                item.copy(rotationOffset = newRot)
            } else item
        }
        _organizePages.value = current
    }

    fun deleteOrganizePage(index: Int): Boolean {
        val current = _organizePages.value.toMutableList()
        if (current.size <= 1) {
            _errorMessage.value = "Cannot delete the last page. A PDF must contain at least one page."
            return false
        }
        if (index in current.indices) {
            current.removeAt(index)
            _organizePages.value = current
            return true
        }
        return false
    }

    fun deleteSelectedOrganizePages(): Boolean {
        val current = _organizePages.value
        val remaining = current.filter { !it.isSelected }
        if (remaining.isEmpty()) {
            _errorMessage.value = "Cannot delete all pages. A PDF must contain at least one page."
            return false
        }
        _organizePages.value = remaining
        return true
    }

    fun toggleSelectOrganizePage(index: Int) {
        val current = _organizePages.value.toMutableList()
        if (index in current.indices) {
            val item = current[index]
            current[index] = item.copy(isSelected = !item.isSelected)
            _organizePages.value = current
        }
    }

    fun selectAllOrganizePages(select: Boolean = true) {
        _organizePages.value = _organizePages.value.map { it.copy(isSelected = select) }
    }

    fun setOrganizeCustomFilename(name: String) {
        _organizeCustomFilename.value = name
    }

    fun setOrganizePassword(pw: String) {
        _organizePassword.value = pw
    }

    fun clearOrganizeDocument() {
        _organizeSourceUri.value = null
        _organizeWorkingFile.value = null
        _organizePdfName.value = ""
        _organizePdfSizeBytes.value = 0L
        _organizePages.value = emptyList()
        _organizeThumbnails.value = emptyMap()
        _organizeIsEncrypted.value = false
        _organizePassword.value = ""
        _organizeCustomFilename.value = ""
    }

    fun saveOrganizedPdf(customName: String? = null) {
        val workingFile = _organizeWorkingFile.value ?: return
        val pages = _organizePages.value
        if (pages.isEmpty()) {
            _errorMessage.value = "Cannot save an empty PDF."
            return
        }

        val baseName = _organizePdfName.value.substringBeforeLast(".")
        val rawName = customName?.trim()?.ifEmpty { null }
            ?: _organizeCustomFilename.value.trim().ifEmpty { null }
            ?: "${baseName}_organized.pdf"

        val finalName = if (rawName.endsWith(".pdf", ignoreCase = true)) rawName else "$rawName.pdf"

        var destFile = File(FileUtils.createOutputDir(context), finalName)
        var counter = 1
        while (destFile.exists()) {
            val nameWithoutExt = finalName.substringBeforeLast(".pdf")
            destFile = File(FileUtils.createOutputDir(context), "${nameWithoutExt}_$counter.pdf")
            counter++
        }

        val pw = _organizePassword.value.ifEmpty { null }

        isCancellationRequested = false
        activeJob = viewModelScope.launch(Dispatchers.IO) {
            val reservationId = RewardedAdManager.reserveCredit()
            if (reservationId == null) {
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _errorMessage.value = "Your rewarded uses have been exhausted. Watch an advertisement to unlock 5 more tool uses."
                }
                return@launch
            }

            withContext(Dispatchers.Main) {
                _progress.value = OperationProgress(
                    isRunning = true,
                    title = "Saving Organized PDF",
                    detail = "Reordering and writing pages...",
                    current = 1,
                    total = pages.size
                )
            }

            try {
                PdfOrganizeUtils.saveOrganizedPdf(
                    sourceFile = workingFile,
                    pages = pages,
                    destFile = destFile,
                    password = pw,
                    onProgress = { cur, tot, msg ->
                        _progress.update { it.copy(current = cur, total = tot, detail = msg) }
                    },
                    isCancelled = { isCancellationRequested }
                )

                refreshRecentFiles()

                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _operationResult.value = OperationResult(
                        title = "PDF Organized Successfully",
                        message = "Your new organized PDF has been created.\n\nFile: ${destFile.name}\nSize: ${FileUtils.formatFileSize(destFile.length())}\nTotal Pages: ${pages.size}\n\nOriginal file remains completely untouched.",
                        isSuccess = true,
                        file = destFile,
                        fileSizeBytes = destFile.length(),
                        originalSizeBytes = _organizePdfSizeBytes.value,
                        pageCount = pages.size,
                        itemsProcessed = pages.size
                    )
                }
            } catch (e: CancellationException) {
                destFile.delete()
                RewardedAdManager.releaseReservation(reservationId)
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                }
            } catch (e: Exception) {
                destFile.delete()
                RewardedAdManager.releaseReservation(reservationId)
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _errorMessage.value = "Failed to organize PDF: ${e.message}"
                }
            }
        }
    }

    fun extractSelectedPages(customName: String? = null) {
        val workingFile = _organizeWorkingFile.value ?: return
        val selectedPages = _organizePages.value.filter { it.isSelected }
        if (selectedPages.isEmpty()) {
            _errorMessage.value = "Please select at least one page to extract."
            return
        }

        val baseName = _organizePdfName.value.substringBeforeLast(".")
        val rawName = customName?.trim()?.ifEmpty { null }
            ?: "${baseName}_extracted.pdf"

        val finalName = if (rawName.endsWith(".pdf", ignoreCase = true)) rawName else "$rawName.pdf"

        var destFile = File(FileUtils.createOutputDir(context), finalName)
        var counter = 1
        while (destFile.exists()) {
            val nameWithoutExt = finalName.substringBeforeLast(".pdf")
            destFile = File(FileUtils.createOutputDir(context), "${nameWithoutExt}_$counter.pdf")
            counter++
        }

        val pw = _organizePassword.value.ifEmpty { null }

        isCancellationRequested = false
        activeJob = viewModelScope.launch(Dispatchers.IO) {
            val reservationId = RewardedAdManager.reserveCredit()
            if (reservationId == null) {
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _errorMessage.value = "Your rewarded uses have been exhausted. Watch an advertisement to unlock 5 more tool uses."
                }
                return@launch
            }

            withContext(Dispatchers.Main) {
                _progress.value = OperationProgress(
                    isRunning = true,
                    title = "Extracting Pages",
                    detail = "Saving ${selectedPages.size} selected pages...",
                    current = 1,
                    total = selectedPages.size
                )
            }

            try {
                PdfOrganizeUtils.extractPages(
                    sourceFile = workingFile,
                    selectedPages = selectedPages,
                    destFile = destFile,
                    password = pw,
                    onProgress = { cur, tot, msg ->
                        _progress.update { it.copy(current = cur, total = tot, detail = msg) }
                    },
                    isCancelled = { isCancellationRequested }
                )

                refreshRecentFiles()

                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _operationResult.value = OperationResult(
                        title = "Pages Extracted Successfully",
                        message = "Extracted ${selectedPages.size} page(s) into a new PDF.\n\nFile: ${destFile.name}\nSize: ${FileUtils.formatFileSize(destFile.length())}\n\nOriginal file remains completely untouched.",
                        isSuccess = true,
                        file = destFile,
                        fileSizeBytes = destFile.length(),
                        originalSizeBytes = _organizePdfSizeBytes.value,
                        pageCount = selectedPages.size,
                        itemsProcessed = selectedPages.size
                    )
                }
            } catch (e: CancellationException) {
                destFile.delete()
                RewardedAdManager.releaseReservation(reservationId)
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                }
            } catch (e: Exception) {
                destFile.delete()
                RewardedAdManager.releaseReservation(reservationId)
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _errorMessage.value = "Failed to extract pages: ${e.message}"
                }
            }
        }
    }

    // =========================================================================
    // EXCEL TO PDF CONVERSION
    // =========================================================================

    fun selectExcelDocument(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                _progress.update { it.copy(isRunning = true, title = "Reading spreadsheet...", current = 1, total = 10, detail = "Inspecting worksheets...") }
                val inspectResult = ExcelConverterUtils.inspectWorkbook(context, uri)
                if (inspectResult.isSuccess) {
                    val info = inspectResult.getOrThrow()
                    val allSheetIndices = info.sheets.map { it.sheetIndex }.toSet()
                    val defaultOutName = "${info.name.substringBeforeLast('.')}.pdf"
                    withContext(Dispatchers.Main) {
                        _excelWorkbookInfo.value = info
                        _excelConversionSettings.value = _excelConversionSettings.value.copy(
                            selectedSheets = allSheetIndices,
                            customFilename = defaultOutName
                        )
                        _excelConvertedPdf.value = null
                        _excelPreviewBitmap.value = null
                        _progress.value = OperationProgress(isRunning = false)
                    }
                } else {
                    val err = inspectResult.exceptionOrNull()?.message ?: "Unable to read spreadsheet"
                    withContext(Dispatchers.Main) {
                        _progress.value = OperationProgress(isRunning = false)
                        _errorMessage.value = err
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _errorMessage.value = "Failed to inspect file: ${e.message}"
                }
            }
        }
    }

    fun toggleExcelSheetSelection(sheetIndex: Int) {
        val current = _excelConversionSettings.value.selectedSheets
        val updated = if (current.contains(sheetIndex)) {
            if (current.size > 1) current - sheetIndex else current
        } else {
            current + sheetIndex
        }
        _excelConversionSettings.update { it.copy(selectedSheets = updated) }
    }

    fun setAllExcelSheetsSelected(selectAll: Boolean) {
        val allSheets = _excelWorkbookInfo.value?.sheets?.map { it.sheetIndex }?.toSet() ?: emptySet()
        val updated = if (selectAll) allSheets else if (allSheets.isNotEmpty()) setOf(allSheets.first()) else emptySet()
        _excelConversionSettings.update { it.copy(selectedSheets = updated) }
    }

    fun updateExcelSettings(settings: ExcelConversionSettings) {
        _excelConversionSettings.value = settings
    }

    fun clearExcelSelection() {
        _excelWorkbookInfo.value = null
        _excelConversionSettings.value = ExcelConversionSettings()
        _excelConvertedPdf.value = null
        _excelPreviewBitmap.value = null
    }

    fun convertExcelToPdf() {
        val workbook = _excelWorkbookInfo.value ?: run {
            _errorMessage.value = "Please select an Excel or CSV spreadsheet first."
            return
        }
        val settings = _excelConversionSettings.value
        if (settings.selectedSheets.isEmpty()) {
            _errorMessage.value = "Please select at least one worksheet to convert."
            return
        }

        activeJob?.cancel()
        isCancellationRequested = false

        activeJob = viewModelScope.launch(Dispatchers.IO) {
            val reservationId = RewardedAdManager.reserveCredit()
            if (reservationId == null) {
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _errorMessage.value = "Your rewarded uses have been exhausted. Watch an advertisement to unlock 5 more tool uses."
                }
                return@launch
            }

            withContext(Dispatchers.Main) {
                _progress.value = OperationProgress(
                    isRunning = true,
                    title = "Converting Excel to PDF...",
                    current = 1,
                    total = 100,
                    detail = "Initializing vector PDF generator..."
                )
            }

            try {
                val result = ExcelConverterUtils.convertExcelToPdf(
                    context = context,
                    uri = workbook.uri,
                    settings = settings,
                    onProgress = { fraction, msg ->
                        _progress.update {
                            it.copy(
                                current = (fraction * 100).toInt().coerceIn(1, 99),
                                total = 100,
                                detail = msg
                            )
                        }
                    }
                )

                if (result.isSuccess) {
                    val outputFile = result.getOrThrow()
                    var previewBmp: Bitmap? = null
                    var pageCount = 1
                    try {
                        previewBmp = PdfUtils.renderPdfPageToBitmap(context, Uri.fromFile(outputFile), 0, null, 400)
                        pageCount = PdfUtils.getPdfPageCount(context, Uri.fromFile(outputFile))
                    } catch (_: Exception) {}

                    refreshRecentFiles()

                    withContext(Dispatchers.Main) {
                        _excelConvertedPdf.value = outputFile
                        _excelPreviewBitmap.value = previewBmp
                        _progress.value = OperationProgress(isRunning = false)
                        _operationResult.value = OperationResult(
                            title = "Conversion Complete",
                            message = "Your spreadsheet was successfully converted to a vector PDF document.\n\nFile: ${outputFile.name}\nSize: ${FileUtils.formatFileSize(outputFile.length())}\nPages: $pageCount",
                            isSuccess = true,
                            file = outputFile,
                            fileSizeBytes = outputFile.length(),
                            originalSizeBytes = workbook.sizeBytes,
                            pageCount = pageCount,
                            itemsProcessed = settings.selectedSheets.size
                        )
                    }
                } else {
                    RewardedAdManager.releaseReservation(reservationId)
                    val err = result.exceptionOrNull()?.message ?: "Conversion failed"
                    withContext(Dispatchers.Main) {
                        _progress.value = OperationProgress(isRunning = false)
                        _errorMessage.value = "Excel to PDF conversion failed: $err"
                    }
                }
            } catch (e: CancellationException) {
                RewardedAdManager.releaseReservation(reservationId)
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                }
            } catch (e: Exception) {
                RewardedAdManager.releaseReservation(reservationId)
                withContext(Dispatchers.Main) {
                    _progress.value = OperationProgress(isRunning = false)
                    _errorMessage.value = "Error during conversion: ${e.message}"
                }
            }
        }
    }

    // =========================================================================
    // PDF TO IMAGES CONVERSION
    // =========================================================================

    fun selectPdfForImages(uri: Uri, password: String = "") {
        pdfToImagesJob?.cancel()
        pdfToImagesCancelled = false

        viewModelScope.launch(Dispatchers.IO) {
            withContext(Dispatchers.Main) {
                _pdfToImagesProgress.value = OperationProgress(
                    isRunning = true,
                    title = "Inspecting PDF",
                    current = 0,
                    total = 1,
                    detail = "Reading document structure without loading into memory..."
                )
            }
            try {
                val info = PdfToImagesUtils.inspectPdfSource(
                    context = context,
                    uri = uri,
                    password = password.ifBlank { null }
                )
                withContext(Dispatchers.Main) {
                    _pdfToImagesSource.value = info
                    _pdfToImagesSettings.update { it.copy(password = password) }
                    _pdfToImagesSummary.value = null
                    _pdfToImagesZipFile.value = null
                    _pdfToImagesProgress.value = OperationProgress(isRunning = false)
                }
            } catch (sec: SecurityException) {
                withContext(Dispatchers.Main) {
                    _pdfToImagesProgress.value = OperationProgress(isRunning = false)
                    _errorMessage.value = sec.message ?: "Incorrect PDF password."
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    _pdfToImagesProgress.value = OperationProgress(isRunning = false)
                    _errorMessage.value = e.message ?: "Unable to read the selected PDF."
                }
            }
        }
    }

    fun unlockPdfForImages(password: String) {
        val current = _pdfToImagesSource.value ?: return
        selectPdfForImages(current.uri, password)
    }

    fun updatePdfToImagesSettings(settings: PdfToImagesSettings) {
        _pdfToImagesSettings.value = settings
    }

    fun setPdfToImagesCustomFolder(treeUri: Uri?, label: String) {
        _pdfToImagesSettings.update {
            it.copy(
                customFolderUri = treeUri,
                customFolderLabel = if (treeUri != null) label else "App Storage (Pictures/PDFZentra on Save)"
            )
        }
    }

    fun clearPdfToImagesSelection() {
        cancelPdfToImagesConversion(silent = true)
        _pdfToImagesSource.value = null
        _pdfToImagesSummary.value = null
        _pdfToImagesZipFile.value = null
        _pdfToImagesSettings.update { it.copy(password = "") }
    }

    fun cancelPdfToImagesConversion(silent: Boolean = false) {
        pdfToImagesCancelled = true
        pdfToImagesJob?.cancel()
        _pdfToImagesProgress.value = OperationProgress(isRunning = false)
        if (!silent) {
            _errorMessage.value = "PDF to Images conversion was cancelled."
        }
    }

    fun startPdfToImagesConversion(forcePdfBoxRenderer: Boolean = false) {
        val source = _pdfToImagesSource.value ?: run {
            _errorMessage.value = "Please select a PDF document first."
            return
        }
        val currentSettings = _pdfToImagesSettings.value
        if (source.isEncrypted && currentSettings.password.isBlank()) {
            _errorMessage.value = "This PDF is password-protected. Please enter its password first."
            return
        }

        pdfToImagesJob?.cancel()
        pdfToImagesCancelled = false
        _pdfToImagesSummary.value = null
        _pdfToImagesZipFile.value = null

        val modeTitle = if (currentSettings.mode == PdfToImagesMode.EXTRACT_ORIGINAL_IMAGES) {
            "Extracting Original Images"
        } else {
            "Rendering Full Pages"
        }

        pdfToImagesJob = viewModelScope.launch(Dispatchers.IO) {
            val reservationId = RewardedAdManager.reserveCredit()
            if (reservationId == null) {
                withContext(Dispatchers.Main) {
                    _pdfToImagesProgress.value = OperationProgress(isRunning = false)
                    _errorMessage.value = "Your rewarded uses have been exhausted. Watch an advertisement to unlock 5 more tool uses."
                }
                return@launch
            }

            withContext(Dispatchers.Main) {
                _pdfToImagesProgress.value = OperationProgress(
                    isRunning = true,
                    title = modeTitle,
                    current = 0,
                    total = source.pageCount.coerceAtLeast(1),
                    detail = "Preparing streaming pipeline..."
                )
            }

            val sessionDir = PdfToImagesUtils.createSessionOutputDir(context, source.name)
            try {
                val summary = if (currentSettings.mode == PdfToImagesMode.EXTRACT_ORIGINAL_IMAGES) {
                    PdfToImagesUtils.extractOriginalImages(
                        context = context,
                        sourceUri = source.uri,
                        sourceName = source.name,
                        outputDir = sessionDir,
                        settings = currentSettings,
                        onProgress = { cur, tot, status ->
                            _pdfToImagesProgress.value = OperationProgress(
                                isRunning = true,
                                title = modeTitle,
                                current = cur,
                                total = tot.coerceAtLeast(1),
                                detail = status
                            )
                        },
                        isCancelled = { pdfToImagesCancelled }
                    )
                } else {
                    PdfToImagesUtils.convertFullPagesToImages(
                        context = context,
                        sourceUri = source.uri,
                        sourceName = source.name,
                        outputDir = sessionDir,
                        settings = currentSettings,
                        onProgress = { cur, tot, status ->
                            _pdfToImagesProgress.value = OperationProgress(
                                isRunning = true,
                                title = modeTitle,
                                current = cur,
                                total = tot.coerceAtLeast(1),
                                detail = status
                            )
                        },
                        isCancelled = { pdfToImagesCancelled },
                        forcePdfBoxRenderer = forcePdfBoxRenderer
                    )
                }

                withContext(Dispatchers.Main) {
                    _pdfToImagesSummary.value = summary
                    _pdfToImagesProgress.value = OperationProgress(isRunning = false)
                }
            } catch (_: CancellationException) {
                sessionDir.deleteRecursively()
                RewardedAdManager.releaseReservation(reservationId)
                withContext(Dispatchers.Main) {
                    _pdfToImagesProgress.value = OperationProgress(isRunning = false)
                }
            } catch (sec: SecurityException) {
                sessionDir.deleteRecursively()
                RewardedAdManager.releaseReservation(reservationId)
                withContext(Dispatchers.Main) {
                    _pdfToImagesProgress.value = OperationProgress(isRunning = false)
                    _errorMessage.value = sec.message ?: "Password required or incorrect password."
                }
            } catch (e: Exception) {
                sessionDir.deleteRecursively()
                RewardedAdManager.releaseReservation(reservationId)
                withContext(Dispatchers.Main) {
                    _pdfToImagesProgress.value = OperationProgress(isRunning = false)
                    _errorMessage.value = "PDF to Images failed: ${e.message ?: "Unexpected processing error"}"
                }
            }
        }
    }

    fun createPdfToImagesZipArchive(onComplete: (File?, String?) -> Unit = { _, _ -> }) {
        val summary = _pdfToImagesSummary.value
        if (summary == null || summary.images.isEmpty()) {
            onComplete(null, "No converted images available to package.")
            return
        }

        pdfToImagesCancelled = false
        _pdfToImagesProgress.value = OperationProgress(
            isRunning = true,
            title = "Creating ZIP Archive",
            current = 0,
            total = summary.images.size,
            detail = "Packaging ${summary.images.size} image(s)..."
        )

        pdfToImagesJob = viewModelScope.launch(Dispatchers.IO) {
            val baseName = PdfToImagesUtils.sanitizeBaseName(summary.sourceName)
            val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
            val zipDir = File(context.cacheDir, "pdf_to_images_zips").apply { mkdirs() }
            val destZip = File(zipDir, "${baseName}_images_$ts.zip")

            try {
                val created = PdfToImagesUtils.exportImagesAsZip(
                    context = context,
                    images = summary.images,
                    destZipFile = destZip,
                    onProgress = { cur, tot, msg ->
                        _pdfToImagesProgress.value = OperationProgress(
                            isRunning = true,
                            title = "Creating ZIP Archive",
                            current = cur,
                            total = tot,
                            detail = msg
                        )
                    },
                    isCancelled = { pdfToImagesCancelled }
                )
                withContext(Dispatchers.Main) {
                    _pdfToImagesZipFile.value = created
                    _pdfToImagesProgress.value = OperationProgress(isRunning = false)
                    onComplete(created, null)
                }
            } catch (_: CancellationException) {
                destZip.delete()
                withContext(Dispatchers.Main) {
                    _pdfToImagesProgress.value = OperationProgress(isRunning = false)
                    onComplete(null, "ZIP creation cancelled.")
                }
            } catch (e: Exception) {
                destZip.delete()
                withContext(Dispatchers.Main) {
                    _pdfToImagesProgress.value = OperationProgress(isRunning = false)
                    onComplete(null, e.message ?: "Failed to build ZIP archive.")
                }
            }
        }
    }

    fun saveExtractedImageToGallery(item: ExtractedPdfImageResult, onComplete: (Boolean, String) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val saved = PdfToImagesUtils.saveImageToGallery(context, item.file, item.mimeType, item.fileName)
            withContext(Dispatchers.Main) {
                if (saved != null) {
                    onComplete(true, "Saved ${item.fileName} to Pictures/PDFZentra")
                } else {
                    onComplete(false, "Unable to save ${item.fileName}")
                }
            }
        }
    }

    fun saveAllExtractedImagesToGallery(onComplete: (savedCount: Int, totalCount: Int) -> Unit) {
        val summary = _pdfToImagesSummary.value ?: run {
            onComplete(0, 0)
            return
        }
        val items = summary.images
        if (items.isEmpty()) {
            onComplete(0, 0)
            return
        }

        _pdfToImagesProgress.value = OperationProgress(
            isRunning = true,
            title = "Saving Images to Gallery",
            current = 0,
            total = items.size,
            detail = "Saving images..."
        )

        viewModelScope.launch(Dispatchers.IO) {
            var saved = 0
            for (i in items.indices) {
                val item = items[i]
                _pdfToImagesProgress.value = OperationProgress(
                    isRunning = true,
                    title = "Saving Images to Gallery",
                    current = i + 1,
                    total = items.size,
                    detail = "Saving ${item.fileName} (${i + 1}/${items.size})..."
                )
                if (PdfToImagesUtils.saveImageToGallery(context, item.file, item.mimeType, item.fileName) != null) {
                    saved++
                }
            }
            withContext(Dispatchers.Main) {
                _pdfToImagesProgress.value = OperationProgress(isRunning = false)
                onComplete(saved, items.size)
            }
        }
    }

    // =========================================================================
    // UNIVERSAL SHARE TO TOOL WORKFLOW
    // =========================================================================

    fun openShareToToolFromOperationResult(result: OperationResult) {
        val files = if (result.compressedFiles.isNotEmpty()) {
            result.compressedFiles.filter { it.exists() }
        } else {
            listOfNotNull(result.file?.takeIf { it.exists() })
        }
        val label = if (files.size > 1) {
            "${files.size} ${result.title.substringBefore(' ')} files"
        } else {
            files.firstOrNull()?.name
        }
        _operationResult.value = null
        openShareToToolForFiles(
            files = files,
            displayNameOverride = label,
            pageCountHint = result.pageCount,
            origin = ShareSourceOrigin.TOOL_RESULT,
            companionThumbnail = result.companionThumbnail
        )
    }

    fun openShareToToolForFiles(
        files: List<File>,
        displayNameOverride: String? = null,
        pageCountHint: Int = 0,
        origin: ShareSourceOrigin = ShareSourceOrigin.TOOL_RESULT,
        companionThumbnail: File? = null
    ) {
        shareTransferJob?.cancel()
        val sourceScreen = _currentScreen.value.takeIf { it != Screen.SHARE_TO_TOOL && it != Screen.SPLASH }
        _shareToToolPayload.value = null
        _shareTransferState.value = ShareTransferState.Preparing("Inspecting output file...")
        navigateTo(Screen.SHARE_TO_TOOL)

        shareTransferJob = viewModelScope.launch(Dispatchers.IO) {
            val payloadResult = ShareToToolManager.buildPayload(
                context = context,
                files = files,
                displayNameOverride = displayNameOverride,
                pageCountHint = pageCountHint,
                origin = origin,
                sourceToolScreen = sourceScreen,
                companionThumbnail = companionThumbnail
            )
            withContext(Dispatchers.Main) {
                if (payloadResult.isSuccess) {
                    _shareToToolPayload.value = payloadResult.getOrThrow()
                    _shareTransferState.value = ShareTransferState.Idle
                } else {
                    _shareToToolPayload.value = null
                    _shareTransferState.value = ShareTransferState.Error(
                        payloadResult.exceptionOrNull()?.message ?: "Unable to prepare files for sharing."
                    )
                }
            }
        }
    }

    fun getCompatibleShareDestinations(): List<ShareToolDestination> {
        val payload = _shareToToolPayload.value ?: return emptyList()
        return ShareToToolManager.getCompatibleDestinations(payload)
    }

    fun dismissShareToToolError() {
        _shareTransferState.value = ShareTransferState.Idle
    }

    fun clearShareToToolState() {
        shareTransferJob?.cancel()
        _shareToToolPayload.value = null
        _shareTransferState.value = ShareTransferState.Idle
    }

    fun executeShareToTool(
        destination: ShareToolDestination,
        onComplete: ((Boolean) -> Unit)? = null
    ) {
        val payload = _shareToToolPayload.value ?: run {
            _shareTransferState.value = ShareTransferState.Error("No active output file available to transfer.")
            onComplete?.invoke(false)
            return
        }
        if (_shareTransferState.value is ShareTransferState.Transferring) {
            return
        }

        shareTransferJob?.cancel()
        _shareTransferState.value = ShareTransferState.Transferring(destination)

        shareTransferJob = viewModelScope.launch(Dispatchers.IO) {
            val transferResult = transferFilesToToolSync(destination, payload)
            withContext(Dispatchers.Main) {
                if (transferResult.isSuccess) {
                    val targetScreen = transferResult.getOrThrow()
                    _shareTransferState.value = ShareTransferState.Idle
                    _shareToToolPayload.value = null
                    navigateReplacingSharePicker(targetScreen)
                    onComplete?.invoke(true)
                } else {
                    _shareTransferState.value = ShareTransferState.Error(
                        transferResult.exceptionOrNull()?.message ?: "Unable to open file in ${destination.title}."
                    )
                    onComplete?.invoke(false)
                }
            }
        }
    }

    /**
     * Performs file validation, non-volatile staging (for cache files only), and target-tool loading
     * cleanly off the main thread so the destination tool opens ready to work with zero manual picker steps.
     */
    internal suspend fun transferFilesToToolSync(
        destination: ShareToolDestination,
        payload: ShareTransferPayload
    ): Result<Screen> {
        if (payload.detectedFormat !in destination.acceptedFormats) {
            return Result.failure(
                IllegalArgumentException("${destination.title} does not accept ${payload.detectedFormat.label} files.")
            )
        }
        if (payload.files.size > 1 && !destination.supportsMultiple) {
            return Result.failure(
                IllegalArgumentException("${destination.title} accepts one file at a time.")
            )
        }

        val urisResult = ShareToToolManager.prepareTransferUris(context, payload.files)
        if (urisResult.isFailure) {
            return Result.failure(
                urisResult.exceptionOrNull() ?: IllegalStateException("Failed to prepare transfer files.")
            )
        }
        val uris = urisResult.getOrThrow()
        val primaryUri = uris.first()

        return try {
            when (destination) {
                ShareToolDestination.PDF_COMPRESSION -> {
                    val meta = FileUtils.getFileMeta(context, primaryUri)
                    val (isEncrypted, _) = PdfUtils.checkPdfEncryptionStatus(context, primaryUri)
                    if (isEncrypted) {
                        return Result.failure(
                            IllegalStateException("This PDF is password-protected. Please unlock it with PDF Unlock before compressing.")
                        )
                    }
                    val pages = PdfUtils.getPdfPageCount(context, primaryUri)
                    if (pages <= 0) {
                        return Result.failure(IllegalStateException("Selected file is not a valid PDF or has 0 pages."))
                    }
                    withContext(Dispatchers.Main) {
                        clearPdfCompressionSelection()
                        _pdfCompressionItem.value = PdfItem(
                            uri = primaryUri,
                            name = meta.name,
                            sizeBytes = meta.sizeBytes,
                            pageCount = pages
                        )
                    }
                    Result.success(Screen.PDF_COMPRESSION)
                }

                ShareToolDestination.PDF_EDITOR -> {
                    val meta = FileUtils.getFileMeta(context, primaryUri)
                    val (isEncrypted, _) = PdfUtils.checkPdfEncryptionStatus(context, primaryUri)
                    val cacheFile = FileUtils.createTempFile(context, "editor_working_", ".pdf")
                    FileUtils.copyToTempFile(context, primaryUri, cacheFile)

                    if (isEncrypted) {
                        withContext(Dispatchers.Main) {
                            clearEditorSession()
                            _editorSourceUri.value = primaryUri
                            _editorWorkingFile.value = cacheFile
                            _editorPdfName.value = meta.name
                            _editorPdfSizeBytes.value = meta.sizeBytes
                            _editorIsEncrypted.value = true
                            _editorPassword.value = ""
                            _editorCustomFilename.value = meta.name.substringBeforeLast(".") + "_edited.pdf"
                        }
                        return Result.success(Screen.PDF_EDITOR)
                    }

                    PdfApplication.ensurePdfBoxInitialized(context)
                    val doc = try {
                        PDDocument.load(cacheFile, MemoryUsageSetting.setupTempFileOnly())
                    } catch (e: Exception) {
                        cacheFile.delete()
                        throw e
                    }
                    val count = doc.numberOfPages
                    if (count <= 0) {
                        doc.close()
                        cacheFile.delete()
                        return Result.failure(IllegalStateException("PDF contains no pages."))
                    }
                    val pagesList = (0 until count).map { i ->
                        val page = doc.getPage(i)
                        val box = page.cropBox ?: page.mediaBox ?: PDRectangle.A4
                        val baseRot = ((page.rotation % 360) + 360) % 360
                        EditorPageItem(
                            pageIndex = i,
                            rotation = 0,
                            widthPt = box.width,
                            heightPt = box.height,
                            isDeleted = false,
                            pageId = UUID.randomUUID().toString(),
                            baseRotation = baseRot
                        )
                    }
                    doc.close()

                    withContext(Dispatchers.Main) {
                        clearEditorSession()
                        _editorSourceUri.value = primaryUri
                        _editorWorkingFile.value = cacheFile
                        _editorPdfName.value = meta.name
                        _editorPdfSizeBytes.value = meta.sizeBytes
                        _editorPages.value = pagesList
                        _editorCurrentPageIndex.value = 0
                        _editorActiveTool.value = EditorTool.SELECT
                        _editorElements.value = emptyList()
                        _editorSelectedElement.value = null
                        _editorUndoStack.value = emptyList()
                        _editorRedoStack.value = emptyList()
                        _editorCustomFilename.value = meta.name.substringBeforeLast(".") + "_edited.pdf"
                        _editorIsEncrypted.value = false
                        _editorPassword.value = ""
                        _editorZoomScale.value = 1f
                        renderEditorPage(0)
                    }
                    Result.success(Screen.PDF_EDITOR)
                }

                ShareToolDestination.PDF_SIGN -> {
                    val meta = FileUtils.getFileMeta(context, primaryUri)
                    val (encrypted, _) = PdfUtils.checkPdfEncryptionStatus(context, primaryUri)
                    if (encrypted) {
                        withContext(Dispatchers.Main) {
                            clearSignDocument()
                            _signSourceUri.value = primaryUri
                            _signPdfName.value = meta.name
                            _signPdfSizeBytes.value = meta.sizeBytes
                            _signIsEncrypted.value = true
                            _signPassword.value = ""
                        }
                        return Result.success(Screen.PDF_SIGN)
                    }

                    val cacheFile = FileUtils.createTempFile(context, "sign_src_", ".pdf")
                    FileUtils.copyToTempFile(context, primaryUri, cacheFile)
                    val pageCount = LargeFileMemoryManager.loadDocumentSafely(context, cacheFile, null).use { doc ->
                        doc.numberOfPages
                    }
                    if (pageCount <= 0) {
                        cacheFile.delete()
                        return Result.failure(IllegalStateException("PDF contains no pages."))
                    }
                    val baseName = meta.name.substringBeforeLast(".")
                    val defaultSaveName = "Signed_${baseName}_${System.currentTimeMillis() % 10000}.pdf"

                    withContext(Dispatchers.Main) {
                        clearSignDocument()
                        _signSourceUri.value = primaryUri
                        _signWorkingFile.value = cacheFile
                        _signPdfName.value = meta.name
                        _signPdfSizeBytes.value = meta.sizeBytes
                        _signPageCount.value = pageCount
                        _signCurrentPageIndex.value = 0
                        _signSignatures.value = emptyList()
                        _signSelectedSignatureId.value = null
                        _signIsEncrypted.value = false
                        _signPassword.value = ""
                        _signCustomFilename.value = defaultSaveName
                        renderSignCurrentPage(0)
                    }
                    Result.success(Screen.PDF_SIGN)
                }

                ShareToolDestination.WATERMARK_PDF -> {
                    val meta = FileUtils.getFileMeta(context, primaryUri)
                    val (encrypted, _) = PdfUtils.checkPdfEncryptionStatus(context, primaryUri)
                    if (encrypted) {
                        withContext(Dispatchers.Main) {
                            clearWatermarkDocument()
                            _watermarkSourceUri.value = primaryUri
                            _watermarkPdfName.value = meta.name
                            _watermarkPdfSizeBytes.value = meta.sizeBytes
                            _watermarkIsEncrypted.value = true
                            _watermarkPassword.value = ""
                        }
                        return Result.success(Screen.WATERMARK_PDF)
                    }

                    val cacheFile = FileUtils.createTempFile(context, "watermark_src_", ".pdf")
                    FileUtils.copyToTempFile(context, primaryUri, cacheFile)
                    val pageCount = LargeFileMemoryManager.loadDocumentSafely(context, cacheFile, null).use { doc ->
                        doc.numberOfPages
                    }
                    if (pageCount <= 0) {
                        cacheFile.delete()
                        return Result.failure(IllegalStateException("PDF contains no pages."))
                    }
                    val baseName = meta.name.substringBeforeLast(".")
                    val defaultSaveName = "${baseName}_watermarked.pdf"

                    withContext(Dispatchers.Main) {
                        clearWatermarkDocument()
                        _watermarkSourceUri.value = primaryUri
                        _watermarkWorkingFile.value = cacheFile
                        _watermarkPdfName.value = meta.name
                        _watermarkPdfSizeBytes.value = meta.sizeBytes
                        _watermarkPageCount.value = pageCount
                        _watermarkCurrentPageIndex.value = 0
                        _watermarkIsEncrypted.value = false
                        _watermarkPassword.value = ""
                        _watermarkCustomFilename.value = defaultSaveName
                        renderWatermarkCurrentPage(0)
                    }
                    Result.success(Screen.WATERMARK_PDF)
                }

                ShareToolDestination.PDF_ORGANIZER -> {
                    val meta = FileUtils.getFileMeta(context, primaryUri)
                    val (encrypted, _) = PdfUtils.checkPdfEncryptionStatus(context, primaryUri)
                    if (encrypted) {
                        withContext(Dispatchers.Main) {
                            clearOrganizeDocument()
                            _organizeSourceUri.value = primaryUri
                            _organizePdfName.value = meta.name
                            _organizePdfSizeBytes.value = meta.sizeBytes
                            _organizeIsEncrypted.value = true
                            _organizePassword.value = ""
                        }
                        return Result.success(Screen.PDF_ORGANIZE)
                    }

                    val cacheFile = FileUtils.createTempFile(context, "organize_src_", ".pdf")
                    FileUtils.copyToTempFile(context, primaryUri, cacheFile)
                    val pageCount = LargeFileMemoryManager.loadDocumentSafely(context, cacheFile, null).use { doc ->
                        doc.numberOfPages
                    }
                    if (pageCount <= 0) {
                        cacheFile.delete()
                        return Result.failure(IllegalStateException("PDF contains no pages."))
                    }
                    val baseName = meta.name.substringBeforeLast(".")
                    val defaultSaveName = "${baseName}_organized.pdf"
                    val initialPages = (0 until pageCount).map { OrganizePageItem(originalPageIndex = it) }

                    withContext(Dispatchers.Main) {
                        clearOrganizeDocument()
                        _organizeSourceUri.value = primaryUri
                        _organizeWorkingFile.value = cacheFile
                        _organizePdfName.value = meta.name
                        _organizePdfSizeBytes.value = meta.sizeBytes
                        _organizePages.value = initialPages
                        _organizeThumbnails.value = emptyMap()
                        _organizeIsEncrypted.value = false
                        _organizePassword.value = ""
                        _organizeCustomFilename.value = defaultSaveName
                    }
                    loadOrganizeThumbnails(cacheFile, pageCount)
                    Result.success(Screen.PDF_ORGANIZE)
                }

                ShareToolDestination.PDF_MERGE -> {
                    val newItems = mutableListOf<PdfItem>()
                    for (uri in uris) {
                        val meta = FileUtils.getFileMeta(context, uri)
                        val (encrypted, _) = PdfUtils.checkPdfEncryptionStatus(context, uri)
                        if (encrypted) {
                            return Result.failure(
                                IllegalStateException("\"${meta.name}\" is password-protected. Unlock it first with PDF Unlock before merging.")
                            )
                        }
                        val pages = PdfUtils.getPdfPageCount(context, uri)
                        if (pages <= 0) {
                            return Result.failure(IllegalStateException("\"${meta.name}\" is corrupted or has 0 pages."))
                        }
                        newItems.add(
                            PdfItem(
                                uri = uri,
                                name = meta.name,
                                sizeBytes = meta.sizeBytes,
                                pageCount = pages
                            )
                        )
                    }
                    withContext(Dispatchers.Main) {
                        _mergePdfList.value = newItems
                    }
                    Result.success(Screen.MERGE_PDF)
                }

                ShareToolDestination.HYPERLINK_PDF -> {
                    val meta = FileUtils.getFileMeta(context, primaryUri)
                    val (encrypted, _) = PdfUtils.checkPdfEncryptionStatus(context, primaryUri)
                    if (encrypted) {
                        return Result.failure(
                            IllegalStateException("This PDF is password-protected. Unlock it first with PDF Unlock before adding hyperlinks.")
                        )
                    }
                    val pages = PdfUtils.getPdfPageCount(context, primaryUri)
                    if (pages <= 0) {
                        return Result.failure(IllegalStateException("Selected file is not a valid PDF or has 0 pages."))
                    }
                    withContext(Dispatchers.Main) {
                        _hyperlinkToolMode.value = HyperlinkToolMode.ADD_HYPERLINK
                        _clickableImages.value = emptyList()
                        _oversizedPdf.value = null
                        _hyperlinkPdf.value = PdfItem(
                            uri = primaryUri,
                            name = meta.name,
                            sizeBytes = meta.sizeBytes,
                            pageCount = pages
                        )
                        _hyperlinks.value = emptyList()
                        _hyperlinkCurrentPage.value = 0
                    }
                    Result.success(Screen.HYPERLINK_TOOL)
                }

                ShareToolDestination.HYPERLINK_IMAGE -> {
                    val items = uris.map { uri ->
                        val meta = FileUtils.getFileMeta(context, uri)
                        ClickableImageItem(
                            uri = uri,
                            name = meta.name,
                            sizeBytes = meta.sizeBytes,
                            url = "https://"
                        )
                    }
                    withContext(Dispatchers.Main) {
                        _hyperlinkToolMode.value = HyperlinkToolMode.MAKE_IMAGE_CLICKABLE
                        _hyperlinkPdf.value = null
                        _hyperlinks.value = emptyList()
                        _oversizedPdf.value = null
                        _clickableImages.value = items
                    }
                    Result.success(Screen.HYPERLINK_TOOL)
                }

                ShareToolDestination.PDF_TO_IMAGES -> {
                    val info = PdfToImagesUtils.inspectPdfSource(context, primaryUri, null)
                    withContext(Dispatchers.Main) {
                        clearPdfToImagesSelection()
                        _pdfToImagesSource.value = info
                        _pdfToImagesSettings.update { it.copy(password = "") }
                    }
                    Result.success(Screen.PDF_TO_IMAGES)
                }

                ShareToolDestination.PDF_TO_WORD -> {
                    val meta = FileUtils.getFileMeta(context, primaryUri)
                    val (isEncrypted, pages) = PdfUtils.checkPdfEncryptionStatus(context, primaryUri)
                    if (!isEncrypted && pages <= 0) {
                        return Result.failure(IllegalStateException("Selected PDF has 0 pages or cannot be read."))
                    }
                    val defaultName = meta.name.substringBeforeLast(".") + "_converted.docx"
                    withContext(Dispatchers.Main) {
                        _wordConversionMode.value = WordConversionMode.PDF_TO_WORD
                        _wordConverterItem.value = WordConverterItem(
                            uri = primaryUri,
                            name = meta.name,
                            sizeBytes = meta.sizeBytes,
                            pageCount = pages,
                            isDocx = false,
                            isEncrypted = isEncrypted
                        )
                        _wordConverterCustomFilename.value = defaultName
                        _wordConverterPassword.value = ""
                    }
                    Result.success(Screen.WORD_CONVERTER)
                }

                ShareToolDestination.WORD_TO_PDF -> {
                    val meta = FileUtils.getFileMeta(context, primaryUri)
                    val (isValidDocx, isEncrypted, _) = WordConverterUtils.inspectDocx(context, primaryUri)
                    if (!isValidDocx) {
                        return Result.failure(IllegalStateException("Invalid or corrupted Word (.docx) document."))
                    }
                    val defaultName = meta.name.substringBeforeLast(".") + "_converted.pdf"
                    withContext(Dispatchers.Main) {
                        _wordConversionMode.value = WordConversionMode.WORD_TO_PDF
                        _wordConverterItem.value = WordConverterItem(
                            uri = primaryUri,
                            name = meta.name,
                            sizeBytes = meta.sizeBytes,
                            isDocx = true,
                            isEncrypted = isEncrypted
                        )
                        _wordConverterCustomFilename.value = defaultName
                        _wordConverterPassword.value = ""
                    }
                    Result.success(Screen.WORD_CONVERTER)
                }

                ShareToolDestination.PDF_PROTECT -> {
                    val meta = FileUtils.getFileMeta(context, primaryUri)
                    val (isEncrypted, pages) = PdfUtils.checkPdfEncryptionStatus(context, primaryUri)
                    val defaultName = meta.name.substringBeforeLast(".") + "_protected.pdf"
                    withContext(Dispatchers.Main) {
                        clearProtectSelection()
                        _protectItem.value = PdfProtectItem(
                            uri = primaryUri,
                            name = meta.name,
                            sizeBytes = meta.sizeBytes,
                            pageCount = pages,
                            isAlreadyEncrypted = isEncrypted
                        )
                        _protectCustomFilename.value = defaultName
                    }
                    Result.success(Screen.PDF_PROTECT)
                }

                ShareToolDestination.PDF_UNLOCK -> {
                    val meta = FileUtils.getFileMeta(context, primaryUri)
                    val (isEncrypted, pages) = PdfUtils.checkPdfEncryptionStatus(context, primaryUri)
                    val defaultName = meta.name.substringBeforeLast(".") + "_unlocked.pdf"
                    withContext(Dispatchers.Main) {
                        clearUnlockSelection()
                        _unlockItem.value = PdfUnlockItem(
                            uri = primaryUri,
                            name = meta.name,
                            sizeBytes = meta.sizeBytes,
                            pageCount = pages,
                            isEncrypted = isEncrypted
                        )
                        _unlockCustomFilename.value = defaultName
                    }
                    Result.success(Screen.PDF_UNLOCK)
                }

                ShareToolDestination.IMAGES_TO_PDF -> {
                    val items = uris.map { uri ->
                        val meta = FileUtils.getFileMeta(context, uri)
                        val animMeta = ImageDecoderUtils.getAnimationMetadata(context, uri, meta.name, meta.mimeType)
                        ImageItem(
                            uri = uri,
                            name = meta.name,
                            sizeBytes = meta.sizeBytes,
                            mimeType = meta.mimeType,
                            width = if (animMeta.width > 0) animMeta.width else 0,
                            height = if (animMeta.height > 0) animMeta.height else 0,
                            isAnimated = animMeta.isAnimated,
                            frameCount = animMeta.frameCount,
                            durationMs = animMeta.durationMs
                        )
                    }
                    withContext(Dispatchers.Main) {
                        _imageToPdfList.value = items
                    }
                    Result.success(Screen.IMAGE_TO_PDF)
                }

                ShareToolDestination.IMAGES_COMPRESSION -> {
                    val items = uris.map { uri ->
                        val meta = FileUtils.getFileMeta(context, uri)
                        ImageItem(
                            uri = uri,
                            name = meta.name,
                            sizeBytes = meta.sizeBytes,
                            mimeType = meta.mimeType
                        )
                    }
                    withContext(Dispatchers.Main) {
                        _compressionImages.value = items
                    }
                    Result.success(Screen.IMAGE_COMPRESSION)
                }

                ShareToolDestination.DOCUMENT_SCANNER -> {
                    val oldPages = _scannedPages.value
                    withContext(Dispatchers.Main) {
                        _scannedPages.value = emptyList()
                        _currentPageForCrop.value = null
                        _retakeTargetIndex.value = -1
                    }
                    oldPages.forEach { cleanupPageFiles(it) }

                    if (uris.size == 1) {
                        val ts = System.currentTimeMillis()
                        val tempRawFile = File(context.cacheDir, "scan_raw_import_${ts}.jpg")
                        FileUtils.copyToTempFile(context, primaryUri, tempRawFile)
                        val bmp = ImageDecoderUtils.decodeFullBitmap(context, Uri.fromFile(tempRawFile), maxDimension = 1600)
                        val corners = if (bmp != null) {
                            val detected = DocumentScannerUtils.detectDocumentCorners(bmp)
                            bmp.recycle()
                            detected
                        } else {
                            QuadPoints()
                        }
                        val masterFile = File(context.cacheDir, "scan_master_${ts}.png")
                        val procFile = File(context.cacheDir, "scan_proc_${ts}.jpg")
                        val item = ScannedPageItem(
                            rawImageFile = tempRawFile,
                            processedImageFile = procFile,
                            warpedMasterFile = masterFile,
                            corners = corners,
                            autoDetectedCorners = corners,
                            rotationDegrees = 0,
                            enhancementMode = ScanEnhancementMode.AUTO_DOCUMENT
                        )
                        withContext(Dispatchers.Main) {
                            _currentPageForCrop.value = item
                        }
                        Result.success(Screen.DOCUMENT_SCANNER_CROP)
                    } else {
                        val newItems = mutableListOf<ScannedPageItem>()
                        uris.forEachIndexed { idx, uri ->
                            val ts = System.currentTimeMillis() + idx
                            val tempRawFile = File(context.cacheDir, "scan_raw_import_${ts}.jpg")
                            FileUtils.copyToTempFile(context, uri, tempRawFile)
                            val bmp = ImageDecoderUtils.decodeFullBitmap(context, Uri.fromFile(tempRawFile), maxDimension = 2600)
                                ?: return@forEachIndexed
                            val corners = DocumentScannerUtils.detectDocumentCorners(bmp)
                            val masterFile = File(context.cacheDir, "scan_master_${ts}.png")
                            val procFile = File(context.cacheDir, "scan_proc_${ts}.jpg")
                            val ok = DocumentScannerUtils.processAndSaveScannedPage(
                                sourceBitmap = bmp,
                                corners = corners,
                                rotationDegrees = 0,
                                mode = ScanEnhancementMode.AUTO_DOCUMENT,
                                adjustments = ScanAdjustmentParams(),
                                destFile = procFile,
                                warpedMasterDest = masterFile
                            )
                            bmp.recycle()
                            if (ok) {
                                newItems.add(
                                    ScannedPageItem(
                                        rawImageFile = tempRawFile,
                                        processedImageFile = procFile,
                                        warpedMasterFile = masterFile,
                                        corners = corners,
                                        autoDetectedCorners = corners,
                                        rotationDegrees = 0,
                                        enhancementMode = ScanEnhancementMode.AUTO_DOCUMENT
                                    )
                                )
                            }
                        }
                        if (newItems.isEmpty()) {
                            return Result.failure(IllegalStateException("Could not decode the selected images for Document Scanner."))
                        }
                        withContext(Dispatchers.Main) {
                            _scannedPages.value = newItems
                        }
                        Result.success(Screen.DOCUMENT_SCANNER_MANAGER)
                    }
                }

                ShareToolDestination.AVIF_TO_PDF -> {
                    val items = uris.take(AvifToPdfEngine.MAX_AVIF_IMAGES).map { uri ->
                        val meta = FileUtils.getFileMeta(context, uri)
                        ImageItem(
                            uri = uri,
                            name = meta.name,
                            sizeBytes = meta.sizeBytes,
                            mimeType = if (meta.mimeType == "application/octet-stream" || meta.mimeType.isBlank()) "image/avif" else meta.mimeType
                        )
                    }
                    withContext(Dispatchers.Main) {
                        _avifToPdfList.value = items
                    }
                    Result.success(Screen.AVIF_TO_PDF)
                }

                ShareToolDestination.EXCEL_TO_PDF -> {
                    val inspectResult = ExcelConverterUtils.inspectWorkbook(context, primaryUri)
                    if (inspectResult.isFailure) {
                        return Result.failure(
                            inspectResult.exceptionOrNull() ?: IllegalStateException("Unable to inspect spreadsheet.")
                        )
                    }
                    val info = inspectResult.getOrThrow()
                    val allSheetIndices = info.sheets.map { it.sheetIndex }.toSet()
                    val defaultOutName = "${info.name.substringBeforeLast('.')}.pdf"
                    withContext(Dispatchers.Main) {
                        clearExcelSelection()
                        _excelWorkbookInfo.value = info
                        _excelConversionSettings.value = _excelConversionSettings.value.copy(
                            selectedSheets = allSheetIndices,
                            customFilename = defaultOutName
                        )
                    }
                    Result.success(Screen.EXCEL_TO_PDF)
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun clearPdfToExcelSelection() {
        _pdfToExcelItem.value = null
    }

    fun selectDocumentForPdfToExcel(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                PDFBoxResourceLoader.init(getApplication())
                val ctx = getApplication<android.app.Application>()
                val inputStream = ctx.contentResolver.openInputStream(uri) ?: return@launch
                val document = com.tom_roush.pdfbox.pdmodel.PDDocument.load(inputStream)
                val pageCount = document.numberOfPages
                val meta = FileUtils.getFileMeta(ctx, uri)
                val fileName = meta.name
                val fileSize = meta.sizeBytes
                document.close()
                inputStream.close()

                val allPages = (0 until pageCount).toList()
                withContext(Dispatchers.Main) {
                    _pdfToExcelItem.value = PdfToExcelItem(
                        uri = uri,
                        fileName = fileName,
                        fileSize = fileSize,
                        pageCount = pageCount,
                        selectedPages = allPages,
                        customFilename = "${fileName.substringBeforeLast('.')}_converted.xlsx"
                    )
                }
            } catch (e: Exception) {
                Log.e("PdfToolViewModel", "Failed to load PDF for Excel conversion", e)
            }
        }
    }

    fun setPdfToExcelPages(pages: List<Int>) {
        _pdfToExcelItem.value = _pdfToExcelItem.value?.copy(selectedPages = pages)
    }

    fun setPdfToExcelOrganization(org: com.example.util.WorksheetOrganization) {
        _pdfToExcelItem.value = _pdfToExcelItem.value?.copy(worksheetOrganization = org)
    }

    fun setPdfToExcelCustomFilename(name: String) {
        _pdfToExcelItem.value = _pdfToExcelItem.value?.copy(customFilename = name)
    }

    fun convertPdfToExcel() {
        val item = _pdfToExcelItem.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val reservationId = RewardedAdManager.reserveCredit()
            if (reservationId == null) {
                withContext(Dispatchers.Main) {
                    _pdfToExcelItem.value = item.copy(
                        isConverting = false,
                        progress = 0f,
                        progressMessage = "Your rewarded uses have been exhausted. Watch an advertisement to unlock 5 more tool uses."
                    )
                }
                return@launch
            }

            try {
                withContext(Dispatchers.Main) {
                    _pdfToExcelItem.value = item.copy(isConverting = true, progress = 0.05f, progressMessage = "Preparing conversion...")
                }

                val ctx = getApplication<android.app.Application>()
                val outputName = item.customFilename.ifBlank { "${item.fileName.substringBeforeLast('.')}_converted.xlsx" }
                val outFile = File(ctx.cacheDir, outputName)

                val resultFile = PdfExcelConverterEngine.convertPdfToExcel(
                    context = ctx,
                    pdfUri = item.uri,
                    outputFile = outFile,
                    selectedPages = item.selectedPages,
                    organization = item.worksheetOrganization
                ) { progress, message ->
                    viewModelScope.launch(Dispatchers.Main) {
                        _pdfToExcelItem.value = _pdfToExcelItem.value?.copy(
                            progress = progress,
                            progressMessage = message
                        )
                    }
                }

                withContext(Dispatchers.Main) {
                    _pdfToExcelItem.value = _pdfToExcelItem.value?.copy(
                        isConverting = false,
                        progress = 1.0f,
                        progressMessage = "Conversion complete!",
                        outputExcelFile = resultFile
                    )
                }
            } catch (e: CancellationException) {
                RewardedAdManager.releaseReservation(reservationId)
                withContext(Dispatchers.Main) {
                    _pdfToExcelItem.value = item.copy(
                        isConverting = false,
                        progress = 0f,
                        progressMessage = "Conversion cancelled."
                    )
                }
            } catch (e: Exception) {
                RewardedAdManager.releaseReservation(reservationId)
                Log.e("PdfToolViewModel", "PDF to Excel conversion failed", e)
                withContext(Dispatchers.Main) {
                    _pdfToExcelItem.value = item.copy(
                        isConverting = false,
                        progress = 0f,
                        progressMessage = "Error: ${e.localizedMessage ?: "Unknown error"}"
                    )
                }
            }
        }
    }

    // OCR PDF State
    private val _ocrPdfItem = MutableStateFlow<OcrPdfItem?>(null)
    val ocrPdfItem: StateFlow<OcrPdfItem?> = _ocrPdfItem.asStateFlow()

    fun clearOcrPdfSelection() {
        _ocrPdfItem.value = null
    }

    fun selectDocumentForOcrPdf(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                PDFBoxResourceLoader.init(getApplication())
                val ctx = getApplication<android.app.Application>()
                val inputStream = ctx.contentResolver.openInputStream(uri) ?: return@launch
                val document = com.tom_roush.pdfbox.pdmodel.PDDocument.load(inputStream)
                val pageCount = document.numberOfPages
                val meta = FileUtils.getFileMeta(ctx, uri)
                val fileName = meta.name
                val fileSize = meta.sizeBytes
                document.close()
                inputStream.close()

                val allPages = (0 until pageCount).toList()
                withContext(Dispatchers.Main) {
                    _ocrPdfItem.value = OcrPdfItem(
                        uri = uri,
                        fileName = fileName,
                        fileSize = fileSize,
                        pageCount = pageCount,
                        selectedPages = allPages,
                        customFilename = "${fileName.substringBeforeLast('.')}_searchable.pdf"
                    )
                }
            } catch (e: Exception) {
                Log.e("PdfToolViewModel", "Failed to load PDF for OCR", e)
            }
        }
    }

    fun setOcrPdfForceOcr(force: Boolean) {
        _ocrPdfItem.value = _ocrPdfItem.value?.copy(forceOcr = force)
    }

    fun setOcrPdfLanguage(lang: String) {
        _ocrPdfItem.value = _ocrPdfItem.value?.copy(selectedLanguage = lang)
    }

    fun setOcrPdfCustomFilename(name: String) {
        _ocrPdfItem.value = _ocrPdfItem.value?.copy(customFilename = name)
    }

    fun convertPdfToSearchablePdf() {
        val item = _ocrPdfItem.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val reservationId = RewardedAdManager.reserveCredit()
            if (reservationId == null) {
                withContext(Dispatchers.Main) {
                    _ocrPdfItem.value = item.copy(
                        isConverting = false,
                        progress = 0f,
                        progressMessage = "Your rewarded uses have been exhausted. Watch an advertisement to unlock 5 more tool uses."
                    )
                }
                return@launch
            }

            try {
                withContext(Dispatchers.Main) {
                    _ocrPdfItem.value = item.copy(isConverting = true, progress = 0.05f, progressMessage = "Preparing OCR engine...")
                }

                val ctx = getApplication<android.app.Application>()
                val outputName = item.customFilename.ifBlank { "${item.fileName.substringBeforeLast('.')}_searchable.pdf" }
                val outFile = File(ctx.cacheDir, outputName)

                val (resultFile, summary) = OcrPdfEngine.convertToSearchablePdf(
                    context = ctx,
                    pdfUri = item.uri,
                    outputFile = outFile,
                    forceOcr = item.forceOcr,
                    selectedLanguage = item.selectedLanguage
                ) { progress, message ->
                    viewModelScope.launch(Dispatchers.Main) {
                        _ocrPdfItem.value = _ocrPdfItem.value?.copy(
                            progress = progress,
                            progressMessage = message
                        )
                    }
                }

                withContext(Dispatchers.Main) {
                    _ocrPdfItem.value = _ocrPdfItem.value?.copy(
                        isConverting = false,
                        progress = 1.0f,
                        progressMessage = "Searchable PDF created!",
                        outputPdfFile = resultFile,
                        recognizedTextSummary = summary
                    )
                }
            } catch (e: CancellationException) {
                RewardedAdManager.releaseReservation(reservationId)
                withContext(Dispatchers.Main) {
                    _ocrPdfItem.value = item.copy(
                        isConverting = false,
                        progress = 0f,
                        progressMessage = "OCR conversion cancelled."
                    )
                }
            } catch (e: Exception) {
                RewardedAdManager.releaseReservation(reservationId)
                Log.e("PdfToolViewModel", "OCR conversion failed", e)
                withContext(Dispatchers.Main) {
                    _ocrPdfItem.value = item.copy(
                        isConverting = false,
                        progress = 0f,
                        progressMessage = "Error: ${e.localizedMessage ?: "Unknown error"}"
                    )
                }
            }
        }
    }

    // Add Page Numbers State
    private val _addPageNumbersItem = MutableStateFlow<AddPageNumbersItem?>(null)
    val addPageNumbersItem: StateFlow<AddPageNumbersItem?> = _addPageNumbersItem.asStateFlow()

    fun clearAddPageNumbersSelection() {
        _addPageNumbersItem.value = null
    }

    fun selectDocumentForAddPageNumbers(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                PDFBoxResourceLoader.init(getApplication())
                val ctx = getApplication<android.app.Application>()
                val inputStream = ctx.contentResolver.openInputStream(uri) ?: return@launch
                val document = com.tom_roush.pdfbox.pdmodel.PDDocument.load(inputStream)
                val pageCount = document.numberOfPages
                val meta = FileUtils.getFileMeta(ctx, uri)
                val fileName = meta.name
                val fileSize = meta.sizeBytes
                document.close()
                inputStream.close()

                withContext(Dispatchers.Main) {
                    _addPageNumbersItem.value = AddPageNumbersItem(
                        uri = uri,
                        fileName = fileName,
                        fileSize = fileSize,
                        pageCount = pageCount,
                        settings = PageNumberSettings(
                            customFilename = "${fileName.substringBeforeLast('.')}_numbered.pdf"
                        )
                    )
                }
            } catch (e: Exception) {
                Log.e("PdfToolViewModel", "Failed to load PDF for page numbers", e)
            }
        }
    }

    fun updatePageNumberSettings(settings: PageNumberSettings) {
        _addPageNumbersItem.value = _addPageNumbersItem.value?.copy(settings = settings)
    }

    fun convertPdfWithPageNumbers() {
        val item = _addPageNumbersItem.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val reservationId = RewardedAdManager.reserveCredit()
            if (reservationId == null) {
                withContext(Dispatchers.Main) {
                    _addPageNumbersItem.value = item.copy(
                        isConverting = false,
                        progress = 0f,
                        progressMessage = "Your rewarded uses have been exhausted. Watch an advertisement to unlock 5 more tool uses."
                    )
                }
                return@launch
            }

            try {
                withContext(Dispatchers.Main) {
                    _addPageNumbersItem.value = item.copy(isConverting = true, progress = 0.05f, progressMessage = "Preparing page numbering...")
                }

                val ctx = getApplication<android.app.Application>()
                val outputName = item.settings.customFilename.ifBlank { "${item.fileName.substringBeforeLast('.')}_numbered.pdf" }
                val outFile = File(ctx.cacheDir, outputName)

                val resultFile = AddPageNumbersEngine.addPageNumbers(
                    context = ctx,
                    pdfUri = item.uri,
                    outputFile = outFile,
                    settings = item.settings
                ) { progress, message ->
                    viewModelScope.launch(Dispatchers.Main) {
                        _addPageNumbersItem.value = _addPageNumbersItem.value?.copy(
                            progress = progress,
                            progressMessage = message
                        )
                    }
                }

                withContext(Dispatchers.Main) {
                    _addPageNumbersItem.value = _addPageNumbersItem.value?.copy(
                        isConverting = false,
                        progress = 1.0f,
                        progressMessage = "Page numbers added successfully!",
                        outputPdfFile = resultFile
                    )
                }
            } catch (e: CancellationException) {
                RewardedAdManager.releaseReservation(reservationId)
                withContext(Dispatchers.Main) {
                    _addPageNumbersItem.value = item.copy(
                        isConverting = false,
                        progress = 0f,
                        progressMessage = "Page numbering cancelled."
                    )
                }
            } catch (e: Exception) {
                RewardedAdManager.releaseReservation(reservationId)
                Log.e("PdfToolViewModel", "Page numbering failed", e)
                withContext(Dispatchers.Main) {
                    _addPageNumbersItem.value = item.copy(
                        isConverting = false,
                        progress = 0f,
                        progressMessage = "Error: ${e.localizedMessage ?: "Unknown error"}"
                    )
                }
            }
        }
    }
}


