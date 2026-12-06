package dev.yidy.mikva.car

import android.text.Spannable
import android.text.SpannableString
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarLocation
import androidx.car.app.model.Distance
import androidx.car.app.model.DistanceSpan
import androidx.car.app.model.ItemList
import androidx.car.app.model.Metadata
import androidx.car.app.model.Place as CarPlace
import androidx.car.app.model.PlaceListMapTemplate
import androidx.car.app.model.PlaceMarker
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import dev.yidy.mikva.data.MikvaRepository
import dev.yidy.mikva.data.format.PlaceFormatter
import dev.yidy.mikva.data.model.Hechsher
import dev.yidy.mikva.data.model.MikvahForFilter
import dev.yidy.mikva.data.model.Place
import dev.yidy.mikva.data.model.PlaceCategory
import dev.yidy.mikva.location.DeviceLocationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Android Auto nearby list backed by `PlaceListMapTemplate`.
 * The car head unit draws the map and markers natively (no Mapbox needed in the car).
 */
class CarNearbyScreen(
    carContext: CarContext,
    private val repository: MikvaRepository,
    private val locationProvider: DeviceLocationProvider,
    private val category: PlaceCategory,
) : Screen(carContext) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var loading = true
    private var places: List<Place> = emptyList()
    private var hechshers: Map<String, Hechsher> = emptyMap()
    private var mikvahFilter: MikvahForFilter = MikvahForFilter.ALL
    private var fromCache = false
    private var statusMessage: String? = null
    private var hasLocation = false

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onCreate(owner: LifecycleOwner) {
                loadNearby()
            }

            override fun onDestroy(owner: LifecycleOwner) {
                scope.cancel()
            }
        })
    }

    private fun isHebrew(): Boolean = Locale.getDefault().language in setOf("he", "iw")

    private fun loadNearby() {
        loading = true
        statusMessage = null
        invalidate()

        scope.launch {
            val he = isHebrew()
            val hasPerm = locationProvider.hasLocationPermission()
            hasLocation = hasPerm
            val coords = if (hasPerm) locationProvider.getCurrentLocation() else null

            if (coords == null) {
                loading = false
                places = emptyList()
                statusMessage = if (!hasPerm) {
                    if (he) "יש לאשר הרשאת מיקום בטלפון" else "Grant location permission on phone"
                } else {
                    if (he) "לא ניתן לאתר מיקום כרגע" else "Could not get GPS location"
                }
                invalidate()
                return@launch
            }

            if (category == PlaceCategory.FOOD) {
                hechshers = repository.getHechshers()
            }

            val result = repository.nearbyPlaces(
                lat = coords.latitude,
                lng = coords.longitude,
                category = category,
                radiusMeters = 30_000,
                mikvahFor = mikvahFilter,
            )

            places = result.data
            fromCache = result.fromCache
            loading = false
            statusMessage = when {
                result.data.isEmpty() && result.errorMessage != null ->
                    if (he) "אין קליטה ואין נתונים שמורים" else "Offline — no cached places"
                result.data.isEmpty() ->
                    if (he) "לא נמצאו מקומות ברדיוס 30 ק״מ" else "None found within 30 km"
                else -> null
            }

            if (fromCache && result.data.isNotEmpty()) {
                CarToast.makeText(
                    carContext,
                    if (he) "מציג תוצאות שמורות (ללא קליטה)" else "Showing offline cached results",
                    CarToast.LENGTH_SHORT
                ).show()
            }
            invalidate()
        }
    }

    private fun cycleMikvahFilter() {
        mikvahFilter = when (mikvahFilter) {
            MikvahForFilter.ALL -> MikvahForFilter.WOMEN
            MikvahForFilter.WOMEN -> MikvahForFilter.MEN
            MikvahForFilter.MEN -> MikvahForFilter.ALL
        }
        loadNearby()
    }

    private fun maxListItems(): Int {
        return runCatching {
            carContext.getCarService(ConstraintManager::class.java)
                .getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_PLACE_LIST)
        }.getOrDefault(6).coerceAtLeast(1)
    }

    override fun onGetTemplate(): Template {
        val he = isHebrew()
        val title = buildString {
            append(PlaceFormatter.categoryLabel(category, he))
            if (category == PlaceCategory.MIKVAH && mikvahFilter != MikvahForFilter.ALL) {
                append(" · ")
                append(
                    when (mikvahFilter) {
                        MikvahForFilter.WOMEN -> if (he) "נשים" else "Women"
                        MikvahForFilter.MEN -> if (he) "גברים" else "Men"
                        MikvahForFilter.ALL -> ""
                    }
                )
            }
        }

        val actionStripBuilder = ActionStrip.Builder()
        if (category == PlaceCategory.MIKVAH) {
            val filterLabel = when (mikvahFilter) {
                MikvahForFilter.ALL -> if (he) "למי: הכל" else "For: All"
                MikvahForFilter.WOMEN -> if (he) "למי: נשים" else "For: Women"
                MikvahForFilter.MEN -> if (he) "למי: גברים" else "For: Men"
            }
            actionStripBuilder.addAction(
                Action.Builder()
                    .setTitle(filterLabel)
                    .setOnClickListener { cycleMikvahFilter() }
                    .build()
            )
        }
        actionStripBuilder.addAction(
            Action.Builder()
                .setTitle(if (he) "חיפוש" else "Search")
                .setOnClickListener {
                    screenManager.push(CarSearchScreen(carContext, repository, category))
                }
                .build()
        )

        val builder = PlaceListMapTemplate.Builder()
            .setHeaderAction(Action.BACK)
            .setTitle(title)
            .setActionStrip(actionStripBuilder.build())
            .setCurrentLocationEnabled(hasLocation)

        if (loading) {
            return builder.setLoading(true).build()
        }

        val limit = maxListItems()
        val itemListBuilder = ItemList.Builder()
            .setNoItemsMessage(
                statusMessage ?: if (he) "לא נמצאו מקומות קרובים" else "No nearby places found"
            )

        for (place in places.take(limit)) {
            val name = place.displayName(he).ifBlank { place.address ?: place.id }
            val subtitle = PlaceFormatter.listSubtitle(place, hechshers, he)
            val line = buildDistanceLine(place.distanceM, subtitle)

            val carPlace = CarPlace.Builder(
                CarLocation.create(place.latitude, place.longitude)
            ).setMarker(PlaceMarker.Builder().build()).build()

            val rowBuilder = Row.Builder()
                .setTitle(name)
                .addText(line)
                .setBrowsable(true)
                .setMetadata(Metadata.Builder().setPlace(carPlace).build())
                .setOnClickListener {
                    screenManager.push(
                        CarPlaceDetailScreen(
                            carContext = carContext,
                            repository = repository,
                            initialPlace = place,
                        )
                    )
                }

            itemListBuilder.addItem(rowBuilder.build())
        }

        return builder
            .setItemList(itemListBuilder.build())
            .build()
    }

    private fun buildDistanceLine(distanceMeters: Double?, subtitle: String): CharSequence {
        if (distanceMeters == null || distanceMeters.isNaN() || distanceMeters < 0) {
            return subtitle.ifBlank { " " }
        }
        val carDistance = if (distanceMeters < 1000.0) {
            Distance.create(distanceMeters, Distance.UNIT_METERS)
        } else {
            Distance.create(distanceMeters / 1000.0, Distance.UNIT_KILOMETERS)
        }
        val text = if (subtitle.isNotBlank()) "  · $subtitle" else " "
        return SpannableString(text).apply {
            setSpan(
                DistanceSpan.create(carDistance),
                0,
                1,
                Spannable.SPAN_INCLUSIVE_INCLUSIVE
            )
        }
    }
}
