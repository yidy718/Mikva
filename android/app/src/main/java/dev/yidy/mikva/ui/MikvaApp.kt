package dev.yidy.mikva.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Hotel
import androidx.compose.material.icons.filled.LocationCity
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.yidy.mikva.BuildConfig
import dev.yidy.mikva.R
import dev.yidy.mikva.data.format.PlaceFormatter
import dev.yidy.mikva.data.hours.WeeklyHoursDraft
import dev.yidy.mikva.data.model.Area
import dev.yidy.mikva.data.model.Hechsher
import dev.yidy.mikva.data.model.MikvahForFilter
import dev.yidy.mikva.data.model.Minyan
import dev.yidy.mikva.data.model.Place
import dev.yidy.mikva.data.model.Town
import dev.yidy.mikva.data.model.PlaceCategory
import dev.yidy.mikva.data.submit.GeocodeResult
import dev.yidy.mikva.data.submit.MinyanDraft
import dev.yidy.mikva.data.submit.PlaceSubmissionDraft
import dev.yidy.mikva.data.submit.SubmittedPlace

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MikvaAppRoot(
    state: MikvaUiState,
    onToggleLanguage: () -> Unit,
    onSelectTab: (MainTab) -> Unit,
    onSelectCategory: (PlaceCategory) -> Unit,
    onSelectMikvahFilter: (MikvahForFilter) -> Unit,
    onSelectMeatDairyFilter: (String?) -> Unit,
    onRequestLocationPermission: () -> Unit,
    onRefreshNearby: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSelectSearchTown: (Town?) -> Unit,
    onSelectSearchCategory: (PlaceCategory?) -> Unit,
    onSubmitSearch: () -> Unit,
    onOpenPlace: (Place) -> Unit,
    onClosePlace: () -> Unit,
    onToggleFavorite: (Place) -> Unit,
    onPlanShabbatAt: (Place) -> Unit = {},
    onClearShabbatTarget: () -> Unit = {},
    onClearMapTarget: () -> Unit = {},
    onOpenBrowseCities: () -> Unit = {},
    onCloseBrowseCities: () -> Unit = {},
    onSelectBrowseCategory: (PlaceCategory) -> Unit = {},
    onBrowseQueryChange: (String) -> Unit = {},
    onToggleBrowseCountry: (String, Set<String>) -> Unit = { _, _ -> },
    onRetryBrowseCities: () -> Unit = {},
    onOpenBrowseCity: (Area) -> Unit = {},
    onCloseBrowseCity: () -> Unit = {},
    onSelectBrowseCityCategory: (PlaceCategory) -> Unit = {},
    onSelectBrowseCityNeighborhood: (Long?) -> Unit = {},
    onOpenBrowseCityOnMap: () -> Unit = {},
    onRetryBrowseCityPlaces: () -> Unit = {},
    onOpenAccount: () -> Unit = {},
    onCloseAccount: () -> Unit = {},
    onChangeAuthMode: (AuthMode) -> Unit = {},
    onSignIn: (String, String) -> Unit = { _, _ -> },
    onSignUp: (String, String) -> Unit = { _, _ -> },
    onResetPassword: (String) -> Unit = {},
    onSignOut: () -> Unit = {},
    onRefreshMyPlaces: () -> Unit = {},
    onOpenApprovedPlace: (SubmittedPlace) -> Unit = {},
    onOpenAddPlace: () -> Unit = {},
    onOpenAddPlaceFromAccount: () -> Unit = {},
    onCloseAddPlace: () -> Unit = {},
    onAddPlaceDraftChange: (PlaceSubmissionDraft) -> Unit = {},
    onAddPlaceAddressChange: (String) -> Unit = {},
    onAddPlaceSelectGeocode: (GeocodeResult) -> Unit = {},
    onAddPlaceUseMyLocation: () -> Unit = {},
    onAddPlacePickMapPin: (Double, Double) -> Unit = { _, _ -> },
    onAddPlacePhotoUrisChange: (List<String>) -> Unit = {},
    onAddPlaceSubmit: () -> Unit = {},
    onAddPlaceDismissDuplicates: () -> Unit = {},
    onAddPlaceConfirmDuplicates: () -> Unit = {},
    onOpenUpdateHours: (Place) -> Unit = {},
    onCloseUpdateHours: () -> Unit = {},
    onUpdateHoursDraftChange: (WeeklyHoursDraft) -> Unit = {},
    onUpdateHoursNoteChange: (String) -> Unit = {},
    onSubmitUpdateHours: () -> Unit = {},
    onOpenUpdateMinyanim: (Place, List<Minyan>) -> Unit = { _, _ -> },
    onCloseUpdateMinyanim: () -> Unit = {},
    onUpdateMinyanimDraftsChange: (List<MinyanDraft>) -> Unit = {},
    onUpdateMinyanimNoteChange: (String) -> Unit = {},
    onSubmitUpdateMinyanim: () -> Unit = {},
) {
    val layoutDirection = if (state.isHebrew) LayoutDirection.Rtl else LayoutDirection.Ltr
    CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
        val updateHoursState = state.updateHours
        if (updateHoursState != null) {
            UpdateHoursScreen(
                uiState = updateHoursState,
                isHebrew = state.isHebrew,
                onBack = onCloseUpdateHours,
                onDraftChange = onUpdateHoursDraftChange,
                onNoteChange = onUpdateHoursNoteChange,
                onSubmit = onSubmitUpdateHours,
            )
            return@CompositionLocalProvider
        }

        val updateMinyanimState = state.updateMinyanim
        if (updateMinyanimState != null) {
            UpdateMinyanimScreen(
                uiState = updateMinyanimState,
                isHebrew = state.isHebrew,
                onBack = onCloseUpdateMinyanim,
                onDraftsChange = onUpdateMinyanimDraftsChange,
                onNoteChange = onUpdateMinyanimNoteChange,
                onSubmit = onSubmitUpdateMinyanim,
            )
            return@CompositionLocalProvider
        }

        if (state.showAddPlaceScreen) {
            AddPlaceScreen(
                uiState = state.addPlace,
                hechshers = state.hechshers,
                isHebrew = state.isHebrew,
                onBack = onCloseAddPlace,
                onDraftChange = onAddPlaceDraftChange,
                onAddressInputChange = onAddPlaceAddressChange,
                onSelectGeocodeResult = onAddPlaceSelectGeocode,
                onUseMyLocation = onAddPlaceUseMyLocation,
                onPickMapPin = onAddPlacePickMapPin,
                onPhotoUrisChange = onAddPlacePhotoUrisChange,
                onSubmit = onAddPlaceSubmit,
                onDismissDuplicates = onAddPlaceDismissDuplicates,
                onConfirmSubmitDespiteDuplicates = onAddPlaceConfirmDuplicates,
            )
            return@CompositionLocalProvider
        }

        if (state.showAccountScreen) {
            AccountScreen(
                session = state.authSession,
                authMode = state.authMode,
                authBusy = state.authBusy,
                authError = state.authError,
                authNotice = state.authNotice,
                continueReason = state.authContinueReason,
                myPlaces = state.myPlaces,
                myPlacesLoading = state.myPlacesLoading,
                myPlacesError = state.myPlacesError,
                isHebrew = state.isHebrew,
                onBack = onCloseAccount,
                onChangeAuthMode = onChangeAuthMode,
                onSignIn = onSignIn,
                onSignUp = onSignUp,
                onResetPassword = onResetPassword,
                onSignOut = onSignOut,
                onAddPlace = onOpenAddPlaceFromAccount,
                onRefreshMyPlaces = onRefreshMyPlaces,
                onOpenApprovedPlace = onOpenApprovedPlace,
            )
            return@CompositionLocalProvider
        }

        val selected = state.selectedPlace
        if (selected != null) {
            PlaceDetailScreen(
                initialPlace = selected,
                details = state.placeDetails,
                loading = state.detailLoading,
                hechshers = state.hechshers,
                isFavorite = selected.id in state.favoriteIds,
                isHebrew = state.isHebrew,
                onBack = onClosePlace,
                onToggleFavorite = onToggleFavorite,
                onPlanShabbat = if (FlavorUi.hasShabbatTab) onPlanShabbatAt else null,
                onUpdateHours = onOpenUpdateHours,
                onUpdateMinyanim = onOpenUpdateMinyanim,
            )
            return@CompositionLocalProvider
        }

        val activeBrowseCity = state.browseCity
        if (activeBrowseCity != null) {
            BrowseCityScreen(
                uiState = activeBrowseCity,
                favoriteIds = state.favoriteIds,
                isHebrew = state.isHebrew,
                onBack = onCloseBrowseCity,
                onToggleLanguage = onToggleLanguage,
                onSelectCategory = onSelectBrowseCityCategory,
                onSelectNeighborhood = onSelectBrowseCityNeighborhood,
                onOpenPlace = onOpenPlace,
                onToggleFavorite = onToggleFavorite,
                onOpenOnMap = onOpenBrowseCityOnMap,
                onRetry = onRetryBrowseCityPlaces,
            )
            return@CompositionLocalProvider
        }

        if (state.showBrowseCities) {
            BrowseCitiesScreen(
                uiState = state.browseCities,
                userCoordinates = state.coordinates,
                isHebrew = state.isHebrew,
                onBack = onCloseBrowseCities,
                onToggleLanguage = onToggleLanguage,
                onSelectCategory = onSelectBrowseCategory,
                onQueryChange = onBrowseQueryChange,
                onToggleCountry = onToggleBrowseCountry,
                onSelectCity = onOpenBrowseCity,
                onRetry = onRetryBrowseCities,
            )
            return@CompositionLocalProvider
        }

        val he = state.isHebrew
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.app_name),
                                fontWeight = FontWeight.Bold,
                            )
                            if (BuildConfig.IS_KOSHER_FLAVOR) {
                                Surface(
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    shape = MaterialTheme.shapes.small,
                                ) {
                                    Text(
                                        text = if (he) "כשר" else "Kosher",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                    },
                    actions = {
                        if (state.activeTab == MainTab.NEARBY && state.hasLocationPermission) {
                            IconButton(onClick = onRefreshNearby) {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = if (he) "רענון" else "Refresh",
                                )
                            }
                        }
                        IconButton(onClick = onOpenAccount) {
                            Icon(
                                imageVector = Icons.Filled.AccountCircle,
                                contentDescription = if (he) "חשבון" else "Account",
                                tint = if (state.authSession != null) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                            )
                        }
                        TextButton(onClick = onToggleLanguage) {
                            Text(
                                text = if (he) "EN" else "עב",
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                )
            },
            floatingActionButton = {
                if (state.activeTab == MainTab.NEARBY) {
                    FloatingActionButton(onClick = onOpenAddPlace) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = if (he) "הוספת מקום" else "Add a place",
                        )
                    }
                }
            },
            bottomBar = {
                NavigationBar {
                    NavigationBarItem(
                        selected = state.activeTab == MainTab.NEARBY,
                        onClick = { onSelectTab(MainTab.NEARBY) },
                        icon = { Icon(Icons.Filled.NearMe, contentDescription = null) },
                        label = { Text(if (he) "קרוב" else "Nearby", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                    if (FlavorUi.hasMapTab) {
                        NavigationBarItem(
                            selected = state.activeTab == MainTab.MAP,
                            onClick = { onSelectTab(MainTab.MAP) },
                            icon = { Icon(Icons.Filled.Map, contentDescription = null) },
                            label = { Text(if (he) "מפה" else "Map", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        )
                    }
                    if (FlavorUi.hasShabbatTab) {
                        NavigationBarItem(
                            selected = state.activeTab == MainTab.SHABBAT,
                            onClick = { onSelectTab(MainTab.SHABBAT) },
                            icon = { Icon(Icons.Filled.NightsStay, contentDescription = null) },
                            label = { Text(if (he) "שבת" else "Shabbat", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        )
                    }
                    NavigationBarItem(
                        selected = state.activeTab == MainTab.SEARCH,
                        onClick = { onSelectTab(MainTab.SEARCH) },
                        icon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        label = { Text(if (he) "חיפוש" else "Search", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                    NavigationBarItem(
                        selected = state.activeTab == MainTab.FAVORITES,
                        onClick = { onSelectTab(MainTab.FAVORITES) },
                        icon = { Icon(Icons.Filled.Favorite, contentDescription = null) },
                        label = {
                            val count = state.favorites.size
                            val compact = FlavorUi.hasMapTab || FlavorUi.hasShabbatTab
                            Text(
                                text = if (he) {
                                    if (!compact && count > 0) "מועדפים ($count)" else "מועדפים"
                                } else {
                                    if (!compact && count > 0) "Favorites ($count)"
                                    else if (compact) "Saved"
                                    else "Favorites"
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                when (state.activeTab) {
                    MainTab.NEARBY -> NearbyTabContent(
                        state = state,
                        onSelectCategory = onSelectCategory,
                        onSelectMikvahFilter = onSelectMikvahFilter,
                        onSelectMeatDairyFilter = onSelectMeatDairyFilter,
                        onRequestLocationPermission = onRequestLocationPermission,
                        onRefreshNearby = onRefreshNearby,
                        onOpenSearchTab = { onSelectTab(MainTab.SEARCH) },
                        onOpenPlace = onOpenPlace,
                        onToggleFavorite = onToggleFavorite,
                    )
                    MainTab.MAP -> FlavorUi.MapTabContent(
                        state = state,
                        onSelectCategory = onSelectCategory,
                        onSelectMikvahFilter = onSelectMikvahFilter,
                        onSelectMeatDairyFilter = onSelectMeatDairyFilter,
                        onRequestLocationPermission = onRequestLocationPermission,
                        onOpenPlace = onOpenPlace,
                        onToggleFavorite = onToggleFavorite,
                        onAddPlace = onOpenAddPlace,
                        onClearMapTarget = onClearMapTarget,
                    )
                    MainTab.SHABBAT -> FlavorUi.ShabbatTabContent(
                        state = state,
                        onRequestLocationPermission = onRequestLocationPermission,
                        onOpenPlace = onOpenPlace,
                        onClearTargetPlace = onClearShabbatTarget,
                    )
                    MainTab.SEARCH -> SearchTabContent(
                        state = state,
                        onQueryChange = onSearchQueryChange,
                        onSelectTown = onSelectSearchTown,
                        onSelectCategory = onSelectSearchCategory,
                        onSubmit = onSubmitSearch,
                        onOpenBrowseCities = onOpenBrowseCities,
                        onOpenPlace = onOpenPlace,
                        onToggleFavorite = onToggleFavorite,
                    )
                    MainTab.FAVORITES -> FavoritesTabContent(
                        state = state,
                        onOpenPlace = onOpenPlace,
                        onToggleFavorite = onToggleFavorite,
                    )
                }
            }
        }
    }
}

@Composable
private fun NearbyTabContent(
    state: MikvaUiState,
    onSelectCategory: (PlaceCategory) -> Unit,
    onSelectMikvahFilter: (MikvahForFilter) -> Unit,
    onSelectMeatDairyFilter: (String?) -> Unit,
    onRequestLocationPermission: () -> Unit,
    onRefreshNearby: () -> Unit,
    onOpenSearchTab: () -> Unit,
    onOpenPlace: (Place) -> Unit,
    onToggleFavorite: (Place) -> Unit,
) {
    val he = state.isHebrew
    Column(modifier = Modifier.fillMaxSize()) {
        // Row of 5 kinds mirroring Android Auto Home
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (cat in PlaceCategory.entries) {
                FilterChip(
                    selected = state.selectedCategory == cat,
                    onClick = { onSelectCategory(cat) },
                    label = { Text(PlaceFormatter.categoryShortLabel(cat, he)) },
                    leadingIcon = {
                        Icon(
                            imageVector = categoryIcon(cat),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                )
            }
        }

        // Category sub-filters
        if (state.selectedCategory == PlaceCategory.MIKVAH) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = state.mikvahFilter == MikvahForFilter.ALL,
                    onClick = { onSelectMikvahFilter(MikvahForFilter.ALL) },
                    label = { Text(if (he) "הכל" else "All") },
                )
                FilterChip(
                    selected = state.mikvahFilter == MikvahForFilter.WOMEN,
                    onClick = { onSelectMikvahFilter(MikvahForFilter.WOMEN) },
                    label = { Text(if (he) "נשים" else "Women") },
                )
                FilterChip(
                    selected = state.mikvahFilter == MikvahForFilter.MEN,
                    onClick = { onSelectMikvahFilter(MikvahForFilter.MEN) },
                    label = { Text(if (he) "גברים" else "Men") },
                )
            }
        } else if (state.selectedCategory == PlaceCategory.FOOD) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val options = listOf(
                    null to (if (he) "הכל" else "All"),
                    "meat" to (if (he) "בשרי" else "Meat"),
                    "dairy" to (if (he) "חלבי" else "Dairy"),
                    "pareve" to (if (he) "פרווה" else "Pareve"),
                )
                for ((value, label) in options) {
                    FilterChip(
                        selected = state.meatDairyFilter == value,
                        onClick = { onSelectMeatDairyFilter(value) },
                        label = { Text(label) },
                    )
                }
            }
        }

        if (state.nearbyFromCache && state.filteredNearbyPlaces.isNotEmpty()) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                shape = MaterialTheme.shapes.small,
            ) {
                Text(
                    text = if (he) "ללא קליטה — מציג תוצאות שמורות אחרונות" else "Offline — showing last cached results",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }

        when {
            !state.hasLocationPermission -> {
                EmptyStateCard(
                    title = if (he) "דרושה הרשאת מיקום" else "Location permission needed",
                    body = if (he) {
                        "כדי למצוא מקוואות, בתי כנסת ואוכל כשר קרובים, אשרו גישה למיקום — או עברו ללשונית חיפוש."
                    } else {
                        "Allow location access to find nearby mikvahs, shuls, and kosher food — or use Search by town."
                    },
                    primaryLabel = if (he) "אישור מיקום" else "Enable Location",
                    onPrimary = onRequestLocationPermission,
                    secondaryLabel = if (he) "חיפוש לפי עיר" else "Search by town",
                    onSecondary = onOpenSearchTab,
                )
            }
            state.nearbyLoading && state.filteredNearbyPlaces.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(12.dp))
                        Text(if (he) "מחפש בסביבה..." else "Finding nearby places...")
                    }
                }
            }
            state.nearbyError == "NO_GPS" -> {
                EmptyStateCard(
                    title = if (he) "לא התקבל מיקום GPS" else "Waiting for GPS location",
                    body = if (he) {
                        "ודאו שהמיקום מופעל במכשיר ונסו שוב, או חפשו לפי שם או עיר."
                    } else {
                        "Make sure device location is turned on and try again, or search by name or town."
                    },
                    primaryLabel = if (he) "נסו שוב" else "Retry GPS",
                    onPrimary = onRefreshNearby,
                    secondaryLabel = if (he) "חיפוש" else "Search",
                    onSecondary = onOpenSearchTab,
                )
            }
            state.filteredNearbyPlaces.isEmpty() -> {
                EmptyStateCard(
                    title = if (he) "לא נמצאו מקומות קרובים" else "No nearby places found",
                    body = if (state.nearbyError != null) {
                        if (he) "שגיאת תקשורת. בדקו חיבור ונסו שוב." else "Could not reach server. Check connection and retry."
                    } else {
                        if (he) "לא נמצאו תוצאות ברדיוס 30 ק״מ. נסו חיפוש לפי עיר." else "Nothing found within 30 km. Try searching by town."
                    },
                    primaryLabel = if (he) "רענון" else "Refresh",
                    onPrimary = onRefreshNearby,
                    secondaryLabel = if (he) "חיפוש" else "Search",
                    onSecondary = onOpenSearchTab,
                )
            }
            else -> {
                FlavorUi.PrefetchListPhotos(state.filteredNearbyPlaces)
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(state.filteredNearbyPlaces, key = { it.id }) { place ->
                        PlaceRowCard(
                            place = place,
                            hechshers = state.hechshers,
                            isFavorite = place.id in state.favoriteIds,
                            isHebrew = he,
                            showCategoryBadge = false,
                            onClick = { onOpenPlace(place) },
                            onToggleFavorite = { onToggleFavorite(place) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchTabContent(
    state: MikvaUiState,
    onQueryChange: (String) -> Unit,
    onSelectTown: (Town?) -> Unit,
    onSelectCategory: (PlaceCategory?) -> Unit,
    onSubmit: () -> Unit,
    onOpenBrowseCities: () -> Unit,
    onOpenPlace: (Place) -> Unit,
    onToggleFavorite: (Place) -> Unit,
) {
    val he = state.isHebrew
    val town = state.selectedTown
    // In a town, the kind chips filter the town's list here; for name results the server already filtered.
    val townList = state.townPlaces.filter { state.searchCategory == null || it.category == state.searchCategory.apiValue }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = state.searchQuery,
            onValueChange = onQueryChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text(if (he) "שם, עיר או כתובת" else "Name, city or address") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = state.searchCategory == null,
                onClick = { onSelectCategory(null) },
                label = { Text(if (he) "הכל" else "All") },
            )
            for (cat in PlaceCategory.entries) {
                FilterChip(
                    selected = state.searchCategory == cat,
                    onClick = { onSelectCategory(cat) },
                    label = { Text(PlaceFormatter.categoryShortLabel(cat, he)) },
                )
            }
        }

        if (town != null) {
            // One city picked: everything there, nearest to its center first.
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.LocationOn, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(6.dp))
                Column(Modifier.weight(1f)) {
                    Text(town.label, style = MaterialTheme.typography.titleSmall, maxLines = 2)
                    Text(
                        if (he) "${townList.size} מקומות · הקרובים למרכז ראשונים" else "${townList.size} places · nearest to the center first",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = { onSelectTown(null) }) { Text(if (he) "חזרה" else "Back") }
            }
            when {
                state.townLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                townList.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = when {
                            state.searchError != null -> if (he) "שגיאת תקשורת. בדקו חיבור ונסו שוב." else "Could not reach the server. Check your connection."
                            else -> if (he) "אין מקומות מהסוג הזה בעיר הזאת" else "No places of this kind here yet"
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 16.dp),
                ) {
                    items(townList, key = { it.id }) { place ->
                        PlaceRowCard(
                            place = place,
                            hechshers = state.hechshers,
                            isFavorite = place.id in state.favoriteIds,
                            isHebrew = he,
                            showCategoryBadge = state.searchCategory == null,
                            onClick = { onOpenPlace(place) },
                            onToggleFavorite = { onToggleFavorite(place) },
                        )
                    }
                }
            }
            return@Column
        }

        when {
            state.searchLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            state.searchTowns.isNotEmpty() || state.searchResults.isNotEmpty() -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 16.dp),
                ) {
                    if (state.searchTowns.isNotEmpty()) {
                        item(key = "towns-header") { SearchSectionHeader(if (he) "ערים" else "Cities") }
                        items(state.searchTowns, key = { "town:" + it.label }) { t ->
                            TownRowCard(town = t, isHebrew = he, onClick = { onSelectTown(t) })
                        }
                    }
                    if (state.searchResults.isNotEmpty()) {
                        if (state.searchTowns.isNotEmpty()) {
                            item(key = "places-header") { SearchSectionHeader(if (he) "מקומות" else "Places") }
                        }
                        items(state.searchResults, key = { it.id }) { place ->
                            PlaceRowCard(
                                place = place,
                                hechshers = state.hechshers,
                                isFavorite = place.id in state.favoriteIds,
                                isHebrew = he,
                                showCategoryBadge = state.searchCategory == null,
                                onClick = { onOpenPlace(place) },
                                onToggleFavorite = { onToggleFavorite(place) },
                            )
                        }
                    }
                }
            }
            state.searchSubmittedOnce -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = if (state.searchError != null) {
                            if (he) "שגיאת תקשורת. בדקו חיבור ונסו שוב." else "Could not reach the server. Check your connection."
                        } else {
                            if (he) "לא נמצאו תוצאות" else "No places or cities matched your search"
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            else -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    if (state.searchQuery.isBlank()) {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onOpenBrowseCities),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            ),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.LocationCity,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(26.dp),
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = if (he) "לפי עיר" else "Browse by city",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                    Text(
                                        text = if (he) {
                                            "כל הערים והשכונות שיש בהן מקומות"
                                        } else {
                                            "Every city and neighborhood we have places in"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                                    )
                                }
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (he) "הקלידו שם מקווה, מסעדה, בית כנסת או עיר" else "Type a mikvah, restaurant, shul, or a city",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchSectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 4.dp, start = 4.dp),
    )
}

@Composable
private fun TownRowCard(town: Town, isHebrew: Boolean, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.LocationOn, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(town.label, style = MaterialTheme.typography.titleSmall, maxLines = 2)
                Text(
                    if (isHebrew) "${town.count} מקומות" else "${town.count} places",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun FavoritesTabContent(
    state: MikvaUiState,
    onOpenPlace: (Place) -> Unit,
    onToggleFavorite: (Place) -> Unit,
) {
    val he = state.isHebrew
    if (state.favorites.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    imageVector = Icons.Filled.FavoriteBorder,
                    contentDescription = null,
                    modifier = Modifier.size(48.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = if (he) "אין מועדפים עדיין" else "No favorites yet",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = if (he) "הקישו על הלב בכל מקום כדי לשמור אותו כאן במכשיר." else "Tap the heart on any place to save it on this device.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        return
    }

    FlavorUi.PrefetchListPhotos(state.favorites)
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(state.favorites, key = { it.id }) { place ->
            PlaceRowCard(
                place = place,
                hechshers = state.hechshers,
                isFavorite = true,
                isHebrew = he,
                showCategoryBadge = true,
                onClick = { onOpenPlace(place) },
                onToggleFavorite = { onToggleFavorite(place) },
            )
        }
    }
}

@Composable
private fun PlaceRowCard(
    place: Place,
    hechshers: Map<String, Hechsher>,
    isFavorite: Boolean,
    isHebrew: Boolean,
    showCategoryBadge: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FlavorUi.PlaceListThumbnail(place = place)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = place.displayName(isHebrew).ifBlank { place.address ?: place.id },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    PlaceFormatter.formatDistance(place.distanceM, isHebrew)?.let { dist ->
                        Text(
                            text = dist,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                val subtitle = buildString {
                    if (showCategoryBadge) {
                        place.placeCategory?.let {
                            append(PlaceFormatter.categoryShortLabel(it, isHebrew))
                            append(" · ")
                        }
                    }
                    append(PlaceFormatter.listSubtitle(place, hechshers, isHebrew))
                }.trimEnd(' ', '·')

                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                place.address?.takeIf { it.isNotBlank() && it != subtitle }?.let { addr ->
                    Text(
                        text = addr,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            IconButton(onClick = onToggleFavorite) {
                Icon(
                    imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    contentDescription = if (isHebrew) "מועדף" else "Favorite",
                    tint = if (isFavorite) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun EmptyStateCard(
    title: String,
    body: String,
    primaryLabel: String,
    onPrimary: () -> Unit,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    imageVector = Icons.Filled.MyLocation,
                    contentDescription = null,
                    modifier = Modifier.size(36.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onPrimary) { Text(primaryLabel) }
                    if (secondaryLabel != null && onSecondary != null) {
                        TextButton(onClick = onSecondary) { Text(secondaryLabel) }
                    }
                }
            }
        }
    }
}

private fun categoryIcon(category: PlaceCategory): ImageVector = when (category) {
    PlaceCategory.MIKVAH -> Icons.Filled.WaterDrop
    PlaceCategory.SHUL -> Icons.Filled.AccountBalance
    PlaceCategory.FOOD -> Icons.Filled.Restaurant
    PlaceCategory.KEVER -> Icons.Filled.LocationOn
    PlaceCategory.HACHNASAT_ORCHIM -> Icons.Filled.Hotel
}
