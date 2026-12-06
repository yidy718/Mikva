package dev.yidy.mikva.ui

import android.content.Context
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.yidy.mikva.data.auth.AuthSessionManager
import dev.yidy.mikva.data.model.MikvahForFilter
import dev.yidy.mikva.data.model.Place
import dev.yidy.mikva.data.model.PlaceCategory
import dev.yidy.mikva.full.map.MapTabScreen as FullMapTabScreen
import dev.yidy.mikva.full.shabbat.ShabbatTabScreen as FullShabbatTabScreen
import dev.yidy.mikva.full.submit.AddPlacePhotosPickerSection
import dev.yidy.mikva.full.submit.AddPlacePinMapSection
import dev.yidy.mikva.full.submit.PhotoStorageUploader
import dev.yidy.mikva.full.ui.CommunityLinksSection
import dev.yidy.mikva.full.ui.PlaceDetailPhotosStrip
import dev.yidy.mikva.full.ui.PlaceListThumbnailView
import dev.yidy.mikva.full.ui.PrefetchListPhotosEffect

/**
 * Full-flavor UI hooks: Photos (Coil), Community Links, MapLibre Map tab, and Shabbat Planner tab.
 */
object FlavorUi {
    const val hasMapTab: Boolean = true
    const val hasShabbatTab: Boolean = true
    const val allowsWebsiteField: Boolean = true
    const val allowsPhotoUpload: Boolean = true

    @Composable
    fun PrefetchListPhotos(places: List<Place>) {
        PrefetchListPhotosEffect(places)
    }

    @Composable
    fun PlaceListThumbnail(place: Place) {
        PlaceListThumbnailView(place)
    }

    @Composable
    fun PlaceDetailPhotos(place: Place, isHebrew: Boolean) {
        PlaceDetailPhotosStrip(place = place, isHebrew = isHebrew)
    }

    @Composable
    fun PlaceDetailCommunityLinks(place: Place, isHebrew: Boolean) {
        CommunityLinksSection(
            lat = place.latitude,
            lng = place.longitude,
            isHebrew = isHebrew,
        )
    }

    @Composable
    fun PlaceDetailGoogleMapsAction(place: Place, isHebrew: Boolean) {
        val context = LocalContext.current
        OutlinedButton(onClick = { ExternalActions.openGoogleMapsPlace(context, place, isHebrew) }) {
            Icon(Icons.Filled.Map, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Google Maps")
        }
    }

    @Composable
    fun PlaceDetailShabbatAction(
        place: Place,
        isHebrew: Boolean,
        onPlanShabbat: () -> Unit,
    ) {
        OutlinedButton(onClick = onPlanShabbat) {
            Icon(Icons.Filled.NightsStay, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (isHebrew) "שבת כאן" else "Shabbat here")
        }
    }

    @Composable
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
    ) {
        FullMapTabScreen(
            state = state,
            onSelectCategory = onSelectCategory,
            onSelectMikvahFilter = onSelectMikvahFilter,
            onSelectMeatDairyFilter = onSelectMeatDairyFilter,
            onRequestLocationPermission = onRequestLocationPermission,
            onOpenPlace = onOpenPlace,
            onToggleFavorite = onToggleFavorite,
            onAddPlace = onAddPlace,
            onClearMapTarget = onClearMapTarget,
        )
    }

    @Composable
    fun ShabbatTabContent(
        state: MikvaUiState,
        onRequestLocationPermission: () -> Unit,
        onOpenPlace: (Place) -> Unit,
        onClearTargetPlace: () -> Unit,
    ) {
        FullShabbatTabScreen(
            state = state,
            onRequestLocationPermission = onRequestLocationPermission,
            onOpenPlace = onOpenPlace,
            onClearTargetPlace = onClearTargetPlace,
        )
    }

    @Composable
    fun AddPlacePhotosSection(
        photoUris: List<String>,
        onPhotoUrisChange: (List<String>) -> Unit,
        isHebrew: Boolean,
    ) {
        AddPlacePhotosPickerSection(
            photoUris = photoUris,
            onPhotoUrisChange = onPhotoUrisChange,
            isHebrew = isHebrew,
        )
    }

    @Composable
    fun AddPlaceMapPinSection(
        latitude: Double?,
        longitude: Double?,
        onPickPin: (Double, Double) -> Unit,
        isHebrew: Boolean,
    ) {
        AddPlacePinMapSection(
            latitude = latitude,
            longitude = longitude,
            onPickPin = onPickPin,
            isHebrew = isHebrew,
        )
    }

    suspend fun uploadPlacePhotos(
        context: Context,
        photoUris: List<String>,
        authManager: AuthSessionManager,
    ): List<String> {
        if (photoUris.isEmpty()) return emptyList()
        return PhotoStorageUploader().encodeAndUploadAll(
            context = context,
            photoUris = photoUris,
            authManager = authManager,
        )
    }
}
