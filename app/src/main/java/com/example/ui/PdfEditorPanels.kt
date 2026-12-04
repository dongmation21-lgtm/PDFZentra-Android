package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatAlignLeft
import androidx.compose.material.icons.automirrored.filled.FormatAlignRight
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FormatAlignCenter
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatStrikethrough
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.Highlight
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.EditorElement
import com.example.model.EditorElementType
import com.example.model.EditorPageItem
import com.example.model.EditorShapeType
import com.example.model.EditorTool
import com.example.ui.theme.AccentEmerald
import com.example.ui.theme.appTokens
import com.example.util.PdfEditorGeometry
import kotlin.math.roundToInt

private val EDITOR_SWATCHES = listOf(
    0xFF000000L, // Ink Black
    0xFF1E3A8AL, // Deep Navy
    0xFF2864E8L, // Electric Blue
    0xFFEF4444L, // Red
    0xFF10B981L, // Emerald
    0xFFFACC15L, // Highlight Yellow
    0xFFF59E0BL, // Amber
    0xFF8B5CF6L, // Violet
    0xFFFFFFFFL  // White
)

@Composable
fun EditorFloatingContextualDock(
    selectedElement: EditorElement?,
    activeTool: EditorTool,
    toolColorArgb: Long,
    onToolColorChange: (Long) -> Unit,
    toolFillColorArgb: Long?,
    onToolFillColorChange: (Long?) -> Unit,
    toolStrokeWidthPt: Float,
    onToolStrokeWidthChange: (Float) -> Unit,
    toolOpacity: Float,
    onToolOpacityChange: (Float) -> Unit,
    toolShapeType: EditorShapeType,
    onToolShapeTypeChange: (EditorShapeType) -> Unit,
    focusTextSignal: Int,
    onModifyElement: (EditorElement, EditorElement) -> Unit,
    onUpdateElementLive: (EditorElement) -> Unit,
    onCommitElementChange: (EditorElement, EditorElement) -> Unit,
    onDuplicateElement: (EditorElement) -> Unit,
    onRemoveElement: (EditorElement) -> Unit,
    onBringForward: (String) -> Unit,
    onSendBackward: (String) -> Unit,
    onToggleLock: (String) -> Unit,
    onDeselect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = MaterialTheme.appTokens
    val showForToolDefaults = selectedElement == null && (
        activeTool == EditorTool.DRAW ||
            activeTool == EditorTool.HIGHLIGHT ||
            activeTool == EditorTool.UNDERLINE ||
            activeTool == EditorTool.STRIKETHROUGH ||
            activeTool == EditorTool.SHAPE
        )
    val isVisible = selectedElement != null || showForToolDefaults

    AnimatedVisibility(
        visible = isVisible,
        enter = fadeIn() + slideInVertically { it / 2 },
        exit = fadeOut() + slideOutVertically { it / 2 },
        modifier = modifier
            .fillMaxWidth()
            .imePadding()
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Surface(
            color = tokens.cardBackground.copy(alpha = 0.97f),
            shape = RoundedCornerShape(16.dp),
            tonalElevation = 8.dp,
            shadowElevation = 10.dp,
            border = androidx.compose.foundation.BorderStroke(1.dp, tokens.borderGlow),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("editor_floating_dock")
        ) {
            if (selectedElement != null) {
                SelectedElementInspector(
                    elem = selectedElement,
                    focusTextSignal = focusTextSignal,
                    onModifyElement = onModifyElement,
                    onUpdateElementLive = onUpdateElementLive,
                    onCommitElementChange = onCommitElementChange,
                    onDuplicateElement = onDuplicateElement,
                    onRemoveElement = onRemoveElement,
                    onBringForward = onBringForward,
                    onSendBackward = onSendBackward,
                    onToggleLock = onToggleLock,
                    onDeselect = onDeselect
                )
            } else {
                ToolPresetQuickBar(
                    activeTool = activeTool,
                    toolColorArgb = toolColorArgb,
                    onToolColorChange = onToolColorChange,
                    toolFillColorArgb = toolFillColorArgb,
                    onToolFillColorChange = onToolFillColorChange,
                    toolStrokeWidthPt = toolStrokeWidthPt,
                    onToolStrokeWidthChange = onToolStrokeWidthChange,
                    toolOpacity = toolOpacity,
                    onToolOpacityChange = onToolOpacityChange,
                    toolShapeType = toolShapeType,
                    onToolShapeTypeChange = onToolShapeTypeChange
                )
            }
        }
    }
}

@Composable
private fun SelectedElementInspector(
    elem: EditorElement,
    focusTextSignal: Int,
    onModifyElement: (EditorElement, EditorElement) -> Unit,
    onUpdateElementLive: (EditorElement) -> Unit,
    onCommitElementChange: (EditorElement, EditorElement) -> Unit,
    onDuplicateElement: (EditorElement) -> Unit,
    onRemoveElement: (EditorElement) -> Unit,
    onBringForward: (String) -> Unit,
    onSendBackward: (String) -> Unit,
    onToggleLock: (String) -> Unit,
    onDeselect: () -> Unit
) {
    val tokens = MaterialTheme.appTokens
    val focusRequester = remember { FocusRequester() }
    var textBeforeEdit by remember(elem.id) { mutableStateOf(elem) }

    LaunchedEffect(focusTextSignal, elem.id) {
        if (focusTextSignal > 0 && elem.type == EditorElementType.TEXT) {
            try {
                focusRequester.requestFocus()
            } catch (_: Exception) {}
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Header strip: Type label + Z-order / Duplicate / Lock / Delete / Done
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .background(tokens.primary.copy(alpha = 0.18f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = elementDisplayTitle(elem),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = tokens.primary
                    )
                }
                if (elem.isLocked) {
                    Text(
                        text = "Locked",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFF59E0B)
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { onSendBackward(elem.id) },
                    modifier = Modifier.size(38.dp).testTag("dock_send_backward")
                ) {
                    Icon(Icons.Default.ArrowDownward, contentDescription = "Send Backward", tint = tokens.textSecondary, modifier = Modifier.size(18.dp))
                }
                IconButton(
                    onClick = { onBringForward(elem.id) },
                    modifier = Modifier.size(38.dp).testTag("dock_bring_forward")
                ) {
                    Icon(Icons.Default.ArrowUpward, contentDescription = "Bring Forward", tint = tokens.textSecondary, modifier = Modifier.size(18.dp))
                }
                IconButton(
                    onClick = { onDuplicateElement(elem) },
                    modifier = Modifier.size(38.dp).testTag("dock_duplicate_element")
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = "Duplicate Object", tint = tokens.textSecondary, modifier = Modifier.size(18.dp))
                }
                IconButton(
                    onClick = { onToggleLock(elem.id) },
                    modifier = Modifier.size(38.dp).testTag("dock_lock_element")
                ) {
                    Icon(
                        if (elem.isLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                        contentDescription = if (elem.isLocked) "Unlock Object" else "Lock Object",
                        tint = if (elem.isLocked) Color(0xFFF59E0B) else tokens.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = { onRemoveElement(elem) },
                    modifier = Modifier.size(38.dp).testTag("dock_delete_element")
                ) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete Object", tint = Color(0xFFEF4444), modifier = Modifier.size(19.dp))
                }
                IconButton(
                    onClick = onDeselect,
                    modifier = Modifier.size(38.dp).testTag("dock_done_button")
                ) {
                    Icon(Icons.Default.Check, contentDescription = "Done Editing", tint = AccentEmerald, modifier = Modifier.size(20.dp))
                }
            }
        }

        when (elem.type) {
            EditorElementType.TEXT -> {
                OutlinedTextField(
                    value = elem.text,
                    onValueChange = { newText ->
                        val updated = elem.copy(text = newText)
                        onUpdateElementLive(updated)
                        onCommitElementChange(textBeforeEdit, updated)
                        textBeforeEdit = updated
                    },
                    placeholder = { Text("Type text...", color = tokens.textMuted) },
                    maxLines = 3,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = tokens.primary,
                        unfocusedBorderColor = tokens.border,
                        focusedTextColor = tokens.textPrimary,
                        unfocusedTextColor = tokens.textPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                        .testTag("dock_text_input")
                )

                // Formatting & Font Size Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    // Font Size Stepper
                    IconButton(
                        onClick = {
                            val nextSize = (elem.fontSizePt - 2f).coerceAtLeast(6f)
                            onModifyElement(elem, elem.copy(fontSizePt = nextSize))
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(Icons.Default.Remove, contentDescription = "Decrease Font Size", tint = tokens.textPrimary, modifier = Modifier.size(16.dp))
                    }
                    Text(
                        text = "${elem.fontSizePt.roundToInt()}pt",
                        style = MaterialTheme.typography.labelMedium,
                        color = tokens.textPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(
                        onClick = {
                            val nextSize = (elem.fontSizePt + 2f).coerceAtMost(96f)
                            onModifyElement(elem, elem.copy(fontSizePt = nextSize))
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Increase Font Size", tint = tokens.textPrimary, modifier = Modifier.size(16.dp))
                    }

                    Spacer(modifier = Modifier.width(4.dp))

                    StyleToggleChip(
                        active = elem.isBold,
                        icon = Icons.Default.FormatBold,
                        contentDescription = "Bold",
                        onClick = { onModifyElement(elem, elem.copy(isBold = !elem.isBold)) }
                    )
                    StyleToggleChip(
                        active = elem.isItalic,
                        icon = Icons.Default.FormatItalic,
                        contentDescription = "Italic",
                        onClick = { onModifyElement(elem, elem.copy(isItalic = !elem.isItalic)) }
                    )
                    StyleToggleChip(
                        active = elem.isUnderline,
                        icon = Icons.Default.FormatUnderlined,
                        contentDescription = "Underline",
                        onClick = { onModifyElement(elem, elem.copy(isUnderline = !elem.isUnderline)) }
                    )
                    StyleToggleChip(
                        active = elem.isStrikethrough,
                        icon = Icons.Default.FormatStrikethrough,
                        contentDescription = "Strikethrough",
                        onClick = { onModifyElement(elem, elem.copy(isStrikethrough = !elem.isStrikethrough)) }
                    )

                    Spacer(modifier = Modifier.width(4.dp))

                    StyleToggleChip(
                        active = elem.textAlign == "LEFT",
                        icon = Icons.AutoMirrored.Filled.FormatAlignLeft,
                        contentDescription = "Align Left",
                        onClick = { onModifyElement(elem, elem.copy(textAlign = "LEFT")) }
                    )
                    StyleToggleChip(
                        active = elem.textAlign == "CENTER",
                        icon = Icons.Default.FormatAlignCenter,
                        contentDescription = "Align Center",
                        onClick = { onModifyElement(elem, elem.copy(textAlign = "CENTER")) }
                    )
                    StyleToggleChip(
                        active = elem.textAlign == "RIGHT",
                        icon = Icons.AutoMirrored.Filled.FormatAlignRight,
                        contentDescription = "Align Right",
                        onClick = { onModifyElement(elem, elem.copy(textAlign = "RIGHT")) }
                    )
                }

                ColorSwatchStrip(
                    selectedColorArgb = elem.colorArgb,
                    onSelectColor = { col -> onModifyElement(elem, elem.copy(colorArgb = col)) }
                )
                OpacitySliderRow(
                    opacity = elem.opacity,
                    onLiveChange = { onUpdateElementLive(elem.copy(opacity = it)) },
                    onCommit = { before, after -> onCommitElementChange(before, after) },
                    elem = elem
                )
            }

            EditorElementType.IMAGE -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = { onModifyElement(elem, elem.copy(rotationDeg = (elem.rotationDeg + 90f) % 360f)) },
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Rotate 90°", fontSize = 12.sp)
                    }
                    if (elem.rotationDeg != 0f) {
                        OutlinedButton(
                            onClick = { onModifyElement(elem, elem.copy(rotationDeg = 0f)) },
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Reset ${elem.rotationDeg.roundToInt()}°", fontSize = 12.sp)
                        }
                    }
                }
                OpacitySliderRow(
                    opacity = elem.opacity,
                    onLiveChange = { onUpdateElementLive(elem.copy(opacity = it)) },
                    onCommit = { before, after -> onCommitElementChange(before, after) },
                    elem = elem
                )
            }

            EditorElementType.SHAPE -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    EditorShapeType.values().forEach { st ->
                        FilterChip(
                            selected = elem.shapeType == st,
                            onClick = { onModifyElement(elem, elem.copy(shapeType = st)) },
                            label = { Text(st.label, fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = tokens.primary,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }
                ColorSwatchStrip(
                    label = "Stroke",
                    selectedColorArgb = elem.colorArgb,
                    onSelectColor = { col -> onModifyElement(elem, elem.copy(colorArgb = col)) }
                )
                if (elem.shapeType != EditorShapeType.LINE && elem.shapeType != EditorShapeType.ARROW) {
                    FillSwatchStrip(
                        selectedFillArgb = elem.fillColorArgb,
                        onSelectFill = { fill -> onModifyElement(elem, elem.copy(fillColorArgb = fill)) }
                    )
                }
                StrokeAndOpacityRow(elem = elem, onUpdateLive = onUpdateElementLive, onCommit = onCommitElementChange)
            }

            EditorElementType.DRAW_PATH, EditorElementType.UNDERLINE, EditorElementType.STRIKETHROUGH -> {
                ColorSwatchStrip(
                    selectedColorArgb = elem.colorArgb,
                    onSelectColor = { col -> onModifyElement(elem, elem.copy(colorArgb = col)) }
                )
                StrokeAndOpacityRow(elem = elem, onUpdateLive = onUpdateElementLive, onCommit = onCommitElementChange)
            }

            EditorElementType.HIGHLIGHT -> {
                ColorSwatchStrip(
                    selectedColorArgb = elem.colorArgb,
                    onSelectColor = { col -> onModifyElement(elem, elem.copy(colorArgb = col)) }
                )
                OpacitySliderRow(
                    opacity = elem.opacity,
                    onLiveChange = { onUpdateElementLive(elem.copy(opacity = it)) },
                    onCommit = { before, after -> onCommitElementChange(before, after) },
                    elem = elem,
                    minAlpha = 0.15f,
                    maxAlpha = 0.75f
                )
            }

            EditorElementType.WHITEOUT -> {
                FillSwatchStrip(
                    selectedFillArgb = elem.fillColorArgb ?: 0xFFFFFFFFL,
                    includeNone = false,
                    onSelectFill = { col -> onModifyElement(elem, elem.copy(fillColorArgb = col ?: 0xFFFFFFFFL)) }
                )
            }

            EditorElementType.HYPERLINK -> {
                OutlinedTextField(
                    value = elem.targetUrl,
                    onValueChange = { url ->
                        val updated = elem.copy(targetUrl = url)
                        onUpdateElementLive(updated)
                        onCommitElementChange(textBeforeEdit, updated)
                        textBeforeEdit = updated
                    },
                    label = { Text("Link URL (https:// or mailto:)") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = tokens.primary,
                        unfocusedBorderColor = tokens.border,
                        focusedTextColor = tokens.textPrimary,
                        unfocusedTextColor = tokens.textPrimary
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("dock_hyperlink_input")
                )
            }
        }
    }
}

@Composable
private fun ToolPresetQuickBar(
    activeTool: EditorTool,
    toolColorArgb: Long,
    onToolColorChange: (Long) -> Unit,
    toolFillColorArgb: Long?,
    onToolFillColorChange: (Long?) -> Unit,
    toolStrokeWidthPt: Float,
    onToolStrokeWidthChange: (Float) -> Unit,
    toolOpacity: Float,
    onToolOpacityChange: (Float) -> Unit,
    toolShapeType: EditorShapeType,
    onToolShapeTypeChange: (EditorShapeType) -> Unit
) {
    val tokens = MaterialTheme.appTokens
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (activeTool == EditorTool.SHAPE) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                EditorShapeType.values().forEach { st ->
                    FilterChip(
                        selected = toolShapeType == st,
                        onClick = { onToolShapeTypeChange(st) },
                        label = { Text(st.label, fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = tokens.primary,
                            selectedLabelColor = Color.White
                        )
                    )
                }
            }
        }

        ColorSwatchStrip(
            label = activeTool.label,
            selectedColorArgb = toolColorArgb,
            onSelectColor = onToolColorChange
        )

        if (activeTool == EditorTool.SHAPE &&
            toolShapeType != EditorShapeType.LINE &&
            toolShapeType != EditorShapeType.ARROW
        ) {
            FillSwatchStrip(
                selectedFillArgb = toolFillColorArgb,
                onSelectFill = onToolFillColorChange
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (activeTool != EditorTool.HIGHLIGHT) {
                Text(
                    text = "Size ${toolStrokeWidthPt.roundToInt()}",
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.textSecondary
                )
                Slider(
                    value = toolStrokeWidthPt,
                    onValueChange = onToolStrokeWidthChange,
                    valueRange = 1f..12f,
                    colors = SliderDefaults.colors(thumbColor = tokens.primary, activeTrackColor = tokens.primary),
                    modifier = Modifier.weight(1f).height(28.dp)
                )
            }
            Text(
                text = "Alpha ${(toolOpacity * 100).roundToInt()}%",
                style = MaterialTheme.typography.labelSmall,
                color = tokens.textSecondary
            )
            Slider(
                value = toolOpacity,
                onValueChange = onToolOpacityChange,
                valueRange = if (activeTool == EditorTool.HIGHLIGHT) 0.15f..0.75f else 0.2f..1.0f,
                colors = SliderDefaults.colors(thumbColor = tokens.primary, activeTrackColor = tokens.primary),
                modifier = Modifier.weight(1f).height(28.dp)
            )
        }
    }
}

@Composable
private fun StyleToggleChip(
    active: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit
) {
    val tokens = MaterialTheme.appTokens
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) tokens.primary else tokens.surfaceVariant)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (active) Color.White else tokens.textSecondary,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun ColorSwatchStrip(
    selectedColorArgb: Long,
    onSelectColor: (Long) -> Unit,
    label: String = "Color"
) {
    val tokens = MaterialTheme.appTokens
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = tokens.textSecondary
        )
        EDITOR_SWATCHES.forEach { col ->
            val isSelected = selectedColorArgb == col
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(Color(col))
                    .border(
                        width = if (isSelected) 2.5.dp else 1.dp,
                        color = if (isSelected) AccentEmerald else tokens.border,
                        shape = CircleShape
                    )
                    .clickable { onSelectColor(col) }
            )
        }
    }
}

@Composable
private fun FillSwatchStrip(
    selectedFillArgb: Long?,
    onSelectFill: (Long?) -> Unit,
    includeNone: Boolean = true
) {
    val tokens = MaterialTheme.appTokens
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "Fill",
            style = MaterialTheme.typography.labelSmall,
            color = tokens.textSecondary
        )
        if (includeNone) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (selectedFillArgb == null) tokens.primary.copy(alpha = 0.25f) else tokens.surfaceVariant)
                    .border(
                        width = 1.dp,
                        color = if (selectedFillArgb == null) tokens.primary else tokens.border,
                        shape = RoundedCornerShape(8.dp)
                    )
                    .clickable { onSelectFill(null) }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text("None", fontSize = 11.sp, color = tokens.textPrimary)
            }
        }
        EDITOR_SWATCHES.forEach { col ->
            val isSelected = selectedFillArgb == col
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(Color(col))
                    .border(
                        width = if (isSelected) 2.5.dp else 1.dp,
                        color = if (isSelected) AccentEmerald else tokens.border,
                        shape = CircleShape
                    )
                    .clickable { onSelectFill(col) }
            )
        }
    }
}

@Composable
private fun OpacitySliderRow(
    opacity: Float,
    elem: EditorElement,
    onLiveChange: (Float) -> Unit,
    onCommit: (EditorElement, EditorElement) -> Unit,
    minAlpha: Float = 0.1f,
    maxAlpha: Float = 1.0f
) {
    val tokens = MaterialTheme.appTokens
    var startSnap by remember(elem.id) { mutableStateOf<EditorElement?>(null) }
    var latestSnap by remember(elem.id) { mutableStateOf(elem) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Opacity ${(opacity * 100).roundToInt()}%",
            style = MaterialTheme.typography.labelSmall,
            color = tokens.textSecondary
        )
        Slider(
            value = opacity.coerceIn(minAlpha, maxAlpha),
            onValueChange = { v ->
                if (startSnap == null) startSnap = elem
                latestSnap = elem.copy(opacity = v)
                onLiveChange(v)
            },
            onValueChangeFinished = {
                startSnap?.let { before ->
                    onCommit(before, latestSnap)
                }
                startSnap = null
            },
            valueRange = minAlpha..maxAlpha,
            colors = SliderDefaults.colors(thumbColor = tokens.primary, activeTrackColor = tokens.primary),
            modifier = Modifier.weight(1f).height(28.dp)
        )
    }
}

@Composable
private fun StrokeAndOpacityRow(
    elem: EditorElement,
    onUpdateLive: (EditorElement) -> Unit,
    onCommit: (EditorElement, EditorElement) -> Unit
) {
    val tokens = MaterialTheme.appTokens
    var startSnap by remember(elem.id) { mutableStateOf<EditorElement?>(null) }
    var latestSnap by remember(elem.id) { mutableStateOf(elem) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Stroke ${elem.strokeWidthPt.roundToInt()}pt", style = MaterialTheme.typography.labelSmall, color = tokens.textSecondary)
        Slider(
            value = elem.strokeWidthPt.coerceIn(1f, 14f),
            onValueChange = { v ->
                if (startSnap == null) startSnap = elem
                val next = elem.copy(strokeWidthPt = v)
                latestSnap = next
                onUpdateLive(next)
            },
            onValueChangeFinished = {
                startSnap?.let { onCommit(it, latestSnap) }
                startSnap = null
            },
            valueRange = 1f..14f,
            colors = SliderDefaults.colors(thumbColor = tokens.primary, activeTrackColor = tokens.primary),
            modifier = Modifier.weight(1f).height(28.dp)
        )
        Text("${(elem.opacity * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall, color = tokens.textSecondary)
        Slider(
            value = elem.opacity.coerceIn(0.15f, 1.0f),
            onValueChange = { v ->
                if (startSnap == null) startSnap = elem
                val next = elem.copy(opacity = v)
                latestSnap = next
                onUpdateLive(next)
            },
            onValueChangeFinished = {
                startSnap?.let { onCommit(it, latestSnap) }
                startSnap = null
            },
            valueRange = 0.15f..1.0f,
            colors = SliderDefaults.colors(thumbColor = tokens.primary, activeTrackColor = tokens.primary),
            modifier = Modifier.weight(1f).height(28.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorLayersAndPagesSheet(
    currentPageIndex: Int,
    activePages: List<EditorPageItem>,
    allElements: List<EditorElement>,
    pageElements: List<EditorElement>,
    selectedElement: EditorElement?,
    onDismiss: () -> Unit,
    onSelectElement: (EditorElement) -> Unit,
    onBringForward: (String) -> Unit,
    onSendBackward: (String) -> Unit,
    onToggleVisibility: (String) -> Unit,
    onToggleLock: (String) -> Unit,
    onDeleteElement: (EditorElement) -> Unit,
    onSelectPage: (Int) -> Unit,
    onInsertBlankPage: () -> Unit,
    onInsertImagePage: () -> Unit,
    onDuplicatePage: (Int) -> Unit,
    onRotatePage: (Int) -> Unit,
    onMovePage: (Int, Int) -> Unit,
    onDeletePage: (Int) -> Unit
) {
    val tokens = MaterialTheme.appTokens
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTab by remember { mutableIntStateOf(0) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = tokens.surface,
        contentColor = tokens.textPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 540.dp)
                .navigationBarsPadding()
        ) {
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = tokens.surface,
                contentColor = tokens.primary
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Layers (${pageElements.size})", fontWeight = FontWeight.SemiBold) },
                    modifier = Modifier.testTag("sheet_tab_layers")
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Pages (${activePages.size})", fontWeight = FontWeight.SemiBold) },
                    modifier = Modifier.testTag("sheet_tab_pages")
                )
            }

            if (selectedTab == 0) {
                // LAYERS TAB (topmost layer first)
                val reversedLayers = remember(pageElements) { pageElements.asReversed() }
                if (reversedLayers.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.Layers, contentDescription = null, tint = tokens.textMuted, modifier = Modifier.size(36.dp))
                            Text(
                                text = "No objects on Page ${currentPageIndex + 1} yet",
                                style = MaterialTheme.typography.titleSmall,
                                color = tokens.textPrimary
                            )
                            Text(
                                text = "Add text, images, highlights, shapes, or drawings to manage their stacking order, visibility, and lock state here.",
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.textSecondary
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(reversedLayers, key = { _, e -> e.id }) { revIdx, elem ->
                            val isSelected = selectedElement?.id == elem.id
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onSelectElement(elem)
                                        onDismiss()
                                    }
                                    .testTag("layer_item_${elem.id}"),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isSelected) tokens.primary.copy(alpha = 0.16f) else tokens.cardBackground
                                ),
                                border = androidx.compose.foundation.BorderStroke(
                                    width = if (isSelected) 1.5.dp else 1.dp,
                                    color = if (isSelected) tokens.primary else tokens.border
                                ),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = elementIcon(elem.type),
                                        contentDescription = null,
                                        tint = if (elem.isVisible) tokens.primary else tokens.textMuted,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = elementLayerSubtitle(elem),
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            color = if (elem.isVisible) tokens.textPrimary else tokens.textMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "Layer ${reversedLayers.size - revIdx}${if (elem.isLocked) " • Locked" else ""}${if (!elem.isVisible) " • Hidden" else ""}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = tokens.textSecondary
                                        )
                                    }

                                    // Bring Forward (towards top = index 0 in reversed list)
                                    IconButton(
                                        onClick = { onBringForward(elem.id) },
                                        enabled = revIdx > 0,
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.ArrowUpward,
                                            contentDescription = "Bring Forward",
                                            tint = if (revIdx > 0) tokens.textPrimary else tokens.textMuted.copy(alpha = 0.4f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    // Send Backward
                                    IconButton(
                                        onClick = { onSendBackward(elem.id) },
                                        enabled = revIdx < reversedLayers.lastIndex,
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.ArrowDownward,
                                            contentDescription = "Send Backward",
                                            tint = if (revIdx < reversedLayers.lastIndex) tokens.textPrimary else tokens.textMuted.copy(alpha = 0.4f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    // Visibility
                                    IconButton(
                                        onClick = { onToggleVisibility(elem.id) },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            if (elem.isVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                            contentDescription = if (elem.isVisible) "Hide Layer" else "Show Layer",
                                            tint = if (elem.isVisible) tokens.textSecondary else Color(0xFFF59E0B),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    // Lock
                                    IconButton(
                                        onClick = { onToggleLock(elem.id) },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            if (elem.isLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                                            contentDescription = if (elem.isLocked) "Unlock Layer" else "Lock Layer",
                                            tint = if (elem.isLocked) Color(0xFFF59E0B) else tokens.textSecondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    // Delete
                                    IconButton(
                                        onClick = { onDeleteElement(elem) },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(Icons.Default.DeleteOutline, contentDescription = "Delete Layer", tint = Color(0xFFEF4444), modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // PAGES TAB
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onInsertBlankPage,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Blank", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = onInsertImagePage,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Image Page", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = { onDuplicatePage(currentPageIndex) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Duplicate", fontSize = 12.sp)
                        }
                    }

                    HorizontalDivider(color = tokens.border)

                    LazyColumn(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(activePages, key = { _, p -> p.pageId }) { idx, pItem ->
                            val isCurrent = idx == currentPageIndex
                            val elemCount = allElements.count {
                                (it.pageId.isNotBlank() && it.pageId == pItem.pageId) ||
                                    (it.pageId.isBlank() && !pItem.isNewlyInserted && it.pageIndex == pItem.pageIndex)
                            }
                            val (vw, vh) = PdfEditorGeometry.visualPageSizePt(pItem)
                            val orientLabel = if (vw > vh) "Landscape" else "Portrait"

                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onSelectPage(idx)
                                        onDismiss()
                                    }
                                    .testTag("page_manager_item_$idx"),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isCurrent) tokens.primary.copy(alpha = 0.16f) else tokens.cardBackground
                                ),
                                border = androidx.compose.foundation.BorderStroke(
                                    width = if (isCurrent) 1.5.dp else 1.dp,
                                    color = if (isCurrent) tokens.primary else tokens.border
                                ),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Default.PictureAsPdf,
                                        contentDescription = null,
                                        tint = if (isCurrent) AccentEmerald else tokens.textSecondary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Page ${idx + 1}${if (pItem.isNewlyInserted) " (Added)" else ""}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = tokens.textPrimary
                                        )
                                        Text(
                                            text = "$orientLabel • ${pItem.rotation}° • $elemCount ${if (elemCount == 1) "object" else "objects"}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = tokens.textSecondary
                                        )
                                    }
                                    IconButton(
                                        onClick = { onMovePage(idx, idx - 1) },
                                        enabled = idx > 0,
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.ArrowUpward,
                                            contentDescription = "Move Page Up",
                                            tint = if (idx > 0) tokens.textPrimary else tokens.textMuted.copy(alpha = 0.4f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = { onMovePage(idx, idx + 1) },
                                        enabled = idx < activePages.lastIndex,
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.ArrowDownward,
                                            contentDescription = "Move Page Down",
                                            tint = if (idx < activePages.lastIndex) tokens.textPrimary else tokens.textMuted.copy(alpha = 0.4f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = { onRotatePage(idx) },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = "Rotate Page", tint = AccentEmerald, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(
                                        onClick = { onDeletePage(idx) },
                                        enabled = activePages.size > 1,
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.DeleteOutline,
                                            contentDescription = "Delete Page",
                                            tint = if (activePages.size > 1) Color(0xFFEF4444) else tokens.textMuted.copy(alpha = 0.4f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun elementDisplayTitle(elem: EditorElement): String = when (elem.type) {
    EditorElementType.TEXT -> "Text Box"
    EditorElementType.IMAGE -> "Image"
    EditorElementType.DRAW_PATH -> "Drawing"
    EditorElementType.HIGHLIGHT -> "Highlight"
    EditorElementType.UNDERLINE -> "Underline"
    EditorElementType.STRIKETHROUGH -> "Strikethrough"
    EditorElementType.SHAPE -> elem.shapeType.label
    EditorElementType.WHITEOUT -> "Whiteout"
    EditorElementType.HYPERLINK -> "Hyperlink"
}

private fun elementLayerSubtitle(elem: EditorElement): String = when (elem.type) {
    EditorElementType.TEXT -> elem.text.ifBlank { "Empty Text" }
    EditorElementType.HYPERLINK -> elem.targetUrl.ifBlank { "Hyperlink" }
    else -> elementDisplayTitle(elem)
}

private fun elementIcon(type: EditorElementType) = when (type) {
    EditorElementType.TEXT -> Icons.Default.TextFields
    EditorElementType.IMAGE -> Icons.Default.Image
    EditorElementType.DRAW_PATH -> Icons.Default.Edit
    EditorElementType.HIGHLIGHT -> Icons.Default.Highlight
    EditorElementType.UNDERLINE -> Icons.Default.FormatUnderlined
    EditorElementType.STRIKETHROUGH -> Icons.Default.FormatStrikethrough
    EditorElementType.SHAPE -> Icons.Default.Category
    EditorElementType.WHITEOUT -> Icons.Default.Wallpaper
    EditorElementType.HYPERLINK -> Icons.Default.Link
}
