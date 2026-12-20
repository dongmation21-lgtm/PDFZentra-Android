package com.example.ui

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.CallMerge
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddLink
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.RecentFileMeta
import com.example.model.Screen
import com.example.model.ShareSourceOrigin
import com.example.ui.theme.AppThemeTokens
import com.example.ui.theme.appTokens
import com.example.util.FileUtils
import com.example.util.RewardedAdManager
import com.example.util.ThumbnailManager
import com.example.viewmodel.PdfToolViewModel
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val HomeHeroShape = RoundedCornerShape(20.dp)
private val HomeCardShape = RoundedCornerShape(16.dp)
private val HomeMediumShape = RoundedCornerShape(12.dp)
private val HomeSmallShape = RoundedCornerShape(10.dp)
private val HomeBadgeShape = RoundedCornerShape(6.dp)
private val HomeRecentRowPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
private val HomeListContentPadding = PaddingValues(bottom = 16.dp)

private val RewardAccentAmber = Color(0xFFF59E0B)
private val RewardAccentAmberBg = RewardAccentAmber.copy(alpha = 0.15f)
private val RewardAccentGreen = Color(0xFF10B981)
private val RewardErrorRed = Color(0xFFEF4444)

@Composable
fun HomeDashboardContent(
    viewModel: PdfToolViewModel,
    recentFiles: List<File>,
    onNavigateToRecent: () -> Unit,
    onNavigateToTools: () -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState()
) {
    val context = LocalContext.current
    val tokens = MaterialTheme.appTokens
    val recentFileMetadata by viewModel.recentFileMetadata.collectAsStateWithLifecycle()

    var fileToDelete by remember { mutableStateOf<File?>(null) }
    var fileToRename by remember { mutableStateOf<File?>(null) }
    var renameInput by remember { mutableStateOf("") }
    var renameError by remember { mutableStateOf<String?>(null) }

    val visibleRecent = remember(recentFiles) { recentFiles.take(8) }
    val featuredToolRows = remember { cachedFeaturedToolRows }
    val onFeaturedToolClick = remember(viewModel) {
        { tool: FeaturedToolItem ->
            if (tool.isScanner) {
                viewModel.startDocumentScanner()
            } else {
                viewModel.navigateTo(tool.targetScreen)
            }
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = HomeListContentPadding
    ) {
        // A. Welcome / Hero Section
        item(key = "home_hero", contentType = "hero") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                shape = HomeHeroShape,
                colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
                border = BorderStroke(1.dp, tokens.border)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(tokens.heroGradient)
                        .padding(20.dp)
                ) {
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .background(
                                        color = tokens.primary.copy(alpha = 0.2f),
                                        shape = HomeMediumShape
                                    )
                                    .border(1.dp, tokens.primary.copy(alpha = 0.4f), HomeMediumShape),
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
                                    text = "PDFZentra — PDF Editor",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = tokens.textPrimary
                                )
                                Text(
                                    text = "Professional Document Engine",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.secondary
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Text(
                            text = "Everything PDF, in One Place.",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = tokens.textPrimary
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = "Convert, compress, edit and manage your PDFs quickly and easily with disk-buffered efficiency.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = tokens.textSecondary,
                            lineHeight = 20.sp
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        // Small feature indicators
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            HeroIndicatorChip(
                                icon = Icons.Default.Description,
                                label = "$TOTAL_PDF_TOOLS_COUNT PDF Tools",
                                modifier = Modifier.weight(1f)
                            )
                            HeroIndicatorChip(
                                icon = Icons.Default.WifiOff,
                                label = "100% Offline",
                                modifier = Modifier.weight(1f)
                            )
                            HeroIndicatorChip(
                                icon = Icons.Default.Speed,
                                label = "Safe & Rapid",
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        // Rewarded Ad Card Item (startup auth, sync, and ad preloading run once after frame 1 in ViewModel)
        item(key = "home_rewarded_ad", contentType = "rewarded_ad") {
            HomeRewardedAdCard(context = context, tokens = tokens)
        }

        // B. Recent Generations Section (DIRECTLY BELOW WELCOME)
        item(key = "home_recent_section", contentType = "recent_section") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 4.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .background(tokens.primary, CircleShape)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Recent Generations",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = tokens.textPrimary
                        )
                        if (recentFiles.isNotEmpty()) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                color = tokens.primary.copy(alpha = 0.2f),
                                shape = HomeMediumShape
                            ) {
                                Text(
                                    text = "${recentFiles.size}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = tokens.secondary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    TextButton(
                        onClick = onNavigateToRecent,
                        modifier = Modifier.testTag("home_see_all_recent_button")
                    ) {
                        Text(
                            text = "See All",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = tokens.secondary
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = tokens.secondary
                        )
                    }
                }

                if (visibleRecent.isEmpty()) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        shape = HomeCardShape,
                        colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
                        border = BorderStroke(1.dp, tokens.border)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(54.dp)
                                    .background(tokens.border.copy(alpha = 0.4f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.FolderOpen,
                                    contentDescription = null,
                                    tint = tokens.textSecondary,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "No recent files yet.",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = tokens.textPrimary
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Your generated PDFs and archives will appear here.",
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.textSecondary
                            )
                        }
                    }
                } else {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = HomeRecentRowPadding,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(
                            items = visibleRecent,
                            key = { it.absolutePath },
                            contentType = { "home_recent_card" }
                        ) { file ->
                            HomeRecentFileCard(
                                file = file,
                                meta = recentFileMetadata[file.absolutePath],
                                context = context,
                                onOpen = {
                                    val mime = homeMimeForFile(file)
                                    try {
                                        context.startActivity(FileUtils.getViewIntent(context, file, mime))
                                    } catch (_: Exception) {}
                                },
                                onShare = {
                                    val mime = homeMimeForFile(file)
                                    try {
                                        context.startActivity(FileUtils.getShareIntent(context, file, mime))
                                    } catch (_: Exception) {}
                                },
                                onRename = {
                                    fileToRename = file
                                    renameInput = file.nameWithoutExtension
                                    renameError = null
                                },
                                onDelete = { fileToDelete = file },
                                onShareToTool = {
                                    viewModel.openShareToToolForFiles(
                                        files = listOf(file),
                                        displayNameOverride = file.name,
                                        origin = ShareSourceOrigin.RECENT_GENERATIONS
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }

        // C. PDF Tools Section Header (BELOW RECENT GENERATIONS)
        item(key = "home_tools_header", contentType = "section_header") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .background(RewardAccentGreen, CircleShape)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "PDF Tools",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = tokens.textPrimary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            color = tokens.surfaceVariant,
                            shape = HomeMediumShape,
                            border = BorderStroke(1.dp, tokens.border)
                        ) {
                            Text(
                                text = "$TOTAL_PDF_TOOLS_COUNT Total",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = tokens.textSecondary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }

                    TextButton(
                        onClick = onNavigateToTools,
                        modifier = Modifier.testTag("home_see_all_tools_button")
                    ) {
                        Text(
                            text = "See All",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = tokens.secondary
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = tokens.secondary
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
            }
        }

        // Emitted as individual LazyColumn items so off-screen featured rows are composed lazily.
        itemsIndexed(
            items = featuredToolRows,
            key = { _, row -> row.first().id },
            contentType = { _, _ -> "featured_tool_row" }
        ) { _, rowTools ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                rowTools.forEach { tool ->
                    FeaturedToolCard(
                        tool = tool,
                        onToolClick = onFeaturedToolClick,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        item(key = "home_tools_bottom_spacer", contentType = "spacer") {
            Spacer(modifier = Modifier.height(8.dp))
        }
    }

    // Dialog: Delete confirmation
    if (fileToDelete != null) {
        val target = fileToDelete!!
        AlertDialog(
            onDismissRequest = { fileToDelete = null },
            title = {
                Text(text = "Delete File?", fontWeight = FontWeight.Bold)
            },
            text = {
                Text(text = "Are you sure you want to permanently delete\n${target.name}?\n\nOriginal photos and documents will remain untouched.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteRecentFile(target)
                        fileToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RewardErrorRed),
                    modifier = Modifier.testTag("confirm_delete_recent_button")
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { fileToDelete = null }
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    // Dialog: Rename file
    if (fileToRename != null) {
        val target = fileToRename!!
        AlertDialog(
            onDismissRequest = { fileToRename = null },
            title = {
                Text(text = "Rename File", fontWeight = FontWeight.Bold)
            },
            text = {
                Column {
                    Text(
                        text = "Enter a new filename for this document:",
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.textSecondary
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = renameInput,
                        onValueChange = {
                            renameInput = it
                            renameError = null
                        },
                        label = { Text("Filename") },
                        singleLine = true,
                        isError = renameError != null,
                        supportingText = renameError?.let { { Text(it, color = RewardErrorRed) } },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = tokens.secondary,
                            unfocusedBorderColor = tokens.border
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("rename_file_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val input = renameInput.trim()
                        if (input.isBlank()) {
                            renameError = "Filename cannot be empty"
                            return@Button
                        }
                        viewModel.renameRecentFile(target, input) { success, msg ->
                            if (success) {
                                fileToRename = null
                            } else {
                                renameError = msg
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = tokens.primary,
                        contentColor = tokens.onPrimary
                    ),
                    modifier = Modifier.testTag("confirm_rename_button")
                ) {
                    Text("Rename")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { fileToRename = null }
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun HomeRewardedAdCard(
    context: Context,
    tokens: AppThemeTokens
) {
    val rewardStatus by RewardedAdManager.rewardStatus.collectAsStateWithLifecycle()
    val activity = remember(context) { context as? Activity }
    val cardBorder = remember(tokens.secondary) { BorderStroke(1.dp, tokens.secondary.copy(alpha = 0.5f)) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .testTag("rewarded_ad_card"),
        shape = HomeCardShape,
        colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
        border = cardBorder
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .background(RewardAccentAmberBg, HomeSmallShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.CardGiftcard,
                            contentDescription = null,
                            tint = RewardAccentAmber,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "Free Tool Uses Reward",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = tokens.textPrimary
                        )
                        Text(
                            text = if (rewardStatus.isExpired) {
                                "Watch ad: +5 (1st) or +10 (2nd -> 15 total)"
                            } else {
                                "${rewardStatus.remainingUses} Uses • ${rewardStatus.remainingTimeFormatted}"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Button(
                    onClick = {
                        if (activity != null) {
                            RewardedAdManager.showAd(
                                activity = activity,
                                onRewardEarned = { _, _ -> },
                                onAdDismissed = {},
                                onAdFailedToShow = {}
                            )
                        }
                    },
                    enabled = !rewardStatus.isLoading,
                    colors = ButtonDefaults.buttonColors(containerColor = RewardAccentGreen),
                    shape = HomeSmallShape,
                    modifier = Modifier.testTag("watch_rewarded_ad_button")
                ) {
                    Text(
                        text = if (rewardStatus.isLoading) "Loading..." else "Watch Ad",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }

            if (rewardStatus.errorMessage != null) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = rewardStatus.errorMessage!!,
                    style = MaterialTheme.typography.labelSmall,
                    color = RewardErrorRed
                )
            }
        }
    }
}

private fun homeMimeForFile(file: File): String = when {
    file.name.endsWith(".docx", ignoreCase = true) ->
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    file.name.endsWith(".zip", ignoreCase = true) ->
        "application/zip"
    else -> "application/pdf"
}

@Immutable
private data class FeaturedToolItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val badge: String,
    val badgeColor: Color,
    val badgeBgColor: Color,
    val badgeBorderColor: Color,
    val icon: ImageVector,
    val iconTint: Color,
    val iconBgColor: Color,
    val iconBorderColor: Color,
    val testTag: String,
    val targetScreen: Screen,
    val isScanner: Boolean = false
)

private fun featuredTool(
    id: String,
    title: String,
    subtitle: String,
    badge: String,
    badgeColor: Color,
    icon: ImageVector,
    iconTint: Color,
    testTag: String,
    targetScreen: Screen,
    isScanner: Boolean = false
): FeaturedToolItem = FeaturedToolItem(
    id = id,
    title = title,
    subtitle = subtitle,
    badge = badge,
    badgeColor = badgeColor,
    badgeBgColor = badgeColor.copy(alpha = 0.15f),
    badgeBorderColor = badgeColor.copy(alpha = 0.3f),
    icon = icon,
    iconTint = iconTint,
    iconBgColor = iconTint.copy(alpha = 0.15f),
    iconBorderColor = iconTint.copy(alpha = 0.3f),
    testTag = testTag,
    targetScreen = targetScreen,
    isScanner = isScanner
)

private val cachedFeaturedToolRows: List<List<FeaturedToolItem>> by lazy(LazyThreadSafetyMode.PUBLICATION) {
    listOf(
        featuredTool(
            id = "image_to_pdf",
            title = "Image to PDF",
            subtitle = "Lossless original dimensions & zero border margins.",
            badge = "Featured",
            badgeColor = Color(0xFF10B981),
            icon = Icons.Default.Image,
            iconTint = Color(0xFF10B981),
            testTag = "home_feat_image_to_pdf",
            targetScreen = Screen.IMAGE_TO_PDF
        ),
        featuredTool(
            id = "image_compression",
            title = "Image Compress",
            subtitle = "Adjustable quality & streaming disk savings.",
            badge = "Batch",
            badgeColor = Color(0xFF6366F1),
            icon = Icons.Default.Compress,
            iconTint = Color(0xFF6366F1),
            testTag = "home_feat_image_compress",
            targetScreen = Screen.IMAGE_COMPRESSION
        ),
        featuredTool(
            id = "merge_pdf",
            title = "Merge PDF",
            subtitle = "Combine multi-gigabyte documents safely.",
            badge = "Multi-file",
            badgeColor = Color(0xFFEF4444),
            icon = Icons.AutoMirrored.Filled.CallMerge,
            iconTint = Color(0xFFEF4444),
            testTag = "home_feat_merge_pdf",
            targetScreen = Screen.MERGE_PDF
        ),
        featuredTool(
            id = "hyperlink_tool",
            title = "Hyperlink Tool",
            subtitle = "Embed interactive clickable links into pages.",
            badge = "Interactive",
            badgeColor = Color(0xFF0284C7),
            icon = Icons.Default.AddLink,
            iconTint = Color(0xFF0284C7),
            testTag = "home_feat_hyperlink",
            targetScreen = Screen.HYPERLINK_TOOL
        ),
        featuredTool(
            id = "doc_scanner",
            title = "Doc Scanner",
            subtitle = "Camera capture with 4-corner perspective warp.",
            badge = "Camera Warp",
            badgeColor = Color(0xFF14B8A6),
            icon = Icons.Default.DocumentScanner,
            iconTint = Color(0xFF14B8A6),
            testTag = "home_feat_doc_scanner",
            targetScreen = Screen.DOCUMENT_SCANNER_CAMERA,
            isScanner = true
        ),
        featuredTool(
            id = "word_converter",
            title = "PDF ↔ Word",
            subtitle = "Genuine editable DOCX conversion pipeline.",
            badge = "DOCX ↔ PDF",
            badgeColor = Color(0xFF3B82F6),
            icon = Icons.Default.SwapHoriz,
            iconTint = Color(0xFF3B82F6),
            testTag = "home_feat_word_converter",
            targetScreen = Screen.WORD_CONVERTER
        ),
        featuredTool(
            id = "pdf_to_excel",
            title = "PDF to Excel",
            subtitle = "Convert PDF tables and documents into genuine editable spreadsheets.",
            badge = "PDF to XLSX",
            badgeColor = Color(0xFF059669),
            icon = Icons.Default.TableChart,
            iconTint = Color(0xFF059669),
            testTag = "home_feat_pdf_to_excel",
            targetScreen = Screen.PDF_TO_EXCEL
        ),
        featuredTool(
            id = "ocr_pdf",
            title = "OCR PDF",
            subtitle = "Convert scanned PDFs into searchable documents.",
            badge = "Searchable",
            badgeColor = Color(0xFF7C3AED),
            icon = Icons.Default.DocumentScanner,
            iconTint = Color(0xFF7C3AED),
            testTag = "home_feat_ocr_pdf",
            targetScreen = Screen.OCR_PDF
        ),
        featuredTool(
            id = "add_page_numbers",
            title = "Add Page Numbers",
            subtitle = "Insert professional headers or footers with customizable numbering.",
            badge = "Numbering",
            badgeColor = Color(0xFF2563EB),
            icon = Icons.Default.Edit,
            iconTint = Color(0xFF2563EB),
            testTag = "home_feat_add_page_numbers",
            targetScreen = Screen.ADD_PAGE_NUMBERS
        ),
        featuredTool(
            id = "excel_to_pdf",
            title = "Excel to PDF",
            subtitle = "Convert spreadsheets (.xlsx, .xls, .csv) to vector PDF.",
            badge = "XLSX + CSV",
            badgeColor = Color(0xFF10B981),
            icon = Icons.Default.TableChart,
            iconTint = Color(0xFF10B981),
            testTag = "home_feat_excel_to_pdf",
            targetScreen = Screen.EXCEL_TO_PDF
        ),
        featuredTool(
            id = "pdf_to_images",
            title = "PDF to Images",
            subtitle = "Extract original images untouched or render full pages.",
            badge = "Extract + PNG",
            badgeColor = Color(0xFF06B6D4),
            icon = Icons.Default.PhotoLibrary,
            iconTint = Color(0xFF06B6D4),
            testTag = "home_feat_pdf_to_images",
            targetScreen = Screen.PDF_TO_IMAGES
        )
    ).chunked(2)
}

@Composable
private fun HeroIndicatorChip(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier
) {
    val tokens = MaterialTheme.appTokens
    Row(
        modifier = modifier
            .background(tokens.cardBackground.copy(alpha = 0.85f), HomeSmallShape)
            .border(1.dp, tokens.border.copy(alpha = 0.7f), HomeSmallShape)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tokens.secondary,
            modifier = Modifier.size(14.dp)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = tokens.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun HomeRecentFileCard(
    file: File,
    meta: RecentFileMeta?,
    context: Context,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onShareToTool: () -> Unit
) {
    val tokens = MaterialTheme.appTokens
    val appContext = remember(context) { context.applicationContext ?: context }
    val isDocx = file.name.endsWith(".docx", ignoreCase = true)
    val isZip = file.name.endsWith(".zip", ignoreCase = true)
    val lastModified = meta?.lastModified ?: remember(file.absolutePath) { file.lastModified() }

    var thumbnailBitmap by remember(file.absolutePath, lastModified) {
        mutableStateOf<Bitmap?>(
            if (!isDocx && !isZip) {
                ThumbnailManager.getCachedThumbnailForFile(file.absolutePath, lastModified)
            } else {
                null
            }
        )
    }

    LaunchedEffect(file.absolutePath, lastModified) {
        if (!isDocx && !isZip) {
            val current = thumbnailBitmap
            if (current == null || current.isRecycled) {
                thumbnailBitmap = ThumbnailManager.loadThumbnailForFile(appContext, file)
            }
        }
    }

    val dateStr = meta?.formattedDate ?: remember(file.absolutePath, lastModified) {
        SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(lastModified))
    }
    val sizeStr = meta?.formattedSize ?: remember(file.absolutePath, lastModified) {
        FileUtils.formatFileSize(file.length())
    }

    Card(
        modifier = Modifier
            .width(220.dp)
            .clickable(onClick = onOpen)
            .testTag("home_recent_item_${file.name}"),
        shape = HomeCardShape,
        colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
        border = BorderStroke(1.dp, tokens.border)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            // Thumbnail preview / icon
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(110.dp)
                    .clip(HomeMediumShape)
                    .background(tokens.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                val bm = thumbnailBitmap
                if (bm != null && !bm.isRecycled) {
                    val imageBitmap = remember(bm) { bm.asImageBitmap() }
                    Image(
                        bitmap = imageBitmap,
                        contentDescription = "Thumbnail for ${file.name}",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    val accentColor = when {
                        isZip -> RewardAccentAmber
                        isDocx -> tokens.secondary
                        else -> RewardErrorRed
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = when {
                                isZip -> Icons.Default.FolderZip
                                isDocx -> Icons.Default.Description
                                else -> Icons.Default.PictureAsPdf
                            },
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(36.dp)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = when {
                                isZip -> "ZIP ARCHIVE"
                                isDocx -> "WORD DOCX"
                                else -> "PDF DOCUMENT"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.textSecondary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // File type badge
                val badgeAccent = when {
                    isZip -> RewardAccentAmber
                    isDocx -> tokens.secondary
                    else -> RewardErrorRed
                }
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp),
                    color = badgeAccent.copy(alpha = 0.9f),
                    shape = HomeBadgeShape
                ) {
                    Text(
                        text = when {
                            isZip -> "ZIP"
                            isDocx -> "DOCX"
                            else -> "PDF"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // File Name
            Text(
                text = file.name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = tokens.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(2.dp))

            // Meta info
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = sizeStr,
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.secondary,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = dateStr,
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.textSecondary
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Action buttons row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(
                        onClick = onShare,
                        modifier = Modifier.size(28.dp).testTag("recent_share_${file.name}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = "Share",
                            tint = tokens.textSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    IconButton(
                        onClick = onRename,
                        modifier = Modifier.size(28.dp).testTag("recent_rename_${file.name}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = "Rename",
                            tint = tokens.textSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.size(28.dp).testTag("recent_delete_${file.name}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = "Delete",
                            tint = RewardErrorRed,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                IconButton(
                    onClick = onOpen,
                    modifier = Modifier.size(28.dp).testTag("recent_open_${file.name}")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = "Open",
                        tint = tokens.secondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            if (!isZip) {
                Spacer(modifier = Modifier.height(8.dp))

                FilledTonalButton(
                    onClick = onShareToTool,
                    shape = HomeSmallShape,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("recent_share_to_tool_${file.name}")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = null,
                        tint = tokens.primary,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Share to Tool",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun FeaturedToolCard(
    tool: FeaturedToolItem,
    onToolClick: (FeaturedToolItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = MaterialTheme.appTokens
    val handleClick = remember(tool.id, onToolClick) { { onToolClick(tool) } }

    Column(
        modifier = modifier
            .clip(HomeCardShape)
            .background(tokens.cardBackground)
            .border(1.dp, tokens.border, HomeCardShape)
            .clickable(onClick = handleClick)
            .testTag(tool.testTag)
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .background(tool.iconBgColor, HomeMediumShape)
                    .border(1.dp, tool.iconBorderColor, HomeMediumShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = tool.icon,
                    contentDescription = null,
                    tint = tool.iconTint,
                    modifier = Modifier.size(24.dp)
                )
            }

            Box(
                modifier = Modifier
                    .background(tool.badgeBgColor, HomeBadgeShape)
                    .border(1.dp, tool.badgeBorderColor, HomeBadgeShape)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = tool.badge,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = tool.badgeColor
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = tool.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = tokens.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = tool.subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = tokens.textSecondary,
            lineHeight = 16.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
