package dev.yidy.mikva.full.data

import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CommunityLinksQueryTest {

    @Test
    fun buildsExactLinksNearRpcRequest() {
        val api = FullSupabaseApi(
            supabaseUrl = "https://example.supabase.co",
            anonKey = "anon-key-123",
            client = OkHttpClient(),
        )
        val req = api.buildLinksNearRequest(lat = 51.2194, lng = 4.4025)
        assertEquals("POST", req.method)
        assertEquals("https://example.supabase.co/rest/v1/rpc/links_near", req.url.toString())
        assertEquals("anon-key-123", req.header("apikey"))
        assertEquals("Bearer anon-key-123", req.header("Authorization"))

        val buf = Buffer()
        req.body!!.writeTo(buf)
        val bodyStr = buf.readUtf8()
        assertTrue("Expected p_lat in body: $bodyStr", bodyStr.contains("\"p_lat\":51.2194"))
        assertTrue("Expected p_lng in body: $bodyStr", bodyStr.contains("\"p_lng\":4.4025"))
    }

    @Test
    fun decodesAllCommunityLinkKinds() = runBlocking {
        var capturedRequest: Request? = null
        val responseJson = """
            [
              {"id":"1","name":"Antwerp Visitors","url":"https://chat.whatsapp.com/abc","kind":"whatsapp","area_name":"Antwerp","note":"Minyanim & meals"},
              {"id":"2","name":"Kosher Alerts","url":"https://t.me/kosheralerts","kind":"telegram","area_name":"Antwerp"},
              {"id":"3","name":"Community Board","url":"https://facebook.com/groups/antwerp","kind":"facebook"},
              {"id":"4","name":"Shul Directory","url":"https://example.org","kind":"website"},
              {"id":"5","name":"More Info","url":"https://example.net","kind":"other"}
            ]
        """.trimIndent()

        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                capturedRequest = chain.request()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(responseJson.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val api = FullSupabaseApi(
            supabaseUrl = "https://example.supabase.co",
            anonKey = "anon-key-123",
            client = client,
        )

        val links = api.linksNear(51.2194, 4.4025)
        assertEquals("https://example.supabase.co/rest/v1/rpc/links_near", capturedRequest?.url.toString())
        assertEquals(5, links.size)
        assertEquals("whatsapp", links[0].kind)
        assertEquals("Antwerp", links[0].areaName)
        assertEquals("Minyanim & meals", links[0].note)
        assertEquals("telegram", links[1].kind)
        assertEquals("facebook", links[2].kind)
        assertEquals("website", links[3].kind)
        assertEquals("other", links[4].kind)
    }
}
