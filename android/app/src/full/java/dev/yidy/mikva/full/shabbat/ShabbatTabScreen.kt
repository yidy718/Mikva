package dev.yidy.mikva.full.shabbat

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Hotel
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ShoppingBasket
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.yidy.mikva.MikvaApplication
import dev.yidy.mikva.data.format.PlaceFormatter
import dev.yidy.mikva.data.model.Minyan
import dev.yidy.mikva.data.model.Place
import dev.yidy.mikva.data.model.PlaceCategory
import dev.yidy.mikva.full.data.FullSupabaseApi
import dev.yidy.mikva.full.ui.CommunityLinksSection
import dev.yidy.mikva.ui.ExternalActions
import dev.yidy.mikva.ui.MikvaUiState
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.time.ZoneId
import java.util.Locale

private data class ShabbatPoint(
    val lat: Double,
    val lng: Double,
    val label: String? = null,
)

private data class PickableCandidate(
    val id: String,
    val title: String,
    val subtitle: String?,
    val lat: Double,
    val lng: Double,
)

/**
 * Full-flavor Shabbat Planner screen ported from `src/app/(main)/shabbat/page.tsx` + `WalkFromPicker.tsx`.
 */
@Composable
fun ShabbatTabScreen(
    state: MikvaUiState,
    onRequestLocationPermission: () -> Unit,
    onOpenPlace: (Place) -> Unit,
    onClearTargetPlace: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as MikvaApplication
    val scope = rememberCoroutineScope()
    val he = state.isHebrew

    var activePoint by remember {
        mutableStateOf<ShabbatPoint?>(
            state.shabbatTargetPlace?.let {
                ShabbatPoint(it.latitude, it.longitude, it.displayName(he))
            } ?: state.coordinates?.let {
                ShabbatPoint(it.latitude, it.longitude, null)
            }
        )
    }

    // React when user taps "Shabbat around here" from a place detail screen
    LaunchedEffect(state.shabbatTargetPlace) {
        val target = state.shabbatTargetPlace ?: return@LaunchedEffect
        activePoint = ShabbatPoint(target.latitude, target.longitude, target.displayName(he))
        onClearTargetPlace()
    }

    // Automatically adopt GPS once it arrives if no point has been chosen yet
    LaunchedEffect(state.coordinates) {
        if (activePoint == null && state.coordinates != null) {
            activePoint = ShabbatPoint(state.coordinates.latitude, state.coordinates.longitude, null)
        }
    }

    var areaName by remember { mutableStateOf<String?>(null) }
    var streetAddress by remember { mutableStateOf<String?>(null) }
    var timesLoading by remember { mutableStateOf(false) }
    var timesError by remember { mutableStateOf(false) }
    var shabbatTimes by remember { mutableStateOf<ShabbatTimes?>(null) }

    var placesLoading by remember { mutableStateOf(false) }
    var nearPlaces by remember { mutableStateOf<List<Place>>(emptyList()) }
    var mikvahs by remember { mutableStateOf<List<Place>>(emptyList()) }
    var minyanimByShul by remember { mutableStateOf<Map<String, List<Minyan>>>(emptyMap()) }
    var hotels by remember { mutableStateOf<List<NearbyHotel>>(emptyList()) }
    var hotelsLoading by remember { mutableStateOf(false) }
    var showAllHotels by remember { mutableStateOf(false) }

    // Search box state for choosing a hotel, address, or Mikva place as the walk-from point
    var searchQuery by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var searchResults by remember { mutableStateOf<List<PickableCandidate>>(emptyList()) }

    val pointKey = activePoint?.let {
        String.format(Locale.US, "%.5f,%.5f", it.lat, it.lng)
    }

    // Load all Shabbat planner data whenever the active walk-from point changes
    LaunchedEffect(pointKey) {
        val pt = activePoint ?: return@LaunchedEffect
        timesLoading = true
        timesError = false
        placesLoading = true
        hotelsLoading = true
        showAllHotels = false

        coroutineScope {
            val geoDeferred = async {
                runCatching { MapboxSearchApi.shared().reverseGeocode(pt.lat, pt.lng) }.getOrNull()
            }
            val timesDeferred = async {
                runCatching { HebcalApi.shared().fetchShabbatTimes(pt.lat, pt.lng) }
            }
            val nearDeferred = async {
                runCatching {
                    FullSupabaseApi.shared().nearbyPlaces(pt.lat, pt.lng, radiusMeters = 5_000, category = null)
                }.getOrDefault(emptyList())
            }
            val mikvahsDeferred = async {
                runCatching {
                    FullSupabaseApi.shared().nearbyPlaces(
                        pt.lat,
                        pt.lng,
                        radiusMeters = 15_000,
                        category = PlaceCategory.MIKVAH,
                    ).take(3)
                }.getOrDefault(emptyList())
            }
            val hotelsDeferred = async {
                runCatching { MapboxSearchApi.shared().hotelsNear(pt.lat, pt.lng, radiusMeters = 2_000) }
                    .getOrDefault(emptyList())
            }

            val geo = geoDeferred.await()
            areaName = geo?.areaName
            streetAddress = geo?.streetAddress

            val tResult = timesDeferred.await()
            shabbatTimes = tResult.getOrNull()
            timesError = tResult.isFailure || shabbatTimes?.candles == null
            timesLoading = false

            val near = nearDeferred.await()
            nearPlaces = near
            mikvahs = mikvahsDeferred.await()
            placesLoading = false

            val shulIds = ShabbatPlannerLogic.buildShabbatLists(near).shuls.map { it.id }
            minyanimByShul = if (shulIds.isNotEmpty()) {
                runCatching { FullSupabaseApi.shared().getMinyanimForPlaces(shulIds) }
                    .getOrDefault(emptyList())
                    .groupBy { it.placeId.orEmpty() }
            } else {
                emptyMap()
            }

            hotels = hotelsDeferred.await()
            hotelsLoading = false
        }
    }

    val lists = remember(nearPlaces) { ShabbatPlannerLogic.buildShabbatLists(nearPlaces) }
    val rankedHotels = remember(hotels, lists.allShuls) {
        ShabbatPlannerLogic.sortHotelsByNearestShul(hotels, lists.allShuls)
    }

    fun runPointSearch() {
        val q = searchQuery.trim()
        if (q.length < 2) return
        scope.launch {
            searching = true
            val combined = coroutineScope {
                val mapboxDeferred = async {
                    MapboxSearchApi.shared().searchAddress(
                        query = q,
                        proximityLat = activePoint?.lat,
                        proximityLng = activePoint?.lng,
                        limit = 5,
                    )
                }
                val placesDeferred = async {
                    runCatching { app.api.searchPlaces(query = q, limit = 5) }.getOrDefault(emptyList())
                }
                val mapboxItems = mapboxDeferred.await().map { g ->
                    PickableCandidate(
                        id = "mb:${g.id}",
                        title = g.name,
                        subtitle = null,
                        lat = g.lat,
                        lng = g.lng,
                    )
                }
                val placeItems = placesDeferred.await().map { p ->
                    PickableCandidate(
                        id = "pl:${p.id}",
                        title = p.displayName(he).ifBlank { p.address.orEmpty() },
                        subtitle = p.address,
                        lat = p.latitude,
                        lng = p.longitude,
                    )
                }
                placeItems + mapboxItems
            }
            searchResults = combined
            searching = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Title & Parsha
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val title = when {
                !areaName.isNullOrBlank() -> if (he) "שבת ב$areaName" else "Shabbat in $areaName"
                else -> if (he) "שבת באזור" else "Shabbat around here"
            }
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            shabbatTimes?.parsha?.let { parsha ->
                Text(
                    text = if (he) parsha.he else parsha.en,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Walk-from picker card (always available so user can pick a city/hotel even without GPS)
        WalkFromCard(
            activePoint = activePoint,
            streetAddress = streetAddress,
            rankedHotels = rankedHotels,
            hotelsLoading = hotelsLoading,
            showAllHotels = showAllHotels,
            onShowAllHotels = { showAllHotels = true },
            searchQuery = searchQuery,
            onSearchQueryChange = { searchQuery = it },
            searching = searching,
            searchResults = searchResults,
            onSubmitSearch = ::runPointSearch,
            onPickCandidate = { cand ->
                searchQuery = ""
                searchResults = emptyList()
                activePoint = ShabbatPoint(cand.lat, cand.lng, cand.title)
            },
            onPickHotel = { h ->
                activePoint = ShabbatPoint(h.lat, h.lng, h.name)
            },
            onUseMyLocation = {
                val coords = state.coordinates
                if (coords != null) {
                    activePoint = ShabbatPoint(coords.latitude, coords.longitude, null)
                } else {
                    onRequestLocationPermission()
                }
            },
            isHebrew = he,
        )

        val pt = activePoint
        if (pt == null) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = if (he) {
                            "בחרו מיקום, מלון או כתובת למעלה, או אפשרו גישה למיקום."
                        } else {
                            "Search a city, hotel, or address above, or enable location to plan Shabbat."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(onClick = onRequestLocationPermission) {
                        Icon(Icons.Filled.MyLocation, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (he) "המיקום שלי" else "Use my location")
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            return
        }

        // Candle lighting & Havdalah Card
        ShabbatTimesCard(
            times = shabbatTimes,
            loading = timesLoading,
            failed = timesError,
            isHebrew = he,
            onOpenHebcal = { ExternalActions.openWebsite(context, "https://www.hebcal.com/", he) },
        )

        // Local community groups near this point
        CommunityLinksSection(lat = pt.lat, lng = pt.lng, isHebrew = he)

        if (placesLoading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        // Shuls nearby (with Friday-night & Shabbat-morning minyanim)
        ShabbatSectionCard(
            icon = Icons.Filled.AccountBalance,
            title = if (he) "בתי כנסת בקרבת מקום" else "Shuls nearby",
        ) {
            if (lists.shuls.isEmpty() && !placesLoading) {
                Text(
                    text = if (he) "אין במפה שלנו בתי כנסת במרחק הליכה." else "No shuls on our map within walking distance.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                lists.shuls.forEachIndexed { idx, shul ->
                    if (idx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    val rows = minyanimByShul[shul.id].orEmpty()
                    val fri = ShabbatPlannerLogic.fridayNightMinyanim(rows)
                    val sat = ShabbatPlannerLogic.shabbatMorningMinyanim(rows)
                    ShabbatPlaceRow(place = shul, isHebrew = he, onClick = { onOpenPlace(shul) }) {
                        PlaceFormatter.nusachLabel(shul.nusach, he)?.let { nusach ->
                            Text(
                                text = nusach,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (fri.isNotEmpty() || sat.isNotEmpty()) {
                            if (fri.isNotEmpty()) {
                                Text(
                                    text = (if (he) "ליל שבת: " else "Friday night: ") +
                                        ShabbatPlannerLogic.formatMinyanSummaryLine(fri, he),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                            if (sat.isNotEmpty()) {
                                Text(
                                    text = (if (he) "שבת בבוקר: " else "Shabbat morning: ") +
                                        ShabbatPlannerLogic.formatMinyanSummaryLine(sat, he),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        } else {
                            Text(
                                text = if (he) "עדיין אין זמני מניין" else "No minyan times listed yet",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        // Shabbat Meals Card (places with shabbat_meals + Chabad detection)
        ShabbatSectionCard(
            icon = Icons.Filled.Restaurant,
            title = if (he) "סעודות שבת" else "Shabbat meals",
        ) {
            if (lists.withMeals.isEmpty() && lists.chabad.isEmpty() && !placesLoading) {
                Text(
                    text = if (he) "עדיין לא ידוע לנו על סעודות שבת באזור." else "We don't know of Shabbat meals near here yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(
                    text = if (he) {
                        "הזמינו מראש: ברוב המקומות צריך להירשם עד חמישי או שישי בבוקר."
                    } else {
                        "Book ahead: most need registration by Thursday or Friday morning."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
                val combinedCount = lists.withMeals.size
                lists.withMeals.forEachIndexed { idx, p ->
                    if (idx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    ShabbatPlaceRow(place = p, isHebrew = he, onClick = { onOpenPlace(p) }) {
                        Text(
                            text = p.shabbatMeals.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                lists.chabad.forEachIndexed { idx, p ->
                    if (combinedCount > 0 || idx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    ShabbatPlaceRow(place = p, isHebrew = he, onClick = { onOpenPlace(p) }) {
                        Text(
                            text = if (he) {
                                "בית חב\"ד: ברובם יש סעודות שבת. צרו קשר לפני שישי."
                            } else {
                                "Chabad house: most host Shabbat meals. Contact them before Friday."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        p.phone?.trim()?.takeIf { it.isNotEmpty() }?.let { phone ->
                            Row(
                                modifier = Modifier
                                    .padding(top = 4.dp)
                                    .clickable { ExternalActions.dialPhone(context, phone, he) },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Call,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = phone,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Friday Shopping Card (bakery, grocery, butcher, deli, takeout, caterer within 3km)
        ShabbatSectionCard(
            icon = Icons.Filled.ShoppingBasket,
            title = if (he) "קניות לשבת" else "Friday shopping",
        ) {
            if (lists.shopping.isEmpty() && !placesLoading) {
                Text(
                    text = if (he) {
                        "אין במפה שלנו מאפיות, מכולות או קצביות כשרות באזור."
                    } else {
                        "No kosher bakeries, groceries or butchers on our map near here."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                lists.shopping.forEachIndexed { idx, p ->
                    if (idx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    val fh = remember(p.hoursOfOperation) { ShabbatPlannerLogic.fridayHours(p.hoursOfOperation) }
                    val kinds = p.foodTypes.orEmpty()
                        .filter { it in ShabbatPlannerLogic.SHOP_KINDS }
                        .joinToString(", ") { PlaceFormatter.foodTypeLabel(it, he) }
                    ShabbatPlaceRow(place = p, isHebrew = he, onClick = { onOpenPlace(p) }) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (kinds.isNotBlank()) {
                                Text(
                                    text = "$kinds ·",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            when {
                                fh == "closed" -> Text(
                                    text = if (he) "סגור בשישי" else "Closed Friday",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFB45309),
                                    fontWeight = FontWeight.Medium,
                                )
                                !fh.isNullOrBlank() -> Text(
                                    text = if (he) "שישי $fh" else "Friday $fh",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                else -> Text(
                                    text = if (he) "שעות שישי לא ידועות" else "Friday hours not listed",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Mikvahs Nearby Card (up to 3 within 15km)
        ShabbatSectionCard(
            icon = Icons.Filled.WaterDrop,
            title = if (he) "מקוואות בקרבת מקום" else "Mikvahs nearby",
        ) {
            if (mikvahs.isEmpty() && !placesLoading) {
                Text(
                    text = if (he) "אין במפה שלנו מקוואות ברדיוס 15 ק\"מ." else "No mikvahs on our map within 15 km.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                mikvahs.forEachIndexed { idx, m ->
                    if (idx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    ShabbatPlaceRow(place = m, isHebrew = he, onClick = { onOpenPlace(m) }) {
                        Text(
                            text = PlaceFormatter.mikvahTypeLabel(m.mikvahType, he),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun ShabbatTimesCard(
    times: ShabbatTimes?,
    loading: Boolean,
    failed: Boolean,
    isHebrew: Boolean,
    onOpenHebcal: () -> Unit,
) {
    val viewerTz = remember { ZoneId.systemDefault().id }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when {
                loading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(64.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
                    }
                }
                failed || times?.candles == null -> {
                    Text(
                        text = if (isHebrew) {
                            "לא הצלחנו לטעון את הזמנים לשבוע זה. בדקו בלוח מקומי."
                        } else {
                            "Could not load this week's times. Check a local calendar."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                else -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.LocalFireDepartment,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                                Text(
                                    text = if (isHebrew) "הדלקת נרות" else "Candle lighting",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                            Text(
                                text = ShabbatPlannerLogic.formatIsoTime(times.candles, times.tzId, isHebrew),
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            Text(
                                text = ShabbatPlannerLogic.formatIsoDay(times.candles, times.tzId, isHebrew),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                            )
                        }

                        if (times.havdalah != null) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.NightsStay,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    )
                                    Text(
                                        text = if (isHebrew) "הבדלה" else "Havdalah",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    )
                                }
                                Text(
                                    text = ShabbatPlannerLogic.formatIsoTime(times.havdalah, times.tzId, isHebrew),
                                    style = MaterialTheme.typography.headlineMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                                Text(
                                    text = ShabbatPlannerLogic.formatIsoDay(times.havdalah, times.tzId, isHebrew),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                                )
                            }
                        }
                    }

                    if (!times.tzId.isNullOrBlank() && times.tzId != viewerTz) {
                        Text(
                            text = (if (isHebrew) "שעון מקומי" else "Local time") + " (${times.tzId})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                        )
                    }

                    if (times.holidays.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            for (h in times.holidays) {
                                val day = ShabbatPlannerLogic.formatIsoDay(h.date, times.tzId, isHebrew)
                                val timeSuffix = if (h.date.length > 10) {
                                    ", ${ShabbatPlannerLogic.formatIsoTime(h.date, times.tzId, isHebrew)}"
                                } else ""
                                Text(
                                    text = "${if (isHebrew) h.he else h.en} · $day$timeSuffix",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        }
                    }

                    Text(
                        text = if (isHebrew) {
                            "הדלקת נרות 18 דקות לפני השקיעה (בירושלים רבים מדליקים 40). הבדלה בצאת שלושה כוכבים. נהגו כמנהג המקום."
                        } else {
                            "Candle lighting 18 minutes before sunset (in Jerusalem many light 40). Havdalah when three stars are out. Follow your local custom."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                    )
                    Text(
                        text = if (isHebrew) "זמנים: Hebcal.com (CC BY 4.0)" else "Times: Hebcal.com (CC BY 4.0)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        textDecoration = TextDecoration.Underline,
                        modifier = Modifier.clickable(onClick = onOpenHebcal),
                    )
                }
            }
        }
    }
}

@Composable
private fun WalkFromCard(
    activePoint: ShabbatPoint?,
    streetAddress: String?,
    rankedHotels: List<HotelWithShulWalk>,
    hotelsLoading: Boolean,
    showAllHotels: Boolean,
    onShowAllHotels: () -> Unit,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    searching: Boolean,
    searchResults: List<PickableCandidate>,
    onSubmitSearch: () -> Unit,
    onPickCandidate: (PickableCandidate) -> Unit,
    onPickHotel: (NearbyHotel) -> Unit,
    onUseMyLocation: () -> Unit,
    isHebrew: Boolean,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = if (isHebrew) "זמני הליכה מ-" else "Walking times from",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (activePoint != null) {
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.LocationOn,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp),
                    )
                    Column {
                        Text(
                            text = activePoint.label
                                ?: streetAddress
                                ?: String.format(Locale.US, "%.4f, %.4f", activePoint.lat, activePoint.lng),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (activePoint.label != null && !streetAddress.isNullOrBlank()) {
                            Text(
                                text = streetAddress,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // Search hotel, address, or Mikva place
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    label = {
                        Text(
                            if (isHebrew) "איפה אתם גרים? מלון, כתובת או מקום"
                            else "Where are you staying? Hotel, address, or place"
                        )
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSubmitSearch() }),
                )
                IconButton(onClick = onSubmitSearch, enabled = !searching) {
                    if (searching) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Filled.Search, contentDescription = if (isHebrew) "חיפוש" else "Search")
                    }
                }
            }

            if (searchResults.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    searchResults.forEachIndexed { idx, cand ->
                        if (idx > 0) HorizontalDivider()
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPickCandidate(cand) }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                        ) {
                            Text(
                                text = cand.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            cand.subtitle?.takeIf { it.isNotBlank() }?.let { sub ->
                                Text(
                                    text = sub,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            // Nearby hotels sorted by walk to nearest shul (exact match to WalkFromPicker.tsx)
            if (hotelsLoading || rankedHotels.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Hotel,
                            contentDescription = null,
                            tint = Color(0xFF7C3AED),
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = if (isHebrew) "גרים במלון? בחרו אותו" else "Staying at a hotel? Pick it",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    if (hotelsLoading) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    } else {
                        val shown = if (showAllHotels) rankedHotels else rankedHotels.take(5)
                        shown.forEachIndexed { idx, item ->
                            if (idx > 0) HorizontalDivider()
                            val isSelected = item.hotel.name == activePoint?.label
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onPickHotel(item.hotel) }
                                    .padding(vertical = 7.dp, horizontal = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = item.hotel.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(8.dp))
                                val walkText = if (item.shulMinutes != null && item.shulMinutes <= ShabbatPlannerLogic.WALKABLE_MIN) {
                                    if (isHebrew) "בית כנסת ${item.shulMinutes} דק׳" else "shul ${item.shulMinutes} min"
                                } else {
                                    if (isHebrew) "אין בית כנסת בהליכה" else "no shul in walking distance"
                                }
                                Text(
                                    text = walkText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (!showAllHotels && rankedHotels.size > 5) {
                            val remaining = rankedHotels.size - 5
                            TextButton(onClick = onShowAllHotels) {
                                Text(if (isHebrew) "עוד $remaining מלונות" else "$remaining more hotels")
                            }
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = onUseMyLocation,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Filled.MyLocation, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (isHebrew) "המיקום שלי" else "Use my location")
            }
        }
    }
}

@Composable
private fun ShabbatSectionCard(
    icon: ImageVector,
    title: String,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
            content()
        }
    }
}

@Composable
private fun ShabbatPlaceRow(
    place: Place,
    isHebrew: Boolean,
    onClick: () -> Unit,
    extraContent: @Composable () -> Unit = {},
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = place.displayName(isHebrew).ifBlank { place.address ?: place.id },
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            ShabbatPlannerLogic.formatAway(place.distanceM, isHebrew)?.let { away ->
                Spacer(Modifier.width(8.dp))
                Text(
                    text = away,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium,
                )
            }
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
        extraContent()
    }
}
