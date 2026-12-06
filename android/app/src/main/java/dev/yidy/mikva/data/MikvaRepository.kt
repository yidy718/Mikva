package dev.yidy.mikva.data

import dev.yidy.mikva.data.model.Town
import dev.yidy.mikva.data.search.SearchRanking
import dev.yidy.mikva.data.cache.CachedAreaCounts
import dev.yidy.mikva.data.cache.MemoryOfflineCache
import dev.yidy.mikva.data.cache.OfflineCache
import dev.yidy.mikva.data.model.Area
import dev.yidy.mikva.data.model.Hechsher
import dev.yidy.mikva.data.model.MikvahForFilter
import dev.yidy.mikva.data.model.Minyan
import dev.yidy.mikva.data.model.Place
import dev.yidy.mikva.data.model.PlaceCategory
import dev.yidy.mikva.data.network.SupabaseApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class DataResult<T>(
    val data: T,
    val fromCache: Boolean = false,
    val errorMessage: String? = null,
)

data class PlaceDetails(
    val place: Place,
    val minyanim: List<Minyan>,
    val hechshers: Map<String, Hechsher>,
    val fromCache: Boolean = false,
)

data class CitySummary(
    val city: Area,
    val neighborhoods: List<Area>,
    val kindCounts: Map<PlaceCategory, Int>,
)

class MikvaRepository(
    private val api: SupabaseApi,
    private val cache: OfflineCache = MemoryOfflineCache(),
) {
    @Volatile
    private var hechshersMemory: Map<String, Hechsher>? = null

    private val areaCountsMemory = ConcurrentHashMap<PlaceCategory, CachedAreaCounts>()
    private val citySummaryMemory = ConcurrentHashMap<Long, CitySummary>()
    private val cityPlacesMemory = ConcurrentHashMap<Pair<Long, PlaceCategory>, List<Place>>()

    suspend fun getHechshers(forceRefresh: Boolean = false): Map<String, Hechsher> {
        if (!forceRefresh) {
            hechshersMemory?.let { return it }
            val cached = cache.loadHechshers()
            if (cached != null && System.currentTimeMillis() - cached.savedAtMs < HECHSHER_TTL_MS) {
                return cached.hechshers.associateBy { it.id }.also { hechshersMemory = it }
            }
        }
        return try {
            val list = api.getHechshers()
            cache.saveHechshers(list)
            list.associateBy { it.id }.also { hechshersMemory = it }
        } catch (_: Exception) {
            val fallback = cache.loadHechshers()?.hechshers?.associateBy { it.id } ?: emptyMap()
            hechshersMemory ?: fallback
        }
    }

    suspend fun nearbyPlaces(
        lat: Double,
        lng: Double,
        category: PlaceCategory?,
        radiusMeters: Int = 30_000,
        mikvahFor: MikvahForFilter = MikvahForFilter.ALL,
    ): DataResult<List<Place>> {
        return try {
            val places = fetchNearbyOnline(lat, lng, category, radiusMeters, mikvahFor)
            if (mikvahFor == MikvahForFilter.ALL) {
                cache.saveNearby(category, lat, lng, places)
            }
            DataResult(data = places, fromCache = false)
        } catch (e: Exception) {
            val cached = cache.loadNearby(category)
            if (cached != null) {
                val filtered = filterMikvahCached(cached.places, category, mikvahFor)
                DataResult(data = filtered, fromCache = true, errorMessage = e.message)
            } else {
                DataResult(data = emptyList(), fromCache = false, errorMessage = e.message)
            }
        }
    }

    private suspend fun fetchNearbyOnline(
        lat: Double,
        lng: Double,
        category: PlaceCategory?,
        radiusMeters: Int,
        mikvahFor: MikvahForFilter,
    ): List<Place> = coroutineScope {
        if (category == PlaceCategory.MIKVAH && mikvahFor == MikvahForFilter.MEN) {
            val mikvahsDeferred = async { api.nearbyPlaces(lat, lng, radiusMeters, PlaceCategory.MIKVAH) }
            val shulsDeferred = async { api.nearbyPlaces(lat, lng, radiusMeters, PlaceCategory.SHUL) }
            val mikvahs = mikvahsDeferred.await()
                .filter { it.mikvahType == "men_only" || it.mikvahType == "separate_hours" }
            val shuls = shulsDeferred.await()
            val withMens = runCatching { api.getShulMensMikvahInfo(shuls.map { it.id }) }
                .getOrDefault(emptyMap())
            val shulsWithMikvah = shuls.mapNotNull { s ->
                val info = withMens[s.id] ?: return@mapNotNull null
                s.copy(
                    mensMikvah = true,
                    mensMikvahWhen = info.mensMikvahWhen,
                    mensMikvahNotes = info.mensMikvahNotes,
                )
            }
            (mikvahs + shulsWithMikvah).sortedBy { it.distanceM ?: Double.MAX_VALUE }
        } else {
            val rows = api.nearbyPlaces(lat, lng, radiusMeters, category)
            val enriched = if (category == PlaceCategory.SHUL && rows.isNotEmpty()) {
                val withMens = runCatching { api.getShulMensMikvahInfo(rows.map { it.id }) }
                    .getOrDefault(emptyMap())
                rows.map { s ->
                    val info = withMens[s.id]
                    if (info != null) {
                        s.copy(
                            mensMikvah = true,
                            mensMikvahWhen = info.mensMikvahWhen,
                            mensMikvahNotes = info.mensMikvahNotes,
                        )
                    } else s
                }
            } else {
                rows
            }
            filterMikvahCached(enriched, category, mikvahFor)
        }
    }

    private fun filterMikvahCached(
        places: List<Place>,
        category: PlaceCategory?,
        mikvahFor: MikvahForFilter,
    ): List<Place> {
        if (category != PlaceCategory.MIKVAH || mikvahFor == MikvahForFilter.ALL) return places
        return when (mikvahFor) {
            MikvahForFilter.WOMEN -> places.filter {
                it.mikvahType == "women_only" || it.mikvahType == "separate_hours"
            }
            MikvahForFilter.MEN -> places.filter {
                it.mikvahType == "men_only" || it.mikvahType == "separate_hours" || it.mensMikvah == true
            }
            MikvahForFilter.ALL -> places
        }
    }

    suspend fun getPlaceDetails(
        placeId: String,
        fallbackPlace: Place? = null,
    ): PlaceDetails? = coroutineScope {
        val hechshersDeferred = async { getHechshers() }
        val placeResult = runCatching { api.getPlace(placeId) }
        val placeFromNet = placeResult.getOrNull()
        val place: Place?
        val fromCache: Boolean

        if (placeFromNet != null) {
            val merged = if (fallbackPlace?.distanceM != null && placeFromNet.distanceM == null) {
                placeFromNet.copy(distanceM = fallbackPlace.distanceM)
            } else placeFromNet
            cache.savePlace(merged)
            place = merged
            fromCache = false
        } else {
            val cached = cache.loadPlace(placeId)?.place ?: fallbackPlace
            place = cached
            fromCache = cached != null
        }

        if (place == null) return@coroutineScope null

        val minyanim = if (place.category == PlaceCategory.SHUL.apiValue) {
            try {
                api.getMinyanim(placeId).also { cache.saveMinyanim(placeId, it) }
            } catch (_: Exception) {
                cache.loadMinyanim(placeId)?.minyanim ?: emptyList()
            }
        } else {
            emptyList()
        }

        PlaceDetails(
            place = place,
            minyanim = minyanim,
            hechshers = hechshersDeferred.await(),
            fromCache = fromCache,
        )
    }

    suspend fun searchPlaces(
        query: String,
        category: PlaceCategory? = null,
        town: String? = null,
    ): DataResult<List<Place>> {
        return try {
            val rows = api.searchPlaces(query = query, category = category, town = town)
            DataResult(data = SearchRanking.rankPlaces(query, rows), fromCache = false)
        } catch (e: Exception) {
            // Offline fallback: search cached nearby places
            val q = query.trim().lowercase()
            val t = town?.trim()?.lowercase().orEmpty()
            val cachedPlaces = PlaceCategory.entries
                .flatMap { cache.loadNearby(it)?.places.orEmpty() }
                .distinctBy { it.id }
                .filter { p ->
                    val catMatch = category == null || p.category == category.apiValue
                    val queryMatch = q.isEmpty() ||
                        p.nameEn.lowercase().contains(q) ||
                        (p.nameHe?.lowercase()?.contains(q) == true) ||
                        (p.address?.lowercase()?.contains(q) == true)
                    val townMatch = t.isEmpty() || (p.address?.lowercase()?.contains(t) == true)
                    catMatch && queryMatch && townMatch
                }
            DataResult(
                data = cachedPlaces,
                fromCache = cachedPlaces.isNotEmpty(),
                errorMessage = e.message,
            )
        }
    }

    /** Cities / towns matching the text that have places; empty when offline or nothing matches. */
    suspend fun searchTowns(query: String, hebrew: Boolean): List<Town> =
        try {
            SearchRanking.usefulTowns(api.searchTowns(query, hebrew))
        } catch (_: Exception) {
            emptyList()
        }

    /** Every place in a town (all kinds), nearest to its center first. */
    suspend fun placesInTown(town: Town): DataResult<List<Place>> =
        try {
            DataResult(data = api.nearbyPlaces(town.lat, town.lng, town.radiusM, category = null), fromCache = false)
        } catch (e: Exception) {
            DataResult(data = emptyList(), fromCache = false, errorMessage = e.message)
        }

    /**
     * All cities with approved places of [category], cached in memory + disk for 24 hours.
     * Falls back to stale cache when offline.
     */
    suspend fun getCityCounts(
        category: PlaceCategory,
        forceRefresh: Boolean = false,
    ): DataResult<List<Area>> {
        val now = System.currentTimeMillis()
        if (!forceRefresh) {
            areaCountsMemory[category]?.let { mem ->
                if (now - mem.savedAtMs < AREA_COUNTS_TTL_MS) {
                    return DataResult(data = mem.areas, fromCache = false)
                }
            }
            cache.loadAreaCounts(category)?.let { disk ->
                if (now - disk.savedAtMs < AREA_COUNTS_TTL_MS) {
                    val cities = disk.areas.filter { it.isCity }
                    areaCountsMemory[category] = disk.copy(areas = cities)
                    return DataResult(data = cities, fromCache = false)
                }
            }
        }
        return try {
            val cities = api.areaCounts(category = category).filter { it.isCity }
            val entry = CachedAreaCounts(areas = cities, savedAtMs = System.currentTimeMillis())
            areaCountsMemory[category] = entry
            cache.saveAreaCounts(category, cities)
            DataResult(data = cities, fromCache = false)
        } catch (e: Exception) {
            val fallback = areaCountsMemory[category]?.areas
                ?: cache.loadAreaCounts(category)?.areas?.filter { it.isCity }
            if (!fallback.isNullOrEmpty()) {
                DataResult(data = fallback, fromCache = true, errorMessage = e.message)
            } else {
                DataResult(data = emptyList(), fromCache = false, errorMessage = e.message)
            }
        }
    }

    /**
     * Loads a city's neighborhoods and per-category counts using `rpc/area_counts` with `p_city`,
     * reusing any already-cached global category counts to minimize round-trips.
     */
    suspend fun getCitySummary(city: Area): CitySummary = coroutineScope {
        citySummaryMemory[city.id]?.let { return@coroutineScope it }
        val now = System.currentTimeMillis()

        val allAreasDeferred = async {
            runCatching { api.areaCounts(category = null, cityId = city.id) }.getOrDefault(emptyList())
        }

        val perKindDeferred = PlaceCategory.entries.map { cat ->
            async {
                val cachedList = areaCountsMemory[cat]?.takeIf { now - it.savedAtMs < AREA_COUNTS_TTL_MS }?.areas
                    ?: cache.loadAreaCounts(cat)?.takeIf { now - it.savedAtMs < AREA_COUNTS_TTL_MS }?.areas
                        ?.also { areaCountsMemory[cat] = CachedAreaCounts(it, now) }
                if (cachedList != null) {
                    val count = cachedList.firstOrNull { it.id == city.id }?.places ?: 0
                    cat to (count to emptyList<Area>())
                } else {
                    val rows = runCatching { api.areaCounts(category = cat, cityId = city.id) }
                        .getOrDefault(emptyList())
                    val count = rows.firstOrNull { it.isCity && it.id == city.id }?.places ?: 0
                    cat to (count to rows.filter { it.isNeighborhood })
                }
            }
        }

        val allAreas = allAreasDeferred.await()
        val perKindResults = perKindDeferred.awaitAll()

        val resolvedCity = allAreas.firstOrNull { it.isCity && it.id == city.id } ?: city
        val hoodsById = linkedMapOf<Long, Area>()
        for (row in allAreas) {
            if (row.isNeighborhood) hoodsById[row.id] = row
        }
        val kindCounts = linkedMapOf<PlaceCategory, Int>()
        for ((cat, pair) in perKindResults) {
            val (count, hoods) = pair
            if (count > 0) kindCounts[cat] = count
            for (h in hoods) {
                hoodsById.putIfAbsent(h.id, h)
            }
        }

        CitySummary(
            city = resolvedCity,
            neighborhoods = hoodsById.values.toList(),
            kindCounts = kindCounts,
        ).also {
            if (kindCounts.isNotEmpty() || hoodsById.isNotEmpty()) {
                citySummaryMemory[city.id] = it
            }
        }
    }

    /** Approved places of [category] in [cityId], ordered by `name_en` (cached in memory for the session). */
    suspend fun getPlacesInCity(
        cityId: Long,
        category: PlaceCategory,
        forceRefresh: Boolean = false,
    ): DataResult<List<Place>> {
        val key = cityId to category
        if (!forceRefresh) {
            cityPlacesMemory[key]?.let { return DataResult(data = it, fromCache = false) }
        }
        return try {
            val places = api.placesInCity(cityId = cityId, category = category)
            cityPlacesMemory[key] = places
            DataResult(data = places, fromCache = false)
        } catch (e: Exception) {
            val fallback = cityPlacesMemory[key]
            if (fallback != null) {
                DataResult(data = fallback, fromCache = true, errorMessage = e.message)
            } else {
                DataResult(data = emptyList(), fromCache = false, errorMessage = e.message)
            }
        }
    }

    companion object {
        private val HECHSHER_TTL_MS = TimeUnit.HOURS.toMillis(24)
        private val AREA_COUNTS_TTL_MS = TimeUnit.HOURS.toMillis(24)
    }
}
