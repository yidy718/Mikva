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

                // Request location smoothly on first launch if not yet granted
                LaunchedEffect(Unit) {
                    if (!state.hasLocationPermission) {
                        permissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION,
                            )
                        )
                    }
                }

                BackHandler(enabled = state.selectedPlace != null) {
                    viewModel.closePlace()
                }

                MikvaAppRoot(
                    state = state,
                    onToggleLanguage = viewModel::toggleLanguage,
                    onSelectTab = viewModel::selectTab,
                    onSelectCategory = viewModel::selectCategory,
                    onSelectMikvahFilter = viewModel::selectMikvahFilter,
                    onSelectMeatDairyFilter = viewModel::selectMeatDairyFilter,
                    onRequestLocationPermission = {
                        permissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION,
                            )
                        )
                    },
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
                )
            }
        }
    }
}
