package dev.yidy.mikva.full.shabbat

import dev.yidy.mikva.data.model.Minyan
import dev.yidy.mikva.data.model.Place
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShabbatPlannerLogicTest {

    @Test
    fun walkMinutesMatchesWebsiteFormula() {
        assertEquals(1, ShabbatPlannerLogic.walkMinutes(0.0))
        assertEquals(1, ShabbatPlannerLogic.walkMinutes(50.0))
        // 800m * 1.3 / 80 = 13 min
        assertEquals(13, ShabbatPlannerLogic.walkMinutes(800.0))
        // 2461m * 1.3 / 80 = 39.99 -> 40 min (walkable boundary)
        assertEquals(40, ShabbatPlannerLogic.walkMinutes(2461.0))
        assertEquals(41, ShabbatPlannerLogic.walkMinutes(2530.0))
    }

    @Test
    fun formatAwayRespectsWalkableLimit() {
        assertEquals("13 min walk", ShabbatPlannerLogic.formatAway(800.0, isHebrew = false))
        assertEquals("13 דק' הליכה", ShabbatPlannerLogic.formatAway(800.0, isHebrew = true))
        assertEquals("3.5 km - too far to walk", ShabbatPlannerLogic.formatAway(3500.0, isHebrew = false))
        assertEquals("3.5 ק\"מ - רחוק מדי להליכה", ShabbatPlannerLogic.formatAway(3500.0, isHebrew = true))
    }

    @Test
    fun chabadDetectionMatchesNusachAndNames() {
        assertTrue(ShabbatPlannerLogic.isChabad(Place(id = "1", category = "shul", nusach = "chabad", nameEn = "Beis Menachem")))
        assertTrue(ShabbatPlannerLogic.isChabad(Place(id = "2", category = "shul", nameEn = "Chabad of Antwerp")))
        assertTrue(ShabbatPlannerLogic.isChabad(Place(id = "3", category = "shul", nameEn = "Lubavitch Center")))
        assertTrue(ShabbatPlannerLogic.isChabad(Place(id = "4", category = "shul", nameEn = "Center", nameHe = "בית חב\"ד")))
        assertTrue(ShabbatPlannerLogic.isChabad(Place(id = "5", category = "shul", nameEn = "Center", nameHe = "חבד מרכז")))
        assertFalse(ShabbatPlannerLogic.isChabad(Place(id = "6", category = "shul", nusach = "ashkenaz", nameEn = "Congregation Sons of Israel")))
    }

    @Test
    fun fridayHoursParsesObjectAndOsmStrings() {
        val objOpen = Json.parseToJsonElement("""{"friday":{"open":"08:00","close":"14:30"}}""")
        assertEquals("08:00-14:30", ShabbatPlannerLogic.fridayHours(objOpen))

        val objClosed = Json.parseToJsonElement("""{"friday":{"closed":true}}""")
        assertEquals("closed", ShabbatPlannerLogic.fridayHours(objClosed))

        val osmStandard = Json.parseToJsonElement(""""Mo-Th 07:45-19:45; Fr 07:45-14:30; Sa off"""")
        assertEquals("07:45-14:30", ShabbatPlannerLogic.fridayHours(osmStandard))

        // Later rule overrides earlier Mo-Fr rule
        val osmOverride = Json.parseToJsonElement(""""Mo-Fr 09:00-17:00; Fr off"""")
        assertEquals("closed", ShabbatPlannerLogic.fridayHours(osmOverride))

        // Wrap-around past Sunday ("Fr-Mo") includes Friday
        val osmWrap = Json.parseToJsonElement(""""Fr-Mo 08:00-13:00"""")
        assertEquals("08:00-13:00", ShabbatPlannerLogic.fridayHours(osmWrap))

        val osm247 = Json.parseToJsonElement(""""24/7"""")
        assertEquals("24/7", ShabbatPlannerLogic.fridayHours(osm247))

        val osmNoFri = Json.parseToJsonElement(""""Mo-Th 09:00-18:00; Su 10:00-16:00"""")
        assertNull(ShabbatPlannerLogic.fridayHours(osmNoFri))
    }

    @Test
    fun buildShabbatListsAppliesWalkableLimitMealsChabadAndShoppingRules() {
        val near = buildList {
            // 10 walkable shuls (first 8 kept), including 2 Chabad shuls (one already has shabbatMeals)
            for (i in 1..10) {
                add(
                    Place(
                        id = "shul-$i",
                        category = "shul",
                        nameEn = when (i) {
                            1 -> "Chabad With Meals"
                            2 -> "Chabad No Meals"
                            else -> "Shul $i"
                        },
                        nusach = if (i <= 2) "chabad" else "ashkenaz",
                        shabbatMeals = if (i == 1) "Register by Thursday" else null,
                        distanceM = i * 100.0,
                    )
                )
            }
            // Food: bakery within 3km (kept), restaurant within 3km (excluded from shopping), grocery at 3500m (excluded)
            add(Place(id = "shop-1", category = "food", nameEn = "Kosher Bakery", foodTypes = listOf("bakery"), distanceM = 600.0))
            add(Place(id = "rest-1", category = "food", nameEn = "Steakhouse", foodTypes = listOf("restaurant"), shabbatMeals = "Prepaid", distanceM = 500.0))
            add(Place(id = "shop-far", category = "food", nameEn = "Far Grocery", foodTypes = listOf("grocery"), distanceM = 3500.0))
        }

        val lists = ShabbatPlannerLogic.buildShabbatLists(near)
        assertEquals(8, lists.shuls.size)
        assertEquals(listOf("shul-1", "rest-1"), lists.withMeals.map { it.id })
        // Chabad shul without shabbat_meals is listed; Chabad with shabbat_meals is NOT duplicated
        assertEquals(listOf("shul-2"), lists.chabad.map { it.id })
        assertEquals(listOf("shop-1"), lists.shopping.map { it.id })
    }

    @Test
    fun buildShabbatListsFallsBackToNearest3ShulsWhenNoneWalkable() {
        val farShuls = (1..5).map { i ->
            Place(id = "far-$i", category = "shul", nameEn = "Far Shul $i", distanceM = 3000.0 + i * 200.0)
        }
        val lists = ShabbatPlannerLogic.buildShabbatLists(farShuls)
        assertEquals(3, lists.shuls.size)
        assertEquals(listOf("far-1", "far-2", "far-3"), lists.shuls.map { it.id })
    }

    @Test
    fun filtersFridayNightAndShabbatMorningMinyanim() {
        val rows = listOf(
            Minyan(id = "1", prayer = "shacharis", days = listOf(5), timeType = "fixed", fixedTime = "07:00:00"),
            Minyan(id = "2", prayer = "kabbalas_shabbos", days = listOf(5), timeType = "zman", zman = "sunset", offsetMinutes = -15),
            Minyan(id = "3", prayer = "mincha_maariv", days = listOf(5), timeType = "fixed", fixedTime = "16:30:00"),
            Minyan(id = "4", prayer = "shacharis", days = listOf(6), timeType = "fixed", fixedTime = "08:45:00"),
            Minyan(id = "5", prayer = "mincha", days = listOf(6), timeType = "fixed", fixedTime = "16:00:00"),
        )
        val fri = ShabbatPlannerLogic.fridayNightMinyanim(rows)
        val sat = ShabbatPlannerLogic.shabbatMorningMinyanim(rows)
        assertEquals(listOf("2", "3"), fri.map { it.id })
        assertEquals(listOf("4"), sat.map { it.id })

        val line = ShabbatPlannerLogic.formatMinyanSummaryLine(sat, isHebrew = false)
        assertTrue(line.contains("Shacharis"))
        assertTrue(line.contains("8:45 AM"))
    }

    @Test
    fun parsesHebcalShabbatResponseAndFiltersHolidaysToShabbatWindow() {
        val sampleJson = """
            {
              "location": { "tzid": "America/New_York" },
              "items": [
                { "category": "holiday", "title": "Chanukah: 3 Candles", "hebrew": "חנוכה: ג׳ נרות", "date": "2026-12-06T16:54:00-05:00" },
                { "category": "candles", "title": "Candle lighting: 4:12pm", "date": "2026-12-11T16:12:00-05:00" },
                { "category": "holiday", "title": "Chanukah: 8 Candles", "hebrew": "חנוכה: ח׳ נרות", "date": "2026-12-11T16:12:00-05:00" },
                { "category": "parashat", "title": "Parashat Miketz", "hebrew": "פרשת מקץ", "date": "2026-12-12" },
                { "category": "havdalah", "title": "Havdalah: 5:15pm", "date": "2026-12-12T17:15:00-05:00" }
              ]
            }
        """.trimIndent()

        val parsed = ShabbatPlannerLogic.parseHebcalResponse(sampleJson)
        assertEquals("America/New_York", parsed.tzId)
        assertEquals("2026-12-11T16:12:00-05:00", parsed.candles)
        assertEquals("2026-12-12T17:15:00-05:00", parsed.havdalah)
        assertEquals("Parashat Miketz", parsed.parsha?.en)
        assertEquals("פרשת מקץ", parsed.parsha?.he)
        // Only the holiday inside the Friday..Saturday window is kept
        assertEquals(1, parsed.holidays.size)
        assertEquals("Chanukah: 8 Candles", parsed.holidays[0].en)
    }

    @Test
    fun sortsHotelsByNearestShulAndRejectsGenericNames() {
        assertTrue(ShabbatPlannerLogic.isGenericHotelName("Hotel"))
        assertTrue(ShabbatPlannerLogic.isGenericHotelName("hoteles"))
        assertFalse(ShabbatPlannerLogic.isGenericHotelName("Hilton Garden Inn"))

        val shul = Place(id = "s1", category = "shul", latitude = 40.0980, longitude = -74.2180)
        val hotelFar = NearbyHotel("h1", "Far Inn", "", 40.1100, -74.2180, 500.0)
        val hotelNear = NearbyHotel("h2", "Near Suites", "", 40.0985, -74.2180, 900.0)
        val sorted = ShabbatPlannerLogic.sortHotelsByNearestShul(listOf(hotelFar, hotelNear), listOf(shul))
        assertEquals("h2", sorted.first().hotel.id)
        assertTrue((sorted.first().shulMinutes ?: 999) < (sorted.last().shulMinutes ?: 999))
    }
}
