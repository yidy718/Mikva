package dev.yidy.mikva.car

import dev.yidy.mikva.data.PlaceDetails
import dev.yidy.mikva.data.model.Hechsher
import dev.yidy.mikva.data.model.Minyan
import dev.yidy.mikva.data.model.Place
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertTrue
import org.junit.Test

class CarDetailRowsTest {

    @Test
    fun mikvahRowsShowWhoItIsForHoursAddressPhoneWithinFourRowLimit() {
        val mikvah = Place(
            id = "m1",
            category = "mikvah",
            nameEn = "Mikvah Taharas Yisroel",
            address = "123 Main St, Lakewood, NJ",
            phone = "+17325550100",
            mikvahType = "women_only",
            hoursOfOperation = JsonPrimitive("Sun-Thu 8pm-10:30pm"),
        )
        val rows = CarPlaceDetailScreen.buildDetailRows(mikvah, null, he = false)
        assertTrue(rows.size in 1..4)
        assertTrue(rows.any { it.second.contains("Women only") })
        assertTrue(rows.any { it.second.contains("8pm-10:30pm") })
        assertTrue(rows.any { it.second.contains("123 Main St") })
    }

    @Test
    fun shulRowsShowNusachMensMikvahAndMinyanim() {
        val shul = Place(
            id = "s1",
            category = "shul",
            nameEn = "Bais Medrash",
            address = "456 Oak Ave",
            latitude = 40.0979,
            longitude = -74.2179,
            nusach = "ashkenaz",
            mensMikvah = true,
            mensMikvahWhen = listOf("weekday_mornings"),
        )
        val minyanim = listOf(
            Minyan(prayer = "shacharis", days = listOf(0, 1, 2, 3, 4, 5, 6), timeType = "fixed", fixedTime = "07:30:00"),
            Minyan(prayer = "mincha", days = listOf(0, 1, 2, 3, 4, 5, 6), timeType = "fixed", fixedTime = "13:30:00"),
            Minyan(prayer = "maariv", days = listOf(0, 1, 2, 3, 4, 5, 6), timeType = "fixed", fixedTime = "21:30:00"),
        )
        val details = PlaceDetails(shul, minyanim, emptyMap())
        val rows = CarPlaceDetailScreen.buildDetailRows(shul, details, he = false)
        assertTrue(rows.size in 1..4)
        assertTrue(rows.any { it.second.contains("Ashkenaz") && it.second.contains("Men's mikvah") })
        assertTrue(rows.any { it.first.contains("minyanim", ignoreCase = true) })
    }

    @Test
    fun foodRowsShowHechsherMeatDairyHoursAndShabbosMeals() {
        val food = Place(
            id = "f1",
            category = "food",
            nameEn = "Kosher Kitchen",
            meatDairy = "meat",
            foodTypes = listOf("restaurant"),
            hechsherIds = listOf("ou"),
            hoursOfOperation = JsonPrimitive("11am-10pm"),
            shabbatMeals = "Preorder by Thursday 5pm",
        )
        val hechshers = mapOf("ou" to Hechsher("ou", "Orthodox Union", "OU"))
        val details = PlaceDetails(food, emptyList(), hechshers)
        val rows = CarPlaceDetailScreen.buildDetailRows(food, details, he = false)
        assertTrue(rows.size in 1..4)
        assertTrue(rows.any { it.second.contains("OU") })
        assertTrue(rows.any { it.second.contains("Meat") && it.second.contains("Restaurant") })
        assertTrue(rows.any { it.second.contains("Thursday 5pm") })
    }

    @Test
    fun keverAndOrchimRowsStayConcise() {
        val kever = Place(
            id = "k1",
            category = "kever",
            nameEn = "Kever of Tzaddik",
            yahrzeit = "21 Adar",
            directionsParking = "Park at main gate, 2 min walk",
            address = "Lizhensk",
        )
        val keverRows = CarPlaceDetailScreen.buildDetailRows(kever, null, he = false)
        assertTrue(keverRows.any { it.second.contains("21 Adar") })
        assertTrue(keverRows.any { it.second.contains("main gate") })

        val orchim = Place(
            id = "h1",
            category = "hachnasat_orchim",
            nameEn = "Orchim House",
            hoType = "both",
            description = "Call ahead for key code",
            phone = "+97250000000",
        )
        val orchimRows = CarPlaceDetailScreen.buildDetailRows(orchim, null, he = false)
        assertTrue(orchimRows.any { it.second.contains("Meals & lodging") })
        assertTrue(orchimRows.any { it.second.contains("key code") })
    }
}
