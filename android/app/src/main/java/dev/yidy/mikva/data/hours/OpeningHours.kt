package dev.yidy.mikva.data.hours

import dev.yidy.mikva.data.zmanim.MinyanScheduleCalculator
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZonedDateTime
import java.util.Locale

/**
 * Days of the week matching the website's `hours_of_operation` JSON keys (`sunday`..`saturday`),
 * Mikva DB day indices (`0 = Sunday .. 6 = Shabbos`), and OSM day abbreviations (`Su`..`Sa`).
 */
enum class Weekday(
    val dbKey: String,
    val dayIndex: Int,
    val osmCode: String,
    val javaDayOfWeek: DayOfWeek,
) {
    SUNDAY("sunday", 0, "Su", DayOfWeek.SUNDAY),
    MONDAY("monday", 1, "Mo", DayOfWeek.MONDAY),
    TUESDAY("tuesday", 2, "Tu", DayOfWeek.TUESDAY),
    WEDNESDAY("wednesday", 3, "We", DayOfWeek.WEDNESDAY),
    THURSDAY("thursday", 4, "Th", DayOfWeek.THURSDAY),
    FRIDAY("friday", 5, "Fr", DayOfWeek.FRIDAY),
    SATURDAY("saturday", 6, "Sa", DayOfWeek.SATURDAY);

    fun shortLabel(he: Boolean): String = when (this) {
        SUNDAY -> if (he) "ראשון" else "Sun"
        MONDAY -> if (he) "שני" else "Mon"
        TUESDAY -> if (he) "שלישי" else "Tue"
        WEDNESDAY -> if (he) "רביעי" else "Wed"
        THURSDAY -> if (he) "חמישי" else "Thu"
        FRIDAY -> if (he) "שישי" else "Fri"
        SATURDAY -> if (he) "שבת" else "Sat"
    }

    fun fullLabel(he: Boolean): String = when (this) {
        SUNDAY -> if (he) "יום ראשון" else "Sunday"
        MONDAY -> if (he) "יום שני" else "Monday"
        TUESDAY -> if (he) "יום שלישי" else "Tuesday"
        WEDNESDAY -> if (he) "יום רביעי" else "Wednesday"
        THURSDAY -> if (he) "יום חמישי" else "Thursday"
        FRIDAY -> if (he) "יום שישי" else "Friday"
        SATURDAY -> if (he) "שבת" else "Saturday"
    }

    fun previous(): Weekday = entries[(ordinal + 6) % 7]

    companion object {
        val WEEKDAYS_SUN_THU: List<Weekday> = listOf(SUNDAY, MONDAY, TUESDAY, WEDNESDAY, THURSDAY)

        fun fromJava(dayOfWeek: DayOfWeek): Weekday =
            entries.first { it.javaDayOfWeek == dayOfWeek }

        fun fromKey(raw: String): Weekday? = when (raw.trim().lowercase(Locale.US)) {
            "sunday", "sun", "su" -> SUNDAY
            "monday", "mon", "mo" -> MONDAY
            "tuesday", "tue", "tu" -> TUESDAY
            "wednesday", "wed", "we" -> WEDNESDAY
            "thursday", "thu", "th" -> THURSDAY
            "friday", "fri", "fr" -> FRIDAY
            "saturday", "sat", "sa", "shabbat", "shabbos" -> SATURDAY
            else -> null
        }

        fun fromOsmToken(raw: String): Weekday? {
            val cleaned = raw.trim().lowercase(Locale.US)
            return when {
                cleaned == "su" || cleaned == "sun" || cleaned == "sunday" -> SUNDAY
                cleaned == "mo" || cleaned == "mon" || cleaned == "monday" -> MONDAY
                cleaned == "tu" || cleaned == "tue" || cleaned == "tuesday" -> TUESDAY
                cleaned == "we" || cleaned == "wed" || cleaned == "wednesday" -> WEDNESDAY
                cleaned == "th" || cleaned == "thu" || cleaned == "thursday" -> THURSDAY
                cleaned == "fr" || cleaned == "fri" || cleaned == "friday" -> FRIDAY
                cleaned == "sa" || cleaned == "sat" || cleaned == "saturday" -> SATURDAY
                else -> null
            }
        }
    }
}

/**
 * Editable state for one weekday in the opening-hours form.
 * `open` and `close` are 24-hour `HH:MM` strings (blank when unset).
 */
data class DayHoursDraft(
    val open: String = "",
    val close: String = "",
    val closed: Boolean = false,
) {
    val isEmpty: Boolean
        get() = !closed && open.isBlank() && close.isBlank()
}

enum class HoursValidationError {
    INCOMPLETE_DAY,
    INVALID_TIME_FORMAT,
}

/**
 * Editable weekly opening hours matching `places.hours_of_operation`:
 * `{ "sunday": { "open": "09:00", "close": "17:00", "closed": false }, "saturday": { "closed": true } }`.
 */
data class WeeklyHoursDraft(
    val days: Map<Weekday, DayHoursDraft> = emptyMap(),
) {
    fun get(day: Weekday): DayHoursDraft = days[day] ?: DayHoursDraft()

    fun withDay(day: Weekday, value: DayHoursDraft): WeeklyHoursDraft {
        val next = days.toMutableMap()
        if (value.isEmpty) {
            next.remove(day)
        } else {
            next[day] = value
        }
        return copy(days = next)
    }

    /** Copies [source]'s open/close/closed state to all weekdays (Sun–Thu). */
    fun copyDayToWeekdays(source: Weekday): WeeklyHoursDraft {
        val src = get(source)
        val next = days.toMutableMap()
        for (day in Weekday.WEEKDAYS_SUN_THU) {
            if (src.isEmpty) {
                next.remove(day)
            } else {
                next[day] = src
            }
        }
        return copy(days = next)
    }

    fun hasAnyHours(): Boolean = days.values.any { !it.isEmpty }

    fun validate(): HoursValidationError? {
        for (entry in days.values) {
            if (entry.isEmpty || entry.closed) continue
            val o = entry.open.trim()
            val c = entry.close.trim()
            if (o.isEmpty() || c.isEmpty()) return HoursValidationError.INCOMPLETE_DAY
            if (!TIME_24H_REGEX.matches(o) || !TIME_24H_CLOSE_REGEX.matches(c)) {
                return HoursValidationError.INVALID_TIME_FORMAT
            }
        }
        return null
    }

    /**
     * Produces the exact JSON object written by the website:
     * `{ "sunday": { "open": "09:00", "close": "17:00", "closed": false }, "saturday": { "closed": true } }`.
     */
    fun toJsonObject(): JsonObject = buildJsonObject {
        for (day in Weekday.entries) {
            val v = days[day] ?: continue
            if (v.isEmpty) continue
            put(
                day.dbKey,
                buildJsonObject {
                    if (v.closed) {
                        put("closed", true)
                    } else {
                        val o = v.open.trim()
                        val c = v.close.trim()
                        if (o.isNotEmpty()) put("open", o)
                        if (c.isNotEmpty()) put("close", c)
                        put("closed", false)
                    }
                }
            )
        }
    }

    companion object {
        private val TIME_24H_REGEX = Regex("^([01][0-9]|2[0-3]):[0-5][0-9]$")
        private val TIME_24H_CLOSE_REGEX = Regex("^(([01][0-9]|2[0-3]):[0-5][0-9]|24:00)$")
    }
}

enum class SolarEvent(val zmanKey: String) {
    SUNRISE("sunrise"),
    SUNSET("sunset"),
    DAWN("dawn"),
    DUSK("dusk");

    fun label(he: Boolean): String = when (this) {
        SUNRISE -> if (he) "הנץ" else "sunrise"
        SUNSET -> if (he) "השקיעה" else "sunset"
        DAWN -> if (he) "עלות השחר" else "dawn"
        DUSK -> if (he) "צאת הכוכבים" else "dusk"
    }

    companion object {
        fun fromOsm(raw: String): SolarEvent? = when (raw.lowercase(Locale.US)) {
            "sunrise" -> SUNRISE
            "sunset" -> SUNSET
            "dawn" -> DAWN
            "dusk" -> DUSK
            else -> null
        }
    }
}

sealed class ParsedTimePoint {
    /** Minutes from 00:00 (0..1440, where 1440 represents 24:00). */
    data class Fixed(val minutesFromMidnight: Int) : ParsedTimePoint() {
        fun formatHHMM(): String {
            val clamped = minutesFromMidnight.coerceIn(0, 1440)
            val h = clamped / 60
            val m = clamped % 60
            return String.format(Locale.US, "%02d:%02d", h, m)
        }
    }

    /** Solar event with signed offset in minutes, e.g. `(sunset-02:48)` -> offset -168. */
    data class Solar(val event: SolarEvent, val offsetMinutes: Int) : ParsedTimePoint() {
        fun format(he: Boolean): String {
            val evLabel = event.label(he)
            if (offsetMinutes == 0) return evLabel
            val absMin = kotlin.math.abs(offsetMinutes)
            val h = absMin / 60
            val m = absMin % 60
            val dur = when {
                h > 0 && m > 0 -> if (he) "${h}:${String.format(Locale.US, "%02d", m)} ש׳" else "${h}h ${m}m"
                h > 0 -> if (he) "$h ש׳" else "${h}h"
                else -> if (he) "$m דק׳" else "${m}m"
            }
            return if (offsetMinutes < 0) {
                if (he) "$dur לפני $evLabel" else "$dur before $evLabel"
            } else {
                if (he) "$dur אחרי $evLabel" else "$dur after $evLabel"
            }
        }
    }

    fun formatDisplay(he: Boolean): String = when (this) {
        is Fixed -> formatHHMM()
        is Solar -> format(he)
    }
}

data class TimeRange(
    val start: ParsedTimePoint,
    val end: ParsedTimePoint,
) {
    fun format(he: Boolean): String = "${start.formatDisplay(he)}–${end.formatDisplay(he)}"
}

sealed class DaySchedule {
    data object Closed : DaySchedule()
    data class Open(val ranges: List<TimeRange>) : DaySchedule()
    data class RawText(val text: String) : DaySchedule()

    fun format(he: Boolean): String = when (this) {
        Closed -> if (he) "סגור" else "Closed"
        is Open -> {
            if (ranges.size == 1 &&
                ranges[0].start == ParsedTimePoint.Fixed(0) &&
                ranges[0].end == ParsedTimePoint.Fixed(1440)
            ) {
                if (he) "פתוח 24 שעות" else "Open 24 hours"
            } else {
                ranges.joinToString(", ") { it.format(he) }
            }
        }
        is RawText -> text
    }
}

data class ParsedOpeningHours(
    val days: Map<Weekday, DaySchedule>,
    val extraNotes: List<String> = emptyList(),
    val is24x7: Boolean = false,
) {
    val isEmpty: Boolean
        get() = days.isEmpty() && extraNotes.isEmpty()

    val hasStructuredDays: Boolean
        get() = days.isNotEmpty()

    /** Converts parsed weekly hours into an editable [WeeklyHoursDraft] for pre-filling the editor. */
    fun toEditableDraft(): WeeklyHoursDraft {
        val map = mutableMapOf<Weekday, DayHoursDraft>()
        for ((day, schedule) in days) {
            when (schedule) {
                DaySchedule.Closed -> map[day] = DayHoursDraft(closed = true)
                is DaySchedule.Open -> {
                    val first = schedule.ranges.firstOrNull()
                    if (first != null) {
                        val openStr = (first.start as? ParsedTimePoint.Fixed)?.formatHHMM().orEmpty()
                        val closeStr = (first.end as? ParsedTimePoint.Fixed)?.formatHHMM().orEmpty()
                        if (openStr.isNotEmpty() || closeStr.isNotEmpty()) {
                            map[day] = DayHoursDraft(open = openStr, close = closeStr, closed = false)
                        }
                    }
                }
                is DaySchedule.RawText -> Unit
            }
        }
        return WeeklyHoursDraft(map)
    }

    /** Plain multi-line summary (used by Android Auto and fallback text formatters). */
    fun formatPlainText(he: Boolean): String? {
        if (isEmpty) return null
        if (is24x7 && extraNotes.isEmpty()) {
            return if (he) "פתוח 24/7" else "Open 24/7"
        }
        val lines = mutableListOf<String>()
        for (day in Weekday.entries) {
            val sched = days[day] ?: continue
            lines.add("${day.shortLabel(he)}: ${sched.format(he)}")
        }
        for (note in extraNotes) {
            lines.add(note)
        }
        return lines.takeIf { it.isNotEmpty() }?.joinToString("\n")
    }
}

/**
 * Parses `places.hours_of_operation` in either website JSON object shape OR OpenStreetMap
 * `opening_hours` string syntax, and computes whether a place is currently open.
 * Never throws on any input shape (`null`, `JsonNull`, `{}`, odd OSM strings, arrays, primitives).
 */
object OpeningHoursParser {

    private val DAY_TOKEN_GROUP = "(?:Mo|Tu|We|Th|Fr|Sa|Su|Mon|Tue|Wed|Thu|Fri|Sat|Sun)"
    private val OSM_RULE_REGEX = Regex(
        pattern = "^((?:$DAY_TOKEN_GROUP(?:\\s*-\\s*$DAY_TOKEN_GROUP)?)(?:\\s*,\\s*$DAY_TOKEN_GROUP(?:\\s*-\\s*$DAY_TOKEN_GROUP)?)*)\\s*:?\\s+(.+)$",
        option = RegexOption.IGNORE_CASE,
    )
    private val FIXED_TIME_REGEX = Regex("^([01]?\\d|2[0-4]):([0-5]\\d)$")
    private val SOLAR_TIME_REGEX = Regex(
        pattern = "^\\(?\\s*(sunrise|sunset|dawn|dusk)\\s*(?:([+-])\\s*(\\d{1,2}):(\\d{2}))?\\s*\\)?$",
        option = RegexOption.IGNORE_CASE,
    )
    private val TRAILING_COMMENT_REGEX = Regex("\\s*\"([^\"]*)\"\\s*$")

    fun parse(hours: JsonElement?): ParsedOpeningHours? {
        if (hours == null || hours is JsonNull) return null
        return runCatching {
            when (hours) {
                is JsonPrimitive -> {
                    val raw = hours.content.trim()
                    if (raw.isEmpty() || raw.equals("null", ignoreCase = true)) {
                        null
                    } else {
                        parseOsmString(raw)
                    }
                }

                is JsonObject -> parseJsonObject(hours)

                is JsonArray -> {
                    val notes = hours.mapNotNull { el ->
                        (el as? JsonPrimitive)?.content?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
                    }
                    if (notes.isEmpty()) null else ParsedOpeningHours(days = emptyMap(), extraNotes = notes)
                }
            }
        }.getOrNull()?.takeUnless { it.isEmpty }
    }

    fun parseOsmString(rawInput: String): ParsedOpeningHours? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty() || trimmed.equals("null", ignoreCase = true)) return null

        if (trimmed.equals("24/7", ignoreCase = true)) {
            val allDay = DaySchedule.Open(listOf(TimeRange(ParsedTimePoint.Fixed(0), ParsedTimePoint.Fixed(1440))))
            return ParsedOpeningHours(
                days = Weekday.entries.associateWith { allDay },
                is24x7 = true,
            )
        }

        val dayMap = linkedMapOf<Weekday, DaySchedule>()
        val unparsed = mutableListOf<String>()

        for (rawPart in trimmed.split(';')) {
            val part = rawPart.trim()
            if (part.isEmpty()) continue

            // Strip optional quoted comment at end of rule, e.g. `Su off "Closed"`
            val commentMatch = TRAILING_COMMENT_REGEX.find(part)
            val ruleBody = if (commentMatch != null) {
                part.removeRange(commentMatch.range).trim()
            } else {
                part
            }
            val commentText = commentMatch?.groupValues?.getOrNull(1)?.trim().orEmpty()

            if (ruleBody.equals("24/7", ignoreCase = true)) {
                val allDay = DaySchedule.Open(listOf(TimeRange(ParsedTimePoint.Fixed(0), ParsedTimePoint.Fixed(1440))))
                for (d in Weekday.entries) dayMap[d] = allDay
                if (commentText.isNotEmpty()) unparsed.add(commentText)
                continue
            }

            val ruleMatch = OSM_RULE_REGEX.matchEntire(ruleBody)
            if (ruleMatch != null) {
                val daySpec = ruleMatch.groupValues[1]
                val timeSpec = ruleMatch.groupValues[2].trim()
                val days = parseOsmDaySpec(daySpec)
                val schedule = parseTimeSpec(timeSpec)
                if (days != null && days.isNotEmpty() && schedule != null) {
                    // Later rules override earlier rules for the same day (OSM spec)
                    for (d in days) {
                        dayMap[d] = schedule
                    }
                    if (commentText.isNotEmpty()) unparsed.add("$daySpec: $commentText")
                } else {
                    unparsed.add(part)
                }
            } else {
                // Time-only rule without day prefix (applies to all 7 days), e.g. "09:00-17:00"
                val timeOnly = parseTimeSpec(ruleBody)
                if (timeOnly != null && !ruleBody.equals("off", ignoreCase = true) && !ruleBody.equals("closed", ignoreCase = true)) {
                    for (d in Weekday.entries) {
                        dayMap[d] = timeOnly
                    }
                    if (commentText.isNotEmpty()) unparsed.add(commentText)
                } else {
                    unparsed.add(part)
                }
            }
        }

        if (dayMap.isEmpty() && unparsed.isEmpty()) return null
        val isAll24x7 = dayMap.size == 7 && dayMap.values.all {
            it is DaySchedule.Open &&
                it.ranges.size == 1 &&
                it.ranges[0].start == ParsedTimePoint.Fixed(0) &&
                it.ranges[0].end == ParsedTimePoint.Fixed(1440)
        }
        return ParsedOpeningHours(
            days = dayMap,
            extraNotes = unparsed,
            is24x7 = isAll24x7 && unparsed.isEmpty(),
        )
    }

    private fun parseJsonObject(obj: JsonObject): ParsedOpeningHours? {
        if (obj.isEmpty()) return null
        val dayMap = linkedMapOf<Weekday, DaySchedule>()
        val extraNotes = mutableListOf<String>()

        for ((rawKey, value) in obj.entries) {
            if (value is JsonNull) continue
            val day = Weekday.fromKey(rawKey)
            if (day == null) {
                val note = when (value) {
                    is JsonPrimitive -> value.content.trim()
                    is JsonArray -> value.mapNotNull { (it as? JsonPrimitive)?.content?.trim() }.joinToString(", ")
                    is JsonObject -> value.toString()
                }
                if (note.isNotEmpty() && note != "null") {
                    if (rawKey.equals("notes", ignoreCase = true) ||
                        rawKey.equals("note", ignoreCase = true) ||
                        rawKey.equals("text", ignoreCase = true)
                    ) {
                        extraNotes.add(note)
                    } else {
                        extraNotes.add("${rawKey.replaceFirstChar { it.uppercase() }}: $note")
                    }
                }
                continue
            }

            when (value) {
                is JsonObject -> {
                    val closed = (value["closed"] as? JsonPrimitive)?.booleanOrNull == true ||
                        (value["closed"] as? JsonPrimitive)?.content.equals("true", ignoreCase = true)
                    if (closed) {
                        dayMap[day] = DaySchedule.Closed
                    } else {
                        val openRaw = (value["open"] as? JsonPrimitive)?.content?.trim().orEmpty()
                        val closeRaw = (value["close"] as? JsonPrimitive)?.content?.trim().orEmpty()
                        if (openRaw.isEmpty() && closeRaw.isEmpty()) continue
                        val startPt = parseTimePoint(openRaw)
                        val endPt = parseTimePoint(closeRaw)
                        if (startPt != null && endPt != null) {
                            dayMap[day] = DaySchedule.Open(listOf(TimeRange(startPt, endPt)))
                        } else {
                            val combined = listOf(openRaw, closeRaw).filter { it.isNotEmpty() }.joinToString("–")
                            if (combined.isNotEmpty()) {
                                dayMap[day] = DaySchedule.RawText(combined)
                            }
                        }
                    }
                }

                is JsonPrimitive -> {
                    val text = value.content.trim()
                    if (text.isEmpty() || text.equals("null", ignoreCase = true)) continue
                    val parsedSpec = parseTimeSpec(text)
                    dayMap[day] = parsedSpec ?: DaySchedule.RawText(text)
                }

                is JsonArray -> {
                    val text = value.mapNotNull { (it as? JsonPrimitive)?.content?.trim() }
                        .filter { it.isNotEmpty() }
                        .joinToString(", ")
                    if (text.isNotEmpty()) {
                        dayMap[day] = parseTimeSpec(text) ?: DaySchedule.RawText(text)
                    }
                }
            }
        }

        if (dayMap.isEmpty() && extraNotes.isEmpty()) return null
        return ParsedOpeningHours(days = dayMap, extraNotes = extraNotes)
    }

    private fun parseOsmDaySpec(spec: String): List<Weekday>? {
        val result = linkedSetOf<Weekday>()
        for (part in spec.split(',')) {
            val piece = part.trim()
            if (piece.isEmpty()) return null
            if ('-' in piece) {
                val bounds = piece.split('-')
                if (bounds.size != 2) return null
                val start = Weekday.fromOsmToken(bounds[0]) ?: return null
                val end = Weekday.fromOsmToken(bounds[1]) ?: return null
                var idx = start.dayIndex
                while (true) {
                    result.add(Weekday.entries[idx])
                    if (idx == end.dayIndex) break
                    idx = (idx + 1) % 7
                }
            } else {
                val single = Weekday.fromOsmToken(piece) ?: return null
                result.add(single)
            }
        }
        return result.toList()
    }

    private fun parseTimeSpec(spec: String): DaySchedule? {
        val trimmed = spec.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.equals("off", ignoreCase = true) || trimmed.equals("closed", ignoreCase = true)) {
            return DaySchedule.Closed
        }
        if (trimmed.equals("24/7", ignoreCase = true) || trimmed.equals("00:00-24:00", ignoreCase = true)) {
            return DaySchedule.Open(listOf(TimeRange(ParsedTimePoint.Fixed(0), ParsedTimePoint.Fixed(1440))))
        }

        val ranges = mutableListOf<TimeRange>()
        for (chunk in trimmed.split(',')) {
            val part = chunk.trim()
            if (part.isEmpty()) return null
            val range = parseTimeRange(part) ?: return null
            ranges.add(range)
        }
        return if (ranges.isNotEmpty()) DaySchedule.Open(ranges) else null
    }

    /**
     * Splits a single interval like `06:00-22:00`, `12:00-01:00`, `08:00-(sunset-02:48)`,
     * or `(sunrise+00:30)-(sunset-00:15)` on the top-level hyphen outside parentheses.
     */
    private fun parseTimeRange(raw: String): TimeRange? {
        val s = raw.trim()
        // Normalize en-dash / em-dash to ASCII hyphen
        val normalized = s.replace('–', '-').replace('—', '-')
        val splitIdx = findRangeSeparatorIndex(normalized) ?: return null
        val left = normalized.substring(0, splitIdx).trim()
        val right = normalized.substring(splitIdx + 1).trim()
        val start = parseTimePoint(left) ?: return null
        val end = parseTimePoint(right) ?: return null
        return TimeRange(start, end)
    }

    /**
     * Finds the hyphen separating start and end times, ignoring hyphens inside `(...)`
     * AND ignoring offset hyphens immediately following solar keywords like `sunset-02:48`.
     */
    private fun findRangeSeparatorIndex(s: String): Int? {
        var depth = 0
        for (i in s.indices) {
            when (s[i]) {
                '(' -> depth++
                ')' -> if (depth > 0) depth--
                '-' -> if (depth == 0 && i > 0 && i < s.lastIndex) {
                    val leftCandidate = s.substring(0, i).trim()
                    val rightCandidate = s.substring(i + 1).trim()
                    if (parseTimePoint(leftCandidate) != null && parseTimePoint(rightCandidate) != null) {
                        return i
                    }
                }
            }
        }
        return null
    }

    private fun parseTimePoint(raw: String): ParsedTimePoint? {
        val s = raw.trim()
        if (s.isEmpty()) return null

        val fixedMatch = FIXED_TIME_REGEX.matchEntire(s)
        if (fixedMatch != null) {
            val h = fixedMatch.groupValues[1].toIntOrNull() ?: return null
            val m = fixedMatch.groupValues[2].toIntOrNull() ?: return null
            if (h == 24 && m > 0) return null
            return ParsedTimePoint.Fixed(h * 60 + m)
        }

        val solarMatch = SOLAR_TIME_REGEX.matchEntire(s)
        if (solarMatch != null) {
            val event = SolarEvent.fromOsm(solarMatch.groupValues[1]) ?: return null
            val sign = solarMatch.groupValues[2]
            if (sign.isEmpty()) {
                return ParsedTimePoint.Solar(event, 0)
            }
            val oh = solarMatch.groupValues[3].toIntOrNull() ?: return null
            val om = solarMatch.groupValues[4].toIntOrNull() ?: return null
            if (om >= 60) return null
            val total = oh * 60 + om
            val signed = if (sign == "-") -total else total
            return ParsedTimePoint.Solar(event, signed)
        }

        return null
    }

    /**
     * Evaluates whether the place is open at [now].
     * - Returns `true` (Open now), `false` (Closed now), or `null` when hours do not parse for today.
     * - Handles midnight (`24:00`), overnight ranges spilling from yesterday (e.g. `Th 12:00-01:00`
     *   checked on Friday at `00:30`), and solar endpoints (e.g. `08:00-(sunset-02:48)`) when [lat]/[lng] are provided.
     */
    fun isOpenNow(
        parsed: ParsedOpeningHours,
        now: ZonedDateTime = ZonedDateTime.now(),
        lat: Double? = null,
        lng: Double? = null,
    ): Boolean? {
        if (parsed.is24x7) return true
        if (!parsed.hasStructuredDays) return null

        val todayDate = now.toLocalDate()
        val today = Weekday.fromJava(todayDate.dayOfWeek)
        val yesterdayDate = todayDate.minusDays(1)
        val yesterday = today.previous()
        val nowMinutes = now.hour * 60 + now.minute

        // 1. Check spillover from yesterday's overnight ranges (e.g. Th 12:00-01:00 at Fri 00:30)
        val yesterdaySchedule = parsed.days[yesterday]
        if (yesterdaySchedule is DaySchedule.Open) {
            for (range in yesterdaySchedule.ranges) {
                val startMin = resolveMinutes(range.start, yesterdayDate, now.zone, lat, lng) ?: continue
                val endMin = resolveMinutes(range.end, yesterdayDate, now.zone, lat, lng) ?: continue
                if (endMin < startMin && nowMinutes < endMin) {
                    return true
                }
            }
        }

        // 2. Evaluate today's schedule
        val todaySchedule = parsed.days[today] ?: return null
        return when (todaySchedule) {
            DaySchedule.Closed -> false
            is DaySchedule.RawText -> null
            is DaySchedule.Open -> {
                var sawUnresolved = false
                for (range in todaySchedule.ranges) {
                    val startMin = resolveMinutes(range.start, todayDate, now.zone, lat, lng)
                    val endMin = resolveMinutes(range.end, todayDate, now.zone, lat, lng)
                    if (startMin == null || endMin == null) {
                        // Even if end is unresolved (e.g. sunset without coords), if we are strictly before start, we know this range isn't open.
                        if (startMin != null && nowMinutes < startMin) {
                            continue
                        }
                        sawUnresolved = true
                        continue
                    }
                    val openInRange = if (endMin >= startMin) {
                        nowMinutes in startMin until endMin
                    } else {
                        // Overnight range starting today (e.g. 12:00-01:00): open from start until midnight
                        nowMinutes >= startMin
                    }
                    if (openInRange) return true
                }
                if (sawUnresolved) null else false
            }
        }
    }

    private fun resolveMinutes(
        point: ParsedTimePoint,
        date: LocalDate,
        zoneId: java.time.ZoneId,
        lat: Double?,
        lng: Double?,
    ): Int? = when (point) {
        is ParsedTimePoint.Fixed -> point.minutesFromMidnight
        is ParsedTimePoint.Solar -> {
            if (lat == null || lng == null || (lat == 0.0 && lng == 0.0)) {
                null
            } else {
                val base = MinyanScheduleCalculator.computeZmanTime(point.event.zmanKey, lat, lng, date, zoneId)
                    ?: return null
                val shifted = base.plusMinutes(point.offsetMinutes.toLong())
                if (shifted.toLocalDate() != date) {
                    if (shifted.toLocalDate().isBefore(date)) 0 else 1440
                } else {
                    shifted.hour * 60 + shifted.minute
                }
            }
        }
    }
}
