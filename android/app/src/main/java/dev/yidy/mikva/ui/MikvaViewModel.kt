package dev.yidy.mikva.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.yidy.mikva.MikvaApplication
import dev.yidy.mikva.data.PlaceDetails
import dev.yidy.mikva.data.model.Hechsher
import dev.yidy.mikva.data.model.MikvahForFilter
import dev.yidy.mikva.data.model.Place
import dev.yidy.mikva.data.model.PlaceCategory
import dev.yidy.mikva.location.AndroidLocationProvider
import dev.yidy.mikva.location.Coordinates
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import dev.yidy.mikva.data.model.Town
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

enum class MainTab {
    NEARBY,
    MAP,
    SHABBAT,
    SEARCH,
    FAVORITES,
}

data class MikvaUiState(
    val isHebrew: Boolean = Locale.getDefault().language in setOf("he", "iw"),
    val activeTab: MainTab = MainTab.NEARBY,
    val selectedCategory: PlaceCategory = PlaceCategory.MIKVAH,
    val mikvahFilter: MikvahForFilter = MikvahForFilter.ALL,
    val meatDairyFilter: String? = null, // null = all, "meat", "dairy", "pareve"
    val hasLocationPermission: Boolean = false,
    val coordinates: Coordinates? = null,
    val nearbyLoading: Boolean = false,
    val nearbyPlaces: List<Place> = emptyList(),
    val nearbyFromCache: Boolean = false,
    val nearbyError: String? = null,
    val hechshers: Map<String, Hechsher> = emptyMap(),
    // Search
    val searchQuery: String = "",
    // Cities matching the search text (with place counts); picking one lists everything in that town.
    val searchTowns: List<Town> = emptyList(),
    val selectedTown: Town? = null,
    val townPlaces: List<Place> = emptyList(),
    val townLoading: Boolean = false,
    val searchCategory: PlaceCategory? = null,
    val searchLoading: Boolean = false,
    val searchResults: List<Place> = emptyList(),
    val searchFromCache: Boolean = false,
    val searchError: String? = null,
    val searchSubmittedOnce: Boolean = false,
    // Favorites
    val favorites: List<Place> = emptyList(),
    // Details
    val selectedPlace: Place? = null,
    val detailLoading: Boolean = false,
    val placeDetails: PlaceDetails? = null,
    // Shabbat planner target (full flavor)
    val shabbatTargetPlace: Place? = null,
) {
    val favoriteIds: Set<String>
        get() = favorites.map { it.id }.toSet()

    val filteredNearbyPlaces: List<Place>
        get() {
            if (selectedCategory != PlaceCategory.FOOD || meatDairyFilter == null) {
                return nearbyPlaces
            }
            return nearbyPlaces.filter { it.meatDairy == meatDairyFilter }
        }
}

class MikvaViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as MikvaApplication
    private val repository = app.repository
    private val favoritesStore = app.favoritesStore
    private val locationProvider = AndroidLocationProvider(application)

    private val _uiState = MutableStateFlow(
        MikvaUiState(
            hasLocationPermission = locationProvider.hasLocationPermission(),
            favorites = favoritesStore.loadAll(),
        )
    )
    val uiState: StateFlow<MikvaUiState> = _uiState.asStateFlow()

    private var nearbyJob: Job? = null
    private var searchJob: Job? = null
    private var townJob: Job? = null
    private var detailJob: Job? = null

    init {
        viewModelScope.launch {
            val map = repository.getHechshers()
            _uiState.update { it.copy(hechshers = map) }
        }
        if (locationProvider.hasLocationPermission()) {
            refreshNearby()
        }
    }

    fun toggleLanguage() {
        _uiState.update { it.copy(isHebrew = !it.isHebrew) }
    }

    fun selectTab(tab: MainTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun onLocationPermissionResult(granted: Boolean) {
        _uiState.update { it.copy(hasLocationPermission = granted || locationProvider.hasLocationPermission()) }
        if (_uiState.value.hasLocationPermission) {
            refreshNearby()
        }
    }

    fun selectCategory(category: PlaceCategory) {
        _uiState.update {
            it.copy(
                selectedCategory = category,
                mikvahFilter = MikvahForFilter.ALL,
                meatDairyFilter = null,
            )
        }
        refreshNearby()
    }

    fun selectMikvahFilter(filter: MikvahForFilter) {
        _uiState.update { it.copy(mikvahFilter = filter) }
        refreshNearby()
    }

    fun selectMeatDairyFilter(value: String?) {
        _uiState.update { it.copy(meatDairyFilter = value) }
    }

    fun refreshNearby() {
        nearbyJob?.cancel()
        nearbyJob = viewModelScope.launch {
            val hasPerm = locationProvider.hasLocationPermission()
            _uiState.update {
                it.copy(
                    hasLocationPermission = hasPerm,
                    nearbyLoading = true,
                    nearbyError = null,
                )
            }
            if (!hasPerm) {
                _uiState.update { it.copy(nearbyLoading = false) }
                return@launch
            }

            val coords = locationProvider.getCurrentLocation() ?: _uiState.value.coordinates
            if (coords == null) {
                _uiState.update {
                    it.copy(
                        nearbyLoading = false,
                        nearbyError = "NO_GPS",
                    )
                }
                return@launch
            }

            _uiState.update { it.copy(coordinates = coords) }

            val state = _uiState.value
            if (state.hechshers.isEmpty()) {
                val map = repository.getHechshers()
                _uiState.update { it.copy(hechshers = map) }
            }

            val result = repository.nearbyPlaces(
                lat = coords.latitude,
                lng = coords.longitude,
                category = state.selectedCategory,
                radiusMeters = 30_000,
                mikvahFor = state.mikvahFilter,
            )

            _uiState.update {
                it.copy(
                    nearbyLoading = false,
                    nearbyPlaces = result.data,
                    nearbyFromCache = result.fromCache,
                    nearbyError = if (result.data.isEmpty()) result.errorMessage else null,
                )
            }
        }
    }

    fun updateSearchQuery(query: String) {
        townJob?.cancel()
        _uiState.update { it.copy(searchQuery = query, selectedTown = null, townPlaces = emptyList(), townLoading = false) }
        scheduleSearch(debounceMs = 350)
    }

    /** Pick a city from the search results to list every place there (null goes back to the results). */
    fun selectSearchTown(town: Town?) {
        townJob?.cancel()
        if (town == null) {
            _uiState.update { it.copy(selectedTown = null, townPlaces = emptyList(), townLoading = false) }
            return
        }
        _uiState.update { it.copy(selectedTown = town, townPlaces = emptyList(), townLoading = true, searchError = null) }
        townJob = viewModelScope.launch {
            val result = repository.placesInTown(town)
            _uiState.update {
                if (it.selectedTown != town) it
                else it.copy(
                    townLoading = false,
                    townPlaces = result.data,
                    searchError = if (result.data.isEmpty()) result.errorMessage else null,
                )
            }
        }
    }

    fun selectSearchCategory(category: PlaceCategory?) {
        _uiState.update { it.copy(searchCategory = category) }
        scheduleSearch(debounceMs = 0)
    }

    fun submitSearchNow() {
        scheduleSearch(debounceMs = 0)
    }

    private fun scheduleSearch(debounceMs: Long) {
        searchJob?.cancel()
        val q = _uiState.value.searchQuery.trim()
        if (q.length < 2) {
            _uiState.update {
                it.copy(
                    searchLoading = false,
                    searchResults = emptyList(),
                    searchTowns = emptyList(),
                    searchError = null,
                    searchSubmittedOnce = false,
                )
            }
            return
        }

        searchJob = viewModelScope.launch {
            if (debounceMs > 0) delay(debounceMs)
            _uiState.update { it.copy(searchLoading = true, searchError = null) }
            // Places by name/address and cities by name, at the same time.
            val towns = async { repository.searchTowns(q, _uiState.value.isHebrew) }
            val result = repository.searchPlaces(query = q, category = _uiState.value.searchCategory)
            val foundTowns = towns.await()
            _uiState.update {
                it.copy(
                    searchLoading = false,
                    searchResults = result.data,
                    searchTowns = foundTowns,
                    searchFromCache = result.fromCache,
                    searchError = if (result.data.isEmpty() && foundTowns.isEmpty()) result.errorMessage else null,
                    searchSubmittedOnce = true,
                )
            }
        }
    }

    fun openPlace(place: Place) {
        detailJob?.cancel()
        _uiState.update {
            it.copy(
                selectedPlace = place,
                detailLoading = true,
                placeDetails = null,
            )
        }
        detailJob = viewModelScope.launch {
            val details = repository.getPlaceDetails(place.id, fallbackPlace = place)
            _uiState.update {
                it.copy(
                    detailLoading = false,
                    placeDetails = details,
                    hechshers = details?.hechshers?.takeIf { m -> m.isNotEmpty() } ?: it.hechshers,
                )
            }
        }
    }

    fun closePlace() {
        detailJob?.cancel()
        _uiState.update {
            it.copy(
                selectedPlace = null,
                detailLoading = false,
                placeDetails = null,
            )
        }
    }

    fun toggleFavorite(place: Place) {
        val updated = favoritesStore.toggle(place)
        _uiState.update { it.copy(favorites = updated) }
    }

    fun openShabbatForPlace(place: Place) {
        detailJob?.cancel()
        _uiState.update {
            it.copy(
                selectedPlace = null,
                detailLoading = false,
                placeDetails = null,
                shabbatTargetPlace = place,
                activeTab = MainTab.SHABBAT,
            )
        }
    }

    fun clearShabbatTargetPlace() {
        _uiState.update { it.copy(shabbatTargetPlace = null) }
    }
}
