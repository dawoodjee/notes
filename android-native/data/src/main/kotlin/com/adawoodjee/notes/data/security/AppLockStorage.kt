package com.adawoodjee.notes.data.security

import android.content.Context
import android.content.SharedPreferences
import java.security.MessageDigest
import java.security.SecureRandom
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Boot-safe local preferences mirror for app lock PIN/timeout, anonymous weekly counts diary,
 * erased-account notice persistence, remembered user ID, and cached profile metadata.
 *
 * Stored in app-private `SharedPreferences` (`notes_poc_app_lock`) so lock checks can run
 * synchronously before opening the encrypted Room database.
 */
@OptIn(ExperimentalEncodingApi::class)
class AppLockStorage(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val secureRandom: SecureRandom = SecureRandom()

    var lockEnabled: Boolean
        @Synchronized
        get() = prefs.getBoolean(KEY_LOCK_ENABLED, false)
        @Synchronized
        set(value) {
            prefs.edit().putBoolean(KEY_LOCK_ENABLED, value).commit()
        }

    var lockAfterMs: Long
        @Synchronized
        get() = prefs.getLong(KEY_LOCK_AFTER_MS, DEFAULT_LOCK_AFTER_MS)
        @Synchronized
        set(value) {
            prefs.edit().putLong(KEY_LOCK_AFTER_MS, value.coerceAtLeast(0L)).commit()
        }

    var lastBackgroundedAtMs: Long?
        @Synchronized
        get() = if (prefs.contains(KEY_LAST_BACKGROUNDED_AT_MS)) {
            prefs.getLong(KEY_LAST_BACKGROUNDED_AT_MS, 0L)
        } else {
            null
        }
        @Synchronized
        set(value) {
            val editor = prefs.edit()
            if (value == null) {
                editor.remove(KEY_LAST_BACKGROUNDED_AT_MS)
            } else {
                editor.putLong(KEY_LAST_BACKGROUNDED_AT_MS, value)
            }
            editor.commit()
        }

    var weeklyDiaryJson: String?
        @Synchronized
        get() = prefs.getString(KEY_WEEKLY_DIARY_JSON, null)
        @Synchronized
        set(value) {
            putOrRemoveString(KEY_WEEKLY_DIARY_JSON, value)
        }

    var erasedNoticePending: Boolean
        @Synchronized
        get() = prefs.getBoolean(KEY_ERASED_NOTICE_PENDING, false)
        @Synchronized
        set(value) {
            prefs.edit().putBoolean(KEY_ERASED_NOTICE_PENDING, value).commit()
        }

    var lastSignedInUserId: String?
        @Synchronized
        get() = prefs.getString(KEY_LAST_SIGNED_IN_USER_ID, null)
        @Synchronized
        set(value) {
            putOrRemoveString(KEY_LAST_SIGNED_IN_USER_ID, value)
        }

    var cachedProfileFullName: String?
        @Synchronized
        get() = prefs.getString(KEY_CACHED_PROFILE_FULL_NAME, null)
        @Synchronized
        set(value) {
            putOrRemoveString(KEY_CACHED_PROFILE_FULL_NAME, value)
        }

    var cachedProfileUsername: String?
        @Synchronized
        get() = prefs.getString(KEY_CACHED_PROFILE_USERNAME, null)
        @Synchronized
        set(value) {
            putOrRemoveString(KEY_CACHED_PROFILE_USERNAME, value)
        }

    var cachedProfileUsernameChangedAt: String?
        @Synchronized
        get() = prefs.getString(KEY_CACHED_PROFILE_USERNAME_CHANGED_AT, null)
        @Synchronized
        set(value) {
            putOrRemoveString(KEY_CACHED_PROFILE_USERNAME_CHANGED_AT, value)
        }

    @Synchronized
    fun hasPin(): Boolean =
        !prefs.getString(KEY_PIN_SALT, null).isNullOrEmpty() &&
            !prefs.getString(KEY_PIN_HASH, null).isNullOrEmpty()

    @Synchronized
    fun setPin(pin: String) {
        require(pin.isNotBlank()) { "PIN must not be blank" }
        val salt = ByteArray(PIN_SALT_BYTES).also(secureRandom::nextBytes)
        val digest = hashPin(salt = salt, pin = pin)
        prefs.edit()
            .putString(KEY_PIN_SALT, Base64.encode(salt))
            .putString(KEY_PIN_HASH, Base64.encode(digest))
            .commit()
    }

    @Synchronized
    fun verifyPin(pin: String): Boolean {
        val saltB64 = prefs.getString(KEY_PIN_SALT, null) ?: return false
        val hashB64 = prefs.getString(KEY_PIN_HASH, null) ?: return false
        return try {
            val salt = Base64.decode(saltB64)
            val expected = Base64.decode(hashB64)
            if (salt.size != PIN_SALT_BYTES || expected.size != SHA256_BYTES) return false
            val candidate = hashPin(salt = salt, pin = pin)
            MessageDigest.isEqual(expected, candidate)
        } catch (_: Exception) {
            false
        }
    }

    @Synchronized
    fun clearPin() {
        prefs.edit()
            .remove(KEY_PIN_SALT)
            .remove(KEY_PIN_HASH)
            .commit()
    }

    @Synchronized
    fun shouldLockNow(nowMs: Long, isColdStart: Boolean = false): Boolean {
        if (!lockEnabled || !hasPin()) return false
        if (isColdStart) return true
        val backgroundedAt = lastBackgroundedAtMs ?: return false
        if (nowMs < backgroundedAt) return true
        return (nowMs - backgroundedAt) >= lockAfterMs.coerceAtLeast(0L)
    }

    @Synchronized
    fun clearAccountLocalState(clearLock: Boolean = false) {
        val editor = prefs.edit()
            .remove(KEY_LAST_SIGNED_IN_USER_ID)
            .remove(KEY_CACHED_PROFILE_FULL_NAME)
            .remove(KEY_CACHED_PROFILE_USERNAME)
            .remove(KEY_CACHED_PROFILE_USERNAME_CHANGED_AT)
        if (clearLock) {
            editor
                .remove(KEY_LOCK_ENABLED)
                .remove(KEY_LOCK_AFTER_MS)
                .remove(KEY_LAST_BACKGROUNDED_AT_MS)
                .remove(KEY_PIN_SALT)
                .remove(KEY_PIN_HASH)
        }
        editor.commit()
    }

    private fun hashPin(salt: ByteArray, pin: String): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(salt)
        return md.digest(pin.encodeToByteArray())
    }

    private fun putOrRemoveString(key: String, value: String?) {
        val editor = prefs.edit()
        if (value == null) {
            editor.remove(key)
        } else {
            editor.putString(key, value)
        }
        editor.commit()
    }

    companion object {
        const val PREFS_NAME: String = "notes_poc_app_lock"
        const val DEFAULT_LOCK_AFTER_MS: Long = 300_000L
        private const val PIN_SALT_BYTES: Int = 16
        private const val SHA256_BYTES: Int = 32

        private const val KEY_LOCK_ENABLED = "lock_enabled_v1"
        private const val KEY_LOCK_AFTER_MS = "lock_after_ms_v1"
        private const val KEY_LAST_BACKGROUNDED_AT_MS = "last_backgrounded_at_ms_v1"
        private const val KEY_PIN_SALT = "pin_salt_v1"
        private const val KEY_PIN_HASH = "pin_hash_v1"
        private const val KEY_WEEKLY_DIARY_JSON = "weekly_diary_json_v1"
        private const val KEY_ERASED_NOTICE_PENDING = "erased_notice_pending_v1"
        private const val KEY_LAST_SIGNED_IN_USER_ID = "last_signed_in_user_id_v1"
        private const val KEY_CACHED_PROFILE_FULL_NAME = "cached_profile_full_name_v1"
        private const val KEY_CACHED_PROFILE_USERNAME = "cached_profile_username_v1"
        private const val KEY_CACHED_PROFILE_USERNAME_CHANGED_AT = "cached_profile_username_changed_at_v1"
    }
}
