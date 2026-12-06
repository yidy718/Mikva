package dev.yidy.mikva.ui

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Hotel
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.yidy.mikva.data.format.PlaceFormatter
import dev.yidy.mikva.data.model.Hechsher
import dev.yidy.mikva.data.model.Place
import dev.yidy.mikva.data.model.PlaceCategory
import dev.yidy.mikva.data.submit.GeocodeResult
import dev.yidy.mikva.data.submit.PlaceInsertBuilder
import dev.yidy.mikva.data.submit.PlaceSubmissionDraft
import java.util.Locale

data class AddPlaceUiState(
    val draft: PlaceSubmissionDraft = PlaceSubmissionDraft(),
    val photoUris: List<String> = emptyList(),
    val geocodeLoading: Boolean = false,
    val geocodeResults: List<GeocodeResult> = emptyList(),
    val gpsLoading: Boolean = false,
    val duplicateCandidates: List<Place> = emptyList(),
    val submitting: Boolean = false,
    val submittingStep: String? = null,
    val errorMessage: String? = null,
    val submittedSuccessfully: Boolean = false,
    val postSubmitNotice: String? = null,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddPlaceScreen(
    uiState: AddPlaceUiState,
    hechshers: Map<String, Hechsher>,
    isHebrew: Boolean,
    onBack: () -> Unit,
    onDraftChange: (PlaceSubmissionDraft) -> Unit,
    onAddressInputChange: (String) -> Unit,
    onSelectGeocodeResult: (GeocodeResult) -> Unit,
    onUseMyLocation: () -> Unit,
    onPickMapPin: (Double, Double) -> Unit,
    onPhotoUrisChange: (List<String>) -> Unit,
    onSubmit: () -> Unit,
    onDismissDuplicates: () -> Unit,
    onConfirmSubmitDespiteDuplicates: () -> Unit,
) {
    val draft = uiState.draft

    if (uiState.duplicateCandidates.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = onDismissDuplicates,
            title = {
                Text(if (isHebrew) "האם מדובר באחד מהמקומות האלה?" else "Is it one of these?")
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (isHebrew) {
                            "מצאנו מקומות דומים במרחק של עד 100 מטר:"
                        } else {
                            "We found similar places within 100 m:"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    for (dup in uiState.duplicateCandidates.take(5)) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "• ${dup.displayName(isHebrew).ifBlank { dup.address ?: dup.id }}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            dup.address?.takeIf { it.isNotBlank() }?.let { addr ->
                                Text(
                                    text = addr,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = onConfirmSubmitDespiteDuplicates) {
                    Text(if (isHebrew) "המשך בכל זאת" else "Continue anyway")
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissDuplicates) {
                    Text(if (isHebrew) "ביטול" else "Cancel")
                }
            },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (isHebrew) "הוספת מקום" else "Add a place",
                        fontWeight = FontWeight.Bold,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack, enabled = !uiState.submitting) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = if (isHebrew) "חזרה" else "Back",
                        )
                    }
                },
            )
        }
    ) { innerPadding ->
        if (uiState.submittedSuccessfully) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(56.dp),
                        )
                        Text(
                            text = if (isHebrew) {
                                "תודה! מנהל יבדוק את המקום לפני שיופיע במפה."
                            } else {
                                "Thanks! An admin will check it before it shows on the map."
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        uiState.postSubmitNotice?.takeIf { it.isNotBlank() }?.let { notice ->
                            Text(
                                text = notice,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Button(
                            onClick = onBack,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (isHebrew) "סיום" else "Done")
                        }
                    }
                }
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // 1. Place kind selector
            SectionHeader(if (isHebrew) "איזה מקום מוסיפים?" else "What kind of place?")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (cat in PlaceCategory.entries) {
                    FilterChip(
                        selected = draft.category == cat,
                        onClick = { onDraftChange(draft.copy(category = cat)) },
                        enabled = !uiState.submitting,
                        label = { Text(PlaceFormatter.categoryLabel(cat, isHebrew)) },
                        leadingIcon = {
                            Icon(
                                imageVector = submitCategoryIcon(cat),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                    )
                }
            }

            HorizontalDivider()

            // 2. Common details
            SectionHeader(if (isHebrew) "פרטים בסיסיים" else "Basic details")

            OutlinedTextField(
                value = draft.nameEn,
                onValueChange = { onDraftChange(draft.copy(nameEn = it)) },
                label = { Text(if (isHebrew) "שם באנגלית *" else "Name (English) *") },
                singleLine = true,
                enabled = !uiState.submitting,
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = draft.nameHe,
                onValueChange = { onDraftChange(draft.copy(nameHe = it)) },
                label = { Text(if (isHebrew) "שם בעברית (אופציונלי)" else "Name (Hebrew, optional)") },
                singleLine = true,
                enabled = !uiState.submitting,
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = draft.phone,
                onValueChange = { onDraftChange(draft.copy(phone = it)) },
                label = { Text(if (isHebrew) "טלפון (אופציונלי)" else "Phone (optional)") },
                singleLine = true,
                enabled = !uiState.submitting,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                modifier = Modifier.fillMaxWidth(),
            )

            if (FlavorUi.allowsWebsiteField) {
                OutlinedTextField(
                    value = draft.website,
                    onValueChange = { onDraftChange(draft.copy(website = it)) },
                    label = { Text(if (isHebrew) "אתר אינטרנט (אופציונלי)" else "Website (optional)") },
                    placeholder = { Text("https://") },
                    singleLine = true,
                    enabled = !uiState.submitting,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            HorizontalDivider()

            // 3. Location & Address
            SectionHeader(if (isHebrew) "כתובת ומיקום *" else "Address & location *")

            FilledTonalButton(
                onClick = onUseMyLocation,
                enabled = !uiState.gpsLoading && !uiState.submitting,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (uiState.gpsLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Filled.MyLocation, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(8.dp))
                Text(if (isHebrew) "השתמש במיקום שלי" else "Use my location")
            }

            OutlinedTextField(
                value = draft.address,
                onValueChange = onAddressInputChange,
                label = { Text(if (isHebrew) "כתובת *" else "Address *") },
                placeholder = {
                    Text(
                        if (isHebrew) "הקלידו כתובת ובחרו מהרשימה" else "Type an address and pick a match"
                    )
                },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (uiState.geocodeLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    }
                },
                enabled = !uiState.submitting,
                modifier = Modifier.fillMaxWidth(),
            )

            if (uiState.geocodeResults.isNotEmpty()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    Column {
                        uiState.geocodeResults.forEachIndexed { index, result ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectGeocodeResult(result) }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.LocationOn,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = result.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (index < uiState.geocodeResults.lastIndex) {
                                HorizontalDivider()
                            }
                        }
                    }
                }
            }

            val lat = draft.latitude
            val lng = draft.longitude
            if (lat != null && lng != null) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = if (isHebrew) {
                                "המיקום נקבע (${String.format(Locale.US, "%.5f, %.5f", lat, lng)})"
                            } else {
                                "Location pinned (${String.format(Locale.US, "%.5f, %.5f", lat, lng)})"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
                FlavorUi.AddPlaceMapPinSection(
                    latitude = lat,
                    longitude = lng,
                    onPickPin = onPickMapPin,
                    isHebrew = isHebrew,
                )
            } else {
                Text(
                    text = if (isHebrew) {
                        "כדי לשלוח, השתמשו ב-GPS או בחרו הצעה מהרשימה."
                    } else {
                        "Use GPS or pick a suggestion above to set coordinates."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            HorizontalDivider()

            // 4. Per-kind fields (strictly ONLY the fields for draft.category)
            when (draft.category) {
                PlaceCategory.MIKVAH -> MikvahSpecificFields(
                    draft = draft,
                    enabled = !uiState.submitting,
                    isHebrew = isHebrew,
                    onDraftChange = onDraftChange,
                )

                PlaceCategory.FOOD -> FoodSpecificFields(
                    draft = draft,
                    hechshers = hechshers,
                    enabled = !uiState.submitting,
                    isHebrew = isHebrew,
                    onDraftChange = onDraftChange,
                )

                PlaceCategory.SHUL -> ShulSpecificFields(
                    draft = draft,
                    enabled = !uiState.submitting,
                    isHebrew = isHebrew,
                    onDraftChange = onDraftChange,
                )

                PlaceCategory.KEVER -> KeverSpecificFields(
                    draft = draft,
                    enabled = !uiState.submitting,
                    isHebrew = isHebrew,
                    onDraftChange = onDraftChange,
                )

                PlaceCategory.HACHNASAT_ORCHIM -> HachnasatOrchimSpecificFields(
                    draft = draft,
                    enabled = !uiState.submitting,
                    isHebrew = isHebrew,
                    onDraftChange = onDraftChange,
                )
            }

            // 4b. Opening hours (all kinds except kever)
            if (draft.category != PlaceCategory.KEVER) {
                HorizontalDivider()
                SectionHeader(if (isHebrew) "שעות פתיחה (אופציונלי)" else "Opening hours (optional)")
                HoursEditor(
                    value = draft.hours,
                    enabled = !uiState.submitting,
                    isHebrew = isHebrew,
                    onChange = { onDraftChange(draft.copy(hours = it)) },
                )
            }

            // 4c. Minyan times (shul only)
            if (draft.category == PlaceCategory.SHUL) {
                HorizontalDivider()
                SectionHeader(if (isHebrew) "זמני מניינים (אופציונלי)" else "Minyan times (optional)")
                MinyanEditor(
                    value = draft.minyanim,
                    enabled = !uiState.submitting,
                    isHebrew = isHebrew,
                    onChange = { onDraftChange(draft.copy(minyanim = it)) },
                )
            }

            // 5. Photos (FULL flavor ONLY; complete no-op in kosher)
            if (FlavorUi.allowsPhotoUpload) {
                HorizontalDivider()
                FlavorUi.AddPlacePhotosSection(
                    photoUris = uiState.photoUris,
                    onPhotoUrisChange = onPhotoUrisChange,
                    isHebrew = isHebrew,
                )
            }

            if (!uiState.errorMessage.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = uiState.errorMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }

            Button(
                onClick = onSubmit,
                enabled = !uiState.submitting,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (uiState.submitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(uiState.submittingStep ?: if (isHebrew) "שולח..." else "Submitting...")
                } else {
                    Text(if (isHebrew) "שליחת מקום" else "Submit place")
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MikvahSpecificFields(
    draft: PlaceSubmissionDraft,
    enabled: Boolean,
    isHebrew: Boolean,
    onDraftChange: (PlaceSubmissionDraft) -> Unit,
) {
    SectionHeader(if (isHebrew) "פרטי מקווה" else "Mikvah details")

    Text(
        text = if (isHebrew) "סוג מקווה *" else "Mikvah type *",
        style = MaterialTheme.typography.labelLarge,
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (type in PlaceInsertBuilder.MIKVAH_TYPES) {
            FilterChip(
                selected = draft.mikvahType == type,
                onClick = { onDraftChange(draft.copy(mikvahType = type)) },
                enabled = enabled,
                label = { Text(PlaceFormatter.mikvahTypeLabel(type, isHebrew)) },
            )
        }
    }

    OutlinedTextField(
        value = draft.priceInfo,
        onValueChange = { onDraftChange(draft.copy(priceInfo = it)) },
        label = { Text(if (isHebrew) "מחיר / דמי כניסה" else "Price / fee info") },
        singleLine = true,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
    )

    DirectionsAndAccessibilityFields(
        directionsParking = draft.directionsParking,
        accessibilityInfo = draft.accessibilityInfo,
        enabled = enabled,
        isHebrew = isHebrew,
        onDirectionsChange = { onDraftChange(draft.copy(directionsParking = it)) },
        onAccessibilityChange = { onDraftChange(draft.copy(accessibilityInfo = it)) },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FoodSpecificFields(
    draft: PlaceSubmissionDraft,
    hechshers: Map<String, Hechsher>,
    enabled: Boolean,
    isHebrew: Boolean,
    onDraftChange: (PlaceSubmissionDraft) -> Unit,
) {
    SectionHeader(if (isHebrew) "פרטי אוכל כשר" else "Kosher food details")

    Text(
        text = if (isHebrew) "סוג העסק" else "Food type",
        style = MaterialTheme.typography.labelLarge,
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (kind in PlaceInsertBuilder.FOOD_SUBMIT_KINDS) {
            FilterChip(
                selected = draft.foodType == kind,
                onClick = { onDraftChange(draft.copy(foodType = kind)) },
                enabled = enabled,
                label = { Text(PlaceFormatter.foodTypeLabel(kind, isHebrew)) },
            )
        }
    }

    Text(
        text = if (isHebrew) "בשרי / חלבי / פרווה" else "Meat / Dairy / Pareve",
        style = MaterialTheme.typography.labelLarge,
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        FilterChip(
            selected = draft.meatDairy == null,
            onClick = { onDraftChange(draft.copy(meatDairy = null)) },
            enabled = enabled,
            label = { Text(if (isHebrew) "לא בטוח" else "Not sure") },
        )
        for (option in PlaceInsertBuilder.MEAT_DAIRY_OPTIONS) {
            FilterChip(
                selected = draft.meatDairy == option,
                onClick = { onDraftChange(draft.copy(meatDairy = option)) },
                enabled = enabled,
                label = { Text(PlaceFormatter.meatDairyLabel(option, isHebrew) ?: option) },
            )
        }
    }

    // Hechsher picker from the app's loaded hechshers list
    Text(
        text = if (isHebrew) "הכשר" else "Hechsher / certification",
        style = MaterialTheme.typography.labelLarge,
    )

    if (draft.hechsherIds.isNotEmpty()) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            for (id in draft.hechsherIds) {
                val label = hechshers[id]?.displayLabel() ?: id
                InputChip(
                    selected = true,
                    onClick = { onDraftChange(draft.copy(hechsherIds = draft.hechsherIds - id)) },
                    enabled = enabled,
                    label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    trailingIcon = {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = if (isHebrew) "הסר" else "Remove",
                            modifier = Modifier.size(16.dp),
                        )
                    },
                )
            }
        }
    }

    var hechsherFilter by remember { mutableStateOf("") }
    val allHechshers = remember(hechshers) {
        hechshers.values.sortedBy { it.displayLabel().lowercase() }
    }
    val matchingHechshers = remember(allHechshers, hechsherFilter) {
        val q = hechsherFilter.trim().lowercase()
        val list = if (q.isEmpty()) {
            allHechshers.take(8)
        } else {
            allHechshers.filter {
                it.name.lowercase().contains(q) || (it.shortName?.lowercase()?.contains(q) == true)
            }.take(12)
        }
        list
    }

    if (allHechshers.isNotEmpty()) {
        OutlinedTextField(
            value = hechsherFilter,
            onValueChange = { hechsherFilter = it },
            label = { Text(if (isHebrew) "חיפוש הכשר (OU, בד״ץ...)" else "Search hechshers (OU, OK, Badatz...)") },
            singleLine = true,
            enabled = enabled,
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            modifier = Modifier.fillMaxWidth(),
        )
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Column {
                if (matchingHechshers.isEmpty()) {
                    Text(
                        text = if (isHebrew) "לא נמצאו הכשרים תואמים" else "No matching hechshers",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp),
                    )
                } else {
                    matchingHechshers.forEachIndexed { idx, h ->
                        val checked = h.id in draft.hechsherIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = enabled) {
                                    val next = if (checked) draft.hechsherIds - h.id else draft.hechsherIds + h.id
                                    onDraftChange(draft.copy(hechsherIds = next))
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { isChecked ->
                                    val next = if (isChecked) draft.hechsherIds + h.id else draft.hechsherIds - h.id
                                    onDraftChange(draft.copy(hechsherIds = next))
                                },
                                enabled = enabled,
                            )
                            Text(
                                text = h.displayLabel(),
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (idx < matchingHechshers.lastIndex) {
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }

    OutlinedTextField(
        value = draft.hechsherOther,
        onValueChange = { onDraftChange(draft.copy(hechsherOther = it)) },
        label = { Text(if (isHebrew) "הכשר אחר (אם לא ברשימה)" else "Other hechsher (if not listed)") },
        singleLine = true,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
    )

    // Kosher tags
    Text(
        text = if (isHebrew) "פרטי כשרות" else "Kosher details",
        style = MaterialTheme.typography.labelLarge,
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (tag in PlaceInsertBuilder.KOSHER_TAGS) {
            val selected = tag in draft.kosherTags
            FilterChip(
                selected = selected,
                onClick = {
                    val next = if (selected) draft.kosherTags - tag else draft.kosherTags + tag
                    onDraftChange(draft.copy(kosherTags = next))
                },
                enabled = enabled,
                label = { Text(PlaceFormatter.kosherTagLabel(tag, isHebrew)) },
            )
        }
    }

    val kosherSectionSelected = PlaceInsertBuilder.KOSHER_SECTION_TAG in draft.kosherTags
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) {
                val next = if (kosherSectionSelected) {
                    draft.kosherTags - PlaceInsertBuilder.KOSHER_SECTION_TAG
                } else {
                    draft.kosherTags + PlaceInsertBuilder.KOSHER_SECTION_TAG
                }
                onDraftChange(draft.copy(kosherTags = next))
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            checked = kosherSectionSelected,
            onCheckedChange = { checked ->
                val next = if (checked) {
                    draft.kosherTags + PlaceInsertBuilder.KOSHER_SECTION_TAG
                } else {
                    draft.kosherTags - PlaceInsertBuilder.KOSHER_SECTION_TAG
                }
                onDraftChange(draft.copy(kosherTags = next))
            },
            enabled = enabled,
        )
        Text(
            text = if (isHebrew) {
                "מחלקה כשרה בלבד (לא חנות כשרה מלאה)"
            } else {
                "Kosher section only (not a fully kosher store)"
            },
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShulSpecificFields(
    draft: PlaceSubmissionDraft,
    enabled: Boolean,
    isHebrew: Boolean,
    onDraftChange: (PlaceSubmissionDraft) -> Unit,
) {
    SectionHeader(if (isHebrew) "פרטי בית כנסת" else "Shul details")

    Text(
        text = if (isHebrew) "נוסח" else "Nusach",
        style = MaterialTheme.typography.labelLarge,
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        FilterChip(
            selected = draft.nusach == null,
            onClick = { onDraftChange(draft.copy(nusach = null)) },
            enabled = enabled,
            label = { Text(if (isHebrew) "לא ידוע" else "Not specified") },
        )
        for (n in PlaceInsertBuilder.NUSACHS) {
            FilterChip(
                selected = draft.nusach == n,
                onClick = { onDraftChange(draft.copy(nusach = n)) },
                enabled = enabled,
                label = { Text(PlaceFormatter.nusachLabel(n, isHebrew) ?: n) },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KeverSpecificFields(
    draft: PlaceSubmissionDraft,
    enabled: Boolean,
    isHebrew: Boolean,
    onDraftChange: (PlaceSubmissionDraft) -> Unit,
) {
    SectionHeader(if (isHebrew) "פרטי קבר / בית עלמין" else "Kever details")

    Text(
        text = if (isHebrew) "סוג המקום" else "Type",
        style = MaterialTheme.typography.labelLarge,
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        FilterChip(
            selected = draft.keverType == null,
            onClick = { onDraftChange(draft.copy(keverType = null)) },
            enabled = enabled,
            label = { Text(if (isHebrew) "לא צוין" else "Not specified") },
        )
        for (kt in PlaceInsertBuilder.KEVER_TYPES) {
            FilterChip(
                selected = draft.keverType == kt,
                onClick = { onDraftChange(draft.copy(keverType = kt)) },
                enabled = enabled,
                label = { Text(PlaceFormatter.keverTypeLabel(kt, isHebrew) ?: kt) },
            )
        }
    }

    OutlinedTextField(
        value = draft.yahrzeit,
        onValueChange = { onDraftChange(draft.copy(yahrzeit = it)) },
        label = { Text(if (isHebrew) "יום הילולא (אופציונלי)" else "Yahrzeit (optional)") },
        placeholder = { Text(if (isHebrew) "לדוגמה: כ״א אדר" else "e.g. 21 Adar") },
        singleLine = true,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
    )

    DirectionsAndAccessibilityFields(
        directionsParking = draft.directionsParking,
        accessibilityInfo = draft.accessibilityInfo,
        enabled = enabled,
        isHebrew = isHebrew,
        onDirectionsChange = { onDraftChange(draft.copy(directionsParking = it)) },
        onAccessibilityChange = { onDraftChange(draft.copy(accessibilityInfo = it)) },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HachnasatOrchimSpecificFields(
    draft: PlaceSubmissionDraft,
    enabled: Boolean,
    isHebrew: Boolean,
    onDraftChange: (PlaceSubmissionDraft) -> Unit,
) {
    SectionHeader(if (isHebrew) "פרטי הכנסת אורחים" else "Hachnasat Orchim details")

    Text(
        text = if (isHebrew) "מה מציע המקום" else "What is offered",
        style = MaterialTheme.typography.labelLarge,
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        FilterChip(
            selected = draft.hoType == null,
            onClick = { onDraftChange(draft.copy(hoType = null)) },
            enabled = enabled,
            label = { Text(if (isHebrew) "לא צוין" else "Not specified") },
        )
        for (ht in PlaceInsertBuilder.HO_TYPES) {
            FilterChip(
                selected = draft.hoType == ht,
                onClick = { onDraftChange(draft.copy(hoType = ht)) },
                enabled = enabled,
                label = { Text(PlaceFormatter.hoTypeLabel(ht, isHebrew) ?: ht) },
            )
        }
    }

    DirectionsAndAccessibilityFields(
        directionsParking = draft.directionsParking,
        accessibilityInfo = draft.accessibilityInfo,
        enabled = enabled,
        isHebrew = isHebrew,
        onDirectionsChange = { onDraftChange(draft.copy(directionsParking = it)) },
        onAccessibilityChange = { onDraftChange(draft.copy(accessibilityInfo = it)) },
    )
}

@Composable
private fun DirectionsAndAccessibilityFields(
    directionsParking: String,
    accessibilityInfo: String,
    enabled: Boolean,
    isHebrew: Boolean,
    onDirectionsChange: (String) -> Unit,
    onAccessibilityChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = directionsParking,
        onValueChange = onDirectionsChange,
        label = { Text(if (isHebrew) "הוראות הגעה וחניה" else "Directions & parking") },
        minLines = 2,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
    )

    OutlinedTextField(
        value = accessibilityInfo,
        onValueChange = onAccessibilityChange,
        label = { Text(if (isHebrew) "נגישות" else "Accessibility info") },
        minLines = 2,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
    )
}

private fun submitCategoryIcon(category: PlaceCategory): ImageVector = when (category) {
    PlaceCategory.MIKVAH -> Icons.Filled.WaterDrop
    PlaceCategory.SHUL -> Icons.Filled.AccountBalance
    PlaceCategory.FOOD -> Icons.Filled.Restaurant
    PlaceCategory.KEVER -> Icons.Filled.LocationOn
    PlaceCategory.HACHNASAT_ORCHIM -> Icons.Filled.Hotel
}
