package dev.yidy.mikva.full.map

import android.graphics.RectF
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Hotel
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedFilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.yidy.mikva.BuildConfig
import dev.yidy.mikva.MikvaApplication
import dev.yidy.mikva.data.format.PlaceFormatter
import dev.yidy.mikva.data.model.Hechsher
import dev.yidy.mikva.data.model.MikvahForFilter
import dev.yidy.mikva.data.model.Place
import dev.yidy.mikva.data.model.PlaceCategory
import dev.yidy.mikva.full.data.FullSupabaseApi
import dev.yidy.mikva.full.shabbat.ShabbatPlannerLogic
import dev.yidy.mikva.full.ui.PlaceListThumbnailView
import dev.yidy.mikva.full.ui.PrefetchListPhotosEffect
import dev.yidy.mikva.ui.ExternalActions
import dev.yidy.mikva.ui.MikvaUiState
import kotlinx.coroutines.launch
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

private const val SOURCE_ID = "mikva-places-source"
private const val LAYER_ID = "mikva-places-layer"
private const val PROP_ID = "id"
private const val PROP_ICON = "icon"

@Composable
fun MapTabScreen(
    state: MikvaUiState,
    onSelectCategory: (PlaceCategory) -> Unit,
    onSelectMikvahFilter: (MikvahForFilter) -> Unit,
    onSelectMeatDairyFilter: (String?) -> Unit,
    onRequestLocationPermission: () -> Unit,
    onOpenPlace: (Place) -> Unit,
    onToggleFavorite: (Place) -> Unit,
    onAddPlace: () -> Unit,
    onClearMapTarget: () -> Unit = {},
) {
    val context = LocalContext.current
    val app = context.applicationContext as MikvaApplication
    val density = LocalDensity.current.density
    val scope = rememberCoroutineScope()
    val he = state.isHebrew

    // When true, shows pins for all 5 kinds at once; when false, mirrors Nearby tab's selectedCategory + sub-filters.
    var showAllKinds by remember { mutableStateOf(false) }

    val initialTarget = remember { state.mapTarget }
    val defaultCenter = remember(state.coordinates, initialTarget) {
        initialTarget?.let { LatLng(it.lat, it.lng) }
            ?: state.coordinates?.let { LatLng(it.latitude, it.longitude) }
            ?: LatLng(40.0979, -74.2179)
    }
    val initialZoom = remember { initialTarget?.zoom ?: 12.0 }

    var mapCenter by remember { mutableStateOf(defaultCenter) }
    var queriedCenter by remember { mutableStateOf<LatLng?>(null) }
    var hasPannedAway by remember { mutableStateOf(false) }
    var hasCenteredOnUser by remember { mutableStateOf(initialTarget != null) }

    var mapPlaces by remember { mutableStateOf<List<Place>>(emptyList()) }
    var mapLoading by remember { mutableStateOf(false) }
    var selectedPlace by remember { mutableStateOf<Place?>(null) }
    var mapLibreMap by remember { mutableStateOf<MapLibreMap?>(null) }
    var mapStyleReady by remember { mutableStateOf(false) }

    // Apply client-side meat/dairy filter when Food is selected
    val visiblePlaces = remember(mapPlaces, showAllKinds, state.selectedCategory, state.meatDairyFilter) {
        if (!showAllKinds && state.selectedCategory == PlaceCategory.FOOD && state.meatDairyFilter != null) {
            mapPlaces.filter { it.meatDairy == state.meatDairyFilter }
        } else {
            mapPlaces
        }
    }

    // Load places for the active center and filters
    suspend fun loadPlacesAround(center: LatLng) {
        mapLoading = true
        val fetched = runCatching {
            if (showAllKinds) {
                FullSupabaseApi.shared().nearbyPlaces(
                    lat = center.latitude,
                    lng = center.longitude,
                    radiusMeters = 20_000,
                    category = null,
                )
            } else {
                app.repository.nearbyPlaces(
                    lat = center.latitude,
                    lng = center.longitude,
                    category = state.selectedCategory,
                    radiusMeters = 25_000,
                    mikvahFor = state.mikvahFilter,
                ).data
            }
        }.getOrElse {
            if (!showAllKinds) state.nearbyPlaces else emptyList()
        }
        mapPlaces = fetched
        queriedCenter = center
        hasPannedAway = false
        mapLoading = false
        if (selectedPlace != null && fetched.none { it.id == selectedPlace?.id }) {
            selectedPlace = null
        }
    }

    // Center camera once when GPS coordinates arrive (unless opened with an explicit city mapTarget)
    LaunchedEffect(state.coordinates) {
        val coords = state.coordinates ?: return@LaunchedEffect
        if (!hasCenteredOnUser && state.mapTarget == null) {
            hasCenteredOnUser = true
            val latLng = LatLng(coords.latitude, coords.longitude)
            mapCenter = latLng
            mapLibreMap?.animateCamera(CameraUpdateFactory.newLatLngZoom(latLng, 12.5))
            loadPlacesAround(latLng)
        }
    }

    // Center camera when navigating from Browse by city -> Map
    LaunchedEffect(state.mapTarget, mapLibreMap) {
        val target = state.mapTarget ?: return@LaunchedEffect
        showAllKinds = false
        hasCenteredOnUser = true
        val latLng = LatLng(target.lat, target.lng)
        mapCenter = latLng
        val map = mapLibreMap
        if (map != null) {
            map.moveCamera(CameraUpdateFactory.newLatLngZoom(latLng, target.zoom))
            loadPlacesAround(latLng)
            onClearMapTarget()
        }
    }

    // Reload pins when category or mikvah filter changes
    LaunchedEffect(showAllKinds, state.selectedCategory, state.mikvahFilter) {
        val target = queriedCenter ?: mapCenter
        loadPlacesAround(target)
    }

    // Prefetch thumbnails for the selected card
    selectedPlace?.let { PrefetchListPhotosEffect(listOf(it)) }

    // Update GeoJSON pin source whenever visiblePlaces or selectedPlace changes
    LaunchedEffect(visiblePlaces, selectedPlace, mapStyleReady, showAllKinds, state.selectedCategory, state.mikvahFilter) {
        val map = mapLibreMap ?: return@LaunchedEffect
        if (!mapStyleReady) return@LaunchedEffect
        val style = map.style ?: return@LaunchedEffect
        val source = style.getSourceAs<GeoJsonSource>(SOURCE_ID) ?: return@LaunchedEffect
        val isMensMikvahView = !showAllKinds &&
            state.selectedCategory == PlaceCategory.MIKVAH &&
            state.mikvahFilter == MikvahForFilter.MEN

        val features = visiblePlaces.map { p ->
            val asMikvah = isMensMikvahView && p.category == PlaceCategory.SHUL.apiValue
            val baseIcon = MapStyleBuilder.pinIconIdFor(p, asMikvah = asMikvah)
            val icon = if (p.id == selectedPlace?.id) MapStyleBuilder.selectedIconId(baseIcon) else baseIcon
            Feature.fromGeometry(Point.fromLngLat(p.longitude, p.latitude)).apply {
                addStringProperty(PROP_ID, p.id)
                addStringProperty(PROP_ICON, icon)
            }
        }
        source.setGeoJson(FeatureCollection.fromFeatures(features))
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    val mapView = remember {
        MapView(context).apply { onCreate(null) }
    }

    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                Lifecycle.Event.ON_DESTROY -> mapView.onDestroy()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onPause()
            mapView.onStop()
            mapView.onDestroy()
        }
    }

    // Keep latest visiblePlaces accessible to MapLibre click listener
    val visiblePlacesRef = remember { mutableStateOf(visiblePlaces) }
    visiblePlacesRef.value = visiblePlaces

    Box(modifier = Modifier.fillMaxSize()) {
        if (BuildConfig.MAPBOX_TOKEN.isBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (he) "אסימון מפה חסר בהגדרות הבנייה" else "Map token missing in local.properties",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = {
                    mapView.getMapAsync { map ->
                        mapLibreMap = map
                        map.uiSettings.isRotateGesturesEnabled = false
                        map.uiSettings.isTiltGesturesEnabled = false
                        map.cameraPosition = CameraPosition.Builder()
                            .target(mapCenter)
                            .zoom(initialZoom)
                            .build()

                        val styleJson = MapStyleBuilder.mapboxStreetsRasterStyleJson(BuildConfig.MAPBOX_TOKEN)
                        map.setStyle(Style.Builder().fromJson(styleJson)) { style ->
                            for (spec in MapStyleBuilder.allPinSpecs) {
                                style.addImage(
                                    spec.id,
                                    MapStyleBuilder.createPinBitmap(spec, selected = false, density = density)
                                )
                                style.addImage(
                                    MapStyleBuilder.selectedIconId(spec.id),
                                    MapStyleBuilder.createPinBitmap(spec, selected = true, density = density)
                                )
                            }
                            style.addSource(GeoJsonSource(SOURCE_ID))
                            style.addLayer(
                                SymbolLayer(LAYER_ID, SOURCE_ID).withProperties(
                                    PropertyFactory.iconImage(Expression.get(PROP_ICON)),
                                    PropertyFactory.iconAnchor(Property.ICON_ANCHOR_BOTTOM),
                                    PropertyFactory.iconAllowOverlap(true),
                                    PropertyFactory.iconIgnorePlacement(true),
                                )
                            )
                            mapStyleReady = true
                        }

                        map.addOnCameraIdleListener {
                            val target = map.cameraPosition.target ?: return@addOnCameraIdleListener
                            mapCenter = target
                            val last = queriedCenter
                            if (last != null) {
                                val movedM = ShabbatPlannerLogic.metersBetween(
                                    last.latitude, last.longitude,
                                    target.latitude, target.longitude,
                                )
                                if (movedM > 800.0) {
                                    hasPannedAway = true
                                }
                            }
                        }

                        map.addOnMapClickListener { latLng ->
                            val pt = map.projection.toScreenLocation(latLng)
                            val hitPx = 22f * density
                            val rect = RectF(pt.x - hitPx, pt.y - hitPx, pt.x + hitPx, pt.y + hitPx)
                            val features = map.queryRenderedFeatures(rect, LAYER_ID)
                            val tappedId = features.firstOrNull()?.getStringProperty(PROP_ID)
                            if (tappedId != null) {
                                selectedPlace = visiblePlacesRef.value.firstOrNull { it.id == tappedId }
                                true
                            } else {
                                if (selectedPlace != null) {
                                    selectedPlace = null
                                    true
                                } else {
                                    false
                                }
                            }
                        }
                    }
                    mapView
                },
            )
        }

        // Top filter chips overlay (mirrors Nearby tab + "All" kinds option)
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ElevatedFilterChip(
                    selected = showAllKinds,
                    onClick = { showAllKinds = true },
                    label = { Text(if (he) "הכל" else "All") },
                    colors = FilterChipDefaults.elevatedFilterChipColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                    ),
                )
                for (cat in PlaceCategory.entries) {
                    ElevatedFilterChip(
                        selected = !showAllKinds && state.selectedCategory == cat,
                        onClick = {
                            showAllKinds = false
                            onSelectCategory(cat)
                        },
                        label = { Text(PlaceFormatter.categoryShortLabel(cat, he)) },
                        leadingIcon = {
                            Icon(
                                imageVector = mapCategoryIcon(cat),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        colors = FilterChipDefaults.elevatedFilterChipColors(
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                        ),
                    )
                }
            }

            // Mikvah Women/Men or Food Meat/Dairy sub-filters (exact match to Nearby tab)
            if (!showAllKinds && state.selectedCategory == PlaceCategory.MIKVAH) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val options = listOf(
                        MikvahForFilter.ALL to (if (he) "הכל" else "All"),
                        MikvahForFilter.WOMEN to (if (he) "נשים" else "Women"),
                        MikvahForFilter.MEN to (if (he) "גברים" else "Men"),
                    )
                    for ((filter, label) in options) {
                        ElevatedFilterChip(
                            selected = state.mikvahFilter == filter,
                            onClick = { onSelectMikvahFilter(filter) },
                            label = { Text(label) },
                            colors = FilterChipDefaults.elevatedFilterChipColors(
                                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                            ),
                        )
                    }
                }
            } else if (!showAllKinds && state.selectedCategory == PlaceCategory.FOOD) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val options = listOf(
                        null to (if (he) "הכל" else "All"),
                        "meat" to (if (he) "בשרי" else "Meat"),
                        "dairy" to (if (he) "חלבי" else "Dairy"),
                        "pareve" to (if (he) "פרווה" else "Pareve"),
                    )
                    for ((value, label) in options) {
                        ElevatedFilterChip(
                            selected = state.meatDairyFilter == value,
                            onClick = { onSelectMeatDairyFilter(value) },
                            label = { Text(label) },
                            colors = FilterChipDefaults.elevatedFilterChipColors(
                                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                            ),
                        )
                    }
                }
            }

            if (hasPannedAway && !mapLoading) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    FilledTonalButton(
                        onClick = { scope.launch { loadPlacesAround(mapCenter) } },
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (he) "חיפוש באזור הזה" else "Search this area")
                    }
                }
            } else if (mapLoading) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        tonalElevation = 3.dp,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Text(
                                text = if (he) "טוען מקומות..." else "Loading places...",
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                }
            }
        }

        // Right-edge floating action buttons (My Location + Add a Place), shifted up above preview card if open
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 14.dp, bottom = if (selectedPlace != null) 168.dp else 20.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SmallFloatingActionButton(
                onClick = {
                    val coords = state.coordinates
                    if (coords != null) {
                        val target = LatLng(coords.latitude, coords.longitude)
                        mapLibreMap?.animateCamera(CameraUpdateFactory.newLatLngZoom(target, 13.0))
                        scope.launch { loadPlacesAround(target) }
                    } else {
                        onRequestLocationPermission()
                    }
                },
            ) {
                Icon(
                    imageVector = Icons.Filled.MyLocation,
                    contentDescription = if (he) "המיקום שלי" else "My location",
                )
            }
            FloatingActionButton(
                onClick = onAddPlace,
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = if (he) "הוספת מקום" else "Add a place",
                )
            }
        }

        // Bottom card for tapped pin -> tap to open Place Detail
        selectedPlace?.let { place ->
            MapPlacePreviewCard(
                place = place,
                hechshers = state.hechshers,
                isFavorite = place.id in state.favoriteIds,
                isHebrew = he,
                onOpenDetail = { onOpenPlace(place) },
                onNavigate = { ExternalActions.openGoogleMaps(context, place, he) },
                onToggleFavorite = { onToggleFavorite(place) },
                onDismiss = { selectedPlace = null },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(12.dp),
            )
        }
    }
}

@Composable
private fun MapPlacePreviewCard(
    place: Place,
    hechshers: Map<String, Hechsher>,
    isFavorite: Boolean,
    isHebrew: Boolean,
    onOpenDetail: () -> Unit,
    onNavigate: () -> Unit,
    onToggleFavorite: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.clickable(onClick = onOpenDetail),
        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlaceListThumbnailView(place = place)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = place.displayName(isHebrew).ifBlank { place.address ?: place.id },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        PlaceFormatter.formatDistance(place.distanceM, isHebrew)?.let { dist ->
                            Text(
                                text = dist,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }

                    val catLabel = place.placeCategory?.let { PlaceFormatter.categoryShortLabel(it, isHebrew) }
                    val sub = PlaceFormatter.listSubtitle(place, hechshers, isHebrew)
                    val combined = listOfNotNull(catLabel, sub.takeIf { it.isNotBlank() }).joinToString(" · ")
                    if (combined.isNotBlank()) {
                        Text(
                            text = combined,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    place.address?.takeIf { it.isNotBlank() }?.let { addr ->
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
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = if (isHebrew) "סגור" else "Close",
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onOpenDetail,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(if (isHebrew) "פרטים נוספים" else "View Details")
                }
                FilledTonalButton(onClick = onNavigate) {
                    Icon(Icons.Filled.Navigation, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isHebrew) "ניווט" else "Navigate")
                }
            }
        }
    }
}

private fun mapCategoryIcon(category: PlaceCategory): ImageVector = when (category) {
    PlaceCategory.MIKVAH -> Icons.Filled.WaterDrop
    PlaceCategory.SHUL -> Icons.Filled.AccountBalance
    PlaceCategory.FOOD -> Icons.Filled.Restaurant
    PlaceCategory.KEVER -> Icons.Filled.LocationOn
    PlaceCategory.HACHNASAT_ORCHIM -> Icons.Filled.Hotel
}
