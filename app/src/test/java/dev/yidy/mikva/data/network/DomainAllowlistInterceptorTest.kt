package dev.yidy.mikva.data.network

import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException

class DomainAllowlistInterceptorTest {

    private fun testClient(allowedHosts: Set<String>): OkHttpClient {
        return OkHttpClient.Builder()
            .addInterceptor(DomainAllowlistInterceptor(allowedHosts))
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("{}".toResponseBody())
                    .build()
            }
            .build()
    }

    @Test
    fun allowsConfiguredSupabaseHttpsHost() {
        val hosts = DomainAllowlistInterceptor.allowedHostsFor("https://example.supabase.co")
        val client = testClient(hosts)
        val response = client.newCall(
            Request.Builder().url("https://example.supabase.co/rest/v1/hechshers").build()
        ).execute()
        assertEquals(200, response.code)
    }

    @Test
    fun blocksDisallowedDomain() {
        val hosts = DomainAllowlistInterceptor.allowedHostsFor("https://example.supabase.co")
        val client = testClient(hosts)
        try {
            client.newCall(Request.Builder().url("https://google.com/").build()).execute()
            fail("Expected IOException for disallowed host")
        } catch (e: IOException) {
            assertTrue(e.message.orEmpty().contains("non-allowlisted"))
        }
    }

    @Test
    fun blocksCleartextHttpEvenForAllowedHost() {
        val hosts = DomainAllowlistInterceptor.allowedHostsFor("https://example.supabase.co")
        val client = testClient(hosts)
        try {
            client.newCall(
                Request.Builder().url("http://example.supabase.co/rest/v1/hechshers").build()
            ).execute()
            fail("Expected IOException for HTTP")
        } catch (e: IOException) {
            assertTrue(e.message.orEmpty().contains("non-HTTPS"))
        }
    }
}
