package com.example

import android.app.Application
import android.content.Context
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.model.AppTheme
import com.example.model.CompletionDialogButtonStyle
import com.example.model.CompletionDialogConfig
import com.example.model.CompletionDialogPosition
import com.example.model.CompletionDialogThemeMode
import com.example.model.OperationResult
import com.example.ui.SettingsScreen
import com.example.ui.components.OperationResultDialog
import com.example.ui.components.hybridGlassStyleFor
import com.example.ui.components.resolveHybridGlassTheme
import com.example.ui.theme.MyApplicationTheme
import com.example.viewmodel.PdfToolViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class CleanHybridGlassDialogTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Application
    private lateinit var sampleOutputFile: File

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("pdf_tool_completion_dialog_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        context.getSharedPreferences("pdf_tool_theme_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()

        sampleOutputFile = File(context.cacheDir, "hybrid_glass_sample.pdf").apply {
            writeText("%PDF-1.4\n% Clean Hybrid Glass Test\n")
        }
    }

    @Test
    fun preservedDefaultSettingsMatchExactSpecification() {
        val config = CompletionDialogConfig()
        assertEquals(CompletionDialogThemeMode.AUTOMATIC, config.themeMode)
        assertEquals(88, config.backgroundOpacityPercent)
        assertEquals(35, config.backgroundBlurPercent)
        assertEquals(88, config.widthPercent)
        assertEquals(400, config.preferredHeightDp)
        assertEquals(26, config.cornerRadiusDp)
        assertEquals(CompletionDialogPosition.CENTER, config.position)
        assertEquals(CompletionDialogButtonStyle.MIXED, config.buttonStyle)
        assertFalse(config.compactSpacing)
        assertTrue(config.showSuccessTitle)
        assertTrue(config.showFileInfo)
    }

    @Test
    fun viewModelPersistsAndResetsCompletionDialogConfig() {
        val vm = PdfToolViewModel(context)
        assertEquals(CompletionDialogConfig(), vm.completionDialogConfig.value)

        vm.updateCompletionDialogConfig {
            it.copy(
                backgroundOpacityPercent = 82,
                backgroundBlurPercent = 45,
                position = CompletionDialogPosition.BOTTOM
            )
        }
        assertEquals(82, vm.completionDialogConfig.value.backgroundOpacityPercent)
        assertEquals(45, vm.completionDialogConfig.value.backgroundBlurPercent)
        assertEquals(CompletionDialogPosition.BOTTOM, vm.completionDialogConfig.value.position)

        // Simulate app restart
        val restartedVm = PdfToolViewModel(context)
        assertEquals(82, restartedVm.completionDialogConfig.value.backgroundOpacityPercent)
        assertEquals(CompletionDialogPosition.BOTTOM, restartedVm.completionDialogConfig.value.position)

        restartedVm.resetCompletionDialogConfig()
        assertEquals(CompletionDialogConfig(), restartedVm.completionDialogConfig.value)
    }

    @Test
    fun hybridGlassAdaptsAutomaticallyAcrossAllFourThemesWithAccessibleContrast() {
        val config = CompletionDialogConfig()
        val darkBlue = hybridGlassStyleFor(resolveHybridGlassTheme(AppTheme.DARK_BLUE, config), config)
        val lightPro = hybridGlassStyleFor(resolveHybridGlassTheme(AppTheme.LIGHT_PROFESSIONAL, config), config)
        val goldRed = hybridGlassStyleFor(resolveHybridGlassTheme(AppTheme.GOLD_RED, config), config)
        val emeraldGraphite = hybridGlassStyleFor(resolveHybridGlassTheme(AppTheme.EMERALD_GRAPHITE, config), config)

        // Dark Blue uses sharp light typography; Light Professional uses sharp dark typography
        assertTrue(darkBlue.titleColor.luminance() > 0.8f)
        assertTrue(lightPro.titleColor.luminance() < 0.1f)
        assertTrue(goldRed.titleColor.luminance() > 0.85f)
        assertTrue(emeraldGraphite.titleColor.luminance() > 0.85f)

        // Distinct accent/button treatments per theme
        assertNotEquals(darkBlue.primaryBtnContainer, emeraldGraphite.primaryBtnContainer)
        assertNotEquals(darkBlue.primaryBtnContainer, goldRed.primaryBtnContainer)
        assertNotEquals(lightPro.outlinedBtnContent, darkBlue.outlinedBtnContent)
    }

    @Test
    fun operationResultDialogDisplaysGlassSurfaceFileInfoAndAllActionButtonsInDarkBlue() {
        verifyDialogRenderingForTheme(AppTheme.DARK_BLUE)
    }

    @Test
    fun operationResultDialogDisplaysGlassSurfaceFileInfoAndAllActionButtonsInLightProfessional() {
        verifyDialogRenderingForTheme(AppTheme.LIGHT_PROFESSIONAL)
    }

    @Test
    fun operationResultDialogDisplaysGlassSurfaceFileInfoAndAllActionButtonsInGoldRed() {
        verifyDialogRenderingForTheme(AppTheme.GOLD_RED)
    }

    @Test
    fun operationResultDialogDisplaysGlassSurfaceFileInfoAndAllActionButtonsInEmeraldGraphite() {
        verifyDialogRenderingForTheme(AppTheme.EMERALD_GRAPHITE)
    }

    private fun verifyDialogRenderingForTheme(theme: AppTheme) {
        var shareToToolClicked = false
        var finishClicked = false
        val result = OperationResult(
            title = "PDF Created Successfully",
            message = "Your document is ready.",
            isSuccess = true,
            file = sampleOutputFile,
            fileSizeBytes = sampleOutputFile.length(),
            pageCount = 4
        )

        composeRule.setContent {
            MyApplicationTheme(appTheme = theme) {
                OperationResultDialog(
                    result = result,
                    onShareToTool = { shareToToolClicked = true },
                    config = CompletionDialogConfig(),
                    onDismiss = { finishClicked = true }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("result_glass_surface").assertIsDisplayed()
        composeRule.onNodeWithTag("result_success_title").assertIsDisplayed()
        composeRule.onNodeWithTag("result_file_info_card").assertIsDisplayed()
        composeRule.onNodeWithText("hybrid_glass_sample.pdf").assertIsDisplayed()
        composeRule.onNodeWithText("4 page(s)").assertIsDisplayed()

        composeRule.onNodeWithTag("result_share_to_tool_button").assertIsDisplayed()
        composeRule.onNodeWithTag("result_save_downloads_button").assertIsDisplayed()
        composeRule.onNodeWithTag("result_choose_location_button").assertIsDisplayed()
        composeRule.onNodeWithTag("result_open_button").assertIsDisplayed()
        composeRule.onNodeWithTag("result_share_button").assertIsDisplayed()
        composeRule.onNodeWithTag("result_done_button").assertIsDisplayed()

        composeRule.onNodeWithTag("result_share_to_tool_button").performClick()
        assertTrue(shareToToolClicked)
        composeRule.onNodeWithTag("result_done_button").performClick()
        assertTrue(finishClicked)
    }

    @Test
    fun settingsScreenOpensCompletionDialogCustomizerWithPreservedDefaults() {
        val vm = PdfToolViewModel(context)

        composeRule.setContent {
            MyApplicationTheme(appTheme = AppTheme.DARK_BLUE) {
                SettingsScreen(
                    viewModel = vm,
                    recentFilesCount = 0
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_completion_dialog_button")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Completion Dialog Appearance").assertIsDisplayed()
        composeRule.onNodeWithTag("completion_customizer_preview").assertIsDisplayed()
        composeRule.onNodeWithText("Background Opacity").performScrollTo().assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("88%", substring = true).fetchSemanticsNodes().size >= 2)
        composeRule.onNodeWithText("Background Blur").performScrollTo().assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("35%", substring = true).fetchSemanticsNodes().isNotEmpty())
        composeRule.onNodeWithText("400dp", substring = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("26dp", substring = true).performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("completion_customizer_done_button").performClick()
        composeRule.waitForIdle()
    }
}
