package com.adawoodjee.notes.data.images

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.adawoodjee.notes.core.crypto.Envelope
import com.adawoodjee.notes.core.images.ImageFile
import com.adawoodjee.notes.core.images.NoteImage
import com.adawoodjee.notes.core.images.Picture
import com.adawoodjee.notes.core.images.imageTag
import com.adawoodjee.notes.data.db.NotesDatabase
import com.adawoodjee.notes.data.db.NotesDatabaseProvider
import com.adawoodjee.notes.data.security.AuthSession
import com.adawoodjee.notes.data.security.InMemoryVault
import com.adawoodjee.notes.data.sync.NoteRepository
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.time.Instant
import java.util.zip.ZipInputStream
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalEncodingApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ImageSyncTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val day = 24 * 60 * 60 * 1000L
    private var now = Instant.parse("2027-01-02T12:00:00Z").toEpochMilli()
    private val user = "11111111-1111-1111-1111-111111111111"
    private val account = ByteArray(32) { 7 }
    private val opened = ArrayList<Device>()
    private val server = Server()

    /** The `images` table, function and store in memory. */
    private inner class Server : ImageServer, ImageCarrier {
        val rows = LinkedHashMap<String, Pair<RemoteImage, RemoteImageState>>()
        val files = HashMap<String, ByteArray>()
        val asked = ArrayList<String>()
        var refuse: String? = null
        var offline = false

        fun state(id: String) = rows.getValue(id).second
        fun change(id: String, to: (RemoteImageState) -> RemoteImageState) {
            rows[id] = rows.getValue(id).let { it.first to to(it.second) }
        }

        override suspend fun states() = if (offline) throw IOException("offline") else rows.values.map { it.second }
        override suspend fun images(ids: List<String>) = ids.map { rows.getValue(it).first }
        override suspend fun add(image: RemoteImage) {
            rows.getOrPut(image.id) { image to RemoteImageState(image.id, saved_at = image.saved_at) }
        }
        override suspend fun mark(id: String, column: String, time: String) = change(id) {
            if (column == "saved_at") it.copy(saved_at = it.saved_at ?: time) else it.copy(wanted_at = it.wanted_at ?: time)
        }
        override suspend fun ask(action: String, id: String, size: Long?): ImageAnswer {
            asked += "$action $id"
            refuse?.let { return ImageAnswer(error = it) }
            if (action == "sent") change(id) { it.copy(sent_at = Instant.ofEpochMilli(now).toString(), wanted_at = null) }
            return ImageAnswer(url = if (action == "sent") null else id)
        }
        override suspend fun put(url: String, file: File) { files[url] = file.readBytes() }
        override suspend fun get(url: String) = files[url]
    }

    private inner class Device(signedIn: Boolean = true) {
        val database: NotesDatabase = NotesDatabaseProvider.openInMemory(context)
        val dao = database.imageDao()
        val folder = File(context.cacheDir, "device-${opened.size}").apply { deleteRecursively() }
        val store = ImageStore(folder, dao) { now }
        val vault = InMemoryVault().apply {
            if (signedIn) {
                setSession(AuthSession("token", "refresh", 9_999_999_999L, user, "a@example.test"))
                setDataKey(account, adoptedForAccount = true)
            }
        }
        val sync = ImageSync(store, dao, vault, server, server, now = { now })
        val repository = NoteRepository(database.noteDao(), database.syncDao(), vault,
            folderDao = database.folderDao(), images = store, imageSync = sync)
        init { opened += this }

        suspend fun note(vararg images: NoteImage): String = repository.createBlankNote().also { id ->
            repository.saveNoteBody(id, "<html>\n<h1>Note</h1>\n${images.joinToString("\n") { "<p>${imageTag(it)}</p>" }}\n</html>")
        }
    }

    private val bytes = ByteArray(3000) { it.toByte() }
    private val prepared = PreparedPicture(Picture("image/webp", bytes), 40, 30)

    @After
    fun close() = opened.forEach { it.database.close(); it.folder.deleteRecursively() }

    @Test
    fun `goes from one device to another, and nobody in between can read it`() = runBlocking {
        val a = Device()
        val b = Device()
        val image = a.store.add(prepared)
        a.note(image)
        assertNull(a.sync.pass())

        val row = server.rows.getValue(image.id).first
        assertEquals(user, row.user_id)
        assertTrue(Envelope.isEncrypted(row.key))
        assertNotNull(row.saved_at)
        assertEquals(row.bytes, server.files.getValue(image.id).size)
        assertFalse(String(server.files.getValue(image.id), Charsets.ISO_8859_1).contains(String(bytes, 0, 40, Charsets.ISO_8859_1)))

        b.note(image)
        val before = b.store.changes.value
        b.sync.pass()
        assertArrayEquals(bytes, b.store.read(image.id)!!.bytes)
        assertTrue(b.store.changes.value > before)
        // Nothing is moved twice.
        server.asked.clear()
        a.sync.pass(); b.sync.pass()
        assertEquals(emptyList<String>(), server.asked)
    }

    @Test
    fun `says that a phone has a picture made in a browser`() = runBlocking {
        val phone = Device()
        val web = Device()
        val image = web.store.add(prepared)
        web.note(image)
        web.sync.pass()
        server.change(image.id) { it.copy(saved_at = null) }
        phone.note(image)
        phone.sync.pass()
        assertNotNull(server.state(image.id).saved_at)
    }

    @Test
    fun `asks again once for a file that is gone or damaged, and its device sends it again`() = runBlocking {
        val a = Device()
        val b = Device()
        val image = a.store.add(prepared)
        a.note(image); b.note(image)
        a.sync.pass()
        server.files[image.id]!![100] = 1
        b.sync.pass()
        assertNull(b.store.read(image.id))
        assertNotNull(server.state(image.id).wanted_at)
        a.sync.pass()
        assertNull(server.state(image.id).wanted_at)
        b.sync.pass()
        assertArrayEquals(bytes, b.store.read(image.id)!!.bytes)

        now += 7 * day
        val c = Device()
        c.note(image)
        c.sync.pass()
        assertNotNull(server.state(image.id).wanted_at)
    }

    @Test
    fun `keeps its pictures when the store is full, not set up or unreachable`() = runBlocking {
        val a = Device()
        val image = a.store.add(prepared)
        a.note(image)
        server.refuse = "account full"
        assertEquals(ImagesWaiting.FULL, a.sync.pass())
        server.refuse = "not set up"
        assertEquals(ImagesWaiting.NOT_SET_UP, a.sync.pass())
        server.refuse = null
        server.offline = true
        a.sync.start(); a.sync.finish()
        assertEquals(ImagesWaiting.CONNECTION, a.sync.waiting.value)
        server.offline = false
        a.sync.start(); a.sync.finish()
        assertNull(a.sync.waiting.value)
        assertEquals(1, server.files.size)
    }

    @Test
    fun `removes a file 30 days after its last note, and never while a note can't be read`() = runBlocking {
        val a = Device(signedIn = false)
        val image = a.store.add(prepared)
        val note = a.note(image)
        a.sync.pass()
        a.repository.trashNote(note)
        now += 40 * day
        a.sync.pass()
        assertNotNull(a.store.read(image.id))
        a.repository.deleteNotePermanently(note)
        a.sync.pass()
        now += 31 * day
        val blank = a.repository.createBlankNote()
        val notes = a.database.noteDao()
        notes.upsertNote(notes.getNoteById(blank)!!.copy(decryptFailed = true))
        a.sync.pass()
        assertNotNull(a.store.read(image.id))
        notes.deleteById(blank)
        a.sync.pass()
        assertNull(a.store.read(image.id))
    }

    @Test
    fun `counts what signing out would lose, then erases it and lets nothing late back in`() = runBlocking {
        val a = Device()
        val session = a.store.session()
        val image = a.store.add(prepared)
        a.store.add(prepared)
        a.note(image)
        assertEquals(1, a.store.lostBySigningOut())
        a.repository.wipeLocalDataOnSignOut()
        assertEquals(emptyList<Any>(), a.dao.all())
        assertFalse(a.folder.exists())
        assertTrue(runCatching { a.store.add(prepared, session) }.isFailure)
        assertFalse(a.folder.exists())
    }

    private fun photo(width: Int, height: Int): Bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
        eraseColor(Color.BLUE)
        for (x in 0 until width / 2) for (y in 0 until height / 2) setPixel(x, y, Color.RED)
    }

    private fun encoded(bitmap: Bitmap, format: Bitmap.CompressFormat) =
        ByteArrayOutputStream().also { bitmap.compress(format, 95, it) }.toByteArray()

    /** An EXIF block that says "turned a quarter to the right" and names a camera. */
    private fun turned(jpeg: ByteArray): ByteArray {
        val name = "Secret camera\u0000".toByteArray()
        val tiff = byteArrayOf(0x4d, 0x4d, 0, 42, 0, 0, 0, 8, 0, 2,
            1, 0x0f, 0, 2, 0, 0, 0, name.size.toByte(), 0, 0, 0, 38,
            1, 0x12, 0, 3, 0, 0, 0, 1, 0, 6, 0, 0, 0, 0, 0, 0) + name
        val block = "Exif\u0000\u0000".toByteArray() + tiff
        val size = block.size + 2
        return jpeg.copyOf(2) + byteArrayOf(0xff.toByte(), 0xe1.toByte(), (size shr 8).toByte(), size.toByte()) + block +
            jpeg.copyOfRange(2, jpeg.size)
    }

    private fun smallerAndTurned() {
        val source = turned(encoded(photo(400, 200), Bitmap.CompressFormat.JPEG))
        val made = ImageCodec.prepare(source)!!
        assertEquals("image/webp", made.picture.type)
        assertEquals(200 to 400, made.width to made.height)
        assertFalse(String(made.picture.bytes, Charsets.ISO_8859_1).contains("Secret"))
        // Red was top left, and a quarter turn to the right brings it to the top right.
        val back = ImageCodec.decode(made.picture.bytes, 2048)!!
        assertTrue(Color.red(back.getPixel(180, 20)) > 200)
        assertTrue(Color.blue(back.getPixel(20, 20)) > 200)
        assertEquals(100 to 200, ImageCodec.decode(made.picture.bytes, 200)!!.let { it.width to it.height })
    }

    @Test
    fun `a picture is turned upright and loses what the camera wrote`() = smallerAndTurned()

    @Test
    @Config(sdk = [26])
    fun `on Android 8 too`() = smallerAndTurned()

    @Test
    fun `a large picture is made smaller, and something else is refused`() {
        val made = ImageCodec.prepare(encoded(photo(3000, 1500), Bitmap.CompressFormat.JPEG))!!
        assertEquals(2048 to 1024, made.width to made.height)
        assertNull(ImageCodec.prepare("not a picture".toByteArray()))
        assertNull(ImageCodec.prepare(ByteArray(0)))
    }

    @Test
    fun `pictures go out with the notes and come back`() = runBlocking {
        val a = Device()
        val image = a.store.add(ImageCodec.prepare(encoded(photo(60, 40), Bitmap.CompressFormat.JPEG))!!)
        val lost = NoteImage("b1c2d3e4-0000-4000-8000-000000000001", "", 5, 5)
        val work = a.repository.createFolder(null, "Work")!!
        val note = a.note(image.copy(alt = "Tea"), lost)
        a.repository.moveNotesToFolder(listOf(note), work)
        val zip = ByteArrayOutputStream()
        assertEquals(1, a.repository.exportNotesZip(zip).missingImages)

        val names = HashMap<String, String>()
        ZipInputStream(ByteArrayInputStream(zip.toByteArray())).use { from ->
            generateSequence { from.nextEntry }.forEach { names[it.name] = String(from.readBytes()) }
        }
        assertTrue(names.keys.toString(), "Images/${image.id}.webp" in names)
        assertTrue(names.getValue("Work/Note.md").contains("![Tea](../Images/${image.id}.webp)"))

        val b = Device()
        b.repository.importNotesZip(ByteArrayInputStream(zip.toByteArray()))
        val body = b.database.noteDao().getAllNotes().single().bodyHtml
        val kept = b.dao.all().single()
        assertTrue(body, body.contains(imageTag(NoteImage(kept.id, "Tea", 60, 40))))
        assertNotNull(b.store.read(kept.id))

        // Here already: the same picture is used, not a second one.
        a.repository.importNotesZip(ByteArrayInputStream(zip.toByteArray()))
        assertEquals(listOf(image.id), a.dao.all().map { it.id })
    }

    @Test
    fun `opens the files the other apps make`() = runBlocking {
        val a = Device()
        val key = ImageFile.newKey()
        val id = "3f0c9a52-6a1e-4c0b-9a57-0d6a1a2b3c4d"
        val file = ImageFile.seal(Picture("image/png", bytes), id, key)
        server.add(RemoteImage(id, user, Envelope.encrypt(Base64.encode(key), account), file.size, Instant.ofEpochMilli(now).toString()))
        server.add(RemoteImage("b1c2d3e4-0000-4000-8000-000000000001", user, Envelope.encrypt("x", ByteArray(32)), 9, "2027-01-01T00:00:00Z"))
        server.files[id] = file
        server.change(id) { it.copy(sent_at = "2027-01-02T10:00:00.123456+00:00") }
        a.note(NoteImage(id, "", 4, 3))
        a.sync.pass()
        assertEquals("image/png", a.store.read(id)!!.type)
        assertEquals(1, a.dao.all().size)
    }
}
