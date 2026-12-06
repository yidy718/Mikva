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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Hotel
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import dev.yidy.mikva.data.areas.AreaBrowseLogic
import dev.yidy.mikva.data.areas.CountryCityGroup
import dev.yidy.mikva.data.format.PlaceFormatter
import dev.yidy.mikva.data.model.Area
import dev.yidy.mikva.data.model.Place
import dev.yidy.mikva.data.model.PlaceCategory
import dev.yidy.mikva.location.Coordinates

data class BrowseCitiesUiState(
    val category: PlaceCategory = PlaceCategory.MIKVAH,
    val query: String = "",
    val cities: List<Area> = emptyList(),
    val loading: Boolean = false,
    val fromCache: Boolean = false,
    val errorMessage: String? = null,
    /** Explicit expanded country codes; null means default (user's own country expanded). */
    val expandedCountryCodes: Set<String>? = null,
)

data class BrowseCityUiState(
    val city: Area,
    val category: PlaceCategory,
    val neighborhoods: List<Area> = emptyList(),
    val kindCounts: Map<PlaceCategory, Int> = emptyMap(),
    val selectedNeighborhoodId: Long? = null,
    val places: List<Place> = emptyList(),
    val loadingPlaces: Boolean = false,
    val loadingSummary: Boolean = false,
    val errorMessage: String? = null,
)

data class MapTarget(
    val lat: Double,
    val lng: Double,
    val zoom: Double = 13.0,
    val category: PlaceCategory? = null,
    val nonce: Long = System.nanoTime(),
)

private const val GEONAMES_CREDIT_EN = "City and neighborhood names: GeoNames (CC BY 4.0)"
private const val GEONAMES_CREDIT_HE = "שמות ערים ושכונות: GeoNames (CC BY 4.0)"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowseCitiesScreen(
    uiState: BrowseCitiesUiState,
    userCoordinates: Coordinates?,
    isHebrew: Boolean,
    onBack: () -> Unit,
    onToggleLanguage: () -> Unit,
    onSelectCategory: (PlaceCategory) -> Unit,
    onQueryChange: (String) -> Unit,
    onToggleCountry: (countryCode: String, currentExpanded: Set<String>) -> Unit,
    onSelectCity: (Area) -> Unit,
    onRetry: () -> Unit,
) {
    val userCountryCode = remember(uiState.cities, userCoordinates) {
        AreaBrowseLogic.detectUserCountryCode(
            cities = uiState.cities,
            userLat = userCoordinates?.latitude,
            userLng = userCoordinates?.longitude,
        )
    }

    val groups = remember(uiState.cities, uiState.query, userCountryCode, isHebrew) {
        val filtered = AreaBrowseLogic.filterCities(uiState.cities, uiState.query, isHebrew)
        AreaBrowseLogic.groupByCountry(filtered, userCountryCode, isHebrew)
    }

    val effectiveExpanded: Set<String> = remember(uiState.expandedCountryCodes, groups) {
        uiState.expandedCountryCodes ?: run {
            val defaultCode = groups.firstOrNull { it.isUserCountry }?.countryCode
                ?: groups.firstOrNull()?.countryCode
            if (defaultCode != null) setOf(defaultCode) else emptySet()
        }
    }

    val isFiltering = uiState.query.isNotBlank()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (isHebrew) "לפי עיר" else "Browse by city",
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = if (isHebrew) "חזרה" else "Back",
                        )
                    }
                },
                actions = {
                    TextButton(onClick = onToggleLanguage) {
                        Text(
                            text = if (isHebrew) "EN" else "עב",
                            fontWeight = FontWeight.Bold,
                        )
                    }
                },
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            // Kind chips (same 5 kinds as the app's tabs)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (cat in PlaceCategory.entries) {
                    FilterChip(
                        selected = uiState.category == cat,
                        onClick = { onSelectCategory(cat) },
                        label = { Text(PlaceFormatter.categoryShortLabel(cat, isHebrew)) },
                        leadingIcon = {
                            Icon(
                                imageVector = browseCategoryIcon(cat),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                    )
                }
            }

            // Local filter box
            OutlinedTextField(
                value = uiState.query,
                onValueChange = onQueryChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                singleLine = true,
                label = {
                    Text(if (isHebrew) "חיפוש עיר, מדינה או מחוז" else "Find a city, state or country")
                },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = if (uiState.query.isNotEmpty()) {
                    {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = if (isHebrew) "ניקוי" else "Clear",
                            )
                        }
                    }
                } else null,
            )

            if (uiState.fromCache && uiState.cities.isNotEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    shape = MaterialTheme.shapes.small,
                ) {
                    Text(
                        text = if (isHebrew) "ללא קליטה — מציג נתונים שמורים" else "Offline — showing cached list",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }

            when {
                uiState.loading && uiState.cities.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator()
                            Spacer(Modifier.height(12.dp))
                            Text(if (isHebrew) "טוען ערים..." else "Loading cities...")
                        }
                    }
                }

                uiState.errorMessage != null && uiState.cities.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = if (isHebrew) {
                                    "לא הצלחנו לטעון את רשימת הערים. בדקו חיבור ונסו שוב."
                                } else {
                                    "Could not load cities. Check your connection and try again."
                                },
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Button(onClick = onRetry) {
                                Text(if (isHebrew) "נסו שוב" else "Retry")
                            }
                        }
                    }
                }

                groups.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                    ) {
                        Text(
                            text = if (isHebrew) "לא נמצאו ערים תואמות." else "No matching cities.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.Center),
                        )
                        Text(
                            text = if (isHebrew) GEONAMES_CREDIT_HE else GEONAMES_CREDIT_EN,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.BottomStart),
                        )
                    }
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
                    ) {
                        for (group in groups) {
                            val isExpanded = isFiltering || group.countryCode in effectiveExpanded
                            item(key = "country:${group.countryCode}") {
                                CountryHeaderRow(
                                    group = group,
                                    isExpanded = isExpanded,
                                    isHebrew = isHebrew,
                                    collapsible = !isFiltering,
                                    onClick = {
                                        if (!isFiltering) {
                                            onToggleCountry(group.countryCode, effectiveExpanded)
                                        }
                                    },
                                )
                            }
                            if (isExpanded) {
                                items(
                                    items = group.cities,
                                    key = { "city:${group.countryCode}:${it.id}" },
                                ) { city ->
                                    CityRowItem(
                                        city = city,
                                        isHebrew = isHebrew,
                                        onClick = { onSelectCity(city) },
                                    )
                                }
                            }
                        }

                        item(key = "geonames-credit") {
                            Text(
                                text = if (isHebrew) GEONAMES_CREDIT_HE else GEONAMES_CREDIT_EN,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 20.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CountryHeaderRow(
    group: CountryCityGroup,
    isExpanded: Boolean,
    isHebrew: Boolean,
    collapsible: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = Modifier
            .fillMaxWidth()
            .then(if (collapsible) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = group.displayName.ifBlank { if (isHebrew) "אחר" else "Other" },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "· ${group.totalPlaces}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.weight(1f))
            if (collapsible) {
                Icon(
                    imageVector = if (isExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (isExpanded) {
                        if (isHebrew) "כיווץ" else "Collapse"
                    } else {
                        if (isHebrew) "הרחבה" else "Expand"
                    },
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun CityRowItem(
    city: Area,
    isHebrew: Boolean,
    onClick: () -> Unit,
) {
    val baseName = AreaBrowseLogic.areaDisplayName(city, isHebrew)
    val admin1Suffix = AreaBrowseLogic.cityAdmin1Suffix(city)
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = buildAnnotatedString {
                    append(baseName)
                    if (admin1Suffix != null) {
                        withStyle(SpanStyle(color = mutedColor)) {
                            append(admin1Suffix)
                        }
                    }
                },
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = city.places.toString(),
                style = MaterialTheme.typography.bodyMedium,
                color = mutedColor,
            )
        }
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 16.dp),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowseCityScreen(
    uiState: BrowseCityUiState,
    favoriteIds: Set<String>,
    isHebrew: Boolean,
    onBack: () -> Unit,
    onToggleLanguage: () -> Unit,
    onSelectCategory: (PlaceCategory) -> Unit,
    onSelectNeighborhood: (Long?) -> Unit,
    onOpenPlace: (Place) -> Unit,
    onToggleFavorite: (Place) -> Unit,
    onOpenOnMap: () -> Unit,
    onRetry: () -> Unit,
) {
    val neighborhoodsById = remember(uiState.neighborhoods) {
        uiState.neighborhoods.associateBy { it.id }
    }
    val neighborhoodCounts = remember(uiState.places, uiState.neighborhoods) {
        AreaBrowseLogic.countNeighborhoods(uiState.places, uiState.neighborhoods)
    }
    val shownPlaces = remember(uiState.places, uiState.selectedNeighborhoodId) {
        AreaBrowseLogic.filterPlacesByNeighborhood(uiState.places, uiState.selectedNeighborhoodId)
    }

    val activeKindCount = if (!uiState.loadingPlaces && uiState.errorMessage == null) {
        uiState.places.size
    } else {
        uiState.kindCounts[uiState.category] ?: uiState.city.places
    }

    val kindsToShow = remember(uiState.kindCounts, uiState.category) {
        PlaceCategory.entries.filter { cat ->
            (uiState.kindCounts[cat] ?: 0) > 0 || cat == uiState.category
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = AreaBrowseLogic.areaDisplayName(uiState.city, isHebrew),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = if (isHebrew) "חזרה" else "Back",
                        )
                    }
                },
                actions = {
                    TextButton(onClick = onOpenOnMap) {
                        Icon(
                            imageVector = if (FlavorUi.hasMapTab) Icons.Filled.Map else Icons.Filled.NearMe,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (FlavorUi.hasMapTab) {
                                if (isHebrew) "מפה" else "Map"
                            } else {
                                if (isHebrew) "בסביבה" else "Nearby"
                            },
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    TextButton(onClick = onToggleLanguage) {
                        Text(
                            text = if (isHebrew) "EN" else "עב",
                            fontWeight = FontWeight.Bold,
                        )
                    }
                },
            )
        }
    ) { innerPadding ->
        if (shownPlaces.isNotEmpty()) {
            FlavorUi.PrefetchListPhotos(shownPlaces.take(30))
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            item(key = "city-header") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = AreaBrowseLogic.cityScreenTitle(uiState.category, uiState.city, isHebrew),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = AreaBrowseLogic.cityScreenSubtitle(uiState.city, activeKindCount, isHebrew),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item(key = "city-kinds") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (cat in kindsToShow) {
                        val count = if (cat == uiState.category) {
                            activeKindCount
                        } else {
                            uiState.kindCounts[cat] ?: 0
                        }
                        val label = buildString {
                            append(PlaceFormatter.categoryShortLabel(cat, isHebrew))
                            if (count > 0) {
                                append(" ")
                                append(count)
                            }
                        }
                        FilterChip(
                            selected = uiState.category == cat,
                            onClick = { onSelectCategory(cat) },
                            label = { Text(label) },
                            leadingIcon = {
                                Icon(
                                    imageVector = browseCategoryIcon(cat),
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                        )
                    }
                }
            }

            if (neighborhoodCounts.isNotEmpty()) {
                item(key = "city-neighborhoods") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp, bottom = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = if (isHebrew) "שכונות" else "Neighborhoods",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            FilterChip(
                                selected = uiState.selectedNeighborhoodId == null,
                                onClick = { onSelectNeighborhood(null) },
                                label = {
                                    Text(
                                        if (isHebrew) "הכל ${uiState.places.size}"
                                        else "All ${uiState.places.size}"
                                    )
                                },
                            )
                            for (nc in neighborhoodCounts) {
                                FilterChip(
                                    selected = uiState.selectedNeighborhoodId == nc.area.id,
                                    onClick = { onSelectNeighborhood(nc.area.id) },
                                    label = {
                                        Text("${AreaBrowseLogic.areaDisplayName(nc.area, isHebrew)} ${nc.count}")
                                    },
                                )
                            }
                        }
                    }
                }
            }

            when {
                uiState.loadingPlaces && uiState.places.isEmpty() -> {
                    item(key = "city-loading") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                }

                uiState.errorMessage != null && uiState.places.isEmpty() -> {
                    item(key = "city-error") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = if (isHebrew) {
                                    "לא הצלחנו לטעון מקומות. בדקו חיבור ונסו שוב."
                                } else {
                                    "Could not load places. Check your connection and try again."
                                },
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Button(onClick = onRetry) {
                                Text(if (isHebrew) "נסו שוב" else "Retry")
                            }
                        }
                    }
                }

                shownPlaces.isEmpty() -> {
                    item(key = "city-empty") {
                        Text(
                            text = if (isHebrew) "אין מקומות מהסוג הזה כאן." else "No places of this kind here yet.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 24.dp),
                        )
                    }
                }

                else -> {
                    items(
                        items = shownPlaces,
                        key = { it.id },
                    ) { place ->
                        CityPlaceRowCard(
                            place = place,
                            subtitle = AreaBrowseLogic.placeSubtitleInCity(
                                place = place,
                                neighborhoodsById = neighborhoodsById,
                                selectedNeighborhoodId = uiState.selectedNeighborhoodId,
                                isHebrew = isHebrew,
                            ),
                            isFavorite = place.id in favoriteIds,
                            isHebrew = isHebrew,
                            onClick = { onOpenPlace(place) },
                            onToggleFavorite = { onToggleFavorite(place) },
                        )
                    }
                }
            }

            item(key = "city-credit") {
                Text(
                    text = if (isHebrew) GEONAMES_CREDIT_HE else GEONAMES_CREDIT_EN,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 20.dp),
                )
            }
        }
    }
}

@Composable
private fun CityPlaceRowCard(
    place: Place,
    subtitle: String,
    isFavorite: Boolean,
    isHebrew: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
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
                Text(
                    text = place.displayName(isHebrew).ifBlank { place.address ?: place.id },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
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

private fun browseCategoryIcon(category: PlaceCategory): ImageVector = when (category) {
    PlaceCategory.MIKVAH -> Icons.Filled.WaterDrop
    PlaceCategory.SHUL -> Icons.Filled.AccountBalance
    PlaceCategory.FOOD -> Icons.Filled.Restaurant
    PlaceCategory.KEVER -> Icons.Filled.LocationOn
    PlaceCategory.HACHNASAT_ORCHIM -> Icons.Filled.Hotel
}
