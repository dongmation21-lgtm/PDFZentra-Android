package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.AppThemeSelectorDialog
import com.example.ui.theme.appTokens
import com.example.viewmodel.PdfToolViewModel

enum class MainNavTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    HOME("Home", Icons.Filled.Home, Icons.Outlined.Home, "bottom_nav_home"),
    RECENT("Recent", Icons.Filled.History, Icons.Outlined.History, "bottom_nav_recent"),
    TOOLS("Tools", Icons.Filled.GridView, Icons.Outlined.GridView, "bottom_nav_tools"),
    SETTINGS("Settings", Icons.Filled.Settings, Icons.Outlined.Settings, "bottom_nav_settings")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(viewModel: PdfToolViewModel) {
    val recentFiles by viewModel.recentFiles.collectAsState()
    val currentTheme by viewModel.appTheme.collectAsState()
    val tokens = MaterialTheme.appTokens

    var selectedTabIndex by remember { mutableIntStateOf(0) }
    var showThemeDialog by remember { mutableStateOf(false) }

    // Android Back navigation: If on tab 1, 2, or 3, return to Home (Tab 0)
    BackHandler(enabled = selectedTabIndex != 0) {
        selectedTabIndex = 0
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(vertical = 4.dp)
                    ) {
                        // PDFZentra Logo
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(tokens.primary.copy(alpha = 0.18f))
                                .border(1.dp, tokens.primary.copy(alpha = 0.4f), RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.PictureAsPdf,
                                contentDescription = null,
                                tint = tokens.secondary,
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        Column {
                            Text(
                                text = "PDFZentra",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = tokens.textPrimary
                            )
                            Text(
                                text = "Fast, Safe & Memory-Efficient",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.textSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showThemeDialog = true },
                        modifier = Modifier.testTag("app_bar_theme_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Palette,
                            contentDescription = "Theme",
                            tint = tokens.secondary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = tokens.surface,
                    titleContentColor = tokens.textPrimary
                )
            )
        },
        bottomBar = {
            NavigationBar(
                containerColor = tokens.surface,
                contentColor = tokens.textPrimary,
                tonalElevation = 8.dp,
                modifier = Modifier
                    .border(
                        BorderStroke(1.dp, tokens.border.copy(alpha = 0.6f)),
                        RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
                    )
                    .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
            ) {
                MainNavTab.values().forEachIndexed { index, tab ->
                    val isSelected = selectedTabIndex == index
                    NavigationBarItem(
                        selected = isSelected,
                        onClick = { selectedTabIndex = index },
                        icon = {
                            if (tab == MainNavTab.RECENT && recentFiles.isNotEmpty()) {
                                BadgedBox(
                                    badge = {
                                        Badge(
                                            containerColor = tokens.primary,
                                            contentColor = tokens.onPrimary
                                        ) {
                                            Text("${recentFiles.size}")
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                }
                            } else {
                                Icon(
                                    imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                                    contentDescription = tab.label
                                )
                            }
                        },
                        label = {
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = tokens.onPrimary,
                            selectedTextColor = if (tokens.isDark) tokens.secondary else tokens.primary,
                            indicatorColor = tokens.primary,
                            unselectedIconColor = tokens.textSecondary,
                            unselectedTextColor = tokens.textSecondary
                        ),
                        modifier = Modifier.testTag(tab.testTag)
                    )
                }
            }
        },
        containerColor = tokens.background
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            Crossfade(
                targetState = selectedTabIndex,
                modifier = Modifier.fillMaxSize(),
                label = "bottom_nav_tab_crossfade"
            ) { tabIndex ->
                when (tabIndex) {
                    0 -> HomeDashboardContent(
                        viewModel = viewModel,
                        recentFiles = recentFiles,
                        onNavigateToRecent = { selectedTabIndex = 1 },
                        onNavigateToTools = { selectedTabIndex = 2 },
                        modifier = Modifier.fillMaxSize()
                    )
                    1 -> RecentFilesScreen(
                        viewModel = viewModel,
                        recentFiles = recentFiles,
                        onExploreTools = { selectedTabIndex = 2 },
                        modifier = Modifier.fillMaxSize()
                    )
                    2 -> ToolsDirectoryScreen(
                        viewModel = viewModel,
                        modifier = Modifier.fillMaxSize()
                    )
                    3 -> SettingsScreen(
                        viewModel = viewModel,
                        recentFilesCount = recentFiles.size,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }

    // Quick Theme Switcher Dialog (opened by top-right palette icon)
    if (showThemeDialog) {
        AppThemeSelectorDialog(
            currentTheme = currentTheme,
            onSelectTheme = { theme -> viewModel.setAppTheme(theme) },
            onDismiss = { showThemeDialog = false }
        )
    }
}
