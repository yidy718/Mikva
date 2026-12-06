package dev.yidy.mikva.car

import android.content.Intent
import android.net.Uri
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.CarColor
import androidx.car.app.model.CarIcon
import androidx.car.app.model.Pane
import androidx.car.app.model.PaneTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import dev.yidy.mikva.R
import dev.yidy.mikva.data.MikvaRepository
import dev.yidy.mikva.data.PlaceDetails
import dev.yidy.mikva.data.format.PlaceFormatter
import dev.yidy.mikva.data.model.Place
import dev.yidy.mikva.data.model.PlaceCategory
import dev.yidy.mikva.data.zmanim.MinyanScheduleCalculator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Android Auto place details screen using `PaneTemplate`.
 * Driver-distraction compliant: no photos, concise lines (max 4 rows), primary Navigate + Call actions.
 */
class CarPlaceDetailScreen(
    carContext: CarContext,
    private val repository: MikvaRepository,
    private val initialPlace: Place,
) : Screen(carContext) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var loading = true
    private var details: PlaceDetails? = null

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onCreate(owner: LifecycleOwner) {
                loadDetails()
            }

            override fun onDestroy(owner: LifecycleOwner) {
                scope.cancel()
            }
        })
    }

    private fun isHebrew(): Boolean = Locale.getDefault().language in setOf("he", "iw")

    private fun loadDetails() {
        loading = true
        invalidate()
        scope.launch {
            details = repository.getPlaceDetails(initialPlace.id, fallbackPlace = initialPlace)
            loading = false
            invalidate()
        }
    }

    override fun onGetTemplate(): Template {
        val he = isHebrew()
        val place = details?.place ?: initialPlace
        val title = place.displayName(he).ifBlank { PlaceFormatter.categoryLabel(place.placeCategory ?: PlaceCategory.MIKVAH, he) }

        if (loading) {
            return PaneTemplate.Builder(Pane.Builder().setLoading(true).build())
                .setHeaderAction(Action.BACK)
                .setTitle(title)
                .build()
        }

        val paneBuilder = Pane.Builder()
        val rows = buildDetailRows(place, details, he)
        // Car App Library PaneTemplate allows at most 4 rows
        for ((rowTitle, rowText) in rows.take(4)) {
            val rowBuilder = Row.Builder().setTitle(rowTitle)
            if (rowText.isNotBlank()) {
                rowBuilder.addText(rowText.take(120))
            }
            paneBuilder.addRow(rowBuilder.build())
        }

        // Primary action: Navigate (starts Google Maps / Waze on Android Auto)
        val navIcon = CarIcon.Builder(
            IconCompat.createWithResource(carContext, R.drawable.ic_car_navigate)
        ).build()
        paneBuilder.addAction(
            Action.Builder()
                .setTitle(if (he) "ניווט" else "Navigate")
                .setIcon(navIcon)
                .setBackgroundColor(CarColor.PRIMARY)
                .setFlags(Action.FLAG_PRIMARY)
                .setOnClickListener { startNavigation(place, he) }
                .build()
        )

        // Secondary action: Call (if phone number is listed)
        val phone = place.phone?.trim()?.takeIf { it.isNotEmpty() }
        if (phone != null) {
            val callIcon = CarIcon.Builder(
                IconCompat.createWithResource(carContext, R.drawable.ic_car_call)
            ).build()
            paneBuilder.addAction(
                Action.Builder()
                    .setTitle(if (he) "התקשר" else "Call")
                    .setIcon(callIcon)
                    .setOnClickListener { startCall(phone, he) }
                    .build()
            )
        }

        return PaneTemplate.Builder(paneBuilder.build())
            .setHeaderAction(Action.BACK)
            .setTitle(title)
            .build()
    }

    private fun startNavigation(place: Place, he: Boolean) {
        val encodedLabel = Uri.encode(place.displayName(he))
        val uri = Uri.parse("geo:${place.latitude},${place.longitude}?q=${place.latitude},${place.longitude}($encodedLabel)")
        val intent = Intent(CarContext.ACTION_NAVIGATE, uri)
        runCatching { carContext.startCarApp(intent) }
            .onFailure {
                CarToast.makeText(
                    carContext,
                    if (he) "לא נמצאה אפליקציית ניווט" else "No navigation app available",
                    CarToast.LENGTH_SHORT
                ).show()
            }
    }

    private fun startCall(phone: String, he: Boolean) {
        val sanitized = phone.filter { it.isDigit() || it == '+' }
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$sanitized"))
        runCatching { carContext.startCarApp(intent) }
            .onFailure {
                CarToast.makeText(
                    carContext,
                    if (he) "לא ניתן לחייג מהרכב" else "Cannot dial right now",
                    CarToast.LENGTH_SHORT
                ).show()
            }
    }

    companion object {
        /**
         * Builds up to 4 concise (title, text) rows matching the brief table for each category.
         * Exposed internally for unit tests.
         */
        internal fun buildDetailRows(
            place: Place,
            details: PlaceDetails?,
            he: Boolean,
        ): List<Pair<String, String>> {
            val rows = mutableListOf<Pair<String, String>>()
            val hechshers = details?.hechshers ?: emptyMap()
            val minyanim = details?.minyanim ?: emptyList()

            when (place.placeCategory) {
                PlaceCategory.MIKVAH -> {
                    rows.add(
                        (if (he) "למי" else "For") to PlaceFormatter.mikvahTypeLabel(place.mikvahType, he)
                    )
                    PlaceFormatter.formatHours(place.hoursOfOperation, he)?.let { hours ->
                        rows.add((if (he) "שעות" else "Hours") to hours.replace("\n", " · "))
                    }
                    place.address?.takeIf { it.isNotBlank() }?.let {
                        rows.add((if (he) "כתובת" else "Address") to it)
                    }
                    place.phone?.takeIf { it.isNotBlank() }?.let {
                        rows.add((if (he) "טלפון" else "Phone") to it)
                    }
                }

                PlaceCategory.SHUL -> {
                    val shulMeta = buildList {
                        PlaceFormatter.nusachLabel(place.nusach, he)?.let { add(it) }
                        if (place.mensMikvah == true) {
                            val whenText = place.mensMikvahWhen.orEmpty()
                                .take(2)
                                .joinToString(", ") { PlaceFormatter.mensMikvahWhenLabel(it, he) }
                            val label = if (he) "מקווה גברים" else "Men's mikvah"
                            add(if (whenText.isNotBlank()) "$label ($whenText)" else label)
                        }
                    }
                    if (shulMeta.isNotEmpty()) {
                        rows.add((if (he) "בית כנסת" else "Shul") to shulMeta.joinToString(" · "))
                    }

                    val todayUpcoming = MinyanScheduleCalculator.todayMinyanim(
                        minyanim = minyanim,
                        lat = place.latitude,
                        lng = place.longitude,
                        upcomingOnly = true,
                    )
                    val minyanSummary = when {
                        todayUpcoming.isNotEmpty() -> {
                            todayUpcoming.take(3).joinToString(" · ") { rm ->
                                "${PlaceFormatter.prayerLabel(rm.minyan.prayer, he)} ${rm.formattedTime(he)}"
                            }
                        }
                        minyanim.isNotEmpty() -> {
                            val next = MinyanScheduleCalculator.nextMinyan(minyanim, place.latitude, place.longitude)
                            if (next != null) {
                                val dayText = when (next.dayOffset) {
                                    0 -> if (he) "היום" else "Today"
                                    1 -> if (he) "מחר" else "Tomorrow"
                                    else -> PlaceFormatter.dayShortLabel(
                                        MinyanScheduleCalculator.toMikvaWeekday(next.dateTime.dayOfWeek),
                                        he
                                    )
                                }
                                "$dayText: ${PlaceFormatter.prayerLabel(next.minyan.prayer, he)} ${next.formattedTime(he)}"
                            } else {
                                if (he) "אין מניינים נוספים היום" else "No more minyanim today"
                            }
                        }
                        else -> if (he) "אין עדיין זמני מניינים" else "No minyan times listed"
                    }
                    rows.add((if (he) "מניינים היום" else "Next minyanim") to minyanSummary)

                    place.address?.takeIf { it.isNotBlank() }?.let {
                        rows.add((if (he) "כתובת" else "Address") to it)
                    }
                    place.phone?.takeIf { it.isNotBlank() }?.let {
                        rows.add((if (he) "טלפון" else "Phone") to it)
                    }
                }

                PlaceCategory.FOOD -> {
                    PlaceFormatter.formatHechshers(place, hechshers, he)?.let {
                        rows.add((if (he) "הכשר" else "Hechsher") to it)
                    }
                    val typeParts = buildList {
                        PlaceFormatter.meatDairyLabel(place.meatDairy, he)?.let { add(it) }
                        place.foodTypes.orEmpty().take(2).forEach {
                            add(PlaceFormatter.foodTypeLabel(it, he))
                        }
                        place.kosherTags.orEmpty().take(2).forEach {
                            add(PlaceFormatter.kosherTagLabel(it, he))
                        }
                    }
                    if (typeParts.isNotEmpty()) {
                        rows.add((if (he) "סוג" else "Type") to typeParts.joinToString(" · "))
                    }
                    PlaceFormatter.formatHours(place.hoursOfOperation, he)?.let { hours ->
                        rows.add((if (he) "שעות" else "Hours") to hours.replace("\n", " · "))
                    }
                    val shabbatOrAddr = place.shabbatMeals?.takeIf { it.isNotBlank() }
                    if (shabbatOrAddr != null) {
                        rows.add((if (he) "סעודות שבת" else "Shabbos meals") to shabbatOrAddr)
                    } else {
                        place.address?.takeIf { it.isNotBlank() }?.let {
                            rows.add((if (he) "כתובת" else "Address") to it)
                        }
                    }
                }

                PlaceCategory.KEVER -> {
                    val kind = PlaceFormatter.keverTypeLabel(place.keverType, he)
                    val yahrzeit = place.yahrzeit?.takeIf { it.isNotBlank() }
                    if (yahrzeit != null) {
                        rows.add((if (he) "יום ההילולא" else "Yahrzeit") to yahrzeit)
                    } else if (kind != null) {
                        rows.add((if (he) "סוג" else "Kind") to kind)
                    }
                    place.directionsParking?.takeIf { it.isNotBlank() }?.let {
                        rows.add((if (he) "הוראות הגעה" else "Directions") to it)
                    }
                    place.address?.takeIf { it.isNotBlank() }?.let {
                        rows.add((if (he) "כתובת" else "Address") to it)
                    }
                }

                PlaceCategory.HACHNASAT_ORCHIM -> {
                    PlaceFormatter.hoTypeLabel(place.hoType, he)?.let {
                        rows.add((if (he) "מה מציעים" else "Offers") to it)
                    }
                    val howItWorks = place.description?.takeIf { it.isNotBlank() }
                        ?: place.notes?.takeIf { it.isNotBlank() }
                        ?: place.directionsParking?.takeIf { it.isNotBlank() }
                        ?: PlaceFormatter.formatHours(place.hoursOfOperation, he)?.replace("\n", " · ")
                    if (!howItWorks.isNullOrBlank()) {
                        rows.add((if (he) "פרטים" else "Details") to howItWorks)
                    }
                    place.address?.takeIf { it.isNotBlank() }?.let {
                        rows.add((if (he) "כתובת" else "Address") to it)
                    }
                    place.phone?.takeIf { it.isNotBlank() }?.let {
                        rows.add((if (he) "טלפון" else "Phone") to it)
                    }
                }

                null -> {
                    place.address?.takeIf { it.isNotBlank() }?.let {
                        rows.add((if (he) "כתובת" else "Address") to it)
                    }
                }
            }

            if (rows.isEmpty()) {
                rows.add(
                    (if (he) "כתובת" else "Address") to
                        (place.address?.takeIf { it.isNotBlank() } ?: if (he) "אין פרטים נוספים" else "Call ahead to confirm")
                )
            }
            return rows
        }
    }
}
