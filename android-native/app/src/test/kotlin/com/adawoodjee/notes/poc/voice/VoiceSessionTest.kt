package com.adawoodjee.notes.poc.voice

import android.app.Application
import android.speech.SpeechRecognizer
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowSpeechRecognizer
import com.adawoodjee.notes.data.db.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class VoiceSessionTest {
    private val context = RuntimeEnvironment.getApplication()
    private val row = VoiceDraft("n","token","",0,"s",0,0,"hash")
    private var space = true
    private var starts = 0
    private var finishes = 0
    private lateinit var partial: (String) -> Unit
    private lateinit var final: (String) -> Unit
    private lateinit var error: (String) -> Unit

    private fun scenario(test: suspend VoiceSession.(NoteDao) -> Unit) = runBlocking {
        val db = NotesDatabaseProvider.openInMemory(context)
        val dao = db.noteDao()
        dao.upsertNote(NoteEntity("n", null, "", "", "", "", null, false, false, null, false,
            "", "", null, "", "clean", false))
        val session = VoiceSession(context, dao, this, { space }) { _, p, f, e ->
            partial = p
            final = f
            error = e
            object : Dictation {
                override fun start() { starts++ }
                override fun finish() { finishes++ }
                override fun cancel() {}
                override fun destroy() {}
            }
        }
        try { withTimeout(5000) { session.test(dao) } }
        finally {
            session.destroy()
            coroutineContext.job.children.toList().joinAll()
            db.close()
        }
    }

    @Test fun quickInsertWaitsForFinal() = scenario {
        begin(row)
        while (starts == 0) delay(5)
        partial("draft")
        insert("")
        assertEquals(1, finishes)
        assertNull(request)
        final("Final.")
        final("Duplicate.")
        assertEquals("Final.", request?.transcript)
        assertFalse(recording)
    }

    @Test fun interruptedPartialSurvives() = scenario { dao ->
        begin(row)
        while (starts == 0) delay(5)
        partial("kept")
        background()
        final("late")
        assertTrue(checkpoint())
        assertEquals("kept", dao.voiceDraft("n")?.transcript)
        foreground()
        assertFalse(recording)
        resume()
        while (starts < 2) delay(5)
        partial("more")
        this@VoiceSessionTest.error("interrupted")
        assertEquals("kept more", draft?.transcript)
        assertNull(request)
    }

    @Test fun refusesLowStorageAndHonorsLimit() = scenario { dao ->
        space = false
        begin(row)
        assertNull(dao.voiceDraft("n"))
        assertNotNull(error)
        space = true
        dao.beginVoice(row.copy(seconds = 1800, transcript = "a".repeat(250_000)))
        restore("n")
        resume()
        assertFalse(recording)
        assertEquals(0, starts)
        assertEquals(250_000, draft?.transcript?.length)
    }

    @Test fun pauseDuringPreflight() = scenario { dao ->
        begin(row)
        pause()
        assertFalse(busy || recording)
        assertEquals(0, finishes)
        assertTrue(saveBeforeLeaving())
        assertNull(dao.voiceDraft("n"))
    }

    @Test fun silenceSettingIsSampledOnResume() = scenario {
        val prefs = context.getSharedPreferences("notes_poc_ui_prefs", 0)
        prefs.edit().putInt("silence_seconds", 120).apply()
        begin(row)
        while (starts == 0) delay(5)
        prefs.edit().putInt("silence_seconds", 15).apply()
        android.os.SystemClock.sleep(61000)
        final("")
        assertTrue(recording)
        pause()
        resume()
        while (starts < 2) delay(5)
        android.os.SystemClock.sleep(15000)
        final("")
        assertFalse(recording)
    }

    @Test fun quietLocalUtterancesReturnControlToTheSession() {
        shadowOf(context).grantPermissions(android.Manifest.permission.RECORD_AUDIO)
        ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(true)
        val results = mutableListOf<String>()
        val engine = LocalDictation(context, {}, { results.add(it) }, { fail(it) })
        fun listen(): ShadowSpeechRecognizer {
            engine.start()
            ShadowLooper.idleMainLooper()
            return shadowOf(ShadowSpeechRecognizer.getLatestSpeechRecognizer()).also {
                it.triggerOnReadyForSpeech(android.os.Bundle())
            }
        }
        listen()
        ShadowLooper.idleMainLooper(8, java.util.concurrent.TimeUnit.SECONDS)
        assertEquals(listOf(""), results)
        listen().triggerOnError(SpeechRecognizer.ERROR_NO_MATCH)
        listen().triggerOnError(SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
        assertEquals(listOf("", "", ""), results)
        engine.destroy()
    }
}
