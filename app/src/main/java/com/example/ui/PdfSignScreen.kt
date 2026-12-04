package com.example.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.SavedSignature
import com.example.model.SignatureCreationMode
import com.example.model.SignatureItem
import com.example.model.TypedSignatureStyle
import com.example.ui.theme.AccentEmerald
import com.example.ui.theme.AccentIndigo
import com.example.ui.theme.appTokens
import com.example.util.FileUtils
import com.example.util.PdfSignUtils
import com.example.viewmodel.PdfToolViewModel
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfSignScreen(viewModel: PdfToolViewModel) {
    val context = LocalContext.current

    val sourceUri by viewModel.signSourceUri.collectAsState()
    val pdfName by viewModel.signPdfName.collectAsState()
    val pdfSize by viewModel.signPdfSizeBytes.collectAsState()
    val pageCount by viewModel.signPageCount.collectAsState()
    val currentPageIndex by viewModel.signCurrentPageIndex.collectAsState()
    val currentPageBitmap by viewModel.signCurrentPageBitmap.collectAsState()
    val signatures by viewModel.signSignatures.collectAsState()
    val selectedSigId by viewModel.signSelectedSignatureId.collectAsState()
    val isEncrypted by viewModel.signIsEncrypted.collectAsState()
    val savedSignatures by viewModel.signSavedSignatures.collectAsState()
    val customFilename by viewModel.signCustomFilename.collectAsState()

    var showPasswordDialog by remember { mutableStateOf(false) }
    var passwordInput by remember { mutableStateOf("") }

    var showDrawDialog by remember { mutableStateOf(false) }
    var showTypeDialog by remember { mutableStateOf(false) }
    var showImageImportDialog by remember { mutableStateOf(false) }
    var importedImageUri by remember { mutableStateOf<Uri?>(null) }
    var showSavedBottomSheet by remember { mutableStateOf(false) }
    var showSaveFilenameDialog by remember { mutableStateOf(false) }

    val pdfPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let { viewModel.loadPdfForSigning(it) }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            importedImageUri = uri
            showImageImportDialog = true
        }
    }

    if (isEncrypted && !showPasswordDialog) {
        showPasswordDialog = true
    }

    BackHandler {
        viewModel.clearSignDocument()
        viewModel.navigateBack()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "PDF Sign Studio",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        if (sourceUri != null && pdfName.isNotBlank()) {
                            Text(
                                text = "$pdfName (${FileUtils.formatFileSize(pdfSize)})",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else {
                            Text(
                                text = "Professional Digital Signature & Stamping",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            viewModel.clearSignDocument()
                            viewModel.navigateBack()
                        },
                        modifier = Modifier.testTag("pdf_sign_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (sourceUri != null) {
                        IconButton(
                            onClick = { pdfPickerLauncher.launch(arrayOf("application/pdf")) },
                            modifier = Modifier.testTag("pdf_sign_change_pdf_button")
                        ) {
                            Icon(Icons.Default.UploadFile, contentDescription = "Change PDF")
                        }

                        if (signatures.isNotEmpty()) {
                            IconButton(
                                onClick = { showSaveFilenameDialog = true },
                                modifier = Modifier.testTag("pdf_sign_save_action_button")
                            ) {
                                Icon(
                                    Icons.Default.Check,
                                    contentDescription = "Save Signed PDF",
                                    tint = AccentEmerald
                                )
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (sourceUri == null) {
                EmptySignState(
                    onSelectPdf = { pdfPickerLauncher.launch(arrayOf("application/pdf")) }
                )
            } else {
                ActiveSigningStudio(
                    viewModel = viewModel,
                    pageCount = pageCount,
                    currentPageIndex = currentPageIndex,
                    currentPageBitmap = currentPageBitmap,
                    signatures = signatures,
                    selectedSigId = selectedSigId,
                    onOpenDraw = { showDrawDialog = true },
                    onOpenType = { showTypeDialog = true },
                    onOpenImage = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onOpenSaved = { showSavedBottomSheet = true },
                    onSaveClicked = { showSaveFilenameDialog = true }
                )
            }
        }
    }

    if (showPasswordDialog) {
        AlertDialog(
            onDismissRequest = {
                showPasswordDialog = false
                viewModel.clearSignDocument()
            },
            icon = { Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.appTokens.primary) },
            title = { Text("Password Protected PDF") },
            text = {
                Column {
                    Text(
                        text = "This document is encrypted. Please enter the document password to open and sign it.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = passwordInput,
                        onValueChange = { passwordInput = it },
                        label = { Text("Password") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pdf_sign_password_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val pw = passwordInput
                        showPasswordDialog = false
                        passwordInput = ""
                        sourceUri?.let { uri -> viewModel.loadPdfForSigning(uri, pw) }
                    },
                    modifier = Modifier.testTag("pdf_sign_password_submit_button")
                ) {
                    Text("Unlock & Open")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showPasswordDialog = false
                        passwordInput = ""
                        viewModel.clearSignDocument()
                    }
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showDrawDialog) {
        DrawSignatureDialog(
            onDismiss = { showDrawDialog = false },
            onSignatureConfirmed = { bitmap ->
                showDrawDialog = false
                val file = PdfSignUtils.saveDrawnSignature(context, bitmap)
                viewModel.addSignatureToDocument(file, SignatureCreationMode.DRAW, "Drawn Signature")
            }
        )
    }

    if (showTypeDialog) {
        TypeSignatureDialog(
            onDismiss = { showTypeDialog = false },
            onSignatureConfirmed = { text, style, colorArgb ->
                showTypeDialog = false
                val file = PdfSignUtils.generateTypedSignature(context, text, style, colorArgb)
                viewModel.addSignatureToDocument(file, SignatureCreationMode.TYPE, text.ifBlank { "Signature" })
            }
        )
    }

    if (showImageImportDialog && importedImageUri != null) {
        ImportSignatureDialog(
            imageUri = importedImageUri!!,
            onDismiss = {
                showImageImportDialog = false
                importedImageUri = null
            },
            onSignatureConfirmed = { makeTransparent ->
                showImageImportDialog = false
                val uri = importedImageUri ?: return@ImportSignatureDialog
                importedImageUri = null
                try {
                    val file = PdfSignUtils.processImportedSignature(context, uri, makeTransparent)
                    viewModel.addSignatureToDocument(file, SignatureCreationMode.IMAGE, "Imported Signature")
                } catch (e: Exception) {
                    // Fallback
                }
            }
        )
    }

    if (showSavedBottomSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSavedBottomSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            SavedSignaturesSheetContent(
                savedSignatures = savedSignatures,
                onSelectSaved = { saved ->
                    showSavedBottomSheet = false
                    viewModel.addSavedSignatureToDocument(saved)
                },
                onClose = { showSavedBottomSheet = false }
            )
        }
    }

    if (showSaveFilenameDialog) {
        var filenameState by remember { mutableStateOf(customFilename) }
        AlertDialog(
            onDismissRequest = { showSaveFilenameDialog = false },
            title = { Text("Save Signed PDF") },
            text = {
                Column {
                    Text(
                        text = "Your signatures will be embedded directly into the document vectors. The original file remains safe and untouched.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = filenameState,
                        onValueChange = { filenameState = it },
                        label = { Text("Output Filename") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pdf_sign_output_filename_input")
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Total signatures placed: ${signatures.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSaveFilenameDialog = false
                        viewModel.saveSignedPdf(filenameState)
                    },
                    modifier = Modifier.testTag("pdf_sign_confirm_save_button")
                ) {
                    Text("Save Signed Document")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveFilenameDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun EmptySignState(onSelectPdf: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(96.dp)
                .background(
                    color = MaterialTheme.appTokens.primary.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(24.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Draw,
                contentDescription = null,
                tint = MaterialTheme.appTokens.primary,
                modifier = Modifier.size(52.dp)
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = "PDF Sign Studio",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = "Embed professional digital signatures, handwritten ink, calligraphic type, or transparent image stamps onto any PDF page securely.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 16.dp)
        )

        Spacer(modifier = Modifier.height(24.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                FeatureRow(icon = Icons.Default.Gesture, title = "Smooth Freehand Ink", desc = "Precision pen drawing with color picker and stroke width control.")
                Spacer(modifier = Modifier.height(12.dp))
                FeatureRow(icon = Icons.Default.TextFields, title = "Calligraphic & Cursive Type", desc = "Beautiful font styles and customizable ink colors.")
                Spacer(modifier = Modifier.height(12.dp))
                FeatureRow(icon = Icons.Default.AddPhotoAlternate, title = "Transparent Photo Stamps", desc = "Automatic background removal for seamless document integration.")
                Spacer(modifier = Modifier.height(12.dp))
                FeatureRow(icon = Icons.Default.Save, title = "Lossless Vector Embedding", desc = "Embeds into PDF streams without rasterization.")
            }
        }

        Spacer(modifier = Modifier.height(32.dp))

        Button(
            onClick = onSelectPdf,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("pdf_sign_select_pdf_button"),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.appTokens.primary,
                contentColor = MaterialTheme.appTokens.onPrimary
            ),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(Icons.Default.UploadFile, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Select PDF to Sign", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun FeatureRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    desc: String
) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.appTokens.primary,
            modifier = Modifier
                .size(24.dp)
                .padding(top = 2.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column {
            Text(text = title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(text = desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ActiveSigningStudio(
    viewModel: PdfToolViewModel,
    pageCount: Int,
    currentPageIndex: Int,
    currentPageBitmap: Bitmap?,
    signatures: List<SignatureItem>,
    selectedSigId: String?,
    onOpenDraw: () -> Unit,
    onOpenType: () -> Unit,
    onOpenImage: () -> Unit,
    onOpenSaved: () -> Unit,
    onSaveClicked: () -> Unit
) {
    val pageSignatures = signatures.filter { it.pageIndex == currentPageIndex }
    val selectedSig = signatures.find { it.id == selectedSigId }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
    ) {
        // Page Navigation Bar
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)),
            shape = RoundedCornerShape(12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { viewModel.setSignCurrentPage(currentPageIndex - 1) },
                    enabled = currentPageIndex > 0,
                    modifier = Modifier.testTag("pdf_sign_prev_page_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous Page")
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Page ${currentPageIndex + 1} of $pageCount",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    if (pageSignatures.isNotEmpty()) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .background(MaterialTheme.appTokens.primary, CircleShape)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "${pageSignatures.size} sig",
                                color = MaterialTheme.appTokens.onPrimary,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }

                IconButton(
                    onClick = { viewModel.setSignCurrentPage(currentPageIndex + 1) },
                    enabled = currentPageIndex < pageCount - 1,
                    modifier = Modifier.testTag("pdf_sign_next_page_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next Page")
                }
            }
        }

        // PDF Page Canvas Viewport
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp)
                .background(Color(0xFFE2E8F0), RoundedCornerShape(12.dp))
                .clip(RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (currentPageBitmap != null) {
                PdfPageCanvas(
                    pageBitmap = currentPageBitmap,
                    signatures = pageSignatures,
                    selectedSigId = selectedSigId,
                    onSelectSignature = { id -> viewModel.selectSignature(id) },
                    onUpdateSignature = { updated -> viewModel.updateSignature(updated) },
                    onDeleteSignature = { id -> viewModel.removeSignature(id) },
                    onDuplicateSignature = { id -> viewModel.duplicateSignature(id) },
                    onRotateSignature = { id -> viewModel.rotateSignature(id, 90f) }
                )
            } else {
                Text(
                    text = "Rendering Page ${currentPageIndex + 1}...",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.Gray
                )
            }
        }

        // Contextual Floating Action Dock for Selected Signature
        AnimatedVisibility(
            visible = selectedSig != null,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            if (selectedSig != null) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(12.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Selected: ${selectedSig.label}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.appTokens.primary
                            )
                            Row(
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = { viewModel.rotateSignature(selectedSig.id, 90f) },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = "Rotate 90°", modifier = Modifier.size(20.dp))
                                }
                                IconButton(
                                    onClick = { viewModel.duplicateSignature(selectedSig.id) },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(Icons.Default.ContentCopy, contentDescription = "Duplicate", modifier = Modifier.size(20.dp))
                                }
                                IconButton(
                                    onClick = { viewModel.removeSignature(selectedSig.id) },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete", tint = Color.Red, modifier = Modifier.size(20.dp))
                                }
                            }
                        }

                        // Precision Size Slider
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(text = "Size", style = MaterialTheme.typography.labelSmall)
                            Spacer(modifier = Modifier.width(8.dp))
                            Slider(
                                value = selectedSig.normWidth,
                                onValueChange = { newW ->
                                    val bitmapRatio = try {
                                        if (selectedSig.bitmapFile.exists()) {
                                            val b = BitmapFactory.decodeFile(selectedSig.bitmapFile.absolutePath)
                                            val r = b.height.toFloat() / b.width.toFloat()
                                            b.recycle()
                                            r
                                        } else 0.35f
                                    } catch (e: Exception) { 0.35f }

                                    val newH = (newW * bitmapRatio).coerceIn(0.04f, 0.7f)
                                    viewModel.updateSignature(
                                        selectedSig.copy(
                                            normWidth = newW.coerceIn(0.1f, 0.9f),
                                            normHeight = newH
                                        )
                                    )
                                },
                                valueRange = 0.1f..0.85f,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        // Bottom Tool Bar: Add Actions & Save Button
        Surface(
            modifier = Modifier.fillMaxWidth(),
            tonalElevation = 6.dp,
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onOpenDraw,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("pdf_sign_add_draw_button"),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.Gesture, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Draw", fontSize = 13.sp)
                    }

                    OutlinedButton(
                        onClick = onOpenType,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("pdf_sign_add_type_button"),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.TextFields, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Type", fontSize = 13.sp)
                    }

                    OutlinedButton(
                        onClick = onOpenImage,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("pdf_sign_add_image_button"),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Photo", fontSize = 13.sp)
                    }

                    OutlinedButton(
                        onClick = onOpenSaved,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("pdf_sign_saved_signatures_button"),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.Bookmark, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Saved", fontSize = 13.sp)
                    }
                }

                if (signatures.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = onSaveClicked,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("pdf_sign_save_signed_pdf_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = AccentEmerald),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Save Signed PDF (${signatures.size} signature${if (signatures.size > 1) "s" else ""})", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun PdfPageCanvas(
    pageBitmap: Bitmap,
    signatures: List<SignatureItem>,
    selectedSigId: String?,
    onSelectSignature: (String?) -> Unit,
    onUpdateSignature: (SignatureItem) -> Unit,
    onDeleteSignature: (String) -> Unit,
    onDuplicateSignature: (String) -> Unit,
    onRotateSignature: (String) -> Unit
) {
    val aspectRatio = pageBitmap.width.toFloat() / pageBitmap.height.toFloat()

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures {
                    onSelectSignature(null)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        val containerWidth = maxWidth.value
        val containerHeight = maxHeight.value

        val (viewWidth, viewHeight) = if (containerWidth / containerHeight > aspectRatio) {
            (containerHeight * aspectRatio) to containerHeight
        } else {
            containerWidth to (containerWidth / aspectRatio)
        }

        Box(
            modifier = Modifier
                .size(viewWidth.dp, viewHeight.dp)
                .shadow(4.dp, RoundedCornerShape(4.dp))
                .background(Color.White)
        ) {
            Image(
                bitmap = pageBitmap.asImageBitmap(),
                contentDescription = "PDF Page",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.FillBounds
            )

            signatures.forEach { sig ->
                SignatureOverlayItem(
                    item = sig,
                    pageWidthDp = viewWidth,
                    pageHeightDp = viewHeight,
                    isSelected = sig.id == selectedSigId,
                    onSelect = { onSelectSignature(sig.id) },
                    onUpdate = onUpdateSignature,
                    onDelete = { onDeleteSignature(sig.id) },
                    onRotate = { onRotateSignature(sig.id) }
                )
            }
        }
    }
}

@Composable
private fun SignatureOverlayItem(
    item: SignatureItem,
    pageWidthDp: Float,
    pageHeightDp: Float,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onUpdate: (SignatureItem) -> Unit,
    onDelete: () -> Unit,
    onRotate: () -> Unit
) {
    val sigBitmap = remember(item.bitmapFile.absolutePath) {
        if (item.bitmapFile.exists()) {
            BitmapFactory.decodeFile(item.bitmapFile.absolutePath)
        } else null
    }

    val itemWidthDp = item.normWidth * pageWidthDp
    val itemHeightDp = item.normHeight * pageHeightDp
    val itemXDp = item.normX * pageWidthDp
    val itemYDp = item.normY * pageHeightDp

    Box(
        modifier = Modifier
            .offset { IntOffset(itemXDp.dp.roundToPx(), itemYDp.dp.roundToPx()) }
            .size(itemWidthDp.dp, itemHeightDp.dp)
            .rotate(item.rotationDeg)
            .pointerInput(item.id) {
                detectTapGestures { onSelect() }
            }
            .pointerInput(item.id) {
                detectDragGestures(
                    onDragStart = { onSelect() },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        val dx = dragAmount.x / pageWidthDp
                        val dy = dragAmount.y / pageHeightDp
                        val newX = (item.normX + dx).coerceIn(0f, max(0f, 1f - item.normWidth))
                        val newY = (item.normY + dy).coerceIn(0f, max(0f, 1f - item.normHeight))
                        onUpdate(item.copy(normX = newX, normY = newY))
                    }
                )
            }
    ) {
        if (sigBitmap != null) {
            Image(
                bitmap = sigBitmap.asImageBitmap(),
                contentDescription = item.label,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(2.dp),
                contentScale = ContentScale.Fit
            )
        }

        if (isSelected) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(2.dp, MaterialTheme.appTokens.primary, RoundedCornerShape(4.dp))
            )

            // Delete Handle (Top-Right)
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 12.dp, y = (-12).dp)
                    .size(28.dp)
                    .background(Color.Red, CircleShape)
                    .clickable { onDelete() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Delete",
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
            }

            // Rotate Handle (Top-Left)
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(x = (-12).dp, y = (-12).dp)
                    .size(28.dp)
                    .background(AccentIndigo, CircleShape)
                    .clickable { onRotate() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.RotateRight,
                    contentDescription = "Rotate",
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
            }

            // Precision Resize Handle (Bottom-Right) with smooth drag resizing
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 12.dp, y = 12.dp)
                    .size(28.dp)
                    .background(MaterialTheme.appTokens.primary, CircleShape)
                    .pointerInput(item.id) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            val dw = dragAmount.x / pageWidthDp
                            val dh = dragAmount.y / pageHeightDp
                            val aspect = if (sigBitmap != null && sigBitmap.width > 0) {
                                sigBitmap.height.toFloat() / sigBitmap.width.toFloat()
                            } else 0.35f

                            val newW = (item.normWidth + dw).coerceIn(0.1f, 0.85f)
                            val newH = (newW * aspect).coerceIn(0.04f, 0.7f)
                            onUpdate(item.copy(normWidth = newW, normHeight = newH))
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Tune,
                    contentDescription = "Resize",
                    tint = MaterialTheme.appTokens.onPrimary,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
private fun DrawSignatureDialog(
    onDismiss: () -> Unit,
    onSignatureConfirmed: (Bitmap) -> Unit
) {
    val paths = remember { mutableStateListOf<List<Offset>>() }
    var currentPath by remember { mutableStateOf<List<Offset>>(emptyList()) }

    var strokeColor by remember { mutableStateOf(Color(0xFF0F172A)) }
    var strokeWidth by remember { mutableFloatStateOf(6f) }

    val colors = listOf(
        Color(0xFF0F172A),
        Color(0xFF1E40AF),
        Color(0xFF0284C7),
        Color(0xFFDC2626)
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Draw Signature", fontWeight = FontWeight.Bold)
                Row {
                    TextButton(
                        onClick = {
                            if (paths.isNotEmpty()) paths.removeAt(paths.lastIndex)
                        },
                        enabled = paths.isNotEmpty()
                    ) {
                        Text("Undo")
                    }
                    IconButton(
                        onClick = {
                            paths.clear()
                            currentPath = emptyList()
                        }
                    ) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = "Clear", tint = Color.Red)
                    }
                }
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                        .background(Color(0xFFFAFAFA), RoundedCornerShape(12.dp))
                        .border(1.5.dp, Color(0xFFCBD5E1), RoundedCornerShape(12.dp))
                        .clip(RoundedCornerShape(12.dp))
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { offset ->
                                    currentPath = listOf(offset)
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    currentPath = currentPath + change.position
                                },
                                onDragEnd = {
                                    if (currentPath.isNotEmpty()) {
                                        paths.add(currentPath)
                                        currentPath = emptyList()
                                    }
                                }
                            )
                        }
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val baselineY = size.height * 0.75f
                        drawLine(
                            color = Color(0xFFE2E8F0),
                            start = Offset(24f, baselineY),
                            end = Offset(size.width - 24f, baselineY),
                            strokeWidth = 2f
                        )

                        paths.forEach { points ->
                            if (points.size > 1) {
                                val p = Path().apply {
                                    moveTo(points[0].x, points[0].y)
                                    for (i in 1 until points.size) {
                                        lineTo(points[i].x, points[i].y)
                                    }
                                }
                                drawPath(
                                    path = p,
                                    color = strokeColor,
                                    style = Stroke(
                                        width = strokeWidth,
                                        cap = StrokeCap.Round,
                                        join = StrokeJoin.Round
                                    )
                                )
                            }
                        }

                        if (currentPath.size > 1) {
                            val p = Path().apply {
                                moveTo(currentPath[0].x, currentPath[0].y)
                                for (i in 1 until currentPath.size) {
                                    lineTo(currentPath[i].x, currentPath[i].y)
                                }
                            }
                            drawPath(
                                path = p,
                                color = strokeColor,
                                style = Stroke(
                                    width = strokeWidth,
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round
                                )
                            )
                        }
                    }

                    if (paths.isEmpty() && currentPath.isEmpty()) {
                        Text(
                            text = "Sign with finger or stylus here",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.Gray,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        colors.forEach { c ->
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .background(c, CircleShape)
                                    .border(
                                        width = if (strokeColor == c) 2.5.dp else 1.dp,
                                        color = if (strokeColor == c) MaterialTheme.appTokens.primary else Color.Transparent,
                                        shape = CircleShape
                                    )
                                    .clickable { strokeColor = c }
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(4f to "Fine", 7f to "Med", 11f to "Bold").forEach { (w, label) ->
                            FilterChip(
                                selected = strokeWidth == w,
                                onClick = { strokeWidth = w },
                                label = { Text(label, fontSize = 11.sp) }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (paths.isNotEmpty()) {
                        val bmpWidth = 800
                        val bmpHeight = 440
                        val bitmap = Bitmap.createBitmap(bmpWidth, bmpHeight, Bitmap.Config.ARGB_8888)
                        val androidCanvas = android.graphics.Canvas(bitmap)
                        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                            color = strokeColor.value.toInt()
                            this.strokeWidth = strokeWidth * 2f
                            style = android.graphics.Paint.Style.STROKE
                            strokeCap = android.graphics.Paint.Cap.ROUND
                            strokeJoin = android.graphics.Paint.Join.ROUND
                        }

                        val scale = 2.0f
                        paths.forEach { points ->
                            if (points.size > 1) {
                                val p = android.graphics.Path().apply {
                                    moveTo(points[0].x * scale, points[0].y * scale)
                                    for (i in 1 until points.size) {
                                        lineTo(points[i].x * scale, points[i].y * scale)
                                    }
                                }
                                androidCanvas.drawPath(p, paint)
                            }
                        }

                        onSignatureConfirmed(bitmap)
                    }
                },
                enabled = paths.isNotEmpty(),
                modifier = Modifier.testTag("pdf_sign_confirm_drawn_sig_button")
            ) {
                Text("Add Signature")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun TypeSignatureDialog(
    onDismiss: () -> Unit,
    onSignatureConfirmed: (text: String, style: TypedSignatureStyle, colorArgb: Int) -> Unit
) {
    var textInput by remember { mutableStateOf("") }
    var selectedStyle by remember { mutableStateOf(TypedSignatureStyle.CURSIVE) }
    var selectedColor by remember { mutableStateOf(Color(0xFF0F172A)) }

    val colors = listOf(
        Color(0xFF0F172A),
        Color(0xFF1E40AF),
        Color(0xFF0284C7),
        Color(0xFFDC2626)
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Type Signature", fontWeight = FontWeight.Bold) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = textInput,
                    onValueChange = { textInput = it },
                    label = { Text("Your Full Name or Signature Text") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pdf_sign_type_input")
                )

                Spacer(modifier = Modifier.height(12.dp))

                Text("Font Style", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TypedSignatureStyle.values().forEach { style ->
                        FilterChip(
                            selected = selectedStyle == style,
                            onClick = { selectedStyle = style },
                            label = { Text(style.displayName, fontSize = 12.sp) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text("Ink Color", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    colors.forEach { c ->
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .background(c, CircleShape)
                                .border(
                                    width = if (selectedColor == c) 2.5.dp else 1.dp,
                                    color = if (selectedColor == c) MaterialTheme.appTokens.primary else Color.Transparent,
                                    shape = CircleShape
                                )
                                .clickable { selectedColor = c }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFF8FAFC)),
                    shape = RoundedCornerShape(10.dp),
                    border = CardDefaults.outlinedCardBorder()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val previewText = textInput.ifBlank { "John Doe" }
                        when (selectedStyle) {
                            TypedSignatureStyle.CURSIVE -> {
                                Text(
                                    text = previewText,
                                    fontSize = 28.sp,
                                    fontStyle = FontStyle.Italic,
                                    fontFamily = FontFamily.Cursive,
                                    color = selectedColor
                                )
                            }
                            TypedSignatureStyle.CALLIGRAPHY -> {
                                Text(
                                    text = previewText,
                                    fontSize = 26.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontStyle = FontStyle.Italic,
                                    fontFamily = FontFamily.Serif,
                                    color = selectedColor
                                )
                            }
                            TypedSignatureStyle.CASUAL -> {
                                Text(
                                    text = previewText,
                                    fontSize = 26.sp,
                                    fontStyle = FontStyle.Italic,
                                    color = selectedColor
                                )
                            }
                            TypedSignatureStyle.DATE_STAMP -> {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = previewText,
                                        fontSize = 22.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Serif,
                                        color = selectedColor
                                    )
                                    Text(
                                        text = "Digitally Signed • Today",
                                        fontSize = 11.sp,
                                        color = selectedColor.copy(alpha = 0.7f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSignatureConfirmed(
                        textInput.ifBlank { "Signature" },
                        selectedStyle,
                        selectedColor.value.toInt()
                    )
                },
                enabled = textInput.isNotBlank(),
                modifier = Modifier.testTag("pdf_sign_confirm_typed_sig_button")
            ) {
                Text("Add Signature")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun ImportSignatureDialog(
    imageUri: Uri,
    onDismiss: () -> Unit,
    onSignatureConfirmed: (makeTransparent: Boolean) -> Unit
) {
    val context = LocalContext.current
    var makeTransparent by remember { mutableStateOf(true) }

    val previewBitmap = remember(imageUri) {
        try {
            context.contentResolver.openInputStream(imageUri)?.use {
                BitmapFactory.decodeStream(it)
            }
        } catch (e: Exception) {
            null
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Import Signature Image", fontWeight = FontWeight.Bold) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (previewBitmap != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp)
                            .background(Color(0xFFE2E8F0), RoundedCornerShape(10.dp))
                            .clip(RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            bitmap = previewBitmap.asImageBitmap(),
                            contentDescription = "Selected Signature",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Transparent Background",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Removes white paper background so ink blends seamlessly onto the PDF.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = makeTransparent,
                        onCheckedChange = { makeTransparent = it },
                        modifier = Modifier.testTag("pdf_sign_transparent_switch")
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSignatureConfirmed(makeTransparent) },
                modifier = Modifier.testTag("pdf_sign_confirm_import_button")
            ) {
                Text("Add to PDF")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun SavedSignaturesSheetContent(
    savedSignatures: List<SavedSignature>,
    onSelectSaved: (SavedSignature) -> Unit,
    onClose: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Saved Signatures Library",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            IconButton(onClick = onClose) {
                Icon(Icons.Default.Close, contentDescription = "Close")
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (savedSignatures.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No saved signatures yet.\nSignatures you draw or type will appear here for fast reuse across multiple pages.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.Gray,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(savedSignatures) { saved ->
                    val bmp = remember(saved.file.absolutePath) {
                        if (saved.file.exists()) {
                            BitmapFactory.decodeFile(saved.file.absolutePath)
                        } else null
                    }
                    Card(
                        modifier = Modifier
                            .size(160.dp, 100.dp)
                            .clickable { onSelectSaved(saved) },
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFF1F5F9))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = saved.label,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Fit
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
