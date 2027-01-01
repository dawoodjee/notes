package com.adawoodjee.notes.poc.ui

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import com.adawoodjee.notes.poc.ui.sync.*
import com.adawoodjee.notes.poc.ui.theme.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "en-w320dp-h800dp")
class EditorSettingsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun choicesAreCollapsedAndPersistFromEachMenu() {
        val prefs = UiPreferences(RuntimeEnvironment.getApplication())
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.5f)) {
                NotesTheme {
                    SettingsSheet(false, SettingsPage.WRITING, ThemePreset.entries.first(),
                        AppearanceMode.entries.first(), false, blockSpacingEnabled = true,
                        showSyncNotices = false, lockEnabled = false, lockAfterMs = 0,
                        biometricAvailable = false, hasPin = false,
                        weeklyCounts = WeeklyCountsUiState(false, null, null, null),
                        folders = emptyList(), issues = emptyList(), dataMessage = null,
                        deleteError = null, busy = false, onSelectThemePreset = {},
                        onSelectAppearanceMode = {}, onSelectThemeScopeAllDevices = {},
                        onToggleBlockSpacing = {}, onToggleShowSyncNotices = {},
                        onToggleLockEnabled = {}, onSelectLockAfterMs = {}, onSavePin = {},
                        onRemovePin = {}, onToggleWeeklyCounts = {}, onExportZip = { _, _ -> },
                        onImportZip = {}, onRequestAccountDeletion = {}, onClearIssues = {},
                        onCreateStressNote = {}, onDismiss = {})
                }
            }
        }
        compose.onNodeWithText("Wide").assertDoesNotExist()
        compose.onNodeWithText("5 minutes").assertDoesNotExist()
        openChoice("Default link style", "Title")
        compose.onNodeWithText("Wide").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNode(hasText("Default link style") and hasText("Wide")).assertHasClickAction()
        assertEquals(LinkStyle.SQUARE, prefs.linkStyle)
        openChoice("Stop dictation after silence", "1 minute")
        compose.onNodeWithText("5 minutes").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(SilenceTimeout.FIVE_MINUTES, prefs.silenceTimeout)
    }

    private fun openChoice(title: String, value: String) {
        val row = compose.onNode(hasText(title) and hasText(value)).performScrollTo().assertIsDisplayed()
        val titleBounds = compose.onNodeWithText(title, useUnmergedTree = true).getUnclippedBoundsInRoot()
        val valueBounds = compose.onNodeWithText(value, useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue(titleBounds.right <= valueBounds.left)
        row.performSemanticsAction(SemanticsActions.OnClick)
    }
}
