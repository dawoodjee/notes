package com.adawoodjee.notes.poc.voice

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import androidx.annotation.Keep
import com.adawoodjee.notes.poc.R
import org.json.JSONArray
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.GZIPInputStream
import kotlin.math.roundToInt
import kotlin.math.sqrt

@Keep
internal object TinyNative {
    init { System.loadLibrary("notes_asr") }
    external fun open(model: String, vad: String, language: String): Long
    external fun feed(handle: Long, pcm: FloatArray?, count: Int): ByteArray?
    external fun voiced(handle: Long): Boolean
    external fun close(handle: Long)
}

/** The runtime commits a prefix and replaces its tentative open/tail on each decoding pass. */
internal class StreamingTranscript {
    private val committed = StringBuilder()
    private var tentative = ""
    val text get() = committed.toString() + tentative

    private fun StringBuilder.words(items: JSONArray) {
        for (i in 0 until items.length()) {
            val word = items.getJSONObject(i)
            if ((isNotEmpty() || committed.isNotEmpty()) && !word.optBoolean("join")) append(' ')
            append(word.getString("text"))
        }
    }

    fun accept(events: JSONArray): Boolean {
        var changed = false
        for (i in 0 until events.length()) {
            val event = events.getJSONObject(i)
            when (event.getString("type")) {
                "commit", "replace" -> {
                    if (event.getString("type") == "replace") committed.clear()
                    committed.words(event.getJSONArray("words"))
                    tentative = ""
                }
                "partial" -> tentative = buildString {
                    words(event.getJSONArray("open"))
                    words(event.getJSONArray("tail"))
                }
                else -> continue
            }
            changed = true
        }
        return changed
    }
}

internal class SilenceWindow(seconds: Int = 60) {
    // 640 samples at 16 kHz = 40 ms per Silero decision.
    private val limit = seconds.coerceIn(1, 300) * 25
    private var frames = 0
    fun push(voiced: Boolean): Boolean {
        frames = if (voiced) 0 else frames + 1
        return frames >= limit
    }
}

internal class SpeechLevel {
    private var envelope = 0f

    fun push(frame: FloatArray, voiced: Boolean): Float {
        val target = if (voiced) {
            var energy = 0f
            for (sample in frame) energy += sample * sample
            val rms = sqrt(energy / frame.size)
            // Speech rarely approaches full-scale PCM. Map 20% RMS to the top of the meter.
            (rms * 5f).coerceIn(0f, 1f)
        } else {
            0f
        }
        val response = if (target > envelope) 0.65f else 0.45f
        envelope += (target - envelope) * response
        return (envelope * 100f).roundToInt() / 100f
    }
}

private fun File.matchesDigest(expected: String): Boolean {
    if (!isFile) return false
    val sha = MessageDigest.getInstance("SHA-256")
    inputStream().use { input ->
        val buffer = ByteArray(65536)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            sha.update(buffer, 0, count)
        }
    }
    return sha.digest().joinToString("") { "%02x".format(it) } == expected
}

// Files are regenerated from the verified compressed copy if Android evicts the cache.
private fun expand(file: File, digest: String, source: () -> InputStream): String {
    if (!file.matchesDigest(digest)) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        try {
            source().use { packed ->
                GZIPInputStream(packed).use { input -> tmp.outputStream().use { input.copyTo(it) } }
            }
            if (!tmp.matchesDigest(digest) || !tmp.renameTo(file)) throw IOException()
        } finally {
            tmp.delete()
        }
    }
    return file.absolutePath
}

/** One owner for the recorder, model and session. No microphone data goes to disk. */
internal class TinyDictation(
    private val context: Context,
    private val onPartial: (String) -> Unit,
    private val onFinal: (String) -> Unit,
    private val onError: (String) -> Unit,
    private val onLevel: (Float) -> Unit,
    private val onReady: () -> Unit,
    private val silenceSeconds: Int,
) : Dictation {
    companion object {
        private val worker = Executors.newSingleThreadExecutor()
    }
    private class Run {
        @Volatile var finishing = false
        @Volatile var cancelled = false
        @Volatile var level = 0f
        val levelPending = AtomicBoolean(false)
    }
    private val main = Handler(Looper.getMainLooper())
    private var current: Run? = null

    override fun start() {
        if (current != null) return
        val run = Run()
        current = run
        worker.execute {
            fun fail(id: Int) = main.post { if (!run.cancelled) onError(context.getString(id)) }
            try {
                val archive = VoiceModels.file(context)
                if (!archive.matchesDigest(VoiceModels.SHA256)) {
                    archive.delete()
                    VoiceModels.enqueue(context)
                    fail(R.string.voice_repair)
                    return@execute
                }
                val model = expand(File(context.cacheDir, "en-es-it-pt.tzf"),
                    "93d31b5893148bc52012611ad0075fd84d1b51eee5b32bac8fca39fa1c8afdf3") { archive.inputStream() }
                val vad = expand(File(context.cacheDir, "silero.onnx"),
                    "f6f4407b41e05e277e7f5cfd9b9ae957b1dfe763c6076a934734c0b448e09b31") {
                    context.assets.open("silero_vad.packed")
                }
                if (run.cancelled) return@execute
                val locale = context.resources.configuration.locales[0].language
                val language = locale.takeIf { it in setOf("es","it","pt") } ?: "en"
                val handle = TinyNative.open(model, vad, language)
                check(handle != 0L)
                try {
                    if (!run.cancelled) listen(run, handle)
                } finally {
                    TinyNative.close(handle)
                }
            } catch (_: IOException) { fail(R.string.voice_low) }
            catch (_: SecurityException) { fail(R.string.local_dictation_permission) }
            catch (_: LinkageError) { fail(R.string.local_dictation_unavailable) }
            catch (_: Exception) { fail(R.string.local_dictation_failed) }
        }
    }

    private fun publishLevel(run: Run, level: Float) {
        if (run.level == level) return
        run.level = level
        if (!run.levelPending.compareAndSet(false, true)) return
        main.post {
            run.levelPending.set(false)
            if (!run.cancelled && !run.finishing) onLevel(run.level)
        }
    }

    @SuppressLint("MissingPermission")
    private fun listen(run: Run, handle: Long) {
        val transcript = StreamingTranscript()
        val silence = SilenceWindow(silenceSeconds)
        val speechLevel = SpeechLevel()
        fun feed(audio: FloatArray?, n: Int) {
            val bytes = checkNotNull(TinyNative.feed(handle, audio, n))
            if (bytes.size <= 2) return
            if (transcript.accept(JSONArray(bytes.decodeToString())) && audio != null) {
                val text = transcript.text
                main.post { if (!run.cancelled) onPartial(text) }
            }
        }
        val recorder = AudioRecord.Builder()
            .setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
            .setAudioFormat(AudioFormat.Builder().setSampleRate(16000)
                .setChannelMask(AudioFormat.CHANNEL_IN_MONO).setEncoding(AudioFormat.ENCODING_PCM_FLOAT).build())
            .setBufferSizeInBytes(16000 * 4 * 3).build()
        try {
            if (run.cancelled) return
            if (!run.finishing) {
                recorder.startRecording()
                check(recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING)
                main.post { if (!run.cancelled && !run.finishing) onReady() }
            }
            val frame = FloatArray(640)
            var used = 0
            var lastInput = android.os.SystemClock.elapsedRealtime()
            while (!run.cancelled && !run.finishing) {
                val count = recorder.read(frame, used, frame.size - used, AudioRecord.READ_NON_BLOCKING)
                check(count >= 0)
                if (count == 0) {
                    check(android.os.SystemClock.elapsedRealtime() - lastInput < 4000)
                    Thread.sleep(10)
                    continue
                }
                lastInput = android.os.SystemClock.elapsedRealtime()
                used += count
                if (used < frame.size) continue
                feed(frame, used)
                used = 0
                val voiced = TinyNative.voiced(handle)
                if (silence.push(voiced)) break
                publishLevel(run, speechLevel.push(frame, voiced))
            }
            // Drain the audio already captured while the decoder was running, bounded to the ring size.
            if (run.finishing && !run.cancelled &&
                recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                val remaining = 16000 * 3
                val tail = FloatArray(remaining + used)
                frame.copyInto(tail, endIndex = used)
                val n = recorder.read(tail, used, remaining, AudioRecord.READ_NON_BLOCKING)
                recorder.stop()
                if (used + n.coerceAtLeast(0) > 0) feed(tail, used + n.coerceAtLeast(0))
                used = 0
            }
            if (used > 0 && !run.cancelled) feed(frame, used)
        } finally {
            publishLevel(run, 0f)
            recorder.release()
        }
        if (!run.cancelled) {
            feed(null, 0)
            val result = transcript.text
            main.post { if (!run.cancelled) onFinal(result) }
        }
    }

    override fun finish() { current?.finishing = true }
    override fun cancel() {
        current?.cancelled = true
        current = null
    }
    override fun destroy() = cancel()
}
