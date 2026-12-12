package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.BrandingWatermark
import androidx.compose.material.icons.automirrored.filled.CallMerge
import androidx.compose.material.icons.filled.AddLink
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Transform
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.Screen
import com.example.ui.theme.appTokens
import com.example.viewmodel.PdfToolViewModel

enum class ToolsCategory(val label: String) {
    ALL("All (17)"),
    CONVERT("Convert & Scan"),
    EDIT("Edit & Organize"),
    COMPRESS("Compress & Optimize"),
    PROTECT("Protect & Security")
}

data class ToolDefinition(
    val id: String,
    val title: String,
    val subtitle: String,
    val badge: String,
    val badgeColor: Color,
    val icon: ImageVector,
    val iconTint: Color,
    val category: ToolsCategory,
    val testTag: String,
    val onClick: () -> Unit
)

@Composable
fun ToolsDirectoryScreen(
    viewModel: PdfToolViewModel,
    modifier: Modifier = Modifier
) {
    val tokens = MaterialTheme.appTokens
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(ToolsCategory.ALL) }

    val configuration = LocalConfiguration.current
    val gridColumns = if (configuration.screenWidthDp >= 840) 3 else 2

    val allTools = remember(viewModel) {
        listOf(
            ToolDefinition(
                id = "image_to_pdf",
                title = "Image to PDF",
                subtitle = "Batch convert photos into PDF with 100% original dimensions, zero borders & lossless quality.",
                badge = "Lossless",
                badgeColor = Color(0xFF10B981),
                icon = Icons.Default.Image,
                iconTint = Color(0xFF10B981),
                category = ToolsCategory.CONVERT,
                testTag = "nav_image_to_pdf_button",
                onClick = { viewModel.navigateTo(Screen.IMAGE_TO_PDF) }
            ),
            ToolDefinition(
                id = "avif_to_pdf",
                title = "AVIF to PDF",
                subtitle = "Convert up to 700 AVIF images into high-quality PDFs with streaming memory efficiency.",
                badge = "AVIF 700+",
                badgeColor = Color(0xFFD97706),
                icon = Icons.Default.Collections,
                iconTint = Color(0xFFD97706),
                category = ToolsCategory.CONVERT,
                testTag = "nav_avif_to_pdf_button",
                onClick = { viewModel.navigateTo(Screen.AVIF_TO_PDF) }
            ),
            ToolDefinition(
                id = "image_converter",
                title = "Image Converter",
                subtitle = "Batch convert up to 1,000 JPG, PNG, WebP & AVIF images into a verified ZIP archive.",
                badge = "1,000 Batch",
                badgeColor = Color(0xFFF59E0B),
                icon = Icons.Default.Transform,
                iconTint = Color(0xFFF59E0B),
                category = ToolsCategory.CONVERT,
                testTag = "nav_image_converter_button",
                onClick = { viewModel.navigateTo(Screen.IMAGE_CONVERTER) }
            ),

            ToolDefinition(
                id = "doc_scanner",
                title = "Doc Scanner",
                subtitle = "Scan physical papers with camera edge detection, 4-corner perspective warp & filters.",
                badge = "Camera Warp",
                badgeColor = Color(0xFF14B8A6),
                icon = Icons.Default.DocumentScanner,
                iconTint = Color(0xFF14B8A6),
                category = ToolsCategory.CONVERT,
                testTag = "nav_document_scanner_button",
                onClick = { viewModel.startDocumentScanner() }
            ),
            ToolDefinition(
                id = "word_converter",
                title = "PDF ↔ Word",
                subtitle = "Bi-directional document converter: PDF to editable DOCX and DOCX to PDF.",
                badge = "DOCX ↔ PDF",
                badgeColor = Color(0xFF3B82F6),
                icon = Icons.Default.SwapHoriz,
                iconTint = Color(0xFF3B82F6),
                category = ToolsCategory.CONVERT,
                testTag = "nav_word_converter_button",
                onClick = { viewModel.navigateTo(Screen.WORD_CONVERTER) }
            ),
            ToolDefinition(
                id = "pdf_to_excel",
                title = "PDF to Excel",
                subtitle = "Convert PDF tables and text into genuine editable Microsoft Excel (.xlsx) workbooks.",
                badge = "PDF to XLSX",
                badgeColor = Color(0xFF059669),
                icon = Icons.Default.TableChart,
                iconTint = Color(0xFF059669),
                category = ToolsCategory.CONVERT,
                testTag = "nav_pdf_to_excel_button",
                onClick = { viewModel.navigateTo(Screen.PDF_TO_EXCEL) }
            ),
            ToolDefinition(
                id = "ocr_pdf",
                title = "OCR PDF",
                subtitle = "Recognize printed text in scanned PDFs and add an invisible text layer for search and selection.",
                badge = "Searchable",
                badgeColor = Color(0xFF7C3AED),
                icon = Icons.Default.DocumentScanner,
                iconTint = Color(0xFF7C3AED),
                category = ToolsCategory.CONVERT,
                testTag = "nav_ocr_pdf_button",
                onClick = { viewModel.navigateTo(Screen.OCR_PDF) }
            ),
            ToolDefinition(
                id = "add_page_numbers",
                title = "Add Page Numbers",
                subtitle = "Insert professional headers and footers with customizable page numbers, ranges, and formats.",
                badge = "Numbering",
                badgeColor = Color(0xFF2563EB),
                icon = Icons.Default.Edit,
                iconTint = Color(0xFF2563EB),
                category = ToolsCategory.EDIT,
                testTag = "nav_add_page_numbers_button",
                onClick = { viewModel.navigateTo(Screen.ADD_PAGE_NUMBERS) }
            ),
            ToolDefinition(
                id = "excel_to_pdf",
                title = "Excel to PDF",
                subtitle = "Convert Excel spreadsheets (.xlsx, .xls, .csv) into clean vector PDF documents.",
                badge = "XLSX + CSV",
                badgeColor = Color(0xFF10B981),
                icon = Icons.Default.TableChart,
                iconTint = Color(0xFF10B981),
                category = ToolsCategory.CONVERT,
                testTag = "nav_excel_to_pdf_button",
                onClick = { viewModel.navigateTo(Screen.EXCEL_TO_PDF) }
            ),
            ToolDefinition(
                id = "pdf_to_images",
                title = "PDF to Images",
                subtitle = "Extract original embedded images untouched or render full PDF pages to PNG/JPG.",
                badge = "Extract + PNG",
                badgeColor = Color(0xFF06B6D4),
                icon = Icons.Default.PhotoLibrary,
                iconTint = Color(0xFF06B6D4),
                category = ToolsCategory.CONVERT,
                testTag = "nav_pdf_to_images_button",
                onClick = { viewModel.navigateTo(Screen.PDF_TO_IMAGES) }
            ),
            ToolDefinition(
                id = "hyperlink_tool",
                title = "Hyperlink Tool",
                subtitle = "Open any PDF and attach clickable URL links with interactive draggable bounds.",
                badge = "Interactive",
                badgeColor = Color(0xFF0284C7),
                icon = Icons.Default.AddLink,
                iconTint = Color(0xFF0284C7),
                category = ToolsCategory.EDIT,
                testTag = "nav_hyperlink_creator_button",
                onClick = { viewModel.navigateTo(Screen.HYPERLINK_TOOL) }
            ),
            ToolDefinition(
                id = "pdf_editor",
                title = "PDF Editor",
                subtitle = "Annotate documents: add text, photos, freehand drawing, highlights, shapes and whiteout.",
                badge = "Full Suite",
                badgeColor = Color(0xFF06B6D4),
                icon = Icons.Default.EditNote,
                iconTint = Color(0xFF06B6D4),
                category = ToolsCategory.EDIT,
                testTag = "nav_pdf_editor_button",
                onClick = { viewModel.navigateTo(Screen.PDF_EDITOR) }
            ),
            ToolDefinition(
                id = "watermark_pdf",
                title = "Watermark PDF",
                subtitle = "Stamp text or logo image watermarks with precise opacity, rotation, layers and ranges.",
                badge = "Text & Image",
                badgeColor = Color(0xFF0D9488),
                icon = Icons.AutoMirrored.Filled.BrandingWatermark,
                iconTint = Color(0xFF0D9488),
                category = ToolsCategory.EDIT,
                testTag = "nav_watermark_pdf_button",
                onClick = { viewModel.navigateTo(Screen.WATERMARK_PDF) }
            ),
            ToolDefinition(
                id = "pdf_organize",
                title = "PDF Organize",
                subtitle = "Rearrange, rotate 90° increments, delete unwanted pages or extract selected pages.",
                badge = "Organize",
                badgeColor = Color(0xFF6366F1),
                icon = Icons.Default.GridView,
                iconTint = Color(0xFF6366F1),
                category = ToolsCategory.EDIT,
                testTag = "nav_pdf_organize_button",
                onClick = { viewModel.navigateTo(Screen.PDF_ORGANIZE) }
            ),
            ToolDefinition(
                id = "image_compression",
                title = "Image Compress",
                subtitle = "Batch compress images with streaming memory savings and adjustable quality sliders.",
                badge = "Batch",
                badgeColor = Color(0xFF6366F1),
                icon = Icons.Default.Compress,
                iconTint = Color(0xFF6366F1),
                category = ToolsCategory.COMPRESS,
                testTag = "nav_image_compression_button",
                onClick = { viewModel.navigateTo(Screen.IMAGE_COMPRESSION) }
            ),
            ToolDefinition(
                id = "pdf_compression",
                title = "PDF Compress",
                subtitle = "Smart shrink PDF file size with 3 presets while preserving hyperlinks and readability.",
                badge = "Smart Shrink",
                badgeColor = Color(0xFF8B5CF6),
                icon = Icons.Default.Compress,
                iconTint = Color(0xFF8B5CF6),
                category = ToolsCategory.COMPRESS,
                testTag = "nav_pdf_compression_button",
                onClick = { viewModel.navigateTo(Screen.PDF_COMPRESSION) }
            ),
            ToolDefinition(
                id = "merge_pdf",
                title = "Merge PDF",
                subtitle = "Combine multiple PDFs into one document. Reorder pages preserving text and vector links.",
                badge = "Multi-file",
                badgeColor = Color(0xFFEF4444),
                icon = Icons.AutoMirrored.Filled.CallMerge,
                iconTint = Color(0xFFEF4444),
                category = ToolsCategory.PROTECT,
                testTag = "nav_merge_pdf_button",
                onClick = { viewModel.navigateTo(Screen.MERGE_PDF) }
            ),
            ToolDefinition(
                id = "pdf_protect",
                title = "PDF Protect",
                subtitle = "Lock sensitive PDFs with genuine AES-256 standard encryption & opening passwords.",
                badge = "AES-256",
                badgeColor = Color(0xFF10B981),
                icon = Icons.Default.Security,
                iconTint = Color(0xFF10B981),
                category = ToolsCategory.PROTECT,
                testTag = "nav_pdf_protect_button",
                onClick = { viewModel.navigateTo(Screen.PDF_PROTECT) }
            ),
            ToolDefinition(
                id = "pdf_unlock",
                title = "PDF Unlock",
                subtitle = "Authenticate with owner password to permanently remove restrictions and password locks.",
                badge = "Unlock",
                badgeColor = Color(0xFFF59E0B),
                icon = Icons.Default.LockOpen,
                iconTint = Color(0xFFF59E0B),
                category = ToolsCategory.PROTECT,
                testTag = "nav_pdf_unlock_button",
                onClick = { viewModel.navigateTo(Screen.PDF_UNLOCK) }
            ),
            ToolDefinition(
                id = "pdf_sign",
                title = "PDF Sign",
                subtitle = "Draw, type calligraphic signatures or stamp transparent PNG seals onto pages.",
                badge = "Vector Stamp",
                badgeColor = Color(0xFFF43F5E),
                icon = Icons.Default.Draw,
                iconTint = Color(0xFFF43F5E),
                category = ToolsCategory.PROTECT,
                testTag = "nav_pdf_sign_button",
                onClick = { viewModel.navigateTo(Screen.PDF_SIGN) }
            )
        )
    }

    val filteredTools = remember(searchQuery, selectedCategory, allTools) {
        allTools.filter { tool ->
            val matchesQuery = searchQuery.isBlank() ||
                    tool.title.contains(searchQuery.trim(), ignoreCase = true) ||
                    tool.subtitle.contains(searchQuery.trim(), ignoreCase = true)
            val matchesCat = selectedCategory == ToolsCategory.ALL || tool.category == selectedCategory
            matchesQuery && matchesCat
        }
    }

    Column(
        modifier = modifier.fillMaxSize()
    ) {
        // Header
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Text(
                text = "PDF Tools Directory",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                color = tokens.textPrimary
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "17 Powerful tools for all your document workflows.",
                style = MaterialTheme.typography.bodyMedium,
                color = tokens.textSecondary
            )
        }

        // Search Bar
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search tools by name or action...", color = tokens.textMuted) },
            leadingIcon = {
                Icon(Icons.Default.Search, contentDescription = null, tint = tokens.textSecondary)
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Default.Clear, contentDescription = "Clear search", tint = tokens.textSecondary)
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = tokens.cardBackground,
                unfocusedContainerColor = tokens.cardBackground,
                focusedBorderColor = tokens.secondary,
                unfocusedBorderColor = tokens.border
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .testTag("tools_search_input")
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Category Filter Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ToolsCategory.values().forEach { category ->
                FilterChip(
                    selected = selectedCategory == category,
                    onClick = { selectedCategory = category },
                    label = {
                        Text(
                            text = category.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selectedCategory == category) FontWeight.Bold else FontWeight.Normal
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = tokens.primary,
                        selectedLabelColor = tokens.onPrimary,
                        containerColor = tokens.cardBackground,
                        labelColor = tokens.textSecondary
                    ),
                    border = BorderStroke(1.dp, if (selectedCategory == category) tokens.secondary else tokens.border)
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Tools 2-Column Grid
        if (filteredTools.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "No tools found",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = tokens.textPrimary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Try adjusting your search query or category filter.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.textSecondary
                    )
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(gridColumns),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                items(filteredTools, key = { it.id }) { tool ->
                    DirectoryToolCard(tool = tool)
                }
            }
        }
    }
}

@Composable
private fun DirectoryToolCard(
    tool: ToolDefinition,
    modifier: Modifier = Modifier
) {
    val tokens = MaterialTheme.appTokens

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = tool.onClick)
            .testTag(tool.testTag),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = tokens.cardBackground),
        border = BorderStroke(1.dp, tokens.border)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .background(tool.iconTint.copy(alpha = 0.15f), RoundedCornerShape(12.dp))
                        .border(1.dp, tool.iconTint.copy(alpha = 0.35f), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = tool.icon,
                        contentDescription = null,
                        tint = tool.iconTint,
                        modifier = Modifier.size(24.dp)
                    )
                }

                Surface(
                    color = tool.badgeColor.copy(alpha = 0.15f),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, tool.badgeColor.copy(alpha = 0.35f))
                ) {
                    Text(
                        text = tool.badge,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = tool.badgeColor,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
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
}
