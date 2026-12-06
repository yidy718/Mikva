package dev.yidy.mikva.ui

import android.content.Context
import androidx.compose.runtime.Composable
import dev.yidy.mikva.data.auth.AuthSessionManager
import dev.yidy.mikva.data.model.MikvahForFilter
import dev.yidy.mikva.data.model.Place
import dev.yidy.mikva.data.model.PlaceCategory

/**
 * Kosher-flavor UI hooks: no photos, no website field, no map tab, no Shabbat web-planner tab, no community links.
 */
object FlavorUi {
    const val hasMapTab: Boolean = false
    const val hasShabbatTab: Boolean = false
    const val allowsWebsiteField: Boolean = false
    const val allowsPhotoUpload: Boolean = false

    @Composable
    @Suppress("UNUSED_PARAMETER")
    fun PrefetchListPhotos(places: List<Place>) = Unit

    @Composable
    @Suppress("UNUSED_PARAMETER")
    fun PlaceListThumbnail(place: Place) = Unit

    @Composable
    @Suppress("UNUSED_PARAMETER")
    fun PlaceDetailPhotos(place: Place, isHebrew: Boolean) = Unit

    @Composable
    @Suppress("UNUSED_PARAMETER")
    fun PlaceDetailCommunityLinks(place: Place, isHebrew: Boolean) = Unit

    @Composable
    @Suppress("UNUSED_PARAMETER")
    fun PlaceDetailGoogleMapsAction(place: Place, isHebrew: Boolean) = Unit

    @Composable
    @Suppress("UNUSED_PARAMETER")
    fun PlaceDetailShabbatAction(
        place: Place,
        isHebrew: Boolean,
        onPlanShabbat: () -> Unit,
    ) = Unit

    @Composable
    @Suppress("UNUSED_PARAMETER")
    fun MapTabContent(
        state: MikvaUiState,
        onSelectCategory: (PlaceCategory) -> Unit,
        onSelectMikvahFilter: (MikvahForFilter) -> Unit,
        onSelectMeatDairyFilter: (String?) -> Unit,
        onRequestLocationPermission: () -> Unit,
        onOpenPlace: (Place) -> Unit,
        onToggleFavorite: (Place) -> Unit,
        onAddPlace: () -> Unit,
        onClearMapTarget: () -> Unit,
    ) = Unit

    @Composable
    @Suppress("UNUSED_PARAMETER")
    fun ShabbatTabContent(
        state: MikvaUiState,
        onRequestLocationPermission: () -> Unit,
        onOpenPlace: (Place) -> Unit,
        onClearTargetPlace: () -> Unit,
    ) = Unit

    @Composable
    @Suppress("UNUSED_PARAMETER")
    fun AddPlacePhotosSection(
        photoUris: List<String>,
        onPhotoUrisChange: (List<String>) -> Unit,
        isHebrew: Boolean,
    ) = Unit

    @Composable
    @Suppress("UNUSED_PARAMETER")
    fun AddPlaceMapPinSection(
        latitude: Double?,
        longitude: Double?,
        onPickPin: (Double, Double) -> Unit,
        isHebrew: Boolean,
    ) = Unit

    @Suppress("UNUSED_PARAMETER")
    suspend fun uploadPlacePhotos(
        context: Context,
        photoUris: List<String>,
        authManager: AuthSessionManager,
    ): List<String> = emptyList()
}
