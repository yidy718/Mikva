package dev.yidy.mikva.data.network

import dev.yidy.mikva.BuildConfig
import dev.yidy.mikva.data.MikvaRepository
import dev.yidy.mikva.data.cache.MemoryOfflineCache
import dev.yidy.mikva.data.model.PlaceCategory
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Live read-only integration tests against the Mikva Supabase REST API using the public anon key.
 * Verifies nearby_places, place details, minyanim, hechshers, and search.
 */
class LiveSupabaseApiTest {

    private val api = SupabaseApi(
        supabaseUrl = BuildConfig.SUPABASE_URL,
        anonKey = BuildConfig.SUPABASE_ANON_KEY,
    )

    private val repo = MikvaRepository(api = api, cache = MemoryOfflineCache())

    @Test
    fun fetchesHechshersFromLiveApi() = runBlocking {
        assumeTrue("Supabase credentials missing in local.properties", api.isConfigured)
        val hechshers = api.getHechshers()
        assertTrue("Expected non-empty hechshers list", hechshers.isNotEmpty())
        assertTrue(hechshers.all { it.id.isNotBlank() && it.name.isNotBlank() })
    }

    @Test
    fun fetchesNearbyMikvahsShulsAndFoodInLakewood() = runBlocking {
        assumeTrue("Supabase credentials missing in local.properties", api.isConfigured)
        // Lakewood, NJ
        val lat = 40.0979
        val lng = -74.2179

        val mikvahs = api.nearbyPlaces(lat, lng, radiusMeters = 30_000, category = PlaceCategory.MIKVAH)
        assertTrue("Expected mikvahs near Lakewood, got ${mikvahs.size}", mikvahs.isNotEmpty())
        val firstMikvah = mikvahs.first()
        assertNotNull(firstMikvah.distanceM)

        // Verify full place detail endpoint
        val detail = api.getPlace(firstMikvah.id)
        assertNotNull("Expected getPlace to return detail for ${firstMikvah.id}", detail)
        assertTrue(detail!!.id == firstMikvah.id)

        // Verify food & hechsher mapping
        val food = api.nearbyPlaces(lat, lng, radiusMeters = 30_000, category = PlaceCategory.FOOD)
        assertTrue("Expected kosher food places near Lakewood, got ${food.size}", food.isNotEmpty())
        val hechshers = repo.getHechshers()
        assertTrue(hechshers.isNotEmpty())

        // Verify shuls & minyanim endpoint (returns list, possibly empty for a given shul)
        val shuls = api.nearbyPlaces(lat, lng, radiusMeters = 30_000, category = PlaceCategory.SHUL)
        assertTrue("Expected shuls near Lakewood, got ${shuls.size}", shuls.isNotEmpty())
        val minyanim = api.getMinyanim(shuls.first().id)
        assertNotNull(minyanim)
    }

    @Test
    fun searchesPlacesByName() = runBlocking {
        assumeTrue("Supabase credentials missing in local.properties", api.isConfigured)
        val results = api.searchPlaces("Mikvah")
        assertFalse("Expected search results for 'Mikvah'", results.isEmpty())
    }
}
