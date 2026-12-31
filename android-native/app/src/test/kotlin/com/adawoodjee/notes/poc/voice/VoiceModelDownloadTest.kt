package com.adawoodjee.notes.poc.voice

import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okio.Buffer
import okio.BufferedSource
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.security.MessageDigest

class VoiceModelDownloadTest {
    @get:Rule val temporary = TemporaryFolder()

    private val model = ByteArray(200) { it.toByte() }
    private val digest = MessageDigest.getInstance("SHA-256")
        .digest(model).joinToString("") { "%02x".format(it) }
    private val destination get() = File(temporary.root, "model.tzf.gz")
    private val partial get() = File(temporary.root, "model.tzf.gz.part")

    @Test
    fun sameSizeCorruptionDoesNotCountAsInstalled() {
        destination.writeBytes(ByteArray(200))
        install { request -> response(request, 200, model) }
        assertArrayEquals(model, destination.readBytes())
        install { error("Verified files should not be downloaded again") }
    }

    @Test
    fun interruptedBodyResumesWithFreshDownloader() {
        val prefix = model.copyOfRange(0, 80)
        assertThrows(IOException::class.java) {
            install { request ->
                assertNull(request.header("Range"))
                assertEquals("identity", request.header("Accept-Encoding"))
                response(request, 200, prefix, length = 200)
            }
        }
        assertArrayEquals(prefix, partial.readBytes())
        assertFalse(destination.exists())

        val progress = mutableListOf<Int>()
        install(progress::add) { request ->
            assertEquals("bytes=80-", request.header("Range"))
            response(request, 206, model.copyOfRange(80, 200), range = "bytes 80-199/200")
        }
        assertArrayEquals(model, destination.readBytes())
        assertFalse(partial.exists())
        assertEquals(listOf(40, 99), progress)
    }

    @Test
    fun ignoredRangeReplacesPartialWithFullBody() {
        partial.writeBytes(ByteArray(80))
        install { request ->
            assertEquals("bytes=80-", request.header("Range"))
            response(request, 200, model)
        }
        assertArrayEquals(model, destination.readBytes())
    }

    @Test
    fun unsatisfiableRangeRestartsFromZero() {
        partial.writeBytes(ByteArray(80))
        val ranges = mutableListOf<String?>()
        install { request ->
            val range = request.header("Range")
            ranges.add(range)
            if (range != null) response(request, 416, byteArrayOf())
            else response(request, 200, model)
        }
        assertEquals(listOf("bytes=80-", null), ranges)
        assertArrayEquals(model, destination.readBytes())
    }

    @Test
    fun malformedRangesNeverModifyPartial() {
        val prefix = model.copyOfRange(0, 80)
        partial.writeBytes(prefix)
        for (range in listOf(null, "bytes 79-199/200", "bytes 80-199/201", "bytes 80-200/200")) {
            val error = assertThrows(VoiceModelDownload.Failure::class.java) {
                install { request -> response(request, 206, model.copyOfRange(80, 200), range = range) }
            }
            assertEquals("response", error.code)
            assertArrayEquals(prefix, partial.readBytes())
            assertFalse(destination.exists())
        }
    }

    @Test
    fun incorrectDigestDiscardsPartialAndAllowsCleanRetry() {
        val invalid = model.copyOf().apply { this[0] = 99 }
        val error = assertThrows(VoiceModelDownload.Failure::class.java) {
            install { request -> response(request, 200, invalid) }
        }
        assertEquals("integrity", error.code)
        assertTrue(error.retryable)
        assertFalse(destination.exists())
        assertFalse(partial.exists())

        install { request ->
            assertNull(request.header("Range"))
            response(request, 200, model)
        }
        assertArrayEquals(model, destination.readBytes())
    }

    @Test
    fun rejectsOverlongUnknownLengthBody() {
        val error = assertThrows(VoiceModelDownload.Failure::class.java) {
            install { request -> response(request, 200, model + byteArrayOf(0), length = -1) }
        }
        assertEquals("response", error.code)
        assertEquals(0L, partial.length())
        assertFalse(destination.exists())
    }

    @Test
    fun verifiesCompletePartialAfterRestartWithoutNetwork() {
        partial.writeBytes(model)
        install { error("Complete partial should not require a network request") }
        assertArrayEquals(model, destination.readBytes())
        assertFalse(partial.exists())
    }

    @Test
    fun insufficientSpacePreservesPartialWithoutRequestingMoreBytes() {
        partial.writeBytes(byteArrayOf(1))
        val download = VoiceModelDownload("https://example.test/model", Long.MAX_VALUE, digest)
        val error = assertThrows(VoiceModelDownload.Failure::class.java) {
            download.install(destination, execute = { error("Insufficient disk space") })
        }
        assertEquals("space", error.code)
        assertFalse(error.retryable)
        assertArrayEquals(byteArrayOf(1), partial.readBytes())
        assertFalse(destination.exists())
    }

    private fun install(
        progress: (Int) -> Unit = {},
        reply: (Request) -> Response,
    ) {
        val client = OkHttpClient.Builder().addInterceptor { reply(it.request()) }.build()
        VoiceModelDownload("https://example.test/model", model.size.toLong(), digest)
            .install(destination, execute = { client.newCall(it).execute() }, progress = progress)
    }

    private fun response(
        request: Request,
        status: Int,
        bytes: ByteArray,
        length: Long = bytes.size.toLong(),
        range: String? = null,
    ): Response {
        val builder = Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
            .code(status).message("Test response")
        if (range != null) builder.header("Content-Range", range)
        val buffer = Buffer().write(bytes)
        return builder.body(object : ResponseBody() {
            override fun contentType(): MediaType? = null
            override fun contentLength(): Long = length
            override fun source(): BufferedSource = buffer
        }).build()
    }
}
