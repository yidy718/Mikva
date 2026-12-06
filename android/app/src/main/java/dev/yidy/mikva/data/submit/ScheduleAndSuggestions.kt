package dev.yidy.mikva.data.submit

import dev.yidy.mikva.data.hours.WeeklyHoursDraft
import dev.yidy.mikva.data.model.Minyan
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.UUID
import kotlin.math.abs

/**
 * Editable row in the minyan schedule editor, matching `MinyanDraft` in
 * `src/components/minyanim/MinyanEditor.tsx`.
 * `offsetMinutes` is always >= 0 here; `before` chooses negative vs positive offset in JSON.
 */
data class MinyanDraft(
    val id: String = UUID.randomUUID().toString(),
    val prayer: String = "shacharis",
    val days: Set<Int> = setOf(0, 1, 2, 3, 4),
    val timeType: String = "fixed", // "fixed" or "zman"
    val fixedTime: String = "07:00", // "HH:MM"
    val zman: String = "sunset",
    val offsetMinutes: Int = 0, // 0..180
    val before: Boolean = false,
    val notes: String = "",
)

enum class MinyanDraftProblem {
    NO_DAYS,
    INVALID_PRAYER,
    INVALID_FIXED_TIME,
    INVALID_ZMAN,
    INVALID_OFFSET,
}

enum class MinyanScheduleError {
    TOO_MANY_ROWS,
    INVALID_ROWS,
    NOTE_TOO_LONG,
}

/**
 * Validates and builds JSON payloads matching:
 * - `public.replace_minyanim(p_place uuid, p_schedule jsonb)`
 * - `public.minyan_suggestions` + `public.valid_minyan_schedule(schedule)`
 * (see `supabase/migrations/20261203020000_minyan_suggestions.sql` and `20261203030000_minyan_schedule_check.sql`).
 */
object MinyanScheduleBuilder {

    // Exact order & keys from `src/lib/minyanim.ts` (`PRAYERS`) and `valid_minyan_schedule`
    val PRAYERS: List<String> = listOf(
        "vasikin",
        "shacharis",
        "mincha",
        "mincha_maariv",
        "maariv",
        "kabbalas_shabbos",
    )

    // Exact keys from `MinyanEditor.tsx` (`ZMANIM`) and `valid_minyan_schedule`
    val ZMANIM: List<String> = listOf(
        "alos",
        "sunrise",
        "chatzos",
        "mincha_gedola",
        "plag",
        "sunset",
        "tzeis",
    )

    val DAY_PRESET_SUN_THU: Set<Int> = setOf(0, 1, 2, 3, 4)
    val DAY_PRESET_SUN_FRI: Set<Int> = setOf(0, 1, 2, 3, 4, 5)

    const val MAX_ROWS: Int = 60
    const val MAX_OFFSET_MINUTES: Int = 180
    const val MAX_NOTE_LENGTH: Int = 1000

    private val FIXED_TIME_REGEX = Regex("^([01][0-9]|2[0-3]):[0-5][0-9](:[0-5][0-9])?$")

    fun newDefaultDraft(): MinyanDraft = MinyanDraft(
        id = UUID.randomUUID().toString(),
        prayer = "shacharis",
        days = DAY_PRESET_SUN_THU,
        timeType = "fixed",
        fixedTime = "07:00",
        zman = "sunset",
        offsetMinutes = 0,
        before = false,
        notes = "",
    )

    fun toDrafts(rows: List<Minyan>): List<MinyanDraft> = rows.map { r ->
        MinyanDraft(
            id = r.id?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString(),
            prayer = r.prayer.takeIf { it in PRAYERS } ?: "shacharis",
            days = r.days.filter { it in 0..6 }.toSet(),
            timeType = if (r.timeType == "zman") "zman" else "fixed",
            fixedTime = r.fixedTime?.take(5).orEmpty().ifBlank { "07:00" },
            zman = r.zman?.takeIf { it in ZMANIM } ?: "sunset",
            offsetMinutes = abs(r.offsetMinutes).coerceAtMost(MAX_OFFSET_MINUTES),
            before = r.offsetMinutes < 0,
            notes = r.notes.orEmpty(),
        )
    }

    fun draftProblem(draft: MinyanDraft): MinyanDraftProblem? {
        if (draft.prayer !in PRAYERS) return MinyanDraftProblem.INVALID_PRAYER
        val validDays = draft.days.filter { it in 0..6 }
        if (validDays.isEmpty()) return MinyanDraftProblem.NO_DAYS
        return if (draft.timeType == "zman") {
            when {
                draft.zman !in ZMANIM -> MinyanDraftProblem.INVALID_ZMAN
                draft.offsetMinutes !in 0..MAX_OFFSET_MINUTES -> MinyanDraftProblem.INVALID_OFFSET
                else -> null
            }
        } else {
            if (!FIXED_TIME_REGEX.matches(draft.fixedTime.trim())) {
                MinyanDraftProblem.INVALID_FIXED_TIME
            } else {
                null
            }
        }
    }

    fun validate(drafts: List<MinyanDraft>, note: String? = null): MinyanScheduleError? {
        if (drafts.size > MAX_ROWS) return MinyanScheduleError.TOO_MANY_ROWS
        if (drafts.any { draftProblem(it) != null }) return MinyanScheduleError.INVALID_ROWS
        if (note != null && note.trim().length > MAX_NOTE_LENGTH) return MinyanScheduleError.NOTE_TOO_LONG
        return null
    }

    fun problemMessage(problem: MinyanDraftProblem, isHebrew: Boolean): String = when (problem) {
        MinyanDraftProblem.NO_DAYS ->
            if (isHebrew) "נא לבחור לפחות יום אחד" else "Pick at least one day"
        MinyanDraftProblem.INVALID_PRAYER ->
            if (isHebrew) "נא לבחור תפילה" else "Choose a prayer"
        MinyanDraftProblem.INVALID_FIXED_TIME ->
            if (isHebrew) "נא להזין שעה תקינה (HH:MM)" else "Enter a valid time (HH:MM)"
        MinyanDraftProblem.INVALID_ZMAN ->
            if (isHebrew) "נא לבחור זמן" else "Choose a zman"
        MinyanDraftProblem.INVALID_OFFSET ->
            if (isHebrew) "הפרש הדקות חייב להיות בין 0 ל-180" else "Offset must be between 0 and 180 minutes"
    }

    fun errorMessage(error: MinyanScheduleError, isHebrew: Boolean): String = when (error) {
        MinyanScheduleError.TOO_MANY_ROWS ->
            if (isHebrew) "ניתן להוסיף עד 60 שורות מניין" else "At most 60 minyan rows allowed"
        MinyanScheduleError.INVALID_ROWS ->
            if (isHebrew) "נא לתקן את השורות המסומנות בלוח המניינים" else "Please fix the highlighted minyan rows"
        MinyanScheduleError.NOTE_TOO_LONG ->
            if (isHebrew) "ההערה ארוכה מדי (עד 1000 תווים)" else "Note is too long (max 1000 characters)"
    }

    /**
     * Converts editable [drafts] into the exact JSON array accepted by both
     * `replace_minyanim(p_place, p_schedule)` and `minyan_suggestions.schedule`.
     */
    fun toScheduleJson(drafts: List<MinyanDraft>): JsonArray = JsonArray(
        drafts.map { d ->
            val isZman = d.timeType == "zman"
            val sortedDays = d.days.filter { it in 0..6 }.sorted()
            val signedOffset = if (isZman) {
                val clamped = d.offsetMinutes.coerceIn(0, MAX_OFFSET_MINUTES)
                if (d.before && clamped > 0) -clamped else clamped
            } else {
                0
            }
            val cleanNotes = d.notes.trim().ifBlank { null }
            buildJsonObject {
                put("prayer", d.prayer)
                put("days", JsonArray(sortedDays.map { JsonPrimitive(it) }))
                put("time_type", if (isZman) "zman" else "fixed")
                if (isZman) {
                    put("fixed_time", JsonNull)
                    put("zman", d.zman)
                } else {
                    put("fixed_time", d.fixedTime.trim())
                    put("zman", JsonNull)
                }
                put("offset_minutes", signedOffset)
                if (cleanNotes == null) put("notes", JsonNull) else put("notes", cleanNotes)
            }
        }
    )

    /** Request body for `POST /rest/v1/rpc/replace_minyanim`. */
    fun buildReplaceMinyanimBody(placeId: String, drafts: List<MinyanDraft>): JsonObject =
        buildJsonObject {
            put("p_place", placeId)
            put("p_schedule", toScheduleJson(drafts))
        }

    /** Request body for `POST /rest/v1/minyan_suggestions`. */
    fun buildMinyanSuggestionBody(
        placeId: String,
        drafts: List<MinyanDraft>,
        note: String? = null,
    ): JsonObject {
        val cleanNote = note?.trim()?.take(MAX_NOTE_LENGTH)?.ifBlank { null }
        return buildJsonObject {
            put("place_id", placeId)
            put("schedule", toScheduleJson(drafts))
            if (cleanNote == null) put("note", JsonNull) else put("note", cleanNote)
        }
    }
}

/**
 * Builds request bodies for `POST /rest/v1/corrections` when suggesting opening hours for an
 * existing place, matching `src/app/api/corrections/route.ts` and the `corrections` schema.
 */
object HoursSuggestionBuilder {

    const val FIELD_HOURS: String = "hours_of_operation"
    const val TYPE_MISSING: String = "missing_info"
    const val TYPE_OUTDATED: String = "outdated_info"
    const val DEFAULT_DESCRIPTION: String = "Hours from the Android app"

    fun hasExistingHours(currentHours: JsonElement?): Boolean = when (currentHours) {
        null, is JsonNull -> false
        is JsonObject -> currentHours.isNotEmpty()
        is JsonArray -> currentHours.isNotEmpty()
        is JsonPrimitive -> {
            val s = currentHours.content.trim()
            s.isNotEmpty() && !s.equals("null", ignoreCase = true)
        }
    }

    fun currentValueText(currentHours: JsonElement?): String? {
        if (!hasExistingHours(currentHours)) return null
        return currentHours.toString()
    }

    /**
     * Builds the exact `corrections` row payload:
     * `{ mikvah_id, type, field: "hours_of_operation", current_value, suggested_value, description, status: "pending" }`.
     */
    fun buildHoursCorrectionBody(
        placeId: String,
        currentHours: JsonElement?,
        newHours: WeeklyHoursDraft,
        note: String? = null,
    ): JsonObject {
        val hasOld = hasExistingHours(currentHours)
        val oldText = currentValueText(currentHours)
        val newText = newHours.toJsonObject().toString()
        val extra = note?.trim()?.ifBlank { null }
        val desc = if (extra != null) "$DEFAULT_DESCRIPTION — $extra" else DEFAULT_DESCRIPTION

        return buildJsonObject {
            put("mikvah_id", placeId)
            put("type", if (hasOld) TYPE_OUTDATED else TYPE_MISSING)
            put("field", FIELD_HOURS)
            if (oldText == null) put("current_value", JsonNull) else put("current_value", oldText)
            put("suggested_value", newText)
            put("description", desc)
            put("status", "pending")
        }
    }
}
