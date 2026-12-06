package dev.yidy.mikva.full.submit

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Map
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import dev.yidy.mikva.BuildConfig
import dev.yidy.mikva.full.map.MapStyleBuilder
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.Point

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddPlacePhotosPickerSection(
    photoUris: List<String>,
    onPhotoUrisChange: (List<String>) -> Unit,
    isHebrew: Boolean,
) {
    val remaining = (PhotoUploadPaths.MAX_PHOTOS - photoUris.size).coerceAtLeast(0)

    val multiLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(PhotoUploadPaths.MAX_PHOTOS)
    ) { uris ->
        if (uris.isNotEmpty()) {
            val merged = (photoUris + uris.map { it.toString() })
                .distinct()
                .take(PhotoUploadPaths.MAX_PHOTOS)
            onPhotoUrisChange(merged)
        }
    }

    val singleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val merged = (photoUris + uri.toString())
                .distinct()
                .take(PhotoUploadPaths.MAX_PHOTOS)
            onPhotoUrisChange(merged)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = if (isHebrew) "תמונות (אופציונלי)" else "Photos (optional)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "${photoUris.size}/${PhotoUploadPaths.MAX_PHOTOS}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        OutlinedButton(
            onClick = {
                val request = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                if (remaining == 1) {
                    singleLauncher.launch(request)
                } else {
                    multiLauncher.launch(request)
                }
            },
            enabled = remaining > 0,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (isHebrew) "בחירת תמונות (עד 5)" else "Choose photos (up to 5)",
            )
        }

        if (photoUris.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                photoUris.forEachIndexed { idx, uriStr ->
                    Box(
                        modifier = Modifier
                            .size(88.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .border(
                                width = 1.dp,
                                color = MaterialTheme.colorScheme.outlineVariant,
                                shape = RoundedCornerShape(10.dp),
                            ),
                    ) {
                        AsyncImage(
                            model = uriStr,
                            contentDescription = if (isHebrew) "תמונה ${idx + 1}" else "Photo ${idx + 1}",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        IconButton(
                            onClick = {
                                onPhotoUrisChange(photoUris.filterIndexed { i, _ -> i != idx })
                            },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(4.dp)
                                .size(24.dp)
                                .background(
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                                    shape = CircleShape,
                                ),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = if (isHebrew) "הסר תמונה" else "Remove photo",
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

private const val PICKER_SOURCE_ID = "mikva-pin-picker-source"
private const val PICKER_LAYER_ID = "mikva-pin-picker-layer"
private const val PICKER_ICON_ID = "mikva-pin-picker-icon"

/**
 * Optional MapLibre pin fine-tuner shown only in the `full` flavor when coordinates exist.
 */
@Composable
fun AddPlacePinMapSection(
    latitude: Double?,
    longitude: Double?,
    onPickPin: (Double, Double) -> Unit,
    isHebrew: Boolean,
) {
    if (BuildConfig.MAPBOX_TOKEN.isBlank() || latitude == null || longitude == null) return

    var expanded by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        TextButton(
            onClick = { expanded = !expanded },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Filled.Map, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                text = if (expanded) {
                    if (isHebrew) "הסתר מפה" else "Hide map"
                } else {
                    if (isHebrew) "דייק מיקום על המפה" else "Fine-tune pin on map"
                }
            )
        }

        if (expanded) {
            PinFineTuneMapCard(
                latitude = latitude,
                longitude = longitude,
                onPickPin = onPickPin,
                isHebrew = isHebrew,
            )
        }
    }
}

@Composable
private fun PinFineTuneMapCard(
    latitude: Double,
    longitude: Double,
    onPickPin: (Double, Double) -> Unit,
    isHebrew: Boolean,
) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val lifecycleOwner = LocalLifecycleOwner.current

    var mapLibreMap by remember { mutableStateOf<MapLibreMap?>(null) }
    var styleReady by remember { mutableStateOf(false) }

    val mapView = remember {
        runCatching { MapView(context).apply { onCreate(null) } }.getOrNull()
    }
    if (mapView == null) return

    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            runCatching {
                when (event) {
                    Lifecycle.Event.ON_START -> mapView.onStart()
                    Lifecycle.Event.ON_RESUME -> mapView.onResume()
                    Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                    Lifecycle.Event.ON_STOP -> mapView.onStop()
                    Lifecycle.Event.ON_DESTROY -> mapView.onDestroy()
                    else -> Unit
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            runCatching {
                mapView.onPause()
                mapView.onStop()
                mapView.onDestroy()
            }
        }
    }

    LaunchedEffect(latitude, longitude, styleReady) {
        val map = mapLibreMap ?: return@LaunchedEffect
        if (!styleReady) return@LaunchedEffect
        val source = map.style?.getSourceAs<GeoJsonSource>(PICKER_SOURCE_ID) ?: return@LaunchedEffect
        source.setGeoJson(Feature.fromGeometry(Point.fromLngLat(longitude, latitude)))
        map.animateCamera(CameraUpdateFactory.newLatLng(LatLng(latitude, longitude)))
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    Icons.Filled.LocationOn,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = if (isHebrew) "הקישו על המפה להזזת הסיכה" else "Tap the map to move the pin",
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            AndroidView(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .clip(RoundedCornerShape(8.dp)),
                factory = {
                    mapView.getMapAsync { map ->
                        mapLibreMap = map
                        map.uiSettings.isRotateGesturesEnabled = false
                        map.uiSettings.isTiltGesturesEnabled = false
                        map.cameraPosition = CameraPosition.Builder()
                            .target(LatLng(latitude, longitude))
                            .zoom(15.0)
                            .build()

                        val styleJson = MapStyleBuilder.mapboxStreetsRasterStyleJson(BuildConfig.MAPBOX_TOKEN)
                        map.setStyle(Style.Builder().fromJson(styleJson)) { style ->
                            val spec = MapStyleBuilder.allPinSpecs.first()
                            style.addImage(
                                PICKER_ICON_ID,
                                MapStyleBuilder.createPinBitmap(spec, selected = true, density = density),
                            )
                            style.addSource(
                                GeoJsonSource(
                                    PICKER_SOURCE_ID,
                                    Feature.fromGeometry(Point.fromLngLat(longitude, latitude)),
                                )
                            )
                            style.addLayer(
                                SymbolLayer(PICKER_LAYER_ID, PICKER_SOURCE_ID).withProperties(
                                    PropertyFactory.iconImage(PICKER_ICON_ID),
                                    PropertyFactory.iconAnchor(Property.ICON_ANCHOR_BOTTOM),
                                    PropertyFactory.iconAllowOverlap(true),
                                )
                            )
                            styleReady = true
                        }

                        map.addOnMapClickListener { latLng ->
                            onPickPin(latLng.latitude, latLng.longitude)
                            true
                        }
                    }
                    mapView
                },
            )
        }
    }
}
