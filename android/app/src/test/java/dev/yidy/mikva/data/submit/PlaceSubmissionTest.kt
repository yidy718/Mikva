package dev.yidy.mikva.data.submit

import dev.yidy.mikva.data.auth.UnauthorizedException
import dev.yidy.mikva.data.hours.DayHoursDraft
import dev.yidy.mikva.data.hours.Weekday
import dev.yidy.mikva.data.hours.WeeklyHoursDraft
import dev.yidy.mikva.data.model.PlaceCategory
import dev.yidy.mikva.data.network.SupabaseApi
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class PlaceSubmissionTest {

    /**
     * Draft with EVERY kind-specific field populated at once so tests prove that
     * `PlaceInsertBuilder.buildJson` emits ONLY the fields belonging to the active kind.
     */
    private fun fullyPopulatedDraft(category: PlaceCategory) = PlaceSubmissionDraft(
        category = category,
        nameEn = "  Test Place Name  ",
        nameHe = "  שם מקום  ",
        address = "  123 Main St, Lakewood, NJ  ",
        latitude = 40.0979,
        longitude = -74.2179,
        phone = "732-555-0100",
        website = "https://example.org",
        mikvahType = "women_only",
        priceInfo = "$20",
        foodType = "bakery",
        meatDairy = "dairy",
        kosherTags = setOf("cholov_yisroel", "pas_yisroel", "kosher_section"),
        hechsherIds = setOf("hech-1", "hech-2"),
        hechsherOther = "Local Vaad",
        nusach = "sefard",
        keverType = "ohel",
        yahrzeit = "21 Adar",
        hoType = "both",
        directionsParking = "Park behind building",
        accessibilityInfo = "Step-free entrance",
    )

    private val mikvahOnlyKeys = setOf("price_info")
    private val foodOnlyKeys = setOf("food_types", "meat_dairy", "kosher_tags", "hechsher_ids", "hechsher_other")
    private val shulOnlyKeys = setOf("nusach")
    private val keverOnlyKeys = setOf("kever_type", "yahrzeit")
    private val hoOnlyKeys = setOf("ho_type")
    private val accessKeys = setOf("directions_parking", "accessibility_info")

    @Test
    fun mikvahInsertBodyIncludesOnlyMikvahFields() {
        val json = PlaceInsertBuilder.buildJson(
            draft = fullyPopulatedDraft(PlaceCategory.MIKVAH),
            userId = "uid-1",
            photoUrls = listOf("https://example.supabase.co/storage/v1/object/public/mikvah-photos/uid-1/1.jpg"),
            allowWebsite = true,
            allowPhotos = true,
        )
        assertEquals("mikvah", json["category"]?.jsonPrimitive?.content)
        assertEquals("pending", json["status"]?.jsonPrimitive?.content)
        assertEquals("uid-1", json["submitted_by"]?.jsonPrimitive?.content)
        assertEquals("Test Place Name", json["name_en"]?.jsonPrimitive?.content)
        assertEquals("women_only", json["mikvah_type"]?.jsonPrimitive?.content)
        assertEquals("$20", json["price_info"]?.jsonPrimitive?.content)
        assertEquals("Park behind building", json["directions_parking"]?.jsonPrimitive?.content)
        assertEquals("Step-free entrance", json["accessibility_info"]?.jsonPrimitive?.content)
        assertEquals("https://example.org", json["website"]?.jsonPrimitive?.content)
        assertEquals(1, json["photos"]?.jsonArray?.size)

        for (forbidden in foodOnlyKeys + shulOnlyKeys + keverOnlyKeys + hoOnlyKeys) {
            assertFalse("Mikvah payload must not contain $forbidden", json.containsKey(forbidden))
        }
    }

    @Test
    fun foodInsertBodyIncludesOnlyFoodFields() {
        val json = PlaceInsertBuilder.buildJson(
            draft = fullyPopulatedDraft(PlaceCategory.FOOD),
            userId = "uid-1",
            photoUrls = emptyList(),
            allowWebsite = true,
            allowPhotos = true,
        )
        assertEquals("food", json["category"]?.jsonPrimitive?.content)
        assertEquals(JsonNull, json["mikvah_type"])
        assertEquals(listOf("bakery"), json["food_types"]?.jsonArray?.map { it.jsonPrimitive.content })
        assertEquals("dairy", json["meat_dairy"]?.jsonPrimitive?.content)
        assertEquals(
            listOf("cholov_yisroel", "pas_yisroel", "kosher_section"),
            json["kosher_tags"]?.jsonArray?.map { it.jsonPrimitive.content },
        )
        assertEquals(listOf("hech-1", "hech-2"), json["hechsher_ids"]?.jsonArray?.map { it.jsonPrimitive.content })
        assertEquals("Local Vaad", json["hechsher_other"]?.jsonPrimitive?.content)
        assertEquals(0, json["photos"]?.jsonArray?.size)

        for (forbidden in mikvahOnlyKeys + shulOnlyKeys + keverOnlyKeys + hoOnlyKeys + accessKeys) {
            assertFalse("Food payload must not contain $forbidden", json.containsKey(forbidden))
        }
    }

    @Test
    fun shulInsertBodyIncludesOnlyShulFields() {
        val json = PlaceInsertBuilder.buildJson(
            draft = fullyPopulatedDraft(PlaceCategory.SHUL),
            userId = "uid-1",
            photoUrls = emptyList(),
            allowWebsite = true,
            allowPhotos = true,
        )
        assertEquals("shul", json["category"]?.jsonPrimitive?.content)
        assertEquals(JsonNull, json["mikvah_type"])
        assertEquals("sefard", json["nusach"]?.jsonPrimitive?.content)

        for (forbidden in mikvahOnlyKeys + foodOnlyKeys + keverOnlyKeys + hoOnlyKeys + accessKeys) {
            assertFalse("Shul payload must not contain $forbidden", json.containsKey(forbidden))
        }
    }

    @Test
    fun keverInsertBodyIncludesOnlyKeverFields() {
        val json = PlaceInsertBuilder.buildJson(
            draft = fullyPopulatedDraft(PlaceCategory.KEVER),
            userId = "uid-1",
            photoUrls = emptyList(),
            allowWebsite = true,
            allowPhotos = true,
        )
        assertEquals("kever", json["category"]?.jsonPrimitive?.content)
        assertEquals(JsonNull, json["mikvah_type"])
        assertEquals("ohel", json["kever_type"]?.jsonPrimitive?.content)
        assertEquals("21 Adar", json["yahrzeit"]?.jsonPrimitive?.content)
        assertEquals("Park behind building", json["directions_parking"]?.jsonPrimitive?.content)
        assertEquals("Step-free entrance", json["accessibility_info"]?.jsonPrimitive?.content)

        for (forbidden in mikvahOnlyKeys + foodOnlyKeys + shulOnlyKeys + hoOnlyKeys) {
            assertFalse("Kever payload must not contain $forbidden", json.containsKey(forbidden))
        }
    }

    @Test
    fun hachnasatOrchimInsertBodyIncludesOnlyHoFields() {
        val json = PlaceInsertBuilder.buildJson(
            draft = fullyPopulatedDraft(PlaceCategory.HACHNASAT_ORCHIM),
            userId = "uid-1",
            photoUrls = emptyList(),
            allowWebsite = true,
            allowPhotos = true,
        )
        assertEquals("hachnasat_orchim", json["category"]?.jsonPrimitive?.content)
        assertEquals(JsonNull, json["mikvah_type"])
        assertEquals("both", json["ho_type"]?.jsonPrimitive?.content)
        assertEquals("Park behind building", json["directions_parking"]?.jsonPrimitive?.content)
        assertEquals("Step-free entrance", json["accessibility_info"]?.jsonPrimitive?.content)

        for (forbidden in mikvahOnlyKeys + foodOnlyKeys + shulOnlyKeys + keverOnlyKeys) {
            assertFalse("HO payload must not contain $forbidden", json.containsKey(forbidden))
        }
    }

    @Test
    fun kosherInsertBodyNeverContainsWebsiteOrPhotos() {
        for (cat in PlaceCategory.entries) {
            val json = PlaceInsertBuilder.buildJson(
                draft = fullyPopulatedDraft(cat),
                userId = "uid-kosher",
                photoUrls = listOf("https://example.supabase.co/storage/v1/object/public/mikvah-photos/a.jpg"),
                allowWebsite = false,
                allowPhotos = false,
            )
            assertFalse("Kosher $cat must not include website", json.containsKey("website"))
            assertFalse("Kosher $cat must not include photos", json.containsKey("photos"))
            assertEquals("pending", json["status"]?.jsonPrimitive?.content)
            assertEquals("uid-kosher", json["submitted_by"]?.jsonPrimitive?.content)
        }
    }

    @Test
    fun validationEnforcesRequiredFields() {
        val empty = PlaceSubmissionDraft()
        val errs = PlaceInsertBuilder.validate(empty)
        assertTrue(PlaceValidationError.NAME_TOO_SHORT in errs)
        assertTrue(PlaceValidationError.ADDRESS_REQUIRED in errs)
        assertTrue(PlaceValidationError.LOCATION_REQUIRED in errs)

        val valid = fullyPopulatedDraft(PlaceCategory.SHUL)
        assertTrue(PlaceInsertBuilder.validate(valid).isEmpty())

        // Hours included for non-kever kinds when set, and omitted for kever
        val sampleHours = WeeklyHoursDraft()
            .withDay(Weekday.SUNDAY, DayHoursDraft(open = "09:00", close = "17:00"))
            .withDay(Weekday.SATURDAY, DayHoursDraft(closed = true))
        val foodWithHours = PlaceInsertBuilder.buildJson(
            draft = fullyPopulatedDraft(PlaceCategory.FOOD).copy(hours = sampleHours),
            userId = "u1",
            allowWebsite = true,
            allowPhotos = true,
        )
        assertTrue(foodWithHours.containsKey("hours_of_operation"))
        assertEquals(
            "09:00",
            foodWithHours["hours_of_operation"]!!.jsonObject["sunday"]!!.jsonObject["open"]!!.jsonPrimitive.content,
        )

        val keverWithHours = PlaceInsertBuilder.buildJson(
            draft = fullyPopulatedDraft(PlaceCategory.KEVER).copy(hours = sampleHours),
            userId = "u1",
            allowWebsite = true,
            allowPhotos = true,
        )
        assertFalse("Kever must never emit hours_of_operation", keverWithHours.containsKey("hours_of_operation"))

        // Bad hours caught for non-kever, ignored for kever
        val badHours = WeeklyHoursDraft().withDay(Weekday.MONDAY, DayHoursDraft(open = "09:00", close = ""))
        assertTrue(PlaceValidationError.HOURS_INCOMPLETE in PlaceInsertBuilder.validate(valid.copy(hours = badHours)))
        assertTrue(PlaceInsertBuilder.validate(fullyPopulatedDraft(PlaceCategory.KEVER).copy(hours = badHours)).isEmpty())

        // Bad minyan row caught on shul
        val badMinyan = MinyanDraft(prayer = "shacharis", days = emptySet(), fixedTime = "07:00")
        assertTrue(
            PlaceValidationError.MINYAN_INVALID in PlaceInsertBuilder.validate(valid.copy(minyanim = listOf(badMinyan)))
        )
    }

    @Test
    fun supabaseApiSubmitPlaceAndMyPlacesUseBearerAuthAndHandle401() = runTest {
        var lastUrl = ""
        var lastMethod = ""
        var lastAuth = ""
        var lastPrefer = ""
        var lastApikey = ""
        var nextCode = 201
        var nextBody = """[{"id":"created-1"}]"""

        val client = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val req = chain.request()
                lastUrl = req.url.toString()
                lastMethod = req.method
                lastAuth = req.header("Authorization").orEmpty()
                lastPrefer = req.header("Prefer").orEmpty()
                lastApikey = req.header("apikey").orEmpty()
                val buf = Buffer()
                req.body?.writeTo(buf)
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(nextCode)
                    .message("HTTP $nextCode")
                    .body(nextBody.toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()

        val api = SupabaseApi("https://example.supabase.co", "anon-k", client)
        val payload = PlaceInsertBuilder.buildJson(
            draft = fullyPopulatedDraft(PlaceCategory.SHUL),
            userId = "u-99",
            allowWebsite = false,
            allowPhotos = false,
        )

        val createdId = api.submitPlace(payload, accessToken = "user-jwt")
        assertEquals("created-1", createdId)
        assertEquals("POST", lastMethod)
        assertEquals("https://example.supabase.co/rest/v1/places", lastUrl)
        assertEquals("Bearer user-jwt", lastAuth)
        assertEquals("return=representation", lastPrefer)
        assertEquals("anon-k", lastApikey)

        // My places query
        nextCode = 200
        nextBody = """[{"id":"p1","category":"shul","name_en":"Beth Israel","status":"approved"}]"""
        val mine = api.getMyPlaces("u-99", accessToken = "user-jwt")
        assertEquals(1, mine.size)
        assertTrue(mine.first().isApproved)
        assertTrue(lastUrl.startsWith("https://example.supabase.co/rest/v1/places?"))
        assertTrue(lastUrl.contains("submitted_by=eq.u-99"))
        assertTrue(lastUrl.contains("order=created_at.desc"))
        assertEquals("Bearer user-jwt", lastAuth)

        // Geocode sends no Supabase apikey
        nextCode = 200
        nextBody = """{"results":[{"label":"Lakewood, NJ","lat":40.09,"lng":-74.21}]}"""
        val geo = api.geocodeSearch("Lakewood", hebrew = false)
        assertEquals(1, geo.size)
        assertEquals("Lakewood, NJ", geo.first().label)
        assertEquals("", lastApikey)
        assertTrue(lastUrl.contains("/api/geocode"))

        val rev = api.reverseGeocode(40.09, -74.21, hebrew = true)
        assertEquals("Lakewood, NJ", rev?.label)
        assertTrue(lastUrl.contains("lang=he"))

        // 401 maps to UnauthorizedException
        nextCode = 401
        nextBody = """{"message":"JWT expired"}"""
        try {
            api.getMyPlaces("u-99", accessToken = "expired-jwt")
            fail("Expected UnauthorizedException")
        } catch (_: UnauthorizedException) {
            // expected
        }
    }
}
