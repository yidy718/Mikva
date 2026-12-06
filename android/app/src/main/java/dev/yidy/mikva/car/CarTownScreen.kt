package dev.yidy.mikva.car

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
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
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.Locale

/** Android Auto: every place in a city picked from search, nearest to its center first. */
class CarTownScreen(
    carContext: CarContext,
    private val repository: MikvaRepository,
    private val town: Town,
    private val categoryFilter: PlaceCategory? = null,
) : Screen(carContext) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var loading = true
    private var places: List<Place> = emptyList()
    private var failed = false
    private var hechshers: Map<String, Hechsher> = emptyMap()

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onCreate(owner: LifecycleOwner) {
                scope.launch {
                    hechshers = repository.getHechshers()
                    val res = repository.placesInTown(town)
                    places = res.data.filter { categoryFilter == null || it.category == categoryFilter.apiValue }
                    failed = res.data.isEmpty() && res.errorMessage != null
                    loading = false
                    invalidate()
                }
            }

            override fun onDestroy(owner: LifecycleOwner) {
                scope.cancel()
            }
        })
    }

    private fun isHebrew(): Boolean = Locale.getDefault().language in setOf("he", "iw")

    private fun maxListItems(): Int = runCatching {
        carContext.getCarService(ConstraintManager::class.java)
            .getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_LIST)
    }.getOrDefault(6).coerceAtLeast(1)

    override fun onGetTemplate(): Template {
        val he = isHebrew()
        val builder = ListTemplate.Builder()
            .setTitle(town.name.ifBlank { town.label })
            .setHeaderAction(Action.BACK)
        if (loading) return builder.setLoading(true).build()

        val list = ItemList.Builder().setNoItemsMessage(
            if (failed) {
                if (he) "אין חיבור לשרת" else "Could not reach the server"
            } else {
                if (he) "אין מקומות כאן עדיין" else "No places here yet"
            }
        )
        for (place in places.take(maxListItems())) {
            val parts = buildList {
                place.placeCategory?.let { add(PlaceFormatter.categoryShortLabel(it, he)) }
                PlaceFormatter.listSubtitle(place, hechshers, he).takeIf { it.isNotBlank() }?.let { add(it) }
                place.address?.takeIf { it.isNotBlank() }?.let { add(it) }
            }
            list.addItem(
                Row.Builder()
                    .setTitle(place.displayName(he).ifBlank { place.address ?: place.id })
                    .addText(parts.joinToString(" · ").take(100))
                    .setBrowsable(true)
                    .setOnClickListener {
                        screenManager.push(CarPlaceDetailScreen(carContext = carContext, repository = repository, initialPlace = place))
                    }
                    .build()
            )
        }
        return builder.setSingleList(list.build()).build()
    }
}
