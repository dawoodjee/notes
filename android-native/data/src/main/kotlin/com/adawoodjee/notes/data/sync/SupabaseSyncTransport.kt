package com.adawoodjee.notes.data.sync

import com.adawoodjee.notes.data.security.Vault
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Direct PostgREST [SyncTransport] implementation for Phase 0.
 *
 * Uses `Prefer: return=representation` on `POST`/`PATCH` so an empty JSON array `[]`
 * reliably detects CAS conflicts (`updated_at=eq.<iso>` or `updated_at=is.null`) and
 * missing server rows on metadata-only `PATCH`es.
 */
@OptIn(ExperimentalSerializationApi::class)
class SupabaseSyncTransport(
    baseUrl: String,
    private val anonKey: String,
    private val vault: Vault,
    private val authClient: SupabaseAuthClient,
    private val httpClient: OkHttpClient = OkHttpClient(),
    private val clockEpochSec: () -> Long = { System.currentTimeMillis() / 1000L },
) : SyncTransport {
    private val rootUrl: HttpUrl = baseUrl.trimEnd('/').let { "$it/".toHttpUrl() }
    private val tokenRefreshMutex = Mutex()

    private val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    override suspend fun fetchUserKey(userId: String): RemoteUserKeyDto? {
        val url = rootUrl.newBuilder()
            .addPathSegments("rest/v1/user_keys")
            .addPostgrestQueryParam("select", "*")
            .addPostgrestQueryParam("user_id", "eq.$userId")
            .build()

        val body = executeAuthenticated(url) { get() }
        return json.decodeFromString<List<RemoteUserKeyDto>>(body).firstOrNull()
    }

    override suspend fun insertUserKey(userKey: RemoteUserKeyDto) {
        val url = rootUrl.newBuilder()
            .addPathSegments("rest/v1/user_keys")
            .build()
        val payload = json.encodeToString(userKey)
        executeAuthenticated(url) {
            addHeader("Prefer", PREFER_RETURN_REPRESENTATION)
            post(payload.toRequestBody(JSON_MEDIA_TYPE))
        }
    }

    override suspend fun pullNotes(sinceUpdatedAt: String?): List<RemoteNoteDto> {
        val urlBuilder = rootUrl.newBuilder()
            .addPathSegments("rest/v1/notes")
            .addPostgrestQueryParam("select", "*")
            .addPostgrestQueryParam("order", "updated_at.asc")
        if (!sinceUpdatedAt.isNullOrEmpty()) {
            urlBuilder.addPostgrestQueryParam("updated_at", "gt.$sinceUpdatedAt")
        }

        val body = executeAuthenticated(urlBuilder.build()) { get() }
        return json.decodeFromString<List<RemoteNoteDto>>(body)
    }

    override suspend fun pullAllNoteIds(): Set<String> {
        val url = rootUrl.newBuilder()
            .addPathSegments("rest/v1/notes")
            .addPostgrestQueryParam("select", "id")
            .build()

        val body = executeAuthenticated(url) { get() }
        val rows = json.decodeFromString<List<NoteIdRow>>(body)
        return rows.mapTo(LinkedHashSet(rows.size)) { it.id }
    }

    override suspend fun fetchNoteForMerge(noteId: String): RemoteNoteDto? {
        val url = rootUrl.newBuilder()
            .addPathSegments("rest/v1/notes")
            .addPostgrestQueryParam("select", "*")
            .addPostgrestQueryParam("id", "eq.$noteId")
            .build()

        val body = executeAuthenticated(url) { get() }
        return json.decodeFromString<List<RemoteNoteDto>>(body).firstOrNull()
    }

    override suspend fun insertNote(note: RemoteNoteDto) {
        val url = rootUrl.newBuilder()
            .addPathSegments("rest/v1/notes")
            .build()
        // Always serialize explicit nullable fields on notes (trashed_at, folder_id) cleanly
        val payload = jsonWithExplicitNulls.encodeToString(note)
        executeAuthenticated(url) {
            addHeader("Prefer", PREFER_RETURN_REPRESENTATION)
            post(payload.toRequestBody(JSON_MEDIA_TYPE))
        }
    }

    override suspend fun patchNoteConditional(
        noteId: String,
        fields: Map<String, Any?>,
        expectedUpdatedAt: String?,
    ): Boolean {
        val expectedFilter = if (expectedUpdatedAt == null) "is.null" else "eq.$expectedUpdatedAt"
        val url = rootUrl.newBuilder()
            .addPathSegments("rest/v1/notes")
            .addPostgrestQueryParam("id", "eq.$noteId")
            .addPostgrestQueryParam("updated_at", expectedFilter)
            .build()

        val payload = jsonWithExplicitNulls.encodeToString(fieldsToJsonObject(fields))
        val responseBody = executeAuthenticated(url) {
            addHeader("Prefer", PREFER_RETURN_REPRESENTATION)
            patch(payload.toRequestBody(JSON_MEDIA_TYPE))
        }
        val array = json.decodeFromString<JsonArray>(responseBody)
        return array.isNotEmpty()
    }

    override suspend fun patchNoteColumns(
        noteId: String,
        fields: Map<String, Any?>,
    ): Boolean {
        val url = rootUrl.newBuilder()
            .addPathSegments("rest/v1/notes")
            .addPostgrestQueryParam("id", "eq.$noteId")
            .build()

        val payload = jsonWithExplicitNulls.encodeToString(fieldsToJsonObject(fields))
        val responseBody = executeAuthenticated(url) {
            addHeader("Prefer", PREFER_RETURN_REPRESENTATION)
            patch(payload.toRequestBody(JSON_MEDIA_TYPE))
        }
        val array = json.decodeFromString<JsonArray>(responseBody)
        return array.isNotEmpty()
    }

    override suspend fun deleteNote(noteId: String) {
        val url = rootUrl.newBuilder()
            .addPathSegments("rest/v1/notes")
            .addPostgrestQueryParam("id", "eq.$noteId")
            .build()

        executeAuthenticated(url) { delete() }
    }

    override suspend fun pullFolders(sinceUpdatedAt: String?): List<RemoteFolderDto> {
        val urlBuilder = rootUrl.newBuilder()
            .addPathSegments("rest/v1/folders")
            .addPostgrestQueryParam("select", "*")
            .addPostgrestQueryParam("order", "depth.asc,sort_order.asc,updated_at.asc")
        if (!sinceUpdatedAt.isNullOrEmpty()) {
            urlBuilder.addPostgrestQueryParam("updated_at", "gt.$sinceUpdatedAt")
        }

        val body = executeAuthenticated(urlBuilder.build()) { get() }
        return json.decodeFromString<List<RemoteFolderDto>>(body)
    }

    override suspend fun pullAllFolderIds(): Set<String> {
        val url = rootUrl.newBuilder()
            .addPathSegments("rest/v1/folders")
            .addPostgrestQueryParam("select", "id")
            .build()

        val body = executeAuthenticated(url) { get() }
        val rows = json.decodeFromString<List<NoteIdRow>>(body)
        return rows.mapTo(LinkedHashSet(rows.size)) { it.id }
    }

    override suspend fun upsertFolder(folder: RemoteFolderDto) {
        val url = rootUrl.newBuilder()
            .addPathSegments("rest/v1/folders")
            .addPostgrestQueryParam("on_conflict", "id")
            .build()
        val payload = jsonWithExplicitNulls.encodeToString(folder)
        executeAuthenticated(url) {
            addHeader("Prefer", PREFER_UPSERT_RETURN_REPRESENTATION)
            post(payload.toRequestBody(JSON_MEDIA_TYPE))
        }
    }

    override suspend fun deleteFolder(folderId: String) {
        val url = rootUrl.newBuilder()
            .addPathSegments("rest/v1/folders")
            .addPostgrestQueryParam("id", "eq.$folderId")
            .build()

        executeAuthenticated(url) { delete() }
    }

    private suspend fun ensureFreshAccessToken(): String {
        val current = vault.getSession() ?: throw IllegalStateException("No active auth session")
        if (current.expiresAtEpochSec - clockEpochSec() > TOKEN_REFRESH_MARGIN_SEC) {
            return current.accessToken
        }

        return tokenRefreshMutex.withLock {
            val latest = vault.getSession() ?: throw IllegalStateException("No active auth session")
            if (latest.expiresAtEpochSec - clockEpochSec() > TOKEN_REFRESH_MARGIN_SEC) {
                return@withLock latest.accessToken
            }
            val refreshed = authClient.refreshSession(latest.refreshToken)
            vault.setSession(refreshed)
            refreshed.accessToken
        }
    }

    private suspend fun executeAuthenticated(
        url: HttpUrl,
        configure: Request.Builder.() -> Unit,
    ): String {
        val token = ensureFreshAccessToken()
        val request = Request.Builder()
            .url(url)
            .addHeader("apikey", anonKey)
            .addHeader("Authorization", "Bearer $token")
            .addHeader("Accept", "application/json")
            .apply(configure)
            .build()

        val response = httpClient.newCall(request).awaitResponse()
        return response.use { res ->
            val body = res.body?.string().orEmpty()
            if (!res.isSuccessful) {
                throw SupabaseHttpException(statusCode = res.code, responseBody = body)
            }
            body
        }
    }

    /**
     * Adds a query parameter using [HttpUrl.Builder.addQueryParameter] and ensures `+`
     * in ISO-8601 timezone offsets (`+00:00`) is percent-encoded as `%2B` on the wire so
     * PostgREST's query parser never interprets `+` as a space.
     */
    private fun HttpUrl.Builder.addPostgrestQueryParam(name: String, value: String): HttpUrl.Builder {
        if ('+' !in value) {
            return addQueryParameter(name, value)
        }
        val encodedName = URLEncoder.encode(name, StandardCharsets.UTF_8.name()).replace("+", "%20")
        val encodedValue = URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")
        return addEncodedQueryParameter(encodedName, encodedValue)
    }

    private fun fieldsToJsonObject(fields: Map<String, Any?>): JsonObject = buildJsonObject {
        for ((key, value) in fields) {
            if (key !in ALLOWED_NOTE_COLUMNS) continue
            when (value) {
                null -> put(key, JsonNull)
                is Boolean -> put(key, JsonPrimitive(value))
                is Number -> put(key, JsonPrimitive(value))
                is String -> put(key, JsonPrimitive(value))
                is JsonElement -> put(key, value)
                else -> throw IllegalArgumentException("Unsupported field value for '$key': ${value::class}")
            }
        }
    }

    @Serializable
    private data class NoteIdRow(val id: String)

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private const val PREFER_RETURN_REPRESENTATION = "return=representation"
        private const val PREFER_UPSERT_RETURN_REPRESENTATION =
            "resolution=merge-duplicates,return=representation"
        private const val TOKEN_REFRESH_MARGIN_SEC = 60L

        private val jsonWithExplicitNulls: Json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            explicitNulls = true
        }

        private val ALLOWED_NOTE_COLUMNS: Set<String> = setOf(
            "user_id",
            "body",
            "title",
            "created_at",
            "updated_at",
            "is_trashed",
            "trashed_at",
            "is_pinned",
            "folder_id",
            "is_hidden_from_api",
        )
    }
}
