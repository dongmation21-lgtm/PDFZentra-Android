package com.example.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.example.util.FileUtils
import com.example.util.PageNumberFormat
import com.example.util.PageNumberPosition
import com.example.util.PageNumberSelection
import com.example.util.PageNumberSettings
import com.example.viewmodel.PdfToolViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddPageNumbersScreen(
    viewModel: PdfToolViewModel,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val itemState by viewModel.addPageNumbersItem.collectAsStateWithLifecycle()

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let {
            try {
                context.contentResolver.takePersistableUriPermission(
                    it,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {}
            viewModel.selectDocumentForAddPageNumbers(it)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Add Page Numbers") },
                navigationIcon = {
                    IconButton(onClick = {
                        viewModel.clearAddPageNumbersSelection()
                        onNavigateBack()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            )
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .background(MaterialTheme.colorScheme.background)
        ) {
            val currentItem = itemState

            if (currentItem == null) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Default.List,
                        contentDescription = null,
                        modifier = Modifier.size(80.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "Add Page Numbers to PDF",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Insert professional headers or footers with customizable numbering formats, positions, and ranges.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(32.dp))
                    Button(
                        onClick = { filePickerLauncher.launch(arrayOf("application/pdf")) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                    ) {
                        Icon(Icons.Default.FolderOpen, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Select PDF Document", fontSize = 16.sp)
                    }
                }
            } else {
                val settings = currentItem.settings

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp)
                ) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.PictureAsPdf,
                                contentDescription = null,
                                modifier = Modifier.size(40.dp),
                                tint = MaterialTheme.colorScheme.error
                            )
                            Spacer(modifier = Modifier.width(16.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = currentItem.fileName,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "${currentItem.pageCount} Pages • ${FileUtils.formatFileSize(currentItem.fileSize)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { viewModel.clearAddPageNumbersSelection() }) {
                                Icon(Icons.Default.Close, contentDescription = "Remove")
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    Text(text = "Position", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(8.dp))
                    var posExpanded by remember { mutableStateOf(false) }
                    ExposedDropdownMenuBox(
                        expanded = posExpanded,
                        onExpandedChange = { posExpanded = !posExpanded }
                    ) {
                        OutlinedTextField(
                            value = settings.position.label,
                            onValueChange = {},
                            readOnly = true,
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = posExpanded) },
                            modifier = Modifier.fillMaxWidth().menuAnchor()
                        )
                        ExposedDropdownMenu(
                            expanded = posExpanded,
                            onDismissRequest = { posExpanded = false }
                        ) {
                            PageNumberPosition.values().forEach { pos ->
                                DropdownMenuItem(
                                    text = { Text(pos.label) },
                                    onClick = {
                                        viewModel.updatePageNumberSettings(settings.copy(position = pos))
                                        posExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Text(text = "Number Format", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(8.dp))
                    var fmtExpanded by remember { mutableStateOf(false) }
                    ExposedDropdownMenuBox(
                        expanded = fmtExpanded,
                        onExpandedChange = { fmtExpanded = !fmtExpanded }
                    ) {
                        OutlinedTextField(
                            value = settings.format.label,
                            onValueChange = {},
                            readOnly = true,
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = fmtExpanded) },
                            modifier = Modifier.fillMaxWidth().menuAnchor()
                        )
                        ExposedDropdownMenu(
                            expanded = fmtExpanded,
                            onDismissRequest = { fmtExpanded = false }
                        ) {
                            PageNumberFormat.values().forEach { fmt ->
                                DropdownMenuItem(
                                    text = { Text(fmt.label) },
                                    onClick = {
                                        viewModel.updatePageNumberSettings(settings.copy(format = fmt))
                                        fmtExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Text(text = "Page Selection", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(8.dp))
                    var selExpanded by remember { mutableStateOf(false) }
                    ExposedDropdownMenuBox(
                        expanded = selExpanded,
                        onExpandedChange = { selExpanded = !selExpanded }
                    ) {
                        OutlinedTextField(
                            value = settings.selection.label,
                            onValueChange = {},
                            readOnly = true,
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = selExpanded) },
                            modifier = Modifier.fillMaxWidth().menuAnchor()
                        )
                        ExposedDropdownMenu(
                            expanded = selExpanded,
                            onDismissRequest = { selExpanded = false }
                        ) {
                            PageNumberSelection.values().forEach { sel ->
                                DropdownMenuItem(
                                    text = { Text(sel.label) },
                                    onClick = {
                                        viewModel.updatePageNumberSettings(settings.copy(selection = sel))
                                        selExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    if (settings.selection == PageNumberSelection.CUSTOM_RANGE) {
                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedTextField(
                            value = settings.customRange,
                            onValueChange = { viewModel.updatePageNumberSettings(settings.copy(customRange = it)) },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Custom Range (e.g. 1-5, 8-12)") },
                            singleLine = true
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = settings.startingNumber.toString(),
                            onValueChange = {
                                val num = it.toIntOrNull() ?: 1
                                viewModel.updatePageNumberSettings(settings.copy(startingNumber = num))
                            },
                            modifier = Modifier.weight(1f),
                            label = { Text("Start Number") },
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = settings.fontSize.toString(),
                            onValueChange = {
                                val fs = it.toFloatOrNull() ?: 10f
                                viewModel.updatePageNumberSettings(settings.copy(fontSize = fs))
                            },
                            modifier = Modifier.weight(1f),
                            label = { Text("Font Size") },
                            singleLine = true
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = settings.prefix,
                            onValueChange = { viewModel.updatePageNumberSettings(settings.copy(prefix = it)) },
                            modifier = Modifier.weight(1f),
                            label = { Text("Prefix (optional)") },
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = settings.suffix,
                            onValueChange = { viewModel.updatePageNumberSettings(settings.copy(suffix = it)) },
                            modifier = Modifier.weight(1f),
                            label = { Text("Suffix (optional)") },
                            singleLine = true
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Text(text = "Output Filename", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = settings.customFilename,
                        onValueChange = { viewModel.updatePageNumberSettings(settings.copy(customFilename = it)) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Filename (.pdf)") }
                    )

                    Spacer(modifier = Modifier.height(32.dp))

                    Button(
                        onClick = { viewModel.convertPdfWithPageNumbers() },
                        modifier = Modifier.fillMaxWidth().height(56.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.List, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Apply Page Numbers", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            if (currentItem != null && currentItem.isConverting) {
                AlertDialog(
                    onDismissRequest = {},
                    title = { Text("Adding Page Numbers") },
                    text = {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(currentItem.progressMessage)
                            Spacer(modifier = Modifier.height(16.dp))
                            LinearProgressIndicator(
                                progress = { currentItem.progress },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    },
                    confirmButton = {}
                )
            }

            if (currentItem != null && currentItem.outputPdfFile != null) {
                val pdfFile = currentItem.outputPdfFile
                AlertDialog(
                    onDismissRequest = { viewModel.clearAddPageNumbersSelection() },
                    title = { Text("Page Numbers Added Successfully") },
                    text = {
                        Column {
                            Text("Your PDF has been updated with professional page numbers.")
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("File: ${pdfFile.name} (${FileUtils.formatFileSize(pdfFile.length())})", fontWeight = FontWeight.Bold)
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            try {
                                val uri = FileProvider.getUriForFile(
                                    context,
                                    "${context.packageName}.fileprovider",
                                    pdfFile
                                )
                                val intent = Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(uri, "application/pdf")
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(intent)
                            } catch (e: Exception) {
                                Toast.makeText(context, "No PDF viewer found.", Toast.LENGTH_SHORT).show()
                            }
                        }) {
                            Text("Open")
                        }
                    },
                    dismissButton = {
                        Row {
                            TextButton(onClick = {
                                try {
                                    val uri = FileProvider.getUriForFile(
                                        context,
                                        "${context.packageName}.fileprovider",
                                        pdfFile
                                    )
                                    val intent = Intent(Intent.ACTION_SEND).apply {
                                        type = "application/pdf"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(intent, "Share Numbered PDF"))
                                } catch (e: Exception) {
                                    Toast.makeText(context, "Failed to share file.", Toast.LENGTH_SHORT).show()
                                }
                            }) {
                                Text("Share")
                            }
                            TextButton(onClick = { viewModel.clearAddPageNumbersSelection() }) {
                                Text("Done")
                            }
                        }
                    }
                )
            }
        }
    }
}
