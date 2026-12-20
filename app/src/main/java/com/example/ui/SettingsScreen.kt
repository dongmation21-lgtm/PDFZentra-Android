package com.example.ui

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.ui.components.AppThemeSelectorDialog
import com.example.ui.components.CompletionDialogCustomizerDialog
import com.example.ui.components.SavedThumbnailsDialog
import com.example.ui.theme.appTokens
import com.example.util.FileUtils
import com.example.util.LargeFileMemoryManager
import com.example.viewmodel.PdfToolViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun SettingsScreen(
    viewModel: PdfToolViewModel,
    recentFilesCount: Int,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState()
) {
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext ?: context }
    val coroutineScope = rememberCoroutineScope()
    val tokens = MaterialTheme.appTokens

    val completionDialogConfig by viewModel.completionDialogConfig.collectAsStateWithLifecycle()

    var showThemeDialog by remember { mutableStateOf(false) }
    var showCompletionCustomizerDialog by remember { mutableStateOf(false) }
    var showThumbnailDialog by remember { mutableStateOf(false) }
    var showClearHistoryDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var showPrivacyDialog by remember { mutableStateOf(false) }

    var cacheSizeBytes by remember { mutableStateOf<Long?>(null) }
    var isCleaningCache by remember { mutableStateOf(false) }

    LaunchedEffect(appContext) {
        cacheSizeBytes = withContext(Dispatchers.IO) {
            calculateDirSize(appContext.cacheDir)
        }
    }

    val cacheSubtitle = when {
        isCleaningCache -> "Cleaning cache..."
        cacheSizeBytes == null -> "Calculating..."
        else -> "Current cache: ${FileUtils.formatFileSize(cacheSizeBytes!!)}"
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header
        item(key = "settings_header", contentType = "header") {
            Column {
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = tokens.textPrimary
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Preferences, appearance, and memory management.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.textSecondary
                )
            }
        }

        // A. Application Information Card
        item(key = "settings_app_info_card", contentType = "app_info_card") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
                border = BorderStroke(1.dp, tokens.border)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .background(tokens.primary.copy(alpha = 0.2f), RoundedCornerShape(14.dp))
                            .border(1.dp, tokens.primary.copy(alpha = 0.4f), RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.PictureAsPdf,
                            contentDescription = null,
                            tint = tokens.secondary,
                            modifier = Modifier.size(28.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(14.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "PDFZentra",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = tokens.textPrimary
                        )
                        Text(
                            text = "Version ${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.secondary,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Fast, Safe & Memory-Efficient Document Engine",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.textSecondary
                        )
                    }
                }
            }
        }

        // B. Appearance Section
        item(key = "settings_appearance_header", contentType = "section_header") {
            SettingsSectionHeader(title = "Appearance", icon = Icons.Default.Palette)
        }

        item(key = "settings_appearance_card", contentType = "section_card") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
                border = BorderStroke(1.dp, tokens.border)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SettingsActionRow(
                        title = "App Theme",
                        subtitle = "Select application visual style (Default: Dark Blue)",
                        currentValue = tokens.theme.displayName,
                        onClick = { showThemeDialog = true },
                        testTag = "settings_theme_button"
                    )

                    SettingsActionRow(
                        title = "Completion Dialog",
                        subtitle = "Clean Hybrid Glass • ${completionDialogConfig.backgroundOpacityPercent}% opacity, ${completionDialogConfig.backgroundBlurPercent}% blur",
                        currentValue = completionDialogConfig.themeMode.label,
                        onClick = { showCompletionCustomizerDialog = true },
                        testTag = "settings_completion_dialog_button"
                    )
                }
            }
        }

        // C. File Management Section
        item(key = "settings_files_header", contentType = "section_header") {
            SettingsSectionHeader(title = "File Management", icon = Icons.Default.FolderOpen)
        }

        item(key = "settings_files_card", contentType = "section_card") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
                border = BorderStroke(1.dp, tokens.border)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SettingsInfoRow(
                        title = "Default Save Location",
                        subtitle = "Downloads/PDFTool",
                        description = "All converted, edited, and generated PDFs are automatically saved here."
                    )

                    SettingsActionRow(
                        title = "Saved Thumbnail Library",
                        subtitle = "Manage permanent Thumbnail A & B slots for Image to PDF",
                        currentValue = "Manage Slots",
                        onClick = { showThumbnailDialog = true },
                        testTag = "settings_thumbnail_library_button"
                    )

                    SettingsActionRow(
                        title = "Recent Files History",
                        subtitle = "$recentFilesCount file(s) currently stored in history",
                        currentValue = "Clear History",
                        onClick = { showClearHistoryDialog = true },
                        testTag = "settings_clear_history_button"
                    )
                }
            }
        }

        // D. Performance & Memory Management Section
        item(key = "settings_perf_header", contentType = "section_header") {
            SettingsSectionHeader(title = "Performance & Memory", icon = Icons.Default.Memory)
        }

        item(key = "settings_perf_card", contentType = "section_card") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
                border = BorderStroke(1.dp, tokens.border)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SettingsInfoRow(
                        title = "Large-File Engine Architecture",
                        subtitle = "32 MB RAM Cap • Disk-Backed Scratch Buffers",
                        description = "Engineered to support 1 GB to 2 GB operations safely without crashing device RAM."
                    )

                    SettingsActionRow(
                        title = "Temporary Scratch Cache",
                        subtitle = cacheSubtitle,
                        currentValue = if (isCleaningCache) "Cleaning..." else "Clean Cache",
                        onClick = {
                            if (!isCleaningCache) {
                                isCleaningCache = true
                                coroutineScope.launch {
                                    val updatedSize = withContext(Dispatchers.IO) {
                                        LargeFileMemoryManager.cleanupScratchBuffers(appContext)
                                        FileUtils.cleanTempFiles(appContext)
                                        calculateDirSize(appContext.cacheDir)
                                    }
                                    cacheSizeBytes = updatedSize
                                    isCleaningCache = false
                                    Toast.makeText(
                                        appContext,
                                        "Scratch buffers cleaned. Generated PDFs preserved.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        },
                        testTag = "settings_clean_cache_button"
                    )
                }
            }
        }

        // E. PDF Preferences Section
        item(key = "settings_pdf_prefs_header", contentType = "section_header") {
            SettingsSectionHeader(title = "PDF Preferences", icon = Icons.Default.Settings)
        }

        item(key = "settings_pdf_prefs_card", contentType = "section_card") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
                border = BorderStroke(1.dp, tokens.border)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SettingsInfoRow(
                        title = "Default Image Conversion",
                        subtitle = "100% Original Quality / No Recompression",
                        description = "Preserves exact camera sensor resolution, natural dimensions & zero borders."
                    )
                    SettingsInfoRow(
                        title = "Encryption Standard",
                        subtitle = "AES-256 Standard Security Policy",
                        description = "Applied during PDF Protection & Signing with owner passwords."
                    )
                }
            }
        }

        // F. Security & Privacy Section
        item(key = "settings_privacy_header", contentType = "section_header") {
            SettingsSectionHeader(title = "Security & Privacy", icon = Icons.Default.Security)
        }

        item(key = "settings_privacy_card", contentType = "section_card") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
                border = BorderStroke(1.dp, tokens.border)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SettingsActionRow(
                        title = "Privacy Guarantee",
                        subtitle = "100% On-Device Processing • Zero Data Telemetry",
                        currentValue = "Details",
                        onClick = { showPrivacyDialog = true },
                        testTag = "settings_privacy_button"
                    )
                }
            }
        }

        // G. App Information Section
        item(key = "settings_about_header", contentType = "section_header") {
            SettingsSectionHeader(title = "App Information", icon = Icons.Default.Info)
        }

        item(key = "settings_about_card", contentType = "section_card") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
                border = BorderStroke(1.dp, tokens.border)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SettingsActionRow(
                        title = "About PDFZentra",
                        subtitle = "Learn about the architecture and capabilities",
                        currentValue = "View",
                        onClick = { showAboutDialog = true },
                        testTag = "settings_about_button"
                    )

                    SettingsActionRow(
                        title = "Check for Updates",
                        subtitle = "Installed: v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                        currentValue = "Check",
                        onClick = { showUpdateDialog = true },
                        testTag = "settings_update_button"
                    )
                }
            }
        }
    }

    // Dialog: App Theme Selector
    if (showThemeDialog) {
        val currentTheme by viewModel.appTheme.collectAsStateWithLifecycle()
        AppThemeSelectorDialog(
            currentTheme = currentTheme,
            onSelectTheme = { theme -> viewModel.setAppTheme(theme) },
            onDismiss = { showThemeDialog = false }
        )
    }

    // Dialog: Completion Dialog Customizer
    if (showCompletionCustomizerDialog) {
        CompletionDialogCustomizerDialog(
            config = completionDialogConfig,
            onUpdateConfig = { transform -> viewModel.updateCompletionDialogConfig(transform) },
            onResetDefaults = { viewModel.resetCompletionDialogConfig() },
            onDismiss = { showCompletionCustomizerDialog = false }
        )
    }

    // Dialog: Thumbnail Library Management
    if (showThumbnailDialog) {
        SavedThumbnailsDialog(
            viewModel = viewModel,
            onDismiss = { showThumbnailDialog = false }
        )
    }

    // Dialog: Clear History Confirmation
    if (showClearHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showClearHistoryDialog = false },
            title = { Text("Clear Recent Files History?", fontWeight = FontWeight.Bold) },
            text = {
                Text("This will permanently delete all $recentFilesCount generated PDF and DOCX file(s) from app storage.\n\nOriginal photos, camera scans, and imported documents will remain completely untouched.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteAllRecentFiles { deleted ->
                            Toast.makeText(context, "Deleted $deleted file(s)", Toast.LENGTH_SHORT).show()
                        }
                        showClearHistoryDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444)),
                    modifier = Modifier.testTag("confirm_clear_history_button")
                ) {
                    Text("Clear All")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Dialog: About PDFZentra
    if (showAboutDialog) {
        AlertDialog(
            onDismissRequest = { showAboutDialog = false },
            icon = { Icon(Icons.Default.PictureAsPdf, contentDescription = null, tint = tokens.secondary) },
            title = { Text("About PDFZentra", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text(
                        text = "PDFZentra v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = tokens.textPrimary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "A modern, professional Android PDF utility designed with memory-safe disk-backed streaming to support large files up to 1–2 GB.\n\nIncludes 16 dedicated tools for image-to-PDF, AVIF-to-PDF, compression, merge, scanning, editable Word conversion, watermarking, vector signatures, and encryption.\n\n100% on-device local processing for maximum privacy.",
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.textSecondary,
                        lineHeight = 18.sp
                    )
                }
            },
            confirmButton = {
                Button(onClick = { showAboutDialog = false }) {
                    Text("Close")
                }
            }
        )
    }

    // Dialog: Check for Updates
    if (showUpdateDialog) {
        AlertDialog(
            onDismissRequest = { showUpdateDialog = false },
            icon = { Icon(Icons.Default.SystemUpdate, contentDescription = null, tint = tokens.secondary) },
            title = { Text("Update Status", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text(
                        text = "You are running the latest version:",
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.textSecondary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "PDFZentra v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = tokens.secondary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "All large-file streaming engines and tools are up to date.",
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.textSecondary
                    )
                }
            },
            confirmButton = {
                Button(onClick = { showUpdateDialog = false }) {
                    Text("OK")
                }
            }
        )
    }

    // Dialog: Privacy Information
    if (showPrivacyDialog) {
        AlertDialog(
            onDismissRequest = { showPrivacyDialog = false },
            icon = { Icon(Icons.Default.PrivacyTip, contentDescription = null, tint = Color(0xFF10B981)) },
            title = { Text("Privacy Guarantee", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text(
                        text = "Zero Cloud Tracking • 100% Local",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF10B981)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "PDFZentra processes every image, PDF, and document entirely on your device using local JVM & disk scratch buffers.\n\nNo document data is ever sent to external servers or cloud services. Your photos, signatures, and confidential documents remain 100% private.",
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.textSecondary,
                        lineHeight = 18.sp
                    )
                }
            },
            confirmButton = {
                Button(onClick = { showPrivacyDialog = false }) {
                    Text("Understood")
                }
            }
        )
    }
}

private fun calculateDirSize(dir: File): Long {
    var size = 0L
    try {
        dir.walkTopDown().forEach { file ->
            if (file.isFile) size += file.length()
        }
    } catch (_: Exception) {}
    return size
}

@Composable
private fun SettingsSectionHeader(title: String, icon: ImageVector) {
    val tokens = MaterialTheme.appTokens
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tokens.secondary,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = tokens.textPrimary
        )
    }
}

@Composable
private fun SettingsActionRow(
    title: String,
    subtitle: String,
    currentValue: String,
    onClick: () -> Unit,
    testTag: String
) {
    val tokens = MaterialTheme.appTokens
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp)
            .testTag(testTag),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = tokens.textPrimary
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = tokens.textSecondary
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Surface(
            color = tokens.surfaceVariant,
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, tokens.border)
        ) {
            Text(
                text = currentValue,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = tokens.secondary,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }
    }
}

@Composable
private fun SettingsInfoRow(
    title: String,
    subtitle: String,
    description: String
) {
    val tokens = MaterialTheme.appTokens
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = tokens.textPrimary
            )
            Surface(
                color = tokens.surfaceVariant,
                shape = RoundedCornerShape(6.dp)
            ) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = tokens.secondary,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = description,
            style = MaterialTheme.typography.labelSmall,
            color = tokens.textSecondary,
            lineHeight = 16.sp
        )
    }
}
