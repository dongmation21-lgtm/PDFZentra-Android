package com.example.ui.components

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.AppTheme
import com.example.ui.theme.appTokens

@Composable
fun AppThemeSelectorDialog(
    currentTheme: AppTheme,
    onSelectTheme: (AppTheme) -> Unit,
    onDismiss: () -> Unit
) {
    val tokens = MaterialTheme.appTokens

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tokens.surface,
        titleContentColor = tokens.textPrimary,
        textContentColor = tokens.textSecondary,
        icon = {
            Icon(
                imageVector = Icons.Default.Palette,
                contentDescription = null,
                tint = tokens.secondary
            )
        },
        title = {
            Text(
                text = "Select App Theme",
                fontWeight = FontWeight.Bold,
                color = tokens.textPrimary
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                AppTheme.values().forEach { theme ->
                    val isSelected = currentTheme == theme
                    val primarySwatch = Color(theme.colorHex)
                    val secondarySwatch = Color(theme.secondaryHex)
                    val surfaceSwatch = Color(theme.previewBgHex)

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                onSelectTheme(theme)
                                onDismiss()
                            }
                            .testTag("theme_option_${theme.name.lowercase()}"),
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) tokens.primary.copy(alpha = 0.14f) else tokens.cardBackground,
                        border = BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) tokens.primary else tokens.border
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Dual-color swatch preview framed on the theme's own surface tone
                            Box(
                                modifier = Modifier
                                    .size(width = 42.dp, height = 34.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(surfaceSwatch)
                                    .border(
                                        width = 1.dp,
                                        color = primarySwatch.copy(alpha = 0.65f),
                                        shape = RoundedCornerShape(9.dp)
                                    )
                                    .testTag("theme_swatch_${theme.name.lowercase()}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(13.dp)
                                            .clip(CircleShape)
                                            .background(primarySwatch)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(secondarySwatch)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(12.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = theme.displayName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                    color = tokens.textPrimary
                                )
                                Spacer(modifier = Modifier.height(1.dp))
                                Text(
                                    text = if (theme == AppTheme.DARK_BLUE) {
                                        "Default • ${theme.subtitle}"
                                    } else {
                                        theme.subtitle
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isSelected) tokens.secondary else tokens.textSecondary
                                )
                            }

                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = "${theme.displayName} Selected",
                                    tint = tokens.primary,
                                    modifier = Modifier
                                        .size(22.dp)
                                        .testTag("theme_selected_indicator_${theme.name.lowercase()}")
                                )
                            } else {
                                RadioButton(
                                    selected = false,
                                    onClick = {
                                        onSelectTheme(theme)
                                        onDismiss()
                                    },
                                    colors = RadioButtonDefaults.colors(
                                        selectedColor = tokens.primary,
                                        unselectedColor = tokens.textMuted
                                    )
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = tokens.secondary, fontWeight = FontWeight.SemiBold)
            }
        }
    )
}
