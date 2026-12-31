package com.adawoodjee.notes.data.sync

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.adawoodjee.notes.core.crypto.Envelope
import com.adawoodjee.notes.core.crypto.Keys
import com.adawoodjee.notes.core.crypto.RecoveryFormat
import com.adawoodjee.notes.core.sync.DirtyColumns
import com.adawoodjee.notes.core.sync.NoteColumn
import com.adawoodjee.notes.data.db.NoteDao
import com.adawoodjee.notes.data.db.NoteEntity
import com.adawoodjee.notes.data.db.NoteSyncBaseEntity
import com.adawoodjee.notes.data.db.NotesDatabase
import com.adawoodjee.notes.data.db.NotesDatabaseProvider
import com.adawoodjee.notes.data.db.SyncDao
import com.adawoodjee.notes.data.db.SyncState
import com.adawoodjee.notes.data.security.AuthSession
import com.adawoodjee.notes.data.security.InMemoryVault
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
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
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SyncEngineTest {
    private lateinit var database: NotesDatabase
    private lateinit var noteDao: NoteDao
    private lateinit var syncDao: SyncDao
    private lateinit var vault: InMemoryVault
    private lateinit var server: MockWebServer
    private lateinit var authClient: SupabaseAuthClient
    private lateinit var transport: SupabaseSyncTransport
    private lateinit var syncEngine: SyncEngine
    private lateinit var repository: NoteRepository

    private val testUserId = "11111111-1111-1111-1111-111111111111"
    private val anonKey = "anon-test-key"

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = NotesDatabaseProvider.openInMemory(context)
        noteDao = database.noteDao()
        syncDao = database.syncDao()
        vault = InMemoryVault()
        vault.setSession(
            AuthSession(
                accessToken = "valid-access-token",
                refreshToken = "valid-refresh-token",
                expiresAtEpochSec = (System.currentTimeMillis() / 1000L) + 3600L,
                userId = testUserId,
                email = "tester@example.com",
            ),
        )

        server = MockWebServer()
        server.start()
        val baseUrl = server.url("/").toString()
        authClient = SupabaseAuthClient(baseUrl = baseUrl, anonKey = anonKey)
        transport = SupabaseSyncTransport(
            baseUrl = baseUrl,
            anonKey = anonKey,
            vault = vault,
            authClient = authClient,
        )
        syncEngine = SyncEngine(
            noteDao = noteDao,
            syncDao = syncDao,
            vault = vault,
            transport = transport,
        )
        repository = NoteRepository(
            noteDao = noteDao,
            syncDao = syncDao,
            vault = vault,
            syncEngine = syncEngine,
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
        database.close()
    }

    @Test
    fun `upload encrypts title and body as enc_v1 envelopes before leaving device`() = runTest {
        val dataKey = vault.getOrCreateDataKey()
        val noteId = repository.createBlankNote()
        val plainBody = "<html>\n<h1>Top Secret Plan</h1>\n<p>Launch at dawn</p>\n</html>"
        repository.saveNoteBody(noteId, plainBody)

        // 1. fetchNoteForMerge -> [] (not on server yet)
        server.enqueue(jsonResponse("[]"))
        // 2. insertNote -> returns representation
        server.enqueue(jsonResponse("""[{"id":"$noteId"}]"""))
        // 3. pullNotes -> []
        server.enqueue(jsonResponse("[]"))
        // 4. pullAllNoteIds -> [{"id": noteId}]
        server.enqueue(jsonResponse("""[{"id":"$noteId"}]"""))

        syncEngine.syncNow()

        val fetchReq = server.takeRequest()
        assertEquals("GET", fetchReq.method)
        val insertReq = server.takeRequest()
        assertEquals("POST", insertReq.method)
        assertEquals("/rest/v1/notes", insertReq.requestUrl!!.encodedPath)

        val wireText = insertReq.body.readUtf8()
        assertFalse("Plaintext title must NEVER leave device", wireText.contains("Top Secret Plan"))
        assertFalse("Plaintext body must NEVER leave device", wireText.contains("Launch at dawn"))

        val payload = Json.parseToJsonElement(wireText).jsonObject
        val encryptedTitle = payload["title"]!!.jsonPrimitive.content
        val encryptedBody = payload["body"]!!.jsonPrimitive.content
        assertTrue(encryptedTitle.startsWith("enc:v1:"))
        assertTrue(encryptedBody.startsWith("enc:v1:"))
        assertEquals("Top Secret Plan", Envelope.decrypt(encryptedTitle, dataKey))
        assertEquals(plainBody, Envelope.decrypt(encryptedBody, dataKey))

        val savedLocal = noteDao.getNoteById(noteId)!!
        assertEquals(SyncState.CLEAN, savedLocal.syncState)
        assertEquals("", savedLocal.dirtyColumns)
        assertEquals(plainBody, syncDao.getSyncBase(noteId)?.bodyHtml)
        assertTrue(syncEngine.syncStatus.value is SyncStatus.Synced)
    }

    @Test
    fun `pin toggle sends metadata-only PATCH with ONLY is_pinned and updated_at`() = runTest {
        val noteId = "22222222-2222-2222-2222-222222222222"
        val bodyHtml = "<html>\n<h1>Existing Synced Note</h1>\n<p>Body untouched</p>\n</html>"
        noteDao.upsertNote(
            NoteEntity(
                id = noteId,
                userId = testUserId,
                title = "Existing Synced Note",
                snippet = "Body untouched",
                bodyHtml = bodyHtml,
                bodyPlain = "Existing Synced Note\n\nBody untouched",
                folderId = null,
                isPinned = false,
                isTrashed = false,
                trashedAt = null,
                isHiddenFromApi = false,
                createdAt = "2026-12-29T08:00:00Z",
                updatedAt = "2026-12-29T08:00:00Z",
                serverUpdatedAt = "2026-12-29T08:00:00Z",
                dirtyColumns = "",
                syncState = SyncState.CLEAN,
                decryptFailed = false,
            ),
        )

        repository.togglePin(noteId)
        val afterPin = noteDao.getNoteById(noteId)!!
        assertTrue(afterPin.isPinned)
        assertTrue(DirtyColumns.isMetadataOnly(afterPin.dirtyColumns))

        // 1. patchNoteColumns -> [{"id": noteId}]
        server.enqueue(jsonResponse("""[{"id":"$noteId"}]"""))
        // 2. pullNotes -> []
        server.enqueue(jsonResponse("[]"))
        // 3. pullAllNoteIds -> [{"id": noteId}]
        server.enqueue(jsonResponse("""[{"id":"$noteId"}]"""))

        syncEngine.syncNow()

        val patchReq = server.takeRequest()
        assertEquals("PATCH", patchReq.method)
        assertEquals("/rest/v1/notes", patchReq.requestUrl!!.encodedPath)
        assertEquals("eq.$noteId", patchReq.requestUrl!!.queryParameter("id"))
        assertNull("Metadata-only PATCH should not require CAS updated_at filter", patchReq.requestUrl!!.queryParameter("updated_at"))

        val patchJson = Json.parseToJsonElement(patchReq.body.readUtf8()).jsonObject
        assertEquals(setOf("is_pinned", "updated_at"), patchJson.keys)
        assertTrue(patchJson["is_pinned"]!!.jsonPrimitive.boolean)
        assertFalse("body must NOT be sent on pin toggle", "body" in patchJson)
        assertFalse("title must NOT be sent on pin toggle", "title" in patchJson)

        val cleaned = noteDao.getNoteById(noteId)!!
        assertEquals(SyncState.CLEAN, cleaned.syncState)
        assertEquals("", cleaned.dirtyColumns)
    }

    @Test
    fun `CAS conflict retries 3-way line merge and preserves mid-flight typing via writeBackLocal`() = runTest {
        val dataKey = vault.getOrCreateDataKey()
        val noteId = "33333333-3333-3333-3333-333333333333"
        val baseHtml = "<html>\n<h1>Project Notes</h1>\n<p>Line one</p>\n<p>Line two</p>\n</html>"
        val localEditHtml = "<html>\n<h1>Project Notes</h1>\n<p>Line one edited locally</p>\n<p>Line two</p>\n</html>"
        val remoteV1Html = baseHtml
        val remoteV2Html = "<html>\n<h1>Project Notes</h1>\n<p>Line one</p>\n<p>Line two edited on tablet</p>\n</html>"
        val midFlightTypedHtml =
            "<html>\n<h1>Project Notes</h1>\n<p>Line one edited locally</p>\n<p>Line two</p>\n<p>Typed mid-flight</p>\n</html>"

        syncDao.setSyncBase(
            NoteSyncBaseEntity(
                noteId = noteId,
                bodyHtml = baseHtml,
                updatedAt = "2026-12-29T08:00:00Z",
            ),
        )
        noteDao.upsertNote(
            NoteEntity(
                id = noteId,
                userId = testUserId,
                title = "Project Notes",
                snippet = "Line one edited locally",
                bodyHtml = localEditHtml,
                bodyPlain = "Project Notes\n\nLine one edited locally\n\nLine two",
                folderId = null,
                isPinned = false,
                isTrashed = false,
                trashedAt = null,
                isHiddenFromApi = false,
                createdAt = "2026-12-29T08:00:00Z",
                updatedAt = "2026-12-29T08:05:00Z",
                serverUpdatedAt = "2026-12-29T08:00:00Z",
                dirtyColumns = DirtyColumns.encode(setOf(NoteColumn.BODY, NoteColumn.TITLE, NoteColumn.UPDATED_AT)),
                syncState = SyncState.DIRTY,
                decryptFailed = false,
            ),
        )

        val fetchCount = AtomicInteger(0)
        val patchCount = AtomicInteger(0)
        val recordedPatches = CopyOnWriteArrayList<String>()

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.requestUrl!!.encodedPath
                return when {
                    request.method == "GET" && path == "/rest/v1/notes" && request.requestUrl!!.queryParameter("id") != null -> {
                        val n = fetchCount.incrementAndGet()
                        val html = if (n == 1) remoteV1Html else remoteV2Html
                        val ts = if (n == 1) "2026-12-29T08:00:00Z" else "2027-01-01T08:04:00+00:00"
                        jsonResponse(
                            """
                            [{
                              "id": "$noteId",
                              "user_id": "$testUserId",
                              "body": "${Envelope.encrypt(html, dataKey)}",
                              "title": "${Envelope.encrypt("Project Notes", dataKey)}",
                              "created_at": "2026-12-29T08:00:00Z",
                              "updated_at": "$ts",
                              "is_trashed": false,
                              "trashed_at": null,
                              "is_pinned": false,
                              "folder_id": null,
                              "is_hidden_from_api": false
                            }]
                            """.trimIndent(),
                        )
                    }
                    request.method == "PATCH" && path == "/rest/v1/notes" -> {
                        val body = request.body.readUtf8()
                        recordedPatches.add(body)
                        val p = patchCount.incrementAndGet()
                        if (p == 1) {
                            // Tablet wrote remoteV2Html right before our first PATCH landed!
                            jsonResponse("[]")
                        } else {
                            // Simulate user typing an extra line locally while the 2nd PATCH is on the network!
                            runBlocking {
                                repository.saveNoteBody(noteId, midFlightTypedHtml)
                            }
                            jsonResponse("""[{"id":"$noteId"}]""")
                        }
                    }
                    request.method == "GET" && path == "/rest/v1/notes" && request.requestUrl!!.queryParameter("select") == "id" -> {
                        jsonResponse("""[{"id":"$noteId"}]""")
                    }
                    request.method == "GET" && path == "/rest/v1/notes" -> {
                        jsonResponse("[]")
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        syncEngine.syncNow()

        assertEquals("Should have fetched remote twice (initial + retry after CAS [])", 2, fetchCount.get())
        assertEquals("Should have sent 2 conditional PATCHes", 2, patchCount.get())

        val secondPatchJson = Json.parseToJsonElement(recordedPatches[1]).jsonObject
        val uploadedAt = java.time.Instant.parse(secondPatchJson.getValue("updated_at").jsonPrimitive.content)
        assertTrue(uploadedAt.isAfter(java.time.Instant.parse("2027-01-01T08:04:00Z")))
        val uploadedMergedBody = Envelope.decrypt(secondPatchJson["body"]!!.jsonPrimitive.content, dataKey)
        assertTrue(uploadedMergedBody.contains("Line one edited locally"))
        assertTrue(uploadedMergedBody.contains("Line two edited on tablet"))

        // note_sync_base MUST match what was confirmed written to the server
        val baseAfter = syncDao.getSyncBase(noteId)
        assertNotNull(baseAfter)
        assertEquals(uploadedMergedBody, baseAfter!!.bodyHtml)

        // Local row MUST combine the 3-way merge AND the mid-flight keystroke via writeBackLocal!
        val localAfter = noteDao.getNoteById(noteId)!!
        assertTrue("Local edit preserved", localAfter.bodyHtml.contains("Line one edited locally"))
        assertTrue("Remote tablet edit merged in", localAfter.bodyHtml.contains("Line two edited on tablet"))
        assertTrue("Mid-flight typing preserved by WriteBackMerger", localAfter.bodyHtml.contains("Typed mid-flight"))
        assertEquals(
            "Note remains dirty so mid-flight typing uploads on next cycle",
            SyncState.DIRTY,
            localAfter.syncState,
        )
    }

    @Test
    fun `wrong decryption key marks decryptFailed true and NEVER overwrites or deletes the note`() = runTest {
        val foreignKey = Keys.generateDataKey()
        val noteId = "44444444-4444-4444-4444-444444444444"
        val remoteCipherBody = Envelope.encrypt("<html>\n<h1>Foreign Secret</h1>\n</html>", foreignKey)
        val remoteCipherTitle = Envelope.encrypt("Foreign Secret", foreignKey)

        // Pull returns a note encrypted under foreignKey (different from vault's local key)
        server.enqueue(
            jsonResponse(
                """
                [{
                  "id": "$noteId",
                  "user_id": "$testUserId",
                  "body": "$remoteCipherBody",
                  "title": "$remoteCipherTitle",
                  "created_at": "2026-12-29T08:00:00Z",
                  "updated_at": "2026-12-29T08:00:00Z",
                  "is_trashed": false,
                  "trashed_at": null,
                  "is_pinned": false,
                  "folder_id": null,
                  "is_hidden_from_api": false
                }]
                """.trimIndent(),
            ),
        )
        server.enqueue(jsonResponse("""[{"id":"$noteId"}]"""))

        syncEngine.syncNow()

        val local = noteDao.getNoteById(noteId)
        assertNotNull(local)
        assertTrue(local!!.decryptFailed)
        assertEquals(SyncState.DECRYPT_FAILED, local.syncState)
        assertEquals("", local.bodyHtml)

        // Opening and backing out must NOT delete a decryptFailed note even though bodyHtml is empty
        repository.deleteIfBlank(noteId)
        assertNotNull("deleteIfBlank must never delete a decryptFailed note", noteDao.getNoteById(noteId))

        // Subsequent sync must NOT push/overwrite the remote note even if dirtyColumns were somehow set
        noteDao.upsertNote(local.copy(dirtyColumns = DirtyColumns.WILDCARD))
        server.enqueue(jsonResponse("[]"))
        server.enqueue(jsonResponse("""[{"id":"$noteId"}]"""))
        val requestsBeforeSecondSync = server.requestCount
        syncEngine.syncNow()
        val requestsDuringSecondSync = server.requestCount - requestsBeforeSecondSync
        assertEquals("Only pullNotes + pullAllNoteIds (2 GETs); zero PATCH/POST/DELETE!", 2, requestsDuringSecondSync)
        repeat(2) {
            val req = server.takeRequest()
            assertEquals("GET", req.method)
        }
    }

    @Test
    fun `unlockWithRecoveryCode unwraps words12 and legacy crockford25 adopts key and claims unowned notes`() = runTest {
        // Test 1: words12 format
        val accountKeyWords = Keys.generateDataKey()
        val wordsCode = Keys.generateRecoveryCode()
        val wordsSalt = Keys.generateSalt()
        val wordsWrapped = Keys.wrapDataKeyWithRecoveryCode(
            dataKey = accountKeyWords,
            code = wordsCode,
            saltB64 = wordsSalt,
            format = RecoveryFormat.WORDS12,
        )
        val wordsFp = Keys.keyFingerprint(accountKeyWords)

        // Create an unowned pre-sign-in note locally
        val unownedNote = NoteEntity(
            id = "55555555-5555-5555-5555-555555555555",
            userId = null,
            title = "Offline Draft",
            snippet = "Written before sign-in",
            bodyHtml = "<html>\n<h1>Offline Draft</h1>\n<p>Written before sign-in</p>\n</html>",
            bodyPlain = "Offline Draft\n\nWritten before sign-in",
            folderId = null,
            isPinned = false,
            isTrashed = false,
            trashedAt = null,
            isHiddenFromApi = false,
            createdAt = "2026-12-29T07:00:00Z",
            updatedAt = "2026-12-29T07:00:00Z",
            serverUpdatedAt = null,
            dirtyColumns = DirtyColumns.WILDCARD,
            syncState = SyncState.DIRTY,
            decryptFailed = false,
        )
        noteDao.upsertNote(unownedNote)

        // Queue responses for unlockWithRecoveryCode (fetchUserKey + syncNow push/pull)
        server.enqueue(
            jsonResponse(
                """
                [{
                  "user_id": "$testUserId",
                  "recovery_wrapped_key": "$wordsWrapped",
                  "recovery_salt": "$wordsSalt",
                  "kdf_params": { "alg": "hkdf-sha256", "format": "words12" },
                  "key_fingerprint": "$wordsFp"
                }]
                """.trimIndent(),
            ),
        )
        // syncNow: fetchNoteForMerge(unownedNote) -> [] -> insertNote -> pullNotes -> pullAllNoteIds
        server.enqueue(jsonResponse("[]"))
        server.enqueue(jsonResponse("""[{"id":"${unownedNote.id}"}]"""))
        server.enqueue(jsonResponse("[]"))
        server.enqueue(jsonResponse("""[{"id":"${unownedNote.id}"}]"""))

        val resWords = syncEngine.unlockWithRecoveryCode(wordsCode.uppercase().replace('-', ' '))
        assertTrue("words12 unlock should succeed", resWords.isSuccess)
        assertTrue(vault.hasAdoptedAccountKey())
        assertArrayEquals(accountKeyWords, vault.getOrCreateDataKey())

        val claimed = noteDao.getNoteById(unownedNote.id)!!
        assertEquals(testUserId, claimed.userId)
        assertEquals(SyncState.CLEAN, claimed.syncState)

        // Drain requests from Test 1 and verify the claimed note was encrypted under accountKeyWords!
        server.takeRequest() // fetchUserKey
        server.takeRequest() // fetchNoteForMerge
        val insertClaimedReq = server.takeRequest()
        val insertedJson = Json.parseToJsonElement(insertClaimedReq.body.readUtf8()).jsonObject
        assertEquals(
            "Offline Draft",
            Envelope.decrypt(insertedJson["title"]!!.jsonPrimitive.content, accountKeyWords),
        )
        server.takeRequest() // pullNotes
        server.takeRequest() // pullAllNoteIds

        // Test 2: Legacy crockford25 format (format = null / omitted in kdf_params!)
        val legacyAccountKey = Keys.generateDataKey()
        val legacyCode = Keys.generateLegacyRecoveryCode()
        val legacySalt = Keys.generateSalt()
        val legacyWrapped = Keys.wrapDataKeyWithRecoveryCode(
            dataKey = legacyAccountKey,
            code = legacyCode,
            saltB64 = legacySalt,
            format = RecoveryFormat.CROCKFORD25,
        )
        val legacyFp = Keys.keyFingerprint(legacyAccountKey)

        // First verify checkRemoteKeyState detects NeedsRecoveryCode(CROCKFORD25)
        server.enqueue(
            jsonResponse(
                """
                [{
                  "user_id": "$testUserId",
                  "recovery_wrapped_key": "$legacyWrapped",
                  "recovery_salt": "$legacySalt",
                  "kdf_params": { "alg": "hkdf-sha256" },
                  "key_fingerprint": "$legacyFp"
                }]
                """.trimIndent(),
            ),
        )
        val keyState = syncEngine.checkRemoteKeyState()
        assertTrue(keyState is RemoteKeyState.NeedsRecoveryCode)
        assertEquals(RecoveryFormat.CROCKFORD25, (keyState as RemoteKeyState.NeedsRecoveryCode).format)

        // Wrong code fails cleanly without adopting
        server.enqueue(
            jsonResponse(
                """
                [{
                  "user_id": "$testUserId",
                  "recovery_wrapped_key": "$legacyWrapped",
                  "recovery_salt": "$legacySalt",
                  "kdf_params": { "alg": "hkdf-sha256" },
                  "key_fingerprint": "$legacyFp"
                }]
                """.trimIndent(),
            ),
        )
        val wrongRes = syncEngine.unlockWithRecoveryCode("00000-00000-00000-00000-00000")
        assertTrue(wrongRes.isFailure)
        assertArrayEquals("Key must not change on failed unlock", accountKeyWords, vault.getOrCreateDataKey())

        // Valid legacy code (even with lowercase / confusable O->0, I/L->1) unlocks and adopts!
        server.enqueue(
            jsonResponse(
                """
                [{
                  "user_id": "$testUserId",
                  "recovery_wrapped_key": "$legacyWrapped",
                  "recovery_salt": "$legacySalt",
                  "kdf_params": { "alg": "hkdf-sha256" },
                  "key_fingerprint": "$legacyFp"
                }]
                """.trimIndent(),
            ),
        )
        server.enqueue(jsonResponse("[]"))
        server.enqueue(jsonResponse("""[{"id":"${unownedNote.id}"}]"""))

        val legacyRes = syncEngine.unlockWithRecoveryCode(legacyCode.lowercase())
        assertTrue("Legacy crockford25 unlock should succeed", legacyRes.isSuccess)
        assertArrayEquals(legacyAccountKey, vault.getOrCreateDataKey())
    }

    @Test
    fun `hard-delete reconciliation removes clean synced notes missing from server while keeping dirty and unowned notes`() = runTest {
        // 1. Clean synced note that was deleted on another device (missing from server IDs) -> SHOULD BE REMOVED
        noteDao.upsertNote(
            makeNote(
                id = "clean-deleted-remotely",
                userId = testUserId,
                dirtyColumns = "",
                syncState = SyncState.CLEAN,
                serverUpdatedAt = "2026-12-29T08:00:00Z",
            ),
        )
        // 2. Clean synced note still present on server -> SHOULD BE KEPT
        noteDao.upsertNote(
            makeNote(
                id = "clean-still-on-server",
                userId = testUserId,
                dirtyColumns = "",
                syncState = SyncState.CLEAN,
                serverUpdatedAt = "2026-12-29T08:00:00Z",
            ),
        )
        // 3. Unowned local-only note (clean or dirty) -> MUST BE KEPT
        noteDao.upsertNote(
            makeNote(
                id = "unowned-local-note",
                userId = null,
                dirtyColumns = DirtyColumns.WILDCARD,
                syncState = SyncState.DIRTY,
                serverUpdatedAt = null,
            ),
        )
        noteDao.upsertNote(
            makeNote(
                id = "unowned-clean-note",
                userId = null,
                dirtyColumns = "",
                syncState = SyncState.CLEAN,
                serverUpdatedAt = null,
            ),
        )

        // Simulate a note becoming dirty locally right while pullNotes is running, before pullAllNoteIds reconciles!
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val select = request.requestUrl!!.queryParameter("select")
                return when (select) {
                    "*" -> {
                        // User creates a brand-new dirty note mid-pull that server doesn't have yet!
                        runBlocking {
                            noteDao.upsertNote(
                                makeNote(
                                    id = "dirty-created-mid-sync",
                                    userId = testUserId,
                                    dirtyColumns = DirtyColumns.WILDCARD,
                                    syncState = SyncState.DIRTY,
                                    serverUpdatedAt = null,
                                ),
                            )
                        }
                        jsonResponse("[]")
                    }
                    "id" -> jsonResponse("""[{"id":"clean-still-on-server"}]""")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        syncEngine.syncNow()

        assertNull(
            "Clean synced note missing from server must be reconciled (deleted)",
            noteDao.getNoteById("clean-deleted-remotely"),
        )
        assertNotNull(noteDao.getNoteById("clean-still-on-server"))
        assertNotNull("Unowned dirty note must be preserved", noteDao.getNoteById("unowned-local-note"))
        assertNotNull("Unowned clean note must be preserved", noteDao.getNoteById("unowned-clean-note"))
        assertNotNull("Dirty note missing from server must NEVER be deleted", noteDao.getNoteById("dirty-created-mid-sync"))
    }

    @Test
    fun `setupNewAccountKey generates 12-word recovery code uploads user_keys and claims unowned notes`() = runTest {
        val localKey = vault.getOrCreateDataKey()
        noteDao.upsertNote(
            makeNote(
                id = "offline-note-before-setup",
                userId = null,
                dirtyColumns = DirtyColumns.WILDCARD,
                syncState = SyncState.DIRTY,
                serverUpdatedAt = null,
            ),
        )

        server.enqueue(jsonResponse("""[{"user_id":"$testUserId"}]"""))

        val recoveryCode = syncEngine.setupNewAccountKey()
        assertTrue(Keys.isWellFormedRecoveryCode(recoveryCode, RecoveryFormat.WORDS12))
        assertTrue(vault.hasAdoptedAccountKey())

        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/rest/v1/user_keys", req.requestUrl!!.encodedPath)
        val uploadedKey = Json.decodeFromString<RemoteUserKeyDto>(req.body.readUtf8())
        assertEquals(testUserId, uploadedKey.user_id)
        assertEquals("hkdf-sha256", uploadedKey.kdf_params.alg)
        assertEquals("words12", uploadedKey.kdf_params.format)
        assertEquals(Keys.keyFingerprint(localKey), uploadedKey.key_fingerprint)

        val roundTripped = Keys.unwrapDataKeyWithRecoveryCode(
            wrapped = uploadedKey.recovery_wrapped_key,
            code = recoveryCode,
            saltB64 = uploadedKey.recovery_salt,
            format = RecoveryFormat.WORDS12,
        )
        assertArrayEquals(localKey, roundTripped)

        val claimed = noteDao.getNoteById("offline-note-before-setup")!!
        assertEquals(testUserId, claimed.userId)
    }

    @Test
    fun `offline draft reaches a second local database after reconnect with formatting and edit time`() = runTest {
        var online = false
        var remote: RemoteNoteDto? = null
        val wire = object : SyncTransport by transport {
            override suspend fun fetchNoteForMerge(noteId: String): RemoteNoteDto? {
                if (!online) throw UnknownHostException("offline")
                return remote
            }
            override suspend fun insertNote(note: RemoteNoteDto) { remote = note }
            override suspend fun pullNotes(sinceUpdatedAt: String?) = listOfNotNull(remote)
            override suspend fun pullAllNoteIds() = setOfNotNull(remote?.id)
        }
        val first = SyncEngine(noteDao = noteDao, syncDao = syncDao, vault = vault, transport = wire)
        val id = repository.createBlankNote()
        val html = "<html>\n<h1>Offline</h1>\n<ul><li>First</li><li></li></ul>\n</html>"
        repository.saveNoteBody(id, html)
        val original = checkNotNull(noteDao.getNoteById(id))
        first.syncNow()
        assertEquals(SyncStatus.Offline, first.syncStatus.value)
        assertNull(remote)
        assertTrue(noteDao.getDirtyNotes().any { it.id == id })
        online = true
        first.syncNow()
        assertTrue(noteDao.getDirtyNotes().isEmpty())
        val second = NotesDatabaseProvider.openInMemory(ApplicationProvider.getApplicationContext<Context>())
        try {
            SyncEngine(noteDao = second.noteDao(), syncDao = second.syncDao(), vault = vault, transport = wire).syncNow()
            val received = checkNotNull(second.noteDao().getNoteById(id))
            assertEquals(original.bodyHtml, received.bodyHtml)
            assertEquals(original.updatedAt, received.updatedAt)
            assertTrue(second.noteDao().getDirtyNotes().isEmpty())
        } finally {
            second.close()
        }
    }

    @Test
    fun `connectivity errors set SyncStatus Offline and record zero sync_issues rows`() = runTest {
        val throwingTransport = object : SyncTransport {
            var errorToThrow: Throwable = IOException("Network unreachable")
            override suspend fun pullNotes(updatedAfterIso: String?): List<RemoteNoteDto> = throw errorToThrow
            override suspend fun pullAllNoteIds(): Set<String> = emptySet()
            override suspend fun fetchNoteForMerge(noteId: String): RemoteNoteDto? = throw errorToThrow
            override suspend fun insertNote(dto: RemoteNoteDto) = throw errorToThrow
            override suspend fun patchNoteConditional(
                noteId: String,
                fields: Map<String, Any?>,
                expectedUpdatedAt: String?,
            ): Boolean = throw errorToThrow
            override suspend fun patchNoteColumns(noteId: String, fields: Map<String, Any?>): Boolean = throw errorToThrow
            override suspend fun deleteNote(noteId: String) = throw errorToThrow
            override suspend fun fetchUserKey(userId: String): RemoteUserKeyDto? = throw errorToThrow
            override suspend fun insertUserKey(dto: RemoteUserKeyDto) = throw errorToThrow
        }

        val engine = SyncEngine(
            noteDao = noteDao,
            syncDao = syncDao,
            vault = vault,
            transport = throwingTransport,
        )

        // Direct IOException
        throwingTransport.errorToThrow = UnknownHostException("Unable to resolve host")
        engine.syncNow()
        assertEquals(SyncStatus.Offline, engine.syncStatus.value)
        assertTrue("Direct IOException must record 0 sync_issues", syncDao.observeIssues().first().isEmpty())

        // Wrapped SocketTimeoutException inside RuntimeException
        throwingTransport.errorToThrow = IllegalStateException(
            "Transport wrapper failed",
            SocketTimeoutException("Read timed out"),
        )
        assertTrue(SyncEngine.isConnectivityError(throwingTransport.errorToThrow))
        engine.syncNow()
        assertEquals(SyncStatus.Offline, engine.syncStatus.value)
        assertTrue("Wrapped SocketTimeoutException must record 0 sync_issues", syncDao.observeIssues().first().isEmpty())
    }

    @Test
    fun `repeated non-connectivity failure increments occurrences 1 to 4 while preserving firstOccurredAt`() = runTest {
        val timestamps = ArrayDeque(
            listOf(
                "2026-12-29T09:00:00Z",
                "2026-12-29T09:05:00Z",
                "2026-12-29T09:10:00Z",
                "2026-12-29T09:15:00Z",
            ),
        )
        val failingEngine = SyncEngine(
            noteDao = noteDao,
            syncDao = syncDao,
            vault = vault,
            transport = transport,
            nowIsoProvider = { timestamps.removeFirst() },
        )

        for (expectedCount in 1..4) {
            server.enqueue(jsonResponse("""{"message":"Internal server error $expectedCount"}""", code = 500))
            failingEngine.syncNow()

            assertTrue(failingEngine.syncStatus.value is SyncStatus.Error)
            val issue = syncDao.getIssue(SyncEngine.APP_SYNC_ISSUE_KEY)
            assertNotNull(issue)
            assertEquals(expectedCount, issue!!.occurrences)
            assertEquals("2026-12-29T09:00:00Z", issue.firstOccurredAt)
            assertTrue(issue.message.contains("500"))
        }

        val finalIssue = syncDao.getIssue(SyncEngine.APP_SYNC_ISSUE_KEY)!!
        assertEquals("2026-12-29T09:00:00Z", finalIssue.firstOccurredAt)
        assertEquals("2026-12-29T09:15:00Z", finalIssue.occurredAt)
        assertEquals(4, finalIssue.occurrences)
    }

    @Test
    fun `folder sync pushes encrypted names sorted by depth ASC pulls and decrypts and preserves decryptFailed`() = runTest {
        val folderDao = database.folderDao()
        val engineWithFolders = SyncEngine(
            noteDao = noteDao,
            syncDao = syncDao,
            vault = vault,
            transport = transport,
            database = database,
            nowIsoProvider = { "2026-12-29T10:00:00Z" },
            folderDao = folderDao,
        )
        val dataKey = vault.getOrCreateDataKey()

        // Insert child (depth 1) BEFORE parent (depth 0) locally to verify push sorts by depth ASC!
        folderDao.upsertFolder(
            com.adawoodjee.notes.data.db.FolderEntity(
                id = "folder-child",
                userId = testUserId,
                parentId = "folder-parent",
                name = "Tax Receipts 2026",
                depth = 1,
                sortOrder = 0,
                createdAt = "2026-12-29T09:01:00Z",
                updatedAt = "2026-12-29T09:01:00Z",
                dirty = true,
            ),
        )
        folderDao.upsertFolder(
            com.adawoodjee.notes.data.db.FolderEntity(
                id = "folder-parent",
                userId = testUserId,
                parentId = null,
                name = "Finance Vault",
                depth = 0,
                sortOrder = 0,
                createdAt = "2026-12-29T09:00:00Z",
                updatedAt = "2026-12-29T09:00:00Z",
                dirty = true,
            ),
        )
        // Also insert a decryptFailed dirty folder + local folder with valid plaintext to test protection
        folderDao.upsertFolder(
            com.adawoodjee.notes.data.db.FolderEntity(
                id = "folder-locked-local",
                userId = testUserId,
                parentId = null,
                name = "Keep Local Name",
                depth = 0,
                sortOrder = 5,
                createdAt = "2026-12-29T09:00:00Z",
                updatedAt = "2026-12-29T09:00:00Z",
                dirty = true,
                decryptFailed = true,
            ),
        )
        folderDao.upsertFolder(
            com.adawoodjee.notes.data.db.FolderEntity(
                id = "folder-valid-plaintext",
                userId = testUserId,
                parentId = null,
                name = "Protected Plaintext",
                depth = 0,
                sortOrder = 6,
                createdAt = "2026-12-29T09:00:00Z",
                updatedAt = "2026-12-29T09:00:00Z",
                serverUpdatedAt = "2026-12-29T09:00:00Z",
                dirty = false,
                decryptFailed = false,
            ),
        )

        val foreignKey = Keys.generateDataKey()
        val remoteGoodCipher = Envelope.encrypt("Remote Folder", dataKey)
        val remoteForeignCipher = Envelope.encrypt("Unreadable Folder", foreignKey)

        // 1. upsertFolder(folder-parent, depth 0)
        server.enqueue(jsonResponse("""[{"id":"folder-parent"}]"""))
        // 2. upsertFolder(folder-child, depth 1)
        server.enqueue(jsonResponse("""[{"id":"folder-child"}]"""))
        // 3. pullFolders -> returns 1 decryptable folder + 1 foreign-key folder targeting folder-valid-plaintext
        server.enqueue(
            jsonResponse(
                """
                [
                  {
                    "id": "folder-remote-1",
                    "user_id": "$testUserId",
                    "parent_id": null,
                    "name": "$remoteGoodCipher",
                    "kind": "user",
                    "depth": 0,
                    "sort_order": 1,
                    "include_in_notes": false,
                    "group_by_date": true,
                    "is_enabled": true,
                    "created_at": "2026-12-29T09:30:00Z",
                    "updated_at": "2026-12-29T09:30:00Z"
                  },
                  {
                    "id": "folder-valid-plaintext",
                    "user_id": "$testUserId",
                    "parent_id": null,
                    "name": "$remoteForeignCipher",
                    "kind": "user",
                    "depth": 0,
                    "sort_order": 6,
                    "include_in_notes": true,
                    "group_by_date": false,
                    "is_enabled": true,
                    "created_at": "2026-12-29T09:00:00Z",
                    "updated_at": "2026-12-29T09:45:00Z"
                  }
                ]
                """.trimIndent(),
            ),
        )
        // 4. pullAllFolderIds
        server.enqueue(
            jsonResponse(
                """[{"id":"folder-parent"},{"id":"folder-child"},{"id":"folder-remote-1"},{"id":"folder-valid-plaintext"},{"id":"folder-locked-local"}]""",
            ),
        )
        // 5. pullNotes -> []
        server.enqueue(jsonResponse("[]"))
        // 6. pullAllNoteIds -> []
        server.enqueue(jsonResponse("[]"))

        engineWithFolders.syncNow()

        // Verify parent (depth 0) was pushed BEFORE child (depth 1), and neither leaked plaintext!
        val pushReq1 = server.takeRequest()
        val pushReq2 = server.takeRequest()
        assertEquals("POST", pushReq1.method)
        assertEquals("/rest/v1/folders", pushReq1.requestUrl!!.encodedPath)
        val push1Body = pushReq1.body.readUtf8()
        val push2Body = pushReq2.body.readUtf8()
        assertFalse(push1Body.contains("Finance Vault"))
        assertFalse(push2Body.contains("Tax Receipts 2026"))

        val push1Json = Json.parseToJsonElement(push1Body).jsonObject
        val push2Json = Json.parseToJsonElement(push2Body).jsonObject
        assertEquals("folder-parent", push1Json["id"]!!.jsonPrimitive.content)
        assertEquals("folder-child", push2Json["id"]!!.jsonPrimitive.content)
        assertEquals("Finance Vault", Envelope.decrypt(push1Json["name"]!!.jsonPrimitive.content, dataKey))
        assertEquals("Tax Receipts 2026", Envelope.decrypt(push2Json["name"]!!.jsonPrimitive.content, dataKey))

        // Local pushed folders are now clean
        assertFalse(folderDao.getFolderById("folder-parent")!!.dirty)
        assertFalse(folderDao.getFolderById("folder-child")!!.dirty)

        // Pulled remote folder decrypted cleanly
        val pulledFolder = folderDao.getFolderById("folder-remote-1")!!
        assertEquals("Remote Folder", pulledFolder.name)
        assertFalse(pulledFolder.includeInNotes)
        assertTrue(pulledFolder.groupByDate)
        assertFalse(pulledFolder.decryptFailed)

        // Protected valid plaintext was NOT clobbered when foreign key failed to decrypt, and marked decryptFailed = true
        val protectedLocal = folderDao.getFolderById("folder-valid-plaintext")!!
        assertTrue(protectedLocal.decryptFailed)
        assertEquals("Protected Plaintext", protectedLocal.name)
    }

    @Test
    fun `remote hard-deleted folder removes clean local folder and clears folder_id on local notes`() = runTest {
        val folderDao = database.folderDao()
        val engineWithFolders = SyncEngine(
            noteDao = noteDao,
            syncDao = syncDao,
            vault = vault,
            transport = transport,
            database = database,
            folderDao = folderDao,
        )

        // Clean synced folder that vanished on server
        folderDao.upsertFolder(
            com.adawoodjee.notes.data.db.FolderEntity(
                id = "vanished-folder",
                userId = testUserId,
                parentId = null,
                name = "Deleted On Tablet",
                createdAt = "2026-12-29T08:00:00Z",
                updatedAt = "2026-12-29T08:00:00Z",
                serverUpdatedAt = "2026-12-29T08:00:00Z",
                dirty = false,
            ),
        )
        // Unowned local folder (must NOT be removed)
        folderDao.upsertFolder(
            com.adawoodjee.notes.data.db.FolderEntity(
                id = "unowned-folder",
                userId = null,
                parentId = null,
                name = "Offline Folder",
                createdAt = "2026-12-29T08:00:00Z",
                updatedAt = "2026-12-29T08:00:00Z",
                dirty = true,
            ),
        )
        // Local clean note referencing vanished-folder
        noteDao.upsertNote(
            makeNote(
                id = "note-in-vanished-folder",
                userId = testUserId,
                dirtyColumns = "",
                syncState = SyncState.CLEAN,
                serverUpdatedAt = "2026-12-29T08:00:00Z",
            ).copy(folderId = "vanished-folder"),
        )

        // pullFolders -> []
        server.enqueue(jsonResponse("[]"))
        // pullAllFolderIds -> [] (vanished-folder is gone!)
        server.enqueue(jsonResponse("[]"))
        // pullNotes -> []
        server.enqueue(jsonResponse("[]"))
        // pullAllNoteIds -> [{"id": "note-in-vanished-folder"}]
        server.enqueue(jsonResponse("""[{"id":"note-in-vanished-folder"}]"""))

        engineWithFolders.syncNow()

        assertNull("Clean vanished folder must be deleted locally", folderDao.getFolderById("vanished-folder"))
        assertNotNull("Unowned folder must be preserved", folderDao.getFolderById("unowned-folder"))
        val unfiledNote = noteDao.getNoteById("note-in-vanished-folder")
        assertNotNull(unfiledNote)
        assertNull("Note whose folder vanished remotely must have folderId cleared to null", unfiledNote!!.folderId)
    }

    @Test
    fun `purgeExpiredTrash deletes trashed notes older than 30 days locally and remotely while keeping recent and locked notes`() = runTest {
        val nowEngine = SyncEngine(
            noteDao = noteDao,
            syncDao = syncDao,
            vault = vault,
            transport = transport,
            database = database,
            nowIsoProvider = { "2026-12-29T12:00:00Z" },
        )

        // 1. Trashed 35 days ago -> MUST BE PURGED locally & remotely
        noteDao.upsertNote(
            makeNote(
                id = "trashed-35d-ago",
                userId = testUserId,
                dirtyColumns = "",
                syncState = SyncState.CLEAN,
                serverUpdatedAt = "2026-11-24T00:00:00Z",
            ).copy(
                isTrashed = true,
                trashedAt = "2026-11-24T00:00:00Z",
            ),
        )
        // 2. Trashed 10 days ago -> MUST BE KEPT
        noteDao.upsertNote(
            makeNote(
                id = "trashed-10d-ago",
                userId = testUserId,
                dirtyColumns = "",
                syncState = SyncState.CLEAN,
                serverUpdatedAt = "2026-12-19T00:00:00Z",
            ).copy(
                isTrashed = true,
                trashedAt = "2026-12-19T00:00:00Z",
            ),
        )
        // 3. Trashed 60 days ago BUT decryptFailed = true -> MUST NEVER BE PURGED
        noteDao.upsertNote(
            makeNote(
                id = "trashed-locked",
                userId = testUserId,
                dirtyColumns = "",
                syncState = SyncState.DECRYPT_FAILED,
                serverUpdatedAt = "2026-10-15T00:00:00Z",
            ).copy(
                isTrashed = true,
                trashedAt = "2026-10-15T00:00:00Z",
                decryptFailed = true,
            ),
        )

        server.enqueue(MockResponse().setResponseCode(204))
        nowEngine.purgeExpiredTrash(retentionDays = 30L)

        assertNull(noteDao.getNoteById("trashed-35d-ago"))
        assertNotNull(noteDao.getNoteById("trashed-10d-ago"))
        assertNotNull(noteDao.getNoteById("trashed-locked"))

        val deleteReq = server.takeRequest()
        assertEquals("DELETE", deleteReq.method)
        assertEquals("/rest/v1/notes", deleteReq.requestUrl!!.encodedPath)
        assertEquals("eq.trashed-35d-ago", deleteReq.requestUrl!!.queryParameter("id"))
    }

    @Test
    fun `user_settings LWW sync pushes newer dirty local settings and refuses to clobber newer remote settings`() = runTest {
        val settingDao = database.userSettingDao()
        val engine13 = SyncEngine(
            noteDao = noteDao,
            syncDao = syncDao,
            vault = vault,
            transport = transport,
            database = database,
            nowIsoProvider = { "2026-12-30T10:00:00Z" },
            userSettingDao = settingDao,
        )

        // 1. Dirty local setting NEWER than remote (09:30Z > 09:00Z) -> must survive pull and push to server!
        settingDao.upsert(
            com.adawoodjee.notes.data.db.UserSettingEntity(
                id = com.adawoodjee.notes.core.settings.settingRowId(testUserId, "appearance.v1"),
                userId = testUserId,
                key = "appearance.v1",
                value = "\"dark\"",
                updatedAt = "2026-12-30T09:30:00Z",
                dirty = true,
            ),
        )
        // 2. Dirty local setting OLDER than remote (08:00Z < 09:15Z) -> remote wins LWW; must NOT push stale local!
        settingDao.upsert(
            com.adawoodjee.notes.data.db.UserSettingEntity(
                id = com.adawoodjee.notes.core.settings.settingRowId(testUserId, "writing.v1"),
                userId = testUserId,
                key = "writing.v1",
                value = """{"blockSpacing":false}""",
                updatedAt = "2026-12-30T08:00:00Z",
                dirty = true,
            ),
        )

        val appearanceId = com.adawoodjee.notes.core.settings.settingRowId(testUserId, "appearance.v1")
        val writingId = com.adawoodjee.notes.core.settings.settingRowId(testUserId, "writing.v1")
        val lockId = com.adawoodjee.notes.core.settings.settingRowId(testUserId, "lock.v1")

        // pullNotes -> []
        server.enqueue(jsonResponse("[]"))
        // pullAllNoteIds -> []
        server.enqueue(jsonResponse("[]"))
        // pullUserSettings -> older appearance (09:00Z), newer writing (09:15Z), brand-new lock (09:20Z)
        server.enqueue(
            jsonResponse(
                """
                [
                  {
                    "id": "$appearanceId",
                    "user_id": "$testUserId",
                    "key": "appearance.v1",
                    "value": "\"light\"",
                    "updated_at": "2026-12-30T09:00:00Z"
                  },
                  {
                    "id": "$writingId",
                    "user_id": "$testUserId",
                    "key": "writing.v1",
                    "value": "{\"blockSpacing\":true}",
                    "updated_at": "2026-12-30T09:15:00Z"
                  },
                  {
                    "id": "$lockId",
                    "user_id": "$testUserId",
                    "key": "lock.v1",
                    "value": "{\"enabled\":true,\"afterMs\":60000}",
                    "updated_at": "2026-12-30T09:20:00Z"
                  }
                ]
                """.trimIndent(),
            ),
        )
        // upsertUserSetting -> ONLY appearance.v1 should be pushed!
        server.enqueue(jsonResponse("""[{"id":"$appearanceId"}]"""))

        engine13.syncNow()

        server.takeRequest() // pullNotes
        server.takeRequest() // pullAllNoteIds
        server.takeRequest() // pullUserSettings
        val pushSettingReq = server.takeRequest()
        assertEquals("POST", pushSettingReq.method)
        assertEquals("/rest/v1/user_settings", pushSettingReq.requestUrl!!.encodedPath)
        val pushedSetting = Json.decodeFromString<RemoteUserSettingDto>(pushSettingReq.body.readUtf8())
        assertEquals("appearance.v1", pushedSetting.key)
        assertEquals("\"dark\"", pushedSetting.value)

        // Verify reconciled local state
        val localAppearance = settingDao.getSetting(testUserId, "appearance.v1")!!
        assertEquals("\"dark\"", localAppearance.value)
        assertFalse(localAppearance.dirty)

        val localWriting = settingDao.getSetting(testUserId, "writing.v1")!!
        assertEquals("""{"blockSpacing":true}""", localWriting.value)
        assertEquals("2026-12-30T09:15:00Z", localWriting.updatedAt)
        assertFalse(localWriting.dirty)

        val localLock = settingDao.getSetting(testUserId, "lock.v1")!!
        assertEquals("""{"enabled":true,"afterMs":60000}""", localLock.value)
        assertFalse(localLock.dirty)
    }

    @Test
    fun `pending account deletion suspends syncNow and resumes only when remote pending row is cleared`() = runTest {
        val settingDao = database.userSettingDao()
        val deletionDao = database.accountDeletionDao()
        val engine13 = SyncEngine(
            noteDao = noteDao,
            syncDao = syncDao,
            vault = vault,
            transport = transport,
            database = database,
            folderDao = database.folderDao(),
            userSettingDao = settingDao,
            accountDeletionDao = deletionDao,
        )

        // Create a dirty local note and dirty setting that WOULD push if sync were not suspended
        noteDao.upsertNote(
            makeNote(
                id = "suspended-dirty-note",
                userId = testUserId,
                dirtyColumns = DirtyColumns.WILDCARD,
                syncState = SyncState.DIRTY,
                serverUpdatedAt = null,
            ),
        )
        settingDao.upsert(
            com.adawoodjee.notes.data.db.UserSettingEntity(
                id = com.adawoodjee.notes.core.settings.settingRowId(testUserId, "appearance.v1"),
                userId = testUserId,
                key = "appearance.v1",
                value = "\"dark\"",
                updatedAt = "2026-12-30T09:00:00Z",
                dirty = true,
            ),
        )

        // 1. Remote returns a pending account_deletions row -> syncNow MUST store it locally and skip ALL push/pull!
        server.enqueue(
            jsonResponse(
                """
                [{
                  "user_id": "$testUserId",
                  "requested_at": "2026-12-30T08:00:00Z",
                  "purge_after": "2027-01-29T08:00:00Z"
                }]
                """.trimIndent(),
            ),
        )
        val countBefore = server.requestCount
        engine13.syncNow()
        assertEquals("Only fetchAccountDeletion (1 GET) must run when pending!", 1, server.requestCount - countBefore)
        server.takeRequest()

        val storedPending = deletionDao.getPendingDeletion(testUserId)
        assertNotNull(storedPending)
        assertEquals("2027-01-29T08:00:00Z", storedPending!!.purgeAfter)
        assertEquals(SyncState.DIRTY, noteDao.getNoteById("suspended-dirty-note")!!.syncState)

        // 2. Remote returns explicit [] (cancelled on another device) -> local pending row cleared and sync resumes!
        server.enqueue(jsonResponse("[]")) // fetchAccountDeletion -> null
        server.enqueue(jsonResponse("[]")) // fetchNoteForMerge
        server.enqueue(jsonResponse("""[{"id":"suspended-dirty-note"}]""")) // insertNote
        server.enqueue(jsonResponse("[]")) // pullFolders
        server.enqueue(jsonResponse("[]")) // pullAllFolderIds
        server.enqueue(jsonResponse("[]")) // pullNotes
        server.enqueue(jsonResponse("""[{"id":"suspended-dirty-note"}]""")) // pullAllNoteIds
        server.enqueue(jsonResponse("[]")) // pullUserSettings
        server.enqueue(jsonResponse("""[{"id":"setting-1"}]""")) // upsertUserSetting

        engine13.syncNow()

        assertNull("Local pending deletion must be cleared once server returns []", deletionDao.getPendingDeletion(testUserId))
        assertEquals(SyncState.CLEAN, noteDao.getNoteById("suspended-dirty-note")!!.syncState)
        assertFalse(settingDao.getSetting(testUserId, "appearance.v1")!!.dirty)
    }

    @Test
    fun `rotateRecoveryCode keeps identical dataKey and key_fingerprint while issuing new valid 12-word wrap`() = runTest {
        val originalDataKey = vault.getOrCreateDataKey()
        val originalFingerprint = Keys.keyFingerprint(originalDataKey)

        server.enqueue(MockResponse().setResponseCode(204))
        val rotateRes = syncEngine.rotateRecoveryCode()
        assertTrue(rotateRes.isSuccess)
        val newCode = rotateRes.getOrThrow()
        assertTrue(Keys.isWellFormedRecoveryCode(newCode, RecoveryFormat.WORDS12))

        // Local dataKey in vault MUST be byte-for-byte identical!
        assertArrayEquals(originalDataKey, vault.getOrCreateDataKey())

        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/rest/v1/rpc/replace_recovery_wrap", req.requestUrl!!.encodedPath)
        val body = Json.parseToJsonElement(req.body.readUtf8()).jsonObject
        assertEquals(originalFingerprint, body["fingerprint"]!!.jsonPrimitive.content)

        val unwrapped = Keys.unwrapDataKeyWithRecoveryCode(
            wrapped = body["wrapped"]!!.jsonPrimitive.content,
            code = newCode,
            saltB64 = body["salt"]!!.jsonPrimitive.content,
            format = RecoveryFormat.WORDS12,
        )
        assertArrayEquals("New recovery code must unwrap the exact same dataKey", originalDataKey, unwrapped)
    }

    @Test
    fun `checkAccountDeletionState returns UNKNOWN on offline or ambiguous 401 and PURGED only on explicit tombstone`() = runTest {
        val deletionDao = database.accountDeletionDao()
        val engine13 = SyncEngine(
            noteDao = noteDao,
            syncDao = syncDao,
            vault = vault,
            transport = transport,
            database = database,
            accountDeletionDao = deletionDao,
        )

        // 1. status -> 200 with pending -> PENDING
        server.enqueue(
            jsonResponse("""{"pending":{"requestedAt":"2026-12-30T01:00:00Z","purgeAfter":"2027-01-29T01:00:00Z"}}"""),
        )
        assertEquals(AccountDeletionStatus.PENDING, engine13.checkAccountDeletionState())
        assertNotNull(deletionDao.getPendingDeletion(testUserId))
        server.takeRequest()

        // 2. status -> 200 with pending: null -> CANCELLED (and clears local row)
        server.enqueue(jsonResponse("""{"pending":null}"""))
        assertEquals(AccountDeletionStatus.CANCELLED, engine13.checkAccountDeletionState())
        assertNull(deletionDao.getPendingDeletion(testUserId))
        server.takeRequest()

        // 3. status -> 500 -> UNKNOWN
        server.enqueue(jsonResponse("""{"error":"db down"}""", code = 500))
        assertEquals(AccountDeletionStatus.UNKNOWN, engine13.checkAccountDeletionState())
        server.takeRequest()

        // 4. status -> 401, followed by was-purged -> {"purged": false} (revoked session on LIVE account!) -> UNKNOWN
        server.enqueue(jsonResponse("""{"error":"not signed in"}""", code = 401))
        server.enqueue(jsonResponse("""{"purged":false}"""))
        assertEquals(
            "Revoked token with purged=false must NEVER return PURGED",
            AccountDeletionStatus.UNKNOWN,
            engine13.checkAccountDeletionState(),
        )
        server.takeRequest()
        server.takeRequest()

        // 5. status -> 401, followed by was-purged -> 500 -> UNKNOWN
        server.enqueue(jsonResponse("""{"error":"not signed in"}""", code = 401))
        server.enqueue(jsonResponse("""{"error":"boom"}""", code = 500))
        assertEquals(AccountDeletionStatus.UNKNOWN, engine13.checkAccountDeletionState())
        server.takeRequest()
        server.takeRequest()

        // 6. status -> 401, followed by was-purged -> {"purged": true} -> PURGED!
        server.enqueue(jsonResponse("""{"error":"not signed in"}""", code = 401))
        server.enqueue(jsonResponse("""{"purged":true}"""))
        assertEquals(AccountDeletionStatus.PURGED, engine13.checkAccountDeletionState())
        server.takeRequest()
        server.takeRequest()

        // 7. Signed out (session == null) with rememberedUserId and offline -> UNKNOWN (never PURGED!)
        vault.clearSessionAndAccountKey()
        server.shutdown()
        assertEquals(
            "Offline device must NEVER mistake network error for PURGED",
            AccountDeletionStatus.UNKNOWN,
            engine13.checkAccountDeletionState(rememberedUserId = testUserId),
        )
    }

    @Test
    fun `clearAllLocalTables and wipeLocalDataOnSignOut wipe all eight Room tables and clear vault session`() = runTest {
        val folderDao = database.folderDao()
        val undoDao = database.undoHistoryDao()
        val settingDao = database.userSettingDao()
        val deletionDao = database.accountDeletionDao()

        val engine13 = SyncEngine(
            noteDao = noteDao,
            syncDao = syncDao,
            vault = vault,
            transport = transport,
            database = database,
            folderDao = folderDao,
            userSettingDao = settingDao,
            accountDeletionDao = deletionDao,
        )
        val repo13 = NoteRepository(
            noteDao = noteDao,
            syncDao = syncDao,
            vault = vault,
            syncEngine = engine13,
            folderDao = folderDao,
            undoHistoryDao = undoDao,
            userSettingDao = settingDao,
            accountDeletionDao = deletionDao,
        )

        val folderId = repo13.createFolder(null, "Work")!!
        val noteId = repo13.createBlankNote()
        repo13.moveNotesToFolder(listOf(noteId), folderId)
        syncDao.setSyncBase(NoteSyncBaseEntity(noteId = noteId, bodyHtml = "<html><h1>x</h1></html>", updatedAt = "2026-12-30T00:00:00Z"))
        syncDao.upsertIssue(com.adawoodjee.notes.data.db.SyncIssueEntity(key = "app:sync", noteId = null, message = "err", occurredAt = "2026-12-30T00:00:00Z"))
        syncDao.setMeta(com.adawoodjee.notes.data.db.SyncMetaEntity(key = SyncEngine.META_LAST_PULL_CURSOR, value = "2026-12-30T00:00:00Z"))
        repo13.saveUndoHistory(noteId, """{"entries":[]}""")
        repo13.saveSyncedSetting(testUserId, "appearance.v1", "\"dark\"")
        deletionDao.upsert(
            com.adawoodjee.notes.data.db.AccountDeletionEntity(
                userId = testUserId,
                requestedAt = "2026-12-30T00:00:00Z",
                purgeAfter = "2027-01-29T00:00:00Z",
            ),
        )

        repo13.wipeLocalDataOnSignOut()

        assertNull(vault.getSession())
        assertFalse(vault.hasAdoptedAccountKey())
        assertTrue(noteDao.getAllNotes().isEmpty())
        assertTrue(folderDao.getAllFolders().isEmpty())
        assertNull(syncDao.getSyncBase(noteId))
        assertTrue(syncDao.observeIssues().first().isEmpty())
        assertNull(syncDao.getMeta(SyncEngine.META_LAST_PULL_CURSOR))
        assertNull(repo13.loadUndoHistory(noteId))
        assertTrue(repo13.getUserSettings(testUserId).isEmpty())
        assertNull(repo13.getPendingDeletion(testUserId))
    }

    private fun jsonResponse(body: String, code: Int = 200): MockResponse =
        MockResponse()
            .setResponseCode(code)
            .addHeader("Content-Type", "application/json")
            .setBody(body)

    private fun makeNote(
        id: String,
        userId: String?,
        dirtyColumns: String,
        syncState: String,
        serverUpdatedAt: String?,
    ): NoteEntity = NoteEntity(
        id = id,
        userId = userId,
        title = "Note $id",
        snippet = "Body $id",
        bodyHtml = "<html>\n<h1>Note $id</h1>\n<p>Body $id</p>\n</html>",
        bodyPlain = "Note $id\n\nBody $id",
        folderId = null,
        isPinned = false,
        isTrashed = false,
        trashedAt = null,
        isHiddenFromApi = false,
        createdAt = "2026-12-29T08:00:00Z",
        updatedAt = "2026-12-29T08:00:00Z",
        serverUpdatedAt = serverUpdatedAt,
        dirtyColumns = dirtyColumns,
        syncState = syncState,
        decryptFailed = false,
    )
}
