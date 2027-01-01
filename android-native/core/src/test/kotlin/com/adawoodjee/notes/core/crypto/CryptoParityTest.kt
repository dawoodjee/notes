package com.adawoodjee.notes.core.crypto

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.security.GeneralSecurityException
import java.security.MessageDigest
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

@OptIn(ExperimentalEncodingApi::class)
class CryptoParityTest {

    private val dataKeyB64 = "AQIDBAUGBwgJCgsMDQ4PEBESExQVFhcYGRobHB0eHyA="
    private val saltB64 = "EBESExQVFhcYGRobHB0eHw=="
    private val expectedFingerprint = "eb72d7caed2e47b07d3ea7dd6371d649"

    private val notePlain =
        "<html>\n<h1>Parity Test</h1>\n<p>Hello <b>Notes</b> 😀 &amp; friends</p>\n<ul data-type=\"checkbox\">\n<li checked>Buy milk</li>\n</ul>\n</html>"
    private val encryptedNote =
        "enc:v1:SJp3b1i33AiqqKwC:nEd0f0C/dSdTEi851Q+ZosPtPCMUnypEpRJizhRzOMn2677rDvlpC6waXYXCfvOECaTpqXc9qW3VXCTA3wVr/yehR9S4ymFvtlsHUyILD0BoDZX1u/V2Dzgfg3jMW1idHc31GsjBkO7Jht6QAL1o9v1YB1Y3NH0ipbLPtm+Lo03f/OvBhcny6E258/0Rk3eBbsRjnYdwY4BeEg=="

    private val wordsCodeInput =
        "  Abandon  ABILITY\nable-about,above;absent absorb abstract absurd abuse access accident! "
    private val wordsCodeNormalized =
        "abandon-ability-able-about-above-absent-absorb-abstract-absurd-abuse-access-accident"
    private val wordsWrapped =
        "enc:v1:2mduL9vIOINExZ/t:MuJ3lJuS6sCYqid8kMSjNneT6T5qEe+wC+91aWEVXImLb7lKVb6BBT24qelZA1vU94Kt86c2KCx+Qj5R"

    private val crockfordInput = "01234-5678i-abclo-fghjk-mnpqr"
    private val crockfordNormalized = "0123456781ABC10FGHJKMNPQR"
    private val crockfordInputWrapped =
        "enc:v1:pbiqw4k/y2qCNx2K:HiZh4ZURBZ8zw04MlRl8vLomOrlbWJF8Vyi9DiZLlk99B4DeSLyWpXtGxJcz+TE5giV2fnygDLxUxO3M"
    private val crockfordCanonicalCode = "01234-56789-ABCDE-FGHJK-MNPQR"
    private val crockfordWrapped =
        "enc:v1:ivPMJAmsbCJytF1Y:xOCh+F0WEx7oBmOQY3Byla7s2EhMlbUs3bq/rvc65WDGGOIOJTdWktkYg445pD/bQ06DdpU7SR82xSqe"

    @Test
    fun `keyFingerprint matches TypeScript noble-hashes vector`() {
        val dataKey = Base64.decode(dataKeyB64)
        assertEquals(32, dataKey.size)
        assertEquals(expectedFingerprint, keyFingerprint(dataKey))
    }

    @Test
    fun `Envelope decrypts TypeScript noble-ciphers AES-256-GCM vector byte-for-byte`() {
        val dataKey = Base64.decode(dataKeyB64)
        assertTrue(Envelope.isEncrypted(encryptedNote))
        assertEquals("SJp3b1i33AiqqKwC", Envelope.envelopeNonce(encryptedNote))
        assertEquals(notePlain, Envelope.decrypt(encryptedNote, dataKey))
    }

    @Test
    fun `Envelope encrypt roundtrips with fresh nonces`() {
        val dataKey = Base64.decode(dataKeyB64)
        val enc1 = Envelope.encrypt(notePlain, dataKey)
        val enc2 = Envelope.encrypt(notePlain, dataKey)

        assertTrue(Envelope.isEncrypted(enc1))
        assertTrue(Envelope.isEncrypted(enc2))
        assertNotEquals(Envelope.envelopeNonce(enc1), Envelope.envelopeNonce(enc2))
        assertEquals(notePlain, Envelope.decrypt(enc1, dataKey))
        assertEquals(notePlain, Envelope.decrypt(enc2, dataKey))
    }

    @Test
    fun `legacy plaintext rows pass through decrypt unchanged and have null nonce`() {
        val dataKey = Base64.decode(dataKeyB64)
        val legacy = "<html>\n<h1>Pre-Stage-6 Note</h1>\n</html>"
        assertFalse(Envelope.isEncrypted(legacy))
        assertEquals(legacy, Envelope.decrypt(legacy, dataKey))
        assertNull(Envelope.envelopeNonce(legacy))
        assertNull(Envelope.envelopeNonce(null))
        assertNull(Envelope.envelopeNonce(""))
        assertNull(Envelope.envelopeNonce("enc:v1::ciphertext"))
        assertNull(Envelope.envelopeNonce("enc:v1:missingcolon"))
    }

    @Test
    fun `wrong key tampered ciphertext and malformed envelopes fail loudly`() {
        val dataKey = Base64.decode(dataKeyB64)
        val wrongKey = ByteArray(32) { 0x7f }

        assertThrows(GeneralSecurityException::class.java) {
            Envelope.decrypt(encryptedNote, wrongKey)
        }

        // Flip a bit in the ciphertext body
        val lastChar = encryptedNote[encryptedNote.length - 4]
        val replacement = if (lastChar == 'A') 'B' else 'A'
        val tampered = encryptedNote.substring(0, encryptedNote.length - 4) +
            replacement + encryptedNote.substring(encryptedNote.length - 3)
        assertThrows(GeneralSecurityException::class.java) {
            Envelope.decrypt(tampered, dataKey)
        }

        // Malformed structures
        assertThrows(IllegalArgumentException::class.java) {
            Envelope.decrypt("enc:v1:only-one-part", dataKey)
        }
        assertThrows(IllegalArgumentException::class.java) {
            Envelope.decrypt("enc:v1:a:b:c", dataKey)
        }
        // 4-byte nonce instead of 12-byte
        val shortNonce = Base64.encode(ByteArray(4))
        val dummyCipher = Base64.encode(ByteArray(24))
        assertThrows(IllegalArgumentException::class.java) {
            Envelope.decrypt("enc:v1:$shortNonce:$dummyCipher", dataKey)
        }
        // Invalid key length
        assertThrows(IllegalArgumentException::class.java) {
            Envelope.encrypt("hi", ByteArray(16))
        }
    }

    @Test
    fun `words12 recovery code normalization validation and unwrapping match TypeScript vector`() {
        val dataKey = Base64.decode(dataKeyB64)

        assertEquals(
            wordsCodeNormalized,
            normalizeRecoveryCode(wordsCodeInput, RecoveryFormat.WORDS12),
        )
        assertTrue(isWellFormedRecoveryCode(wordsCodeInput, RecoveryFormat.WORDS12))
        assertFalse(isWellFormedRecoveryCode("abandon-ability", RecoveryFormat.WORDS12))
        assertFalse(
            isWellFormedRecoveryCode(
                wordsCodeNormalized.replace("accident", "notaword"),
                RecoveryFormat.WORDS12,
            ),
        )

        val unwrapped = unwrapDataKeyWithRecoveryCode(
            wrapped = wordsWrapped,
            code = wordsCodeInput,
            saltB64 = saltB64,
            format = RecoveryFormat.WORDS12,
        )
        assertArrayEquals(dataKey, unwrapped)

        // Wrap and unwrap roundtrip
        val rewrapped = wrapDataKeyWithRecoveryCode(dataKey, wordsCodeInput, saltB64, RecoveryFormat.WORDS12)
        assertArrayEquals(
            dataKey,
            unwrapDataKeyWithRecoveryCode(rewrapped, wordsCodeNormalized, saltB64, RecoveryFormat.WORDS12),
        )

        // Wrong code throws WrongRecoveryCodeError
        assertThrows(WrongRecoveryCodeError::class.java) {
            unwrapDataKeyWithRecoveryCode(
                wrapped = wordsWrapped,
                code = wordsCodeNormalized.replace("accident", "zoo"),
                saltB64 = saltB64,
                format = RecoveryFormat.WORDS12,
            )
        }
    }

    @Test
    fun `crockford25 recovery code normalization validation and unwrapping match TypeScript vector`() {
        val dataKey = Base64.decode(dataKeyB64)

        assertEquals(RecoveryFormat.CROCKFORD25, RecoveryFormat.fromWire(null))
        assertEquals(RecoveryFormat.CROCKFORD25, RecoveryFormat.fromWire("crockford25"))
        assertEquals(RecoveryFormat.WORDS12, RecoveryFormat.fromWire("words12"))

        assertEquals(
            crockfordNormalized,
            normalizeRecoveryCode(crockfordInput, RecoveryFormat.CROCKFORD25),
        )
        assertTrue(isWellFormedRecoveryCode(crockfordInput, RecoveryFormat.CROCKFORD25))
        // 'U' is excluded from Crockford base32
        assertFalse(isWellFormedRecoveryCode("01234-5678U-ABCL0-FGHJK-MNPQR", RecoveryFormat.CROCKFORD25))

        val unwrappedCanonical = unwrapDataKeyWithRecoveryCode(
            wrapped = crockfordWrapped,
            code = crockfordCanonicalCode,
            saltB64 = saltB64,
            format = RecoveryFormat.CROCKFORD25,
        )
        assertArrayEquals(dataKey, unwrappedCanonical)

        val unwrappedConfusable = unwrapDataKeyWithRecoveryCode(
            wrapped = crockfordInputWrapped,
            code = crockfordInput,
            saltB64 = saltB64,
            format = RecoveryFormat.CROCKFORD25,
        )
        assertArrayEquals(dataKey, unwrappedConfusable)

        // Normalising under wrong format must fail to unwrap
        assertThrows(WrongRecoveryCodeError::class.java) {
            unwrapDataKeyWithRecoveryCode(
                wrapped = crockfordWrapped,
                code = crockfordCanonicalCode,
                saltB64 = saltB64,
                format = RecoveryFormat.WORDS12,
            )
        }
    }

    @Test
    fun `device key wrapping and unwrapping works and throws UnwrapError on mismatch`() {
        val dataKey = generateDataKey()
        val deviceKey = generateDeviceKey()
        val otherDeviceKey = generateDeviceKey()

        assertEquals(32, dataKey.size)
        assertEquals(32, deviceKey.size)
        assertEquals(16, Base64.decode(generateSalt()).size)

        val wrapped = wrapWith(dataKey, deviceKey)
        assertArrayEquals(dataKey, unwrapWith(wrapped, deviceKey))

        assertThrows(UnwrapError::class.java) {
            unwrapWith(wrapped, otherDeviceKey)
        }
        assertThrows(UnwrapError::class.java) {
            unwrapWith("plaintext-not-an-envelope", deviceKey)
        }
    }

    @Test
    fun `wordlist has 2048 canonical BIP39 English words and recovery helpers work`() {
        assertEquals(2048, WORDLIST.size)
        assertEquals(2048, WORD_INDEX.size)
        assertEquals(WORDLIST, WORDLIST.sorted())
        assertEquals(2048, WORDLIST.map { it.take(4) }.toSet().size)

        // Canonical SHA-256 of BIP39 english.txt (newline-terminated)
        val canonicalText = WORDLIST.joinToString("\n") + "\n"
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(canonicalText.encodeToByteArray())
            .joinToString("") { "%02x".format(it) }
        assertEquals("2f5eed53a4727b4bf8880d8f3f199efc90e58503646d9ff8eff3a2ed3b24dbda", digest)

        repeat(25) {
            val code = generateRecoveryCode()
            assertTrue(isWellFormedRecoveryCode(code, RecoveryFormat.WORDS12))
            val parts = code.split('-')
            assertEquals(12, parts.size)
            assertTrue(parts.all { isRecoveryWord(it) })
        }

        assertTrue(isRecoveryWord("  ABANDON "))
        assertFalse(isRecoveryWord("notaword"))
        assertEquals(listOf("abandon", "ability", "able"), suggestRecoveryWords("ab", limit = 3))
        assertEquals(listOf("abandon"), suggestRecoveryWords("  ABAN "))
        assertEquals(emptyList<String>(), suggestRecoveryWords("   "))
    }
}
