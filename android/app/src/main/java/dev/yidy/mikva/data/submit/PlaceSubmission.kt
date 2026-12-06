package dev.yidy.mikva.data.submit

import dev.yidy.mikva.data.hours.HoursValidationError
import dev.yidy.mikva.data.hours.WeeklyHoursDraft
import dev.yidy.mikva.data.model.Place
import dev.yidy.mikva.data.model.PlaceCategory
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Serializable
data class GeocodeResult(
    val label: String,
    val lat: Double,
    val lng: Double,
)

@Serializable
data class GeocodeResponse(
    val results: List<GeocodeResult> = emptyList(),
)

@Serializable
data class SubmittedPlace(
    val id: String,
    val category: String,
    @SerialName("name_en") val nameEn: String = "",
    @SerialName("name_he") val nameHe: String? = null,
    val address: String? = null,
    val status: String = "pending",
    @SerialName("created_at") val createdAt: String? = null,
) {
    val isApproved: Boolean
        get() = status == "approved"

    val placeCategory: PlaceCategory?
        get() = PlaceCategory.fromApi(category)

    fun displayName(preferHebrew: Boolean): String = if (preferHebrew) {
        nameHe?.takeIf { it.isNotBlank() } ?: nameEn.takeIf { it.isNotBlank() } ?: ""
    } else {
        nameEn.takeIf { it.isNotBlank() } ?: nameHe?.takeIf { it.isNotBlank() } ?: ""
    }

    fun toStubPlace(): Place = Place(
        id = id,
        category = category,
        nameEn = nameEn,
        nameHe = nameHe,
        address = address,
    )
}

enum class PlaceValidationError {
    NAME_TOO_SHORT,
    ADDRESS_REQUIRED,
    LOCATION_REQUIRED,
    MIKVAH_TYPE_REQUIRED,
    HOURS_INCOMPLETE,
    HOURS_INVALID_TIME,
    MINYAN_INVALID,
    MINYAN_TOO_MANY,
}

data class PlaceSubmissionDraft(
    val category: PlaceCategory = PlaceCategory.MIKVAH,
    val nameEn: String = "",
    val nameHe: String = "",
    val address: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val phone: String = "",
    val website: String = "",
    // Opening hours (all kinds except kever)
    val hours: WeeklyHoursDraft = WeeklyHoursDraft(),
    // Mikvah
    val mikvahType: String = "separate_hours",
    val priceInfo: String = "",
    // Food
    val foodType: String = "restaurant",
    val meatDairy: String? = null,
    val kosherTags: Set<String> = emptySet(),
    val hechsherIds: Set<String> = emptySet(),
    val hechsherOther: String = "",
    // Shul
    val nusach: String? = null,
    val minyanim: List<MinyanDraft> = emptyList(),
    // Kever
    val keverType: String? = null,
    val yahrzeit: String = "",
    // Hachnasat Orchim
    val hoType: String? = null,
    // Mikvah / Kever / Hachnasat Orchim
    val directionsParking: String = "",
    val accessibilityInfo: String = "",
)

/**
 * Ports the website's form validation and per-kind insert payload rules
 * (`src/app/(main)/submit/page.tsx` and `src/lib/validations/mikvah.ts`).
 */
object PlaceInsertBuilder {

    val MIKVAH_TYPES = listOf("men_only", "women_only", "separate_hours", "family", "unknown")

    // Matches website submit form: FOOD_KINDS.filter(k => k !== 'kosher_section')
    val FOOD_SUBMIT_KINDS = listOf(
        "restaurant",
        "takeout",
        "pizza",
        "cafe",
        "deli",
        "bakery",
        "butcher",
        "grocery",
        "caterer",
    )

    val MEAT_DAIRY_OPTIONS = listOf("meat", "dairy", "pareve", "fish", "mixed")

    val KOSHER_TAGS = listOf(
        "cholov_yisroel",
        "pas_yisroel",
        "glatt",
        "yoshon",
        "bishul_yisroel",
    )

    const val KOSHER_SECTION_TAG = "kosher_section"

    val NUSACHS = listOf("ashkenaz", "sefard", "edot_hamizrach", "chabad", "other")

    val KEVER_TYPES = listOf("ohel", "grave", "cemetery")

    val HO_TYPES = listOf("meals", "lodging", "both")

    fun validate(draft: PlaceSubmissionDraft): List<PlaceValidationError> {
        val errors = mutableListOf<PlaceValidationError>()
        if (draft.nameEn.trim().length < 2) {
            errors.add(PlaceValidationError.NAME_TOO_SHORT)
        }
        if (draft.address.trim().length < 5) {
            errors.add(PlaceValidationError.ADDRESS_REQUIRED)
        }
        val lat = draft.latitude
        val lng = draft.longitude
        if (lat == null || lng == null || lat !in -90.0..90.0 || lng !in -180.0..180.0 || lat.isNaN() || lng.isNaN()) {
            errors.add(PlaceValidationError.LOCATION_REQUIRED)
        }
        if (draft.category == PlaceCategory.MIKVAH && draft.mikvahType !in MIKVAH_TYPES) {
            errors.add(PlaceValidationError.MIKVAH_TYPE_REQUIRED)
        }
        if (draft.category != PlaceCategory.KEVER) {
            when (draft.hours.validate()) {
                HoursValidationError.INCOMPLETE_DAY -> errors.add(PlaceValidationError.HOURS_INCOMPLETE)
                HoursValidationError.INVALID_TIME_FORMAT -> errors.add(PlaceValidationError.HOURS_INVALID_TIME)
                null -> Unit
            }
        }
        if (draft.category == PlaceCategory.SHUL && draft.minyanim.isNotEmpty()) {
            when (MinyanScheduleBuilder.validate(draft.minyanim)) {
                MinyanScheduleError.TOO_MANY_ROWS -> errors.add(PlaceValidationError.MINYAN_TOO_MANY)
                MinyanScheduleError.INVALID_ROWS -> errors.add(PlaceValidationError.MINYAN_INVALID)
                MinyanScheduleError.NOTE_TOO_LONG, null -> Unit
            }
        }
        return errors
    }

    fun validationMessage(error: PlaceValidationError, isHebrew: Boolean): String = when (error) {
        PlaceValidationError.NAME_TOO_SHORT ->
            if (isHebrew) "שם באנגלית חייב להכיל לפחות 2 תווים" else "English name must be at least 2 characters"
        PlaceValidationError.ADDRESS_REQUIRED ->
            if (isHebrew) "נא להזין כתובת מלאה (לפחות 5 תווים)" else "Address is required (at least 5 characters)"
        PlaceValidationError.LOCATION_REQUIRED ->
            if (isHebrew) "נא לבחור מיקום (לפי GPS או מהרשימה)" else "Choose a location (GPS or from address suggestions)"
        PlaceValidationError.MIKVAH_TYPE_REQUIRED ->
            if (isHebrew) "נא לבחור סוג מקווה" else "Choose the mikvah type"
        PlaceValidationError.HOURS_INCOMPLETE ->
            if (isHebrew) "נא למלא גם שעת פתיחה וגם שעת סגירה לכל יום פתוח" else "Enter both open and close times for each open day"
        PlaceValidationError.HOURS_INVALID_TIME ->
            if (isHebrew) "נא להזין שעות פתיחה תקינות (HH:MM)" else "Enter valid opening hours (HH:MM)"
        PlaceValidationError.MINYAN_INVALID ->
            if (isHebrew) "נא לתקן את השורות המסומנות בזמני המניינים" else "Please fix the highlighted minyan rows"
        PlaceValidationError.MINYAN_TOO_MANY ->
            if (isHebrew) "ניתן להוסיף עד 60 שורות מניין" else "At most 60 minyan rows allowed"
    }

    /**
     * Builds the exact JSON body for `POST /rest/v1/places`.
     * - Includes ONLY the fields the website sends for [draft.category].
     * - Omits `website` when [allowWebsite] is false (kosher flavor).
     * - Omits `photos` when [allowPhotos] is false (kosher flavor).
     * - Always enforces `status = "pending"` and `submitted_by = userId`.
     */
    fun buildJson(
        draft: PlaceSubmissionDraft,
        userId: String,
        photoUrls: List<String> = emptyList(),
        allowWebsite: Boolean,
        allowPhotos: Boolean,
    ): JsonObject {
        val lat = requireNotNull(draft.latitude) { "Latitude is required" }
        val lng = requireNotNull(draft.longitude) { "Longitude is required" }

        return buildJsonObject {
            // Common fields
            put("category", draft.category.apiValue)
            put("name_en", draft.nameEn.trim())
            putNullableString("name_he", draft.nameHe.trim().ifBlank { null })
            put("address", draft.address.trim())
            put("latitude", lat)
            put("longitude", lng)
            putNullableString("phone", draft.phone.trim().ifBlank { null })
            if (allowWebsite) {
                putNullableString("website", draft.website.trim().ifBlank { null })
            }
            if (allowPhotos) {
                put(
                    "photos",
                    JsonArray(
                        photoUrls
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                            .take(5)
                            .map { JsonPrimitive(it) }
                    )
                )
            }
            put("submitted_by", userId)
            put("status", "pending")
            if (draft.category != PlaceCategory.KEVER && draft.hours.hasAnyHours()) {
                put("hours_of_operation", draft.hours.toJsonObject())
            }

            // Kind-specific fields matching `typeFields` in submit/page.tsx
            when (draft.category) {
                PlaceCategory.MIKVAH -> {
                    put("mikvah_type", draft.mikvahType)
                    putNullableString("price_info", draft.priceInfo.trim().ifBlank { null })
                    putNullableString("directions_parking", draft.directionsParking.trim().ifBlank { null })
                    putNullableString("accessibility_info", draft.accessibilityInfo.trim().ifBlank { null })
                }

                PlaceCategory.FOOD -> {
                    put("mikvah_type", JsonNull)
                    val chosenFoodType = draft.foodType.takeIf { it in FOOD_SUBMIT_KINDS } ?: "restaurant"
                    put("food_types", JsonArray(listOf(JsonPrimitive(chosenFoodType))))
                    putNullableString("meat_dairy", draft.meatDairy?.takeIf { it in MEAT_DAIRY_OPTIONS })
                    val allowedTags = (KOSHER_TAGS + KOSHER_SECTION_TAG).filter { it in draft.kosherTags }
                    put("kosher_tags", JsonArray(allowedTags.map { JsonPrimitive(it) }))
                    put("hechsher_ids", JsonArray(draft.hechsherIds.sorted().map { JsonPrimitive(it) }))
                    putNullableString("hechsher_other", draft.hechsherOther.trim().ifBlank { null })
                }

                PlaceCategory.SHUL -> {
                    put("mikvah_type", JsonNull)
                    putNullableString("nusach", draft.nusach?.takeIf { it in NUSACHS })
                }

                PlaceCategory.KEVER -> {
                    put("mikvah_type", JsonNull)
                    putNullableString("kever_type", draft.keverType?.takeIf { it in KEVER_TYPES })
                    putNullableString("yahrzeit", draft.yahrzeit.trim().ifBlank { null })
                    putNullableString("directions_parking", draft.directionsParking.trim().ifBlank { null })
                    putNullableString("accessibility_info", draft.accessibilityInfo.trim().ifBlank { null })
                }

                PlaceCategory.HACHNASAT_ORCHIM -> {
                    put("mikvah_type", JsonNull)
                    putNullableString("ho_type", draft.hoType?.takeIf { it in HO_TYPES })
                    putNullableString("directions_parking", draft.directionsParking.trim().ifBlank { null })
                    putNullableString("accessibility_info", draft.accessibilityInfo.trim().ifBlank { null })
                }
            }
        }
    }

    private fun kotlinx.serialization.json.JsonObjectBuilder.putNullableString(key: String, value: String?) {
        if (value == null) put(key, JsonNull) else put(key, value)
    }
}
