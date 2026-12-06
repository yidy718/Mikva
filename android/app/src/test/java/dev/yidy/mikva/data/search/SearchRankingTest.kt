package dev.yidy.mikva.data.search

import dev.yidy.mikva.data.model.Place
import dev.yidy.mikva.data.model.Town
import org.junit.Assert.assertEquals
import org.junit.Test

class SearchRankingTest {

    private fun place(id: String, en: String, he: String? = null, address: String? = null) = Place(
        id = id, category = "food", nameEn = en, nameHe = he, address = address, latitude = 0.0, longitude = 0.0,
    )

    @Test
    fun exactThenPrefixThenWordThenContainsThenAddress() {
        val rows = listOf(
            place("addr", "Pizza Place", address = "12 Main St, Lakewood"),
            place("contains", "Blakewood Deli"),
            place("word", "Chabad of Lakewood"),
            place("prefix", "Lakewood Mikvah"),
            place("exact", "Lakewood"),
        )
        assertEquals(listOf("exact", "prefix", "word", "contains", "addr"), SearchRanking.rankPlaces("lakewood", rows).map { it.id })
    }

    @Test
    fun hebrewNameCountsAndTiesKeepServerOrder() {
        val rows = listOf(place("a", "Shul A", he = "בית כנסת א"), place("b", "Shul B", he = "בית כנסת ב"), place("c", "Other"))
        assertEquals(listOf("a", "b", "c"), SearchRanking.rankPlaces("בית", rows).map { it.id })
    }

    @Test
    fun usefulTownsDropsEmptyAndDuplicates() {
        val towns = listOf(
            Town(label = "Lakewood, New Jersey, United States", lat = 40.08, lng = -74.2, count = 66),
            Town(label = "Lakewood, Colorado, United States", lat = 39.7, lng = -105.1, count = 0),
            Town(label = "Lakewood, New Jersey, United States", lat = 40.08, lng = -74.2, count = 66),
        )
        assertEquals(listOf("Lakewood, New Jersey, United States"), SearchRanking.usefulTowns(towns).map { it.label })
    }
}
