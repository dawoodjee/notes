package com.adawoodjee.notes.core.crypto

import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * How a recovery code is written down (not how HKDF runs).
 * Absent `format` in `user_keys.kdf_params` resolves to [CROCKFORD25] for legacy records.
 */
enum class RecoveryFormat(val wireName: String) {
    WORDS12("words12"),
    CROCKFORD25("crockford25"),
    ;

    companion object {
        val LEGACY: RecoveryFormat = CROCKFORD25
        val CURRENT: RecoveryFormat = WORDS12

        fun fromWire(value: String?): RecoveryFormat {
            if (value == null) return CROCKFORD25
            return entries.firstOrNull { it.wireName == value }
                ?: throw IllegalArgumentException("Unknown recovery format: $value")
        }
    }
}

class UnwrapError(
    message: String = "That key could not open this data.",
    cause: Throwable? = null,
) : Exception(message, cause)

class WrongRecoveryCodeError(
    message: String = "That recovery code doesn't match this account.",
    cause: Throwable? = null,
) : Exception(message, cause)

@OptIn(ExperimentalEncodingApi::class)
object Keys {
    const val KEY_BYTES: Int = 32
    const val SALT_BYTES: Int = 16
    const val RECOVERY_WORDS: Int = 12
    const val RECOVERY_CHARS: Int = 25

    private const val HMAC_SHA256: String = "HmacSHA256"
    private const val SHA256_BYTES: Int = 32
    private const val CROCKFORD: String = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
    private const val HEX_DIGITS: String = "0123456789abcdef"

    private val FINGERPRINT_INFO: ByteArray = "notes-key-fingerprint-v1".encodeToByteArray()
    private val RECOVERY_INFO: ByteArray = "notes-recovery-v1".encodeToByteArray()

    private val NON_LOWER_ALPHA_RE: Regex = Regex("[^a-z]+")
    private val NON_UPPER_ALNUM_RE: Regex = Regex("[^0-9A-Z]")
    private val CONFUSABLE_ONE_RE: Regex = Regex("[IL]")

    private val secureRandom: SecureRandom = SecureRandom()

    /**
     * RFC 5869 HKDF-SHA256 (Extract + Expand).
     * Per RFC 5869 Section 2.2, a null or empty [salt] defaults to [SHA256_BYTES] zero bytes.
     */
    fun hkdfSha256(
        ikm: ByteArray,
        salt: ByteArray?,
        info: ByteArray,
        length: Int,
    ): ByteArray {
        require(length in 1..(255 * SHA256_BYTES)) { "Invalid HKDF output length: $length" }

        val extractSalt = if (salt == null || salt.isEmpty()) ByteArray(SHA256_BYTES) else salt
        val mac = Mac.getInstance(HMAC_SHA256)
        mac.init(SecretKeySpec(extractSalt, HMAC_SHA256))
        val prk = mac.doFinal(ikm)

        mac.init(SecretKeySpec(prk, HMAC_SHA256))
        val okm = ByteArray(length)
        var prevT = ByteArray(0)
        var offset = 0
        var counter = 1
        while (offset < length) {
            mac.update(prevT)
            mac.update(info)
            mac.update(counter.toByte())
            prevT = mac.doFinal()

            val toCopy = minOf(SHA256_BYTES, length - offset)
            prevT.copyInto(okm, destinationOffset = offset, startIndex = 0, endIndex = toCopy)
            offset += toCopy
            counter++
        }
        return okm
    }

    fun generateDataKey(): ByteArray = randomBytes(KEY_BYTES)

    fun generateDeviceKey(): ByteArray = randomBytes(KEY_BYTES)

    fun generateSalt(): String = Base64.encode(randomBytes(SALT_BYTES))

    fun keyFingerprint(dataKey: ByteArray): String {
        val derived = hkdfSha256(
            ikm = dataKey,
            salt = null,
            info = FINGERPRINT_INFO,
            length = 16,
        )
        return bytesToLowerHex(derived)
    }

    fun wrapWith(secret: ByteArray, wrappingKey: ByteArray): String =
        Envelope.encrypt(Base64.encode(secret), wrappingKey)

    fun unwrapWith(blob: String, wrappingKey: ByteArray): ByteArray {
        try {
            if (!Envelope.isEncrypted(blob)) throw UnwrapError()
            return Base64.decode(Envelope.decrypt(blob, wrappingKey))
        } catch (e: UnwrapError) {
            throw e
        } catch (e: Exception) {
            throw UnwrapError(cause = e)
        }
    }

    fun normalizeRecoveryCode(code: String, format: RecoveryFormat): String =
        when (format) {
            RecoveryFormat.WORDS12 -> {
                code.lowercase()
                    .split(NON_LOWER_ALPHA_RE)
                    .filter { it.isNotEmpty() }
                    .joinToString("-")
            }
            RecoveryFormat.CROCKFORD25 -> {
                code.uppercase()
                    .replace(NON_UPPER_ALNUM_RE, "")
                    .replace(CONFUSABLE_ONE_RE, "1")
                    .replace('O', '0')
            }
        }

    fun deriveKeyFromRecoveryCode(
        code: String,
        saltB64: String,
        format: RecoveryFormat,
    ): ByteArray = hkdfSha256(
        ikm = normalizeRecoveryCode(code, format).encodeToByteArray(),
        salt = Base64.decode(saltB64),
        info = RECOVERY_INFO,
        length = KEY_BYTES,
    )

    fun wrapDataKeyWithRecoveryCode(
        dataKey: ByteArray,
        code: String,
        saltB64: String,
        format: RecoveryFormat,
    ): String = Envelope.encrypt(
        plaintext = Base64.encode(dataKey),
        key = deriveKeyFromRecoveryCode(code, saltB64, format),
    )

    fun unwrapDataKeyWithRecoveryCode(
        wrapped: String,
        code: String,
        saltB64: String,
        format: RecoveryFormat,
    ): ByteArray {
        try {
            if (!Envelope.isEncrypted(wrapped)) throw WrongRecoveryCodeError()
            val plainB64 = Envelope.decrypt(wrapped, deriveKeyFromRecoveryCode(code, saltB64, format))
            return Base64.decode(plainB64)
        } catch (e: WrongRecoveryCodeError) {
            throw e
        } catch (e: Exception) {
            throw WrongRecoveryCodeError(cause = e)
        }
    }

    /**
     * Generates a 12-word (132-bit) recovery code joined by `-`, using uniform 11-bit
     * rejection sampling matching `/lib/crypto/keys.ts`.
     */
    fun generateRecoveryCode(): String {
        val words = ArrayList<String>(RECOVERY_WORDS)
        while (words.size < RECOVERY_WORDS) {
            val bytes = randomBytes(2 * (RECOVERY_WORDS - words.size) + 8)
            var i = 0
            while (i + 1 < bytes.size && words.size < RECOVERY_WORDS) {
                val hi = bytes[i].toInt() and 0xff
                val lo = bytes[i + 1].toInt() and 0xff
                val value = ((hi shl 8) or lo) and 0x7ff
                if (value < WORDLIST.size) {
                    words.add(WORDLIST[value])
                }
                i += 2
            }
        }
        return words.joinToString("-")
    }

    /** Legacy 25-character Crockford base32 recovery code generator (5 groups of 5). */
    fun generateLegacyRecoveryCode(): String {
        val bytes = randomBytes(16)
        var bits = 0
        var buffer = 0
        val out = StringBuilder(RECOVERY_CHARS)
        var i = 0
        while (i < bytes.size && out.length < RECOVERY_CHARS) {
            buffer = (buffer shl 8) or (bytes[i].toInt() and 0xff)
            bits += 8
            while (bits >= 5 && out.length < RECOVERY_CHARS) {
                bits -= 5
                out.append(CROCKFORD[(buffer ushr bits) and 0x1f])
            }
            i++
        }
        return out.toString().chunked(5).joinToString("-")
    }

    fun isWellFormedRecoveryCode(code: String, format: RecoveryFormat): Boolean {
        val normalized = normalizeRecoveryCode(code, format)
        return when (format) {
            RecoveryFormat.WORDS12 -> {
                val words = normalized.split('-').filter { it.isNotEmpty() }
                words.size == RECOVERY_WORDS && words.all { WORD_INDEX.containsKey(it) }
            }
            RecoveryFormat.CROCKFORD25 -> {
                normalized.length == RECOVERY_CHARS && normalized.all { it in CROCKFORD }
            }
        }
    }

    fun isRecoveryWord(word: String): Boolean =
        WORD_INDEX.containsKey(word.trim().lowercase())

    fun suggestRecoveryWords(prefix: String, limit: Int = 3): List<String> {
        val p = prefix.trim().lowercase()
        if (p.isEmpty() || limit <= 0) return emptyList()
        val out = ArrayList<String>(minOf(limit, 16))
        for (word in WORDLIST) {
            if (word.startsWith(p)) {
                out.add(word)
                if (out.size == limit) break
            }
        }
        return out
    }

    private fun randomBytes(count: Int): ByteArray = ByteArray(count).also(secureRandom::nextBytes)

    private fun bytesToLowerHex(bytes: ByteArray): String {
        val chars = CharArray(bytes.size * 2)
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xff
            chars[i * 2] = HEX_DIGITS[v ushr 4]
            chars[i * 2 + 1] = HEX_DIGITS[v and 0x0f]
        }
        return chars.concatToString()
    }
}

fun hkdfSha256(ikm: ByteArray, salt: ByteArray?, info: ByteArray, length: Int): ByteArray =
    Keys.hkdfSha256(ikm, salt, info, length)

fun generateDataKey(): ByteArray = Keys.generateDataKey()

fun generateDeviceKey(): ByteArray = Keys.generateDeviceKey()

fun generateSalt(): String = Keys.generateSalt()

fun keyFingerprint(dataKey: ByteArray): String = Keys.keyFingerprint(dataKey)

fun wrapWith(secret: ByteArray, wrappingKey: ByteArray): String = Keys.wrapWith(secret, wrappingKey)

fun unwrapWith(blob: String, wrappingKey: ByteArray): ByteArray = Keys.unwrapWith(blob, wrappingKey)

fun normalizeRecoveryCode(code: String, format: RecoveryFormat): String =
    Keys.normalizeRecoveryCode(code, format)

fun deriveKeyFromRecoveryCode(code: String, saltB64: String, format: RecoveryFormat): ByteArray =
    Keys.deriveKeyFromRecoveryCode(code, saltB64, format)

fun wrapDataKeyWithRecoveryCode(
    dataKey: ByteArray,
    code: String,
    saltB64: String,
    format: RecoveryFormat,
): String = Keys.wrapDataKeyWithRecoveryCode(dataKey, code, saltB64, format)

fun unwrapDataKeyWithRecoveryCode(
    wrapped: String,
    code: String,
    saltB64: String,
    format: RecoveryFormat,
): ByteArray = Keys.unwrapDataKeyWithRecoveryCode(wrapped, code, saltB64, format)

fun generateRecoveryCode(): String = Keys.generateRecoveryCode()

fun generateLegacyRecoveryCode(): String = Keys.generateLegacyRecoveryCode()

fun isWellFormedRecoveryCode(code: String, format: RecoveryFormat): Boolean =
    Keys.isWellFormedRecoveryCode(code, format)

fun isRecoveryWord(word: String): Boolean = Keys.isRecoveryWord(word)

fun suggestRecoveryWords(prefix: String, limit: Int = 3): List<String> =
    Keys.suggestRecoveryWords(prefix, limit)
