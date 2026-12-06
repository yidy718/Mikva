package dev.yidy.mikva.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.yidy.mikva.MikvaApplication
import dev.yidy.mikva.data.PlaceDetails
import dev.yidy.mikva.data.areas.AreaBrowseLogic
import dev.yidy.mikva.data.auth.AuthApiException
import dev.yidy.mikva.data.auth.AuthErrorMapper
import dev.yidy.mikva.data.auth.AuthSession
import dev.yidy.mikva.data.auth.SignUpResult
import dev.yidy.mikva.data.hours.HoursValidationError
import dev.yidy.mikva.data.hours.OpeningHoursParser
import dev.yidy.mikva.data.hours.WeeklyHoursDraft
import dev.yidy.mikva.data.model.Area
import dev.yidy.mikva.data.model.Hechsher
import dev.yidy.mikva.data.model.MikvahForFilter
import dev.yidy.mikva.data.model.Minyan
import dev.yidy.mikva.data.model.Place
import dev.yidy.mikva.data.model.PlaceCategory
import dev.yidy.mikva.data.model.Town
import dev.yidy.mikva.data.submit.GeocodeResult
import dev.yidy.mikva.data.submit.HoursSuggestionBuilder
import dev.yidy.mikva.data.submit.MinyanDraft
import dev.yidy.mikva.data.submit.MinyanScheduleBuilder
import dev.yidy.mikva.data.submit.PlaceInsertBuilder
import dev.yidy.mikva.data.submit.PlaceSubmissionDraft
import dev.yidy.mikva.data.submit.SubmittedPlace
import dev.yidy.mikva.location.AndroidLocationProvider
import dev.yidy.mikva.location.Coordinates
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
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
    // Map camera target (full flavor, e.g. from Browse by city -> Map)
    val mapTarget: MapTarget? = null,
    // Browse by city
    val showBrowseCities: Boolean = false,
    val browseCities: BrowseCitiesUiState = BrowseCitiesUiState(),
    val browseCity: BrowseCityUiState? = null,
    // Account & auth
    val authSession: AuthSession? = null,
    val showAccountScreen: Boolean = false,
    val authMode: AuthMode = AuthMode.SIGN_IN,
    val authBusy: Boolean = false,
    val authError: String? = null,
    val authNotice: String? = null,
    val authContinueReason: AuthContinueReason = AuthContinueReason.NONE,
    val myPlaces: List<SubmittedPlace> = emptyList(),
    val myPlacesLoading: Boolean = false,
    val myPlacesError: String? = null,
    // Add a place
    val showAddPlaceScreen: Boolean = false,
    val addPlace: AddPlaceUiState = AddPlaceUiState(),
    // Update existing place hours / minyanim
    val updateHours: UpdateHoursUiState? = null,
    val updateMinyanim: UpdateMinyanimUiState? = null,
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
    private val api = app.api
    private val authManager = app.authManager
    private val repository = app.repository
    private val favoritesStore = app.favoritesStore
    private val locationProvider = AndroidLocationProvider(application)

    private val _uiState = MutableStateFlow(
        MikvaUiState(
            hasLocationPermission = locationProvider.hasLocationPermission(),
            favorites = favoritesStore.loadAll(),
            authSession = authManager.currentSession,
        )
    )
    val uiState: StateFlow<MikvaUiState> = _uiState.asStateFlow()

    private var nearbyJob: Job? = null
    private var searchJob: Job? = null
    private var townJob: Job? = null
    private var detailJob: Job? = null
    private var browseCitiesJob: Job? = null
    private var browseCitySummaryJob: Job? = null
    private var browseCityPlacesJob: Job? = null
    private var myPlacesJob: Job? = null
    private var geocodeJob: Job? = null
    private var addPlaceGpsJob: Job? = null
    private var pendingAddPlaceCategory: PlaceCategory = PlaceCategory.MIKVAH
    private var pendingUpdateHoursPlace: Place? = null
    private var pendingUpdateMinyanimTarget: Pair<Place, List<Minyan>>? = null
    private var pendingGpsForAddPlace: Boolean = false

    init {
        viewModelScope.launch {
            authManager.session.collect { session ->
                _uiState.update { state ->
                    state.copy(
                        authSession = session,
                        myPlaces = if (session == null) emptyList() else state.myPlaces,
                    )
                }
            }
        }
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
            if (pendingGpsForAddPlace) {
                pendingGpsForAddPlace = false
                fetchGpsForAddPlace()
            }
        } else {
            pendingGpsForAddPlace = false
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

    fun clearMapTarget() {
        _uiState.update { it.copy(mapTarget = null) }
    }

    // --- Browse by City ---

    fun openBrowseCities() {
        val initialCategory = _uiState.value.searchCategory ?: _uiState.value.selectedCategory
        browseCitySummaryJob?.cancel()
        browseCityPlacesJob?.cancel()
        _uiState.update {
            it.copy(
                showBrowseCities = true,
                browseCity = null,
                browseCities = BrowseCitiesUiState(
                    category = initialCategory,
                    loading = true,
                ),
            )
        }
        loadBrowseCities(initialCategory)
    }

    fun closeBrowseCities() {
        browseCitiesJob?.cancel()
        browseCitySummaryJob?.cancel()
        browseCityPlacesJob?.cancel()
        _uiState.update {
            it.copy(
                showBrowseCities = false,
                browseCity = null,
            )
        }
    }

    fun selectBrowseCategory(category: PlaceCategory) {
        if (_uiState.value.browseCities.category == category &&
            _uiState.value.browseCities.cities.isNotEmpty()
        ) {
            return
        }
        _uiState.update {
            it.copy(
                browseCities = it.browseCities.copy(
                    category = category,
                    cities = emptyList(),
                    loading = true,
                    fromCache = false,
                    errorMessage = null,
                    expandedCountryCodes = null,
                )
            )
        }
        loadBrowseCities(category)
    }

    fun updateBrowseQuery(query: String) {
        _uiState.update { it.copy(browseCities = it.browseCities.copy(query = query)) }
    }

    fun toggleBrowseCountry(countryCode: String, currentExpanded: Set<String>) {
        val next = if (countryCode in currentExpanded) {
            currentExpanded - countryCode
        } else {
            currentExpanded + countryCode
        }
        _uiState.update {
            it.copy(browseCities = it.browseCities.copy(expandedCountryCodes = next))
        }
    }

    fun retryBrowseCities() {
        val category = _uiState.value.browseCities.category
        _uiState.update {
            it.copy(browseCities = it.browseCities.copy(loading = true, errorMessage = null))
        }
        loadBrowseCities(category, forceRefresh = true)
    }

    private fun loadBrowseCities(category: PlaceCategory, forceRefresh: Boolean = false) {
        browseCitiesJob?.cancel()
        browseCitiesJob = viewModelScope.launch {
            val result = repository.getCityCounts(category, forceRefresh = forceRefresh)
            _uiState.update { state ->
                if (state.browseCities.category != category) state
                else state.copy(
                    browseCities = state.browseCities.copy(
                        cities = result.data,
                        loading = false,
                        fromCache = result.fromCache,
                        errorMessage = if (result.data.isEmpty()) result.errorMessage else null,
                    )
                )
            }
        }
    }

    fun openBrowseCity(city: Area) {
        val initialCategory = _uiState.value.browseCities.category
        browseCitySummaryJob?.cancel()
        browseCityPlacesJob?.cancel()
        val initialCounts = if (city.places > 0) mapOf(initialCategory to city.places) else emptyMap()
        _uiState.update {
            it.copy(
                browseCity = BrowseCityUiState(
                    city = city,
                    category = initialCategory,
                    kindCounts = initialCounts,
                    loadingPlaces = true,
                    loadingSummary = true,
                )
            )
        }
        browseCitySummaryJob = viewModelScope.launch {
            val summary = repository.getCitySummary(city)
            _uiState.update { state ->
                val cur = state.browseCity
                if (cur == null || cur.city.id != city.id) state
                else {
                    val mergedCounts = summary.kindCounts.toMutableMap()
                    if (!cur.loadingPlaces && cur.errorMessage == null && cur.places.isNotEmpty()) {
                        mergedCounts[cur.category] = cur.places.size
                    }
                    state.copy(
                        browseCity = cur.copy(
                            city = summary.city,
                            neighborhoods = summary.neighborhoods,
                            kindCounts = mergedCounts,
                            loadingSummary = false,
                        )
                    )
                }
            }
        }
        loadBrowseCityPlaces(city.id, initialCategory)
    }

    fun closeBrowseCity() {
        browseCitySummaryJob?.cancel()
        browseCityPlacesJob?.cancel()
        _uiState.update { it.copy(browseCity = null) }
    }

    fun selectBrowseCityCategory(category: PlaceCategory) {
        val cur = _uiState.value.browseCity ?: return
        if (cur.category == category) return
        _uiState.update {
            it.copy(
                browseCity = cur.copy(
                    category = category,
                    selectedNeighborhoodId = null,
                    places = emptyList(),
                    loadingPlaces = true,
                    errorMessage = null,
                )
            )
        }
        loadBrowseCityPlaces(cur.city.id, category)
    }

    fun selectBrowseCityNeighborhood(neighborhoodId: Long?) {
        _uiState.update { state ->
            val cur = state.browseCity ?: return@update state
            state.copy(browseCity = cur.copy(selectedNeighborhoodId = neighborhoodId))
        }
    }

    fun retryBrowseCityPlaces() {
        val cur = _uiState.value.browseCity ?: return
        _uiState.update {
            it.copy(browseCity = cur.copy(loadingPlaces = true, errorMessage = null))
        }
        loadBrowseCityPlaces(cur.city.id, cur.category, forceRefresh = true)
    }

    private fun loadBrowseCityPlaces(
        cityId: Long,
        category: PlaceCategory,
        forceRefresh: Boolean = false,
    ) {
        browseCityPlacesJob?.cancel()
        browseCityPlacesJob = viewModelScope.launch {
            val result = repository.getPlacesInCity(cityId, category, forceRefresh = forceRefresh)
            _uiState.update { state ->
                val cur = state.browseCity
                if (cur == null || cur.city.id != cityId || cur.category != category) state
                else {
                    val updatedCounts = if (result.errorMessage == null) {
                        cur.kindCounts + (category to result.data.size)
                    } else {
                        cur.kindCounts
                    }
                    state.copy(
                        browseCity = cur.copy(
                            places = result.data,
                            kindCounts = updatedCounts,
                            loadingPlaces = false,
                            errorMessage = if (result.data.isEmpty()) result.errorMessage else null,
                        )
                    )
                }
            }
        }
    }

    fun openBrowseCityOnMap() {
        val cur = _uiState.value.browseCity ?: return
        val city = cur.city
        val category = cur.category
        val he = _uiState.value.isHebrew

        browseCitiesJob?.cancel()
        browseCitySummaryJob?.cancel()
        browseCityPlacesJob?.cancel()

        if (FlavorUi.hasMapTab) {
            _uiState.update {
                it.copy(
                    showBrowseCities = false,
                    browseCity = null,
                    activeTab = MainTab.MAP,
                    selectedCategory = category,
                    mikvahFilter = MikvahForFilter.ALL,
                    meatDairyFilter = null,
                    mapTarget = MapTarget(
                        lat = city.latitude,
                        lng = city.longitude,
                        zoom = 13.0,
                        category = category,
                    ),
                )
            }
        } else {
            val town = Town(
                label = AreaBrowseLogic.cityListLabel(city, he),
                name = AreaBrowseLogic.areaDisplayName(city, he),
                type = "city",
                lat = city.latitude,
                lng = city.longitude,
                radiusM = 12_000,
                count = cur.places.size.takeIf { it > 0 } ?: city.places,
            )
            _uiState.update {
                it.copy(
                    showBrowseCities = false,
                    browseCity = null,
                    activeTab = MainTab.SEARCH,
                    searchCategory = category,
                )
            }
            selectSearchTown(town)
        }
    }

    // --- Account & Auth ---

    fun openAccount() {
        pendingUpdateHoursPlace = null
        pendingUpdateMinyanimTarget = null
        _uiState.update {
            it.copy(
                showAccountScreen = true,
                showAddPlaceScreen = false,
                authMode = AuthMode.SIGN_IN,
                authError = null,
                authNotice = null,
                authContinueReason = AuthContinueReason.NONE,
            )
        }
        if (authManager.currentSession != null) {
            refreshMyPlaces()
        }
    }

    fun closeAccount() {
        pendingUpdateHoursPlace = null
        pendingUpdateMinyanimTarget = null
        _uiState.update {
            it.copy(
                showAccountScreen = false,
                authError = null,
                authNotice = null,
                authContinueReason = AuthContinueReason.NONE,
            )
        }
    }

    fun changeAuthMode(mode: AuthMode) {
        _uiState.update {
            it.copy(
                authMode = mode,
                authError = null,
                authNotice = null,
            )
        }
    }

    private fun handlePostSignIn() {
        val reason = _uiState.value.authContinueReason
        when (reason) {
            AuthContinueReason.ADD_PLACE -> {
                _uiState.update {
                    it.copy(
                        authBusy = false,
                        showAccountScreen = false,
                        showAddPlaceScreen = true,
                        authContinueReason = AuthContinueReason.NONE,
                        addPlace = AddPlaceUiState(
                            draft = PlaceSubmissionDraft(category = pendingAddPlaceCategory)
                        ),
                    )
                }
                ensureHechshersLoaded()
            }

            AuthContinueReason.UPDATE_HOURS -> {
                val place = pendingUpdateHoursPlace
                pendingUpdateHoursPlace = null
                if (place != null) {
                    val initialDraft = OpeningHoursParser.parse(place.hoursOfOperation)?.toEditableDraft()
                        ?: WeeklyHoursDraft()
                    _uiState.update {
                        it.copy(
                            authBusy = false,
                            showAccountScreen = false,
                            authContinueReason = AuthContinueReason.NONE,
                            updateHours = UpdateHoursUiState(place = place, draft = initialDraft),
                        )
                    }
                } else {
                    _uiState.update { it.copy(authBusy = false, authContinueReason = AuthContinueReason.NONE) }
                    refreshMyPlaces()
                }
            }

            AuthContinueReason.UPDATE_MINYANIM -> {
                val target = pendingUpdateMinyanimTarget
                pendingUpdateMinyanimTarget = null
                if (target != null) {
                    val (place, minyanim) = target
                    _uiState.update {
                        it.copy(
                            authBusy = false,
                            showAccountScreen = false,
                            authContinueReason = AuthContinueReason.NONE,
                            updateMinyanim = UpdateMinyanimUiState(
                                place = place,
                                drafts = MinyanScheduleBuilder.toDrafts(minyanim),
                            ),
                        )
                    }
                } else {
                    _uiState.update { it.copy(authBusy = false, authContinueReason = AuthContinueReason.NONE) }
                    refreshMyPlaces()
                }
            }

            AuthContinueReason.NONE -> {
                _uiState.update { it.copy(authBusy = false) }
                refreshMyPlaces()
            }
        }
    }

    fun signIn(email: String, password: String) {
        val he = _uiState.value.isHebrew
        viewModelScope.launch {
            _uiState.update { it.copy(authBusy = true, authError = null, authNotice = null) }
            try {
                authManager.signIn(email, password)
                handlePostSignIn()
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        authBusy = false,
                        authError = AuthErrorMapper.userMessage(e, he),
                    )
                }
            }
        }
    }

    fun signUp(email: String, password: String) {
        val he = _uiState.value.isHebrew
        viewModelScope.launch {
            _uiState.update { it.copy(authBusy = true, authError = null, authNotice = null) }
            try {
                when (authManager.signUp(email, password)) {
                    is SignUpResult.NeedsEmailConfirmation -> {
                        val notice = if (he) {
                            "שלחנו לך מייל. יש ללחוץ על הקישור במייל ואז להתחבר כאן."
                        } else {
                            "We sent you an email. Tap the link in it, then sign in here."
                        }
                        _uiState.update {
                            it.copy(
                                authBusy = false,
                                authMode = AuthMode.SIGN_IN,
                                authNotice = notice,
                            )
                        }
                    }

                    is SignUpResult.SignedIn -> {
                        handlePostSignIn()
                    }
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        authBusy = false,
                        authError = AuthErrorMapper.userMessage(e, he),
                    )
                }
            }
        }
    }

    fun resetPassword(email: String) {
        val he = _uiState.value.isHebrew
        viewModelScope.launch {
            _uiState.update { it.copy(authBusy = true, authError = null, authNotice = null) }
            try {
                authManager.resetPassword(email)
                val notice = if (he) {
                    "בדקו את המייל לקישור להגדרת סיסמה חדשה."
                } else {
                    "Check your email for a link to set a new password."
                }
                _uiState.update {
                    it.copy(
                        authBusy = false,
                        authMode = AuthMode.SIGN_IN,
                        authNotice = notice,
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        authBusy = false,
                        authError = AuthErrorMapper.userMessage(e, he),
                    )
                }
            }
        }
    }

    fun signOut() {
        myPlacesJob?.cancel()
        viewModelScope.launch {
            _uiState.update { it.copy(authBusy = true, authError = null, authNotice = null) }
            authManager.signOut()
            _uiState.update {
                it.copy(
                    authBusy = false,
                    myPlaces = emptyList(),
                    myPlacesLoading = false,
                    myPlacesError = null,
                    showAddPlaceScreen = false,
                    updateHours = null,
                    updateMinyanim = null,
                )
            }
        }
    }

    fun refreshMyPlaces() {
        if (authManager.currentSession == null) return
        val he = _uiState.value.isHebrew
        myPlacesJob?.cancel()
        myPlacesJob = viewModelScope.launch {
            _uiState.update { it.copy(myPlacesLoading = true, myPlacesError = null) }
            try {
                val list = authManager.withValidSession { session ->
                    api.getMyPlaces(session.userId, session.accessToken)
                }
                _uiState.update {
                    it.copy(
                        myPlacesLoading = false,
                        myPlaces = list,
                        myPlacesError = null,
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        myPlacesLoading = false,
                        myPlacesError = AuthErrorMapper.userMessage(e, he),
                    )
                }
            }
        }
    }

    fun openApprovedSubmittedPlace(place: SubmittedPlace) {
        if (!place.isApproved) return
        _uiState.update { it.copy(showAccountScreen = false) }
        openPlace(place.toStubPlace())
    }

    // --- Add a Place ---

    fun openAddPlace(initialCategory: PlaceCategory? = null) {
        val chosen = initialCategory ?: _uiState.value.selectedCategory
        pendingAddPlaceCategory = chosen
        if (authManager.currentSession == null) {
            _uiState.update {
                it.copy(
                    showAccountScreen = true,
                    showAddPlaceScreen = false,
                    authMode = AuthMode.SIGN_IN,
                    authError = null,
                    authNotice = null,
                    authContinueReason = AuthContinueReason.ADD_PLACE,
                )
            }
            return
        }
        geocodeJob?.cancel()
        addPlaceGpsJob?.cancel()
        _uiState.update {
            it.copy(
                showAddPlaceScreen = true,
                showAccountScreen = false,
                authContinueReason = AuthContinueReason.NONE,
                addPlace = AddPlaceUiState(
                    draft = PlaceSubmissionDraft(category = chosen)
                ),
            )
        }
        ensureHechshersLoaded()
    }

    fun closeAddPlace() {
        geocodeJob?.cancel()
        addPlaceGpsJob?.cancel()
        val wasSuccess = _uiState.value.addPlace.submittedSuccessfully
        _uiState.update {
            it.copy(
                showAddPlaceScreen = false,
                addPlace = AddPlaceUiState(),
            )
        }
        if (wasSuccess && authManager.currentSession != null) {
            refreshMyPlaces()
        }
    }

    fun updateAddPlaceDraft(draft: PlaceSubmissionDraft) {
        _uiState.update { state ->
            state.copy(
                addPlace = state.addPlace.copy(
                    draft = draft,
                    errorMessage = null,
                )
            )
        }
    }

    fun updateAddPlaceAddress(text: String) {
        geocodeJob?.cancel()
        val trimmed = text.trim()
        _uiState.update { state ->
            val updatedDraft = if (trimmed.isEmpty()) {
                state.addPlace.draft.copy(address = text, latitude = null, longitude = null)
            } else {
                state.addPlace.draft.copy(address = text)
            }
            state.copy(
                addPlace = state.addPlace.copy(
                    draft = updatedDraft,
                    geocodeLoading = trimmed.length >= 3,
                    geocodeResults = if (trimmed.length < 3) emptyList() else state.addPlace.geocodeResults,
                    errorMessage = null,
                )
            )
        }
        if (trimmed.length < 3) return

        val he = _uiState.value.isHebrew
        geocodeJob = viewModelScope.launch {
            delay(350)
            val results = runCatching { api.geocodeSearch(trimmed, he) }.getOrDefault(emptyList())
            _uiState.update { state ->
                if (state.addPlace.draft.address.trim() != trimmed) state
                else state.copy(
                    addPlace = state.addPlace.copy(
                        geocodeLoading = false,
                        geocodeResults = results,
                    )
                )
            }
        }
    }

    fun selectAddPlaceGeocodeResult(result: GeocodeResult) {
        geocodeJob?.cancel()
        _uiState.update { state ->
            state.copy(
                addPlace = state.addPlace.copy(
                    draft = state.addPlace.draft.copy(
                        address = result.label,
                        latitude = result.lat,
                        longitude = result.lng,
                    ),
                    geocodeLoading = false,
                    geocodeResults = emptyList(),
                    errorMessage = null,
                )
            )
        }
    }

    fun useMyLocationForAddPlace(onRequestPermission: () -> Unit) {
        if (!locationProvider.hasLocationPermission()) {
            pendingGpsForAddPlace = true
            onRequestPermission()
            return
        }
        fetchGpsForAddPlace()
    }

    private fun fetchGpsForAddPlace() {
        val he = _uiState.value.isHebrew
        addPlaceGpsJob?.cancel()
        addPlaceGpsJob = viewModelScope.launch {
            _uiState.update {
                it.copy(addPlace = it.addPlace.copy(gpsLoading = true, errorMessage = null, geocodeResults = emptyList()))
            }
            val coords = locationProvider.getCurrentLocation() ?: _uiState.value.coordinates
            if (coords == null) {
                _uiState.update {
                    it.copy(
                        addPlace = it.addPlace.copy(
                            gpsLoading = false,
                            errorMessage = if (he) "לא הצלחנו לקבל מיקום GPS. נסו להקליד כתובת." else "Couldn't get GPS location. Try typing an address.",
                        )
                    )
                }
                return@launch
            }
            val reverse = runCatching { api.reverseGeocode(coords.latitude, coords.longitude, he) }.getOrNull()
            _uiState.update { state ->
                val resolvedAddress = reverse?.label?.takeIf { it.isNotBlank() }
                    ?: state.addPlace.draft.address
                state.copy(
                    coordinates = coords,
                    addPlace = state.addPlace.copy(
                        gpsLoading = false,
                        draft = state.addPlace.draft.copy(
                            latitude = coords.latitude,
                            longitude = coords.longitude,
                            address = resolvedAddress,
                        ),
                    )
                )
            }
        }
    }

    fun pickAddPlaceMapPin(lat: Double, lng: Double) {
        _uiState.update { state ->
            state.copy(
                addPlace = state.addPlace.copy(
                    draft = state.addPlace.draft.copy(latitude = lat, longitude = lng),
                    errorMessage = null,
                )
            )
        }
    }

    fun updateAddPlacePhotoUris(uris: List<String>) {
        _uiState.update { state ->
            state.copy(addPlace = state.addPlace.copy(photoUris = uris.take(5)))
        }
    }

    fun dismissAddPlaceDuplicates() {
        _uiState.update { state ->
            state.copy(addPlace = state.addPlace.copy(duplicateCandidates = emptyList()))
        }
    }

    fun submitAddPlace(ignoreDuplicates: Boolean = false) {
        val current = _uiState.value
        val addState = current.addPlace
        if (addState.submitting) return
        val he = current.isHebrew

        val validationErrors = PlaceInsertBuilder.validate(addState.draft)
        if (validationErrors.isNotEmpty()) {
            _uiState.update {
                it.copy(
                    addPlace = it.addPlace.copy(
                        errorMessage = PlaceInsertBuilder.validationMessage(validationErrors.first(), he),
                    )
                )
            }
            return
        }

        val lat = addState.draft.latitude ?: return
        val lng = addState.draft.longitude ?: return

        viewModelScope.launch {
            if (!ignoreDuplicates) {
                _uiState.update {
                    it.copy(
                        addPlace = it.addPlace.copy(
                            submitting = true,
                            submittingStep = if (he) "בודק מקומות קרובים..." else "Checking nearby...",
                            errorMessage = null,
                            duplicateCandidates = emptyList(),
                        )
                    )
                }
                val nearby = runCatching {
                    api.nearbyPlaces(
                        lat = lat,
                        lng = lng,
                        radiusMeters = 100,
                        category = addState.draft.category,
                    )
                }.getOrDefault(emptyList())

                if (nearby.isNotEmpty()) {
                    _uiState.update {
                        it.copy(
                            addPlace = it.addPlace.copy(
                                submitting = false,
                                submittingStep = null,
                                duplicateCandidates = nearby,
                            )
                        )
                    }
                    return@launch
                }
            } else {
                _uiState.update {
                    it.copy(
                        addPlace = it.addPlace.copy(
                            duplicateCandidates = emptyList(),
                            errorMessage = null,
                        )
                    )
                }
            }

            try {
                val uploadedPhotoUrls = if (FlavorUi.allowsPhotoUpload && addState.photoUris.isNotEmpty()) {
                    _uiState.update {
                        it.copy(
                            addPlace = it.addPlace.copy(
                                submitting = true,
                                submittingStep = if (he) "מעלה תמונות..." else "Uploading photos...",
                            )
                        )
                    }
                    FlavorUi.uploadPlacePhotos(app, addState.photoUris, authManager)
                } else {
                    emptyList()
                }

                _uiState.update {
                    it.copy(
                        addPlace = it.addPlace.copy(
                            submitting = true,
                            submittingStep = if (he) "שולח..." else "Submitting...",
                        )
                    )
                }

                val createdId = authManager.withValidSession { session ->
                    val payload = PlaceInsertBuilder.buildJson(
                        draft = addState.draft,
                        userId = session.userId,
                        photoUrls = uploadedPhotoUrls,
                        allowWebsite = FlavorUi.allowsWebsiteField,
                        allowPhotos = FlavorUi.allowsPhotoUpload,
                    )
                    api.submitPlace(payload, session.accessToken)
                }

                var postNotice: String? = null
                if (addState.draft.category == PlaceCategory.SHUL &&
                    addState.draft.minyanim.isNotEmpty() &&
                    !createdId.isNullOrBlank()
                ) {
                    _uiState.update {
                        it.copy(
                            addPlace = it.addPlace.copy(
                                submitting = true,
                                submittingStep = if (he) "שומר זמני מניינים..." else "Saving minyan times...",
                            )
                        )
                    }
                    try {
                        authManager.withValidSession { session ->
                            api.replaceMinyanim(
                                placeId = createdId,
                                drafts = addState.draft.minyanim,
                                accessToken = session.accessToken,
                            )
                        }
                    } catch (_: Exception) {
                        postNotice = if (he) {
                            "המקום נשלח, אך לא ניתן היה לשמור את זמני המניינים. ניתן להוסיף אותם שוב לאחר האישור."
                        } else {
                            "Place submitted, but minyan times could not be saved yet."
                        }
                    }
                }

                _uiState.update {
                    it.copy(
                        addPlace = it.addPlace.copy(
                            submitting = false,
                            submittingStep = null,
                            errorMessage = null,
                            submittedSuccessfully = true,
                            postSubmitNotice = postNotice,
                        )
                    )
                }
            } catch (e: AuthApiException) {
                _uiState.update {
                    it.copy(
                        addPlace = it.addPlace.copy(
                            submitting = false,
                            submittingStep = null,
                            errorMessage = AuthErrorMapper.userMessage(e, he),
                        )
                    )
                }
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        addPlace = it.addPlace.copy(
                            submitting = false,
                            submittingStep = null,
                            errorMessage = if (he) {
                                "לא ניתן היה לשלוח את המקום. בדקו חיבור ונסו שוב."
                            } else {
                                "Could not submit place. Check your connection and try again."
                            },
                        )
                    )
                }
            }
        }
    }

    // --- Update Existing Place Hours & Minyanim ---

    fun openUpdateHours(place: Place) {
        if (place.placeCategory == PlaceCategory.KEVER) return
        if (authManager.currentSession == null) {
            pendingUpdateHoursPlace = place
            pendingUpdateMinyanimTarget = null
            _uiState.update {
                it.copy(
                    showAccountScreen = true,
                    authMode = AuthMode.SIGN_IN,
                    authError = null,
                    authNotice = null,
                    authContinueReason = AuthContinueReason.UPDATE_HOURS,
                )
            }
            return
        }
        val initialDraft = OpeningHoursParser.parse(place.hoursOfOperation)?.toEditableDraft()
            ?: WeeklyHoursDraft()
        _uiState.update {
            it.copy(
                updateHours = UpdateHoursUiState(place = place, draft = initialDraft),
                updateMinyanim = null,
            )
        }
    }

    fun closeUpdateHours() {
        _uiState.update { it.copy(updateHours = null) }
    }

    fun updateHoursDraft(draft: WeeklyHoursDraft) {
        _uiState.update { state ->
            val current = state.updateHours ?: return@update state
            state.copy(updateHours = current.copy(draft = draft, errorMessage = null))
        }
    }

    fun updateHoursNote(note: String) {
        _uiState.update { state ->
            val current = state.updateHours ?: return@update state
            state.copy(updateHours = current.copy(note = note, errorMessage = null))
        }
    }

    fun submitUpdateHours() {
        val state = _uiState.value
        val screen = state.updateHours ?: return
        if (screen.submitting) return
        val he = state.isHebrew

        if (!screen.draft.hasAnyHours()) {
            _uiState.update {
                it.copy(
                    updateHours = screen.copy(
                        errorMessage = if (he) "נא להזין שעות לפחות ליום אחד." else "Enter hours for at least one day."
                    )
                )
            }
            return
        }
        when (screen.draft.validate()) {
            HoursValidationError.INCOMPLETE_DAY -> {
                _uiState.update {
                    it.copy(
                        updateHours = screen.copy(
                            errorMessage = if (he) {
                                "נא למלא גם שעת פתיחה וגם שעת סגירה לכל יום פתוח."
                            } else {
                                "Enter both open and close times for each open day."
                            }
                        )
                    )
                }
                return
            }
            HoursValidationError.INVALID_TIME_FORMAT -> {
                _uiState.update {
                    it.copy(
                        updateHours = screen.copy(
                            errorMessage = if (he) "נא להזין שעות תקינות (HH:MM)." else "Enter valid times (HH:MM)."
                        )
                    )
                }
                return
            }
            null -> Unit
        }

        viewModelScope.launch {
            _uiState.update {
                val cur = it.updateHours ?: return@update it
                it.copy(updateHours = cur.copy(submitting = true, errorMessage = null))
            }
            try {
                val body = HoursSuggestionBuilder.buildHoursCorrectionBody(
                    placeId = screen.place.id,
                    currentHours = screen.place.hoursOfOperation,
                    newHours = screen.draft,
                    note = screen.note,
                )
                authManager.withValidSession { session ->
                    api.submitHoursCorrection(body, session.accessToken)
                }
                _uiState.update {
                    val cur = it.updateHours ?: return@update it
                    it.copy(
                        updateHours = cur.copy(
                            submitting = false,
                            errorMessage = null,
                            submittedSuccessfully = true,
                        )
                    )
                }
            } catch (e: AuthApiException) {
                _uiState.update {
                    val cur = it.updateHours ?: return@update it
                    it.copy(
                        updateHours = cur.copy(
                            submitting = false,
                            errorMessage = AuthErrorMapper.userMessage(e, he),
                        )
                    )
                }
            } catch (_: Exception) {
                _uiState.update {
                    val cur = it.updateHours ?: return@update it
                    it.copy(
                        updateHours = cur.copy(
                            submitting = false,
                            errorMessage = if (he) {
                                "לא ניתן היה לשלוח את השעות. בדקו חיבור ונסו שוב."
                            } else {
                                "Could not submit hours. Check your connection and try again."
                            },
                        )
                    )
                }
            }
        }
    }

    fun openUpdateMinyanim(place: Place, currentMinyanim: List<Minyan>) {
        if (place.placeCategory != PlaceCategory.SHUL) return
        if (authManager.currentSession == null) {
            pendingUpdateMinyanimTarget = place to currentMinyanim
            pendingUpdateHoursPlace = null
            _uiState.update {
                it.copy(
                    showAccountScreen = true,
                    authMode = AuthMode.SIGN_IN,
                    authError = null,
                    authNotice = null,
                    authContinueReason = AuthContinueReason.UPDATE_MINYANIM,
                )
            }
            return
        }
        val initialDrafts = MinyanScheduleBuilder.toDrafts(currentMinyanim)
        _uiState.update {
            it.copy(
                updateMinyanim = UpdateMinyanimUiState(place = place, drafts = initialDrafts),
                updateHours = null,
            )
        }
    }

    fun closeUpdateMinyanim() {
        _uiState.update { it.copy(updateMinyanim = null) }
    }

    fun updateMinyanimDrafts(drafts: List<MinyanDraft>) {
        _uiState.update { state ->
            val current = state.updateMinyanim ?: return@update state
            state.copy(updateMinyanim = current.copy(drafts = drafts, errorMessage = null))
        }
    }

    fun updateMinyanimNote(note: String) {
        _uiState.update { state ->
            val current = state.updateMinyanim ?: return@update state
            state.copy(updateMinyanim = current.copy(note = note, errorMessage = null))
        }
    }

    fun submitUpdateMinyanim() {
        val state = _uiState.value
        val screen = state.updateMinyanim ?: return
        if (screen.submitting) return
        val he = state.isHebrew

        if (screen.drafts.isEmpty() && state.placeDetails?.minyanim.isNullOrEmpty()) {
            _uiState.update {
                it.copy(
                    updateMinyanim = screen.copy(
                        errorMessage = if (he) "נא להוסיף לפחות מניין אחד." else "Add at least one minyan time."
                    )
                )
            }
            return
        }
        val err = MinyanScheduleBuilder.validate(screen.drafts, screen.note)
        if (err != null) {
            _uiState.update {
                it.copy(
                    updateMinyanim = screen.copy(
                        errorMessage = MinyanScheduleBuilder.errorMessage(err, he)
                    )
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                val cur = it.updateMinyanim ?: return@update it
                it.copy(updateMinyanim = cur.copy(submitting = true, errorMessage = null))
            }
            try {
                val body = MinyanScheduleBuilder.buildMinyanSuggestionBody(
                    placeId = screen.place.id,
                    drafts = screen.drafts,
                    note = screen.note,
                )
                authManager.withValidSession { session ->
                    api.submitMinyanSuggestion(body, session.accessToken)
                }
                _uiState.update {
                    val cur = it.updateMinyanim ?: return@update it
                    it.copy(
                        updateMinyanim = cur.copy(
                            submitting = false,
                            errorMessage = null,
                            submittedSuccessfully = true,
                        )
                    )
                }
            } catch (e: AuthApiException) {
                _uiState.update {
                    val cur = it.updateMinyanim ?: return@update it
                    it.copy(
                        updateMinyanim = cur.copy(
                            submitting = false,
                            errorMessage = AuthErrorMapper.userMessage(e, he),
                        )
                    )
                }
            } catch (_: Exception) {
                _uiState.update {
                    val cur = it.updateMinyanim ?: return@update it
                    it.copy(
                        updateMinyanim = cur.copy(
                            submitting = false,
                            errorMessage = if (he) {
                                "לא ניתן היה לשלוח את זמני המניינים. בדקו חיבור ונסו שוב."
                            } else {
                                "Could not submit minyan times. Check your connection and try again."
                            },
                        )
                    )
                }
            }
        }
    }

    private fun ensureHechshersLoaded() {
        if (_uiState.value.hechshers.isNotEmpty()) return
        viewModelScope.launch {
            val map = repository.getHechshers()
            if (map.isNotEmpty()) {
                _uiState.update { it.copy(hechshers = map) }
            }
        }
    }
}
