package com.adawoodjee.notes.poc.voice

import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

internal class VoiceModelDownload(
    private val url: String,
    private val size: Long,
    private val sha256: String,
) {
    class Failure(val code: String, val retryable: Boolean = false) : IOException(code)

    fun install(
        destination: File,
        execute: (Request) -> Response,
        checkRunning: () -> Unit = {},
        progress: (Int) -> Unit = {},
    ) {
        if (destination.isFile) {
            if (destination.length() == size && digest(destination, checkRunning) == sha256) return
            discard(destination)
        }
        val directory = checkNotNull(destination.parentFile)
        if (!directory.isDirectory && !directory.mkdirs()) throw Failure("storage")

        val partial = File(directory, "${destination.name}.part")
        if (partial.length() > size) discard(partial)
        var lastPercent = -1
        val report: (Long) -> Unit = { bytes ->
            val percent = (bytes * 100 / size).toInt().coerceAtMost(99)
            if (percent != lastPercent) {
                progress(percent)
                lastPercent = percent
            }
        }

        report(partial.length())
        var restartedAfterRangeError = false
        while (partial.length() < size) {
            checkRunning()
            val offset = partial.length()
            requireSpace(directory, size - offset)
            val request = Request.Builder().url(url).header("Accept-Encoding", "identity")
            if (offset > 0) request.header("Range", "bytes=$offset-")

            execute(request.build()).use { response ->
                when (response.code) {
                    200, 206 -> receive(response, partial, offset, report, checkRunning)
                    416 -> {
                        if (offset == 0L) throw Failure("http", retryable = true)
                        discard(partial)
                        report(0)
                        if (restartedAfterRangeError) throw Failure("http", retryable = true)
                        restartedAfterRangeError = true
                    }
                    else -> throw Failure(
                        "http",
                        retryable = response.code in 500..599 || response.code in RETRYABLE_STATUS,
                    )
                }
            }
        }

        if (partial.length() != size || digest(partial, checkRunning) != sha256) {
            discard(partial)
            throw Failure("integrity", retryable = true)
        }
        checkRunning()
        // Both paths are in the same internal directory. Android rename is atomic.
        if (!partial.renameTo(destination)) throw Failure("storage")
    }

    private fun receive(
        response: Response,
        partial: File,
        offset: Long,
        report: (Long) -> Unit,
        checkRunning: () -> Unit,
    ) {
        val encoding = response.header("Content-Encoding")
        if (encoding != null && !encoding.equals("identity", ignoreCase = true)) invalidResponse()

        val start = if (response.code == 206) offset else 0L
        val length = if (response.code == 206) rangeLength(response, offset) else size
        val body = response.body ?: invalidResponse()
        if (body.contentLength() != -1L && body.contentLength() != length) invalidResponse()

        if (start == 0L && offset > 0) {
            // The server ignored Range. Start over with this full response.
            discard(partial)
            requireSpace(checkNotNull(partial.parentFile), size)
            report(0)
        }
        FileOutputStream(partial, start > 0L).use { output ->
            copyBody(body.byteStream(), output, start, length, report, checkRunning)
            output.fd.sync()
        }
    }

    private fun rangeLength(response: Response, offset: Long): Long {
        val match = CONTENT_RANGE.matchEntire(response.header("Content-Range").orEmpty())
            ?: invalidResponse()
        val (start, end, total) = match.destructured
        val lastByte = end.toLongOrNull() ?: invalidResponse()
        if (start.toLongOrNull() != offset || total.toLongOrNull() != size ||
            lastByte < offset || lastByte >= size
        ) invalidResponse()
        return lastByte - offset + 1
    }

    private fun copyBody(
        input: InputStream,
        output: FileOutputStream,
        start: Long,
        length: Long,
        report: (Long) -> Unit,
        checkRunning: () -> Unit,
    ) {
        val buffer = ByteArray(64 * 1024)
        var received = 0L
        while (received < length) {
            checkRunning()
            val count = input.read(buffer, 0, minOf(buffer.size.toLong(), length - received).toInt())
            if (count < 0) throw IOException("Incomplete model response")
            output.write(buffer, 0, count)
            received += count
            report(start + received)
        }
        if (input.read() != -1) {
            output.channel.truncate(start)
            invalidResponse()
        }
    }

    private fun digest(file: File, checkRunning: () -> Unit): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                checkRunning()
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun requireSpace(directory: File, bytes: Long) {
        if (directory.usableSpace < bytes) throw Failure("space")
    }

    private fun discard(file: File) {
        if (!file.delete() && file.exists()) throw Failure("storage")
    }

    private fun invalidResponse(): Nothing = throw Failure("response", retryable = true)

    private companion object {
        val CONTENT_RANGE = Regex("bytes ([0-9]+)-([0-9]+)/([0-9]+)", RegexOption.IGNORE_CASE)
        val RETRYABLE_STATUS = setOf(408, 425, 429)
    }
}
