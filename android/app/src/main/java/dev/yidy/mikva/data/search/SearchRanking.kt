package dev.yidy.mikva.data.search

import dev.yidy.mikva.data.model.Place
import dev.yidy.mikva.data.model.Town

/** Ordering rules for the Search tab (pure, unit-tested). */
object SearchRanking {

    /**
     * Best match first: exact name, then name starts with the query, then a word in the name starts with it,
     * then the name contains it, then only the address matches. Ties keep the server's order.
     */
    fun rankPlaces(query: String, places: List<Place>): List<Place> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return places
        return places.withIndex()
            .sortedWith(compareBy({ score(q, it.value) }, { it.index }))
            .map { it.value }
    }

    internal fun score(q: String, p: Place): Int {
        val names = listOfNotNull(p.nameEn, p.nameHe).map { it.trim().lowercase() }
        return when {
            names.any { it == q } -> 0
            names.any { it.startsWith(q) } -> 1
            names.any { n -> n.split(Regex("[\\s\\-'\"/()·,.]+")).any { it.startsWith(q) } } -> 2
            names.any { it.contains(q) } -> 3
            else -> 4
        }
    }

    /** Towns where we have places, in the server's order; if none has places, nothing (the name results are enough). */
    fun usefulTowns(towns: List<Town>): List<Town> = towns.filter { it.count > 0 }.distinctBy { it.label }.take(5)
}
