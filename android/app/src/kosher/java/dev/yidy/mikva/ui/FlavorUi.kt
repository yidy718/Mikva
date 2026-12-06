package dev.yidy.mikva.ui

import androidx.compose.runtime.Composable
import dev.yidy.mikva.data.model.MikvahForFilter
import dev.yidy.mikva.data.model.Place
import dev.yidy.mikva.data.model.PlaceCategory

/**
 * Kosher-flavor UI hooks: no photos, no map tab, no Shabbat web-planner tab, no community links.
 */
object FlavorUi {
    const val hasMapTab: Boolean = false
    const val hasShabbatTab: Boolean = false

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
    ) = Unit

    @Composable
    @Suppress("UNUSED_PARAMETER")
    fun ShabbatTabContent(
        state: MikvaUiState,
        onRequestLocationPermission: () -> Unit,
        onOpenPlace: (Place) -> Unit,
        onClearTargetPlace: () -> Unit,
    ) = Unit
}
