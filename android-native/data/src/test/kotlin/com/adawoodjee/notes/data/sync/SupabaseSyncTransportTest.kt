package com.adawoodjee.notes.data.sync

import com.adawoodjee.notes.data.security.AuthSession
import com.adawoodjee.notes.data.security.InMemoryVault
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SupabaseSyncTransportTest {
    private lateinit var server: MockWebServer
    private lateinit var vault: InMemoryVault
    private lateinit var authClient: SupabaseAuthClient
    private lateinit var transport: SupabaseSyncTransport
    private var nowEpochSec: Long = 1_700_000_000L

    private val anonKey = "test-anon-key-123"

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        vault = InMemoryVault()
        val baseUrl = server.url("/").toString()
        authClient = SupabaseAuthClient(
            baseUrl = baseUrl,
            anonKey = anonKey,
            clockEpochSec = { nowEpochSec },
        )
        transport = SupabaseSyncTransport(
            baseUrl = baseUrl,
            anonKey = anonKey,
            vault = vault,
            authClient = authClient,
            clockEpochSec = { nowEpochSec },
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `patchNoteConditional sends exact headers encoded timestamp query and detects CAS conflict on empty array`() = runTest {
        vault.setSession(
            AuthSession(
                accessToken = "jwt-token-1",
                refreshToken = "refresh-1",
                expiresAtEpochSec = nowEpochSec + 3600L,
                userId = "user-abc",
                email = "alice@example.com",
            ),
        )

        // 1. Conflict response: PostgREST returns [] when updated_at doesn't match
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .addHeader("Content-Type", "application/json")
                .setBody("[]"),
        )
        val expectedIsoWithPlus = "2026-12-29T08:30:00.123+00:00"
        val firstAttempt = transport.patchNoteConditional(
            noteId = "note-123",
            fields = mapOf(
                "body" to "enc:v1:nonce:cipher",
                "title" to "enc:v1:nonce2:cipher2",
                "updated_at" to "2026-12-29T08:31:00Z",
            ),
            expectedUpdatedAt = expectedIsoWithPlus,
        )
        assertFalse("Empty representation [] must signal CAS conflict (false)", firstAttempt)

        val req1 = server.takeRequest()
        assertEquals("PATCH", req1.method)
        assertEquals(anonKey, req1.getHeader("apikey"))
        assertEquals("Bearer jwt-token-1", req1.getHeader("Authorization"))
        assertEquals("return=representation", req1.getHeader("Prefer"))
        assertEquals("/rest/v1/notes", req1.requestUrl!!.encodedPath)
        assertEquals("eq.note-123", req1.requestUrl!!.queryParameter("id"))
        assertEquals("eq.$expectedIsoWithPlus", req1.requestUrl!!.queryParameter("updated_at"))
        assertTrue(
            "Raw query string must percent-encode '+' as '%2B' so PostgREST does not parse it as space",
            req1.path!!.contains("%2B00%3A00") || req1.path!!.contains("%2B00:00"),
        )
        val bodyJson = Json.parseToJsonElement(req1.body.readUtf8()).jsonObject
        assertEquals("enc:v1:nonce:cipher", bodyJson["body"]!!.jsonPrimitive.content)
        assertEquals("enc:v1:nonce2:cipher2", bodyJson["title"]!!.jsonPrimitive.content)

        // 2. Success response with expectedUpdatedAt = null -> updated_at=is.null
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .addHeader("Content-Type", "application/json")
                .setBody("""[{"id":"note-123"}]"""),
        )
        val secondAttempt = transport.patchNoteConditional(
            noteId = "note-123",
            fields = mapOf("is_pinned" to true, "updated_at" to "2026-12-29T08:32:00Z"),
            expectedUpdatedAt = null,
        )
        assertTrue(secondAttempt)
        val req2 = server.takeRequest()
        assertEquals("is.null", req2.requestUrl!!.queryParameter("updated_at"))
        val bodyJson2 = Json.parseToJsonElement(req2.body.readUtf8()).jsonObject
        assertTrue(bodyJson2["is_pinned"]!!.jsonPrimitive.boolean)
    }

    @Test
    fun `transport refreshes expiring token before executing PostgREST request`() = runTest {
        // Expires in 30s (<= 60s margin) -> must refresh first!
        vault.setSession(
            AuthSession(
                accessToken = "stale-jwt",
                refreshToken = "valid-refresh-token",
                expiresAtEpochSec = nowEpochSec + 30L,
                userId = "user-abc",
                email = "alice@example.com",
            ),
        )

        // First call: POST /auth/v1/token?grant_type=refresh_token
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "access_token": "fresh-jwt-999",
                      "refresh_token": "fresh-refresh-999",
                      "expires_in": 3600,
                      "user": { "id": "user-abc", "email": "alice@example.com" }
                    }
                    """.trimIndent(),
                ),
        )
        // Second call: GET /rest/v1/notes
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .addHeader("Content-Type", "application/json")
                .setBody("[]"),
        )

        val pulled = transport.pullNotes(sinceUpdatedAt = "2026-12-29T00:00:00+00:00")
        assertTrue(pulled.isEmpty())

        val refreshReq = server.takeRequest()
        assertEquals("POST", refreshReq.method)
        assertEquals("/auth/v1/token", refreshReq.requestUrl!!.encodedPath)
        assertEquals("refresh_token", refreshReq.requestUrl!!.queryParameter("grant_type"))
        val refreshJson = Json.parseToJsonElement(refreshReq.body.readUtf8()).jsonObject
        assertEquals("valid-refresh-token", refreshJson["refresh_token"]!!.jsonPrimitive.content)

        val pullReq = server.takeRequest()
        assertEquals("GET", pullReq.method)
        assertEquals("/rest/v1/notes", pullReq.requestUrl!!.encodedPath)
        assertEquals("Bearer fresh-jwt-999", pullReq.getHeader("Authorization"))
        assertEquals("gt.2026-12-29T00:00:00+00:00", pullReq.requestUrl!!.queryParameter("updated_at"))

        val updatedSession = vault.getSession()
        assertNotNull(updatedSession)
        assertEquals("fresh-jwt-999", updatedSession!!.accessToken)
        assertEquals("fresh-refresh-999", updatedSession.refreshToken)
        assertEquals(nowEpochSec + 3600L, updatedSession.expiresAtEpochSec)
    }

    @Test
    fun `SupabaseAuthClient handles OTP verify password and deep link fragment parsing`() = runTest {
        // 1. sendEmailOtp
        server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))
        authClient.sendEmailOtp(email = "bob@example.com", redirectTo = "notes://auth-callback")
        val otpReq = server.takeRequest()
        assertEquals("POST", otpReq.method)
        assertEquals("/auth/v1/otp", otpReq.requestUrl!!.encodedPath)
        assertEquals("notes://auth-callback", otpReq.requestUrl!!.queryParameter("redirect_to"))
        assertEquals(anonKey, otpReq.getHeader("apikey"))
        val otpBody = Json.parseToJsonElement(otpReq.body.readUtf8()).jsonObject
        assertEquals("bob@example.com", otpBody["email"]!!.jsonPrimitive.content)

        // 2. verifyEmailOtp
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "access_token": "otp-jwt",
                      "refresh_token": "otp-refresh",
                      "expires_at": 1700007200,
                      "user": { "id": "user-bob", "email": "bob@example.com" }
                    }
                    """.trimIndent(),
                ),
        )
        val otpSession = authClient.verifyEmailOtp(email = "bob@example.com", token = "123456")
        assertEquals("otp-jwt", otpSession.accessToken)
        assertEquals("otp-refresh", otpSession.refreshToken)
        assertEquals(1_700_007_200L, otpSession.expiresAtEpochSec)
        assertEquals("user-bob", otpSession.userId)
        assertEquals("bob@example.com", otpSession.email)

        val verifyReq = server.takeRequest()
        assertEquals("POST", verifyReq.method)
        assertEquals("/auth/v1/verify", verifyReq.requestUrl!!.encodedPath)
        val verifyBody = Json.parseToJsonElement(verifyReq.body.readUtf8()).jsonObject
        assertEquals("email", verifyBody["type"]!!.jsonPrimitive.content)
        assertEquals("bob@example.com", verifyBody["email"]!!.jsonPrimitive.content)
        assertEquals("123456", verifyBody["token"]!!.jsonPrimitive.content)

        // 3. signInWithPassword
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "access_token": "pw-jwt",
                      "refresh_token": "pw-refresh",
                      "expires_in": 1800,
                      "user": { "id": "user-bob", "email": "bob@example.com" }
                    }
                    """.trimIndent(),
                ),
        )
        val pwSession = authClient.signInWithPassword(email = "bob@example.com", password = "secret-password")
        assertEquals("pw-jwt", pwSession.accessToken)
        assertEquals(nowEpochSec + 1800L, pwSession.expiresAtEpochSec)
        val pwReq = server.takeRequest()
        assertEquals("/auth/v1/token", pwReq.requestUrl!!.encodedPath)
        assertEquals("password", pwReq.requestUrl!!.queryParameter("grant_type"))

        // 4. parseSessionFromDeepLink
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"id":"user-link","email":"link@example.com"}"""),
        )
        val deepLinkSession = authClient.parseSessionFromDeepLink(
            "notes://#access_token=dl-access&refresh_token=dl-refresh&expires_in=3600&type=magiclink",
        )
        assertNotNull(deepLinkSession)
        assertEquals("dl-access", deepLinkSession!!.accessToken)
        assertEquals("dl-refresh", deepLinkSession.refreshToken)
        assertEquals(nowEpochSec + 3600L, deepLinkSession.expiresAtEpochSec)
        assertEquals("user-link", deepLinkSession.userId)
        assertEquals("link@example.com", deepLinkSession.email)

        val userReq = server.takeRequest()
        assertEquals("GET", userReq.method)
        assertEquals("/auth/v1/user", userReq.requestUrl!!.encodedPath)
        assertEquals("Bearer dl-access", userReq.getHeader("Authorization"))

        // Non-auth deep link returns null without making any network call
        assertNull(authClient.parseSessionFromDeepLink("notes://note/123"))
        assertNull(authClient.parseSessionFromDeepLink("notes://#error=access_denied&error_code=otp_expired"))
    }

    @Test
    fun `folder pull upsert and delete endpoints use PostgREST headers explicit nulls and encoded timestamps`() = runTest {
        vault.setSession(
            AuthSession(
                accessToken = "jwt-folder-1",
                refreshToken = "refresh-folder-1",
                expiresAtEpochSec = nowEpochSec + 3600L,
                userId = "user-abc",
                email = "alice@example.com",
            ),
        )

        // 1. upsertFolder -> POST /rest/v1/folders?on_conflict=id with merge-duplicates + explicit parent_id: null
        server.enqueue(
            MockResponse()
                .setResponseCode(201)
                .addHeader("Content-Type", "application/json")
                .setBody("""[{"id":"folder-1"}]"""),
        )
        val folderDto = RemoteFolderDto(
            id = "folder-1",
            user_id = "user-abc",
            parent_id = null,
            name = "enc:v1:nonce:cipher",
            kind = "user",
            depth = 0,
            sort_order = 2,
            include_in_notes = true,
            group_by_date = true,
            is_enabled = true,
            created_at = "2026-12-29T08:00:00Z",
            updated_at = "2026-12-29T08:05:00Z",
        )
        transport.upsertFolder(folderDto)

        val upsertReq = server.takeRequest()
        assertEquals("POST", upsertReq.method)
        assertEquals("/rest/v1/folders", upsertReq.requestUrl!!.encodedPath)
        assertEquals("id", upsertReq.requestUrl!!.queryParameter("on_conflict"))
        assertEquals(
            "resolution=merge-duplicates,return=representation",
            upsertReq.getHeader("Prefer"),
        )
        val upsertBodyText = upsertReq.body.readUtf8()
        assertTrue("parent_id must be serialized explicitly as null", upsertBodyText.contains("\"parent_id\":null"))
        val upsertJson = Json.parseToJsonElement(upsertBodyText).jsonObject
        assertEquals("enc:v1:nonce:cipher", upsertJson["name"]!!.jsonPrimitive.content)

        // 2. pullFolders -> GET /rest/v1/folders with encoded +00:00 cursor
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    [{
                      "id": "folder-1",
                      "user_id": "user-abc",
                      "parent_id": null,
                      "name": "enc:v1:nonce:cipher",
                      "kind": "user",
                      "depth": 0,
                      "sort_order": 2,
                      "include_in_notes": true,
                      "group_by_date": true,
                      "is_enabled": true,
                      "created_at": "2026-12-29T08:00:00Z",
                      "updated_at": "2026-12-29T08:05:00Z"
                    }]
                    """.trimIndent(),
                ),
        )
        val pulled = transport.pullFolders("2026-12-29T08:00:00+00:00")
        assertEquals(1, pulled.size)
        assertEquals("folder-1", pulled[0].id)
        assertTrue(pulled[0].group_by_date)

        val pullReq = server.takeRequest()
        assertEquals("GET", pullReq.method)
        assertEquals("/rest/v1/folders", pullReq.requestUrl!!.encodedPath)
        assertEquals("gt.2026-12-29T08:00:00+00:00", pullReq.requestUrl!!.queryParameter("updated_at"))
        assertTrue(
            pullReq.path!!.contains("%2B00%3A00") || pullReq.path!!.contains("%2B00:00"),
        )

        // 3. pullAllFolderIds -> GET /rest/v1/folders?select=id
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .addHeader("Content-Type", "application/json")
                .setBody("""[{"id":"folder-1"},{"id":"folder-2"}]"""),
        )
        assertEquals(setOf("folder-1", "folder-2"), transport.pullAllFolderIds())
        val idsReq = server.takeRequest()
        assertEquals("GET", idsReq.method)
        assertEquals("/rest/v1/folders", idsReq.requestUrl!!.encodedPath)
        assertEquals("id", idsReq.requestUrl!!.queryParameter("select"))

        // 4. deleteFolder -> DELETE /rest/v1/folders?id=eq.folder-1
        server.enqueue(MockResponse().setResponseCode(204))
        transport.deleteFolder("folder-1")
        val delReq = server.takeRequest()
        assertEquals("DELETE", delReq.method)
        assertEquals("/rest/v1/folders", delReq.requestUrl!!.encodedPath)
        assertEquals("eq.folder-1", delReq.requestUrl!!.queryParameter("id"))
    }
}
