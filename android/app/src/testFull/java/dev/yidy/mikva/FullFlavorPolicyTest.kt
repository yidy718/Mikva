package dev.yidy.mikva

import dev.yidy.mikva.data.model.ExternalPhoto
import dev.yidy.mikva.data.model.Place
import dev.yidy.mikva.full.data.PlacePhotosHelper
import dev.yidy.mikva.full.map.MapStyleBuilder
import dev.yidy.mikva.ui.ExternalActions
import dev.yidy.mikva.ui.FlavorInit
import dev.yidy.mikva.ui.FlavorUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FullFlavorPolicyTest {

    @Test
    fun fullBuildConfigFlagsAreSet() {
        assertFalse("IS_KOSHER_FLAVOR must be false in full flavor", BuildConfig.IS_KOSHER_FLAVOR)
        assertTrue("ALLOW_WEBSITE_LINKS must be true in full flavor", BuildConfig.ALLOW_WEBSITE_LINKS)
        assertTrue("ExternalActions.allowsWebsiteLinks must be true in full flavor", ExternalActions.allowsWebsiteLinks)
        assertTrue("ExternalActions.supportsShare must be true in full flavor", ExternalActions.supportsShare)
        assertTrue("ExternalActions.supportsGoogleMapsSearch must be true in full flavor", ExternalActions.supportsGoogleMapsSearch)
        assertTrue("FlavorUi.hasMapTab must be true in full flavor", FlavorUi.hasMapTab)
        assertTrue("FlavorUi.hasShabbatTab must be true in full flavor", FlavorUi.hasShabbatTab)
        assertTrue("FlavorUi.allowsWebsiteField must be true in full flavor", FlavorUi.allowsWebsiteField)
        assertTrue("FlavorUi.allowsPhotoUpload must be true in full flavor", FlavorUi.allowsPhotoUpload)
    }

    @Test
    fun fullAllowlistIncludesRequiredHostsOnly() {
        val hosts = FlavorInit.allowedHosts("https://example.supabase.co")
        assertTrue("example.supabase.co" in hosts)
        assertTrue("commons.wikimedia.org" in hosts)
        assertTrue("upload.wikimedia.org" in hosts)
        assertTrue("api.mapbox.com" in hosts)
        assertTrue("www.hebcal.com" in hosts)
        assertTrue("mikva.yidy.dev" in hosts)
        assertFalse("tile.openstreetmap.org" in hosts)
        assertFalse("google.com" in hosts)
    }

    @Test
    fun shareUrlAndTextMatchSpec() {
        val place = Place(
            id = "abc-123",
            category = "mikvah",
            nameEn = "Lakewood Mikvah",
            nameHe = "מקווה לייקווד",
        )
        assertEquals(
            "https://mikva.yidy.dev/map?place=abc-123",
            ExternalActions.placeShareUrl("abc-123"),
        )
        assertEquals(
            "Lakewood Mikvah\nhttps://mikva.yidy.dev/map?place=abc-123",
            ExternalActions.placeShareText(place, he = false),
        )
        assertEquals(
            "מקווה לייקווד\nhttps://mikva.yidy.dev/map?place=abc-123",
            ExternalActions.placeShareText(place, he = true),
        )
    }

    @Test
    fun googleMapsSearchUrlEncodesNameAndAddress() {
        val place = Place(
            id = "p-gm",
            category = "food",
            nameEn = "Bagel & Grill",
            address = "123 Main St, Lakewood, NJ",
            latitude = 40.09,
            longitude = -74.21,
        )
        assertEquals(
            "https://www.google.com/maps/search/?api=1&query=Bagel+%26+Grill+123+Main+St%2C+Lakewood%2C+NJ",
            ExternalActions.googleMapsSearchUrl(place, he = false),
        )
    }

    @Test
    fun photoItemsCollectUploadedAndExternalWithCredit() {
        val place = Place(
            id = "p1",
            category = "shul",
            nameEn = "Congregation Beth Israel",
            photos = listOf(
                "https://example.supabase.co/storage/v1/object/public/mikvah-photos/a.jpg",
                "http://insecure.example.com/blocked.jpg",
            ),
            externalPhoto = ExternalPhoto(
                url = "https://commons.wikimedia.org/wiki/Special:FilePath/Test.jpg?width=800",
                credit = "Wikimedia Commons",
                link = "https://commons.wikimedia.org/wiki/File:Test.jpg",
            ),
        )
        val items = PlacePhotosHelper.photoItems(place)
        assertEquals(2, items.size)
        assertFalse(items[0].isExternal)
        assertEquals("https://example.supabase.co/storage/v1/object/public/mikvah-photos/a.jpg", items[0].url)
        assertTrue(items[1].isExternal)
        assertEquals("Wikimedia Commons", items[1].credit)
        assertEquals("https://commons.wikimedia.org/wiki/File:Test.jpg", items[1].creditLink)
    }

    @Test
    fun mapStyleUsesMapboxAndNeverOsmTileServers() {
        val json = MapStyleBuilder.mapboxStreetsRasterStyleJson("pk.test_token")
        assertTrue(json.contains("https://api.mapbox.com/styles/v1/mapbox/streets-v12/tiles/512/{z}/{x}/{y}@2x?access_token=pk.test_token"))
        assertFalse(json.contains("tile.openstreetmap.org"))
    }

    @Test
    fun pinIconSelectionCoversEveryKind() {
        assertEquals(
            MapStyleBuilder.PIN_MIKVAH_WOMEN,
            MapStyleBuilder.pinIconIdFor(Place(id = "1", category = "mikvah", mikvahType = "women_only")),
        )
        assertEquals(
            MapStyleBuilder.PIN_MIKVAH_MEN,
            MapStyleBuilder.pinIconIdFor(Place(id = "2", category = "shul"), asMikvah = true),
        )
        assertEquals(
            MapStyleBuilder.PIN_SHUL,
            MapStyleBuilder.pinIconIdFor(Place(id = "3", category = "shul")),
        )
        assertEquals(
            MapStyleBuilder.PIN_FOOD_SHOP,
            MapStyleBuilder.pinIconIdFor(Place(id = "4", category = "food", foodTypes = listOf("bakery"))),
        )
        assertEquals(
            MapStyleBuilder.PIN_FOOD_RESTAURANT,
            MapStyleBuilder.pinIconIdFor(Place(id = "5", category = "food", foodTypes = listOf("restaurant"))),
        )
        assertEquals(
            MapStyleBuilder.PIN_KEVER,
            MapStyleBuilder.pinIconIdFor(Place(id = "6", category = "kever")),
        )
        assertEquals(
            MapStyleBuilder.PIN_ORCHIM,
            MapStyleBuilder.pinIconIdFor(Place(id = "7", category = "hachnasat_orchim")),
        )
    }
}
