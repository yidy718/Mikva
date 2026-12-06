package dev.yidy.mikva.data.areas

import dev.yidy.mikva.data.MikvaRepository
import dev.yidy.mikva.data.cache.DiskOfflineCache
import dev.yidy.mikva.data.model.Area
import dev.yidy.mikva.data.model.Place
import dev.yidy.mikva.data.model.PlaceCategory
import dev.yidy.mikva.data.network.SupabaseApi
import kotlinx.coroutines.test.runTest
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
import org.junit.Test
import java.io.IOException
import java.nio.file.Files

class AreaBrowseTest {

    private val brooklyn = Area(
        id = 5110302L,
        kind = "city",
        name = "Brooklyn",
        nameHe = "ברוקלין",
        countryCode = "US",
        admin1 = "New York",
        cityId = null,
        latitude = 40.6501,
        longitude = -73.9496,
        places = 420,
    )

    private val lakewood = Area(
        id = 5100280L,
        kind = "city",
        name = "Lakewood",
        nameHe = null,
        countryCode = "US",
        admin1 = "New Jersey",
        cityId = null,
        latitude = 40.0979,
        longitude = -74.2179,
        places = 210,
    )

    private val jerusalem = Area(
        id = 281184L,
        kind = "city",
        name = "Jerusalem",
        nameHe = "ירושלים",
        countryCode = "IL",
        admin1 = "Jerusalem",
        cityId = null,
        latitude = 31.7690,
        longitude = 35.2163,
        places = 500,
    )

    private val bneiBrak = Area(
        id = 295514L,
        kind = "city",
        name = "Bnei Brak",
        nameHe = "בני ברק",
        countryCode = "IL",
        admin1 = "Tel Aviv",
        cityId = null,
        latitude = 32.0807,
        longitude = 34.8338,
        places = 310,
    )

    private val london = Area(
        id = 2643743L,
        kind = "city",
        name = "London",
        nameHe = "לונדון",
        countryCode = "GB",
        admin1 = "England",
        cityId = null,
        latitude = 51.5085,
        longitude = -0.1257,
        places = 150,
    )

    private val antwerp = Area(
        id = 2803138L,
        kind = "city",
        name = "Antwerp",
        nameHe = "אנטוורפן",
        countryCode = "BE",
        admin1 = "Flanders",
        cityId = null,
        latitude = 51.2194,
        longitude = 4.4025,
        places = 40,
    )

    @Test
    fun parseAreaCountsDecodesCitiesAndNeighborhoodsAndIgnoresUnknownKeys() {
        val raw = """
            [
              {
                "id": 5110302,
                "kind": "city",
                "name": "Brooklyn",
                "name_he": "ברוקלין",
                "country_code": "US",
                "admin1": "New York",
                "city_id": null,
                "latitude": 40.6501,
                "longitude": -73.9496,
                "places": 420,
                "extra_unused": "ignored"
              },
              {
                "id": 9001,
                "kind": "neighborhood",
                "name": "Borough Park",
                "name_he": "בורו פארק",
                "country_code": "US",
                "admin1": "New York",
                "city_id": 5110302,
                "latitude": 40.633,
                "longitude": -73.992,
                "places": 135
              },
              {
                "id": 5100280,
                "kind": "city",
                "name": "Lakewood",
                "name_he": null,
                "country_code": "US",
                "admin1": "New Jersey",
                "city_id": null,
                "latitude": 40.0979,
                "longitude": -74.2179,
                "places": 210
              }
            ]
        """.trimIndent()

        val parsed = AreaBrowseLogic.parseAreaCounts(raw)
        assertEquals(3, parsed.size)
        assertTrue(parsed[0].isCity)
        assertEquals(5110302L, parsed[0].id)
        assertEquals("Brooklyn", parsed[0].name)
        assertEquals("ברוקלין", parsed[0].nameHe)
        assertEquals("US", parsed[0].countryCode)
        assertEquals("New York", parsed[0].admin1)
        assertEquals(420, parsed[0].places)

        assertTrue(parsed[1].isNeighborhood)
        assertEquals(5110302L, parsed[1].cityId)
        assertEquals(135, parsed[1].places)

        assertNull(parsed[2].nameHe)
        assertEquals(210, parsed[2].places)
    }

    @Test
    fun nameAndLabelRulesHandleHebrewFallbackAndUsAdmin1() {
        // Hebrew UI uses name_he when present, falls back to name when null or blank
        assertEquals("ברוקלין", AreaBrowseLogic.areaDisplayName(brooklyn, isHebrew = true))
        assertEquals("Brooklyn", AreaBrowseLogic.areaDisplayName(brooklyn, isHebrew = false))
        assertEquals("Lakewood", AreaBrowseLogic.areaDisplayName(lakewood, isHebrew = true))
        val blankHe = lakewood.copy(nameHe = "   ")
        assertEquals("Lakewood", AreaBrowseLogic.areaDisplayName(blankHe, isHebrew = true))

        // US cities append ", <admin1>"; non-US cities do not
        assertEquals(", New York", AreaBrowseLogic.cityAdmin1Suffix(brooklyn))
        assertEquals("Brooklyn, New York", AreaBrowseLogic.cityListLabel(brooklyn, isHebrew = false))
        assertEquals("ברוקלין, New York", AreaBrowseLogic.cityListLabel(brooklyn, isHebrew = true))
        assertEquals("Lakewood, New Jersey", AreaBrowseLogic.cityListLabel(lakewood, isHebrew = true))

        assertNull(AreaBrowseLogic.cityAdmin1Suffix(jerusalem))
        assertEquals("Jerusalem", AreaBrowseLogic.cityListLabel(jerusalem, isHebrew = false))
        assertEquals("ירושלים", AreaBrowseLogic.cityListLabel(jerusalem, isHebrew = true))
        assertNull(AreaBrowseLogic.cityAdmin1Suffix(london))
        assertEquals("London", AreaBrowseLogic.cityListLabel(london, isHebrew = false))

        // US city without admin1 gets no trailing comma
        val usNoState = brooklyn.copy(admin1 = null)
        assertNull(AreaBrowseLogic.cityAdmin1Suffix(usNoState))
        assertEquals("Brooklyn", AreaBrowseLogic.cityListLabel(usNoState, isHebrew = false))
    }

    @Test
    fun countryDisplayNamesAndCityScreenTitlesMatchLocaleRules() {
        assertEquals("United States", AreaBrowseLogic.countryDisplayName("US", isHebrew = false))
        assertEquals("Israel", AreaBrowseLogic.countryDisplayName("IL", isHebrew = false))
        assertEquals("ישראל", AreaBrowseLogic.countryDisplayName("il", isHebrew = true))
        assertTrue(AreaBrowseLogic.countryDisplayName("US", isHebrew = true).isNotBlank())
        assertEquals("", AreaBrowseLogic.countryDisplayName(null, isHebrew = false))

        assertEquals(
            "Shuls in Brooklyn",
            AreaBrowseLogic.cityScreenTitle(PlaceCategory.SHUL, brooklyn, isHebrew = false)
        )
        assertEquals(
            "בתי כנסת בברוקלין",
            AreaBrowseLogic.cityScreenTitle(PlaceCategory.SHUL, brooklyn, isHebrew = true)
        )
        assertEquals(
            "Mikvahs in Jerusalem",
            AreaBrowseLogic.cityScreenTitle(PlaceCategory.MIKVAH, jerusalem, isHebrew = false)
        )
        assertEquals(
            "מקוואות בירושלים",
            AreaBrowseLogic.cityScreenTitle(PlaceCategory.MIKVAH, jerusalem, isHebrew = true)
        )

        // Subtitle includes admin1 when distinct from city name, omits when equal
        assertEquals(
            "New York, United States · 420 places",
            AreaBrowseLogic.cityScreenSubtitle(brooklyn, 420, isHebrew = false)
        )
        assertEquals(
            "Israel · 500 places",
            AreaBrowseLogic.cityScreenSubtitle(jerusalem, 500, isHebrew = false)
        )
        assertEquals(
            "ישראל · מקום אחד",
            AreaBrowseLogic.cityScreenSubtitle(jerusalem, 1, isHebrew = true)
        )
    }

    @Test
    fun groupByCountryOrdersByTotalPlacesDescWithUserCountryFirst() {
        val cities = listOf(antwerp, lakewood, bneiBrak, london, brooklyn, jerusalem)
        // Totals: IL = 810, US = 630, GB = 150, BE = 40

        // Without user country: IL (810) -> US (630) -> GB (150) -> BE (40)
        val noUser = AreaBrowseLogic.groupByCountry(cities, userCountryCode = null, isHebrew = false)
        assertEquals(listOf("IL", "US", "GB", "BE"), noUser.map { it.countryCode })
        assertEquals(810, noUser[0].totalPlaces)
        assertEquals(listOf("Jerusalem", "Bnei Brak"), noUser[0].cities.map { it.name })
        assertEquals(630, noUser[1].totalPlaces)
        assertEquals(listOf("Brooklyn", "Lakewood"), noUser[1].cities.map { it.name })

        // With user country = BE (smallest total): BE comes first and isUserCountry=true; rest stay by total desc
        val belgianUser = AreaBrowseLogic.groupByCountry(cities, userCountryCode = "be", isHebrew = false)
        assertEquals(listOf("BE", "IL", "US", "GB"), belgianUser.map { it.countryCode })
        assertTrue(belgianUser[0].isUserCountry)
        assertFalse(belgianUser[1].isUserCountry)
    }

    @Test
    fun detectUserCountryUsesNearestCityWithinRadiusOrFallsBackToLocale() {
        val cities = listOf(brooklyn, lakewood, jerusalem, london)

        // Near Jerusalem
        assertEquals(
            "IL",
            AreaBrowseLogic.detectUserCountryCode(cities, userLat = 31.78, userLng = 35.22, localeCountry = "US")
        )
        // Near NYC
        assertEquals(
            "US",
            AreaBrowseLogic.detectUserCountryCode(cities, userLat = 40.71, userLng = -74.00, localeCountry = "IL")
        )
        // Far away from any listed city (Tokyo) -> falls back to locale
        assertEquals(
            "GB",
            AreaBrowseLogic.detectUserCountryCode(cities, userLat = 35.68, userLng = 139.76, localeCountry = "gb")
        )
        // No location -> falls back to locale
        assertEquals(
            "IL",
            AreaBrowseLogic.detectUserCountryCode(cities, userLat = null, userLng = null, localeCountry = "IL")
        )
    }

    @Test
    fun localFilterMatchesNameHebrewNameAdmin1AndCountryName() {
        val hood = Area(
            id = 9001L,
            kind = "neighborhood",
            name = "Brooklyn Heights",
            countryCode = "US",
            admin1 = "New York",
            cityId = brooklyn.id,
            places = 10,
        )
        val input = listOf(brooklyn, lakewood, jerusalem, bneiBrak, london, hood)

        // Excludes neighborhood rows even when empty query
        assertEquals(5, AreaBrowseLogic.filterCities(input, "", isHebrew = false).size)

        // Match English city name (case-insensitive)
        assertEquals(
            listOf("Brooklyn"),
            AreaBrowseLogic.filterCities(input, "brook", isHebrew = false).map { it.name }
        )

        // Match Hebrew city name even in English UI
        assertEquals(
            listOf("Jerusalem"),
            AreaBrowseLogic.filterCities(input, "ירוש", isHebrew = false).map { it.name }
        )

        // Match US state (admin1)
        assertEquals(
            listOf("Lakewood"),
            AreaBrowseLogic.filterCities(input, "new jersey", isHebrew = false).map { it.name }
        )

        // Match country name in English
        assertEquals(
            listOf("Jerusalem", "Bnei Brak"),
            AreaBrowseLogic.filterCities(input, "israel", isHebrew = false).map { it.name }
        )

        // Match country name in Hebrew
        assertEquals(
            listOf("Jerusalem", "Bnei Brak"),
            AreaBrowseLogic.filterCities(input, "ישראל", isHebrew = true).map { it.name }
        )
    }

    @Test
    fun neighborhoodCountingFiltersZeroCountAndSortsByCountDescThenName() {
        val boroPark = Area(id = 101L, kind = "neighborhood", name = "Borough Park", nameHe = "בורו פארק", cityId = brooklyn.id)
        val flatbush = Area(id = 102L, kind = "neighborhood", name = "Flatbush", nameHe = "פלטבוש", cityId = brooklyn.id)
        val crownHeights = Area(id = 103L, kind = "neighborhood", name = "Crown Heights", nameHe = "קראון הייטס", cityId = brooklyn.id)
        val emptyHood = Area(id = 104L, kind = "neighborhood", name = "Red Hook", cityId = brooklyn.id)

        val places = listOf(
            Place(id = "1", category = "shul", nameEn = "Shul A", address = "123 13th Ave", neighborhoodId = 101L),
            Place(id = "2", category = "shul", nameEn = "Shul B", address = "456 16th Ave", neighborhoodId = 101L),
            Place(id = "3", category = "shul", nameEn = "Shul C", address = "789 Ave J", neighborhoodId = 102L),
            Place(id = "4", category = "shul", nameEn = "Shul D", address = "770 Eastern Pkwy", neighborhoodId = 103L),
            Place(id = "5", category = "shul", nameEn = "Shul E", address = "999 Main St", neighborhoodId = null),
        )

        val counts = AreaBrowseLogic.countNeighborhoods(
            places = places,
            neighborhoods = listOf(brooklyn, emptyHood, flatbush, boroPark, crownHeights),
        )

        // Excludes city row and zero-count neighborhood; sorts Boro Park (2), then Crown Heights (1) before Flatbush (1) alphabetically
        assertEquals(listOf(101L, 103L, 102L), counts.map { it.area.id })
        assertEquals(listOf(2, 1, 1), counts.map { it.count })

        // Neighborhood filtering
        assertEquals(5, AreaBrowseLogic.filterPlacesByNeighborhood(places, null).size)
        assertEquals(listOf("1", "2"), AreaBrowseLogic.filterPlacesByNeighborhood(places, 101L).map { it.id })

        // Place subtitle includes neighborhood when on All, omits when specific neighborhood selected
        val hoodsById = listOf(boroPark, flatbush, crownHeights).associateBy { it.id }
        assertEquals(
            "Borough Park · 123 13th Ave",
            AreaBrowseLogic.placeSubtitleInCity(places[0], hoodsById, selectedNeighborhoodId = null, isHebrew = false)
        )
        assertEquals(
            "בורו פארק · 123 13th Ave",
            AreaBrowseLogic.placeSubtitleInCity(places[0], hoodsById, selectedNeighborhoodId = null, isHebrew = true)
        )
        assertEquals(
            "123 13th Ave",
            AreaBrowseLogic.placeSubtitleInCity(places[0], hoodsById, selectedNeighborhoodId = 101L, isHebrew = false)
        )
        assertEquals(
            "999 Main St",
            AreaBrowseLogic.placeSubtitleInCity(places[4], hoodsById, selectedNeighborhoodId = null, isHebrew = false)
        )
    }

    @Test
    fun supabaseApiAreaCountsAndPlacesInCitySendExpectedRequests() = runTest {
        val captured = mutableListOf<Triple<String, String, String>>()
        val client = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val req = chain.request()
                val bodyStr = req.body?.let { b ->
                    Buffer().also { b.writeTo(it) }.readUtf8()
                }.orEmpty()
                captured += Triple(req.method, req.url.toString(), bodyStr)

                val responseJson = when {
                    req.url.encodedPath.endsWith("/rpc/area_counts") -> """
                        [
                          {"id":5110302,"kind":"city","name":"Brooklyn","name_he":"ברוקלין","country_code":"US","admin1":"New York","city_id":null,"latitude":40.65,"longitude":-73.95,"places":420}
                        ]
                    """.trimIndent()
                    req.url.encodedPath.endsWith("/places") -> """
                        [
                          {"id":"p1","category":"shul","name_en":"Shomrei Shabbos","name_he":"שומרי שבת","address":"5320 13th Ave","latitude":40.63,"longitude":-73.99,"city_id":5110302,"neighborhood_id":9001}
                        ]
                    """.trimIndent()
                    else -> "[]"
                }
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(responseJson.toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()

        val api = SupabaseApi("https://example.supabase.co", "anon-key", client = client)

        val areas = api.areaCounts(category = PlaceCategory.SHUL, country = null, cityId = null)
        assertEquals(1, areas.size)
        assertEquals("Brooklyn", areas[0].name)

        val places = api.placesInCity(cityId = 5110302L, category = PlaceCategory.SHUL)
        assertEquals(1, places.size)
        assertEquals(5110302L, places[0].cityId)
        assertEquals(9001L, places[0].neighborhoodId)

        assertEquals("POST", captured[0].first)
        assertEquals("https://example.supabase.co/rest/v1/rpc/area_counts", captured[0].second)
        assertTrue(captured[0].third.contains("\"p_category\":\"shul\""))
        assertTrue(captured[0].third.contains("\"p_country\":null"))
        assertTrue(captured[0].third.contains("\"p_city\":null"))

        assertEquals("GET", captured[1].first)
        assertTrue(captured[1].second.contains("/rest/v1/places?"))
        assertTrue(captured[1].second.contains("city_id=eq.5110302"))
        assertTrue(captured[1].second.contains("status=eq.approved"))
        assertTrue(captured[1].second.contains("category=eq.shul"))
        assertTrue(captured[1].second.contains("order=name_en"))
        assertTrue(captured[1].second.contains("limit=3000"))
        assertTrue(captured[1].second.contains("neighborhood_id"))
    }

    @Test
    fun repositoryCachesCityCountsInMemoryAndDisk() = runTest {
        var networkCalls = 0
        var failNetwork = false
        val client = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                networkCalls++
                if (failNetwork) throw IOException("offline")
                val body = """
                    [
                      {"id":5110302,"kind":"city","name":"Brooklyn","country_code":"US","admin1":"New York","latitude":40.65,"longitude":-73.95,"places":420},
                      {"id":9001,"kind":"neighborhood","name":"Boro Park","country_code":"US","city_id":5110302,"latitude":40.63,"longitude":-73.99,"places":100}
                    ]
                """.trimIndent()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()

        val tempDir = Files.createTempDirectory("mikva-area-cache-test").toFile()
        try {
            val api = SupabaseApi("https://example.supabase.co", "anon-key", client = client)
            val diskCache = DiskOfflineCache(tempDir)
            val repo1 = MikvaRepository(api = api, cache = diskCache)

            // First call fetches online and filters to cities only
            val first = repo1.getCityCounts(PlaceCategory.SHUL)
            assertEquals(1, networkCalls)
            assertEquals(1, first.data.size)
            assertEquals("Brooklyn", first.data[0].name)

            // Second call hits memory cache (no network call)
            val second = repo1.getCityCounts(PlaceCategory.SHUL)
            assertEquals(1, networkCalls)
            assertEquals(1, second.data.size)

            // Fresh repository instance (cold memory) hits disk cache (no network call)
            val repo2 = MikvaRepository(api = api, cache = DiskOfflineCache(tempDir))
            val third = repo2.getCityCounts(PlaceCategory.SHUL)
            assertEquals(1, networkCalls)
            assertEquals(1, third.data.size)

            // Forced refresh when offline returns cached fallback with fromCache=true
            failNetwork = true
            val offlineFallback = repo2.getCityCounts(PlaceCategory.SHUL, forceRefresh = true)
            assertEquals(2, networkCalls)
            assertTrue(offlineFallback.fromCache)
            assertEquals(1, offlineFallback.data.size)
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
