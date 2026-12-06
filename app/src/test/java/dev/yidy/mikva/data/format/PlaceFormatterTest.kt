package dev.yidy.mikva.data.format

import dev.yidy.mikva.data.model.Hechsher
import dev.yidy.mikva.data.model.Place
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaceFormatterTest {

    @Test
    fun formatsMikvahSubtitleInEnglishAndHebrew() {
        val place = Place(
            id = "1",
            category = "mikvah",
            nameEn = "Mikvah Israel",
            mikvahType = "separate_hours",
        )
        assertEquals("Women & men (separate times)", PlaceFormatter.listSubtitle(place, emptyMap(), he = false))
        assertEquals("נשים וגברים (שעות נפרדות)", PlaceFormatter.listSubtitle(place, emptyMap(), he = true))
    }

    @Test
    fun formatsFoodSubtitleWithMeatDairyAndHechsher() {
        val hechshers = mapOf("h1" to Hechsher(id = "h1", name = "Orthodox Union", shortName = "OU"))
        val place = Place(
            id = "2",
            category = "food",
            nameEn = "Kosher Grill",
            meatDairy = "meat",
            hechsherIds = listOf("h1"),
        )
        assertEquals("Meat · OU", PlaceFormatter.listSubtitle(place, hechshers, he = false))
        assertEquals("בשרי · OU", PlaceFormatter.listSubtitle(place, hechshers, he = true))
    }

    @Test
    fun formatsHoursFromStringAndObject() {
        val json = Json
        val strHours = json.parseToJsonElement("\"Sun-Thu 8pm-10pm\"")
        assertEquals("Sun-Thu 8pm-10pm", PlaceFormatter.formatHours(strHours, he = false))

        val objHours = json.parseToJsonElement("""{"sunday":"9:00-17:00","friday":"9:00-14:00"}""")
        val formatted = PlaceFormatter.formatHours(objHours, he = false).orEmpty()
        assertTrue(formatted.contains("Sun: 9:00-17:00"))
        assertTrue(formatted.contains("Fri: 9:00-14:00"))
    }

    @Test
    fun formatsDistanceMetersAndKm() {
        assertEquals("450 m", PlaceFormatter.formatDistance(452.0, he = false))
        assertEquals("2.3 km", PlaceFormatter.formatDistance(2340.0, he = false))
        assertEquals("2.3 ק״מ", PlaceFormatter.formatDistance(2340.0, he = true))
    }
}
