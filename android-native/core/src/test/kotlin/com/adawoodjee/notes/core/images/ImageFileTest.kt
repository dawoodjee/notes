package com.adawoodjee.notes.core.images

import java.io.File
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.random.Random
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

@OptIn(ExperimentalEncodingApi::class)
class ImageFileTest {
    private val id = "3f0c9a52-6a1e-4c0b-9a57-0d6a1a2b3c4d"
    private val key = ByteArray(32) { it.toByte() }

    @Test
    fun `opens what the web and iPad made`() {
        val path = "tests/fixtures/imageFiles.json"
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, path).exists() }
        val cases = Json.parseToJsonElement(File(root, path).readText()).jsonArray
        assertEquals(3, cases.size)
        for (case in cases) {
            fun text(name: String) = case.jsonObject.getValue(name).jsonPrimitive.content
            val picture = ImageFile.open(Base64.decode(text("file")), text("id").uppercase(), Base64.decode(text("key")))
            assertEquals(text("type"), picture.type)
            assertArrayEquals(Base64.decode(text("bytes")), picture.bytes)
        }
    }

    @Test
    fun `comes back as it was, and is different every time`() {
        val bytes = Random(1).nextBytes(100_000)
        val file = ImageFile.seal(Picture("image/jpeg", bytes), id, key)
        assertEquals(bytes.size + ImageFile.OVERHEAD, file.size)
        assertArrayEquals(bytes, ImageFile.open(file, id, key).bytes)
        assertEquals(false, file.contentEquals(ImageFile.seal(Picture("image/jpeg", bytes), id, key)))
    }

    @Test
    fun `refuses a changed file, another image and another key`() {
        val file = ImageFile.seal(Picture("image/png", ByteArray(50)), id, key)
        fun refused(bytes: ByteArray, id: String = this.id, key: ByteArray = this.key) =
            assertThrows(Exception::class.java) { ImageFile.open(bytes, id, key) }
        for (at in intArrayOf(0, 4, 30, file.size - 1)) refused(file.copyOf().also { it[at] = (it[at] + 1).toByte() })
        refused(file.copyOf(file.size - 1))
        refused(ByteArray(0))
        refused(file, id = "b1c2d3e4-0000-4000-8000-000000000001")
        refused(file, key = ByteArray(32))
    }

    // Android 7 and 8 have no ChaCha20-Poly1305 of their own.
    @Test
    fun `the spare cipher agrees with the system's`() {
        val random = Random(2)
        for (size in listOf(0, 1, 15, 16, 17, 63, 64, 65, 200, 5_001)) repeat(20) {
            val key = random.nextBytes(32)
            val nonce = random.nextBytes(12)
            val aad = random.nextBytes(random.nextInt(0, 40))
            val plain = random.nextBytes(size)
            val sealed = ChaCha.system(true, key, nonce, aad, plain)!!
            assertArrayEquals(sealed, ChaCha.spare(true, key, nonce, aad, plain))
            assertArrayEquals(plain, ChaCha.spare(false, key, nonce, aad, sealed))
            sealed[random.nextInt(sealed.size)] = (sealed[0] + 1).toByte()
        }
        val sealed = ChaCha.spare(true, key, ByteArray(12), ByteArray(0), ByteArray(20))
        sealed[3] = (sealed[3] + 1).toByte()
        assertThrows(Exception::class.java) { ChaCha.spare(false, key, ByteArray(12), ByteArray(0), sealed) }
    }
}
