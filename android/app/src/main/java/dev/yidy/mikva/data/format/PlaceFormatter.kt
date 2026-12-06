package dev.yidy.mikva.data.format

import dev.yidy.mikva.data.hours.OpeningHoursParser
import dev.yidy.mikva.data.model.Hechsher
import dev.yidy.mikva.data.model.Minyan
import dev.yidy.mikva.data.model.Place
import dev.yidy.mikva.data.model.PlaceCategory
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Plain-text labels matching the Mikva web app (`src/lib/i18n/locales/{en,he}.json` and `src/app/api/mcp/route.ts`).
 */
object PlaceFormatter {

    fun categoryLabel(category: PlaceCategory, he: Boolean): String = when (category) {
        PlaceCategory.MIKVAH -> if (he) "מקווה" else "Mikvah"
        PlaceCategory.SHUL -> if (he) "בית כנסת" else "Shul"
        PlaceCategory.FOOD -> if (he) "אוכל כשר" else "Kosher food"
        PlaceCategory.KEVER -> if (he) "קברי צדיקים" else "Kivrei Tzadikim"
        PlaceCategory.HACHNASAT_ORCHIM -> if (he) "הכנסת אורחים" else "Hachnasat Orchim"
    }

    fun categoryShortLabel(category: PlaceCategory, he: Boolean): String = when (category) {
        PlaceCategory.MIKVAH -> if (he) "מקווה" else "Mikvah"
        PlaceCategory.SHUL -> if (he) "בית כנסת" else "Shul"
        PlaceCategory.FOOD -> if (he) "אוכל" else "Food"
        PlaceCategory.KEVER -> if (he) "קברים" else "Kevarim"
        PlaceCategory.HACHNASAT_ORCHIM -> if (he) "הכנ״א" else "Orchim"
    }

    fun mikvahTypeLabel(type: String?, he: Boolean): String = when (type) {
        "women_only" -> if (he) "נשים בלבד" else "Women only"
        "men_only" -> if (he) "גברים בלבד" else "Men only"
        "separate_hours" -> if (he) "נשים וגברים (שעות נפרדות)" else "Women & men (separate times)"
        "family" -> if (he) "משפחתי" else "Family"
        else -> if (he) "לא צוין" else "Not specified"
    }

    fun meatDairyLabel(value: String?, he: Boolean): String? = when (value) {
        "meat" -> if (he) "בשרי" else "Meat"
        "dairy" -> if (he) "חלבי" else "Dairy"
        "pareve" -> if (he) "פרווה" else "Pareve"
        "fish" -> if (he) "דגים" else "Fish"
        "mixed" -> if (he) "בשרי וחלבי" else "Meat & dairy"
        else -> null
    }

    fun foodTypeLabel(type: String, he: Boolean): String = when (type) {
        "restaurant" -> if (he) "מסעדה" else "Restaurant"
        "takeout" -> if (he) "טייק אווי" else "Takeout"
        "pizza" -> if (he) "פיצה" else "Pizza"
        "cafe" -> if (he) "בית קפה" else "Cafe"
        "deli" -> if (he) "מעדנייה" else "Deli"
        "bakery" -> if (he) "מאפייה" else "Bakery"
        "butcher" -> if (he) "אטליז" else "Butcher"
        "grocery" -> if (he) "מכולת" else "Grocery"
        "caterer" -> if (he) "קייטרינג" else "Caterer"
        "kosher_section" -> if (he) "מחלקה כשרה" else "Kosher section"
        else -> type.replace('_', ' ').replaceFirstChar { it.uppercase() }
    }

    fun kosherTagLabel(tag: String, he: Boolean): String = when (tag) {
        "cholov_yisroel" -> if (he) "חלב ישראל" else "Cholov Yisroel"
        "pas_yisroel" -> if (he) "פת ישראל" else "Pas Yisroel"
        "yoshon" -> if (he) "ישן" else "Yoshon"
        "glatt" -> if (he) "חלק" else "Glatt"
        "bishul_yisroel" -> if (he) "בישול ישראל" else "Bishul Yisroel"
        "kosher_section" -> if (he) "מחלקה כשרה" else "Kosher section"
        else -> tag.replace('_', ' ')
    }

    fun nusachLabel(nusach: String?, he: Boolean): String? = when (nusach) {
        "ashkenaz" -> if (he) "אשכנז" else "Ashkenaz"
        "sefard" -> if (he) "ספרד" else "Sefard"
        "edot_hamizrach" -> if (he) "עדות המזרח" else "Edot HaMizrach"
        "chabad" -> if (he) "חב\"ד" else "Chabad"
        "other" -> if (he) "נוסח אחר" else "Other nusach"
        null, "", "unknown" -> null
        else -> nusach
    }

    fun prayerLabel(prayer: String, he: Boolean): String = when (prayer) {
        "shacharis" -> if (he) "שחרית" else "Shacharis"
        "vasikin" -> if (he) "ותיקין (נץ)" else "Vasikin"
        "mincha" -> if (he) "מנחה" else "Mincha"
        "maariv" -> if (he) "ערבית" else "Maariv"
        "mincha_maariv" -> if (he) "מנחה/ערבית" else "Mincha/Maariv"
        "kabbalas_shabbos" -> if (he) "קבלת שבת" else "Kabbalas Shabbos"
        else -> prayer
    }

    fun zmanLabel(zman: String?, he: Boolean): String = when (zman) {
        "alos" -> if (he) "עלות השחר" else "alos"
        "sunrise" -> if (he) "הנץ" else "neitz"
        "chatzos" -> if (he) "חצות" else "chatzos"
        "mincha_gedola" -> if (he) "מנחה גדולה" else "mincha gedola"
        "plag" -> if (he) "פלג המנחה" else "plag hamincha"
        "sunset" -> if (he) "שקיעה" else "shkiah"
        "tzeis" -> if (he) "צאת הכוכבים" else "tzeis"
        else -> zman.orEmpty()
    }

    fun dayShortLabel(day: Int, he: Boolean): String = when (day) {
        0 -> if (he) "א׳" else "Sun"
        1 -> if (he) "ב׳" else "Mon"
        2 -> if (he) "ג׳" else "Tue"
        3 -> if (he) "ד׳" else "Wed"
        4 -> if (he) "ה׳" else "Thu"
        5 -> if (he) "ו׳" else "Fri"
        6 -> if (he) "שבת" else "Shabbos"
        else -> day.toString()
    }

    fun formatDays(days: List<Int>, he: Boolean): String {
        val sorted = days.distinct().sorted()
        return when (sorted) {
            listOf(0, 1, 2, 3, 4) -> if (he) "א׳–ה׳" else "Sun–Thu"
            listOf(0, 1, 2, 3, 4, 5) -> if (he) "א׳–ו׳" else "Sun–Fri"
            listOf(0, 1, 2, 3, 4, 5, 6) -> if (he) "כל יום" else "Daily"
            listOf(5) -> if (he) "שישי" else "Fri"
            listOf(6) -> if (he) "שבת" else "Shabbos"
            else -> sorted.joinToString(", ") { dayShortLabel(it, he) }
        }
    }

    fun formatMinyanRule(m: Minyan, he: Boolean): String {
        if (m.timeType != "zman") {
            return m.fixedTime?.take(5) ?: ""
        }
        val z = zmanLabel(m.zman, he)
        val off = m.offsetMinutes
        return when {
            off == 0 -> if (he) "ב$z" else "at $z"
            off < 0 -> if (he) "${-off} דק׳ לפני $z" else "${-off} min before $z"
            else -> if (he) "$off דק׳ אחרי $z" else "$off min after $z"
        }
    }

    fun keverTypeLabel(type: String?, he: Boolean): String? = when (type) {
        "ohel" -> if (he) "אוהל" else "Ohel"
        "grave" -> if (he) "קבר" else "Kever"
        "cemetery" -> if (he) "בית עלמין" else "Beis olam"
        else -> null
    }

    fun hoTypeLabel(type: String?, he: Boolean): String? = when (type) {
        "meals" -> if (he) "ארוחות" else "Meals"
        "lodging" -> if (he) "לינה" else "Lodging"
        "both" -> if (he) "ארוחות ולינה" else "Meals & lodging"
        else -> null
    }

    fun mensMikvahWhenLabel(value: String, he: Boolean): String = when (value) {
        "weekday_mornings" -> if (he) "בוקר בימי חול" else "Weekday mornings"
        "weekdays_all_day" -> if (he) "ימי חול, כל היום" else "Weekdays, all day"
        "shabbat_morning" -> if (he) "שבת בבוקר" else "Shabbat morning"
        "erev_shabbat" -> if (he) "ערב שבת" else "Erev Shabbat"
        "erev_yom_tov" -> if (he) "ערב יום טוב" else "Erev Yom Tov"
        "by_arrangement" -> if (he) "בתיאום" else "By arrangement"
        else -> value.replace('_', ' ')
    }

    fun formatDistance(distanceMeters: Double?, he: Boolean): String? {
        if (distanceMeters == null || distanceMeters.isNaN() || distanceMeters < 0) return null
        return if (distanceMeters < 1000.0) {
            val m = (distanceMeters / 10.0).roundToInt() * 10
            if (he) "$m מ׳" else "$m m"
        } else {
            val km = distanceMeters / 1000.0
            val formatted = if (km >= 10.0) {
                String.format(Locale.US, "%.0f", km)
            } else {
                String.format(Locale.US, "%.1f", km)
            }
            if (he) "$formatted ק״מ" else "$formatted km"
        }
    }

    fun formatHechshers(
        place: Place,
        hechsherMap: Map<String, Hechsher>,
        he: Boolean,
        compact: Boolean = false,
    ): String? {
        val resolved = place.hechsherIds.orEmpty().mapNotNull { id ->
            hechsherMap[id]?.let { if (compact) it.compactLabel() else it.displayLabel() }
        }
        if (resolved.isNotEmpty()) return resolved.joinToString(", ")
        val other = place.hechsherOther?.trim()
        if (!other.isNullOrEmpty()) return other
        return if (place.category == "food") {
            if (he) "הכשר לא צוין" else "Hechsher not listed"
        } else null
    }

    /**
     * Compact subtitle line for list items (phone and Android Auto), matching the brief table:
     * - Mikvah: who it is for (women / men / both, separate times)
     * - Shul: nusach, men's mikvah if any
     * - Kosher food: meat / dairy / pareve (+ short hechsher if known)
     * - Kever: kever type / yahrzeit or address
     * - Hachnasat orchim: meals / lodging / both
     */
    fun listSubtitle(
        place: Place,
        hechsherMap: Map<String, Hechsher>,
        he: Boolean,
    ): String {
        val parts = mutableListOf<String>()
        when (place.placeCategory) {
            PlaceCategory.MIKVAH -> {
                parts.add(mikvahTypeLabel(place.mikvahType, he))
            }
            PlaceCategory.SHUL -> {
                nusachLabel(place.nusach, he)?.let { parts.add(it) }
                if (place.mensMikvah == true) {
                    parts.add(if (he) "מקווה גברים" else "Men's mikvah")
                }
            }
            PlaceCategory.FOOD -> {
                meatDairyLabel(place.meatDairy, he)?.let { parts.add(it) }
                val hech = place.hechsherIds.orEmpty()
                    .mapNotNull { hechsherMap[it]?.compactLabel() }
                    .take(2)
                    .joinToString(", ")
                    .ifBlank { place.hechsherOther?.trim().orEmpty() }
                if (hech.isNotBlank()) parts.add(hech)
                if (parts.isEmpty()) {
                    place.foodTypes.orEmpty().firstOrNull()?.let { parts.add(foodTypeLabel(it, he)) }
                }
            }
            PlaceCategory.KEVER -> {
                keverTypeLabel(place.keverType, he)?.let { parts.add(it) }
                place.yahrzeit?.takeIf { it.isNotBlank() }?.let {
                    parts.add((if (he) "הילולא: " else "Yahrzeit: ") + it)
                }
            }
            PlaceCategory.HACHNASAT_ORCHIM -> {
                hoTypeLabel(place.hoType, he)?.let { parts.add(it) }
            }
            null -> Unit
        }
        if (parts.isEmpty()) {
            place.address?.takeIf { it.isNotBlank() }?.let { parts.add(it) }
        }
        return parts.joinToString(" · ")
    }

    /**
     * Formats `hours_of_operation` JSON (which may be a plain string or an object keyed by day name).
     */
    fun formatHours(hours: JsonElement?, he: Boolean = false): String? {
        if (hours == null || hours is JsonNull) return null
        return when (hours) {
            is JsonPrimitive -> {
                val raw = hours.content.trim().takeIf { it.isNotEmpty() && it != "null" } ?: return null
                val parsed = OpeningHoursParser.parseOsmString(raw)
                if (parsed != null && parsed.hasStructuredDays) {
                    parsed.formatPlainText(he) ?: raw
                } else {
                    raw
                }
            }
            is JsonObject -> {
                if (hours.isEmpty()) return null
                // If there is a single "notes" or "text" field, return it directly
                val entries = hours.entries.mapNotNull { (k, v) ->
                    val text = when (v) {
                        is JsonPrimitive -> v.content.trim()
                        is JsonObject -> {
                            val open = (v["open"] as? JsonPrimitive)?.content
                            val close = (v["close"] as? JsonPrimitive)?.content
                            val closed = (v["closed"] as? JsonPrimitive)?.content == "true"
                            when {
                                closed -> if (he) "סגור" else "Closed"
                                !open.isNullOrBlank() && !close.isNullOrBlank() -> "$open–$close"
                                else -> v.entries.joinToString(", ") { "${it.key}: ${it.value}" }
                            }
                        }
                        is JsonArray -> v.joinToString(", ") { (it as? JsonPrimitive)?.content ?: it.toString() }
                    }.trim()
                    if (text.isEmpty() || text == "null") null
                    else "${formatDayKey(k, he)}: $text"
                }
                entries.takeIf { it.isNotEmpty() }?.joinToString("\n")
            }
            is JsonArray -> hours.mapNotNull { formatHours(it, he) }
                .takeIf { it.isNotEmpty() }?.joinToString("\n")
        }
    }

    private fun formatDayKey(key: String, he: Boolean): String = when (key.lowercase()) {
        "sunday", "sun" -> if (he) "ראשון" else "Sun"
        "monday", "mon" -> if (he) "שני" else "Mon"
        "tuesday", "tue" -> if (he) "שלישי" else "Tue"
        "wednesday", "wed" -> if (he) "רביעי" else "Wed"
        "thursday", "thu" -> if (he) "חמישי" else "Thu"
        "friday", "fri" -> if (he) "שישי" else "Fri"
        "saturday", "sat", "shabbat", "shabbos" -> if (he) "שבת" else "Shabbos"
        "notes", "note" -> if (he) "הערות" else "Notes"
        else -> key.replaceFirstChar { it.uppercase() }
    }
}
