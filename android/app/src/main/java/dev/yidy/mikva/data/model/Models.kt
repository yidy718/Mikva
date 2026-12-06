package dev.yidy.mikva.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

enum class PlaceCategory(val apiValue: String) {
    MIKVAH("mikvah"),
    SHUL("shul"),
    FOOD("food"),
    KEVER("kever"),
    HACHNASAT_ORCHIM("hachnasat_orchim");

    companion object {
        fun fromApi(value: String?): PlaceCategory? =
            entries.firstOrNull { it.apiValue == value }
    }
}

enum class MikvahForFilter {
    ALL,
    WOMEN,
    MEN
}

/** A city / town / neighborhood from mikva.yidy.dev/api/towns, with how many places we have there. */
@Serializable
data class Town(
    val label: String,
    val name: String = "",
    val type: String = "place",
    val lat: Double,
    val lng: Double,
    @SerialName("radius_m") val radiusM: Int = 12_000,
    val count: Int = 0,
)

@Serializable
data class TownsResponse(val towns: List<Town> = emptyList())

@Serializable
data class ExternalPhoto(
    val url: String = "",
    val credit: String = "",
    val link: String? = null,
)

@Serializable
data class Place(
    val id: String,
    val category: String,
    @SerialName("name_en") val nameEn: String = "",
    @SerialName("name_he") val nameHe: String? = null,
    val address: String? = null,
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val phone: String? = null,
    val website: String? = null,
    @SerialName("mikvah_type") val mikvahType: String? = null,
    @SerialName("food_types") val foodTypes: List<String>? = null,
    @SerialName("meat_dairy") val meatDairy: String? = null,
    @SerialName("kosher_tags") val kosherTags: List<String>? = null,
    @SerialName("hechsher_ids") val hechsherIds: List<String>? = null,
    @SerialName("hechsher_other") val hechsherOther: String? = null,
    val nusach: String? = null,
    @SerialName("hours_of_operation") val hoursOfOperation: JsonElement? = null,
    @SerialName("shabbat_meals") val shabbatMeals: String? = null,
    @SerialName("distance_m") val distanceM: Double? = null,
    // Extra fields returned by GET /rest/v1/places?id=eq.<id>&select=*
    @SerialName("mens_mikvah") val mensMikvah: Boolean? = null,
    @SerialName("mens_mikvah_when") val mensMikvahWhen: List<String>? = null,
    @SerialName("mens_mikvah_notes") val mensMikvahNotes: String? = null,
    val yahrzeit: String? = null,
    @SerialName("kever_type") val keverType: String? = null,
    @SerialName("ho_type") val hoType: String? = null,
    @SerialName("directions_parking") val directionsParking: String? = null,
    @SerialName("accessibility_info") val accessibilityInfo: String? = null,
    @SerialName("price_info") val priceInfo: String? = null,
    val description: String? = null,
    val notes: String? = null,
    val photos: List<String>? = null,
    @SerialName("external_photo") val externalPhoto: ExternalPhoto? = null,
    @SerialName("city_id") val cityId: Long? = null,
    @SerialName("neighborhood_id") val neighborhoodId: Long? = null,
) {
    val placeCategory: PlaceCategory?
        get() = PlaceCategory.fromApi(category)

    fun displayName(preferHebrew: Boolean): String {
        return if (preferHebrew) {
            nameHe?.takeIf { it.isNotBlank() } ?: nameEn.takeIf { it.isNotBlank() } ?: ""
        } else {
            nameEn.takeIf { it.isNotBlank() } ?: nameHe?.takeIf { it.isNotBlank() } ?: ""
        }
    }

    fun secondaryName(preferHebrew: Boolean): String? {
        val primary = displayName(preferHebrew)
        val other = if (preferHebrew) nameEn else nameHe
        return other?.takeIf { it.isNotBlank() && it != primary }
    }
}

@Serializable
data class Minyan(
    val id: String? = null,
    @SerialName("place_id") val placeId: String? = null,
    val prayer: String,
    val days: List<Int> = emptyList(),
    @SerialName("time_type") val timeType: String = "fixed",
    @SerialName("fixed_time") val fixedTime: String? = null,
    val zman: String? = null,
    @SerialName("offset_minutes") val offsetMinutes: Int = 0,
    val notes: String? = null,
    val sort: Int = 0,
)

@Serializable
data class Hechsher(
    val id: String,
    val name: String,
    @SerialName("short_name") val shortName: String? = null,
    @SerialName("logo_url") val logoUrl: String? = null,
) {
    fun displayLabel(): String {
        return if (!shortName.isNullOrBlank() && shortName != name) {
            "$shortName ($name)"
        } else {
            name
        }
    }

    fun compactLabel(): String = shortName?.takeIf { it.isNotBlank() } ?: name
}

@Serializable
data class NearbyPlacesRequest(
    @SerialName("p_lat") val lat: Double,
    @SerialName("p_lng") val lng: Double,
    @SerialName("p_radius_m") val radiusM: Int,
    @SerialName("p_category") val category: String? = null,
)

/** A city or neighborhood row from `public.areas` / `rpc/area_counts` (GeoNames). */
@Serializable
data class Area(
    val id: Long,
    val kind: String, // "city" | "neighborhood"
    val name: String,
    @SerialName("name_he") val nameHe: String? = null,
    @SerialName("country_code") val countryCode: String? = null,
    val admin1: String? = null,
    @SerialName("city_id") val cityId: Long? = null,
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val places: Int = 0,
) {
    val isCity: Boolean
        get() = kind == "city"

    val isNeighborhood: Boolean
        get() = kind == "neighborhood"
}

@Serializable
data class AreaCountsRequest(
    @SerialName("p_category") val category: String? = null,
    @SerialName("p_country") val country: String? = null,
    @SerialName("p_city") val city: Long? = null,
)
