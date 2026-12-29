package com.adawoodjee.notes.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class UserInitialsTest {
    @Test
    fun fullNameUsesFirstAndLastInitials() {
        assertEquals("AL", getInitials("Ada Lovelace", "ada_l", "ada@example.com"))
        assertEquals("AD", getInitials("Adam Dawoodjee", null, null))
        assertEquals("A", getInitials("Adam", null, null))
    }

    @Test
    fun usernameSplitsOnSpacesAndUnderscoresWhenFullNameMissing() {
        assertEquals("QC", getInitials("   ", "quiet_comet", "user@example.com"))
        assertEquals("N", getInitials(null, "nova", "user@example.com"))
    }

    @Test
    fun emailPrefixUsedWhenNameAndUsernameMissing() {
        assertEquals("AD", getInitials(null, null, "adam@notes.casa"))
        assertEquals("A", getInitials("", "", "a@notes.casa"))
        assertEquals("?", getInitials(null, null, null))
        assertEquals("?", getInitials("", "", "@notes.casa"))
    }
}
