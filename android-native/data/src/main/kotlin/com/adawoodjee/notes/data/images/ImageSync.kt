package com.adawoodjee.notes.data.images

import com.adawoodjee.notes.core.crypto.Envelope
import com.adawoodjee.notes.core.images.ImageState
import com.adawoodjee.notes.core.images.MAX_FILE
import com.adawoodjee.notes.core.images.planImages
import com.adawoodjee.notes.data.db.ImageDao
import com.adawoodjee.notes.data.db.ImageEntity
import com.adawoodjee.notes.data.security.Vault
import com.adawoodjee.notes.data.sync.awaitResponse
import java.io.File
import java.io.IOException
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody

@Serializable
data class RemoteImageState(
    val id: String,
    val sent_at: String? = null,
    val wanted_at: String? = null,
    val saved_at: String? = null,
)

/** What a device may write. `sent_at` is the server's alone. */
@Serializable
data class RemoteImage(
    val id: String,
    val user_id: String,
    val key: String,
    val bytes: Int,
    val created_at: String,
    val saved_at: String? = null,
)

/** The `images` function's answer: a link, a plain yes, or why not. */
@Serializable
data class ImageAnswer(val url: String? = null, val error: String? = null)

interface ImageServer {
    suspend fun states(): List<RemoteImageState>
    suspend fun images(ids: List<String>): List<RemoteImage>
    suspend fun add(image: RemoteImage)
    /** Sets `wanted_at` or `saved_at`, unless it is set already. */
    suspend fun mark(id: String, column: String, time: String)
    suspend fun ask(action: String, id: String, size: Long? = null): ImageAnswer
}

/** The store itself, by link. No account or key is sent there. */
interface ImageCarrier {
    suspend fun put(url: String, file: File)
    /** Null when the store doesn't have it. */
    suspend fun get(url: String): ByteArray?
}

class HttpImageCarrier : ImageCarrier {
    // Long, for 5 MB over a slow connection.
    private val client = OkHttpClient.Builder().callTimeout(180, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS).writeTimeout(60, TimeUnit.SECONDS).build()

    override suspend fun put(url: String, file: File) {
        val body = file.asRequestBody("application/octet-stream".toMediaType())
        client.newCall(Request.Builder().url(url).put(body).build()).awaitResponse().use {
            if (!it.isSuccessful) throw IOException("Upload failed")
        }
    }

    override suspend fun get(url: String): ByteArray? = withContext(Dispatchers.IO) {
        client.newCall(Request.Builder().url(url).build()).awaitResponse().use { response ->
            if (response.code == 404) return@withContext null
            val body = response.body
            if (!response.isSuccessful || body == null || body.contentLength() > MAX_FILE) throw IOException("Download failed")
            val source = body.source()
            if (source.request(MAX_FILE + 1L)) throw IOException("Download failed")
            source.readByteArray()
        }
    }
}

/** Why something is still waiting. */
enum class ImagesWaiting { CONNECTION, FULL, NOT_SET_UP }

/**
 * Sends and fetches images after the notes have synced. As lib/images/transfer.ts, where the
 * reasons are; the rules themselves are in `planImages`.
 */
@OptIn(ExperimentalEncodingApi::class)
class ImageSync(
    private val store: ImageStore,
    private val dao: ImageDao,
    private val vault: Vault,
    private val server: ImageServer,
    private val carrier: ImageCarrier = HttpImageCarrier(),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val _waiting = MutableStateFlow<ImagesWaiting?>(null)
    val waiting: StateFlow<ImagesWaiting?> = _waiting
    private var job: Job? = null
    private var again = false
    val running: Boolean @Synchronized get() = job?.isActive == true
    /** Once while the app is open: a file that is bad where it came from would be sent and refused forever. */
    private val asked = HashSet<String>()

    /** Doesn't wait: a few megabytes can take minutes, and notes must not. */
    @Synchronized
    fun start() {
        again = true
        if (job?.isActive == true) return
        job = scope.launch {
            while (next()) {
                try {
                    _waiting.value = pass()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    _waiting.value = ImagesWaiting.CONNECTION
                }
            }
        }
    }

    @Synchronized
    private fun next(): Boolean {
        val more = again
        again = false
        if (!more) job = null
        return more
    }

    suspend fun finish() {
        val running = synchronized(this) { job }
        running?.join()
    }

    /** For signing out. */
    @Synchronized
    fun stop() {
        job?.cancel()
        job = null
        again = false
        asked.clear()
        _waiting.value = null
    }

    internal suspend fun pass(): ImagesWaiting? {
        val session = store.session()
        val user = vault.getSession()?.userId
        val onServer = if (user != null && vault.hasAdoptedAccountKey()) syncRows(user) else emptySet()
        val rows = dao.all()
        val held = store.held(rows)
        val plan = planImages(
            rows.filter { it.id in onServer }.map { ImageState(it.id, it.sentAt, it.wantedAt) },
            held, store.used(), now(),
        )
        for (id in plan.nowUnused) dao.setUnused(id, now())
        for (id in plan.usedAgain) dao.setUnused(id, null)
        for (id in plan.remove) store.remove(id)

        val unsaved = rows.filter { it.savedAt == null && it.id in onServer }.mapTo(HashSet()) { it.id }
        for (id in unsaved) if (id in held && id !in plan.remove) server.mark(id, "saved_at", time())
        for (id in plan.ask) askAgain(id)

        var waiting: ImagesWaiting? = null
        suspend fun each(ids: List<String>, move: suspend (String) -> Unit) {
            for (id in ids) {
                if (waiting == ImagesWaiting.NOT_SET_UP) return
                try {
                    move(id)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    if (waiting == null) waiting = ImagesWaiting.CONNECTION
                }
            }
        }
        suspend fun link(action: String, id: String, size: Long? = null): String? {
            val answer = server.ask(action, id, size)
            when (answer.error) {
                "not set up" -> waiting = ImagesWaiting.NOT_SET_UP
                "account full", "store full" -> waiting = ImagesWaiting.FULL
            }
            return answer.url
        }

        // First what a note here is waiting for: sending can take minutes.
        each(plan.fetch) { id ->
            val url = link("fetch", id) ?: return@each
            val file = carrier.get(url)
            if (file == null || !store.receive(id, file, session)) askAgain(id)
            else if (id in unsaved) server.mark(id, "saved_at", time())
        }
        each(plan.send) { id ->
            if (waiting == ImagesWaiting.FULL) return@each
            val file = store.file(id)
            val url = link("send", id, file.length()) ?: return@each
            carrier.put(url, file)
            if (server.ask("sent", id).error == null) {
                dao.setTimes(id, sentAt = time(), wantedAt = null, savedAt = dao.get(id)?.savedAt)
            }
        }
        return waiting
    }

    /** Sends new rows and takes over what other devices did. Returns the ids the server has. */
    private suspend fun syncRows(user: String): Set<String> {
        val account = vault.getOrCreateDataKey()
        val local = dao.all().associateBy { it.id }
        for (row in local.values) if (row.isNew) {
            server.add(RemoteImage(row.id, user, Envelope.encrypt(row.key, account), row.bytes, row.createdAt, row.savedAt))
        }
        val states = server.states()
        for (ids in states.map { it.id }.filter { it !in local }.chunked(100)) {
            for (image in server.images(ids)) {
                // One that doesn't open is asked for again next time.
                val key = runCatching { Envelope.decrypt(image.key, account) }.getOrNull() ?: continue
                if (runCatching { Base64.decode(key).size }.getOrNull() != 32) continue
                dao.add(ImageEntity(image.id, key, image.bytes, image.created_at))
            }
        }
        for (state in states) {
            val row = local[state.id]
            if (row == null || row.isNew || row.sentAt != state.sent_at || row.wantedAt != state.wanted_at || row.savedAt != state.saved_at) {
                dao.setTimes(state.id, state.sent_at, state.wanted_at, state.saved_at)
            }
        }
        return states.mapTo(HashSet()) { it.id }
    }

    private suspend fun askAgain(id: String) {
        if (!asked.add(id)) return
        try {
            server.mark(id, "wanted_at", time())
        } catch (e: Exception) {
            asked.remove(id)
            throw e
        }
    }

    private fun time() = Instant.ofEpochMilli(now()).toString()
}
