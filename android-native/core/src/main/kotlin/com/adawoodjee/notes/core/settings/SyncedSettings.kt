package com.adawoodjee.notes.core.settings

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import java.security.MessageDigest

const val LOCK_SETTINGS_KEY: String = "lock.v1"
const val APPEARANCE_KEY: String = "appearance.v1"
const val OLD_APP_THEME_KEY: String = "theme.v1"
const val APP_THEME_KEY: String = "theme.v2"
const val FORMAT_USE_KEY: String = "formatuse.v1"
const val WRITING_KEY: String = "writing.v1"

val ALL_SETTING_KEYS: List<String> = listOf(
    LOCK_SETTINGS_KEY,
    APPEARANCE_KEY,
    OLD_APP_THEME_KEY,
    APP_THEME_KEY,
    FORMAT_USE_KEY,
    WRITING_KEY,
)

private val SETTING_KEY_REGEX: Regex = Regex("^[a-z0-9]+(\\.[a-z0-9]+)*$")
private const val HEX_DIGITS: String = "0123456789abcdef"
private const val DEFAULT_LOCK_AFTER_MS: Long = 300_000L
private val VALID_APPEARANCES: Set<String> = setOf("light", "dark", "system")

private val settingsJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

@Serializable
data class LockSettings(
    val enabled: Boolean = false,
    val afterMs: Long = DEFAULT_LOCK_AFTER_MS,
)

@Serializable
data class WritingSettings(
    val blockSpacing: Boolean = true,
)

enum class ThemeChoiceName(val wireName: String) {
    MINIMAL("minimal"),
    FLAT("flat"),
    LIME("lime"),
    ;

    companion object {
        fun fromWire(value: String?): ThemeChoiceName? =
            entries.firstOrNull { it.wireName == value }
    }
}

enum class ThemeScope(val wireName: String) {
    ALL("all"),
    WEB("web"),
    MOBILE("mobile"),
    ;

    companion object {
        fun fromWire(value: String?): ThemeScope? =
            entries.firstOrNull { it.wireName == value }
    }
}

data class ThemeChoice(
    val theme: ThemeChoiceName,
    val scope: ThemeScope,
)

@Serializable
private data class ThemeChoiceWire(
    val theme: String,
    val scope: String,
)

fun isValidSettingKey(key: String): Boolean =
    key.length in 1..64 && SETTING_KEY_REGEX.matches(key)

/**
 * Deterministic UUIDv5-shaped row ID derived from `(userId, key)` with length-prefixed SHA-256,
 * matching `lib/settings/settingRowId.ts` byte-for-byte.
 */
fun settingRowId(userId: String, key: String): String {
    val material = "${userId.length}:$userId:${key.length}:$key"
    val digest = MessageDigest.getInstance("SHA-256").digest(material.encodeToByteArray())
    val chars = CharArray(32)
    for (i in 0 until 16) {
        val b = digest[i].toInt() and 0xff
        chars[i * 2] = HEX_DIGITS[b ushr 4]
        chars[i * 2 + 1] = HEX_DIGITS[b and 0x0f]
    }
    chars[12] = '5'
    val variantNibble = (Character.digit(chars[16], 16) and 0x3) or 0x8
    chars[16] = HEX_DIGITS[variantNibble]

    val h = chars.concatToString()
    return "${h.substring(0, 8)}-${h.substring(8, 12)}-${h.substring(12, 16)}-${h.substring(16, 20)}-${h.substring(20, 32)}"
}

fun encodeLockSettings(settings: LockSettings): String =
    settingsJson.encodeToString(settings)

fun decodeLockSettings(raw: String?): LockSettings {
    if (raw.isNullOrBlank()) return LockSettings()
    return try {
        val obj = settingsJson.parseToJsonElement(raw) as? JsonObject ?: return LockSettings()
        val enabled = (obj["enabled"] as? JsonPrimitive)?.booleanOrNull ?: false
        val afterMs = (obj["afterMs"] as? JsonPrimitive)?.longOrNull
            ?.takeIf { it >= 0L }
            ?: DEFAULT_LOCK_AFTER_MS
        LockSettings(enabled = enabled, afterMs = afterMs)
    } catch (_: Exception) {
        LockSettings()
    }
}

fun encodeWritingSettings(settings: WritingSettings): String =
    settingsJson.encodeToString(settings)

fun decodeWritingSettings(raw: String?): WritingSettings {
    if (raw.isNullOrBlank()) return WritingSettings()
    return try {
        val obj = settingsJson.parseToJsonElement(raw) as? JsonObject ?: return WritingSettings()
        val blockSpacing = (obj["blockSpacing"] as? JsonPrimitive)?.booleanOrNull ?: true
        WritingSettings(blockSpacing = blockSpacing)
    } catch (_: Exception) {
        WritingSettings()
    }
}

fun encodeAppearance(mode: String): String {
    val normalized = if (mode in VALID_APPEARANCES) mode else "system"
    return settingsJson.encodeToString(normalized)
}

fun decodeAppearance(raw: String?): String {
    val candidate = unwrapStringValue(raw) ?: return "system"
    return if (candidate in VALID_APPEARANCES) candidate else "system"
}

fun encodeThemeChoice(choice: ThemeChoice): String =
    settingsJson.encodeToString(
        ThemeChoiceWire(
            theme = choice.theme.wireName,
            scope = choice.scope.wireName,
        ),
    )

fun decodeThemeChoice(raw: String?, oldRaw: String? = null): ThemeChoice? {
    if (!raw.isNullOrBlank()) {
        try {
            val element = settingsJson.parseToJsonElement(raw)
            if (element is JsonObject) {
                val theme = ThemeChoiceName.fromWire((element["theme"] as? JsonPrimitive)?.contentOrNull)
                val scope = ThemeScope.fromWire((element["scope"] as? JsonPrimitive)?.contentOrNull)
                if (theme != null && scope != null) {
                    return ThemeChoice(theme = theme, scope = scope)
                }
            }
        } catch (_: Exception) {
            // Fall through to legacy string check.
        }
    }

    val legacy = unwrapStringValue(oldRaw) ?: unwrapStringValue(raw)
    return if (legacy == ThemeChoiceName.LIME.wireName) {
        ThemeChoice(theme = ThemeChoiceName.LIME, scope = ThemeScope.ALL)
    } else {
        null
    }
}

fun resolveEffectiveThemeName(choice: ThemeChoice?, isWeb: Boolean = false): ThemeChoiceName {
    val defaultTheme = if (isWeb) ThemeChoiceName.FLAT else ThemeChoiceName.MINIMAL
    val targetScope = if (isWeb) ThemeScope.WEB else ThemeScope.MOBILE
    return if (choice != null && (choice.scope == ThemeScope.ALL || choice.scope == targetScope)) {
        choice.theme
    } else {
        defaultTheme
    }
}

private fun unwrapStringValue(raw: String?): String? {
    if (raw.isNullOrBlank()) return null
    val trimmed = raw.trim()
    return try {
        val el = settingsJson.parseToJsonElement(trimmed)
        if (el is JsonPrimitive && el.isString) el.content else trimmed
    } catch (_: Exception) {
        trimmed
    }
}

object SyncedSettings {
    const val LOCK_SETTINGS_KEY: String = com.adawoodjee.notes.core.settings.LOCK_SETTINGS_KEY
    const val APPEARANCE_KEY: String = com.adawoodjee.notes.core.settings.APPEARANCE_KEY
    const val OLD_APP_THEME_KEY: String = com.adawoodjee.notes.core.settings.OLD_APP_THEME_KEY
    const val APP_THEME_KEY: String = com.adawoodjee.notes.core.settings.APP_THEME_KEY
    const val FORMAT_USE_KEY: String = com.adawoodjee.notes.core.settings.FORMAT_USE_KEY
    const val WRITING_KEY: String = com.adawoodjee.notes.core.settings.WRITING_KEY
    val ALL_SETTING_KEYS: List<String> = com.adawoodjee.notes.core.settings.ALL_SETTING_KEYS

    fun isValidSettingKey(key: String): Boolean =
        com.adawoodjee.notes.core.settings.isValidSettingKey(key)

    fun settingRowId(userId: String, key: String): String =
        com.adawoodjee.notes.core.settings.settingRowId(userId, key)

    fun encodeLockSettings(settings: LockSettings): String =
        com.adawoodjee.notes.core.settings.encodeLockSettings(settings)

    fun decodeLockSettings(raw: String?): LockSettings =
        com.adawoodjee.notes.core.settings.decodeLockSettings(raw)

    fun encodeWritingSettings(settings: WritingSettings): String =
        com.adawoodjee.notes.core.settings.encodeWritingSettings(settings)

    fun decodeWritingSettings(raw: String?): WritingSettings =
        com.adawoodjee.notes.core.settings.decodeWritingSettings(raw)

    fun encodeAppearance(mode: String): String =
        com.adawoodjee.notes.core.settings.encodeAppearance(mode)

    fun decodeAppearance(raw: String?): String =
        com.adawoodjee.notes.core.settings.decodeAppearance(raw)

    fun encodeThemeChoice(choice: ThemeChoice): String =
        com.adawoodjee.notes.core.settings.encodeThemeChoice(choice)

    fun decodeThemeChoice(raw: String?, oldRaw: String? = null): ThemeChoice? =
        com.adawoodjee.notes.core.settings.decodeThemeChoice(raw, oldRaw)

    fun resolveEffectiveThemeName(choice: ThemeChoice?, isWeb: Boolean = false): ThemeChoiceName =
        com.adawoodjee.notes.core.settings.resolveEffectiveThemeName(choice, isWeb)
}
