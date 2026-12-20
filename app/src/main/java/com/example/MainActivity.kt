package com.example

import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.AppTheme
import com.example.model.AvifErrorAction
import com.example.model.Screen
import com.example.ui.AddPageNumbersScreen
import com.example.ui.AvifToPdfScreen
import com.example.ui.DocumentCropScreen
import com.example.ui.DocumentEnhanceScreen
import com.example.ui.DocumentScannerCameraScreen
import com.example.ui.DocumentScannerManagerScreen
import com.example.ui.ExcelToPdfScreen
import com.example.ui.HyperlinkToolScreen
import com.example.ui.ImageCompressionScreen
import com.example.ui.ImageConverterScreen
import com.example.ui.ImageToPdfScreen
import com.example.ui.MainScreen
import com.example.ui.MergePdfScreen
import com.example.ui.OcrPdfScreen
import com.example.ui.PdfCompressionScreen
import com.example.ui.PdfEditorScreen
import com.example.ui.PdfOrganizeScreen
import com.example.ui.PdfProtectScreen
import com.example.ui.PdfSignScreen
import com.example.ui.PdfToExcelScreen
import com.example.ui.PdfToImagesScreen
import com.example.ui.PdfUnlockScreen
import com.example.ui.ShareToToolScreen
import com.example.ui.WatermarkPdfScreen
import com.example.ui.WordConverterScreen
import com.example.ui.components.OperationProgressDialog
import com.example.ui.components.OperationResultDialog
import com.example.ui.theme.MyApplicationTheme
import com.example.viewmodel.PdfToolViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: PdfToolViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val initialTheme = viewModel.appTheme.value
        applySystemBarStyle(initialTheme)

        // Hand off directly from Android 12+ system splash into the first Compose frame with zero extra wait.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            splashScreen.setOnExitAnimationListener { splashScreenView ->
                splashScreenView.remove()
            }
        }

        setContent {
            val currentTheme by viewModel.appTheme.collectAsStateWithLifecycle()
            var lastAppliedTheme by remember { mutableStateOf(initialTheme) }

            LaunchedEffect(currentTheme) {
                if (currentTheme != lastAppliedTheme) {
                    applySystemBarStyle(currentTheme)
                    lastAppliedTheme = currentTheme
                }
            }

            // Defer non-essential SDK, auth, reward sync, and cache cleanup until after the first frame draws.
            LaunchedEffect(Unit) {
                withFrameNanos { }
                viewModel.onFirstFrameRendered()
            }

            MyApplicationTheme(appTheme = currentTheme) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    PdfToolApp(viewModel = viewModel)
                }
            }
        }
    }

    private fun applySystemBarStyle(theme: AppTheme) {
        if (theme != AppTheme.LIGHT_PROFESSIONAL) {
            enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
                navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
            )
        } else {
            enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.light(
                    AndroidColor.TRANSPARENT,
                    AndroidColor.TRANSPARENT
                ),
                navigationBarStyle = SystemBarStyle.light(
                    AndroidColor.TRANSPARENT,
                    AndroidColor.TRANSPARENT
                )
            )
        }
    }
}

@Composable
fun PdfToolApp(viewModel: PdfToolViewModel) {
    val currentScreen by viewModel.currentScreen.collectAsStateWithLifecycle()
    val navigateToMain = remember(viewModel) { { viewModel.navigateTo(Screen.MAIN) } }

    BackHandler(enabled = currentScreen != Screen.MAIN && currentScreen != Screen.SPLASH) {
        viewModel.navigateBack()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        when (currentScreen) {
            Screen.SPLASH, Screen.MAIN -> MainScreen(viewModel = viewModel)
            Screen.IMAGE_TO_PDF -> ImageToPdfScreen(viewModel = viewModel)
            Screen.IMAGE_COMPRESSION -> ImageCompressionScreen(viewModel = viewModel)
            Screen.MERGE_PDF -> MergePdfScreen(viewModel = viewModel)
            Screen.HYPERLINK_TOOL -> HyperlinkToolScreen(viewModel = viewModel)
            Screen.DOCUMENT_SCANNER_CAMERA -> DocumentScannerCameraScreen(viewModel = viewModel)
            Screen.DOCUMENT_SCANNER_CROP -> DocumentCropScreen(viewModel = viewModel)
            Screen.DOCUMENT_SCANNER_EDIT -> DocumentEnhanceScreen(viewModel = viewModel)
            Screen.DOCUMENT_SCANNER_MANAGER -> DocumentScannerManagerScreen(viewModel = viewModel)
            Screen.PDF_COMPRESSION -> PdfCompressionScreen(viewModel = viewModel)
            Screen.PDF_PROTECT -> PdfProtectScreen(viewModel = viewModel)
            Screen.PDF_UNLOCK -> PdfUnlockScreen(viewModel = viewModel)
            Screen.PDF_EDITOR -> PdfEditorScreen(viewModel = viewModel)
            Screen.WORD_CONVERTER -> WordConverterScreen(viewModel = viewModel)
            Screen.PDF_SIGN -> PdfSignScreen(viewModel = viewModel)
            Screen.WATERMARK_PDF -> WatermarkPdfScreen(viewModel = viewModel)
            Screen.PDF_ORGANIZE -> PdfOrganizeScreen(viewModel = viewModel)
            Screen.EXCEL_TO_PDF -> ExcelToPdfScreen(viewModel = viewModel)
            Screen.PDF_TO_IMAGES -> PdfToImagesScreen(viewModel = viewModel)
            Screen.AVIF_TO_PDF -> AvifToPdfScreen(viewModel = viewModel)
            Screen.IMAGE_CONVERTER -> ImageConverterScreen(viewModel = viewModel)
            Screen.PDF_TO_EXCEL -> PdfToExcelScreen(viewModel = viewModel, onNavigateBack = navigateToMain)
            Screen.OCR_PDF -> OcrPdfScreen(viewModel = viewModel, onNavigateBack = navigateToMain)
            Screen.ADD_PAGE_NUMBERS -> AddPageNumbersScreen(viewModel = viewModel, onNavigateBack = navigateToMain)
            Screen.SHARE_TO_TOOL -> ShareToToolScreen(viewModel = viewModel)
        }

        GlobalOperationOverlays(viewModel = viewModel)
    }
}

@Composable
private fun GlobalOperationOverlays(viewModel: PdfToolViewModel) {
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    val operationResult by viewModel.operationResult.collectAsStateWithLifecycle()
    val errorMessage by viewModel.errorMessage.collectAsStateWithLifecycle()
    val avifDecodeError by viewModel.avifDecodeErrorPrompt.collectAsStateWithLifecycle()

    // Global Progress Dialog (yields cleanly while an interactive AVIF decode error decision is pending)
    if (avifDecodeError == null && progress.isRunning) {
        OperationProgressDialog(
            progress = progress,
            onCancel = { viewModel.cancelOperation() }
        )
    }

    // Interactive Per-Image AVIF Error Recovery Dialog (Skip or Cancel)
    avifDecodeError?.let { issue ->
        AlertDialog(
            onDismissRequest = { /* Require explicit Skip or Cancel */ },
            title = {
                Text(
                    text = "AVIF Image Problem (${issue.imageIndex}/${issue.totalImages})",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "Could not decode \"${issue.fileName}\".\n\nReason: ${issue.reason}\n\nWould you like to skip this image and continue, or cancel conversion?"
                )
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.resolveAvifDecodeError(AvifErrorAction.SKIP) },
                    modifier = Modifier.testTag("avif_error_skip_button")
                ) {
                    Text("Skip Image")
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { viewModel.resolveAvifDecodeError(AvifErrorAction.CANCEL) },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("avif_error_cancel_button")
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    // Global Result Dialog (collects completionDialogConfig only while a result is shown)
    if (operationResult != null) {
        val completionDialogConfig by viewModel.completionDialogConfig.collectAsStateWithLifecycle()
        OperationResultDialog(
            result = operationResult,
            onShareToTool = { res -> viewModel.openShareToToolFromOperationResult(res) },
            config = completionDialogConfig,
            onDismiss = { viewModel.dismissResult() }
        )
    }

    // Global Error Alert
    if (errorMessage != null) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissError() },
            title = { Text("Notice") },
            text = { Text(errorMessage!!) },
            confirmButton = {
                Button(onClick = { viewModel.dismissError() }) {
                    Text("OK")
                }
            }
        )
    }
}
