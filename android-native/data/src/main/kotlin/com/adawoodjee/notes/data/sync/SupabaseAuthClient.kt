package com.adawoodjee.notes.data.sync

import com.adawoodjee.notes.data.security.AuthSession
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@Serializable
data class SupabaseUser(
    val id: String,
    val email: String? = null,
)

/**
 * Direct GoTrue HTTP client using OkHttp + kotlinx.serialization.
 * Never hardcodes live Supabase URLs.
 */
class SupabaseAuthClient(
    baseUrl: String,
    private val anonKey: String,
    private val httpClient: OkHttpClient = OkHttpClient(),
    private val clockEpochSec: () -> Long = { System.currentTimeMillis() / 1000L },
) {
    private val rootUrl: HttpUrl = baseUrl.trimEnd('/').let { "$it/".toHttpUrl() }

    private val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    suspend fun sendEmailOtp(email: String, redirectTo: String) {
        val urlBuilder = rootUrl.newBuilder()
            .addPathSegments("auth/v1/otp")
        if (redirectTo.isNotBlank()) {
            urlBuilder.addQueryParameter("redirect_to", redirectTo)
        }
        val payload = json.encodeToString(OtpRequest(email = email, create_user = true))
        val request = Request.Builder()
            .url(urlBuilder.build())
            .addHeader("apikey", anonKey)
            .addHeader("Accept", "application/json")
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        executeForBody(request)
    }

    suspend fun verifyEmailOtp(email: String, token: String): AuthSession {
        val url = rootUrl.newBuilder()
            .addPathSegments("auth/v1/verify")
            .build()
        val payload = json.encodeToString(VerifyOtpRequest(type = "email", email = email, token = token))
        val request = Request.Builder()
            .url(url)
            .addHeader("apikey", anonKey)
            .addHeader("Accept", "application/json")
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val body = executeForBody(request)
        return parseTokenResponse(body)
    }

    suspend fun signInWithPassword(email: String, password: String): AuthSession {
        val url = rootUrl.newBuilder()
            .addPathSegments("auth/v1/token")
            .addQueryParameter("grant_type", "password")
            .build()
        val payload = json.encodeToString(PasswordRequest(email = email, password = password))
        val request = Request.Builder()
            .url(url)
            .addHeader("apikey", anonKey)
            .addHeader("Accept", "application/json")
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val body = executeForBody(request)
        return parseTokenResponse(body)
    }

    suspend fun refreshSession(refreshToken: String): AuthSession {
        val url = rootUrl.newBuilder()
            .addPathSegments("auth/v1/token")
            .addQueryParameter("grant_type", "refresh_token")
            .build()
        val payload = json.encodeToString(RefreshRequest(refresh_token = refreshToken))
        val request = Request.Builder()
            .url(url)
            .addHeader("apikey", anonKey)
            .addHeader("Accept", "application/json")
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val body = executeForBody(request)
        return parseTokenResponse(body)
    }

    suspend fun getUser(accessToken: String): SupabaseUser {
        val url = rootUrl.newBuilder()
            .addPathSegments("auth/v1/user")
            .build()
        val request = Request.Builder()
            .url(url)
            .addHeader("apikey", anonKey)
            .addHeader("Authorization", "Bearer $accessToken")
            .addHeader("Accept", "application/json")
            .get()
            .build()

        val body = executeForBody(request)
        return json.decodeFromString<SupabaseUser>(body)
    }

    /**
     * Parses a GoTrue redirect deep link (`scheme://...#access_token=...&refresh_token=...&expires_in=...`)
     * and resolves the user ID and email via [getUser]. Returns `null` if [uri] does not carry session tokens
     * or contains an auth error.
     */
    suspend fun parseSessionFromDeepLink(uri: String): AuthSession? {
        if (uri.isBlank()) return null
        val params = extractLinkParams(uri)
        if (!params["error"].isNullOrEmpty() || !params["error_code"].isNullOrEmpty()) {
            return null
        }
        val accessToken = params["access_token"]?.takeIf { it.isNotEmpty() } ?: return null
        val refreshToken = params["refresh_token"]?.takeIf { it.isNotEmpty() } ?: return null

        val expiresAtEpochSec = params["expires_at"]?.toLongOrNull()
            ?: (clockEpochSec() + (params["expires_in"]?.toLongOrNull() ?: DEFAULT_EXPIRES_IN_SEC))

        val user = getUser(accessToken)
        return AuthSession(
            accessToken = accessToken,
            refreshToken = refreshToken,
            expiresAtEpochSec = expiresAtEpochSec,
            userId = user.id,
            email = user.email,
        )
    }

    private suspend fun parseTokenResponse(body: String): AuthSession {
        val dto = json.decodeFromString<GoTrueTokenResponse>(body)
        val expiresAt = dto.expires_at
            ?: (clockEpochSec() + (dto.expires_in ?: DEFAULT_EXPIRES_IN_SEC))
        val user = dto.user ?: getUser(dto.access_token)
        return AuthSession(
            accessToken = dto.access_token,
            refreshToken = dto.refresh_token,
            expiresAtEpochSec = expiresAt,
            userId = user.id,
            email = user.email,
        )
    }

    private suspend fun executeForBody(request: Request): String {
        val response = httpClient.newCall(request).awaitResponse()
        return response.use { res ->
            val text = res.body?.string().orEmpty()
            if (!res.isSuccessful) {
                throw SupabaseHttpException(statusCode = res.code, responseBody = text)
            }
            text
        }
    }

    private fun extractLinkParams(uri: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        val hashIndex = uri.indexOf('#')
        val queryIndex = uri.indexOf('?')

        val queryPart = when {
            queryIndex == -1 -> ""
            hashIndex > queryIndex -> uri.substring(queryIndex + 1, hashIndex)
            else -> uri.substring(queryIndex + 1)
        }
        val fragmentPart = if (hashIndex == -1) "" else uri.substring(hashIndex + 1)

        for (part in listOf(queryPart, fragmentPart)) {
            if (part.isEmpty()) continue
            for (pair in part.split('&')) {
                if (pair.isEmpty()) continue
                val eq = pair.indexOf('=')
                val rawKey = if (eq >= 0) pair.substring(0, eq) else pair
                val rawVal = if (eq >= 0) pair.substring(eq + 1) else ""
                val key = URLDecoder.decode(rawKey, StandardCharsets.UTF_8.name())
                val value = URLDecoder.decode(rawVal, StandardCharsets.UTF_8.name())
                out[key] = value
            }
        }
        return out
    }

    @Serializable
    private data class OtpRequest(
        val email: String,
        val create_user: Boolean = true,
    )

    @Serializable
    private data class VerifyOtpRequest(
        val type: String,
        val email: String,
        val token: String,
    )

    @Serializable
    private data class PasswordRequest(
        val email: String,
        val password: String,
    )

    @Serializable
    private data class RefreshRequest(
        val refresh_token: String,
    )

    @Serializable
    private data class GoTrueTokenResponse(
        val access_token: String,
        val refresh_token: String,
        val expires_in: Long? = null,
        val expires_at: Long? = null,
        val user: SupabaseUser? = null,
    )

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private const val DEFAULT_EXPIRES_IN_SEC = 3600L
    }
}

internal suspend fun Call.awaitResponse(): Response = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation { cancel() }
    enqueue(
        object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                if (cont.isActive) {
                    cont.resume(response)
                } else {
                    response.close()
                }
            }
        },
    )
}
