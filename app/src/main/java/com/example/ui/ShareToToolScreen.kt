package com.example.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ShareFileFormat
import com.example.model.ShareToolDestination
import com.example.model.ShareTransferPayload
import com.example.model.ShareTransferState
import com.example.ui.theme.appTokens
import com.example.util.FastThumbnail
import com.example.util.FileUtils
import com.example.util.ShareToToolManager
import com.example.viewmodel.PdfToolViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareToToolScreen(viewModel: PdfToolViewModel) {
    val tokens = MaterialTheme.appTokens
    val payload by viewModel.shareToToolPayload.collectAsState()
    val transferState by viewModel.shareTransferState.collectAsState()

    val destinations = remember(payload) {
        payload?.let { ShareToToolManager.getCompatibleDestinations(it) } ?: emptyList()
    }
    val isTransferring = transferState is ShareTransferState.Transferring

    val navigateBackClean: () -> Unit = {
        viewModel.clearShareToToolState()
        viewModel.navigateBack()
    }

    BackHandler(enabled = !isTransferring) {
        navigateBackClean()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Share to Tool",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = tokens.textPrimary
                        )
                        Text(
                            text = "Direct workflow transfer inside PDFZentra",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = { if (!isTransferring) navigateBackClean() },
                        enabled = !isTransferring,
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .testTag("share_to_tool_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = tokens.textPrimary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = tokens.surface,
                    titleContentColor = tokens.textPrimary
                )
            )
        },
        containerColor = tokens.background
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .navigationBarsPadding()
        ) {
            when {
                transferState is ShareTransferState.Preparing -> {
                    val prep = transferState as ShareTransferState.Preparing
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(24.dp)
                        ) {
                            CircularProgressIndicator(color = tokens.primary)
                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = prep.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = tokens.textSecondary
                            )
                        }
                    }
                }

                payload == null -> {
                    val errorMsg = (transferState as? ShareTransferState.Error)?.message
                        ?: "No compatible output file is ready for transfer."
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
                            border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.5f)),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ErrorOutline,
                                    contentDescription = "Transfer error",
                                    tint = Color(0xFFEF4444),
                                    modifier = Modifier.size(40.dp)
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = "Unable to Share File",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = tokens.textPrimary
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = errorMsg,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = tokens.textSecondary,
                                    modifier = Modifier.testTag("share_to_tool_error_message")
                                )
                                Spacer(modifier = Modifier.height(16.dp))
                                Button(
                                    onClick = navigateBackClean,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = tokens.primary,
                                        contentColor = tokens.onPrimary
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("share_to_tool_error_back_button")
                                ) {
                                    Text("Go Back", fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }

                else -> {
                    val activePayload = payload!!
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("share_to_tool_list"),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item {
                            ShareSourceSummaryCard(payload = activePayload)
                        }

                        if (transferState is ShareTransferState.Transferring) {
                            val activeDest = (transferState as ShareTransferState.Transferring).destination
                            item {
                                Card(
                                    colors = CardDefaults.cardColors(
                                        containerColor = tokens.primary.copy(alpha = 0.14f)
                                    ),
                                    border = BorderStroke(1.dp, tokens.primary.copy(alpha = 0.45f)),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("share_to_tool_transferring_indicator")
                                ) {
                                    Column(modifier = Modifier.padding(14.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(20.dp),
                                                strokeWidth = 2.5.dp,
                                                color = tokens.primary
                                            )
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Text(
                                                text = "Opening in ${activeDest.title}...",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = tokens.textPrimary
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(10.dp))
                                        LinearProgressIndicator(
                                            modifier = Modifier.fillMaxWidth(),
                                            color = tokens.primary
                                        )
                                    }
                                }
                            }
                        }

                        if (transferState is ShareTransferState.Error) {
                            val errorMsg = (transferState as ShareTransferState.Error).message
                            item {
                                Card(
                                    colors = CardDefaults.cardColors(
                                        containerColor = Color(0xFFEF4444).copy(alpha = 0.12f)
                                    ),
                                    border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.5f)),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.ErrorOutline,
                                            contentDescription = "Error",
                                            tint = Color(0xFFEF4444),
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = errorMsg,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = tokens.textPrimary,
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("share_to_tool_error_message")
                                        )
                                        TextButton(
                                            onClick = { viewModel.dismissShareToToolError() },
                                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                        ) {
                                            Text("Dismiss", color = Color(0xFFEF4444))
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp, bottom = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Choose Destination Tool",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = tokens.textPrimary
                                )
                                Surface(
                                    color = tokens.primary.copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text(
                                        text = "${destinations.size} compatible",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = tokens.secondary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }

                        if (destinations.isEmpty()) {
                            item {
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
                                    border = BorderStroke(1.dp, tokens.border),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("share_to_tool_empty_destinations")
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(20.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(
                                            text = "No compatible tools found for this file type.",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = tokens.textPrimary
                                        )
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = "Detected format: ${activePayload.detectedFormat.label}.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = tokens.textSecondary
                                        )
                                        Spacer(modifier = Modifier.height(14.dp))
                                        OutlinedButton(
                                            onClick = navigateBackClean,
                                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                        ) {
                                            Text("Back")
                                        }
                                    }
                                }
                            }
                        } else {
                            items(destinations, key = { it.id }) { destination ->
                                ShareDestinationCard(
                                    destination = destination,
                                    enabled = !isTransferring,
                                    onClick = { viewModel.executeShareToTool(destination) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShareSourceSummaryCard(payload: ShareTransferPayload) {
    val tokens = MaterialTheme.appTokens
    val formatVisual = remember(payload.detectedFormat) {
        formatVisualSpec(payload.detectedFormat)
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
        border = BorderStroke(1.dp, tokens.border),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("share_to_tool_source_card")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val thumbFile = payload.companionThumbnail
                    ?: payload.primaryFile?.takeIf {
                        payload.detectedFormat == ShareFileFormat.RASTER_IMAGE
                    }
                if (thumbFile != null && thumbFile.exists()) {
                    FastThumbnail(
                        uri = Uri.fromFile(thumbFile),
                        contentDescription = payload.displayName,
                        size = 52.dp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .border(1.dp, tokens.border, RoundedCornerShape(12.dp))
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .background(formatVisual.second.copy(alpha = 0.16f), RoundedCornerShape(12.dp))
                            .border(1.dp, formatVisual.second.copy(alpha = 0.35f), RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = formatVisual.first,
                            contentDescription = payload.detectedFormat.label,
                            tint = formatVisual.second,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = payload.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = tokens.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            color = formatVisual.second.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = payload.detectedFormat.badge,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = formatVisual.second,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Text(
                            text = buildString {
                                if (payload.fileCount > 1) append("${payload.fileCount} files • ")
                                append(FileUtils.formatFileSize(payload.totalSizeBytes))
                                if (payload.pageCount > 0) append(" • ${payload.pageCount} page(s)")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (payload.isPdfEncrypted || payload.fileCount > 1) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (payload.isPdfEncrypted) {
                        Surface(
                            color = Color(0xFFF59E0B).copy(alpha = 0.16f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = "Encrypted PDF",
                                    tint = Color(0xFFF59E0B),
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Password Protected",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFFF59E0B)
                                )
                            }
                        }
                    }
                    if (payload.fileCount > 1) {
                        val previewNames = payload.files.take(3).joinToString(", ") { it.name }
                        val overflowSuffix = if (payload.fileCount > 3) " +${payload.fileCount - 3} more" else ""
                        Text(
                            text = "$previewNames$overflowSuffix",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ShareDestinationCard(
    destination: ShareToolDestination,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val tokens = MaterialTheme.appTokens
    Card(
        shape = RoundedCornerShape(15.dp),
        colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
        border = BorderStroke(1.dp, tokens.border),
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 72.dp)
            .clickable(enabled = enabled, onClick = onClick)
            .testTag("share_dest_${destination.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .background(destination.iconTint.copy(alpha = 0.16f), RoundedCornerShape(12.dp))
                    .border(1.dp, destination.iconTint.copy(alpha = 0.35f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = destination.icon,
                    contentDescription = destination.title,
                    tint = destination.iconTint,
                    modifier = Modifier.size(24.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = destination.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = tokens.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Surface(
                        color = destination.badgeColor.copy(alpha = 0.15f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = destination.badge,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = destination.badgeColor,
                            fontSize = 10.sp,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = destination.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Box(
                modifier = Modifier
                    .size(32.dp)
                    .background(tokens.surfaceVariant, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = "Open in ${destination.title}",
                    tint = tokens.secondary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

private fun formatVisualSpec(format: ShareFileFormat): Pair<ImageVector, Color> {
    return when (format) {
        ShareFileFormat.PDF -> Icons.Default.PictureAsPdf to Color(0xFFEF4444)
        ShareFileFormat.DOCX -> Icons.Default.Description to Color(0xFF3B82F6)
        ShareFileFormat.RASTER_IMAGE -> Icons.Default.Image to Color(0xFF10B981)
        ShareFileFormat.AVIF -> Icons.Default.Collections to Color(0xFFD97706)
        ShareFileFormat.SPREADSHEET -> Icons.Default.TableChart to Color(0xFF10B981)
        ShareFileFormat.UNSUPPORTED -> Icons.Default.ErrorOutline to Color(0xFF94A3B8)
    }
}
