package com.adawoodjee.notes.core.crypto

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * On-the-wire and at-rest AES-256-GCM envelope format:
 *
 *     enc:v1:<base64 nonce (12 bytes)>:<base64 ciphertext || 16-byte GCM tag>
 *
 * Byte-for-byte compatible with `/lib/crypto/envelope.ts`.
 */
@OptIn(ExperimentalEncodingApi::class)
object Envelope {
    const val PREFIX: String = "enc:v1:"
    const val NONCE_BYTES: Int = 12
    const val TAG_BITS: Int = 128

    private const val KEY_BYTES: Int = 32
    private const val TAG_BYTES: Int = TAG_BITS / 8
    private const val TRANSFORMATION: String = "AES/GCM/NoPadding"
    private const val KEY_ALGORITHM: String = "AES"

    private val secureRandom: SecureRandom = SecureRandom()

    fun isEncrypted(value: String): Boolean = value.startsWith(PREFIX)

    fun encrypt(plaintext: String, key: ByteArray): String {
        require(key.size == KEY_BYTES) { "Expected a $KEY_BYTES-byte key, got ${key.size}" }

        val nonce = ByteArray(NONCE_BYTES)
        secureRandom.nextBytes(nonce)

        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(key, KEY_ALGORITHM),
            GCMParameterSpec(TAG_BITS, nonce),
        )
        val ciphertextWithTag = cipher.doFinal(plaintext.encodeToByteArray())
        return "$PREFIX${Base64.encode(nonce)}:${Base64.encode(ciphertextWithTag)}"
    }

    /**
     * Extracts the base64 nonce identifying this specific write, or `null` if [value]
     * is null, legacy plaintext, or malformed.
     */
    fun envelopeNonce(value: String?): String? {
        if (value.isNullOrEmpty() || !isEncrypted(value)) return null
        val end = value.indexOf(':', PREFIX.length)
        return if (end > PREFIX.length) value.substring(PREFIX.length, end) else null
    }

    /**
     * Decrypts an `enc:v1:` envelope, or returns [value] unchanged for pre-encryption
     * legacy plaintext rows.
     *
     * Throws [IllegalArgumentException] on malformed envelopes/base64/key sizes and
     * [java.security.GeneralSecurityException] (specifically [javax.crypto.AEADBadTagException])
     * on wrong key or tampered ciphertext.
     */
    fun decrypt(value: String, key: ByteArray): String {
        if (!isEncrypted(value)) return value
        require(key.size == KEY_BYTES) { "Expected a $KEY_BYTES-byte key, got ${key.size}" }

        val parts = value.substring(PREFIX.length).split(':')
        require(parts.size == 2 && parts[0].isNotEmpty() && parts[1].isNotEmpty()) {
            "Malformed encrypted value"
        }

        val nonce = Base64.decode(parts[0])
        val ciphertextWithTag = Base64.decode(parts[1])
        require(nonce.size == NONCE_BYTES) {
            "Malformed nonce: expected $NONCE_BYTES bytes, got ${nonce.size}"
        }
        require(ciphertextWithTag.size >= TAG_BYTES) {
            "Malformed ciphertext: shorter than GCM authentication tag"
        }

        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(key, KEY_ALGORITHM),
            GCMParameterSpec(TAG_BITS, nonce),
        )
        return cipher.doFinal(ciphertextWithTag).decodeToString()
    }
}

fun isEncrypted(value: String): Boolean = Envelope.isEncrypted(value)

fun encrypt(plaintext: String, key: ByteArray): String = Envelope.encrypt(plaintext, key)

fun decrypt(value: String, key: ByteArray): String = Envelope.decrypt(value, key)

fun envelopeNonce(value: String?): String? = Envelope.envelopeNonce(value)
