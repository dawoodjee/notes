package com.adawoodjee.notes.data.sync

import com.adawoodjee.notes.data.images.ImageAnswer
import com.adawoodjee.notes.data.images.ImageServer
import com.adawoodjee.notes.data.images.RemoteImage
import com.adawoodjee.notes.data.images.RemoteImageState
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
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.CancellationException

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
) : SyncTransport, ImageServer {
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

    override suspend fun pullUserSettings(): List<RemoteUserSettingDto> {
        val url = rootUrl.newBuilder()
            .addPathSegments("rest/v1/user_settings")
            .addPostgrestQueryParam("select", "*")
            .build()

        val body = executeAuthenticated(url) { get() }
        return json.decodeFromString<List<RemoteUserSettingDto>>(body)
    }

    override suspend fun upsertUserSetting(setting: RemoteUserSettingDto) {
        val url = rootUrl.newBuilder()
            .addPathSegments("rest/v1/user_settings")
            .addPostgrestQueryParam("on_conflict", "id")
            .build()
        val payload = json.encodeToString(setting)
        executeAuthenticated(url) {
            addHeader("Prefer", PREFER_UPSERT_RETURN_REPRESENTATION)
            post(payload.toRequestBody(JSON_MEDIA_TYPE))
        }
    }

    override suspend fun fetchAccountDeletion(userId: String): RemoteAccountDeletionDto? {
        val url = rootUrl.newBuilder()
            .addPathSegments("rest/v1/account_deletions")
            .addPostgrestQueryParam("select", "*")
            .addPostgrestQueryParam("user_id", "eq.$userId")
            .build()

        val body = executeAuthenticated(url) { get() }
        return json.decodeFromString<List<RemoteAccountDeletionDto>>(body).firstOrNull()
    }

    override suspend fun fetchProfile(userId: String): RemoteProfileDto? {
        val url = rootUrl.newBuilder()
            .addPathSegments("rest/v1/profiles")
            .addPostgrestQueryParam("select", "id,username,full_name,username_changed_at")
            .addPostgrestQueryParam("id", "eq.$userId")
            .build()

        val body = executeAuthenticated(url) { get() }
        return json.decodeFromString<List<RemoteProfileDto>>(body).firstOrNull()
    }

    override suspend fun updateProfile(
        userId: String,
        fullName: String?,
        username: String?,
    ): RemoteProfileDto? {
        val url = rootUrl.newBuilder()
            .addPathSegments("rest/v1/profiles")
            .addPostgrestQueryParam("id", "eq.$userId")
            .build()

        val payloadObject = buildJsonObject {
            if (fullName != null) {
                val trimmed = fullName.trim()
                put("full_name", if (trimmed.isEmpty()) JsonNull else JsonPrimitive(trimmed))
            } else if (username == null) {
                put("full_name", JsonNull)
            }
            if (username != null) {
                val trimmed = username.trim()
                put("username", if (trimmed.isEmpty()) JsonNull else JsonPrimitive(trimmed))
            }
        }
        val payload = jsonWithExplicitNulls.encodeToString(payloadObject)
        val body = executeAuthenticated(url) {
            addHeader("Prefer", PREFER_RETURN_REPRESENTATION)
            patch(payload.toRequestBody(JSON_MEDIA_TYPE))
        }
        return json.decodeFromString<List<RemoteProfileDto>>(body).firstOrNull()
    }

    /**
     * Rotates the recovery-code wrapping for an existing account key.
     *
     * Note on RLS (`20260806122256_notes_and_profiles.sql` + `20261208120000_recovery_options.sql`):
     * `public.user_keys` deliberately grants only `SELECT, INSERT` to `authenticated` (no `UPDATE`
     * policy), and exposes the `security definer` RPC `public.replace_recovery_wrap(wrapped, salt,
     * kdf, fingerprint)` which updates the row only when `key_fingerprint` matches. Falls back to
     * `PATCH /rest/v1/user_keys?user_id=eq.<id>` only if the RPC endpoint returns HTTP 404.
     */
    override suspend fun updateUserKey(userKey: RemoteUserKeyDto) {
        val rpcUrl = rootUrl.newBuilder()
            .addPathSegments("rest/v1/rpc/replace_recovery_wrap")
            .build()
        val rpcPayload = json.encodeToString(
            ReplaceRecoveryWrapRpcRequest(
                wrapped = userKey.recovery_wrapped_key,
                salt = userKey.recovery_salt,
                kdf = userKey.kdf_params,
                fingerprint = userKey.key_fingerprint,
            ),
        )
        try {
            executeAuthenticated(rpcUrl) {
                post(rpcPayload.toRequestBody(JSON_MEDIA_TYPE))
            }
        } catch (e: SupabaseHttpException) {
            if (e.statusCode != 404) throw e
            val patchUrl = rootUrl.newBuilder()
                .addPathSegments("rest/v1/user_keys")
                .addPostgrestQueryParam("user_id", "eq.${userKey.user_id}")
                .build()
            val patchPayload = json.encodeToString(
                UpdateUserKeyPatchPayload(
                    recovery_wrapped_key = userKey.recovery_wrapped_key,
                    recovery_salt = userKey.recovery_salt,
                    kdf_params = userKey.kdf_params,
                    key_fingerprint = userKey.key_fingerprint,
                    updated_at = userKey.updated_at,
                ),
            )
            executeAuthenticated(patchUrl) {
                addHeader("Prefer", PREFER_RETURN_REPRESENTATION)
                patch(patchPayload.toRequestBody(JSON_MEDIA_TYPE))
            }
        }
    }

    override suspend fun invokeAccountDeletion(
        action: String,
        userId: String?,
    ): AccountDeletionActionResult {
        return try {
            val url = rootUrl.newBuilder()
                .addPathSegments("functions/v1/account-deletion")
                .build()

            val token: String? = if (action != "was-purged") {
                val current = vault.getSession()
                if (current != null) {
                    try {
                        ensureFreshAccessToken()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: IOException) {
                        throw e
                    } catch (_: Exception) {
                        // Refresh can fail with 400 refresh_token_not_found when an account was
                        // purged; forward the existing access token so the Edge Function returns 401.
                        current.accessToken
                    }
                } else {
                    null
                }
            } else {
                null
            }

            val payloadObj = buildJsonObject {
                put("action", JsonPrimitive(action))
                if (userId != null) {
                    put("userId", JsonPrimitive(userId))
                }
            }
            val payload = json.encodeToString(payloadObj)

            val requestBuilder = Request.Builder()
                .url(url)
                .addHeader("apikey", anonKey)
                .addHeader("Accept", "application/json")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            if (!token.isNullOrEmpty()) {
                requestBuilder.addHeader("Authorization", "Bearer $token")
            }

            val response = httpClient.newCall(requestBuilder.build()).awaitResponse()
            response.use { res ->
                val rawBody = res.body?.string().orEmpty()
                val parsed = if (rawBody.isNotBlank()) {
                    try {
                        json.decodeFromString<AccountDeletionWireResponse>(rawBody)
                    } catch (_: Exception) {
                        null
                    }
                } else {
                    null
                }
                AccountDeletionActionResult(
                    statusCode = res.code,
                    pending = parsed?.pending,
                    purged = parsed?.purged,
                    error = parsed?.error ?: if (!res.isSuccessful) rawBody.ifBlank { "HTTP ${res.code}" } else null,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            AccountDeletionActionResult(
                statusCode = null,
                error = e.message ?: "Network error",
            )
        }
    }

    override suspend fun states(): List<RemoteImageState> {
        val all = ArrayList<RemoteImageState>()
        while (true) {
            // The server answers with 1000 rows at most.
            val url = rootUrl.newBuilder()
                .addPathSegments("rest/v1/images")
                .addPostgrestQueryParam("select", "id,sent_at,wanted_at,saved_at")
                .addPostgrestQueryParam("order", "id")
                .addPostgrestQueryParam("limit", IMAGE_PAGE.toString())
                .apply { all.lastOrNull()?.let { addPostgrestQueryParam("id", "gt.${it.id}") } }
                .build()
            val page = json.decodeFromString<List<RemoteImageState>>(executeAuthenticated(url) { get() })
            all += page
            if (page.size < IMAGE_PAGE) return all
        }
    }

    override suspend fun images(ids: List<String>): List<RemoteImage> {
        val url = rootUrl.newBuilder()
            .addPathSegments("rest/v1/images")
            .addPostgrestQueryParam("select", "id,user_id,key,bytes,created_at,saved_at")
            .addPostgrestQueryParam("id", "in.(${ids.joinToString(",")})")
            .build()
        return json.decodeFromString(executeAuthenticated(url) { get() })
    }

    override suspend fun add(image: RemoteImage) {
        val url = rootUrl.newBuilder()
            .addPathSegments("rest/v1/images")
            .addPostgrestQueryParam("on_conflict", "id")
            .build()
        executeAuthenticated(url) {
            // Ignored when it is there: an earlier answer may have been lost on the way.
            addHeader("Prefer", "resolution=ignore-duplicates,return=minimal")
            post(json.encodeToString(image).toRequestBody(JSON_MEDIA_TYPE))
        }
    }

    override suspend fun mark(id: String, column: String, time: String) {
        val url = rootUrl.newBuilder()
            .addPathSegments("rest/v1/images")
            .addPostgrestQueryParam("id", "eq.$id")
            .addPostgrestQueryParam(column, "is.null")
            .build()
        val payload = buildJsonObject { put(column, JsonPrimitive(time)) }.toString()
        executeAuthenticated(url) { patch(payload.toRequestBody(JSON_MEDIA_TYPE)) }
    }

    override suspend fun ask(action: String, id: String, size: Long?): ImageAnswer {
        val url = rootUrl.newBuilder().addPathSegments("functions/v1/images").build()
        val payload = buildJsonObject {
            put("action", JsonPrimitive(action))
            put("id", JsonPrimitive(id))
            if (size != null) put("size", JsonPrimitive(size))
        }.toString()
        return try {
            json.decodeFromString(executeAuthenticated(url) { post(payload.toRequestBody(JSON_MEDIA_TYPE)) })
        } catch (e: SupabaseHttpException) {
            // A refusal says why. Anything else is the server's trouble, for later.
            runCatching { json.decodeFromString<ImageAnswer>(e.responseBody) }.getOrNull()
                ?.takeIf { it.error != null && e.statusCode != 500 } ?: throw e
        }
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

    @Serializable
    private data class ReplaceRecoveryWrapRpcRequest(
        val wrapped: String,
        val salt: String,
        val kdf: KdfParamsDto,
        val fingerprint: String,
    )

    @Serializable
    private data class UpdateUserKeyPatchPayload(
        val recovery_wrapped_key: String,
        val recovery_salt: String,
        val kdf_params: KdfParamsDto,
        val key_fingerprint: String,
        val updated_at: String? = null,
    )

    @Serializable
    private data class AccountDeletionWireResponse(
        val pending: PendingDeletionInfo? = null,
        val purged: Boolean? = null,
        val error: String? = null,
    )

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private const val PREFER_RETURN_REPRESENTATION = "return=representation"
        private const val PREFER_UPSERT_RETURN_REPRESENTATION =
            "resolution=merge-duplicates,return=representation"
        private const val IMAGE_PAGE = 1000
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
