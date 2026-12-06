package dev.yidy.mikva.ui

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.yidy.mikva.data.PlaceDetails
import dev.yidy.mikva.data.format.PlaceFormatter
import dev.yidy.mikva.data.model.Hechsher
import dev.yidy.mikva.data.model.Minyan
import dev.yidy.mikva.data.model.Place
import dev.yidy.mikva.data.model.PlaceCategory
import dev.yidy.mikva.data.zmanim.MinyanScheduleCalculator

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PlaceDetailScreen(
    initialPlace: Place,
    details: PlaceDetails?,
    loading: Boolean,
    hechshers: Map<String, Hechsher>,
    isFavorite: Boolean,
    isHebrew: Boolean,
    onBack: () -> Unit,
    onToggleFavorite: (Place) -> Unit,
    onPlanShabbat: ((Place) -> Unit)? = null,
) {
    val context = LocalContext.current
    val place = details?.place ?: initialPlace
    val resolvedHechshers = details?.hechshers?.takeIf { it.isNotEmpty() } ?: hechshers
    val minyanim = details?.minyanim ?: emptyList()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = place.displayName(isHebrew).ifBlank {
                            place.placeCategory?.let { PlaceFormatter.categoryLabel(it, isHebrew) } ?: ""
                        },
                        maxLines = 1,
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
                    if (ExternalActions.supportsShare) {
                        IconButton(onClick = { ExternalActions.sharePlace(context, place, isHebrew) }) {
                            Icon(
                                imageVector = Icons.Filled.Share,
                                contentDescription = if (isHebrew) "שיתוף" else "Share",
                            )
                        }
                    }
                    IconButton(onClick = { onToggleFavorite(place) }) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                            contentDescription = if (isHebrew) "מועדפים" else "Favorite",
                            tint = if (isFavorite) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (loading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            // Photos strip / external_photo with credit (full flavor only; no-op in kosher)
            FlavorUi.PlaceDetailPhotos(place = place, isHebrew = isHebrew)

            // Header summary
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = place.displayName(isHebrew),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                place.secondaryName(isHebrew)?.let { alt ->
                    Text(
                        text = alt,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    place.placeCategory?.let { cat ->
                        AssistChip(
                            onClick = {},
                            label = { Text(PlaceFormatter.categoryLabel(cat, isHebrew)) },
                        )
                    }
                    PlaceFormatter.formatDistance(place.distanceM, isHebrew)?.let { dist ->
                        Text(
                            text = dist,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    if (details?.fromCache == true) {
                        Text(
                            text = if (isHebrew) "(שמור במכשיר)" else "(Offline cache)",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Primary actions: Google Maps, Waze, Call, (and Website only in full flavor)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(onClick = { ExternalActions.openGoogleMaps(context, place, isHebrew) }) {
                    Icon(Icons.Filled.Navigation, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isHebrew) "Google Maps" else "Google Maps")
                }
                FilledTonalButton(onClick = { ExternalActions.openWaze(context, place, isHebrew) }) {
                    Icon(Icons.Filled.Directions, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Waze")
                }
                place.phone?.trim()?.takeIf { it.isNotEmpty() }?.let { phone ->
                    FilledTonalButton(onClick = { ExternalActions.dialPhone(context, phone, isHebrew) }) {
                        Icon(Icons.Filled.Call, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isHebrew) "התקשרות" else "Call")
                    }
                }
                val website = place.website?.trim()?.takeIf { it.isNotEmpty() }
                if (website != null && ExternalActions.allowsWebsiteLinks) {
                    OutlinedButton(onClick = { ExternalActions.openWebsite(context, website, isHebrew) }) {
                        Icon(Icons.Filled.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isHebrew) "אתר" else "Website")
                    }
                }
                if (ExternalActions.supportsShare) {
                    OutlinedButton(onClick = { ExternalActions.sharePlace(context, place, isHebrew) }) {
                        Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isHebrew) "שתף" else "Share")
                    }
                }
                if (onPlanShabbat != null) {
                    FlavorUi.PlaceDetailShabbatAction(
                        place = place,
                        isHebrew = isHebrew,
                        onPlanShabbat = { onPlanShabbat(place) },
                    )
                }
            }

            // Category-specific primary details
            when (place.placeCategory) {
                PlaceCategory.MIKVAH -> MikvahDetailsSection(place, isHebrew)
                PlaceCategory.SHUL -> ShulDetailsSection(place, minyanim, loading, isHebrew)
                PlaceCategory.FOOD -> FoodDetailsSection(place, resolvedHechshers, isHebrew)
                PlaceCategory.KEVER -> KeverDetailsSection(place, isHebrew)
                PlaceCategory.HACHNASAT_ORCHIM -> OrchimDetailsSection(place, isHebrew)
                null -> Unit
            }

            // Local community groups near this place (full flavor only; no-op in kosher)
            FlavorUi.PlaceDetailCommunityLinks(place = place, isHebrew = isHebrew)

            // General info card: Address, Phone, Hours (if not already shown), Directions, Website text
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    place.address?.takeIf { it.isNotBlank() }?.let { addr ->
                        DetailField(
                            label = if (isHebrew) "כתובת" else "Address",
                            value = addr,
                        )
                    }
                    place.phone?.takeIf { it.isNotBlank() }?.let { phone ->
                        DetailField(
                            label = if (isHebrew) "טלפון" else "Phone",
                            value = phone,
                        )
                    }
                    PlaceFormatter.formatHours(place.hoursOfOperation, isHebrew)?.let { hours ->
                        DetailField(
                            label = if (isHebrew) "שעות פעילות" else "Hours of Operation",
                            value = hours,
                        )
                    }
                    place.directionsParking?.takeIf { it.isNotBlank() }?.let { dir ->
                        DetailField(
                            label = if (isHebrew) "הוראות הגעה וחניה" else "Directions & Parking",
                            value = dir,
                        )
                    }
                    place.priceInfo?.takeIf { it.isNotBlank() }?.let { price ->
                        DetailField(
                            label = if (isHebrew) "מחיר" else "Price",
                            value = price,
                        )
                    }
                    place.accessibilityInfo?.takeIf { it.isNotBlank() }?.let { acc ->
                        DetailField(
                            label = if (isHebrew) "נגישות" else "Accessibility",
                            value = acc,
                        )
                    }
                    place.description?.takeIf { it.isNotBlank() }?.let { desc ->
                        DetailField(
                            label = if (isHebrew) "פרטים" else "Details",
                            value = desc,
                        )
                    }
                    place.notes?.takeIf { it.isNotBlank() }?.let { notes ->
                        DetailField(
                            label = if (isHebrew) "הערות" else "Notes",
                            value = notes,
                        )
                    }
                    // In kosher flavor, show URL as plain text at most (never a clickable link)
                    place.website?.trim()?.takeIf { it.isNotEmpty() }?.let { url ->
                        DetailField(
                            label = if (isHebrew) "אתר" else "Website",
                            value = url,
                        )
                    }
                }
            }

            Text(
                text = if (isHebrew) {
                    "מידע קהילתי: שעות ופרטים עשויים להשתנות, מומלץ להתקשר מראש."
                } else {
                    "Community-sourced data: hours and details change, so call ahead."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 4.dp),
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun MikvahDetailsSection(place: Place, he: Boolean) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = if (he) "למי המקווה מיועד" else "Who it's for",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Text(
                text = PlaceFormatter.mikvahTypeLabel(place.mikvahType, he),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

@Composable
private fun ShulDetailsSection(
    place: Place,
    minyanim: List<Minyan>,
    loading: Boolean,
    he: Boolean,
) {
    val todayUpcoming = remember(minyanim, place.latitude, place.longitude) {
        MinyanScheduleCalculator.todayMinyanim(
            minyanim = minyanim,
            lat = place.latitude,
            lng = place.longitude,
            upcomingOnly = true,
        )
    }
    val nextMinyan = remember(minyanim, place.latitude, place.longitude) {
        MinyanScheduleCalculator.nextMinyan(
            minyanim = minyanim,
            lat = place.latitude,
            lng = place.longitude,
        )
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PlaceFormatter.nusachLabel(place.nusach, he)?.let { nusach ->
                DetailField(label = if (he) "נוסח" else "Nusach", value = nusach)
            }
            if (place.mensMikvah == true) {
                val whenStr = place.mensMikvahWhen.orEmpty()
                    .joinToString(", ") { PlaceFormatter.mensMikvahWhenLabel(it, he) }
                val value = buildString {
                    append(if (he) "יש מקווה גברים" else "Has a men's mikvah")
                    if (whenStr.isNotBlank()) append(" ($whenStr)")
                    if (!place.mensMikvahNotes.isNullOrBlank()) append("\n${place.mensMikvahNotes}")
                }
                DetailField(label = if (he) "מקווה גברים" else "Men's mikvah", value = value)
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
            Text(
                text = if (he) "המניינים הבאים היום" else "Next minyanim today",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )

            when {
                loading && minyanim.isEmpty() -> {
                    Text(if (he) "טוען זמני מניינים..." else "Loading minyan times...")
                }
                todayUpcoming.isNotEmpty() -> {
                    for (rm in todayUpcoming) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = PlaceFormatter.prayerLabel(rm.minyan.prayer, he) +
                                    (rm.minyan.notes?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = rm.formattedTime(he),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
                nextMinyan != null -> {
                    val dayText = when (nextMinyan.dayOffset) {
                        0 -> if (he) "היום" else "Today"
                        1 -> if (he) "מחר" else "Tomorrow"
                        else -> PlaceFormatter.dayShortLabel(
                            MinyanScheduleCalculator.toMikvaWeekday(nextMinyan.dateTime.dayOfWeek),
                            he,
                        )
                    }
                    Text(
                        text = (if (he) "המניין הבא: " else "Next minyan: ") +
                            "${PlaceFormatter.prayerLabel(nextMinyan.minyan.prayer, he)} · $dayText ${nextMinyan.formattedTime(he)}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                else -> {
                    Text(
                        text = if (he) "אין עדיין זמני מניינים" else "No minyan times listed yet",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }

    if (minyanim.isNotEmpty()) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = if (he) "לוח מניינים מלא" else "Full minyan schedule",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                for (m in minyanim) {
                    val rule = PlaceFormatter.formatMinyanRule(m, he)
                    val days = PlaceFormatter.formatDays(m.days, he)
                    val notes = m.notes?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""
                    Text(
                        text = "${PlaceFormatter.prayerLabel(m.prayer, he)}: $rule ($days)$notes",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                if (minyanim.any { it.timeType == "zman" }) {
                    Text(
                        text = if (he) {
                            "זמנים לפי זמן היום מחושבים בקירוב למיקום בית הכנסת - בדקו בלוח המקומי."
                        } else {
                            "Zman-based times are approximate for this location — check the local luach."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun FoodDetailsSection(
    place: Place,
    hechshers: Map<String, Hechsher>,
    he: Boolean,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PlaceFormatter.formatHechshers(place, hechshers, he)?.let { hech ->
                DetailField(label = if (he) "הכשר" else "Hechsher", value = hech)
            }
            val typeSummary = buildList {
                PlaceFormatter.meatDairyLabel(place.meatDairy, he)?.let { add(it) }
                place.foodTypes.orEmpty().forEach { add(PlaceFormatter.foodTypeLabel(it, he)) }
            }.joinToString(" · ")
            if (typeSummary.isNotBlank()) {
                DetailField(label = if (he) "סוג המקום" else "Type", value = typeSummary)
            }
            val tags = place.kosherTags.orEmpty().map { PlaceFormatter.kosherTagLabel(it, he) }
            if (tags.isNotEmpty()) {
                DetailField(label = if (he) "פרטי כשרות" else "Kosher details", value = tags.joinToString(" · "))
            }
            place.shabbatMeals?.takeIf { it.isNotBlank() }?.let { meals ->
                DetailField(label = if (he) "סעודות שבת" else "Shabbos meals", value = meals)
            }
        }
    }
}

@Composable
private fun KeverDetailsSection(place: Place, he: Boolean) {
    val kind = PlaceFormatter.keverTypeLabel(place.keverType, he)
    val yahrzeit = place.yahrzeit?.takeIf { it.isNotBlank() }
    if (kind == null && yahrzeit == null) return

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            kind?.let { DetailField(label = if (he) "סוג" else "Kind", value = it) }
            yahrzeit?.let { DetailField(label = if (he) "יום ההילולא" else "Yahrzeit", value = it) }
        }
    }
}

@Composable
private fun OrchimDetailsSection(place: Place, he: Boolean) {
    val offers = PlaceFormatter.hoTypeLabel(place.hoType, he) ?: return
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            DetailField(label = if (he) "מה מציעים" else "Offers", value = offers)
        }
    }
}

@Composable
private fun DetailField(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
        )
    }
}
