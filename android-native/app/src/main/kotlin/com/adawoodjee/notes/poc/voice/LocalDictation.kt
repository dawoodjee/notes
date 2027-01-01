package com.adawoodjee.notes.poc.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.adawoodjee.notes.poc.R

/**
 * One on-device utterance at a time. Call all methods on the main thread.
 * The caller owns microphone permission and should cancel when dictation is interrupted by the UI.
 */
internal class LocalDictation(
    context: Context,
    private val onPartial: (String) -> Unit,
    private val onFinal: (String) -> Unit,
    private val onError: (String) -> Unit,
) : Dictation {
    private val context = context
    private val handler = Handler(Looper.getMainLooper())
    private var utterance: Utterance? = null
    private var destroyed = false

    override fun start() {
        if (destroyed || utterance != null) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            reportError(R.string.local_dictation_unavailable)
            return
        }
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            reportError(R.string.local_dictation_permission)
            return
        }

        val request = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            // Leave EXTRA_LANGUAGE unset so the speech service chooses its default language.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                putExtra(
                    RecognizerIntent.EXTRA_ENABLE_FORMATTING,
                    RecognizerIntent.FORMATTING_OPTIMIZE_LATENCY,
                )
            }
        }
        val recognizer = try {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        } catch (_: UnsupportedOperationException) {
            reportError(R.string.local_dictation_unavailable)
            return
        } catch (_: SecurityException) {
            reportError(R.string.local_dictation_permission)
            return
        } catch (_: RuntimeException) {
            reportError(R.string.local_dictation_failed)
            return
        }

        val session = Utterance(recognizer)
        utterance = session
        session.listen(request)
    }

    override fun finish() {
        utterance?.finish()
    }

    override fun cancel() {
        utterance?.release(cancelRecognition = true)
    }

    override fun destroy() {
        destroyed = true
        cancel()
    }

    private fun reportError(message: Int) {
        onError(context.getString(message))
    }

    // A recognizer and listener belong to one utterance, so late callbacks cannot reach a new one.
    private inner class Utterance(private val recognizer: SpeechRecognizer) : RecognitionListener {
        private var ready = false
        private var awaitingResult = false
        private val initialTimeout = Runnable {
            if (ready) quiet(cancelRecognition = true) else fail(R.string.local_dictation_timeout)
        }
        private val recordingLimit = Runnable { finish() }
        private val resultTimeout = Runnable { fail(R.string.local_dictation_timeout) }

        fun listen(request: Intent) {
            handler.postDelayed(initialTimeout, INITIAL_TIMEOUT_MS)
            handler.postDelayed(recordingLimit, RECORDING_LIMIT_MS)
            try {
                recognizer.setRecognitionListener(this)
                recognizer.startListening(request)
            } catch (_: SecurityException) {
                fail(R.string.local_dictation_permission)
            } catch (_: RuntimeException) {
                fail(R.string.local_dictation_failed)
            }
        }

        fun finish() {
            if (!awaitResult()) return
            try {
                recognizer.stopListening()
            } catch (_: SecurityException) {
                fail(R.string.local_dictation_permission)
            } catch (_: RuntimeException) {
                fail(R.string.local_dictation_interrupted)
            }
        }

        private fun awaitResult(): Boolean {
            if (utterance !== this || awaitingResult) return false
            awaitingResult = true
            handler.removeCallbacks(initialTimeout)
            handler.removeCallbacks(recordingLimit)
            handler.postDelayed(resultTimeout, RESULT_TIMEOUT_MS)
            return true
        }

        fun release(cancelRecognition: Boolean): Boolean {
            if (utterance !== this) return false
            utterance = null
            handler.removeCallbacks(initialTimeout)
            handler.removeCallbacks(recordingLimit)
            handler.removeCallbacks(resultTimeout)
            // Invalidate the listener before cleanup, including when the service has disconnected.
            if (cancelRecognition) runCatching { recognizer.cancel() }
            runCatching { recognizer.destroy() }
            return true
        }

        private fun fail(message: Int, cancelRecognition: Boolean = true) {
            if (release(cancelRecognition)) reportError(message)
        }

        // A quiet utterance can end well before the session timeout.
        private fun quiet(cancelRecognition: Boolean) {
            if (release(cancelRecognition)) onFinal("")
        }

        override fun onReadyForSpeech(params: Bundle?) {
            ready = true
        }

        override fun onBeginningOfSpeech() {
            handler.removeCallbacks(initialTimeout)
        }

        override fun onEndOfSpeech() {
            awaitResult()
        }

        override fun onPartialResults(partialResults: Bundle?) {
            if (utterance !== this) return
            val transcript = transcriptFrom(partialResults) ?: return
            handler.removeCallbacks(initialTimeout)
            onPartial(transcript)
        }

        override fun onResults(results: Bundle?) {
            if (!release(cancelRecognition = false)) return
            onFinal(transcriptFrom(results).orEmpty())
        }

        override fun onError(error: Int) {
            val message = when (error) {
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> R.string.local_dictation_permission
                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> R.string.local_dictation_language_unavailable
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                SpeechRecognizer.ERROR_NO_MATCH -> return quiet(cancelRecognition = false)
                SpeechRecognizer.ERROR_AUDIO,
                SpeechRecognizer.ERROR_CLIENT,
                SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> R.string.local_dictation_interrupted
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                SpeechRecognizer.ERROR_TOO_MANY_REQUESTS -> R.string.local_dictation_busy
                else -> R.string.local_dictation_failed
            }
            fail(message, cancelRecognition = false)
        }

        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit

        private fun transcriptFrom(results: Bundle?): String? =
            results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull { !it.isNullOrBlank() }
    }

    private companion object {
        const val INITIAL_TIMEOUT_MS = 8_000L
        const val RECORDING_LIMIT_MS = 60_000L
        const val RESULT_TIMEOUT_MS = 4_000L
    }
}
