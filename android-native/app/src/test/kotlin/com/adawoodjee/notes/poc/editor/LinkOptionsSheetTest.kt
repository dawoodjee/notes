package com.adawoodjee.notes.poc.editor

import android.app.Application
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.adawoodjee.notes.poc.ui.editor.LinkOptionsSheet
import com.adawoodjee.notes.poc.ui.theme.NotesTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w320dp-h640dp")
class LinkOptionsSheetTest {
    @get:Rule val compose = createComposeRule()

    @Test fun doubleTapOnLongHostOpensOnce() {
        val host = "a-very-long-subdomain.very-long-domain.example.org"
        val link = TappedLink("segment", 0, 4, "Site", "https://$host", true)
        val opened = mutableListOf<String>()
        compose.setContent {
            NotesTheme {
                LinkOptionsSheet(link, true, { opened.add(it) }, {}, {}, { _, _ -> }, {}, {})
            }
        }
        compose.onNodeWithText(host).assertHasClickAction().assertHeightIsAtLeast(48.dp)
            .performTouchInput { doubleClick() }
        compose.runOnIdle { assertEquals(listOf(link.url), opened) }
    }
}
