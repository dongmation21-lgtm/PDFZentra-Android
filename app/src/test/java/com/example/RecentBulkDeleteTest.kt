package com.example

import android.app.Application
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.example.model.AppTheme
import com.example.model.BulkDeleteResult
import com.example.ui.RecentFilesScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.util.FileUtils
import com.example.viewmodel.PdfToolViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RecentBulkDeleteTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Application
    private lateinit var viewModel: PdfToolViewModel
    private lateinit var outputDir: File

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        outputDir = FileUtils.createOutputDir(context)
        outputDir.listFiles()?.forEach { it.deleteRecursively() }
        viewModel = PdfToolViewModel(context)
    }

    @After
    fun tearDown() {
        outputDir.listFiles()?.forEach { it.deleteRecursively() }
    }

    private fun createGeneratedFile(name: String, content: String = "PDF content"): File {
        val file = File(outputDir, name)
        file.writeText(content)
        return file
    }

    private fun refreshAndWait(expectedCount: Int? = null) {
        viewModel.refreshRecentFiles()
        val deadline = System.currentTimeMillis() + 5000L
        while (System.currentTimeMillis() < deadline) {
            ShadowLooper.idleMainLooper()
            val files = viewModel.recentFiles.value
            if (expectedCount == null || files.size == expectedCount) {
                if (expectedCount != null) return
            }
            Thread.sleep(20)
        }
        ShadowLooper.idleMainLooper()
    }

    private fun awaitCondition(timeoutMs: Long = 5000L, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            ShadowLooper.idleMainLooper()
            if (condition()) return
            Thread.sleep(20)
        }
        ShadowLooper.idleMainLooper()
        assertTrue("Condition not met within ${timeoutMs}ms", condition())
    }

    private fun runBulkDeleteSync(files: Collection<File>): BulkDeleteResult {
        var result: BulkDeleteResult? = null
        val latch = CountDownLatch(1)
        viewModel.deleteRecentFiles(files) { res ->
            result = res
            latch.countDown()
        }
        val deadline = System.currentTimeMillis() + 5000L
        while (System.currentTimeMillis() < deadline && latch.count > 0) {
            ShadowLooper.idleMainLooper()
            latch.await(25, TimeUnit.MILLISECONDS)
        }
        ShadowLooper.idleMainLooper()
        assertNotNull("Bulk delete callback should fire", result)
        return result!!
    }

    private fun setRecentScreenContent() {
        composeTestRule.setContent {
            val recentFiles by viewModel.recentFiles.collectAsState()
            MyApplicationTheme(appTheme = AppTheme.DARK_BLUE) {
                RecentFilesScreen(
                    viewModel = viewModel,
                    recentFiles = recentFiles,
                    onExploreTools = {}
                )
            }
        }
    }

    // -------------------------------------------------------------------------
    // Scenario 1: Select one file and delete it
    // -------------------------------------------------------------------------
    @Test
    fun scenario1_selectOneFileAndDeleteIt_uiAndStorage() {
        val f1 = createGeneratedFile("report_one.pdf")
        val f2 = createGeneratedFile("report_two.pdf")
        refreshAndWait(2)

        setRecentScreenContent()
        composeTestRule.waitForIdle()

        // Enter selection mode via Select button
        composeTestRule.onNodeWithTag("recent_select_button").performClick()
        composeTestRule.onNodeWithTag("recent_selection_count").assertTextContains("0 files selected")
        composeTestRule.onNodeWithTag("recent_delete_selected_button").assertIsNotEnabled()

        // Select one file
        composeTestRule.onNodeWithTag("recent_files_list")
            .performScrollToNode(hasTestTag("recent_list_card_${f1.name}"))
        composeTestRule.onNodeWithTag("recent_list_card_${f1.name}").performClick()
        composeTestRule.onNodeWithTag("recent_selection_count").assertTextContains("1 file selected")
        composeTestRule.onNodeWithTag("recent_delete_selected_button").assertIsEnabled()

        // Click Delete Selected and confirm dialog
        composeTestRule.onNodeWithTag("recent_delete_selected_button").performClick()
        composeTestRule.onNodeWithText("Delete 1 selected file?").assertIsDisplayed()
        composeTestRule.onNodeWithTag("confirm_bulk_delete_recent_button").performClick()

        awaitCondition { !f1.exists() && viewModel.recentFiles.value.size == 1 }
        composeTestRule.waitForIdle()

        assertFalse(f1.exists())
        assertTrue(f2.exists())
        composeTestRule.onNodeWithTag("recent_list_card_${f2.name}").assertIsDisplayed()
        assertEquals(0, composeTestRule.onAllNodesWithTag("recent_list_card_${f1.name}").fetchSemanticsNodes().size)
    }

    // -------------------------------------------------------------------------
    // Scenario 2: Select multiple files and delete them together
    // -------------------------------------------------------------------------
    @Test
    fun scenario2_selectMultipleFilesAndDeleteTogether() {
        val f1 = createGeneratedFile("alpha.pdf")
        val f2 = createGeneratedFile("beta.pdf")
        val f3 = createGeneratedFile("gamma.docx")
        refreshAndWait(3)

        setRecentScreenContent()
        composeTestRule.waitForIdle()

        // Enter selection mode by long-pressing a card
        composeTestRule.onNodeWithTag("recent_files_list")
            .performScrollToNode(hasTestTag("recent_list_card_${f1.name}"))
        composeTestRule.onNodeWithTag("recent_list_card_${f1.name}")
            .performTouchInput { longClick() }
        composeTestRule.onNodeWithTag("recent_selection_count").assertTextContains("1 file selected")

        // Select second file
        composeTestRule.onNodeWithTag("recent_files_list")
            .performScrollToNode(hasTestTag("recent_list_card_${f3.name}"))
        composeTestRule.onNodeWithTag("recent_list_card_${f3.name}").performClick()
        composeTestRule.onNodeWithTag("recent_selection_count").assertTextContains("2 files selected")

        // Delete Selected -> Confirm
        composeTestRule.onNodeWithTag("recent_delete_selected_button").performClick()
        composeTestRule.onNodeWithText("Delete 2 selected files?").assertIsDisplayed()
        composeTestRule.onNodeWithTag("confirm_bulk_delete_recent_button").performClick()

        awaitCondition { !f1.exists() && !f3.exists() && viewModel.recentFiles.value.size == 1 }
        composeTestRule.waitForIdle()

        assertFalse(f1.exists())
        assertFalse(f3.exists())
        assertTrue(f2.exists())
        assertEquals(listOf(f2.canonicalPath), viewModel.recentFiles.value.map { it.canonicalPath })
    }

    // -------------------------------------------------------------------------
    // Scenario 3: Select All and delete all generated files
    // -------------------------------------------------------------------------
    @Test
    fun scenario3_selectAllAndDeleteAllGeneratedFiles() {
        val f1 = createGeneratedFile("doc1.pdf")
        val f2 = createGeneratedFile("doc2.pdf")
        val f3 = createGeneratedFile("doc3.docx")
        refreshAndWait(3)

        setRecentScreenContent()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("recent_select_button").performClick()
        composeTestRule.onNodeWithTag("recent_select_all_button").performClick()
        composeTestRule.onNodeWithTag("recent_selection_count").assertTextContains("3 files selected")
        composeTestRule.onNodeWithTag("recent_select_all_button").assertTextContains("Deselect All")

        composeTestRule.onNodeWithTag("recent_delete_selected_button").performClick()
        composeTestRule.onNodeWithText("Delete 3 selected files?").assertIsDisplayed()
        composeTestRule.onNodeWithTag("confirm_bulk_delete_recent_button").performClick()

        awaitCondition { !f1.exists() && !f2.exists() && !f3.exists() && viewModel.recentFiles.value.isEmpty() }
        composeTestRule.waitForIdle()

        assertTrue(viewModel.recentFiles.value.isEmpty())
        composeTestRule.onNodeWithText("No files generated yet.").assertIsDisplayed()
    }

    // -------------------------------------------------------------------------
    // Scenario 4: Deselect some files before deletion
    // -------------------------------------------------------------------------
    @Test
    fun scenario4_deselectSomeFilesBeforeDeletion() {
        val f1 = createGeneratedFile("keep_me.pdf")
        val f2 = createGeneratedFile("delete_me_1.pdf")
        val f3 = createGeneratedFile("delete_me_2.pdf")
        refreshAndWait(3)

        setRecentScreenContent()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("recent_select_button").performClick()
        composeTestRule.onNodeWithTag("recent_select_all_button").performClick()
        composeTestRule.onNodeWithTag("recent_selection_count").assertTextContains("3 files selected")

        // Deselect f1 via checkbox
        composeTestRule.onNodeWithTag("recent_files_list")
            .performScrollToNode(hasTestTag("recent_list_card_${f1.name}"))
        composeTestRule.onNodeWithTag("recent_checkbox_${f1.name}").performClick()
        composeTestRule.onNodeWithTag("recent_selection_count").assertTextContains("2 files selected")

        composeTestRule.onNodeWithTag("recent_delete_selected_button").performClick()
        composeTestRule.onNodeWithText("Delete 2 selected files?").assertIsDisplayed()
        composeTestRule.onNodeWithTag("confirm_bulk_delete_recent_button").performClick()

        awaitCondition { !f2.exists() && !f3.exists() && viewModel.recentFiles.value.size == 1 }
        composeTestRule.waitForIdle()

        assertTrue(f1.exists())
        assertFalse(f2.exists())
        assertFalse(f3.exists())
        composeTestRule.onNodeWithTag("recent_list_card_${f1.name}").assertIsDisplayed()
    }

    // -------------------------------------------------------------------------
    // Scenario 5: Cancel a bulk deletion
    // -------------------------------------------------------------------------
    @Test
    fun scenario5_cancelBulkDeletionPreservesAllFiles() {
        val f1 = createGeneratedFile("safe_a.pdf")
        val f2 = createGeneratedFile("safe_b.pdf")
        refreshAndWait(2)

        setRecentScreenContent()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("recent_select_button").performClick()
        composeTestRule.onNodeWithTag("recent_select_all_button").performClick()
        composeTestRule.onNodeWithTag("recent_delete_selected_button").performClick()

        // Confirmation dialog appears; click Cancel
        composeTestRule.onNodeWithText("Delete 2 selected files?").assertIsDisplayed()
        composeTestRule.onNodeWithTag("cancel_bulk_delete_recent_button").performClick()
        composeTestRule.waitForIdle()

        assertTrue(f1.exists())
        assertTrue(f2.exists())
        assertEquals(2, viewModel.recentFiles.value.size)
        // Selection mode remains active so user can adjust selection
        composeTestRule.onNodeWithTag("recent_selection_count").assertTextContains("2 files selected")
    }

    // -------------------------------------------------------------------------
    // Scenario 6: Attempt deletion when no files are selected
    // -------------------------------------------------------------------------
    @Test
    fun scenario6_attemptDeletionWithNoFilesSelectedIsSafeNoOp() {
        val f1 = createGeneratedFile("existing.pdf")
        refreshAndWait(1)

        // UI check: button is disabled when 0 selected
        setRecentScreenContent()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("recent_select_button").performClick()
        composeTestRule.onNodeWithTag("recent_selection_count").assertTextContains("0 files selected")
        composeTestRule.onNodeWithTag("recent_delete_selected_button").assertIsNotEnabled()

        // ViewModel check: direct call with empty collection does not delete anything or crash
        val result = runBulkDeleteSync(emptyList())
        assertEquals(0, result.deletedCount)
        assertEquals(0, result.failedCount)
        assertTrue(f1.exists())
        assertEquals(1, viewModel.recentFiles.value.size)
    }

    // -------------------------------------------------------------------------
    // Scenario 7: Handle inaccessible or already-missing files
    // -------------------------------------------------------------------------
    @Test
    fun scenario7_handleAlreadyMissingAndInaccessibleFilesGracefully() {
        val validFile = createGeneratedFile("deletable.pdf")
        val alreadyMissing = File(outputDir, "already_gone.pdf") // never created / deleted externally
        // A non-empty directory inside outputDir with .pdf name cannot be deleted by File.delete()
        val blockedDirAsPdf = File(outputDir, "locked_dir.pdf").apply {
            mkdirs()
            File(this, "inner_lock").writeText("lock")
        }
        val extraValid = createGeneratedFile("still_present.pdf")
        refreshAndWait(2) // scanRecentFilesFromDisk lists validFile & extraValid

        val result = runBulkDeleteSync(listOf(validFile, alreadyMissing, blockedDirAsPdf))

        assertEquals(1, result.deletedCount)
        assertEquals(1, result.missingFiles.size)
        assertEquals(1, result.failedCount)
        assertTrue(result.hasFailures)

        // Valid file deleted, missing entry handled cleanly, locked entry untouched, non-selected kept
        assertFalse(validFile.exists())
        assertTrue(blockedDirAsPdf.exists())
        assertTrue(extraValid.exists())
        assertEquals(listOf(extraValid.canonicalPath), viewModel.recentFiles.value.map { it.canonicalPath })
    }

    // -------------------------------------------------------------------------
    // Scenario 8: Verify original source files are not deleted
    // -------------------------------------------------------------------------
    @Test
    fun scenario8_originalSourceFilesOutsideGeneratedDirAreProtected() {
        val generated = createGeneratedFile("generated_output.pdf")

        // Create original source image & source PDF outside generated_pdfs
        val originalsDir = File(context.filesDir, "user_originals").apply { mkdirs() }
        val originalPhoto = File(originalsDir, "family_photo.jpg").apply { writeText("JPEG_DATA") }
        val originalSourcePdf = File(context.cacheDir, "original_contract.pdf").apply { writeText("PDF_SRC") }

        // Sibling directory prefix trap (generated_pdfs_evil/secret.pdf)
        val siblingPrefixDir = File(context.filesDir, "generated_pdfs_backup").apply { mkdirs() }
        val siblingFile = File(siblingPrefixDir, "backup.pdf").apply { writeText("BACKUP") }

        refreshAndWait(1)

        val result = runBulkDeleteSync(listOf(generated, originalPhoto, originalSourcePdf, siblingFile))

        assertEquals(1, result.deletedCount)
        assertEquals(3, result.failedCount)
        assertTrue(result.hasFailures)

        assertFalse(generated.exists())
        assertTrue("Original photo must never be deleted", originalPhoto.exists())
        assertTrue("Original source PDF must never be deleted", originalSourcePdf.exists())
        assertTrue("Sibling prefix directory file must never be deleted", siblingFile.exists())

        originalsDir.deleteRecursively()
        originalSourcePdf.delete()
        siblingPrefixDir.deleteRecursively()
    }

    // -------------------------------------------------------------------------
    // Scenario 9: Verify Recent list updates immediately after deletion
    // -------------------------------------------------------------------------
    @Test
    fun scenario9_recentListUpdatesImmediatelyAndCleansCompanionThumbnails() {
        val f1 = createGeneratedFile("thumb_doc_1.pdf")
        val f2 = createGeneratedFile("thumb_doc_2.pdf")
        val companionThumb1 = File(outputDir, "thumb_doc_1.thumb.jpg").apply { writeText("THUMB1") }
        val companionThumb2 = File(outputDir, "thumb_doc_2.thumb.jpg").apply { writeText("THUMB2") }
        refreshAndWait(2)

        setRecentScreenContent()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("recent_list_card_${f1.name}").assertIsDisplayed()
        composeTestRule.onNodeWithTag("recent_list_card_${f2.name}").assertIsDisplayed()

        composeTestRule.onNodeWithTag("recent_select_button").performClick()
        composeTestRule.onNodeWithTag("recent_list_card_${f1.name}").performClick()
        composeTestRule.onNodeWithTag("recent_delete_selected_button").performClick()
        composeTestRule.onNodeWithTag("confirm_bulk_delete_recent_button").performClick()

        // Immediately updates without needing app restart
        awaitCondition {
            viewModel.recentFiles.value.size == 1 &&
                !f1.exists() &&
                !companionThumb1.exists()
        }
        composeTestRule.waitForIdle()

        assertFalse(companionThumb1.exists())
        assertTrue(companionThumb2.exists())
        assertEquals(0, composeTestRule.onAllNodesWithTag("recent_list_card_${f1.name}").fetchSemanticsNodes().size)
        composeTestRule.onNodeWithTag("recent_list_card_${f2.name}").assertIsDisplayed()
        composeTestRule.onNodeWithTag("recent_bulk_delete_feedback").assertIsDisplayed()
    }

    // -------------------------------------------------------------------------
    // Scenario 10: Verify individual deletion still works
    // -------------------------------------------------------------------------
    @Test
    fun scenario10_individualDeleteStillWorksAsExpected() {
        val f1 = createGeneratedFile("single_delete_target.pdf")
        val f2 = createGeneratedFile("single_delete_keeper.pdf")
        refreshAndWait(2)

        setRecentScreenContent()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("recent_delete_single_${f1.name}").performClick()
        composeTestRule.onNodeWithText("Permanently Delete File?").assertIsDisplayed()
        composeTestRule.onNodeWithTag("confirm_delete_recent_button").performClick()

        awaitCondition { !f1.exists() && viewModel.recentFiles.value.size == 1 }
        composeTestRule.waitForIdle()

        assertFalse(f1.exists())
        assertTrue(f2.exists())
        assertEquals(0, composeTestRule.onAllNodesWithTag("recent_list_card_${f1.name}").fetchSemanticsNodes().size)
        composeTestRule.onNodeWithTag("recent_list_card_${f2.name}").assertIsDisplayed()
    }

    // -------------------------------------------------------------------------
    // Additional: Grid view selection mode works seamlessly too
    // -------------------------------------------------------------------------
    @Test
    fun gridViewSelectionModeAndBulkDeleteWorks() {
        val f1 = createGeneratedFile("grid_one.pdf")
        val f2 = createGeneratedFile("grid_two.pdf")
        refreshAndWait(2)

        setRecentScreenContent()
        composeTestRule.waitForIdle()

        // Switch to grid view
        composeTestRule.onNodeWithTag("recent_view_toggle").performClick()
        composeTestRule.onNodeWithTag("recent_grid_card_${f1.name}").assertIsDisplayed()

        // Enter selection mode & select one item
        composeTestRule.onNodeWithTag("recent_select_button").performClick()
        composeTestRule.onNodeWithTag("recent_grid_card_${f1.name}").performClick()
        composeTestRule.onNodeWithTag("recent_selection_count").assertTextContains("1 file selected")

        composeTestRule.onNodeWithTag("recent_delete_selected_button").performClick()
        composeTestRule.onNodeWithTag("confirm_bulk_delete_recent_button").performClick()

        awaitCondition { !f1.exists() && viewModel.recentFiles.value.size == 1 }
        composeTestRule.waitForIdle()

        assertFalse(f1.exists())
        assertTrue(f2.exists())
    }

    // -------------------------------------------------------------------------
    // Additional: UI Partial Failure Dialog & Concurrency Guard
    // -------------------------------------------------------------------------
    @Test
    fun uiPartialFailureShowsDialogAndRetainsUnremovableFile() {
        val f1 = createGeneratedFile("removable.pdf")
        val f2 = createGeneratedFile("becomes_locked.pdf")
        refreshAndWait(2)

        setRecentScreenContent()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("recent_select_button").performClick()
        composeTestRule.onNodeWithTag("recent_select_all_button").performClick()
        composeTestRule.onNodeWithTag("recent_delete_selected_button").performClick()
        composeTestRule.onNodeWithText("Delete 2 selected files?").assertIsDisplayed()

        // Replace f2 on disk with a non-empty directory before confirming delete so File.delete() fails cleanly
        assertTrue(f2.delete())
        assertTrue(f2.mkdirs())
        File(f2, "lock").writeText("locked")

        composeTestRule.onNodeWithTag("confirm_bulk_delete_recent_button").performClick()

        awaitCondition { !f1.exists() }
        composeTestRule.waitForIdle()

        // Failure summary dialog is displayed cleanly and can be dismissed
        composeTestRule.onNodeWithText("Deletion Issue").assertIsDisplayed()
        composeTestRule.onNodeWithTag("dismiss_bulk_delete_error_button").performClick()
        composeTestRule.waitForIdle()

        assertFalse(f1.exists())
        assertTrue(f2.exists())
        f2.deleteRecursively()
    }

    @Test
    fun concurrentBulkDeleteCallsAreSafelyGuarded() {
        val targets = (1..4).map { createGeneratedFile("dup_target_$it.pdf") }
        val keepers = (1..4).map { createGeneratedFile("keeper_$it.pdf") }
        refreshAndWait(8)

        val doneLatch = CountDownLatch(2)
        val results = java.util.Collections.synchronizedList(mutableListOf<BulkDeleteResult>())

        viewModel.deleteRecentFiles(targets) { res ->
            results.add(res)
            doneLatch.countDown()
        }
        viewModel.deleteRecentFiles(targets) { res ->
            results.add(res)
            doneLatch.countDown()
        }

        val deadline = System.currentTimeMillis() + 5000L
        while (System.currentTimeMillis() < deadline && doneLatch.count > 0) {
            ShadowLooper.idleMainLooper()
            doneLatch.await(25, TimeUnit.MILLISECONDS)
        }
        ShadowLooper.idleMainLooper()

        assertEquals(2, results.size)
        // First completes normally; second is either safely rejected by the concurrency guard or cleanly reports already-removed files
        assertTrue(results.any { it.deletedCount == 4 && !it.hasFailures })
        assertTrue(results.all {
            (it.deletedCount == 4 && !it.hasFailures) ||
                (it.hasFailures && it.deletedCount == 0) ||
                (it.missingFiles.size == 4 && !it.hasFailures)
        })
        assertTrue(targets.none { it.exists() })
        assertTrue(keepers.all { it.exists() })
        assertEquals(4, viewModel.recentFiles.value.size)
        assertFalse(viewModel.isDeletingRecentFiles.value)
    }
}

