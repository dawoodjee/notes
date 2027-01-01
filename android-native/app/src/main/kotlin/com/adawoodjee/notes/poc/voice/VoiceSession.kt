package com.adawoodjee.notes.poc.voice

import android.content.Context
import android.os.StatFs
import androidx.compose.runtime.*
import com.adawoodjee.notes.data.db.NoteDao
import com.adawoodjee.notes.data.db.VoiceDraft
import com.adawoodjee.notes.poc.R
import com.adawoodjee.notes.poc.ui.theme.UiPreferences
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal interface Dictation {
    fun start()
    fun finish()
    fun cancel()
    fun destroy()
}

/** One note, one draft. Only immutable snapshots reach the database. */
internal class VoiceSession(
    private val context: Context,
    private val dao: NoteDao,
    private val scope: CoroutineScope,
    private val spaceAvailable: () -> Boolean = {
        StatFs(context.filesDir.path).availableBytes > 16L * 1024 * 1024
    },
    private val engine: ((Context, (String) -> Unit, (String) -> Unit, (String) -> Unit) -> Dictation)? = null,
) {
    var draft by mutableStateOf<VoiceDraft?>(null)
        private set
    var partial by mutableStateOf("")
        private set
    var preparing by mutableStateOf(false)
        private set
    var recording by mutableStateOf(false)
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var request by mutableStateOf<VoiceDraft?>(null)
        private set
    var conflict by mutableStateOf(false)
        private set
    private val audioLevel = mutableFloatStateOf(0f)
    val level: State<Float> = audioLevel
    private val lock = Mutex()
    private var delayed: Job? = null
    private var timer: Job? = null
    private var next: Job? = null
    var useCursor = false
        private set
    private var listening = false
    private fun startUtterance() {
        listening = true
        recognizer?.start()
    }
    private var finishing = false
    private var insertOnFinal = false
    private var foreground = true
    private var recognizer: Dictation? = null
    private var quietSince = 0L
    private var silenceSeconds = 60

    private fun silenceExpired() = recognizer !is TinyDictation &&
        android.os.SystemClock.elapsedRealtime() - quietSince >= silenceSeconds * 1000L

    private fun selectEngine(): Dictation {
        if (engine != null) return engine.invoke(context, ::hypothesis, ::finalizeWords, ::interrupt)
        preparing = true
        return TinyDictation(
            context.applicationContext,
            ::hypothesis,
            ::finalizeWords,
            ::interrupt,
            onLevel = { audioLevel.floatValue = it },
            onReady = { preparing = false },
            silenceSeconds = silenceSeconds,
        )
    }

    private fun joined(words: String): String {
        val prior = draft?.transcript.orEmpty()
        return when {
            prior.isEmpty() -> words
            words.isEmpty() -> prior
            prior.last().isWhitespace() || words.first().isWhitespace() -> prior + words
            Character.isIdeographic(prior.last().code) && Character.isIdeographic(words.first().code) -> prior + words
            else -> "$prior $words"
        }
    }

    suspend fun restore(id: String) {
        busy = true
        try {
            val row = dao.voiceDraft(id)
            if (row != null) {
                draft = row
                error = null
            }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { error = context.getString(R.string.voice_storage) }
        finally { busy = false }
    }

    private suspend fun enoughSpace() = withContext(Dispatchers.IO) {
        runCatching(spaceAvailable).getOrDefault(false)
    }

    suspend fun begin(row: VoiceDraft) {
        if (busy || draft != null || !foreground) return
        busy = true
        try {
            error = null
            dao.voiceDraft(row.noteId)?.let {
                draft = it
                error = null
                return
            }
            if (!enoughSpace()) {
                error = context.getString(R.string.voice_low)
                return
            }
            lock.withLock { dao.beginVoice(row) }
            draft = row
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { error = context.getString(R.string.voice_storage) }
        finally { busy = false }
        if (draft != null) resume()
    }

    private fun full() = (draft?.transcript?.length ?: 0) + partial.length >= 250_000

    private fun checkpointSoon(immediate: Boolean = false) {
        if (!immediate && delayed?.isActive == true) return
        delayed?.cancel()
        delayed = scope.launch {
            if (!immediate) delay(650)
            delayed = null
            checkpoint()
        }
    }

    suspend fun checkpoint(): Boolean = lock.withLock {
        val row = draft ?: return@withLock true
        val snapshot = joined(partial)
        try {
            check(dao.checkpointVoice(row.noteId, row.token, snapshot, row.seconds) == 1)
            true
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) {
            if (draft?.token == row.token) {
                stop()
                error = context.getString(R.string.voice_storage)
            }
            false
        }
    }

    private fun hypothesis(words: String) {
        if (!recording) return
        if (words.isNotBlank()) quietSince = android.os.SystemClock.elapsedRealtime()
        partial = words
        checkpointSoon()
        if (full() && !finishing) pause()
    }

    private fun finalizeWords(words: String) {
        if (!recording) return
        if (words.isNotBlank() || recognizer is TinyDictation) partial = words
        listening = false
        val insert = insertOnFinal
        if (words.isNotBlank()) quietSince = android.os.SystemClock.elapsedRealtime()
        if (finishing || full() || recognizer is TinyDictation || silenceExpired()) {
            stop()
            if (full()) error = context.getString(R.string.voice_limit)
            checkpointSoon(true)
            if (insert && !full()) this.insert(draft?.transcript.orEmpty())
            return
        }
        promote()
        next = scope.launch {
            if (!checkpoint()) return@launch
            delay(180)
            if (recording && foreground) startUtterance()
        }
    }

    private fun promote() {
        draft = draft?.copy(transcript = joined(partial))
        partial = ""
    }

    private fun stop() {
        if (!recording) return
        audioLevel.floatValue = 0f
        recording = false
        preparing = false
        listening = false
        timer?.cancel()
        next?.cancel()
        recognizer?.destroy()
        recognizer = null
        finishing = false
        insertOnFinal = false
        busy = false
        promote()
    }

    private fun interrupt(message: String) {
        if (!recording) return
        stop()
        error = message
        checkpointSoon(true)
    }

    fun resume() {
        if (recording || busy || !foreground || draft == null) return
        if (full()) {
            error = context.getString(R.string.voice_limit)
            return
        }
        error = null
        quietSince = android.os.SystemClock.elapsedRealtime()
        silenceSeconds = UiPreferences(context).silenceTimeout.seconds
        recognizer = selectEngine()
        recording = true
        timer = scope.launch {
            if (!enoughSpace()) {
                interrupt(context.getString(R.string.voice_low))
                return@launch
            }
            if (recording) startUtterance()
            while (recording) {
                delay(1000)
                val row = draft ?: break
                draft = row.copy(seconds = row.seconds + 1)
                if (silenceExpired()) pause()
                else if (full()) interrupt(context.getString(R.string.voice_limit))
                else if (row.seconds % 5L == 4L && !enoughSpace()) interrupt(context.getString(R.string.voice_low))
            }
        }
    }

    fun pause(insert: Boolean = false) {
        if (!recording || finishing) return
        if (!listening) {
            stop()
            checkpointSoon(true)
            if (insert) this.insert(draft?.transcript.orEmpty())
            return
        }
        finishing = true
        audioLevel.floatValue = 0f
        busy = true
        insertOnFinal = insert
        recognizer?.finish()
    }

    fun edit(value: String) {
        if (busy || recording) return
        if (value != draft?.transcript) error = null
        draft = draft?.copy(transcript = value)
        checkpointSoon()
    }

    fun insert(text: String) {
        if (busy) return
        if (recording) {
            pause(true)
            return
        }
        if (text.isBlank()) return
        edit(text)
        busy = true
        request = draft
    }

    fun changed() {
        useCursor = false
        request = null
        busy = false
        conflict = true
    }

    fun resolve(useCursor: Boolean) {
        this.useCursor = useCursor
        conflict = false
        if (useCursor) insert(draft?.transcript.orEmpty())
    }

    suspend fun saveBeforeLeaving(): Boolean {
        val row = draft ?: return true
        if (recording || busy) return false
        if (row.transcript.isNotBlank()) return checkpoint()
        busy = true
        return try {
            consume { check(dao.removeVoice(row.noteId, row.token) == 1) }
            true
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) {
            busy = false
            error = context.getString(R.string.voice_storage)
            false
        }
    }

    fun failed() {
        useCursor = false
        busy = false
        request = null
        error = context.getString(R.string.voice_commit)
        checkpointSoon(true)
    }

    suspend fun consume(block: suspend () -> Unit) = lock.withLock {
        delayed?.cancel()
        block()
        clear()
    }

    private fun clear() {
        useCursor = false
        draft = null
        request = null
        error = null
        busy = false
        conflict = false
    }

    fun discard() {
        if (busy) return
        val row = draft ?: return
        stop()
        delayed?.cancel()
        busy = true
        scope.launch {
            try {
                lock.withLock { dao.removeVoice(row.noteId, row.token) }
                clear()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { failed() }
        }
    }

    fun background() {
        foreground = false
        if (recording) stop()
        if (draft != null) scope.launch(start = CoroutineStart.UNDISPATCHED) {
            withContext(NonCancellable) { checkpoint() }
        }
    }

    fun foreground() { foreground = true }
    fun destroy() {
        background()
        recognizer?.destroy()
    }
}
