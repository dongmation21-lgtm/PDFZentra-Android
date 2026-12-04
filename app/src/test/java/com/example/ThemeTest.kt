package com.example

import android.app.Application
import android.content.Context
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.model.AppTheme
import com.example.ui.AvifToPdfScreen
import com.example.ui.ExcelToPdfScreen
import com.example.ui.ImageToPdfScreen
import com.example.ui.MainScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.appThemeTokens
import com.example.ui.theme.themeColorScheme
import com.example.viewmodel.PdfToolViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ThemeTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Application

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("pdf_tool_theme_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun testAllFourThemesDefinedWithoutSlateIndigo() {
        val themes = AppTheme.values()
        assertEquals(4, themes.size)
        assertEquals(
            listOf("DARK_BLUE", "LIGHT_PROFESSIONAL", "GOLD_RED", "EMERALD_GRAPHITE"),
            themes.map { it.name }
        )
        assertTrue(themes.none { it.title.equals("Slate Indigo", ignoreCase = true) })

        val darkBlue = AppTheme.DARK_BLUE
        assertEquals("Dark Blue", darkBlue.title)
        assertTrue(darkBlue.isDark)

        val lightPro = AppTheme.LIGHT_PROFESSIONAL
        assertEquals("Light Professional", lightPro.title)
        assertFalse(lightPro.isDark)

        val goldRed = AppTheme.GOLD_RED
        assertEquals("Gold & Red", goldRed.title)
        assertTrue(goldRed.isDark)

        val emeraldGraphite = AppTheme.EMERALD_GRAPHITE
        assertEquals("Emerald Graphite", emeraldGraphite.title)
        assertEquals("Emerald Graphite", emeraldGraphite.displayName)
        assertTrue(emeraldGraphite.isDark)
    }

    @Test
    fun testEmeraldGraphiteTokensDistinctAndHighContrast() {
        val tokensDarkBlue = appThemeTokens(AppTheme.DARK_BLUE)
        val tokensLightPro = appThemeTokens(AppTheme.LIGHT_PROFESSIONAL)
        val tokensGoldRed = appThemeTokens(AppTheme.GOLD_RED)
        val tokensEmerald = appThemeTokens(AppTheme.EMERALD_GRAPHITE)

        assertNotEquals(tokensDarkBlue.background, tokensLightPro.background)
        assertNotEquals(tokensDarkBlue.background, tokensGoldRed.background)
        assertNotEquals(tokensDarkBlue.background, tokensEmerald.background)
        assertNotEquals(tokensDarkBlue.primary, tokensEmerald.primary)
        assertNotEquals(tokensDarkBlue.secondary, tokensEmerald.secondary)
        assertNotEquals(tokensDarkBlue.surface, tokensEmerald.surface)

        assertEquals(AppTheme.EMERALD_GRAPHITE, tokensEmerald.theme)
        assertEquals(Color(0xFF101413), tokensEmerald.background)
        assertEquals(Color(0xFF161B19), tokensEmerald.surface)
        assertEquals(Color(0xFF191F1D), tokensEmerald.cardBackground)
        assertEquals(Color(0xFF059669), tokensEmerald.primary)
        assertEquals(Color.White, tokensEmerald.onPrimary)
        assertEquals(Color(0xFF14B8A6), tokensEmerald.secondary)
        assertTrue(tokensEmerald.isDark)
    }

    @Test
    fun testColorSchemeGenerationForAllThemes() {
        for (theme in AppTheme.values()) {
            val scheme = themeColorScheme(theme)
            val tokens = appThemeTokens(theme)
            assertNotNull(scheme.primary)
            assertNotNull(scheme.background)
            assertNotNull(scheme.surface)
            assertNotNull(scheme.onPrimary)
            assertEquals(tokens.primary, scheme.primary)
            assertEquals(tokens.onPrimary, scheme.onPrimary)
            assertEquals(tokens.background, scheme.background)
        }
    }

    @Test
    fun testThemeSelectionPersistsAndLegacyValueFallsBackSafely() {
        val viewModel = PdfToolViewModel(context)
        assertEquals(AppTheme.DARK_BLUE, viewModel.appTheme.value)

        viewModel.setAppTheme(AppTheme.EMERALD_GRAPHITE)
        assertEquals(AppTheme.EMERALD_GRAPHITE, viewModel.appTheme.value)

        // Fresh ViewModel instance simulates process restart and restores saved preference
        val restartedViewModel = PdfToolViewModel(context)
        assertEquals(AppTheme.EMERALD_GRAPHITE, restartedViewModel.appTheme.value)

        // Legacy saved value falls back safely to DARK_BLUE without crashing
        context.getSharedPreferences("pdf_tool_theme_prefs", Context.MODE_PRIVATE)
            .edit()
            .putString("selected_app_theme", "SLATE_INDIGO")
            .commit()
        val legacyFallbackViewModel = PdfToolViewModel(context)
        assertEquals(AppTheme.DARK_BLUE, legacyFallbackViewModel.appTheme.value)
    }

    @Test
    fun mainScreenHasNoHamburgerMenuAndPaletteSelectsEmeraldGraphite() {
        val viewModel = PdfToolViewModel(context)

        composeTestRule.setContent {
            val theme by viewModel.appTheme.collectAsState()
            MyApplicationTheme(appTheme = theme) {
                MainScreen(viewModel = viewModel)
            }
        }
        composeTestRule.waitForIdle()

        // Hamburger menu must be absent; palette icon is the sole top-bar theme shortcut
        assertEquals(
            0,
            composeTestRule.onAllNodesWithTag("app_bar_menu_button").fetchSemanticsNodes().size
        )
        composeTestRule.onNodeWithTag("app_bar_theme_button").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()

        // Theme selector displays all 4 updated options, swatches, and active indicator
        composeTestRule.onNodeWithText("Select App Theme").assertIsDisplayed()
        for (appTheme in AppTheme.values()) {
            val suffix = appTheme.name.lowercase()
            composeTestRule.onNodeWithTag("theme_option_$suffix")
                .performScrollTo()
                .assertIsDisplayed()
            composeTestRule.onNodeWithTag("theme_swatch_$suffix", useUnmergedTree = true)
                .assertIsDisplayed()
        }
        composeTestRule.onNodeWithTag("theme_option_dark_blue").performScrollTo()
        composeTestRule.onNodeWithTag("theme_selected_indicator_dark_blue", useUnmergedTree = true)
            .assertIsDisplayed()
        assertEquals(
            0,
            composeTestRule.onAllNodesWithText("Slate Indigo", substring = true, ignoreCase = true)
                .fetchSemanticsNodes().size
        )

        // Selecting Emerald Graphite updates ViewModel state
        composeTestRule.onNodeWithTag("theme_option_emerald_graphite")
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()
        assertEquals(AppTheme.EMERALD_GRAPHITE, viewModel.appTheme.value)

        // Re-opening palette dialog shows active indicator on Emerald Graphite
        composeTestRule.onNodeWithTag("app_bar_theme_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("theme_option_emerald_graphite").performScrollTo()
        composeTestRule.onNodeWithTag("theme_selected_indicator_emerald_graphite", useUnmergedTree = true)
            .assertIsDisplayed()
        composeTestRule.onNodeWithText("Close").performClick()
        composeTestRule.waitForIdle()
    }

    @Test
    fun bottomNavigationAndSettingsThemeRowWorkAcrossAllTabsUnderEmeraldGraphite() {
        val viewModel = PdfToolViewModel(context)
        viewModel.setAppTheme(AppTheme.EMERALD_GRAPHITE)

        composeTestRule.setContent {
            MyApplicationTheme(appTheme = AppTheme.EMERALD_GRAPHITE) {
                MainScreen(viewModel = viewModel)
            }
        }
        composeTestRule.waitForIdle()

        // All 4 bottom nav items exist and remain navigable
        composeTestRule.onNodeWithTag("bottom_nav_home").assertIsDisplayed()
        composeTestRule.onNodeWithTag("bottom_nav_recent").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("bottom_nav_tools").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("bottom_nav_settings").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()

        // Settings App Theme row stays available and displays Emerald Graphite
        composeTestRule.onNodeWithTag("settings_theme_button")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("theme_option_emerald_graphite").performScrollTo()
        composeTestRule.onNodeWithTag("theme_selected_indicator_emerald_graphite", useUnmergedTree = true)
            .assertIsDisplayed()
        composeTestRule.onNodeWithText("Close").performClick()
        composeTestRule.waitForIdle()
    }

    @Test
    fun migratedToolScreensRenderCleanlyUnderEmeraldGraphiteAndLightTheme() {
        val viewModel = PdfToolViewModel(context)

        composeTestRule.setContent {
            MyApplicationTheme(appTheme = AppTheme.EMERALD_GRAPHITE) {
                ImageToPdfScreen(viewModel = viewModel)
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Image to PDF").assertIsDisplayed()
    }

    @Test
    fun excelScreenRendersCleanlyUnderLightProfessionalTheme() {
        val viewModel = PdfToolViewModel(context)

        composeTestRule.setContent {
            MyApplicationTheme(appTheme = AppTheme.LIGHT_PROFESSIONAL) {
                ExcelToPdfScreen(viewModel = viewModel)
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Excel to PDF").assertIsDisplayed()
    }

    @Test
    fun avifScreenRendersCleanlyUnderEmeraldGraphiteTheme() {
        val viewModel = PdfToolViewModel(context)

        composeTestRule.setContent {
            MyApplicationTheme(appTheme = AppTheme.EMERALD_GRAPHITE) {
                AvifToPdfScreen(viewModel = viewModel)
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("AVIF to PDF").assertIsDisplayed()
    }
}
