package com.adawoodjee.notes.poc.ui.list

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.junit4.createComposeRule
import com.adawoodjee.notes.poc.ui.components.EmptySmileWatermark
import com.adawoodjee.notes.poc.ui.theme.NotesTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LoadingSmileTest {
    @get:Rule val compose = createComposeRule()

    @Test fun spinnerWaitsForSlowReadAndDisappearsWhenReady() {
        val loading = mutableStateOf(true)
        compose.mainClock.autoAdvance = false
        compose.setContent { NotesTheme { EmptySmileWatermark(loading = loading.value) } }
        val spinner = compose.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate))
        compose.mainClock.advanceTimeBy(200)
        spinner.assertDoesNotExist()
        compose.mainClock.advanceTimeBy(250)
        spinner.assertExists()
        loading.value = false
        compose.mainClock.advanceTimeBy(50)
        spinner.assertDoesNotExist()
    }
}
