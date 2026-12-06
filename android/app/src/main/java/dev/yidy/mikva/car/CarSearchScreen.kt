package dev.yidy.mikva.car

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.ItemList
import androidx.car.app.model.Row
import androidx.car.app.model.SearchTemplate
import androidx.car.app.model.Template
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import dev.yidy.mikva.data.MikvaRepository
import dev.yidy.mikva.data.format.PlaceFormatter
import dev.yidy.mikva.data.model.Hechsher
import dev.yidy.mikva.data.model.Place
import dev.yidy.mikva.data.model.PlaceCategory
import dev.yidy.mikva.data.model.Town
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Android Auto search screen using `SearchTemplate` (by name or town when parked;
 * Android Auto automatically restricts keyboard input while driving).
 */
class CarSearchScreen(
    carContext: CarContext,
    private val repository: MikvaRepository,
    private val categoryFilter: PlaceCategory? = null,
) : Screen(carContext) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var searchJob: Job? = null

    private var currentQuery: String = ""
    private var loading = false
    private var results: List<Place> = emptyList()
    private var towns: List<Town> = emptyList()
    private var hechshers: Map<String, Hechsher> = emptyMap()

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onCreate(owner: LifecycleOwner) {
                scope.launch { hechshers = repository.getHechshers() }
            }

            override fun onDestroy(owner: LifecycleOwner) {
                scope.cancel()
            }
        })
    }

    private fun isHebrew(): Boolean = Locale.getDefault().language in setOf("he", "iw")

    private fun performSearch(query: String, immediate: Boolean) {
        currentQuery = query.trim()
        searchJob?.cancel()
        if (currentQuery.length < 2) {
            loading = false
            results = emptyList()
            towns = emptyList()
            invalidate()
            return
        }
        loading = true
        invalidate()
        searchJob = scope.launch {
            if (!immediate) delay(350)
            val q = currentQuery
            val foundTowns = async { repository.searchTowns(q, isHebrew()) }
            val res = repository.searchPlaces(query = q, category = categoryFilter)
            results = res.data
            towns = foundTowns.await()
            loading = false
            invalidate()
        }
    }

    private fun maxListItems(): Int {
        return runCatching {
            carContext.getCarService(ConstraintManager::class.java)
                .getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_LIST)
        }.getOrDefault(6).coerceAtLeast(1)
    }

    override fun onGetTemplate(): Template {
        val he = isHebrew()
        val callback = object : SearchTemplate.SearchCallback {
            override fun onSearchTextChanged(searchText: String) {
                performSearch(searchText, immediate = false)
            }

            override fun onSearchSubmitted(searchText: String) {
                performSearch(searchText, immediate = true)
            }
        }

        val builder = SearchTemplate.Builder(callback)
            .setHeaderAction(Action.BACK)
            .setSearchHint(if (he) "שם מקום או עיר..." else "Place name or city...")
            .setShowKeyboardByDefault(true)

        if (loading) {
            return builder.setLoading(true).build()
        }

        val itemListBuilder = ItemList.Builder()
            .setNoItemsMessage(
                if (currentQuery.length < 2) {
                    if (he) "הקלידו לפחות 2 תווים" else "Type a name or town"
                } else {
                    if (he) "לא נמצאו תוצאות" else "No matching places"
                }
            )

        // Cities first (at most 2, the list is short in a car), then places by name.
        val max = maxListItems()
        val shownTowns = towns.take(minOf(2, max))
        for (t in shownTowns) {
            itemListBuilder.addItem(
                Row.Builder()
                    .setTitle(t.label)
                    .addText(if (he) "${t.count} מקומות בעיר" else "${t.count} places in this city")
                    .setBrowsable(true)
                    .setOnClickListener {
                        screenManager.push(CarTownScreen(carContext, repository, t, categoryFilter))
                    }
                    .build()
            )
        }

        for (place in results.take(max - shownTowns.size)) {
            val subtitleParts = buildList {
                place.placeCategory?.let { add(PlaceFormatter.categoryShortLabel(it, he)) }
                val sub = PlaceFormatter.listSubtitle(place, hechshers, he)
                if (sub.isNotBlank()) add(sub)
                place.address?.takeIf { it.isNotBlank() }?.let { add(it) }
            }
            itemListBuilder.addItem(
                Row.Builder()
                    .setTitle(place.displayName(he).ifBlank { place.address ?: place.id })
                    .addText(subtitleParts.joinToString(" · ").take(100))
                    .setBrowsable(true)
                    .setOnClickListener {
                        screenManager.push(
                            CarPlaceDetailScreen(
                                carContext = carContext,
                                repository = repository,
                                initialPlace = place,
                            )
                        )
                    }
                    .build()
            )
        }

        return builder
            .setItemList(itemListBuilder.build())
            .build()
    }
}
