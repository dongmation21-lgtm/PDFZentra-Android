package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.CompletionDialogButtonStyle
import com.example.model.CompletionDialogConfig
import com.example.model.CompletionDialogPosition
import com.example.model.CompletionDialogThemeMode
import com.example.ui.theme.appTokens
import kotlin.math.roundToInt

@Composable
fun CompletionDialogCustomizerDialog(
    config: CompletionDialogConfig,
    onUpdateConfig: ((CompletionDialogConfig) -> CompletionDialogConfig) -> Unit,
    onResetDefaults: () -> Unit,
    onDismiss: () -> Unit
) {
    val tokens = MaterialTheme.appTokens
    val effectiveTheme = remember(tokens.theme, config.themeMode) {
        resolveHybridGlassTheme(tokens.theme, config)
    }
    val previewGlassStyle = remember(effectiveTheme, config) {
        hybridGlassStyleFor(effectiveTheme, config)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tokens.surface,
        titleContentColor = tokens.textPrimary,
        textContentColor = tokens.textSecondary,
        icon = {
            Icon(
                imageVector = Icons.Default.AutoAwesome,
                contentDescription = null,
                tint = tokens.secondary
            )
        },
        title = {
            Text(
                text = "Completion Dialog Appearance",
                fontWeight = FontWeight.Bold,
                color = tokens.textPrimary
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Live Clean Hybrid Glass Preview over a textured backdrop
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(tokens.heroGradient)
                        .padding(14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    // Subtle underlying elements to demonstrate 88% clear+frosted glass depth
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .background(tokens.primary.copy(alpha = 0.45f), CircleShape)
                        )
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .background(tokens.secondary.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                        )
                    }

                    CleanHybridGlassSurface(
                        glassStyle = previewGlassStyle,
                        cornerRadius = (config.cornerRadiusDp * 0.75f).dp,
                        modifier = Modifier
                            .fillMaxWidth((config.widthPercent / 100f).coerceIn(0.75f, 1f))
                            .testTag("completion_customizer_preview")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .background(previewGlassStyle.badgeContainerColor, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = previewGlassStyle.badgeIconColor,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            if (config.showSuccessTitle) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Clean Hybrid Glass",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = previewGlassStyle.titleColor
                                )
                            }
                            if (config.showFileInfo) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "document_output.pdf • 1.2 MB",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = previewGlassStyle.mutedColor
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(26.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(previewGlassStyle.primaryBtnContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Share to Tool",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = previewGlassStyle.primaryBtnContent
                                )
                            }
                        }
                    }
                }

                // Theme Mode Chips
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Glass Theme",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = tokens.textPrimary
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CompletionDialogThemeMode.values().forEach { mode ->
                            FilterChip(
                                selected = config.themeMode == mode,
                                onClick = {
                                    onUpdateConfig { it.copy(themeMode = mode) }
                                },
                                label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = tokens.primary.copy(alpha = 0.22f),
                                    selectedLabelColor = tokens.textPrimary
                                )
                            )
                        }
                    }
                }

                CustomizerSliderRow(
                    label = "Background Opacity",
                    valueLabel = "${config.backgroundOpacityPercent}%",
                    value = config.backgroundOpacityPercent.toFloat(),
                    valueRange = 55f..100f,
                    onValueChange = { pct ->
                        onUpdateConfig { it.copy(backgroundOpacityPercent = pct.roundToInt()) }
                    }
                )

                CustomizerSliderRow(
                    label = "Background Blur",
                    valueLabel = "${config.backgroundBlurPercent}%",
                    value = config.backgroundBlurPercent.toFloat(),
                    valueRange = 0f..100f,
                    onValueChange = { pct ->
                        onUpdateConfig { it.copy(backgroundBlurPercent = pct.roundToInt()) }
                    }
                )

                CustomizerSliderRow(
                    label = "Dialog Width",
                    valueLabel = "${config.widthPercent}%",
                    value = config.widthPercent.toFloat(),
                    valueRange = 70f..96f,
                    onValueChange = { pct ->
                        onUpdateConfig { it.copy(widthPercent = pct.roundToInt()) }
                    }
                )

                CustomizerSliderRow(
                    label = "Preferred Height",
                    valueLabel = "${config.preferredHeightDp}dp",
                    value = config.preferredHeightDp.toFloat(),
                    valueRange = 320f..520f,
                    onValueChange = { dpVal ->
                        onUpdateConfig { it.copy(preferredHeightDp = dpVal.roundToInt()) }
                    }
                )

                CustomizerSliderRow(
                    label = "Corner Radius",
                    valueLabel = "${config.cornerRadiusDp}dp",
                    value = config.cornerRadiusDp.toFloat(),
                    valueRange = 10f..34f,
                    onValueChange = { dpVal ->
                        onUpdateConfig { it.copy(cornerRadiusDp = dpVal.roundToInt()) }
                    }
                )

                // Position
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Position",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = tokens.textPrimary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CompletionDialogPosition.values().forEach { pos ->
                            FilterChip(
                                selected = config.position == pos,
                                onClick = { onUpdateConfig { it.copy(position = pos) } },
                                label = { Text(pos.label, style = MaterialTheme.typography.labelSmall) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = tokens.primary.copy(alpha = 0.22f),
                                    selectedLabelColor = tokens.textPrimary
                                )
                            )
                        }
                    }
                }

                // Button Style
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Button Style",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = tokens.textPrimary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CompletionDialogButtonStyle.values().forEach { style ->
                            FilterChip(
                                selected = config.buttonStyle == style,
                                onClick = { onUpdateConfig { it.copy(buttonStyle = style) } },
                                label = { Text(style.label, style = MaterialTheme.typography.labelSmall) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = tokens.primary.copy(alpha = 0.22f),
                                    selectedLabelColor = tokens.textPrimary
                                )
                            )
                        }
                    }
                }

                CustomizerToggleRow(
                    label = "Compact Spacing",
                    checked = config.compactSpacing,
                    onCheckedChange = { checked ->
                        onUpdateConfig { it.copy(compactSpacing = checked) }
                    }
                )

                CustomizerToggleRow(
                    label = "Success Title",
                    checked = config.showSuccessTitle,
                    onCheckedChange = { checked ->
                        onUpdateConfig { it.copy(showSuccessTitle = checked) }
                    }
                )

                CustomizerToggleRow(
                    label = "File Information",
                    checked = config.showFileInfo,
                    onCheckedChange = { checked ->
                        onUpdateConfig { it.copy(showFileInfo = checked) }
                    }
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onResetDefaults,
                modifier = Modifier.testTag("completion_customizer_reset_button")
            ) {
                Text("Reset Defaults", color = tokens.secondary)
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(
                    containerColor = tokens.primary,
                    contentColor = tokens.onPrimary
                ),
                modifier = Modifier.testTag("completion_customizer_done_button")
            ) {
                Text("Done", fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
private fun CustomizerSliderRow(
    label: String,
    valueLabel: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    val tokens = MaterialTheme.appTokens
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = tokens.textPrimary
            )
            Text(
                text = valueLabel,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = tokens.secondary
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = tokens.primary,
                activeTrackColor = tokens.primary,
                inactiveTrackColor = tokens.surfaceVariant
            )
        )
    }
}

@Composable
private fun CustomizerToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val tokens = MaterialTheme.appTokens
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = tokens.textPrimary
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = tokens.onPrimary,
                checkedTrackColor = tokens.primary
            )
        )
    }
}
