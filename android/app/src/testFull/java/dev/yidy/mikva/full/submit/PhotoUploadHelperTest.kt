package dev.yidy.mikva.full.submit

import dev.yidy.mikva.data.auth.UnauthorizedException
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.random.Random

class PhotoUploadHelperTest {

    @Test
    fun photoObjectPathAndUrlsMatchSpec() {
        val suffix = PhotoUploadPaths.randomSuffix(Random(42))
        assertTrue("Suffix must be 6 lowercase alphanumeric chars: $suffix", Regex("^[a-z0-9]{6}$").matches(suffix))

        val path = PhotoUploadPaths.objectPath(
            userId = "user-abc-123",
            epochMillis = 1733500000123L,
            randomSuffix = "a1b2c3",
        )
        assertEquals("user-abc-123/1733500000123-a1b2c3.jpg", path)

        assertEquals(
            "https://example.supabase.co/storage/v1/object/mikvah-photos/user-abc-123/1733500000123-a1b2c3.jpg",
            PhotoUploadPaths.uploadUrl("https://example.supabase.co/", path),
        )
        assertEquals(
            "https://example.supabase.co/storage/v1/object/public/mikvah-photos/user-abc-123/1733500000123-a1b2c3.jpg",
            PhotoUploadPaths.publicUrl("https://example.supabase.co/", path),
        )
    }

    @Test
    fun scaledDimensionsCapMaxSideAt1600() {
        assertEquals(1600 to 1200, PhotoUploadPaths.scaledDimensions(4000, 3000))
        assertEquals(900 to 1600, PhotoUploadPaths.scaledDimensions(1800, 3200))
        assertEquals(800 to 600, PhotoUploadPaths.scaledDimensions(800, 600))
        assertEquals(1600 to 1600, PhotoUploadPaths.scaledDimensions(1600, 1600))
    }

    @Test
    fun storageUploaderSendsExpectedUrlHeadersAndReturnsPublicUrl() = runTest {
        var seenMethod = ""
        var seenUrl = ""
        var seenAuth = ""
        var seenContentType = ""
        var seenApikey = ""
        var responseCode = 200

        val client = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val req = chain.request()
                seenMethod = req.method
                seenUrl = req.url.toString()
                seenAuth = req.header("Authorization").orEmpty()
                seenContentType = req.body?.contentType()?.toString().orEmpty()
                seenApikey = req.header("apikey").orEmpty()
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(responseCode)
                    .message("HTTP $responseCode")
                    .body("""{"Key":"mikvah-photos/u1/1700000000000-xyz789.jpg"}""".toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()

        val uploader = PhotoStorageUploader(
            supabaseUrl = "https://example.supabase.co",
            anonKey = "anon-key",
            client = client,
            clockMs = { 1700000000000L },
            suffixGenerator = { "xyz789" },
        )

        val publicUrl = uploader.uploadJpeg(
            jpegBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte()),
            userId = "u1",
            accessToken = "jwt-token",
        )

        assertEquals("POST", seenMethod)
        assertEquals(
            "https://example.supabase.co/storage/v1/object/mikvah-photos/u1/1700000000000-xyz789.jpg",
            seenUrl,
        )
        assertEquals("Bearer jwt-token", seenAuth)
        assertEquals("anon-key", seenApikey)
        assertTrue(seenContentType.startsWith("image/jpeg"))
        assertEquals(
            "https://example.supabase.co/storage/v1/object/public/mikvah-photos/u1/1700000000000-xyz789.jpg",
            publicUrl,
        )

        responseCode = 401
        try {
            uploader.uploadJpeg(byteArrayOf(1, 2, 3), "u1", "expired")
            fail("Expected UnauthorizedException")
        } catch (_: UnauthorizedException) {
            // expected
        }
    }
}
