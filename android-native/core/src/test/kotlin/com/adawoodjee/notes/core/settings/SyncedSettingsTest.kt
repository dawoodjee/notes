package com.adawoodjee.notes.core.settings

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SyncedSettingsTest {
    private val userA = "7f7dfe9f-78d4-47f2-bfb2-58ac6225a4d3"
    private val userB = "11111111-2222-3333-4444-555555555555"
    private val uuidV5Regex =
        Regex("^[0-9a-f]{8}-[0-9a-f]{4}-5[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$")

    @Test
    fun `settingRowId produces deterministic RFC-4122 UUID v5 and prevents delimiter collisions`() {
        val id1 = settingRowId(userA, LOCK_SETTINGS_KEY)
        val id2 = settingRowId(userA, LOCK_SETTINGS_KEY)
        assertEquals(id1, id2)
        assertTrue(uuidV5Regex.matches(id1), "Expected valid UUID v5, got: $id1")

        // Different key -> different ID
        assertNotEquals(settingRowId(userA, LOCK_SETTINGS_KEY), settingRowId(userA, APPEARANCE_KEY))
        // Different user -> different ID
        assertNotEquals(settingRowId(userA, LOCK_SETTINGS_KEY), settingRowId(userB, LOCK_SETTINGS_KEY))
        // Length-prefixed material prevents ("a:b", "c") vs ("a", "b:c") split collision
        assertNotEquals(settingRowId("a:b", "c"), settingRowId("a", "b:c"))
    }

    @Test
    fun `isValidSettingKey validates all shipped keys and rejects camelCase whitespace and overlong keys`() {
        assertTrue(ALL_SETTING_KEYS.all { isValidSettingKey(it) })
        assertTrue(isValidSettingKey("a".repeat(64)))

        val invalidKeys = listOf(
            "",
            "bulletStyle.v1",
            "Bad Key",
            "has space.v1",
            ".leading",
            "trailing.",
            "a..b",
            "under_score.v1",
            "a".repeat(65),
        )
        for (bad in invalidKeys) {
            assertFalse(isValidSettingKey(bad), "Expected '$bad' to be rejected")
        }
    }

    @Test
    fun `lock writing and appearance encode decode round-trip with safe fallbacks`() {
        // LockSettings
        val customLock = LockSettings(enabled = true, afterMs = 60_000L)
        assertEquals(customLock, decodeLockSettings(encodeLockSettings(customLock)))
        assertEquals(LockSettings(enabled = false, afterMs = 300_000L), decodeLockSettings(null))
        assertEquals(LockSettings(enabled = false, afterMs = 300_000L), decodeLockSettings("{bad json"))
        assertEquals(LockSettings(enabled = true, afterMs = 300_000L), decodeLockSettings("""{"enabled":true,"afterMs":-5}"""))

        // WritingSettings
        val compactWriting = WritingSettings(blockSpacing = false)
        assertEquals(compactWriting, decodeWritingSettings(encodeWritingSettings(compactWriting)))
        assertEquals(WritingSettings(blockSpacing = true), decodeWritingSettings(null))
        assertEquals(WritingSettings(blockSpacing = true), decodeWritingSettings("{}"))

        // Appearance
        assertEquals("\"dark\"", encodeAppearance("dark"))
        assertEquals("dark", decodeAppearance(encodeAppearance("dark")))
        assertEquals("light", decodeAppearance("light"))
        assertEquals("system", decodeAppearance(encodeAppearance("invalid-mode")))
        assertEquals("system", decodeAppearance(null))
    }

    @Test
    fun `themeChoice encode decode legacy lime fallback and effective theme resolution`() {
        val mobileLime = ThemeChoice(theme = ThemeChoiceName.LIME, scope = ThemeScope.MOBILE)
        val encoded = encodeThemeChoice(mobileLime)
        assertEquals(mobileLime, decodeThemeChoice(encoded))

        // Legacy bare or JSON string "lime" upgrades to LIME across ALL scopes; "flat" (old default) yields null
        assertEquals(
            ThemeChoice(theme = ThemeChoiceName.LIME, scope = ThemeScope.ALL),
            decodeThemeChoice(raw = null, oldRaw = "lime"),
        )
        assertEquals(
            ThemeChoice(theme = ThemeChoiceName.LIME, scope = ThemeScope.ALL),
            decodeThemeChoice(raw = null, oldRaw = "\"lime\""),
        )
        assertEquals(
            ThemeChoice(theme = ThemeChoiceName.LIME, scope = ThemeScope.ALL),
            decodeThemeChoice(raw = "\"lime\""),
        )
        assertNull(decodeThemeChoice(raw = null, oldRaw = "flat"))
        assertNull(decodeThemeChoice(raw = """{"theme":"unknown","scope":"all"}"""))

        // Effective theme resolution: MINIMAL default on mobile, FLAT default on web
        assertEquals(ThemeChoiceName.MINIMAL, resolveEffectiveThemeName(null, isWeb = false))
        assertEquals(ThemeChoiceName.FLAT, resolveEffectiveThemeName(null, isWeb = true))
        assertEquals(ThemeChoiceName.LIME, resolveEffectiveThemeName(mobileLime, isWeb = false))
        assertEquals(ThemeChoiceName.FLAT, resolveEffectiveThemeName(mobileLime, isWeb = true))

        val webFlat = ThemeChoice(theme = ThemeChoiceName.LIME, scope = ThemeScope.WEB)
        assertEquals(ThemeChoiceName.MINIMAL, resolveEffectiveThemeName(webFlat, isWeb = false))
        assertEquals(ThemeChoiceName.LIME, resolveEffectiveThemeName(webFlat, isWeb = true))
    }
}
