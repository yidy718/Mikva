package dev.yidy.mikva.data.network

import dev.yidy.mikva.BuildConfig
import dev.yidy.mikva.data.model.Hechsher
import dev.yidy.mikva.data.model.Minyan
import dev.yidy.mikva.data.model.NearbyPlacesRequest
import dev.yidy.mikva.data.model.Place
import dev.yidy.mikva.data.model.Town
import dev.yidy.mikva.data.model.TownsResponse
import dev.yidy.mikva.data.model.PlaceCategory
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
import java.util.concurrent.TimeUnit

class SupabaseApi(
    supabaseUrl: String,
    private val anonKey: String,
    client: OkHttpClient? = null,
) {
    private val baseUrl = supabaseUrl.trimEnd('/')

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        encodeDefaults = true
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

    suspend fun nearbyPlaces(
        lat: Double,
        lng: Double,
        radiusMeters: Int = 30_000,
        category: PlaceCategory? = null,
    ): List<Place> = withContext(Dispatchers.IO) {
        requireConfigured()
        val clampedRadius = radiusMeters.coerceIn(100, 30_000)
        val payload = json.encodeToString(
            NearbyPlacesRequest(
                lat = lat,
                lng = lng,
                radiusM = clampedRadius,
                category = category?.apiValue,
            )
        )
        val url = "$baseUrl/rest/v1/rpc/nearby_places".toHttpUrl()
        val request = baseRequest(url)
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        executeAndDecode(request)
    }

    /**
     * Cities / towns / neighborhoods matching [query], from our own site (mikva.yidy.dev/api/towns), which asks
     * Mapbox server-side and adds how many places we have in each. No Supabase key is sent there.
     */
    suspend fun searchTowns(query: String, hebrew: Boolean): List<Town> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.length < 2) return@withContext emptyList()
        val url = "${BuildConfig.MIKVA_SITE_URL.trimEnd('/')}/api/towns".toHttpUrl().newBuilder()
            .addQueryParameter("q", q.take(80))
            .addQueryParameter("lang", if (hebrew) "he" else "en")
            .build()
        val request = Request.Builder().url(url).header("Accept", "application/json").get().build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Town lookup failed: HTTP ${response.code}")
            json.decodeFromString<TownsResponse>(response.body?.string().orEmpty()).towns
        }
    }

    suspend fun getPlace(id: String): Place? = withContext(Dispatchers.IO) {
        requireConfigured()
        val url = "$baseUrl/rest/v1/places".toHttpUrl().newBuilder()
            .addQueryParameter("id", "eq.$id")
            .addQueryParameter("select", "*")
            .build()
        val request = baseRequest(url).get().build()
        val places: List<Place> = executeAndDecode(request)
        places.firstOrNull()
    }

    suspend fun getShulMensMikvahInfo(shulIds: List<String>): Map<String, Place> =
        withContext(Dispatchers.IO) {
            requireConfigured()
            if (shulIds.isEmpty()) return@withContext emptyMap()
            val sanitized = shulIds.take(100).filter { UUID_REGEX.matches(it) }
            if (sanitized.isEmpty()) return@withContext emptyMap()
            val url = "$baseUrl/rest/v1/places".toHttpUrl().newBuilder()
                .addQueryParameter("id", "in.(${sanitized.joinToString(",")})")
                .addQueryParameter("mens_mikvah", "eq.true")
                .addQueryParameter("select", "id,category,name_en,mens_mikvah,mens_mikvah_when,mens_mikvah_notes")
                .build()
            val request = baseRequest(url).get().build()
            val rows: List<Place> = executeAndDecode(request)
            rows.associateBy { it.id }
        }

    suspend fun getMinyanim(placeId: String): List<Minyan> = withContext(Dispatchers.IO) {
        requireConfigured()
        val url = "$baseUrl/rest/v1/minyanim".toHttpUrl().newBuilder()
            .addQueryParameter("place_id", "eq.$placeId")
            .addQueryParameter("order", "sort.asc")
            .build()
        val request = baseRequest(url).get().build()
        executeAndDecode(request)
    }

    suspend fun getHechshers(): List<Hechsher> = withContext(Dispatchers.IO) {
        requireConfigured()
        val url = "$baseUrl/rest/v1/hechshers".toHttpUrl().newBuilder()
            .addQueryParameter("select", "id,name,short_name,logo_url")
            .build()
        val request = baseRequest(url).get().build()
        executeAndDecode(request)
    }

    suspend fun searchPlaces(
        query: String,
        category: PlaceCategory? = null,
        town: String? = null,
        limit: Int = 40,
    ): List<Place> = withContext(Dispatchers.IO) {
        requireConfigured()
        val cleanedQuery = query.replace(Regex("[%_,()]"), " ").trim()
        val cleanedTown = town?.replace(Regex("[%_,()]"), " ")?.trim().orEmpty()
        if (cleanedQuery.isEmpty() && cleanedTown.isEmpty()) return@withContext emptyList()

        val selectFields = "id,category,name_en,name_he,address,latitude,longitude,phone,website," +
            "mikvah_type,food_types,meat_dairy,kosher_tags,hechsher_ids,hechsher_other," +
            "nusach,mens_mikvah,mens_mikvah_when,mens_mikvah_notes,yahrzeit,kever_type," +
            "ho_type,hours_of_operation,shabbat_meals,directions_parking" +
            if (!BuildConfig.IS_KOSHER_FLAVOR) ",photos,external_photo" else ""
        val urlBuilder = "$baseUrl/rest/v1/places".toHttpUrl().newBuilder()
            .addQueryParameter("status", "eq.approved")
            .addQueryParameter("select", selectFields)
            .addQueryParameter("limit", limit.coerceIn(1, 100).toString())

        if (cleanedQuery.isNotEmpty() && cleanedTown.isEmpty()) {
            // Search by name or address so users searching a town name in the main box also find results
            urlBuilder.addQueryParameter(
                "or",
                "(name_en.ilike.*$cleanedQuery*,name_he.ilike.*$cleanedQuery*,address.ilike.*$cleanedQuery*)"
            )
        } else if (cleanedQuery.isNotEmpty()) {
            urlBuilder.addQueryParameter(
                "or",
                "(name_en.ilike.*$cleanedQuery*,name_he.ilike.*$cleanedQuery*)"
            )
        }
        if (cleanedTown.isNotEmpty()) {
            urlBuilder.addQueryParameter("address", "ilike.*$cleanedTown*")
        }
        if (category != null) {
            urlBuilder.addQueryParameter("category", "eq.${category.apiValue}")
        }

        val request = baseRequest(urlBuilder.build()).get().build()
        executeAndDecode(request)
    }

    private fun requireConfigured() {
        if (!isConfigured) {
            throw IOException("Supabase URL / anon key not configured in local.properties")
        }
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
    }
}
