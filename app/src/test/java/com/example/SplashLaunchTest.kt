package com.example

import android.app.Application
import android.content.res.Resources
import android.util.TypedValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.example.model.AppTheme
import com.example.model.Screen
import com.example.ui.SplashScreen
import com.example.ui.theme.MyApplicationTheme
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
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SplashLaunchTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Application

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun launchThemeUsesDarkNavyBackgroundInsteadOfWhite() {
        val splashNavy = context.getColor(R.color.splash_navy_bg)
        assertEquals(0xFF030A1C.toInt(), splashNavy)

        val theme: Resources.Theme = context.resources.newTheme()
        theme.applyStyle(R.style.Theme_MyApplication, true)

        val windowBg = TypedValue()
        assertTrue(theme.resolveAttribute(android.R.attr.windowBackground, windowBg, true))
        val resolvedBg = if (windowBg.resourceId != 0) context.getColor(windowBg.resourceId) else windowBg.data
        assertEquals(splashNavy, resolvedBg)
        assertNotEquals(0xFFFFFFFF.toInt(), resolvedBg)

        val splashBg = TypedValue()
        assertTrue(theme.resolveAttribute(android.R.attr.windowSplashScreenBackground, splashBg, true))
        val resolvedSplashBg = if (splashBg.resourceId != 0) context.getColor(splashBg.resourceId) else splashBg.data
        assertEquals(splashNavy, resolvedSplashBg)
    }

    @Test
    fun splashScreenPlaysThreeSecondCinematicSequenceWithExactCopyAndRealLogo() {
        var finishCalls = 0
        composeTestRule.mainClock.autoAdvance = false

        composeTestRule.setContent {
            MyApplicationTheme(appTheme = AppTheme.LIGHT_PROFESSIONAL) {
                SplashScreen(onFinished = { finishCalls++ })
            }
        }

        // 0.0-0.5s: Immediate midnight navy background, logo & text containers mounted, not finished early
        composeTestRule.onNodeWithTag("splash_root").assertExists()
        composeTestRule.onNodeWithTag("splash_logo").assertExists()
        composeTestRule.onNodeWithContentDescription("PDFZentra Logo").assertExists()
        repeat(25) { composeTestRule.mainClock.advanceTimeBy(16L) } // t = 400ms
        assertEquals(0, finishCalls)

        // 0.5-2.6s: Stepped frame-by-frame (16ms) through iris reveal, brand title, and tagline -> no CubicBezierEasing crash
        repeat(140) { composeTestRule.mainClock.advanceTimeBy(16L) } // t = 2,640ms
        assertEquals(0, finishCalls)

        composeTestRule.onNodeWithTag("splash_logo").assertIsDisplayed()
        composeTestRule.onNodeWithTag("splash_brand_title")
            .assertIsDisplayed()
            .assertTextEquals("PDFZentra")
        composeTestRule.onNodeWithTag("splash_tagline")
            .assertIsDisplayed()
            .assertTextEquals("Fast and Powerful PDF.")
        assertEquals(
            0,
            composeTestRule.onAllNodesWithText("Ultimate", substring = true, ignoreCase = true)
                .fetchSemanticsNodes().size
        )

        // 2.5-3.0s completion -> finishes cleanly around 3.0s
        repeat(35) { composeTestRule.mainClock.advanceTimeBy(16L) } // t = 3,200ms
        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()
        assertEquals(1, finishCalls)
    }

    @Test
    fun viewModelFinishSplashTransitionsToMainAndNeverReturnsToSplashOnBack() {
        val viewModel = PdfToolViewModel(context)
        assertEquals(Screen.SPLASH, viewModel.currentScreen.value)

        viewModel.finishSplash()
        assertEquals(Screen.MAIN, viewModel.currentScreen.value)

        // Idempotent if called again after already past splash
        viewModel.finishSplash()
        assertEquals(Screen.MAIN, viewModel.currentScreen.value)

        // Pressing Back from MAIN must not go back to SPLASH
        assertFalse(viewModel.navigateBack())
        assertEquals(Screen.MAIN, viewModel.currentScreen.value)

        // Navigating into a tool and back returns cleanly to MAIN without re-showing SPLASH
        viewModel.navigateTo(Screen.IMAGE_TO_PDF)
        assertEquals(Screen.IMAGE_TO_PDF, viewModel.currentScreen.value)
        assertTrue(viewModel.navigateBack())
        assertEquals(Screen.MAIN, viewModel.currentScreen.value)
        assertFalse(viewModel.navigateBack())
    }

    @Test
    fun pdfToolAppTransitionsFromSplashToMainInThreeSecondsAndPreservesMainHome() {
        val viewModel = PdfToolViewModel(context)
        viewModel.setAppTheme(AppTheme.LIGHT_PROFESSIONAL)
        composeTestRule.mainClock.autoAdvance = false

        composeTestRule.setContent {
            MyApplicationTheme(appTheme = AppTheme.LIGHT_PROFESSIONAL) {
                PdfToolApp(viewModel = viewModel)
            }
        }

        composeTestRule.onNodeWithTag("splash_root").assertExists()

        composeTestRule.mainClock.advanceTimeBy(3_100L)
        composeTestRule.mainClock.advanceTimeBy(500L)
        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()

        assertEquals(Screen.MAIN, viewModel.currentScreen.value)
        assertEquals(
            0,
            composeTestRule.onAllNodesWithTag("app_bar_menu_button").fetchSemanticsNodes().size
        )
        composeTestRule.onNodeWithTag("app_bar_theme_button").assertIsDisplayed()
        composeTestRule.onNodeWithText("Everything PDF, in One Place.").assertIsDisplayed()
    }

    @Test
    fun realMainActivityLaunchesDarkNavyWithoutCrashing() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        assertNotNull(activity)
        assertNotNull(activity.window)
        controller.pause().stop().destroy()
    }
}
