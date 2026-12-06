package dev.yidy.mikva.full.data

import dev.yidy.mikva.BuildConfig
import dev.yidy.mikva.data.model.Minyan
import dev.yidy.mikva.data.model.NearbyPlacesRequest
import dev.yidy.mikva.data.model.Place
import dev.yidy.mikva.data.model.PlaceCategory
import dev.yidy.mikva.ui.FlavorInit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/**
 * Full-flavor Supabase endpoints:
 * - `rpc/links_near` (community groups covering a point)
 * - batched photo metadata for list thumbnails
 * - batched minyanim for Shabbat planner shuls
 * - `rpc/nearby_places` with arbitrary radius / optional category
 */
class FullSupabaseApi(
    supabaseUrl: String = BuildConfig.SUPABASE_URL,
    private val anonKey: String = BuildConfig.SUPABASE_ANON_KEY,
    client: OkHttpClient? = null,
) {
    private val baseUrl = supabaseUrl.trimEnd('/')
    private val httpClient: OkHttpClient = client ?: FlavorInit.fullHttpClient(baseUrl)

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        encodeDefaults = true
    }

    val isConfigured: Boolean
        get() = baseUrl.startsWith("https://") && anonKey.isNotBlank()

    /**
     * Mirrors `CommunityLinks.tsx`: `supabase.rpc('links_near', { p_lat: lat, p_lng: lng })`.
     */
    fun buildLinksNearRequest(lat: Double, lng: Double): Request {
        val payload = json.encodeToString(LinksNearRequest(lat = lat, lng = lng))
        val url = "$baseUrl/rest/v1/rpc/links_near".toHttpUrl()
        return baseRequest(url)
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()
    }

    suspend fun linksNear(lat: Double, lng: Double): List<CommunityLink> = withContext(Dispatchers.IO) {
        if (!isConfigured) return@withContext emptyList()
        executeAndDecode(buildLinksNearRequest(lat, lng))
    }

    suspend fun getPhotosForPlaces(placeIds: List<String>): Map<String, PlacePhotoRow> =
        withContext(Dispatchers.IO) {
            if (!isConfigured) return@withContext emptyMap()
            val sanitized = placeIds.distinct().take(100).filter { UUID_REGEX.matches(it) }
            if (sanitized.isEmpty()) return@withContext emptyMap()
            val url = "$baseUrl/rest/v1/places".toHttpUrl().newBuilder()
                .addQueryParameter("id", "in.(${sanitized.joinToString(",")})")
                .addQueryParameter("or", "(external_photo.not.is.null,photos.neq.{})")
                .addQueryParameter("select", "id,photos,external_photo")
                .build()
            val rows: List<PlacePhotoRow> = executeAndDecode(baseRequest(url).get().build())
            rows.associateBy { it.id }
        }

    suspend fun getMinyanimForPlaces(placeIds: List<String>): List<Minyan> =
        withContext(Dispatchers.IO) {
            if (!isConfigured) return@withContext emptyList()
            val sanitized = placeIds.distinct().take(50).filter { UUID_REGEX.matches(it) }
            if (sanitized.isEmpty()) return@withContext emptyList()
            val url = "$baseUrl/rest/v1/minyanim".toHttpUrl().newBuilder()
                .addQueryParameter("place_id", "in.(${sanitized.joinToString(",")})")
                .addQueryParameter("order", "sort.asc")
                .build()
            executeAndDecode(baseRequest(url).get().build())
        }

    suspend fun nearbyPlaces(
        lat: Double,
        lng: Double,
        radiusMeters: Int,
        category: PlaceCategory? = null,
    ): List<Place> = withContext(Dispatchers.IO) {
        if (!isConfigured) return@withContext emptyList()
        val payload = json.encodeToString(
            NearbyPlacesRequest(
                lat = lat,
                lng = lng,
                radiusM = radiusMeters.coerceIn(100, 30_000),
                category = category?.apiValue,
            )
        )
        val url = "$baseUrl/rest/v1/rpc/nearby_places".toHttpUrl()
        executeAndDecode(baseRequest(url).post(payload.toRequestBody(JSON_MEDIA_TYPE)).build())
    }

    private fun baseRequest(url: okhttp3.HttpUrl): Request.Builder {
        return Request.Builder()
            .url(url)
            .header("apikey", anonKey)
            .header("Authorization", "Bearer $anonKey")
            .header("Accept", "application/json")
    }

    private inline fun <reified T> executeAndDecode(request: Request): T {
        httpClient.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IOException("Supabase HTTP ${response.code}: ${body.take(300)}")
            }
            return json.decodeFromString(body)
        }
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val UUID_REGEX = Regex("^[0-9a-fA-F-]{32,36}$")

        @Volatile
        private var instance: FullSupabaseApi? = null

        fun shared(): FullSupabaseApi =
            instance ?: synchronized(this) {
                instance ?: FullSupabaseApi().also { instance = it }
            }
    }
}
