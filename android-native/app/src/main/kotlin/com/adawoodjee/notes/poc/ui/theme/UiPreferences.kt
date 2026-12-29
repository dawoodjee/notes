package com.adawoodjee.notes.poc.ui.theme

import android.content.Context

/**
 * Persists lightweight device-local UI preferences without touching sync or Room schemas.
 */
class UiPreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var themePreset: ThemePreset
        get() = runCatching {
            ThemePreset.valueOf(prefs.getString(KEY_THEME_PRESET, ThemePreset.MOSS.name) ?: ThemePreset.MOSS.name)
        }.getOrDefault(ThemePreset.MOSS)
        set(value) {
            prefs.edit().putString(KEY_THEME_PRESET, value.name).apply()
        }

    var appearanceMode: AppearanceMode
        get() = runCatching {
            AppearanceMode.valueOf(
                prefs.getString(KEY_APPEARANCE_MODE, AppearanceMode.SYSTEM.name) ?: AppearanceMode.SYSTEM.name,
            )
        }.getOrDefault(AppearanceMode.SYSTEM)
        set(value) {
            prefs.edit().putString(KEY_APPEARANCE_MODE, value.name).apply()
        }

    /** Off by default per Adam's decision (persistent issues >3 occurrences or >=24h still surface on list). */
    var showSyncNotices: Boolean
        get() = prefs.getBoolean(KEY_SHOW_SYNC_NOTICES, false)
        set(value) {
            prefs.edit().putBoolean(KEY_SHOW_SYNC_NOTICES, value).apply()
        }

    var lastUsedListKind: String
        get() = prefs.getString(KEY_LAST_LIST_KIND, "checkbox") ?: "checkbox"
        set(value) {
            prefs.edit().putString(KEY_LAST_LIST_KIND, value).apply()
        }

    var lastHighlightHueKey: String
        get() = prefs.getString(KEY_LAST_HIGHLIGHT_HUE, "purple") ?: "purple"
        set(value) {
            prefs.edit().putString(KEY_LAST_HIGHLIGHT_HUE, value).apply()
        }

    var blockSpacingEnabled: Boolean
        get() = prefs.getBoolean(KEY_BLOCK_SPACING_ENABLED, true)
        set(value) {
            prefs.edit().putBoolean(KEY_BLOCK_SPACING_ENABLED, value).apply()
        }

    companion object {
        private const val PREFS_NAME = "notes_poc_ui_prefs"
        private const val KEY_THEME_PRESET = "theme_preset"
        private const val KEY_APPEARANCE_MODE = "appearance_mode"
        private const val KEY_SHOW_SYNC_NOTICES = "show_sync_notices"
        private const val KEY_LAST_LIST_KIND = "last_list_kind"
        private const val KEY_LAST_HIGHLIGHT_HUE = "last_highlight_hue"
        private const val KEY_BLOCK_SPACING_ENABLED = "block_spacing_enabled"
    }
}
