package dev.yidy.mikva.full.shabbat

import dev.yidy.mikva.BuildConfig
import dev.yidy.mikva.ui.FlavorInit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.Locale
import kotlin.math.cos

data class ReverseGeocodeResult(
    val areaName: String?,
    val streetAddress: String?,
)

data class GeocodedLocation(
    val id: String,
    val name: String,
    val lat: Double,
    val lng: Double,
)

@Serializable
private data class MapboxGeocodeResponse(
    val features: List<MapboxGeocodeFeature> = emptyList(),
)

@Serializable
private data class MapboxGeocodeFeature(
    val id: String = "",
    @SerialName("place_name") val placeName: String = "",
    val center: List<Double> = emptyList(),
    @SerialName("place_type") val placeType: List<String> = emptyList(),
    val context: List<MapboxContextItem> = emptyList(),
)

@Serializable
private data class MapboxContextItem(
    val id: String = "",
    val text: String = "",
)

@Serializable
private data class MapboxSearchBoxResponse(
    val features: List<MapboxSearchBoxFeature> = emptyList(),
)

@Serializable
private data class MapboxSearchBoxFeature(
    val geometry: MapboxGeometry? = null,
    val properties: MapboxHotelProperties? = null,
)

@Serializable
private data class MapboxGeometry(
    val coordinates: List<Double> = emptyList(),
)

@Serializable
private data class MapboxHotelProperties(
    @SerialName("mapbox_id") val mapboxId: String = "",
    val name: String = "",
    val address: String? = null,
)

/**
 * Hebcal Shabbat times API (`https://www.hebcal.com/shabbat`).
 */
class HebcalApi(
    private val client: OkHttpClient = FlavorInit.fullHttpClient(),
) {
    fun buildShabbatUrl(lat: Double, lng: Double, tzId: String? = null): okhttp3.HttpUrl {
        val builder = "https://www.hebcal.com/shabbat".toHttpUrl().newBuilder()
            .addQueryParameter("cfg", "json")
            .addQueryParameter("latitude", String.format(Locale.US, "%.4f", lat))
            .addQueryParameter("longitude", String.format(Locale.US, "%.4f", lng))
            .addQueryParameter("M", "on")
            .addQueryParameter("leyning", "off")
        if (!tzId.isNullOrBlank()) {
            builder.addQueryParameter("tzid", tzId)
        }
        return builder.build()
    }

    suspend fun fetchShabbatTimes(
        lat: Double,
        lng: Double,
        tzId: String? = null,
    ): ShabbatTimes = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(buildShabbatUrl(lat, lng, tzId))
            .header("Accept", "application/json")
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IOException("Hebcal HTTP ${response.code}")
            }
            ShabbatPlannerLogic.parseHebcalResponse(body)
        }
    }

    companion object {
        @Volatile
        private var instance: HebcalApi? = null

        fun shared(): HebcalApi =
            instance ?: synchronized(this) {
                instance ?: HebcalApi().also { instance = it }
            }
    }
}

/**
 * Mapbox geocoding & nearby hotel lookup mirroring `src/lib/geocoding.ts`.
 */
class MapboxSearchApi(
    private val token: String = BuildConfig.MAPBOX_TOKEN,
    private val client: OkHttpClient = FlavorInit.fullHttpClient(),
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    val isConfigured: Boolean
        get() = token.isNotBlank()

    suspend fun reverseGeocode(lat: Double, lng: Double): ReverseGeocodeResult? =
        withContext(Dispatchers.IO) {
            if (!isConfigured) return@withContext null
            val url = "https://api.mapbox.com/geocoding/v5/mapbox.places/$lng,$lat.json"
                .toHttpUrl().newBuilder()
                .addQueryParameter("access_token", token)
                .addQueryParameter("limit", "1")
                .addQueryParameter("language", "en")
                .build()
            val response = executeJson<MapboxGeocodeResponse>(url) ?: return@withContext null
            val feature = response.features.firstOrNull() ?: return@withContext null
            val area = feature.context.firstOrNull { it.id.startsWith("place.") }?.text
                ?: if ("place" in feature.placeType) feature.placeName.substringBefore(",").trim() else null
            val shortAddress = feature.placeName
                .split(",")
                .take(2)
                .joinToString(",")
                .trim()
                .takeIf { it.isNotEmpty() }
            ReverseGeocodeResult(areaName = area, streetAddress = shortAddress)
        }

    suspend fun searchAddress(
        query: String,
        proximityLat: Double? = null,
        proximityLng: Double? = null,
        limit: Int = 5,
    ): List<GeocodedLocation> = withContext(Dispatchers.IO) {
        if (!isConfigured || query.trim().length < 2) return@withContext emptyList()
        val encoded = okhttp3.HttpUrl.Builder()
            .scheme("https")
            .host("api.mapbox.com")
            .addPathSegment("geocoding")
            .addPathSegment("v5")
            .addPathSegment("mapbox.places")
            .addPathSegment("${query.trim()}.json")
            .addQueryParameter("access_token", token)
            .addQueryParameter("limit", limit.toString())
            .addQueryParameter("language", "en")
            .apply {
                if (proximityLat != null && proximityLng != null) {
                    addQueryParameter("proximity", "$proximityLng,$proximityLat")
                }
            }
            .build()
        val response = executeJson<MapboxGeocodeResponse>(encoded) ?: return@withContext emptyList()
        response.features.mapNotNull { f ->
            if (f.center.size < 2) return@mapNotNull null
            GeocodedLocation(
                id = f.id,
                name = f.placeName,
                lat = f.center[1],
                lng = f.center[0],
            )
        }
    }

    suspend fun hotelsNear(lat: Double, lng: Double, radiusMeters: Int = 2_000): List<NearbyHotel> =
        withContext(Dispatchers.IO) {
            if (!isConfigured) return@withContext emptyList()
            val dLat = radiusMeters / 111_320.0
            val cosLat = cos(Math.toRadians(lat)).coerceAtLeast(0.1)
            val dLng = radiusMeters / (111_320.0 * cosLat)
            val bbox = listOf(lng - dLng, lat - dLat, lng + dLng, lat + dLat)
                .joinToString(",") { String.format(Locale.US, "%.5f", it) }
            val url = "https://api.mapbox.com/search/searchbox/v1/category/hotel"
                .toHttpUrl().newBuilder()
                .addQueryParameter("access_token", token)
                .addQueryParameter("proximity", "$lng,$lat")
                .addQueryParameter("bbox", bbox)
                .addQueryParameter("limit", "25")
                .addQueryParameter("language", "en")
                .build()
            val response = executeJson<MapboxSearchBoxResponse>(url) ?: return@withContext emptyList()
            val seen = mutableSetOf<String>()
            response.features.mapNotNull { f ->
                val coords = f.geometry?.coordinates
                val props = f.properties
                if (coords == null || coords.size < 2 || props == null) return@mapNotNull null
                val name = props.name.trim()
                if (name.isEmpty() || ShabbatPlannerLogic.isGenericHotelName(name)) return@mapNotNull null
                val hLng = coords[0]
                val hLat = coords[1]
                val dist = ShabbatPlannerLogic.metersBetween(lat, lng, hLat, hLng)
                if (dist > radiusMeters || !seen.add(name)) return@mapNotNull null
                NearbyHotel(
                    id = props.mapboxId.ifBlank { "$hLat,$hLng" },
                    name = name,
                    address = props.address.orEmpty(),
                    lat = hLat,
                    lng = hLng,
                    distanceM = dist,
                )
            }.sortedBy { it.distanceM }
        }

    private inline fun <reified T> executeJson(url: okhttp3.HttpUrl): T? {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .get()
            .build()
        return runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body?.string().orEmpty()
                json.decodeFromString<T>(body)
            }
        }.getOrNull()
    }

    companion object {
        @Volatile
        private var instance: MapboxSearchApi? = null

        fun shared(): MapboxSearchApi =
            instance ?: synchronized(this) {
                instance ?: MapboxSearchApi().also { instance = it }
            }
    }
}
