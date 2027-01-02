package com.adawoodjee.notes.data.images

import com.adawoodjee.notes.core.images.ImageFile
import com.adawoodjee.notes.core.images.MAX_FILE
import com.adawoodjee.notes.core.images.NoteImage
import com.adawoodjee.notes.core.images.Picture
import com.adawoodjee.notes.core.images.imageIdsIn
import com.adawoodjee.notes.data.db.ImageDao
import com.adawoodjee.notes.data.db.ImageEntity
import java.io.File
import java.io.IOException
import java.time.Instant
import java.util.UUID
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** A picture made smaller and ready to keep. */
class PreparedPicture(val picture: Picture, val width: Int, val height: Int)

/** This device's images: encrypted files, each opened by the key in its database row. */
@OptIn(ExperimentalEncodingApi::class)
class ImageStore(
    private val folder: File,
    private val dao: ImageDao,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val writing = Mutex()
    private var epoch = 0

    /** Goes up whenever a file arrives or everything is erased, so open notes draw again. */
    val changes: StateFlow<Int> get() = changed
    private val changed = MutableStateFlow(0)

    /** Takes down whose images these are, before slow work. [add] refuses after an erase. */
    fun session(): Int = epoch

    suspend fun add(prepared: PreparedPicture, session: Int = epoch): NoteImage = withContext(Dispatchers.IO) {
        val id = UUID.randomUUID().toString()
        val key = ImageFile.newKey()
        val file = ImageFile.seal(prepared.picture, id, key)
        val time = Instant.ofEpochMilli(now()).toString()
        keep(id, file, session) {
            dao.add(ImageEntity(id, Base64.encode(key), file.size, createdAt = time, savedAt = time, isNew = true))
        }
        NoteImage(id, "", prepared.width, prepared.height)
    }

    /** A file from another device. False when it doesn't open, and then it isn't kept. */
    suspend fun receive(id: String, file: ByteArray, session: Int): Boolean = withContext(Dispatchers.IO) {
        val row = dao.get(id) ?: return@withContext false
        if (runCatching { ImageFile.open(file, id, Base64.decode(row.key)) }.isFailure) return@withContext false
        keep(id, file, session) {}
        changed.value++
        true
    }

    /** Null when the file isn't here, or can't be opened. */
    suspend fun read(id: String): Picture? = withContext(Dispatchers.IO) {
        dao.get(id)?.let(::open)
    }

    private fun open(row: ImageEntity): Picture? =
        runCatching { ImageFile.open(file(row.id).readBytes(), row.id, Base64.decode(row.key)) }.getOrNull()

    /** [read] for many, without waiting: call it off the main thread. */
    suspend fun reader(): (id: String) -> Picture? {
        val rows = dao.all().associateBy { it.id }
        return { id -> rows[id]?.let(::open) }
    }

    /** A picture from an archive. Kept once when it is still here. */
    suspend fun restore(id: String, bytes: ByteArray): NoteImage? {
        val session = epoch
        val here = read(id)
        if (here != null && here.bytes.contentEquals(bytes)) {
            return ImageCodec.size(bytes)?.let { (width, height) -> NoteImage(id, "", width, height) }
        }
        return withContext(Dispatchers.Default) { ImageCodec.prepare(bytes) }?.let { add(it, session) }
    }

    fun file(id: String) = File(folder, UUID.fromString(id).toString())

    /** Every file here, and since when no note has used each (null: in use). */
    suspend fun held(rows: List<ImageEntity>): Map<String, Long?> = withContext(Dispatchers.IO) {
        val names = folder.list().orEmpty().toSet()
        rows.filter { it.id in names }.associate { it.id to it.unusedSince }
    }

    /**
     * Images in any note here, Trash included. Null when it can't be told, and then nothing may be removed.
     */
    suspend fun used(): Set<String>? {
        val ids = dao.notesWithImages().flatMapTo(HashSet(), ::imageIdsIn)
        return if (dao.unreadableNotes() > 0) null else ids
    }

    suspend fun remove(id: String) = writing.withLock { withContext(Dispatchers.IO) { file(id).delete() } }

    /** Images that could be gone for good when this device is wiped. The server only keeps them for days. */
    suspend fun lostBySigningOut(): Int {
        val used = used()
        return dao.all().count { used == null || it.id in used }
    }

    suspend fun erase() = writing.withLock {
        epoch++
        withContext(Dispatchers.IO) { folder.deleteRecursively() }
        dao.deleteAll()
        changed.value++
    }

    /** Whole or not there at all, whatever interrupts it. */
    private suspend fun keep(id: String, bytes: ByteArray, session: Int, row: suspend () -> Unit) = writing.withLock {
        if (session != epoch) throw IOException("Signed out meanwhile")
        if (bytes.size > MAX_FILE) throw IOException("Too large")
        folder.mkdirs()
        val part = File(folder, "$id.part")
        try {
            part.outputStream().use { out ->
                out.write(bytes)
                out.fd.sync()
            }
            if (!part.renameTo(file(id))) throw IOException("Could not keep the image")
        } finally {
            part.delete()
        }
        row()
    }
}
