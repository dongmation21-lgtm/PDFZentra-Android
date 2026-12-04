package com.example.ui.components

import android.content.Context
import android.net.Uri
import android.os.Build
import android.view.Gravity
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.example.model.AppTheme
import com.example.model.CompletionDialogButtonStyle
import com.example.model.CompletionDialogConfig
import com.example.model.CompletionDialogPosition
import com.example.model.CompletionDialogThemeMode
import com.example.model.OperationResult
import com.example.ui.theme.AccentEmerald
import com.example.ui.theme.appTokens
import com.example.util.FastThumbnail
import com.example.util.FileUtils
import java.io.File
import kotlin.math.roundToInt

data class HybridGlassStyle(
    val effectiveTheme: AppTheme,
    val baseGradient: Brush,
    val frostDepthBrush: Brush,
    val specularHighlightBrush: Brush,
    val radialHighlightColor: Color,
    val hairlineBorderBrush: Brush,
    val titleColor: Color,
    val bodyColor: Color,
    val mutedColor: Color,
    val accentColor: Color,
    val badgeContainerColor: Color,
    val badgeBorderColor: Color,
    val badgeIconColor: Color,
    val fileCardContainerColor: Color,
    val fileCardBorderColor: Color,
    val primaryBtnContainer: Color,
    val primaryBtnContent: Color,
    val tonalBtnContainer: Color,
    val tonalBtnContent: Color,
    val tonalBtnBorder: Color,
    val outlinedBtnContainer: Color,
    val outlinedBtnContent: Color,
    val outlinedBtnBorder: Color,
    val windowDimAmount: Float
)

fun resolveHybridGlassTheme(
    currentAppTheme: AppTheme,
    config: CompletionDialogConfig
): AppTheme {
    return when (config.themeMode) {
        CompletionDialogThemeMode.AUTOMATIC -> currentAppTheme
        CompletionDialogThemeMode.DARK_BLUE -> AppTheme.DARK_BLUE
        CompletionDialogThemeMode.LIGHT_PROFESSIONAL -> AppTheme.LIGHT_PROFESSIONAL
        CompletionDialogThemeMode.GOLD_RED -> AppTheme.GOLD_RED
        CompletionDialogThemeMode.EMERALD_GRAPHITE -> AppTheme.EMERALD_GRAPHITE
    }
}

fun hybridGlassStyleFor(
    effectiveTheme: AppTheme,
    config: CompletionDialogConfig
): HybridGlassStyle {
    val opacity = (config.backgroundOpacityPercent.coerceIn(45, 100) / 100f)
    val blurFactor = (config.backgroundBlurPercent.coerceIn(0, 100) / 100f)

    return when (effectiveTheme) {
        AppTheme.DARK_BLUE -> {
            val topAlpha = opacity
            val bottomAlpha = (opacity + 0.03f).coerceAtMost(0.95f)
            val frostAlpha = 0.05f + 0.07f * blurFactor
            HybridGlassStyle(
                effectiveTheme = effectiveTheme,
                baseGradient = Brush.linearGradient(
                    listOf(
                        Color(0xFF172C59).copy(alpha = topAlpha),
                        Color(0xFF0E1D3E).copy(alpha = opacity),
                        Color(0xFF09142B).copy(alpha = bottomAlpha)
                    )
                ),
                frostDepthBrush = Brush.verticalGradient(
                    listOf(
                        Color(0xFF60A5FA).copy(alpha = frostAlpha),
                        Color(0xFF1E3A8A).copy(alpha = frostAlpha * 0.45f),
                        Color.Transparent
                    )
                ),
                specularHighlightBrush = Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.14f),
                        Color(0xFF93C5FD).copy(alpha = 0.05f),
                        Color.Transparent
                    )
                ),
                radialHighlightColor = Color(0xFF3B82F6).copy(alpha = 0.11f),
                hairlineBorderBrush = Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = 0.24f),
                        Color(0xFF60A5FA).copy(alpha = 0.16f),
                        Color.White.copy(alpha = 0.05f)
                    )
                ),
                titleColor = Color(0xFFF8FAFF),
                bodyColor = Color(0xFFD5E1F5),
                mutedColor = Color(0xFF9BB0D1),
                accentColor = Color(0xFF60A5FA),
                badgeContainerColor = Color(0xFF10B981).copy(alpha = 0.20f),
                badgeBorderColor = Color(0xFF34D399).copy(alpha = 0.42f),
                badgeIconColor = Color(0xFF34D399),
                fileCardContainerColor = Color(0xFF1B3160).copy(alpha = 0.56f),
                fileCardBorderColor = Color(0xFF60A5FA).copy(alpha = 0.20f),
                primaryBtnContainer = Color(0xFF2864E8),
                primaryBtnContent = Color.White,
                tonalBtnContainer = Color(0xFF1D386E).copy(alpha = 0.90f),
                tonalBtnContent = Color(0xFFF1F5FF),
                tonalBtnBorder = Color(0xFF60A5FA).copy(alpha = 0.34f),
                outlinedBtnContainer = Color(0xFF13254A).copy(alpha = 0.80f),
                outlinedBtnContent = Color(0xFFEAF1FF),
                outlinedBtnBorder = Color(0xFF93C5FD).copy(alpha = 0.28f),
                windowDimAmount = 0.24f
            )
        }

        AppTheme.LIGHT_PROFESSIONAL -> {
            val topAlpha = (opacity + 0.03f).coerceAtMost(0.94f)
            val bottomAlpha = (opacity - 0.02f).coerceAtLeast(0.45f)
            val frostAlpha = 0.16f + 0.14f * blurFactor
            HybridGlassStyle(
                effectiveTheme = effectiveTheme,
                baseGradient = Brush.linearGradient(
                    listOf(
                        Color(0xFFFFFFFF).copy(alpha = topAlpha),
                        Color(0xFFF8FAFC).copy(alpha = opacity),
                        Color(0xFFEFF6FF).copy(alpha = bottomAlpha)
                    )
                ),
                frostDepthBrush = Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = frostAlpha),
                        Color(0xFFDBEAFE).copy(alpha = 0.10f + 0.08f * blurFactor),
                        Color.Transparent
                    )
                ),
                specularHighlightBrush = Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.52f),
                        Color.White.copy(alpha = 0.16f),
                        Color.Transparent
                    )
                ),
                radialHighlightColor = Color(0xFF93C5FD).copy(alpha = 0.14f),
                hairlineBorderBrush = Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = 0.82f),
                        Color(0xFF94A3B8).copy(alpha = 0.24f),
                        Color(0xFFCBD5E1).copy(alpha = 0.18f)
                    )
                ),
                titleColor = Color(0xFF0F172A),
                bodyColor = Color(0xFF334155),
                mutedColor = Color(0xFF64748B),
                accentColor = Color(0xFF1D4ED8),
                badgeContainerColor = Color(0xFF10B981).copy(alpha = 0.14f),
                badgeBorderColor = Color(0xFF059669).copy(alpha = 0.32f),
                badgeIconColor = Color(0xFF059669),
                fileCardContainerColor = Color(0xFFF1F5F9).copy(alpha = 0.84f),
                fileCardBorderColor = Color(0xFF94A3B8).copy(alpha = 0.28f),
                primaryBtnContainer = Color(0xFF1D4ED8),
                primaryBtnContent = Color.White,
                tonalBtnContainer = Color(0xFFDBEAFE).copy(alpha = 0.94f),
                tonalBtnContent = Color(0xFF1E3A8A),
                tonalBtnBorder = Color(0xFF3B82F6).copy(alpha = 0.28f),
                outlinedBtnContainer = Color(0xFFFFFFFF).copy(alpha = 0.90f),
                outlinedBtnContent = Color(0xFF0F172A),
                outlinedBtnBorder = Color(0xFF94A3B8).copy(alpha = 0.45f),
                windowDimAmount = 0.16f
            )
        }

        AppTheme.GOLD_RED -> {
            val topAlpha = opacity
            val bottomAlpha = (opacity + 0.03f).coerceAtMost(0.95f)
            val frostAlpha = 0.05f + 0.06f * blurFactor
            HybridGlassStyle(
                effectiveTheme = effectiveTheme,
                baseGradient = Brush.linearGradient(
                    listOf(
                        Color(0xFF2D1B18).copy(alpha = topAlpha),
                        Color(0xFF1D1312).copy(alpha = opacity),
                        Color(0xFF130B0B).copy(alpha = bottomAlpha)
                    )
                ),
                frostDepthBrush = Brush.verticalGradient(
                    listOf(
                        Color(0xFFF59E0B).copy(alpha = frostAlpha),
                        Color(0xFFDC2626).copy(alpha = frostAlpha * 0.35f),
                        Color.Transparent
                    )
                ),
                specularHighlightBrush = Brush.verticalGradient(
                    listOf(
                        Color(0xFFFDE68A).copy(alpha = 0.12f),
                        Color.White.copy(alpha = 0.05f),
                        Color.Transparent
                    )
                ),
                radialHighlightColor = Color(0xFFF59E0B).copy(alpha = 0.10f),
                hairlineBorderBrush = Brush.linearGradient(
                    listOf(
                        Color(0xFFFDE68A).copy(alpha = 0.26f),
                        Color(0xFFDC2626).copy(alpha = 0.16f),
                        Color.White.copy(alpha = 0.05f)
                    )
                ),
                titleColor = Color(0xFFFFFBEB),
                bodyColor = Color(0xFFE7D7C9),
                mutedColor = Color(0xFFB5A191),
                accentColor = Color(0xFFFBBF24),
                badgeContainerColor = Color(0xFF10B981).copy(alpha = 0.18f),
                badgeBorderColor = Color(0xFF34D399).copy(alpha = 0.38f),
                badgeIconColor = Color(0xFF34D399),
                fileCardContainerColor = Color(0xFF2F1E1B).copy(alpha = 0.65f),
                fileCardBorderColor = Color(0xFFF59E0B).copy(alpha = 0.24f),
                primaryBtnContainer = Color(0xFFF59E0B),
                primaryBtnContent = Color(0xFF1A1208),
                tonalBtnContainer = Color(0xFF42221C).copy(alpha = 0.90f),
                tonalBtnContent = Color(0xFFFFFBEB),
                tonalBtnBorder = Color(0xFFF59E0B).copy(alpha = 0.32f),
                outlinedBtnContainer = Color(0xFF261816).copy(alpha = 0.84f),
                outlinedBtnContent = Color(0xFFFFF7E6),
                outlinedBtnBorder = Color(0xFFF59E0B).copy(alpha = 0.30f),
                windowDimAmount = 0.25f
            )
        }

        AppTheme.EMERALD_GRAPHITE -> {
            val topAlpha = opacity
            val bottomAlpha = (opacity + 0.03f).coerceAtMost(0.95f)
            val frostAlpha = 0.05f + 0.06f * blurFactor
            HybridGlassStyle(
                effectiveTheme = effectiveTheme,
                baseGradient = Brush.linearGradient(
                    listOf(
                        Color(0xFF1D2824).copy(alpha = topAlpha),
                        Color(0xFF151D1A).copy(alpha = opacity),
                        Color(0xFF0E1412).copy(alpha = bottomAlpha)
                    )
                ),
                frostDepthBrush = Brush.verticalGradient(
                    listOf(
                        Color(0xFF14B8A6).copy(alpha = frostAlpha),
                        Color(0xFF059669).copy(alpha = frostAlpha * 0.45f),
                        Color.Transparent
                    )
                ),
                specularHighlightBrush = Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.12f),
                        Color(0xFF5EEAD4).copy(alpha = 0.05f),
                        Color.Transparent
                    )
                ),
                radialHighlightColor = Color(0xFF14B8A6).copy(alpha = 0.10f),
                hairlineBorderBrush = Brush.linearGradient(
                    listOf(
                        Color(0xFF5EEAD4).copy(alpha = 0.24f),
                        Color(0xFF10B981).copy(alpha = 0.16f),
                        Color.White.copy(alpha = 0.05f)
                    )
                ),
                titleColor = Color(0xFFF3F7F5),
                bodyColor = Color(0xFFC8D6D0),
                mutedColor = Color(0xFF93A69E),
                accentColor = Color(0xFF14B8A6),
                badgeContainerColor = AccentEmerald.copy(alpha = 0.20f),
                badgeBorderColor = Color(0xFF34D399).copy(alpha = 0.42f),
                badgeIconColor = Color(0xFF34D399),
                fileCardContainerColor = Color(0xFF202B27).copy(alpha = 0.65f),
                fileCardBorderColor = Color(0xFF14B8A6).copy(alpha = 0.22f),
                primaryBtnContainer = Color(0xFF059669),
                primaryBtnContent = Color.White,
                tonalBtnContainer = Color(0xFF1A342C).copy(alpha = 0.90f),
                tonalBtnContent = Color(0xFFF3F7F5),
                tonalBtnBorder = Color(0xFF14B8A6).copy(alpha = 0.34f),
                outlinedBtnContainer = Color(0xFF1A221F).copy(alpha = 0.84f),
                outlinedBtnContent = Color(0xFFF3F7F5),
                outlinedBtnBorder = Color(0xFF5EEAD4).copy(alpha = 0.26f),
                windowDimAmount = 0.24f
            )
        }
    }
}

@Composable
fun OperationResultDialog(
    result: OperationResult?,
    onShareToTool: ((OperationResult) -> Unit)? = null,
    config: CompletionDialogConfig = CompletionDialogConfig(),
    onDismiss: () -> Unit
) {
    if (result == null) return
    val context = LocalContext.current
    val density = LocalDensity.current
    val tokens = MaterialTheme.appTokens
    val effectiveTheme = remember(tokens.theme, config.themeMode) {
        resolveHybridGlassTheme(tokens.theme, config)
    }
    val glassStyle = remember(effectiveTheme, config) {
        hybridGlassStyleFor(effectiveTheme, config)
    }

    val outputFiles = if (result.compressedFiles.isNotEmpty()) {
        result.compressedFiles.filter { it.exists() }
    } else {
        listOfNotNull(result.file?.takeIf { it.exists() })
    }
    val primaryFile = outputFiles.firstOrNull() ?: result.file
    val mimeType = detectMimeType(primaryFile)

    val saveAsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(mimeType)
    ) { destinationUri: Uri? ->
        if (destinationUri != null && primaryFile != null && primaryFile.exists()) {
            try {
                context.contentResolver.openOutputStream(destinationUri)?.use { out ->
                    primaryFile.inputStream().use { input ->
                        input.copyTo(out)
                    }
                }
                Toast.makeText(context, "Saved to chosen location!", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, "Failed to save: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = true
        )
    ) {
        // Native Android behind-dialog blur + transparent backdrop for Clean Hybrid Glass
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        val blurRadiusPx = remember(config.backgroundBlurPercent, density) {
            ((config.backgroundBlurPercent.coerceIn(0, 100) / 100f) * 72f * density.density)
                .roundToInt()
                .coerceIn(0, 80)
        }
        SideEffect {
            dialogWindow?.let { window ->
                try {
                    window.setBackgroundDrawableResource(android.R.color.transparent)
                    window.setDimAmount(glassStyle.windowDimAmount)
                    window.setGravity(
                        when (config.position) {
                            CompletionDialogPosition.TOP -> Gravity.TOP or Gravity.CENTER_HORIZONTAL
                            CompletionDialogPosition.CENTER -> Gravity.CENTER
                            CompletionDialogPosition.BOTTOM -> Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                        }
                    )
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
                        val blurSupported = try {
                            wm?.isCrossWindowBlurEnabled == true
                        } catch (_: Throwable) {
                            false
                        }
                        if (blurSupported && blurRadiusPx > 0) {
                            window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                            val lp = window.attributes
                            lp.blurBehindRadius = blurRadiusPx
                            window.attributes = lp
                            window.setBackgroundBlurRadius(blurRadiusPx)
                        } else {
                            window.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                            val lp = window.attributes
                            lp.blurBehindRadius = 0
                            window.attributes = lp
                            window.setBackgroundBlurRadius(0)
                        }
                    }
                } catch (_: Throwable) {
                    // Graceful fallback when running under headless test runners or OEMs blocking blur flags
                }
            }
        }

        val widthFraction = (config.widthPercent.coerceIn(70, 96) / 100f)
        val verticalOuterPad = if (config.position == CompletionDialogPosition.CENTER) 12.dp else 28.dp
        val contentPadding = if (config.compactSpacing) 14.dp else 20.dp
        val sectionGap = if (config.compactSpacing) 8.dp else 12.dp
        val buttonGap = if (config.compactSpacing) 6.dp else 8.dp

        Box(
            modifier = Modifier
                .fillMaxWidth(widthFraction)
                .widthIn(max = 520.dp)
                .padding(vertical = verticalOuterPad)
        ) {
            CleanHybridGlassSurface(
                glassStyle = glassStyle,
                cornerRadius = config.cornerRadiusDp.dp,
                minHeight = config.preferredHeightDp.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("result_glass_surface")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = contentPadding, vertical = contentPadding),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Success Badge
                    Box(
                        modifier = Modifier
                            .size(if (config.compactSpacing) 42.dp else 48.dp)
                            .background(glassStyle.badgeContainerColor, CircleShape)
                            .border(0.8.dp, glassStyle.badgeBorderColor, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Success",
                            tint = glassStyle.badgeIconColor,
                            modifier = Modifier.size(if (config.compactSpacing) 24.dp else 28.dp)
                        )
                    }

                    if (config.showSuccessTitle) {
                        Spacer(modifier = Modifier.height(if (config.compactSpacing) 8.dp else 10.dp))
                        Text(
                            text = result.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = glassStyle.titleColor,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.testTag("result_success_title")
                        )
                    }

                    Spacer(modifier = Modifier.height(if (config.compactSpacing) 4.dp else 6.dp))

                    Text(
                        text = result.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = glassStyle.bodyColor,
                        textAlign = TextAlign.Center
                    )

                    // File Information Glass Micro-Card
                    if (config.showFileInfo && primaryFile != null && primaryFile.exists()) {
                        Spacer(modifier = Modifier.height(sectionGap))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(glassStyle.fileCardContainerColor)
                                .border(0.75.dp, glassStyle.fileCardBorderColor, RoundedCornerShape(14.dp))
                                .padding(if (config.compactSpacing) 10.dp else 12.dp)
                                .testTag("result_file_info_card")
                        ) {
                            Column {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (result.companionThumbnail != null && result.companionThumbnail.exists()) {
                                        FastThumbnail(
                                            uri = Uri.fromFile(result.companionThumbnail),
                                            contentDescription = "Companion Thumbnail",
                                            size = 44.dp,
                                            modifier = Modifier.clip(RoundedCornerShape(8.dp))
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                    }

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (outputFiles.size > 1) {
                                                "${outputFiles.size} output files (${primaryFile.name}, ...)"
                                            } else {
                                                primaryFile.name
                                            },
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = glassStyle.titleColor,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = "Size: ${FileUtils.formatFileSize(result.fileSizeBytes)}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = glassStyle.mutedColor
                                            )
                                            if (result.pageCount > 0) {
                                                Text(
                                                    text = "${result.pageCount} page(s)",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = glassStyle.accentColor
                                                )
                                            }
                                        }
                                    }
                                }

                                if (result.companionThumbnail != null && result.companionThumbnail.exists()) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Default.PhotoLibrary,
                                            contentDescription = null,
                                            tint = glassStyle.accentColor,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = "Cover thumbnail companion associated",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = glassStyle.accentColor,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(sectionGap + 2.dp))

                    if (outputFiles.isNotEmpty() && primaryFile != null) {
                        // 1. Primary Action: Share to Tool
                        if (onShareToTool != null) {
                            GlassActionButton(
                                text = "Share to Tool",
                                icon = Icons.AutoMirrored.Filled.Send,
                                role = GlassButtonRole.PRIMARY,
                                buttonStyle = config.buttonStyle,
                                glassStyle = glassStyle,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("result_share_to_tool_button"),
                                onClick = { onShareToTool(result) }
                            )
                            Spacer(modifier = Modifier.height(buttonGap + 2.dp))
                        }

                        // 2. Download & Save As
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            GlassActionButton(
                                text = "Download",
                                icon = Icons.Default.Download,
                                role = GlassButtonRole.TONAL,
                                buttonStyle = config.buttonStyle,
                                glassStyle = glassStyle,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("result_save_downloads_button"),
                                onClick = {
                                    if (outputFiles.size > 1) {
                                        var saved = 0
                                        outputFiles.forEach { file ->
                                            val itemMime = detectMimeType(file)
                                            if (FileUtils.saveToDownloads(context, file, itemMime, file.name) != null) {
                                                saved++
                                            }
                                        }
                                        Toast.makeText(
                                            context,
                                            "Downloaded $saved of ${outputFiles.size} file(s) to Downloads/PDFTool!",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    } else {
                                        val savedUri = FileUtils.saveToDownloads(context, primaryFile, mimeType, primaryFile.name)
                                        if (savedUri != null) {
                                            Toast.makeText(context, "Saved to Downloads/PDFTool!", Toast.LENGTH_LONG).show()
                                        } else {
                                            Toast.makeText(context, "Failed to save to Downloads.", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            )

                            GlassActionButton(
                                text = "Save As",
                                icon = Icons.Default.FolderOpen,
                                role = GlassButtonRole.OUTLINED,
                                buttonStyle = config.buttonStyle,
                                glassStyle = glassStyle,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("result_choose_location_button"),
                                onClick = { saveAsLauncher.launch(primaryFile.name) }
                            )
                        }

                        Spacer(modifier = Modifier.height(buttonGap))

                        // 3. Open & System Share
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            GlassActionButton(
                                text = "Open",
                                icon = Icons.AutoMirrored.Filled.OpenInNew,
                                role = GlassButtonRole.OUTLINED,
                                buttonStyle = config.buttonStyle,
                                glassStyle = glassStyle,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("result_open_button"),
                                onClick = {
                                    try {
                                        val intent = FileUtils.getViewIntent(context, primaryFile, mimeType)
                                        context.startActivity(intent)
                                    } catch (e: Exception) {
                                        Toast.makeText(context, "No app available to open this file.", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            )

                            GlassActionButton(
                                text = "Share",
                                icon = Icons.Default.Share,
                                role = GlassButtonRole.OUTLINED,
                                buttonStyle = config.buttonStyle,
                                glassStyle = glassStyle,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("result_share_button"),
                                onClick = {
                                    try {
                                        val intent = FileUtils.getShareIntent(context, primaryFile, mimeType)
                                        context.startActivity(intent)
                                    } catch (e: Exception) {
                                        Toast.makeText(context, "Unable to share file.", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(buttonGap + 2.dp))

                    // 4. Finish
                    GlassActionButton(
                        text = "Finish",
                        icon = null,
                        role = GlassButtonRole.OUTLINED,
                        buttonStyle = config.buttonStyle,
                        glassStyle = glassStyle,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("result_done_button"),
                        onClick = onDismiss
                    )
                }
            }
        }
    }
}

@Composable
fun CleanHybridGlassSurface(
    glassStyle: HybridGlassStyle,
    cornerRadius: Dp,
    minHeight: Dp = 0.dp,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    Surface(
        shape = shape,
        color = Color.Transparent,
        tonalElevation = 0.dp,
        shadowElevation = 18.dp,
        border = BorderStroke(0.85.dp, glassStyle.hairlineBorderBrush),
        modifier = modifier
            .then(if (minHeight > 0.dp) Modifier.heightIn(min = minHeight) else Modifier)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(glassStyle.baseGradient)
                .background(glassStyle.frostDepthBrush)
                .drawBehind {
                    // Subtle glass reflection arc in the upper-left corner without flat borders
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                glassStyle.radialHighlightColor,
                                Color.Transparent
                            ),
                            center = Offset(size.width * 0.18f, size.height * 0.08f),
                            radius = size.maxDimension * 0.65f
                        ),
                        center = Offset(size.width * 0.18f, size.height * 0.08f),
                        radius = size.maxDimension * 0.65f
                    )
                }
        ) {
            // Top subtle specular sheen layer
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(110.dp)
                    .background(glassStyle.specularHighlightBrush)
            )
            Column(
                modifier = Modifier.fillMaxWidth(),
                content = content
            )
        }
    }
}

private enum class GlassButtonRole {
    PRIMARY,
    TONAL,
    OUTLINED
}

@Composable
private fun GlassActionButton(
    text: String,
    icon: ImageVector?,
    role: GlassButtonRole,
    buttonStyle: CompletionDialogButtonStyle,
    glassStyle: HybridGlassStyle,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(if (role == GlassButtonRole.PRIMARY) 14.dp else 12.dp)
    val effectiveRole = when (buttonStyle) {
        CompletionDialogButtonStyle.MIXED -> role
        CompletionDialogButtonStyle.FILLED -> if (role == GlassButtonRole.PRIMARY) GlassButtonRole.PRIMARY else GlassButtonRole.TONAL
        CompletionDialogButtonStyle.OUTLINED -> GlassButtonRole.OUTLINED
    }

    when (effectiveRole) {
        GlassButtonRole.PRIMARY -> {
            Button(
                onClick = onClick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = glassStyle.primaryBtnContainer,
                    contentColor = glassStyle.primaryBtnContent
                ),
                shape = shape,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                modifier = modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(
                    text = text,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        GlassButtonRole.TONAL -> {
            FilledTonalButton(
                onClick = onClick,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = glassStyle.tonalBtnContainer,
                    contentColor = glassStyle.tonalBtnContent
                ),
                border = BorderStroke(0.75.dp, glassStyle.tonalBtnBorder),
                shape = shape,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                modifier = modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(
                    text = text,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        GlassButtonRole.OUTLINED -> {
            OutlinedButton(
                onClick = onClick,
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = glassStyle.outlinedBtnContainer,
                    contentColor = glassStyle.outlinedBtnContent
                ),
                border = BorderStroke(0.85.dp, glassStyle.outlinedBtnBorder),
                shape = shape,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                modifier = modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(
                    text = text,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun detectMimeType(file: File?): String {
    val name = file?.name?.lowercase() ?: return "application/pdf"
    return when {
        name.endsWith(".pdf") -> "application/pdf"
        name.endsWith(".docx") -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        name.endsWith(".png") -> "image/png"
        name.endsWith(".webp") -> "image/webp"
        else -> "image/jpeg"
    }
}
