package dev.yidy.mikva.data.auth

import dev.yidy.mikva.data.network.DomainAllowlistInterceptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Minimal Supabase GoTrue REST client (email + password, email confirmation, password reset,
 * refresh token, logout). Runs strictly against the Supabase host with the anon key as `apikey`.
 */
class SupabaseAuthApi(
    supabaseUrl: String,
    private val anonKey: String,
    client: OkHttpClient? = null,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    private val baseUrl = supabaseUrl.trimEnd('/')

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val httpClient: OkHttpClient = client ?: OkHttpClient.Builder()
        .addInterceptor(
            DomainAllowlistInterceptor(
                DomainAllowlistInterceptor.allowedHostsFor(baseUrl, includeMikvaSite = true)
            )
        )
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(12, TimeUnit.SECONDS)
        .build()

    val isConfigured: Boolean
        get() = baseUrl.startsWith("https://") && anonKey.isNotBlank()

    suspend fun signIn(email: String, password: String): AuthSession = withContext(Dispatchers.IO) {
        requireConfigured()
        val url = "$baseUrl/auth/v1/token".toHttpUrl().newBuilder()
            .addQueryParameter("grant_type", "password")
            .build()
        val payload = buildJsonObject {
            put("email", email.trim())
            put("password", password)
        }.toString()
        val request = baseRequest(url)
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        val body = executeJsonObject(request)
        parseSession(body, fallbackEmail = email.trim())
            ?: throw AuthApiException(200, "missing_session", null, AuthErrorKind.UNKNOWN)
    }

    suspend fun signUp(email: String, password: String): SignUpResult = withContext(Dispatchers.IO) {
        requireConfigured()
        val url = "$baseUrl/auth/v1/signup".toHttpUrl().newBuilder()
            .addEncodedQueryParameter("redirect_to", encodeUrlParam(CONFIRM_REDIRECT_URL))
            .build()
        val payload = buildJsonObject {
            put("email", email.trim())
            put("password", password)
        }.toString()
        val request = baseRequest(url)
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        val body = executeJsonObject(request)
        val session = parseSession(body, fallbackEmail = email.trim())
        if (session != null) {
            SignUpResult.SignedIn(session)
        } else {
            SignUpResult.NeedsEmailConfirmation
        }
    }

    suspend fun resetPassword(email: String): Unit = withContext(Dispatchers.IO) {
        requireConfigured()
        val url = "$baseUrl/auth/v1/recover".toHttpUrl().newBuilder()
            .addEncodedQueryParameter("redirect_to", encodeUrlParam(RESET_REDIRECT_URL))
            .build()
        val payload = buildJsonObject {
            put("email", email.trim())
        }.toString()
        val request = baseRequest(url)
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        executeJsonObject(request)
    }

    suspend fun refreshSession(refreshToken: String): AuthSession = withContext(Dispatchers.IO) {
        requireConfigured()
        val url = "$baseUrl/auth/v1/token".toHttpUrl().newBuilder()
            .addQueryParameter("grant_type", "refresh_token")
            .build()
        val payload = buildJsonObject {
            put("refresh_token", refreshToken)
        }.toString()
        val request = baseRequest(url)
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        val body = executeJsonObject(request)
        parseSession(body, fallbackEmail = "")
            ?: throw AuthApiException(401, "session_expired", null, AuthErrorKind.SESSION_EXPIRED)
    }

    suspend fun signOut(accessToken: String): Unit = withContext(Dispatchers.IO) {
        requireConfigured()
        val url = "$baseUrl/auth/v1/logout".toHttpUrl()
        val request = baseRequest(url)
            .header("Authorization", "Bearer $accessToken")
            .post("".toRequestBody(null))
            .build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful && response.code != 401 && response.code != 403) {
                val raw = response.body?.string().orEmpty()
                throw parseError(response.code, raw)
            }
        }
    }

    private fun requireConfigured() {
        if (!isConfigured) {
            throw IOException("Supabase URL / anon key not configured")
        }
    }

    private fun baseRequest(url: okhttp3.HttpUrl): Request.Builder {
        return Request.Builder()
            .url(url)
            .header("apikey", anonKey)
            .header("Accept", "application/json")
    }

    private fun executeJsonObject(request: Request): JsonObject {
        httpClient.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw parseError(response.code, raw)
            }
            if (raw.isBlank()) return JsonObject(emptyMap())
            return runCatching { json.parseToJsonElement(raw).jsonObject }
                .getOrElse { JsonObject(emptyMap()) }
        }
    }

    private fun parseSession(root: JsonObject, fallbackEmail: String): AuthSession? {
        val sessionObj = (root["session"] as? JsonObject) ?: root
        val accessToken = sessionObj.stringOrNull("access_token")?.takeIf { it.isNotBlank() } ?: return null
        val refreshToken = sessionObj.stringOrNull("refresh_token")?.takeIf { it.isNotBlank() } ?: return null
        val userObj = (sessionObj["user"] as? JsonObject) ?: (root["user"] as? JsonObject)
        val userId = userObj?.stringOrNull("id")?.takeIf { it.isNotBlank() } ?: return null
        val email = userObj.stringOrNull("email")?.takeIf { it.isNotBlank() } ?: fallbackEmail

        val expiresAtSec = (sessionObj["expires_at"] as? JsonPrimitive)?.longOrNull
        val expiresInSec = (sessionObj["expires_in"] as? JsonPrimitive)?.longOrNull
        val expiresAtMs = when {
            expiresAtSec != null && expiresAtSec > 0L -> expiresAtSec * 1000L
            expiresInSec != null && expiresInSec > 0L -> clockMs() + expiresInSec * 1000L
            else -> clockMs() + DEFAULT_TTL_MS
        }

        return AuthSession(
            accessToken = accessToken,
            refreshToken = refreshToken,
            expiresAtMs = expiresAtMs,
            userId = userId,
            email = email,
        )
    }

    private fun parseError(httpCode: Int, rawBody: String): AuthApiException {
        val obj = runCatching { json.parseToJsonElement(rawBody).jsonObject }.getOrNull()
        val errorCode = obj?.stringOrNull("error_code") ?: obj?.stringOrNull("error")
        val serverMessage = obj?.stringOrNull("msg")
            ?: obj?.stringOrNull("error_description")
            ?: obj?.stringOrNull("message")
            ?: obj?.stringOrNull("error")
        val kind = AuthErrorMapper.classify(httpCode, errorCode, serverMessage)
        return AuthApiException(
            httpCode = httpCode,
            errorCode = errorCode,
            serverMessage = serverMessage,
            kind = kind,
        )
    }

    private fun JsonObject.stringOrNull(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun encodeUrlParam(value: String): String =
        URLEncoder.encode(value, "UTF-8")

    companion object {
        const val CONFIRM_REDIRECT_URL = "https://mikva.yidy.dev/auth/confirmed"
        const val RESET_REDIRECT_URL = "https://mikva.yidy.dev/auth/reset"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private const val DEFAULT_TTL_MS = 3600_000L
    }
}
