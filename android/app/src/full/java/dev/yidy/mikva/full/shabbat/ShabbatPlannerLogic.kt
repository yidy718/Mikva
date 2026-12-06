package dev.yidy.mikva.full.shabbat

import dev.yidy.mikva.data.format.PlaceFormatter
import dev.yidy.mikva.data.model.Minyan
import dev.yidy.mikva.data.model.Place
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class ShabbatHoliday(
    val en: String,
    val he: String,
    val date: String,
)

data class ShabbatParsha(
    val en: String,
    val he: String,
)

data class ShabbatTimes(
    val candles: String?, // ISO time with place offset
    val havdalah: String?,
    val parsha: ShabbatParsha?,
    val holidays: List<ShabbatHoliday>,
    val tzId: String? = null,
)

data class ShabbatLists(
    val shuls: List<Place>,
    val allShuls: List<Place>,
    val withMeals: List<Place>,
    val chabad: List<Place>,
    val shopping: List<Place>,
)

data class NearbyHotel(
    val id: String,
    val name: String,
    val address: String,
    val lat: Double,
    val lng: Double,
    val distanceM: Double,
)

data class HotelWithShulWalk(
    val hotel: NearbyHotel,
    val shulMinutes: Int?,
)

@Serializable
internal data class HebcalResponse(
    val location: HebcalLocation? = null,
    val items: List<HebcalItem> = emptyList(),
)

@Serializable
internal data class HebcalLocation(
    val tzid: String? = null,
)

@Serializable
internal data class HebcalItem(
    val category: String = "",
    val title: String = "",
    val hebrew: String? = null,
    val date: String = "",
)

/**
 * Pure Kotlin port of the Mikva website's Shabbat planner rules:
 * `src/lib/shabbat.ts`, `src/lib/minyanim.ts`, `src/app/(main)/shabbat/page.tsx`,
 * and `src/components/shabbat/WalkFromPicker.tsx`.
 */
object ShabbatPlannerLogic {

    const val WALKABLE_MIN: Int = 40

    val SHOP_KINDS: Set<String> = setOf("bakery", "grocery", "butcher", "deli", "takeout", "caterer")
    val FRIDAY_NIGHT_PRAYERS: Set<String> = setOf("mincha", "mincha_maariv", "kabbalas_shabbos", "maariv")
    val SHABBAT_MORNING_PRAYERS: Set<String> = setOf("vasikin", "shacharis")

    private val OSM_DAYS = listOf("Su", "Mo", "Tu", "We", "Th", "Fr", "Sa")
    private val OSM_RULE_REGEX = Regex(
        """^((?:(?:Mo|Tu|We|Th|Fr|Sa|Su)(?:\s*-\s*(?:Mo|Tu|We|Th|Fr|Sa|Su))?\s*,?\s*)+)\s+(.+)$"""
    )
    private val CHABAD_REGEX = Regex("""chabad|lubavitch|חב"ד|חבד""", RegexOption.IGNORE_CASE)
    private val GENERIC_HOTEL_REGEX = Regex(
        """^(hotels?|hoteles|hôtels?|motels?|hostels?|lodging)$""",
        RegexOption.IGNORE_CASE,
    )

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    /** Rough walking time: streets are ~1.3x longer than a straight line, 80 m/min. */
    fun walkMinutes(distanceMeters: Double): Int {
        if (distanceMeters.isNaN() || distanceMeters <= 0.0) return 1
        return maxOf(1, ((distanceMeters * 1.3) / 80.0).roundToInt())
    }

    /** Straight-line meters between two coordinates (haversine). */
    fun metersBetween(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val r = Math.PI / 180.0
        val dLat = (lat2 - lat1) * r
        val dLng = (lng2 - lng1) * r
        val a = sin(dLat / 2.0).pow(2) +
            cos(lat1 * r) * cos(lat2 * r) * sin(dLng / 2.0).pow(2)
        return 2.0 * 6_371_000.0 * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }

    fun isChabad(place: Place): Boolean {
        if (place.nusach == "chabad") return true
        return CHABAD_REGEX.containsMatchIn("${place.nameEn} ${place.nameHe.orEmpty()}")
    }

    fun isGenericHotelName(name: String): Boolean = GENERIC_HOTEL_REGEX.matches(name.trim())

    /**
     * Does an OSM day spec like "Mo-Th", "Fr", "Su,Tu-Th", "Fr-Mo" include `day` (0 = Sunday .. 6 = Saturday)?
     */
    internal fun osmDaysInclude(spec: String, day: Int): Boolean {
        return spec.split(',').any { part ->
            val parts = part.trim().split('-').map { d ->
                val prefix = d.trim().take(2)
                OSM_DAYS.indexOf(prefix)
            }
            val a = parts.getOrElse(0) { -1 }
            if (a < 0) return@any false
            val b = parts.getOrNull(1)
            if (b == null || b < 0) {
                a == day
            } else if (a <= b) {
                day in a..b
            } else {
                // wraps past Sunday, e.g. "Fr-Mo"
                day >= a || day <= b
            }
        }
    }

    /**
     * Friday hours from `hours_of_operation`:
     * `{ "friday": { "open": "...", "close": "...", "closed": true } }` or an OSM opening_hours string
     * (`"Mo-Th 07:45-19:45; Fr 07:45-14:30; Sa off"`).
     * Returns `"closed"`, `"24/7"`, a time range like `"07:45-14:30"`, or `null` when not listed.
     */
    fun fridayHours(hours: JsonElement?): String? {
        if (hours == null || hours is JsonNull) return null
        if (hours is JsonObject) {
            val f = hours["friday"] ?: return null
            if (f is JsonPrimitive) {
                val text = f.content.trim()
                return when {
                    text.isEmpty() || text == "null" -> null
                    text.equals("closed", ignoreCase = true) || text.equals("off", ignoreCase = true) -> "closed"
                    else -> text
                }
            }
            if (f is JsonObject) {
                val closed = (f["closed"] as? JsonPrimitive)?.content?.equals("true", ignoreCase = true) == true
                if (closed) return "closed"
                val open = (f["open"] as? JsonPrimitive)?.content?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
                val close = (f["close"] as? JsonPrimitive)?.content?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
                val parts = listOfNotNull(open, close)
                return if (parts.isEmpty()) null else parts.joinToString("-")
            }
            return null
        }
        if (hours is JsonPrimitive && hours.isString) {
            return fridayHoursFromString(hours.content)
        }
        return null
    }

    fun fridayHoursFromString(hours: String?): String? {
        if (hours.isNullOrBlank()) return null
        if (Regex("""^\s*24/7\s*$""").matches(hours)) return "24/7"
        var found: String? = null
        for (rule in hours.split(';')) {
            val match = OSM_RULE_REGEX.matchEntire(rule.trim()) ?: continue
            val daySpec = match.groupValues[1].replace(Regex("""\s"""), "")
            if (!osmDaysInclude(daySpec, 5)) continue
            val times = match.groupValues[2].trim()
            found = if (Regex("""^(off|closed)$""", RegexOption.IGNORE_CASE).matches(times)) {
                "closed"
            } else {
                times.replace(Regex("""\s"""), "")
            }
        }
        return found
    }

    /**
     * Exact port of `shabbat/page.tsx` filtering rules:
     * - Shuls: up to 8 walkable (<= 40 min walk), else 3 nearest.
     * - Meals: places with non-blank `shabbat_meals`, plus up to 3 Chabad shuls without `shabbat_meals`.
     * - Friday shopping: food places <= 3000 m with any `food_types` in `SHOP_KINDS`, up to 8.
     */
    fun buildShabbatLists(nearPlaces: List<Place>): ShabbatLists {
        val shulsAll = nearPlaces.filter { it.category == "shul" }
        val shulsWalk = shulsAll
            .filter { walkMinutes(it.distanceM ?: Double.MAX_VALUE) <= WALKABLE_MIN }
            .take(8)
        val shuls = if (shulsWalk.isNotEmpty()) shulsWalk else shulsAll.take(3)
        val withMeals = nearPlaces.filter { !it.shabbatMeals.isNullOrBlank() }
        val chabad = shulsAll
            .filter { isChabad(it) && it.shabbatMeals.isNullOrBlank() }
            .take(3)
        val shopping = nearPlaces
            .filter { place ->
                place.category == "food" &&
                    (place.distanceM ?: Double.MAX_VALUE) <= 3_000.0 &&
                    place.foodTypes.orEmpty().any { it in SHOP_KINDS }
            }
            .take(8)
        return ShabbatLists(
            shuls = shuls,
            allShuls = shulsAll,
            withMeals = withMeals,
            chabad = chabad,
            shopping = shopping,
        )
    }

    fun fridayNightMinyanim(rows: List<Minyan>): List<Minyan> =
        rows.filter { 5 in it.days && it.prayer in FRIDAY_NIGHT_PRAYERS }

    fun shabbatMorningMinyanim(rows: List<Minyan>): List<Minyan> =
        rows.filter { 6 in it.days && it.prayer in SHABBAT_MORNING_PRAYERS }

    fun formatMinyanTimeForShabbat(minyan: Minyan, isHebrew: Boolean): String {
        if (minyan.timeType == "zman") {
            return PlaceFormatter.formatMinyanRule(minyan, isHebrew)
        }
        val fixed = minyan.fixedTime ?: return ""
        val parts = fixed.split(":")
        val h = parts.getOrNull(0)?.toIntOrNull() ?: return fixed.take(5)
        val m = parts.getOrNull(1)?.toIntOrNull() ?: return fixed.take(5)
        val time = LocalTime.of(h.coerceIn(0, 23), m.coerceIn(0, 59))
        val pattern = if (isHebrew) "HH:mm" else "h:mm a"
        val locale = if (isHebrew) Locale.forLanguageTag("he") else Locale.US
        return time.format(DateTimeFormatter.ofPattern(pattern, locale))
    }

    fun formatMinyanSummaryLine(rows: List<Minyan>, isHebrew: Boolean): String {
        return rows.joinToString(" · ") { m ->
            "${PlaceFormatter.prayerLabel(m.prayer, isHebrew)} ${formatMinyanTimeForShabbat(m, isHebrew)}".trim()
        }
    }

    fun formatAway(distanceMeters: Double?, isHebrew: Boolean): String? {
        if (distanceMeters == null || distanceMeters.isNaN() || distanceMeters < 0.0) return null
        val min = walkMinutes(distanceMeters)
        return if (min <= WALKABLE_MIN) {
            if (isHebrew) "$min דק' הליכה" else "$min min walk"
        } else {
            val km = String.format(Locale.US, "%.1f", distanceMeters / 1000.0)
            if (isHebrew) "$km ק\"מ - רחוק מדי להליכה" else "$km km - too far to walk"
        }
    }

    fun sortHotelsByNearestShul(
        hotels: List<NearbyHotel>,
        allShuls: List<Place>,
    ): List<HotelWithShulWalk> {
        return hotels
            .map { h ->
                val minM = allShuls.minOfOrNull { s ->
                    metersBetween(h.lat, h.lng, s.latitude, s.longitude)
                }
                HotelWithShulWalk(
                    hotel = h,
                    shulMinutes = minM?.let { walkMinutes(it) },
                )
            }
            .sortedWith(
                compareBy<HotelWithShulWalk> { it.shulMinutes ?: Int.MAX_VALUE }
                    .thenBy { it.hotel.distanceM }
            )
    }

    /**
     * Parses Hebcal `/shabbat?cfg=json` response using the exact same rules as `src/lib/shabbat.ts`.
     */
    fun parseHebcalResponse(body: String): ShabbatTimes {
        val parsed = json.decodeFromString<HebcalResponse>(body)
        val items = parsed.items
        val candles = items.firstOrNull { it.category == "candles" }
        val havdalah = items.firstOrNull {
            it.category == "havdalah" && (candles == null || it.date > candles.date)
        }
        val parsha = items.firstOrNull { it.category == "parashat" }
        val candlesDay = candles?.date?.take(10)
        val havdalahDay = havdalah?.date?.take(10)
        val holidays = items
            .filter { item ->
                item.category == "holiday" &&
                    (candlesDay == null || item.date.take(10) >= candlesDay) &&
                    (havdalahDay == null || item.date.take(10) <= havdalahDay)
            }
            .map { item ->
                ShabbatHoliday(
                    en = item.title,
                    he = item.hebrew?.takeIf { it.isNotBlank() } ?: item.title,
                    date = item.date,
                )
            }
        return ShabbatTimes(
            candles = candles?.date?.takeIf { it.isNotBlank() },
            havdalah = havdalah?.date?.takeIf { it.isNotBlank() },
            parsha = parsha?.let {
                ShabbatParsha(
                    en = it.title,
                    he = it.hebrew?.takeIf { h -> h.isNotBlank() } ?: it.title,
                )
            },
            holidays = holidays,
            tzId = parsed.location?.tzid?.takeIf { it.isNotBlank() },
        )
    }

    fun formatIsoTime(iso: String, tzId: String?, isHebrew: Boolean): String {
        val locale = if (isHebrew) Locale.forLanguageTag("he") else Locale.US
        val pattern = if (isHebrew) "HH:mm" else "h:mm a"
        return runCatching {
            val odt = OffsetDateTime.parse(iso)
            val zoned = if (!tzId.isNullOrBlank()) odt.atZoneSameInstant(ZoneId.of(tzId)) else odt.toZonedDateTime()
            zoned.format(DateTimeFormatter.ofPattern(pattern, locale))
        }.getOrDefault(iso)
    }

    fun formatIsoDay(iso: String, tzId: String?, isHebrew: Boolean): String {
        val locale = if (isHebrew) Locale.forLanguageTag("he") else Locale.US
        val pattern = if (isHebrew) "EEEE, d MMM" else "EEEE, MMM d"
        return runCatching {
            if (iso.length > 10) {
                val odt = OffsetDateTime.parse(iso)
                val zoned = if (!tzId.isNullOrBlank()) odt.atZoneSameInstant(ZoneId.of(tzId)) else odt.toZonedDateTime()
                zoned.format(DateTimeFormatter.ofPattern(pattern, locale))
            } else {
                LocalDate.parse(iso.take(10)).format(DateTimeFormatter.ofPattern(pattern, locale))
            }
        }.getOrDefault(iso.take(10))
    }
}
