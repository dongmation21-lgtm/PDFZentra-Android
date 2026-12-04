package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BurstMode
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.OperationProgress
import com.example.model.PdfToImagesFormat
import com.example.model.PdfToImagesMode
import com.example.model.PdfToImagesResolution
import com.example.model.PdfToImagesSettings
import com.example.model.PdfToImagesSourceInfo
import com.example.ui.theme.AccentEmerald
import com.example.ui.theme.appTokens
import com.example.util.FileUtils
import kotlin.math.roundToInt

private val CyanAccent = Color(0xFF06B6D4)

@Composable
fun PdfToImagesEmptyHero(
    onSelectPdf: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = MaterialTheme.appTokens
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
            border = BorderStroke(1.dp, tokens.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                CyanAccent.copy(alpha = 0.14f),
                                Color.Transparent
                            )
                        )
                    )
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(CyanAccent.copy(alpha = 0.16f))
                        .border(1.dp, CyanAccent.copy(alpha = 0.45f), RoundedCornerShape(18.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PhotoLibrary,
                        contentDescription = null,
                        tint = CyanAccent,
                        modifier = Modifier.size(34.dp)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = "PDF to Images Engine",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = tokens.textPrimary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Extract original embedded photos untouched or render every full PDF page at high DPI using disk-backed streaming.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.textSecondary
                )

                Spacer(modifier = Modifier.height(18.dp))

                Button(
                    onClick = onSelectPdf,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = tokens.primary,
                        contentColor = tokens.onPrimary
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("pdf_to_images_select_button")
                ) {
                    Icon(Icons.Default.UploadFile, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Select PDF Document",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Dual-mode overview card
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
            border = BorderStroke(1.dp, tokens.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Two Precision Conversion Modes",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = tokens.textPrimary
                )
                CapabilityBulletRow(
                    icon = Icons.Default.Image,
                    tint = AccentEmerald,
                    title = "Mode A — Original Image Extraction",
                    subtitle = "Inspects embedded XObjects & copies raw JPEG streams without decoding, resizing, or lossy recompression."
                )
                CapabilityBulletRow(
                    icon = Icons.Default.Layers,
                    tint = CyanAccent,
                    title = "Mode B — Full Page to Images",
                    subtitle = "Renders complete pages (text, vectors, graphics & backgrounds) as lossless PNG or max-quality JPG/JPEG."
                )
                CapabilityBulletRow(
                    icon = Icons.Default.Memory,
                    tint = tokens.secondary,
                    title = "1–2 GB Large PDF Streaming",
                    subtitle = "Page-by-page incremental processing with disk buffers and zero-copy content:// access."
                )
            }
        }
    }
}

@Composable
private fun CapabilityBulletRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    title: String,
    subtitle: String
) {
    val tokens = MaterialTheme.appTokens
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(tint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = tokens.textPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = tokens.textSecondary,
                lineHeight = 17.sp
            )
        }
    }
}

@Composable
fun PdfToImagesSourceCard(
    source: PdfToImagesSourceInfo,
    onChangePdf: () -> Unit,
    onUnlockWithPassword: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = MaterialTheme.appTokens
    var passwordInput by remember(source.id) { mutableStateOf("") }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
        border = BorderStroke(1.dp, tokens.border),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(tokens.primary.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PictureAsPdf,
                        contentDescription = null,
                        tint = tokens.secondary,
                        modifier = Modifier.size(26.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = source.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = tokens.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("pdf_to_images_source_name")
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = if (source.isEncrypted) {
                            "${FileUtils.formatFileSize(source.sizeBytes)} • Password Protected"
                        } else {
                            "${FileUtils.formatFileSize(source.sizeBytes)} • ${source.pageCount} page(s)"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (source.isEncrypted) Color(0xFFF59E0B) else tokens.textSecondary,
                        modifier = Modifier.testTag("pdf_to_images_source_meta")
                    )
                }

                OutlinedButton(
                    onClick = onChangePdf,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("pdf_to_images_change_button")
                ) {
                    Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Change", fontSize = 12.sp)
                }
            }

            if (source.isEncrypted) {
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = passwordInput,
                        onValueChange = { passwordInput = it },
                        label = { Text("PDF Password") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = tokens.secondary,
                            unfocusedBorderColor = tokens.border
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("pdf_to_images_password_input")
                    )
                    Button(
                        onClick = { onUnlockWithPassword(passwordInput) },
                        enabled = passwordInput.isNotBlank(),
                        modifier = Modifier
                            .height(52.dp)
                            .testTag("pdf_to_images_unlock_button")
                    ) {
                        Text("Unlock")
                    }
                }
            }
        }
    }
}

@Composable
fun PdfToImagesModeSelector(
    selectedMode: PdfToImagesMode,
    onSelectMode: (PdfToImagesMode) -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    val tokens = MaterialTheme.appTokens
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
        border = BorderStroke(1.dp, tokens.border),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Conversion Mode",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = tokens.textPrimary
            )

            PdfToImagesMode.values().forEach { mode ->
                val isSelected = selectedMode == mode
                val tag = if (mode == PdfToImagesMode.EXTRACT_ORIGINAL_IMAGES) {
                    "pdf_to_images_mode_extract"
                } else {
                    "pdf_to_images_mode_full_page"
                }
                val accent = if (mode == PdfToImagesMode.EXTRACT_ORIGINAL_IMAGES) AccentEmerald else CyanAccent

                Surface(
                    color = if (isSelected) accent.copy(alpha = 0.13f) else tokens.surface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(
                        width = if (isSelected) 1.5.dp else 1.dp,
                        color = if (isSelected) accent else tokens.border
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = enabled) { onSelectMode(mode) }
                        .testTag(tag)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = if (isSelected) Icons.Default.CheckCircle else Icons.Default.BurstMode,
                            contentDescription = null,
                            tint = if (isSelected) accent else tokens.textMuted,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = tokens.textPrimary
                                )
                                Surface(
                                    color = accent.copy(alpha = 0.18f),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = mode.badge,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = accent,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = mode.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.textSecondary,
                                lineHeight = 16.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PdfToImagesSettingsCard(
    settings: PdfToImagesSettings,
    enabled: Boolean,
    onUpdateSettings: (PdfToImagesSettings) -> Unit,
    onChooseOutputFolder: () -> Unit,
    onResetOutputFolder: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = MaterialTheme.appTokens
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
        border = BorderStroke(1.dp, tokens.border),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = if (settings.mode == PdfToImagesMode.EXTRACT_ORIGINAL_IMAGES) {
                    "Extraction & Destination Settings"
                } else {
                    "Format, Resolution & Quality"
                },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = tokens.textPrimary
            )

            if (settings.mode == PdfToImagesMode.EXTRACT_ORIGINAL_IMAGES) {
                Surface(
                    color = AccentEmerald.copy(alpha = 0.10f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, AccentEmerald.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Default.HighQuality,
                            contentDescription = null,
                            tint = AccentEmerald,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Embedded JPEG streams are written untouched at original pixels without recompression. Non-JPEG or masked images are saved as lossless PNG.",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.textSecondary,
                            lineHeight = 17.sp
                        )
                    }
                }
            } else {
                // Format selector
                Text(
                    text = "Output Format",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.textSecondary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PdfToImagesFormat.values().forEach { fmt ->
                        val selected = settings.format == fmt
                        FilterChip(
                            selected = selected,
                            enabled = enabled,
                            onClick = { onUpdateSettings(settings.copy(format = fmt)) },
                            label = {
                                Text(
                                    text = fmt.label,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = tokens.primary,
                                selectedLabelColor = tokens.onPrimary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("pdf_to_images_format_${fmt.name.lowercase()}")
                        )
                    }
                }

                // Resolution selector
                Text(
                    text = "Rendering Resolution (Maintains Exact Aspect Ratio)",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.textSecondary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PdfToImagesResolution.values().forEach { res ->
                        val selected = settings.resolution == res
                        FilterChip(
                            selected = selected,
                            enabled = enabled,
                            onClick = { onUpdateSettings(settings.copy(resolution = res)) },
                            label = {
                                Text(
                                    text = res.label,
                                    fontSize = 11.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = tokens.primary,
                                selectedLabelColor = tokens.onPrimary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("pdf_to_images_res_${res.dpi}")
                        )
                    }
                }
                Text(
                    text = settings.resolution.description,
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.textMuted
                )

                // JPEG Quality slider when JPG / JPEG is selected
                if (settings.format != PdfToImagesFormat.PNG) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "JPEG Encoding Quality",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = tokens.textSecondary
                            )
                            Text(
                                text = "${settings.jpegQuality}%",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = tokens.secondary
                            )
                        }
                        Slider(
                            value = settings.jpegQuality.toFloat(),
                            enabled = enabled,
                            onValueChange = {
                                onUpdateSettings(settings.copy(jpegQuality = it.roundToInt().coerceIn(85, 100)))
                            },
                            valueRange = 85f..100f,
                            colors = SliderDefaults.colors(
                                thumbColor = tokens.primary,
                                activeTrackColor = tokens.primary
                            ),
                            modifier = Modifier.testTag("pdf_to_images_quality_slider")
                        )
                    }
                }
            }

            // Output folder selection
            Surface(
                color = tokens.surface,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, tokens.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.FolderOpen,
                        contentDescription = null,
                        tint = tokens.secondary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Output Folder",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = tokens.textPrimary
                        )
                        Text(
                            text = settings.customFolderLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("pdf_to_images_folder_label")
                        )
                    }
                    if (settings.customFolderUri != null) {
                        IconButton(
                            onClick = onResetOutputFolder,
                            enabled = enabled,
                            modifier = Modifier.testTag("pdf_to_images_reset_folder_button")
                        ) {
                            Icon(Icons.Default.RestartAlt, contentDescription = "Reset Output Folder")
                        }
                    }
                    TextButton(
                        onClick = onChooseOutputFolder,
                        enabled = enabled,
                        modifier = Modifier.testTag("pdf_to_images_choose_folder_button")
                    ) {
                        Text("Choose", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun PdfToImagesLiveProgressCard(
    progress: OperationProgress,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!progress.isRunning) return
    val tokens = MaterialTheme.appTokens

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
        border = BorderStroke(1.5.dp, CyanAccent),
        modifier = modifier
            .fillMaxWidth()
            .testTag("pdf_to_images_progress_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = progress.title.ifBlank { "Processing PDF..." },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = tokens.textPrimary
                )
                Surface(
                    color = CyanAccent.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = if (progress.total > 0) "Page ${progress.current} / ${progress.total}" else "Preparing",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = CyanAccent,
                        modifier = Modifier
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .testTag("pdf_to_images_progress_page_counter")
                    )
                }
            }

            LinearProgressIndicator(
                progress = { progress.progressFraction },
                color = CyanAccent,
                trackColor = tokens.border,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = progress.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("pdf_to_images_progress_status")
                )
                Spacer(modifier = Modifier.width(8.dp))
                OutlinedButton(
                    onClick = onCancel,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFEF4444)),
                    border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.6f)),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("pdf_to_images_cancel_button")
                ) {
                    Icon(Icons.Default.Cancel, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Cancel", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
