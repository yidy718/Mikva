package dev.yidy.mikva.data.areas

import dev.yidy.mikva.data.model.Area
import dev.yidy.mikva.data.model.Place
import dev.yidy.mikva.data.model.PlaceCategory
import kotlinx.serialization.json.Json
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class CountryCityGroup(
    val countryCode: String,
    val displayName: String,
    val totalPlaces: Int,
    val cities: List<Area>,
    val isUserCountry: Boolean,
)

data class NeighborhoodCount(
    val area: Area,
    val count: Int,
)

/**
 * Pure domain logic for "Browse by city" matching the website's `src/lib/areas.ts`,
 * `src/app/(main)/cities/page.tsx`, and `src/app/(main)/cities/[id]/page.tsx`.
 */
object AreaBrowseLogic {

    private const val EARTH_RADIUS_M = 6_371_000.0
    private const val MAX_USER_COUNTRY_MATCH_DISTANCE_M = 300_000.0

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    /** Parses a JSON array returned by `POST /rest/v1/rpc/area_counts`. */
    fun parseAreaCounts(rawJson: String): List<Area> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) return emptyList()
        return json.decodeFromString(trimmed)
    }

    /**
     * Hebrew UI shows `name_he` when non-blank, otherwise `name`.
     * English UI always shows `name`.
     */
    fun areaDisplayName(area: Area, isHebrew: Boolean): String {
        return if (isHebrew) {
            area.nameHe?.trim()?.takeIf { it.isNotEmpty() } ?: area.name
        } else {
            area.name
        }
    }

    /**
     * For US cities with a non-blank `admin1` (state), returns `", <admin1>"`; otherwise `null`.
     */
    fun cityAdmin1Suffix(city: Area): String? {
        if (!city.countryCode.equals("US", ignoreCase = true)) return null
        val state = city.admin1?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return ", $state"
    }

    /** Full display label for a city row on the Browse screen (including `, <admin1>` for US). */
    fun cityListLabel(city: Area, isHebrew: Boolean): String {
        val base = areaDisplayName(city, isHebrew)
        val suffix = cityAdmin1Suffix(city)
        return if (suffix != null) "$base$suffix" else base
    }

    /** Localized country display name via `java.util.Locale` from ISO-3166 alpha-2 code. */
    fun countryDisplayName(countryCode: String?, isHebrew: Boolean): String {
        val code = countryCode?.trim()?.uppercase(Locale.US).orEmpty()
        if (code.isEmpty()) return ""
        val uiLocale = if (isHebrew) Locale.forLanguageTag("he") else Locale.ENGLISH
        val display = runCatching { Locale.Builder().setRegion(code).build().getDisplayCountry(uiLocale) }
            .getOrDefault("")
        return display.takeIf { it.isNotBlank() } ?: code
    }

    /** Plural kind name matching `cities.kinds.*` on the website. */
    fun categoryPluralLabel(category: PlaceCategory, isHebrew: Boolean): String = when (category) {
        PlaceCategory.MIKVAH -> if (isHebrew) "מקוואות" else "Mikvahs"
        PlaceCategory.SHUL -> if (isHebrew) "בתי כנסת" else "Shuls"
        PlaceCategory.FOOD -> if (isHebrew) "אוכל כשר" else "Kosher food"
        PlaceCategory.KEVER -> if (isHebrew) "קברי צדיקים" else "Kivrei Tzadikim"
        PlaceCategory.HACHNASAT_ORCHIM -> if (isHebrew) "הכנסת אורחים" else "Hachnasat Orchim"
    }

    /** City screen headline: e.g. `"Shuls in Brooklyn"` / `"בתי כנסת בברוקלין"`. */
    fun cityScreenTitle(category: PlaceCategory, city: Area, isHebrew: Boolean): String {
        val kindPlural = categoryPluralLabel(category, isHebrew)
        val cityName = areaDisplayName(city, isHebrew)
        return if (isHebrew) "$kindPlural ב$cityName" else "$kindPlural in $cityName"
    }

    /** City screen subtitle: `"state, country · N places"` (suppresses `admin1` when equal to city name). */
    fun cityScreenSubtitle(city: Area, count: Int, isHebrew: Boolean): String {
        val adminPart = city.admin1?.trim()?.takeIf {
            it.isNotEmpty() && !it.equals(city.name.trim(), ignoreCase = true)
        }
        val countryPart = countryDisplayName(city.countryCode, isHebrew).takeIf { it.isNotEmpty() }
        val locationPart = listOfNotNull(adminPart, countryPart).joinToString(", ")
        val countPart = formatPlaceCount(count, isHebrew)
        return if (locationPart.isNotEmpty()) "$locationPart · $countPart" else countPart
    }

    fun formatPlaceCount(count: Int, isHebrew: Boolean): String = when {
        isHebrew && count == 1 -> "מקום אחד"
        isHebrew -> "$count מקומות"
        count == 1 -> "1 place"
        else -> "$count places"
    }

    /**
     * Local filter over cached city rows: matches city name, Hebrew name, admin1 (state/district),
     * or localized country name (in both active UI language and English).
     */
    fun filterCities(cities: List<Area>, query: String, isHebrew: Boolean): List<Area> {
        val onlyCities = cities.filter { it.isCity }
        val needle = query.trim().lowercase(Locale.ROOT)
        if (needle.isEmpty()) return onlyCities
        val countryNameCache = mutableMapOf<String, Pair<String, String>>()
        return onlyCities.filter { city ->
            if (city.name.lowercase(Locale.ROOT).contains(needle)) return@filter true
            if (city.nameHe?.lowercase(Locale.ROOT)?.contains(needle) == true) return@filter true
            if (city.admin1?.lowercase(Locale.ROOT)?.contains(needle) == true) return@filter true
            val cc = city.countryCode?.trim()?.uppercase(Locale.US).orEmpty()
            if (cc.isNotEmpty()) {
                val (primary, secondary) = countryNameCache.getOrPut(cc) {
                    countryDisplayName(cc, isHebrew).lowercase(Locale.ROOT) to
                        countryDisplayName(cc, !isHebrew).lowercase(Locale.ROOT)
                }
                if (primary.contains(needle) || secondary.contains(needle)) return@filter true
            }
            false
        }
    }

    /**
     * Groups cities by ISO-2 country code, orders cities within each country by `places desc`,
     * and orders countries by total places desc with [userCountryCode] placed first when present.
     */
    fun groupByCountry(
        cities: List<Area>,
        userCountryCode: String?,
        isHebrew: Boolean,
    ): List<CountryCityGroup> {
        val normalizedUserCc = normalizeCountryCode(userCountryCode)
        val byCountry = cities
            .filter { it.isCity }
            .groupBy { it.countryCode?.trim()?.uppercase(Locale.US).orEmpty() }

        return byCountry.entries
            .map { (cc, list) ->
                val sortedCities = list.sortedWith(
                    compareByDescending<Area> { it.places }
                        .thenBy { areaDisplayName(it, isHebrew).lowercase(Locale.ROOT) }
                )
                CountryCityGroup(
                    countryCode = cc,
                    displayName = countryDisplayName(cc, isHebrew),
                    totalPlaces = sortedCities.sumOf { it.places },
                    cities = sortedCities,
                    isUserCountry = normalizedUserCc != null && cc == normalizedUserCc,
                )
            }
            .sortedWith(
                compareByDescending<CountryCityGroup> { it.isUserCountry }
                    .thenByDescending { it.totalPlaces }
                    .thenBy { it.displayName.lowercase(Locale.ROOT) }
            )
    }

    /**
     * Determines the user's ISO-2 country code from the last known location (by nearest city
     * within 300 km in [cities]), falling back to the phone locale's country code.
     */
    fun detectUserCountryCode(
        cities: List<Area>,
        userLat: Double?,
        userLng: Double?,
        localeCountry: String? = Locale.getDefault().country,
    ): String? {
        if (userLat != null && userLng != null && cities.isNotEmpty()) {
            var nearestCc: String? = null
            var nearestDist = Double.MAX_VALUE
            for (city in cities) {
                if (!city.isCity) continue
                val cc = normalizeCountryCode(city.countryCode) ?: continue
                val dist = haversineMeters(userLat, userLng, city.latitude, city.longitude)
                if (dist < nearestDist) {
                    nearestDist = dist
                    nearestCc = cc
                }
            }
            if (nearestCc != null && nearestDist <= MAX_USER_COUNTRY_MATCH_DISTANCE_M) {
                return nearestCc
            }
        }
        return normalizeCountryCode(localeCountry)
    }

    /**
     * Counts places per neighborhood in a city, returning only neighborhoods that have >= 1 place,
     * sorted by count desc then name asc (matching `cities/[id]/page.tsx`).
     */
    fun countNeighborhoods(
        places: List<Place>,
        neighborhoods: List<Area>,
    ): List<NeighborhoodCount> {
        val counts = mutableMapOf<Long, Int>()
        for (place in places) {
            val nid = place.neighborhoodId ?: continue
            counts[nid] = (counts[nid] ?: 0) + 1
        }
        if (counts.isEmpty()) return emptyList()
        return neighborhoods
            .asSequence()
            .filter { it.isNeighborhood }
            .distinctBy { it.id }
            .mapNotNull { hood ->
                val c = counts[hood.id] ?: return@mapNotNull null
                if (c <= 0) null else NeighborhoodCount(area = hood, count = c)
            }
            .sortedWith(
                compareByDescending<NeighborhoodCount> { it.count }
                    .thenBy { it.area.name.lowercase(Locale.ROOT) }
            )
            .toList()
    }

    fun filterPlacesByNeighborhood(places: List<Place>, neighborhoodId: Long?): List<Place> {
        if (neighborhoodId == null) return places
        return places.filter { it.neighborhoodId == neighborhoodId }
    }

    /**
     * Secondary line for a place inside a city list: `"Neighborhood · Address"` when viewing All
     * neighborhoods, or just `"Address"` when a specific neighborhood filter chip is active.
     */
    fun placeSubtitleInCity(
        place: Place,
        neighborhoodsById: Map<Long, Area>,
        selectedNeighborhoodId: Long?,
        isHebrew: Boolean,
    ): String {
        val hoodName = if (selectedNeighborhoodId == null) {
            place.neighborhoodId?.let { neighborhoodsById[it] }?.let { areaDisplayName(it, isHebrew) }
        } else {
            null
        }
        val address = place.address?.trim()?.takeIf { it.isNotEmpty() }
        return listOfNotNull(hoodName, address).joinToString(" · ")
    }

    private fun normalizeCountryCode(code: String?): String? {
        val trimmed = code?.trim()?.uppercase(Locale.US) ?: return null
        return trimmed.takeIf { it.length == 2 && it.all { ch -> ch in 'A'..'Z' } }
    }

    internal fun haversineMeters(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val rLat1 = Math.toRadians(lat1)
        val rLat2 = Math.toRadians(lat2)
        val a = sin(dLat / 2).pow(2) + cos(rLat1) * cos(rLat2) * sin(dLng / 2).pow(2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return EARTH_RADIUS_M * c
    }
}
