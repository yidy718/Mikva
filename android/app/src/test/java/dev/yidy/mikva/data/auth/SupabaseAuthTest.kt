package dev.yidy.mikva.data.auth

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class SupabaseAuthTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val baseUrl = "https://example.supabase.co"
    private val anonKey = "test-anon-key"

    private data class RecordedCall(
        val method: String,
        val url: String,
        val encodedQuery: String?,
        val headers: Map<String, String>,
        val body: String,
    )

    private fun fakeClient(handler: (RecordedCall) -> Pair<Int, String>): Pair<OkHttpClient, MutableList<RecordedCall>> {
        val calls = mutableListOf<RecordedCall>()
        val client = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val req: Request = chain.request()
                val buf = Buffer()
                req.body?.writeTo(buf)
                val recorded = RecordedCall(
                    method = req.method,
                    url = req.url.toString(),
                    encodedQuery = req.url.encodedQuery,
                    headers = req.headers.names().associateWith { req.header(it).orEmpty() },
                    body = buf.readUtf8(),
                )
                calls.add(recorded)
                val (code, jsonBody) = handler(recorded)
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(code)
                    .message("HTTP $code")
                    .body(jsonBody.toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()
        return client to calls
    }

    @Test
    fun signInSendsCorrectUrlHeadersBodyAndParsesSession() = runTest {
        val (client, calls) = fakeClient {
            200 to """
                {
                  "access_token": "acc-123",
                  "refresh_token": "ref-456",
                  "expires_at": 1800000000,
                  "user": { "id": "user-uuid-1", "email": "user@example.com" }
                }
            """.trimIndent()
        }
        val api = SupabaseAuthApi(baseUrl, anonKey, client)

        val session = api.signIn("  user@example.com ", "secret123")

        assertEquals(1, calls.size)
        val call = calls.first()
        assertEquals("POST", call.method)
        assertEquals("https://example.supabase.co/auth/v1/token?grant_type=password", call.url)
        assertEquals(anonKey, call.headers["apikey"])
        val reqJson = Json.parseToJsonElement(call.body).jsonObject
        assertEquals("user@example.com", reqJson["email"]?.jsonPrimitive?.content)
        assertEquals("secret123", reqJson["password"]?.jsonPrimitive?.content)

        assertEquals("acc-123", session.accessToken)
        assertEquals("ref-456", session.refreshToken)
        assertEquals(1800000000_000L, session.expiresAtMs)
        assertEquals("user-uuid-1", session.userId)
        assertEquals("user@example.com", session.email)
        assertFalse(session.toString().contains("acc-123"))
        assertFalse(session.toString().contains("ref-456"))
    }

    @Test
    fun signUpSendsEncodedRedirectToAndDetectsEmailConfirmation() = runTest {
        val (client, calls) = fakeClient {
            200 to """
                {
                  "id": "user-uuid-2",
                  "email": "new@example.com",
                  "confirmation_sent_at": "2026-12-06T10:00:00Z"
                }
            """.trimIndent()
        }
        val api = SupabaseAuthApi(baseUrl, anonKey, client)

        val result = api.signUp("new@example.com", "abcdef")

        assertEquals(SignUpResult.NeedsEmailConfirmation, result)
        assertEquals(1, calls.size)
        val call = calls.first()
        assertEquals("POST", call.method)
        assertEquals(
            "https://example.supabase.co/auth/v1/signup?redirect_to=https%3A%2F%2Fmikva.yidy.dev%2Fauth%2Fconfirmed",
            call.url,
        )
        assertEquals(anonKey, call.headers["apikey"])
        val reqJson = Json.parseToJsonElement(call.body).jsonObject
        assertEquals("new@example.com", reqJson["email"]?.jsonPrimitive?.content)
        assertEquals("abcdef", reqJson["password"]?.jsonPrimitive?.content)
    }

    @Test
    fun resetPasswordSendsEncodedRedirectToAndEmailBody() = runTest {
        val (client, calls) = fakeClient { 200 to "{}" }
        val api = SupabaseAuthApi(baseUrl, anonKey, client)

        api.resetPassword("forgot@example.com")

        assertEquals(1, calls.size)
        val call = calls.first()
        assertEquals("POST", call.method)
        assertEquals(
            "https://example.supabase.co/auth/v1/recover?redirect_to=https%3A%2F%2Fmikva.yidy.dev%2Fauth%2Freset",
            call.url,
        )
        assertEquals(anonKey, call.headers["apikey"])
        val reqJson = Json.parseToJsonElement(call.body).jsonObject
        assertEquals("forgot@example.com", reqJson["email"]?.jsonPrimitive?.content)
    }

    @Test
    fun signOutSendsBearerTokenAndClearsStoredSession() = runTest {
        val (client, calls) = fakeClient { 204 to "" }
        val api = SupabaseAuthApi(baseUrl, anonKey, client)
        val storage = MemorySessionStorage(
            AuthSession("tok-live", "ref-live", 2_000_000_000_000L, "u1", "a@b.com")
        )
        val manager = AuthSessionManager(api, storage)

        manager.signOut()

        assertEquals(1, calls.size)
        assertEquals("https://example.supabase.co/auth/v1/logout", calls.first().url)
        assertEquals("Bearer tok-live", calls.first().headers["Authorization"])
        assertEquals(anonKey, calls.first().headers["apikey"])
        assertNull(storage.load())
        assertNull(manager.currentSession)
    }

    @Test
    fun sessionManagerProactivelyRefreshesExpiringToken() = runTest {
        var now = 1_000_000L
        val (client, calls) = fakeClient {
            200 to """
                {
                  "access_token": "acc-refreshed",
                  "refresh_token": "ref-new",
                  "expires_in": 3600,
                  "user": { "id": "u1", "email": "a@b.com" }
                }
            """.trimIndent()
        }
        val api = SupabaseAuthApi(baseUrl, anonKey, client, clockMs = { now })
        val storage = MemorySessionStorage(
            AuthSession("acc-old", "ref-old", expiresAtMs = now + 30_000L, userId = "u1", email = "a@b.com")
        )
        val manager = AuthSessionManager(api, storage, clockMs = { now }, refreshLeewayMs = 60_000L)

        val valid = manager.ensureValidSession()

        assertNotNull(valid)
        assertEquals("acc-refreshed", valid?.accessToken)
        assertEquals("ref-new", valid?.refreshToken)
        assertEquals(1, calls.size)
        assertEquals("https://example.supabase.co/auth/v1/token?grant_type=refresh_token", calls.first().url)
        val body = Json.parseToJsonElement(calls.first().body).jsonObject
        assertEquals("ref-old", body["refresh_token"]?.jsonPrimitive?.content)
        assertEquals("acc-refreshed", storage.load()?.accessToken)
    }

    @Test
    fun sessionManagerRetriesOnceOn401AndDoesNotLoop() = runTest {
        val now = 1_000_000L
        val (client, calls) = fakeClient {
            200 to """
                {
                  "access_token": "acc-second",
                  "refresh_token": "ref-second",
                  "expires_in": 3600,
                  "user": { "id": "u1", "email": "a@b.com" }
                }
            """.trimIndent()
        }
        val api = SupabaseAuthApi(baseUrl, anonKey, client, clockMs = { now })
        val storage = MemorySessionStorage(
            AuthSession("acc-first", "ref-first", expiresAtMs = now + 3_600_000L, userId = "u1", email = "a@b.com")
        )
        val manager = AuthSessionManager(api, storage, clockMs = { now })

        val seenTokens = mutableListOf<String>()
        val result = manager.withValidSession { session ->
            seenTokens.add(session.accessToken)
            if (session.accessToken == "acc-first") {
                throw UnauthorizedException()
            }
            "ok"
        }

        assertEquals("ok", result)
        assertEquals(listOf("acc-first", "acc-second"), seenTokens)
        assertEquals(1, calls.size) // refreshed exactly once

        // If 401 keeps happening even after refresh, clears session and fails after 1 retry
        calls.clear()
        try {
            manager.withValidSession { throw UnauthorizedException() }
            fail("Expected AuthApiException")
        } catch (e: AuthApiException) {
            assertEquals(AuthErrorKind.SESSION_EXPIRED, e.kind)
        }
        assertEquals(1, calls.size)
        assertNull(manager.currentSession)
    }

    @Test
    fun errorMappingCoversSupabaseAuthCodesInEnglishAndHebrew() = runTest {
        val cases = listOf(
            Triple(400, """{"error_code":"invalid_credentials","msg":"Invalid login credentials"}""", AuthErrorKind.INVALID_CREDENTIALS),
            Triple(400, """{"error_code":"email_not_confirmed","msg":"Email not confirmed"}""", AuthErrorKind.EMAIL_NOT_CONFIRMED),
            Triple(422, """{"error_code":"user_already_exists","msg":"User already registered"}""", AuthErrorKind.USER_ALREADY_EXISTS),
            Triple(422, """{"error_code":"weak_password","msg":"Password should be at least 6 characters"}""", AuthErrorKind.WEAK_PASSWORD),
            Triple(429, """{"error_code":"over_email_send_rate_limit","msg":"For security purposes, you can only request this after 60 seconds"}""", AuthErrorKind.RATE_LIMITED),
            Triple(401, """{"error_code":"refresh_token_not_found","msg":"Invalid Refresh Token"}""", AuthErrorKind.SESSION_EXPIRED),
        )

        for ((httpCode, rawJson, expectedKind) in cases) {
            val (client, _) = fakeClient { httpCode to rawJson }
            val api = SupabaseAuthApi(baseUrl, anonKey, client)
            try {
                api.signIn("a@b.com", "wrong")
                fail("Expected AuthApiException for $expectedKind")
            } catch (e: AuthApiException) {
                assertEquals(expectedKind, e.kind)
                val en = AuthErrorMapper.userMessage(e, isHebrew = false)
                val he = AuthErrorMapper.userMessage(e, isHebrew = true)
                assertTrue("EN message non-blank for $expectedKind", en.isNotBlank())
                assertTrue("HE message non-blank for $expectedKind", he.isNotBlank())
                assertFalse("EN message should be plain words, not raw code", en.contains("error_code"))
            }
        }

        // Network error mapping
        val netEn = AuthErrorMapper.userMessage(IOException("timeout"), isHebrew = false)
        val netHe = AuthErrorMapper.userMessage(IOException("timeout"), isHebrew = true)
        assertTrue(netEn.contains("connection", ignoreCase = true))
        assertTrue(netHe.isNotBlank())
    }

    @Test
    fun fileSessionStoragePersistsAndClears() {
        val dir = tempFolder.newFolder("private")
        val store = FileSessionStorage(dir)
        assertNull(store.load())

        val session = AuthSession("tok1", "ref1", 1234567890L, "uid-9", "test@mikva.org")
        store.save(session)
        assertEquals(session, store.load())

        store.clear()
        assertNull(store.load())
    }
}
