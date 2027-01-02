package com.adawoodjee.notes.poc.ui.theme

import android.content.Context
import com.adawoodjee.notes.poc.R

enum class SilenceTimeout(val seconds: Int) {
    FIFTEEN_SECONDS(15), THIRTY_SECONDS(30), ONE_MINUTE(60), TWO_MINUTES(120), FIVE_MINUTES(300)
}

enum class LinkStyle(val label: Int) {
    TITLE(R.string.link_title_style), URL(R.string.link_url_style),
    PILL(R.string.link_pill_style), SQUARE(R.string.link_square_style);

    fun cycle(delta: Int = 1) = entries[Math.floorMod(ordinal + delta, entries.size)]
}

/**
 * Persists lightweight device-local UI preferences without touching sync or Room schemas.
 */
class UiPreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // Only remember which editor was left open. No body, title or cursor text.
    fun openNoteId(userId: String?): String? =
        if (prefs.getString("open_note_owner", null) == userId) prefs.getString("open_note_id", null) else null

    fun rememberOpenNote(id: String?, userId: String? = null) {
        prefs.edit().putString("open_note_id", id).putString("open_note_owner", userId.takeIf { id != null }).apply()
    }

    var themePreset: ThemePreset
        get() = runCatching {
            ThemePreset.valueOf(prefs.getString(KEY_THEME_PRESET, ThemePreset.MOSS.name) ?: ThemePreset.MOSS.name)
        }.getOrDefault(ThemePreset.MOSS)
        set(value) {
            prefs.edit().putString(KEY_THEME_PRESET, value.name).apply()
        }

    var previousThemePreset: ThemePreset
        get() = runCatching {
            ThemePreset.valueOf(prefs.getString(KEY_PREVIOUS_THEME_PRESET, ThemePreset.MOSS.name) ?: ThemePreset.MOSS.name)
        }.getOrDefault(ThemePreset.MOSS).let { if (it == ThemePreset.MIDNIGHT) ThemePreset.MOSS else it }
        set(value) {
            val safe = if (value == ThemePreset.MIDNIGHT) ThemePreset.MOSS else value
            prefs.edit().putString(KEY_PREVIOUS_THEME_PRESET, safe.name).apply()
        }

    var midnightAutoEnabled: Boolean
        get() = prefs.getBoolean(KEY_MIDNIGHT_AUTO_ENABLED, false)
        set(value) {
            prefs.edit().putBoolean(KEY_MIDNIGHT_AUTO_ENABLED, value).apply()
        }

    var midnightHeaderIconEnabled: Boolean
        get() = prefs.getBoolean(KEY_MIDNIGHT_HEADER_ICON_ENABLED, true)
        set(value) {
            prefs.edit().putBoolean(KEY_MIDNIGHT_HEADER_ICON_ENABLED, value).apply()
        }

    var midnightNightActivated: Boolean
        get() = prefs.getBoolean(KEY_MIDNIGHT_NIGHT_ACTIVATED, false)
        set(value) {
            prefs.edit().putBoolean(KEY_MIDNIGHT_NIGHT_ACTIVATED, value).apply()
        }

    var midnightDismissedNightKey: String?
        get() = prefs.getString(KEY_MIDNIGHT_DISMISSED_NIGHT_KEY, null)
        set(value) {
            prefs.edit().putString(KEY_MIDNIGHT_DISMISSED_NIGHT_KEY, value).apply()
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

    /** Where pictures are kept is told once, with the first one. */
    var pictureNoticeShown: Boolean
        get() = prefs.getBoolean("picture_notice_shown", false)
        set(value) { prefs.edit().putBoolean("picture_notice_shown", value).apply() }

    var showEditDate: Boolean
        get() = prefs.getBoolean("show_edit_date", false)
        set(value) { prefs.edit().putBoolean("show_edit_date", value).apply() }

    var silenceTimeout: SilenceTimeout
        get() {
            val seconds = runCatching { prefs.getInt("silence_seconds", 60) }.getOrNull()
            return SilenceTimeout.entries.firstOrNull { it.seconds == seconds } ?: SilenceTimeout.ONE_MINUTE
        }
        set(value) { prefs.edit().putInt("silence_seconds", value.seconds).apply() }

    var linkStyle: LinkStyle
        get() = LinkStyle.entries.firstOrNull { it.name == prefs.getString("link_style", null) } ?: LinkStyle.TITLE
        set(value) { prefs.edit().putString("link_style", value.name).apply() }

    var blockSpacingEnabled: Boolean
        get() = prefs.getBoolean(KEY_BLOCK_SPACING_ENABLED, true)
        set(value) {
            prefs.edit().putBoolean(KEY_BLOCK_SPACING_ENABLED, value).apply()
        }

    companion object {
        private const val PREFS_NAME = "notes_poc_ui_prefs"
        private const val KEY_THEME_PRESET = "theme_preset"
        private const val KEY_PREVIOUS_THEME_PRESET = "previous_theme_preset"
        private const val KEY_MIDNIGHT_AUTO_ENABLED = "midnight_auto_enabled"
        private const val KEY_MIDNIGHT_HEADER_ICON_ENABLED = "midnight_header_icon_enabled"
        private const val KEY_MIDNIGHT_NIGHT_ACTIVATED = "midnight_night_activated"
        private const val KEY_MIDNIGHT_DISMISSED_NIGHT_KEY = "midnight_dismissed_night_key"
        private const val KEY_APPEARANCE_MODE = "appearance_mode"
        private const val KEY_SHOW_SYNC_NOTICES = "show_sync_notices"
        private const val KEY_LAST_LIST_KIND = "last_list_kind"
        private const val KEY_LAST_HIGHLIGHT_HUE = "last_highlight_hue"
        private const val KEY_BLOCK_SPACING_ENABLED = "block_spacing_enabled"
    }
}
