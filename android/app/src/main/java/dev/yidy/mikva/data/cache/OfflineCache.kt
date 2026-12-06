package dev.yidy.mikva.data.cache

import dev.yidy.mikva.data.model.Area
import dev.yidy.mikva.data.model.Hechsher
import dev.yidy.mikva.data.model.Minyan
import dev.yidy.mikva.data.model.Place
import dev.yidy.mikva.data.model.PlaceCategory
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class CachedNearby(
    val places: List<Place>,
    val lat: Double,
    val lng: Double,
    val savedAtMs: Long,
)

@Serializable
data class CachedHechshers(
    val hechshers: List<Hechsher>,
    val savedAtMs: Long,
)

@Serializable
data class CachedMinyanim(
    val minyanim: List<Minyan>,
    val savedAtMs: Long,
)

@Serializable
data class CachedPlace(
    val place: Place,
    val savedAtMs: Long,
)

@Serializable
data class CachedAreaCounts(
    val areas: List<Area>,
    val savedAtMs: Long,
)

interface OfflineCache {
    fun saveNearby(category: PlaceCategory?, lat: Double, lng: Double, places: List<Place>)
    fun loadNearby(category: PlaceCategory?): CachedNearby?

    fun savePlace(place: Place)
    fun loadPlace(id: String): CachedPlace?

    fun saveMinyanim(placeId: String, minyanim: List<Minyan>)
    fun loadMinyanim(placeId: String): CachedMinyanim?

    fun saveHechshers(hechshers: List<Hechsher>)
    fun loadHechshers(): CachedHechshers?

    fun saveAreaCounts(category: PlaceCategory?, areas: List<Area>)
    fun loadAreaCounts(category: PlaceCategory?): CachedAreaCounts?
}

class MemoryOfflineCache : OfflineCache {
    private val nearby = mutableMapOf<String, CachedNearby>()
    private val places = mutableMapOf<String, CachedPlace>()
    private val minyanim = mutableMapOf<String, CachedMinyanim>()
    private var hechshers: CachedHechshers? = null
    private val areaCounts = mutableMapOf<String, CachedAreaCounts>()

    private fun key(category: PlaceCategory?) = category?.apiValue ?: "all"

    override fun saveNearby(category: PlaceCategory?, lat: Double, lng: Double, places: List<Place>) {
        nearby[key(category)] = CachedNearby(places, lat, lng, System.currentTimeMillis())
    }

    override fun loadNearby(category: PlaceCategory?): CachedNearby? = nearby[key(category)]

    override fun savePlace(place: Place) {
        places[place.id] = CachedPlace(place, System.currentTimeMillis())
    }

    override fun loadPlace(id: String): CachedPlace? = places[id]

    override fun saveMinyanim(placeId: String, minyanim: List<Minyan>) {
        this.minyanim[placeId] = CachedMinyanim(minyanim, System.currentTimeMillis())
    }

    override fun loadMinyanim(placeId: String): CachedMinyanim? = minyanim[placeId]

    override fun saveHechshers(hechshers: List<Hechsher>) {
        this.hechshers = CachedHechshers(hechshers, System.currentTimeMillis())
    }

    override fun loadHechshers(): CachedHechshers? = hechshers

    override fun saveAreaCounts(category: PlaceCategory?, areas: List<Area>) {
        areaCounts[key(category)] = CachedAreaCounts(areas, System.currentTimeMillis())
    }

    override fun loadAreaCounts(category: PlaceCategory?): CachedAreaCounts? =
        areaCounts[key(category)]
}

class DiskOfflineCache(private val cacheDir: File) : OfflineCache {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val rootDir: File = File(cacheDir, "mikva_offline_cache").apply { mkdirs() }
    private val placesDir: File = File(rootDir, "places").apply { mkdirs() }
    private val minyanimDir: File = File(rootDir, "minyanim").apply { mkdirs() }

    private fun nearbyFile(category: PlaceCategory?): File =
        File(rootDir, "nearby_${category?.apiValue ?: "all"}.json")

    private fun safeId(id: String): String = id.replace(Regex("[^a-zA-Z0-9_-]"), "_")

    override fun saveNearby(category: PlaceCategory?, lat: Double, lng: Double, places: List<Place>) {
        writeAtomic(nearbyFile(category), CachedNearby(places, lat, lng, System.currentTimeMillis()))
    }

    override fun loadNearby(category: PlaceCategory?): CachedNearby? =
        readOrNull(nearbyFile(category))

    override fun savePlace(place: Place) {
        writeAtomic(File(placesDir, "${safeId(place.id)}.json"), CachedPlace(place, System.currentTimeMillis()))
    }

    override fun loadPlace(id: String): CachedPlace? =
        readOrNull(File(placesDir, "${safeId(id)}.json"))

    override fun saveMinyanim(placeId: String, minyanim: List<Minyan>) {
        writeAtomic(
            File(minyanimDir, "${safeId(placeId)}.json"),
            CachedMinyanim(minyanim, System.currentTimeMillis())
        )
    }

    override fun loadMinyanim(placeId: String): CachedMinyanim? =
        readOrNull(File(minyanimDir, "${safeId(placeId)}.json"))

    override fun saveHechshers(hechshers: List<Hechsher>) {
        writeAtomic(File(rootDir, "hechshers.json"), CachedHechshers(hechshers, System.currentTimeMillis()))
    }

    override fun loadHechshers(): CachedHechshers? =
        readOrNull(File(rootDir, "hechshers.json"))

    private fun areaCountsFile(category: PlaceCategory?): File =
        File(rootDir, "area_counts_${category?.apiValue ?: "all"}.json")

    override fun saveAreaCounts(category: PlaceCategory?, areas: List<Area>) {
        writeAtomic(areaCountsFile(category), CachedAreaCounts(areas, System.currentTimeMillis()))
    }

    override fun loadAreaCounts(category: PlaceCategory?): CachedAreaCounts? =
        readOrNull(areaCountsFile(category))

    private inline fun <reified T> writeAtomic(target: File, value: T) {
        runCatching {
            val tmp = File(target.parentFile, "${target.name}.tmp")
            tmp.writeText(json.encodeToString(value))
            if (!tmp.renameTo(target)) {
                target.writeText(tmp.readText())
                tmp.delete()
            }
        }
    }

    private inline fun <reified T> readOrNull(file: File): T? {
        if (!file.exists()) return null
        return runCatching { json.decodeFromString<T>(file.readText()) }.getOrNull()
    }
}

class FavoritesStore(private val filesDir: File) {
    private val json = Json { ignoreUnknownKeys = true }
    private val file: File = File(filesDir, "mikva_favorites.json")

    @Synchronized
    fun loadAll(): List<Place> {
        if (!file.exists()) return emptyList()
        return runCatching { json.decodeFromString<List<Place>>(file.readText()) }
            .getOrDefault(emptyList())
    }

    @Synchronized
    fun isFavorite(placeId: String): Boolean = loadAll().any { it.id == placeId }

    @Synchronized
    fun toggle(place: Place): List<Place> {
        val current = loadAll().toMutableList()
        val idx = current.indexOfFirst { it.id == place.id }
        if (idx >= 0) {
            current.removeAt(idx)
        } else {
            current.add(0, place)
        }
        save(current)
        return current
    }

    @Synchronized
    fun remove(placeId: String): List<Place> {
        val current = loadAll().filterNot { it.id == placeId }
        save(current)
        return current
    }

    private fun save(places: List<Place>) {
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText(json.encodeToString(places))
        }
    }
}
