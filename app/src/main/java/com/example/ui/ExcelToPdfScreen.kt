package com.example.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.ViewWeek
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ExcelConversionSettings
import com.example.model.ExcelMarginOption
import com.example.model.ExcelPageNumberPosition
import com.example.model.ExcelPageOrientation
import com.example.model.ShareSourceOrigin
import com.example.model.ExcelPageScaling
import com.example.model.ExcelPageSize
import com.example.model.ExcelWorkbookInfo
import com.example.ui.theme.appTokens
import com.example.util.FileUtils
import com.example.viewmodel.PdfToolViewModel

private val ExcelGreen = Color(0xFF10B981)
private val ExcelGreenDark = Color(0xFF047857)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExcelToPdfScreen(
    viewModel: PdfToolViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val tokens = MaterialTheme.appTokens

    val workbookInfo by viewModel.excelWorkbookInfo.collectAsState()
    val settings by viewModel.excelConversionSettings.collectAsState()
    val convertedPdf by viewModel.excelConvertedPdf.collectAsState()
    val previewBitmap by viewModel.excelPreviewBitmap.collectAsState()

    var showInfoDialog by remember { mutableStateOf(false) }

    // Android Document Picker for XLSX, XLS, CSV
    val excelFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.selectExcelDocument(uri)
        }
    }

    // Save As Picker for converted PDF
    val saveAsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { destUri ->
        if (destUri != null && convertedPdf != null) {
            try {
                context.contentResolver.openOutputStream(destUri)?.use { out ->
                    convertedPdf!!.inputStream().use { input -> input.copyTo(out) }
                }
                Toast.makeText(context, "Saved PDF successfully!", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, "Failed to save PDF: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    BackHandler {
        viewModel.clearExcelSelection()
        viewModel.navigateBack()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Excel to PDF",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                color = tokens.textPrimary
                            )
                        )
                        Text(
                            text = "XLSX · XLS · CSV Spreadsheets",
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = tokens.textMuted
                            )
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            viewModel.clearExcelSelection()
                            viewModel.navigateBack()
                        },
                        modifier = Modifier.testTag("nav_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = tokens.textPrimary
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { showInfoDialog = true }) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = "Information",
                            tint = tokens.textPrimary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = tokens.background
                )
            )
        },
        containerColor = tokens.background,
        modifier = modifier
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (workbookInfo == null) {
                // =============================================================
                // 1. EMPTY STATE / FILE PICKER HERO
                // =============================================================
                item {
                    UploadSpreadsheetHero(
                        onSelectFile = {
                            excelFilePicker.launch(
                                arrayOf(
                                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                    "application/vnd.ms-excel",
                                    "text/comma-separated-values",
                                    "text/csv",
                                    "application/csv",
                                    "*/*"
                                )
                            )
                        }
                    )
                }

                item {
                    SupportedFormatsCard()
                }

                item {
                    ConversionFeaturesCard()
                }
            } else {
                // =============================================================
                // 2. ACTIVE WORKBOOK WORKSPACE
                // =============================================================
                val info = workbookInfo!!

                // A. Workbook Header Card
                item {
                    SelectedWorkbookCard(
                        info = info,
                        onChangeFile = {
                            excelFilePicker.launch(
                                arrayOf(
                                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                    "application/vnd.ms-excel",
                                    "text/comma-separated-values",
                                    "text/csv",
                                    "application/csv",
                                    "*/*"
                                )
                            )
                        }
                    )
                }

                // B. Sheet Selection Card
                item {
                    SheetSelectionCard(
                        info = info,
                        selectedSheets = settings.selectedSheets,
                        onToggleSheet = { viewModel.toggleExcelSheetSelection(it) },
                        onSelectAll = { viewModel.setAllExcelSheetsSelected(it) }
                    )
                }

                // C. Page Setup & Orientation Card
                item {
                    PageSetupCard(
                        settings = settings,
                        onUpdateSettings = { viewModel.updateExcelSettings(it) }
                    )
                }

                // D. Scaling & Margins Card
                item {
                    ScalingAndMarginsCard(
                        settings = settings,
                        onUpdateSettings = { viewModel.updateExcelSettings(it) }
                    )
                }

                // E. Formatting, Headings & Page Numbers Card
                item {
                    FormattingOptionsCard(
                        settings = settings,
                        onUpdateSettings = { viewModel.updateExcelSettings(it) }
                    )
                }

                // F. Custom Filename Card
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
                        shape = RoundedCornerShape(14.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, tokens.border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = "Output PDF Filename",
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = tokens.textPrimary
                                )
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedTextField(
                                value = settings.customFilename,
                                onValueChange = { viewModel.updateExcelSettings(settings.copy(customFilename = it)) },
                                singleLine = true,
                                trailingIcon = {
                                    Text(".pdf", color = tokens.textMuted, modifier = Modifier.padding(end = 12.dp))
                                },
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = ExcelGreen,
                                    unfocusedBorderColor = tokens.border,
                                    focusedTextColor = tokens.textPrimary,
                                    unfocusedTextColor = tokens.textPrimary,
                                    focusedContainerColor = tokens.surfaceVariant,
                                    unfocusedContainerColor = tokens.surfaceVariant
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("excel_custom_filename_input")
                            )
                        }
                    }
                }

                // G. Convert Button
                item {
                    Button(
                        onClick = { viewModel.convertExcelToPdf() },
                        enabled = settings.selectedSheets.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ExcelGreen,
                            contentColor = Color.White,
                            disabledContainerColor = Color(0xFF1E293B),
                            disabledContentColor = Color(0xFF64748B)
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("convert_excel_to_pdf_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.PictureAsPdf,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (settings.selectedSheets.isEmpty()) "Select at least 1 sheet" else "Convert to PDF",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                }

                // H. Converted PDF Quick Actions Card (if converted)
                if (convertedPdf != null && convertedPdf!!.exists()) {
                    item {
                        ConvertedPdfResultCard(
                            file = convertedPdf!!,
                            previewBitmap = previewBitmap,
                            onOpen = {
                                try {
                                    val intent = FileUtils.getViewIntent(context, convertedPdf!!, "application/pdf")
                                    context.startActivity(intent)
                                } catch (_: Exception) {
                                    Toast.makeText(context, "No app found to open PDF.", Toast.LENGTH_SHORT).show()
                                }
                            },
                            onShare = {
                                try {
                                    val intent = FileUtils.getShareIntent(context, convertedPdf!!, "application/pdf")
                                    context.startActivity(intent)
                                } catch (_: Exception) {
                                    Toast.makeText(context, "Unable to share file.", Toast.LENGTH_SHORT).show()
                                }
                            },
                            onSaveAs = {
                                saveAsLauncher.launch(convertedPdf!!.name)
                            },
                            onSaveDownloads = {
                                val savedUri = FileUtils.saveToDownloads(
                                    context,
                                    convertedPdf!!,
                                    "application/pdf",
                                    convertedPdf!!.name
                                )
                                if (savedUri != null) {
                                    Toast.makeText(context, "Saved to Downloads/PDFTool!", Toast.LENGTH_LONG).show()
                                } else {
                                    Toast.makeText(context, "Failed to save to Downloads.", Toast.LENGTH_SHORT).show()
                                }
                            },
                            onShareToTool = {
                                viewModel.openShareToToolForFiles(
                                    files = listOf(convertedPdf!!),
                                    displayNameOverride = convertedPdf!!.name,
                                    origin = ShareSourceOrigin.EXCEL_RESULT_CARD
                                )
                            },
                            onFinish = {
                                viewModel.clearExcelSelection()
                                viewModel.navigateBack()
                            }
                        )
                    }
                }
            }

            // Bottom spacing
            item {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    // Educational Info Dialog
    if (showInfoDialog) {
        AlertDialog(
            onDismissRequest = { showInfoDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.TableChart,
                        contentDescription = null,
                        tint = ExcelGreen,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Excel to PDF Engine", color = tokens.textPrimary, fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "• Genuine Vector PDF: Cell values, fonts, styles, and table borders are drawn as scalable vector elements with selectable text — never blurry full-page screenshots.",
                        style = MaterialTheme.typography.bodyMedium.copy(color = tokens.textSecondary)
                    )
                    Text(
                        text = "• Multi-Sheet Conversion: Choose any combination of sheets to include, or merge all worksheets into a unified multi-page document.",
                        style = MaterialTheme.typography.bodyMedium.copy(color = tokens.textSecondary)
                    )
                    Text(
                        text = "• Auto-Orientation: The converter automatically calculates column span and switches wide sheets to Landscape for optimal readability.",
                        style = MaterialTheme.typography.bodyMedium.copy(color = tokens.textSecondary)
                    )
                    Text(
                        text = "• Complete Format Support: Handles Microsoft Excel OpenXML (.xlsx), legacy BIFF8 (.xls), and CSV (.csv) spreadsheets seamlessly.",
                        style = MaterialTheme.typography.bodyMedium.copy(color = tokens.textSecondary)
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { showInfoDialog = false },
                    colors = ButtonDefaults.buttonColors(containerColor = ExcelGreen)
                ) {
                    Text("Got it")
                }
            },
            containerColor = tokens.surfaceVariant
        )
    }
}

// =============================================================================
// SUB-COMPONENTS
// =============================================================================

@Composable
private fun UploadSpreadsheetHero(
    onSelectFile: () -> Unit
) {
    val tokens = MaterialTheme.appTokens
    Card(
        colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
        shape = RoundedCornerShape(16.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, tokens.border),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelectFile)
            .testTag("select_excel_file_hero")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(68.dp)
                    .clip(CircleShape)
                    .background(ExcelGreen.copy(alpha = 0.15f))
                    .border(1.5.dp, ExcelGreen.copy(alpha = 0.4f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.TableChart,
                    contentDescription = null,
                    tint = ExcelGreen,
                    modifier = Modifier.size(34.dp)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Select Spreadsheet File",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    color = tokens.textPrimary
                )
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "Tap to choose an XLSX, XLS, or CSV file from device storage or Google Drive",
                style = MaterialTheme.typography.bodySmall.copy(
                    color = tokens.textSecondary,
                    textAlign = TextAlign.Center
                ),
                modifier = Modifier.padding(horizontal = 16.dp)
            )

            Spacer(modifier = Modifier.height(18.dp))

            Button(
                onClick = onSelectFile,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ExcelGreen,
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.testTag("select_excel_file_button")
            ) {
                Icon(
                    imageVector = Icons.Default.UploadFile,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Browse Documents", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun SupportedFormatsCard() {
    val tokens = MaterialTheme.appTokens
    Card(
        colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
        shape = RoundedCornerShape(14.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, tokens.border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Supported Input Formats",
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.Bold,
                    color = tokens.textPrimary
                )
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FormatBadge(name = "XLSX", desc = "Excel 2007+", color = Color(0xFF10B981), modifier = Modifier.weight(1f))
                FormatBadge(name = "XLS", desc = "Excel 97–2003", color = Color(0xFF0284C7), modifier = Modifier.weight(1f))
                FormatBadge(name = "CSV", desc = "Delimited Data", color = Color(0xFFF59E0B), modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun FormatBadge(
    name: String,
    desc: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    val tokens = MaterialTheme.appTokens
    Surface(
        color = color.copy(alpha = 0.12f),
        shape = RoundedCornerShape(10.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, color.copy(alpha = 0.3f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = name,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.Bold,
                    color = color
                )
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = desc,
                style = MaterialTheme.typography.labelSmall.copy(
                    color = tokens.textSecondary,
                    fontSize = 11.sp
                )
            )
        }
    }
}

@Composable
private fun ConversionFeaturesCard() {
    val tokens = MaterialTheme.appTokens
    Card(
        colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
        shape = RoundedCornerShape(14.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, tokens.border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Conversion Capabilities",
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.Bold,
                    color = tokens.textPrimary
                )
            )

            FeatureBullet(
                icon = Icons.Default.CheckCircle,
                title = "Vector Sharpness",
                desc = "Pure vector text and lines that remain crisp at any zoom level."
            )
            FeatureBullet(
                icon = Icons.Default.CheckCircle,
                title = "Smart Page Scaling",
                desc = "Fit all columns across one page, fit full sheet, or preserve 100% proportions."
            )
            FeatureBullet(
                icon = Icons.Default.CheckCircle,
                title = "Format Preservation",
                desc = "Maintains cell background colors, bold/italic fonts, alignments, and borders."
            )
            FeatureBullet(
                icon = Icons.Default.CheckCircle,
                title = "Multi-Sheet & Formulas",
                desc = "Evaluates formula values and converts multiple sheets with individual toggles."
            )
        }
    }
}

@Composable
private fun FeatureBullet(
    icon: ImageVector,
    title: String,
    desc: String
) {
    val tokens = MaterialTheme.appTokens
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = ExcelGreen,
            modifier = Modifier
                .size(16.dp)
                .padding(top = 2.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column {
            Text(
                text = title,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.textPrimary
                )
            )
            Text(
                text = desc,
                style = MaterialTheme.typography.labelSmall.copy(
                    color = tokens.textSecondary
                )
            )
        }
    }
}

@Composable
private fun SelectedWorkbookCard(
    info: ExcelWorkbookInfo,
    onChangeFile: () -> Unit
) {
    val tokens = MaterialTheme.appTokens
    Card(
        colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
        shape = RoundedCornerShape(14.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, tokens.border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(ExcelGreen.copy(alpha = 0.15f))
                    .border(1.dp, ExcelGreen.copy(alpha = 0.4f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.TableChart,
                    contentDescription = null,
                    tint = ExcelGreen,
                    modifier = Modifier.size(24.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = info.name,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.Bold,
                        color = tokens.textPrimary
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        color = ExcelGreen.copy(alpha = 0.2f),
                        shape = RoundedCornerShape(4.dp)
                    ) {
                        Text(
                            text = info.format.uppercase(),
                            color = ExcelGreen,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${FileUtils.formatFileSize(info.sizeBytes)} • ${info.sheets.size} sheet(s)",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = tokens.textSecondary
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            OutlinedButton(
                onClick = onChangeFile,
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = tokens.textPrimary),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                modifier = Modifier.testTag("change_excel_file_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("Change", fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun SheetSelectionCard(
    info: ExcelWorkbookInfo,
    selectedSheets: Set<Int>,
    onToggleSheet: (Int) -> Unit,
    onSelectAll: (Boolean) -> Unit
) {
    val tokens = MaterialTheme.appTokens
    Card(
        colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
        shape = RoundedCornerShape(14.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, tokens.border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "Worksheet Selection",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            color = tokens.textPrimary
                        )
                    )
                    Text(
                        text = "${selectedSheets.size} of ${info.sheets.size} included",
                        style = MaterialTheme.typography.labelSmall.copy(color = tokens.textSecondary)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(
                        onClick = { onSelectAll(true) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text("Select All", color = ExcelGreen, fontSize = 12.sp)
                    }
                    TextButton(
                        onClick = { onSelectAll(false) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text("Reset", color = tokens.textSecondary, fontSize = 12.sp)
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                info.sheets.forEach { sheet ->
                    val isChecked = selectedSheets.contains(sheet.sheetIndex)
                    Surface(
                        color = if (isChecked) tokens.surfaceVariant else tokens.surface,
                        shape = RoundedCornerShape(8.dp),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            if (isChecked) ExcelGreen.copy(alpha = 0.5f) else tokens.border
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onToggleSheet(sheet.sheetIndex) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = isChecked,
                                onCheckedChange = { onToggleSheet(sheet.sheetIndex) },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = ExcelGreen,
                                    uncheckedColor = tokens.textMuted
                                ),
                                modifier = Modifier.size(24.dp)
                            )

                            Spacer(modifier = Modifier.width(10.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = sheet.name,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isChecked) tokens.textPrimary else tokens.textSecondary
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (sheet.rowCount > 0) "${sheet.rowCount} rows × ${sheet.colCount} cols" else "Worksheet ${sheet.sheetIndex + 1}",
                                    style = MaterialTheme.typography.labelSmall.copy(color = tokens.textMuted)
                                )
                            }
                        }
                    }
                }
            }

            if (selectedSheets.isEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "⚠️ Please select at least one worksheet.",
                    color = Color(0xFFEF4444),
                    fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
private fun PageSetupCard(
    settings: ExcelConversionSettings,
    onUpdateSettings: (ExcelConversionSettings) -> Unit
) {
    val tokens = MaterialTheme.appTokens
    Card(
        colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
        shape = RoundedCornerShape(14.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, tokens.border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Page Setup & Orientation",
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.Bold,
                    color = tokens.textPrimary
                )
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Orientation Option
            Text(
                text = "Orientation",
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.textSecondary
                )
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ExcelPageOrientation.values().forEach { orient ->
                    val isSelected = settings.orientation == orient
                    FilterChip(
                        selected = isSelected,
                        onClick = { onUpdateSettings(settings.copy(orientation = orient)) },
                        label = {
                            Text(
                                text = orient.label.substringBefore(" "),
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                            )
                        },
                        leadingIcon = if (isSelected) {
                            { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp)) }
                        } else null,
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ExcelGreen,
                            selectedLabelColor = Color.White,
                            containerColor = tokens.surfaceVariant,
                            labelColor = tokens.textSecondary
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = isSelected,
                            borderColor = tokens.border,
                            selectedBorderColor = ExcelGreen
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Page Size Option
            Text(
                text = "Paper Size",
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.textSecondary
                )
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ExcelPageSize.values().forEach { pSize ->
                    val isSelected = settings.pageSize == pSize
                    FilterChip(
                        selected = isSelected,
                        onClick = { onUpdateSettings(settings.copy(pageSize = pSize)) },
                        label = {
                            Text(
                                text = pSize.name,
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = tokens.primary,
                            selectedLabelColor = tokens.onPrimary,
                            containerColor = tokens.surfaceVariant,
                            labelColor = tokens.textSecondary
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = isSelected,
                            borderColor = tokens.border,
                            selectedBorderColor = tokens.primary
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun ScalingAndMarginsCard(
    settings: ExcelConversionSettings,
    onUpdateSettings: (ExcelConversionSettings) -> Unit
) {
    val tokens = MaterialTheme.appTokens
    Card(
        colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
        shape = RoundedCornerShape(14.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, tokens.border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Page Scaling & Margins",
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.Bold,
                    color = tokens.textPrimary
                )
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Scaling Option
            Text(
                text = "Scaling Mode",
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.textSecondary
                )
            )
            Spacer(modifier = Modifier.height(8.dp))

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ExcelPageScaling.values().forEach { scaleMode ->
                    val isSelected = settings.scaling == scaleMode
                    Surface(
                        color = if (isSelected) tokens.surfaceVariant else tokens.surface,
                        shape = RoundedCornerShape(8.dp),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            if (isSelected) ExcelGreen else tokens.border
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onUpdateSettings(settings.copy(scaling = scaleMode)) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .border(
                                        2.dp,
                                        if (isSelected) ExcelGreen else Color(0xFF64748B),
                                        CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isSelected) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(ExcelGreen)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(10.dp))

                            Column {
                                Text(
                                    text = scaleMode.label,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isSelected) tokens.textPrimary else tokens.textSecondary
                                    )
                                )
                                Text(
                                    text = scaleMode.description,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = tokens.textSecondary,
                                        fontSize = 11.sp
                                    )
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Margins Option
            Text(
                text = "Page Margins",
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.textSecondary
                )
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ExcelMarginOption.values().forEach { margin ->
                    val isSelected = settings.marginOption == margin
                    FilterChip(
                        selected = isSelected,
                        onClick = { onUpdateSettings(settings.copy(marginOption = margin)) },
                        label = {
                            Text(
                                text = "${margin.label} (${margin.leftPt.toInt()}pt)",
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = tokens.primary,
                            selectedLabelColor = tokens.onPrimary,
                            containerColor = tokens.surfaceVariant,
                            labelColor = tokens.textSecondary
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = isSelected,
                            borderColor = tokens.border,
                            selectedBorderColor = tokens.primary
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun FormattingOptionsCard(
    settings: ExcelConversionSettings,
    onUpdateSettings: (ExcelConversionSettings) -> Unit
) {
    val tokens = MaterialTheme.appTokens
    Card(
        colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
        shape = RoundedCornerShape(14.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, tokens.border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Formatting, Headings & Page Numbers",
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.Bold,
                    color = tokens.textPrimary
                )
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Gridlines Switch
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Include Cell Gridlines",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            color = tokens.textPrimary
                        )
                    )
                    Text(
                        text = "Draw clean grid borders around data cells",
                        style = MaterialTheme.typography.labelSmall.copy(color = tokens.textSecondary)
                    )
                }
                Switch(
                    checked = settings.includeGridlines,
                    onCheckedChange = { onUpdateSettings(settings.copy(includeGridlines = it)) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = ExcelGreen
                    )
                )
            }

            HorizontalDivider(color = tokens.border, modifier = Modifier.padding(vertical = 10.dp))

            // Headings Switch
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Row & Column Headings",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            color = tokens.textPrimary
                        )
                    )
                    Text(
                        text = "Print header letters (A, B, C...) and row numbers (1, 2, 3...)",
                        style = MaterialTheme.typography.labelSmall.copy(color = tokens.textSecondary)
                    )
                }
                Switch(
                    checked = settings.includeHeadings,
                    onCheckedChange = { onUpdateSettings(settings.copy(includeHeadings = it)) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = ExcelGreen
                    )
                )
            }

            HorizontalDivider(color = tokens.border, modifier = Modifier.padding(vertical = 10.dp))

            // Repeat Header Rows Switch
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Repeat Header Rows",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            color = tokens.textPrimary
                        )
                    )
                    Text(
                        text = "Repeat row 1 across subsequent pages when table breaks",
                        style = MaterialTheme.typography.labelSmall.copy(color = tokens.textSecondary)
                    )
                }
                Switch(
                    checked = settings.repeatHeaderRows,
                    onCheckedChange = { onUpdateSettings(settings.copy(repeatHeaderRows = it)) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = ExcelGreen
                    )
                )
            }

            HorizontalDivider(color = tokens.border, modifier = Modifier.padding(vertical = 10.dp))

            // Page Number Position
            Text(
                text = "Page Numbering",
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.textSecondary
                )
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ExcelPageNumberPosition.values().forEach { pos ->
                    val isSelected = settings.pageNumberPosition == pos
                    FilterChip(
                        selected = isSelected,
                        onClick = { onUpdateSettings(settings.copy(pageNumberPosition = pos)) },
                        label = {
                            Text(
                                text = pos.label,
                                fontSize = 11.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = tokens.primary,
                            selectedLabelColor = tokens.onPrimary,
                            containerColor = tokens.surfaceVariant,
                            labelColor = tokens.textSecondary
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = isSelected,
                            borderColor = tokens.border,
                            selectedBorderColor = tokens.primary
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun ConvertedPdfResultCard(
    file: java.io.File,
    previewBitmap: android.graphics.Bitmap?,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onSaveAs: () -> Unit,
    onSaveDownloads: () -> Unit,
    onShareToTool: () -> Unit,
    onFinish: () -> Unit
) {
    val tokens = MaterialTheme.appTokens
    Card(
        colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
        shape = RoundedCornerShape(14.dp),
        border = androidx.compose.foundation.BorderStroke(1.5.dp, ExcelGreen),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(ExcelGreen.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = ExcelGreen,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "PDF Converted Successfully!",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            color = tokens.textPrimary
                        )
                    )
                    Text(
                        text = "${file.name} • ${FileUtils.formatFileSize(file.length())}",
                        style = MaterialTheme.typography.labelSmall.copy(color = tokens.textSecondary)
                    )
                }
            }

            // PDF First Page Preview Thumbnail if available
            if (previewBitmap != null) {
                Spacer(modifier = Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.White)
                        .border(1.dp, Color(0xFF334155), RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        bitmap = previewBitmap.asImageBitmap(),
                        contentDescription = "PDF Page Preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 1. Primary Action: Share to Tool
            Button(
                onClick = onShareToTool,
                colors = ButtonDefaults.buttonColors(
                    containerColor = tokens.primary,
                    contentColor = tokens.onPrimary
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("excel_result_share_to_tool_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Share to Tool", fontWeight = FontWeight.Bold)
            }

            Spacer(modifier = Modifier.height(8.dp))

            // 2. Download & Save As
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onSaveDownloads,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("excel_result_save_downloads_button")
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Download")
                }

                OutlinedButton(
                    onClick = onSaveAs,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("excel_result_save_as_button")
                ) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Save As")
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Open & External Share
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onOpen,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("excel_result_open_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Open", fontWeight = FontWeight.SemiBold)
                }

                OutlinedButton(
                    onClick = onShare,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("excel_result_share_button")
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Share", fontWeight = FontWeight.SemiBold)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // 3. Finish
            OutlinedButton(
                onClick = onFinish,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("excel_result_finish_button")
            ) {
                Text("Finish", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
