package com.adawoodjee.notes.core.images

import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.NoSuchAlgorithmException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.NoSuchPaddingException
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

class Picture(val type: String, val bytes: ByteArray)

/**
 * An image as it is stored and sent, the same file lib/images/imageFile.ts makes:
 *
 *     "NIM1" | nonce (24 bytes) | encrypted ( type (1 byte) | picture ) + tag
 *
 * The image's id is bound in, so one file can't stand in for another.
 */
object ImageFile {
    private val MAGIC = "NIM1".encodeToByteArray()
    private const val NONCE = 24
    private const val TAG = 16
    private val START = MAGIC.size + NONCE
    val OVERHEAD = START + 1 + TAG

    // The position is the stored number. Add at the end, never reorder.
    private val TYPES = listOf("image/webp", "image/jpeg", "image/png")
    private val random = SecureRandom()

    fun newKey(): ByteArray = ByteArray(32).also(random::nextBytes)

    fun seal(picture: Picture, id: String, key: ByteArray): ByteArray {
        val type = TYPES.indexOf(picture.type)
        require(type >= 0) { "Cannot store ${picture.type}" }
        val nonce = ByteArray(NONCE).also(random::nextBytes)
        return MAGIC + nonce + crypt(true, id, key, nonce, byteArrayOf(type.toByte()) + picture.bytes)
    }

    /** Throws when the file is cut off, changed, for another image, or under another key. */
    fun open(file: ByteArray, id: String, key: ByteArray): Picture {
        require(file.size >= OVERHEAD && file.copyOf(MAGIC.size).contentEquals(MAGIC)) { "Not an image file" }
        val plain = crypt(false, id, key, file.copyOfRange(MAGIC.size, START), file.copyOfRange(START, file.size))
        val type = requireNotNull(TYPES.getOrNull(plain[0].toInt())) { "An image type this version does not know" }
        return Picture(type, plain.copyOfRange(1, plain.size))
    }

    /** XChaCha20-Poly1305: the first 16 bytes of the nonce make a key of their own, the rest is the usual nonce. */
    private fun crypt(seal: Boolean, id: String, key: ByteArray, nonce: ByteArray, text: ByteArray): ByteArray {
        require(key.size == 32)
        val derived = ChaCha.derive(key, nonce.copyOf(16))
        val rest = ByteArray(4) + nonce.copyOfRange(16, NONCE)
        val aad = "notes-image:v1:${id.lowercase()}".encodeToByteArray()
        return ChaCha.system(seal, derived, rest, aad, text) ?: ChaCha.spare(seal, derived, rest, aad, text)
    }
}

/** What Java and Android lack: XChaCha's key step everywhere, and the cipher itself before Android 9. RFC 8439. */
internal object ChaCha {
    private val SETUP = intArrayOf(0x61707865, 0x3320646e, 0x79622d32, 0x6b206574)
    private val P = BigInteger.ONE.shiftLeft(130) - BigInteger.valueOf(5)
    private val CLAMP = BigInteger("0ffffffc0ffffffc0ffffffc0fffffff", 16)

    /** Null where the system has no such cipher. */
    fun system(seal: Boolean, key: ByteArray, nonce: ByteArray, aad: ByteArray, text: ByteArray): ByteArray? {
        for (name in listOf("ChaCha20/Poly1305/NoPadding", "ChaCha20-Poly1305")) {
            val cipher = try {
                Cipher.getInstance(name)
            } catch (_: NoSuchAlgorithmException) {
                continue
            } catch (_: NoSuchPaddingException) {
                continue
            }
            cipher.init(if (seal) Cipher.ENCRYPT_MODE else Cipher.DECRYPT_MODE,
                SecretKeySpec(key, "ChaCha20"), IvParameterSpec(nonce))
            cipher.updateAAD(aad)
            return cipher.doFinal(text)
        }
        return null
    }

    fun spare(seal: Boolean, key: ByteArray, nonce: ByteArray, aad: ByteArray, text: ByteArray): ByteArray {
        val state = SETUP + ints(key) + intArrayOf(0) + ints(nonce)
        val stream = IntArray(16)
        rounds(state, stream, add = true)
        val once = bytes(stream)
        val size = if (seal) text.size else text.size - 16
        if (size < 0) throw GeneralSecurityException("Too short")
        val sealed = if (seal) ByteArray(size) else text
        if (!seal && !MessageDigest.isEqual(tag(once, aad, text, size), text.copyOfRange(size, text.size))) {
            throw GeneralSecurityException("Tag mismatch")
        }
        val out = if (seal) sealed else ByteArray(size)
        for (at in 0 until size step 64) {
            state[12]++
            rounds(state, stream, add = true)
            for (i in at until minOf(at + 64, size)) {
                val word = stream[(i - at) shr 2] ushr (8 * ((i - at) and 3))
                out[i] = (text[i].toInt() xor word).toByte()
            }
        }
        return if (seal) out + tag(once, aad, out, size) else out
    }

    fun derive(key: ByteArray, nonce: ByteArray): ByteArray {
        val out = IntArray(16)
        rounds(SETUP + ints(key) + ints(nonce), out, add = false)
        return bytes(out.copyOfRange(0, 4) + out.copyOfRange(12, 16))
    }

    private fun tag(once: ByteArray, aad: ByteArray, text: ByteArray, size: Int): ByteArray {
        val r = number(once, 0, 16).and(CLAMP)
        var sum = BigInteger.ZERO
        fun add(data: ByteArray, size: Int) {
            // Short blocks are filled up with zeros, as the two parts are in the standard.
            for (at in 0 until size step 16) {
                val block = number(data, at, minOf(16, size - at)).setBit(128)
                sum = ((sum + block) * r).mod(P)
            }
        }
        add(aad, aad.size)
        add(text, size)
        add(ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN).putLong(aad.size.toLong()).putLong(size.toLong()).array(), 16)
        val whole = (sum + number(once, 16, 16)).toByteArray()
        return ByteArray(16) { whole.getOrElse(whole.size - 1 - it) { 0 } }
    }

    private fun number(data: ByteArray, at: Int, size: Int) =
        BigInteger(1, ByteArray(size) { data[at + size - 1 - it] })

    private fun rounds(state: IntArray, x: IntArray, add: Boolean) {
        state.copyInto(x)
        repeat(10) {
            quarter(x, 0, 4, 8, 12); quarter(x, 1, 5, 9, 13); quarter(x, 2, 6, 10, 14); quarter(x, 3, 7, 11, 15)
            quarter(x, 0, 5, 10, 15); quarter(x, 1, 6, 11, 12); quarter(x, 2, 7, 8, 13); quarter(x, 3, 4, 9, 14)
        }
        if (add) for (i in x.indices) x[i] += state[i]
    }

    private fun quarter(x: IntArray, a: Int, b: Int, c: Int, d: Int) {
        x[a] += x[b]; x[d] = (x[d] xor x[a]).rotateLeft(16)
        x[c] += x[d]; x[b] = (x[b] xor x[c]).rotateLeft(12)
        x[a] += x[b]; x[d] = (x[d] xor x[a]).rotateLeft(8)
        x[c] += x[d]; x[b] = (x[b] xor x[c]).rotateLeft(7)
    }

    private fun ints(data: ByteArray): IntArray {
        val from = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        return IntArray(data.size / 4) { from.int }
    }

    private fun bytes(words: IntArray): ByteArray =
        ByteBuffer.allocate(words.size * 4).order(ByteOrder.LITTLE_ENDIAN).apply { words.forEach(::putInt) }.array()
}
