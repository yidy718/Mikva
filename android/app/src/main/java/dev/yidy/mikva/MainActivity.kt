package dev.yidy.mikva

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.yidy.mikva.ui.MikvaAppRoot
import dev.yidy.mikva.ui.MikvaViewModel
import dev.yidy.mikva.ui.theme.MikvaTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MikvaViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MikvaTheme {
                val state by viewModel.uiState.collectAsStateWithLifecycle()

                val permissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestMultiplePermissions()
                ) { results ->
                    val granted = results[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                        results[Manifest.permission.ACCESS_COARSE_LOCATION] == true
                    viewModel.onLocationPermissionResult(granted)
                }

                val requestLocationPermission: () -> Unit = {
                    permissionLauncher.launch(
                        arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION,
                        )
                    )
                }

                // Request location smoothly on first launch if not yet granted
                LaunchedEffect(Unit) {
                    if (!state.hasLocationPermission) {
                        requestLocationPermission()
                    }
                }

                BackHandler(
                    enabled = state.updateHours != null ||
                        state.updateMinyanim != null ||
                        state.showAddPlaceScreen ||
                        state.showAccountScreen ||
                        state.selectedPlace != null ||
                        state.browseCity != null ||
                        state.showBrowseCities
                ) {
                    when {
                        state.updateHours != null -> viewModel.closeUpdateHours()
                        state.updateMinyanim != null -> viewModel.closeUpdateMinyanim()
                        state.showAddPlaceScreen -> viewModel.closeAddPlace()
                        state.showAccountScreen -> viewModel.closeAccount()
                        state.selectedPlace != null -> viewModel.closePlace()
                        state.browseCity != null -> viewModel.closeBrowseCity()
                        state.showBrowseCities -> viewModel.closeBrowseCities()
                    }
                }

                MikvaAppRoot(
                    state = state,
                    onToggleLanguage = viewModel::toggleLanguage,
                    onSelectTab = viewModel::selectTab,
                    onSelectCategory = viewModel::selectCategory,
                    onSelectMikvahFilter = viewModel::selectMikvahFilter,
                    onSelectMeatDairyFilter = viewModel::selectMeatDairyFilter,
                    onRequestLocationPermission = requestLocationPermission,
                    onRefreshNearby = viewModel::refreshNearby,
                    onSearchQueryChange = viewModel::updateSearchQuery,
                    onSelectSearchTown = viewModel::selectSearchTown,
                    onSelectSearchCategory = viewModel::selectSearchCategory,
                    onSubmitSearch = viewModel::submitSearchNow,
                    onOpenPlace = viewModel::openPlace,
                    onClosePlace = viewModel::closePlace,
                    onToggleFavorite = viewModel::toggleFavorite,
                    onPlanShabbatAt = viewModel::openShabbatForPlace,
                    onClearShabbatTarget = viewModel::clearShabbatTargetPlace,
                    onClearMapTarget = viewModel::clearMapTarget,
                    onOpenBrowseCities = viewModel::openBrowseCities,
                    onCloseBrowseCities = viewModel::closeBrowseCities,
                    onSelectBrowseCategory = viewModel::selectBrowseCategory,
                    onBrowseQueryChange = viewModel::updateBrowseQuery,
                    onToggleBrowseCountry = viewModel::toggleBrowseCountry,
                    onRetryBrowseCities = viewModel::retryBrowseCities,
                    onOpenBrowseCity = viewModel::openBrowseCity,
                    onCloseBrowseCity = viewModel::closeBrowseCity,
                    onSelectBrowseCityCategory = viewModel::selectBrowseCityCategory,
                    onSelectBrowseCityNeighborhood = viewModel::selectBrowseCityNeighborhood,
                    onOpenBrowseCityOnMap = viewModel::openBrowseCityOnMap,
                    onRetryBrowseCityPlaces = viewModel::retryBrowseCityPlaces,
                    onOpenAccount = viewModel::openAccount,
                    onCloseAccount = viewModel::closeAccount,
                    onChangeAuthMode = viewModel::changeAuthMode,
                    onSignIn = viewModel::signIn,
                    onSignUp = viewModel::signUp,
                    onResetPassword = viewModel::resetPassword,
                    onSignOut = viewModel::signOut,
                    onRefreshMyPlaces = viewModel::refreshMyPlaces,
                    onOpenApprovedPlace = viewModel::openApprovedSubmittedPlace,
                    onOpenAddPlace = { viewModel.openAddPlace() },
                    onOpenAddPlaceFromAccount = { viewModel.openAddPlace(null) },
                    onCloseAddPlace = viewModel::closeAddPlace,
                    onAddPlaceDraftChange = viewModel::updateAddPlaceDraft,
                    onAddPlaceAddressChange = viewModel::updateAddPlaceAddress,
                    onAddPlaceSelectGeocode = viewModel::selectAddPlaceGeocodeResult,
                    onAddPlaceUseMyLocation = { viewModel.useMyLocationForAddPlace(requestLocationPermission) },
                    onAddPlacePickMapPin = viewModel::pickAddPlaceMapPin,
                    onAddPlacePhotoUrisChange = viewModel::updateAddPlacePhotoUris,
                    onAddPlaceSubmit = { viewModel.submitAddPlace(ignoreDuplicates = false) },
                    onAddPlaceDismissDuplicates = viewModel::dismissAddPlaceDuplicates,
                    onAddPlaceConfirmDuplicates = { viewModel.submitAddPlace(ignoreDuplicates = true) },
                    onOpenUpdateHours = viewModel::openUpdateHours,
                    onCloseUpdateHours = viewModel::closeUpdateHours,
                    onUpdateHoursDraftChange = viewModel::updateHoursDraft,
                    onUpdateHoursNoteChange = viewModel::updateHoursNote,
                    onSubmitUpdateHours = viewModel::submitUpdateHours,
                    onOpenUpdateMinyanim = viewModel::openUpdateMinyanim,
                    onCloseUpdateMinyanim = viewModel::closeUpdateMinyanim,
                    onUpdateMinyanimDraftsChange = viewModel::updateMinyanimDrafts,
                    onUpdateMinyanimNoteChange = viewModel::updateMinyanimNote,
                    onSubmitUpdateMinyanim = viewModel::submitUpdateMinyanim,
                )
            }
        }
    }
}
