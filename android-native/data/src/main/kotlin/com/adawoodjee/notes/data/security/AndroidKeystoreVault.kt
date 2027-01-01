package com.adawoodjee.notes.data.security

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.adawoodjee.notes.core.crypto.Keys
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Hardware-backed [Vault] storing secrets encrypted under an Android Keystore
 * AES-256-GCM master key (`notes_poc_master_v1`) inside app-private SharedPreferences.
 *
 * Keys and tokens are never logged.
 */
@OptIn(ExperimentalEncodingApi::class)
class AndroidKeystoreVault(context: Context) : Vault {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Synchronized
    override fun getOrCreateDbPassphrase(): ByteArray {
        val stored = prefs.getString(KEY_DB_PASSPHRASE, null)
        if (stored != null) {
            return decryptBytes(stored)
        }
        val created = Keys.generateDeviceKey()
        prefs.edit().putString(KEY_DB_PASSPHRASE, encryptBytes(created)).commit()
        return created
    }

    @Synchronized
    override fun getOrCreateDataKey(): ByteArray {
        val stored = prefs.getString(KEY_DATA_KEY, null)
        if (stored != null) {
            return decryptBytes(stored)
        }
        val created = Keys.generateDataKey()
        prefs.edit()
            .putString(KEY_DATA_KEY, encryptBytes(created))
            .putBoolean(KEY_ADOPTED_ACCOUNT_KEY, false)
            .commit()
        return created
    }

    @Synchronized
    override fun hasAdoptedAccountKey(): Boolean =
        prefs.getBoolean(KEY_ADOPTED_ACCOUNT_KEY, false)

    @Synchronized
    override fun setDataKey(key: ByteArray, adoptedForAccount: Boolean) {
        require(key.size == Keys.KEY_BYTES) { "Expected a ${Keys.KEY_BYTES}-byte data key, got ${key.size}" }
        prefs.edit()
            .putString(KEY_DATA_KEY, encryptBytes(key))
            .putBoolean(KEY_ADOPTED_ACCOUNT_KEY, adoptedForAccount)
            .commit()
    }

    @Synchronized
    override fun getSession(): AuthSession? {
        val stored = prefs.getString(KEY_SESSION, null) ?: return null
        return try {
            val plainJson = decryptBytes(stored).decodeToString()
            json.decodeFromString<AuthSession>(plainJson)
        } catch (_: Exception) {
            null
        }
    }

    @Synchronized
    override fun setSession(session: AuthSession?) {
        if (session == null) {
            prefs.edit().remove(KEY_SESSION).commit()
        } else {
            val encoded = json.encodeToString(session).encodeToByteArray()
            prefs.edit().putString(KEY_SESSION, encryptBytes(encoded)).commit()
        }
    }

    @Synchronized
    override fun clearSessionAndAccountKey() {
        prefs.edit()
            .remove(KEY_SESSION)
            .remove(KEY_DATA_KEY)
            .putBoolean(KEY_ADOPTED_ACCOUNT_KEY, false)
            .commit()
    }

    private fun getOrCreateMasterKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getEntry(MASTER_KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
        if (existing != null) return existing.secretKey

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            MASTER_KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private fun encryptBytes(plaintext: ByteArray): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateMasterKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext)
        return "${Base64.encode(iv)}:${Base64.encode(ciphertext)}"
    }

    private fun decryptBytes(encoded: String): ByteArray {
        val sep = encoded.indexOf(':')
        require(sep > 0 && sep < encoded.lastIndex) { "Malformed vault entry" }
        val iv = Base64.decode(encoded.substring(0, sep))
        val ciphertext = Base64.decode(encoded.substring(sep + 1))
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateMasterKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(ciphertext)
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val MASTER_KEY_ALIAS = "notes_poc_master_v1"
        private const val PREFS_NAME = "notes_poc_vault"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128

        private const val KEY_DB_PASSPHRASE = "db_passphrase_v1"
        private const val KEY_DATA_KEY = "data_key_v1"
        private const val KEY_ADOPTED_ACCOUNT_KEY = "adopted_account_key_v1"
        private const val KEY_SESSION = "auth_session_v1"
    }
}
