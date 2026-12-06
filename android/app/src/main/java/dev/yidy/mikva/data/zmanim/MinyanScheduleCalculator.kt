package dev.yidy.mikva.data.zmanim

import com.kosherjava.zmanim.ComplexZmanimCalendar
import com.kosherjava.zmanim.util.GeoLocation
import dev.yidy.mikva.data.model.Minyan
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class ResolvedMinyan(
    val minyan: Minyan,
    val dateTime: ZonedDateTime,
    val dayOffset: Int,
) {
    fun formattedTime(preferHebrew: Boolean): String {
        val pattern = if (preferHebrew) "HH:mm" else "h:mm a"
        val locale = if (preferHebrew) Locale.forLanguageTag("he") else Locale.US
        return dateTime.format(DateTimeFormatter.ofPattern(pattern, locale))
    }
}

object MinyanScheduleCalculator {

    /**
     * Converts Java DayOfWeek to Mikva DB convention: 0 = Sunday .. 6 = Shabbos (Saturday).
     */
    fun toMikvaWeekday(dayOfWeek: DayOfWeek): Int = when (dayOfWeek) {
        DayOfWeek.SUNDAY -> 0
        DayOfWeek.MONDAY -> 1
        DayOfWeek.TUESDAY -> 2
        DayOfWeek.WEDNESDAY -> 3
        DayOfWeek.THURSDAY -> 4
        DayOfWeek.FRIDAY -> 5
        DayOfWeek.SATURDAY -> 6
    }

    /**
     * Computes the local time for a single minyan on a given civil date at (lat, lng).
     */
    fun resolveForDate(
        minyan: Minyan,
        lat: Double,
        lng: Double,
        date: LocalDate,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): ZonedDateTime? {
        if (minyan.timeType != "zman") {
            val fixed = minyan.fixedTime ?: return null
            val parts = fixed.split(":")
            val hour = parts.getOrNull(0)?.toIntOrNull() ?: return null
            val minute = parts.getOrNull(1)?.toIntOrNull() ?: return null
            return ZonedDateTime.of(date, LocalTime.of(hour.coerceIn(0, 23), minute.coerceIn(0, 59)), zoneId)
        }

        val zmanKey = minyan.zman ?: return null
        val base = computeZmanTime(zmanKey, lat, lng, date, zoneId) ?: return null
        return base.plusMinutes(minyan.offsetMinutes.toLong())
    }

    /**
     * Computes a solar/zman timestamp on [date] at ([lat], [lng]) in [zoneId].
     * Supports the 7 Mikva zman keys plus OSM aliases `dawn` and `dusk`.
     */
    fun computeZmanTime(
        zmanKey: String,
        lat: Double,
        lng: Double,
        date: LocalDate,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): ZonedDateTime? {
        val baseDate = computeZman(zmanKey, lat, lng, date, zoneId) ?: return null
        return baseDate.toInstant().atZone(zoneId)
    }

    private fun computeZman(
        zmanKey: String,
        lat: Double,
        lng: Double,
        date: LocalDate,
        zoneId: ZoneId,
    ): Date? {
        if (lat == 0.0 && lng == 0.0) return null
        val tz = TimeZone.getTimeZone(zoneId)
        val geo = GeoLocation("Place", lat, lng, 0.0, tz)
        val cal = ComplexZmanimCalendar(geo)
        val javaCal = Calendar.getInstance(tz).apply {
            set(Calendar.YEAR, date.year)
            set(Calendar.MONTH, date.monthValue - 1)
            set(Calendar.DAY_OF_MONTH, date.dayOfMonth)
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        cal.calendar = javaCal
        return when (zmanKey) {
            "alos", "dawn" -> cal.alos16Point1Degrees
            "sunrise" -> cal.sunrise
            "chatzos" -> cal.chatzos
            "mincha_gedola" -> cal.minchaGedola
            "plag" -> cal.plagHamincha
            "sunset" -> cal.sunset
            "tzeis", "dusk" -> cal.tzaisGeonim8Point5Degrees
            else -> null
        }
    }

    /**
     * Returns today's minyanim sorted chronologically (optionally only upcoming ones from `now`).
     */
    fun todayMinyanim(
        minyanim: List<Minyan>,
        lat: Double,
        lng: Double,
        now: ZonedDateTime = ZonedDateTime.now(),
        upcomingOnly: Boolean = true,
    ): List<ResolvedMinyan> {
        val zone = now.zone
        val today = now.toLocalDate()
        val weekday = toMikvaWeekday(today.dayOfWeek)
        return minyanim
            .filter { weekday in it.days }
            .mapNotNull { m ->
                val dt = resolveForDate(m, lat, lng, today, zone) ?: return@mapNotNull null
                if (upcomingOnly && !dt.isAfter(now)) return@mapNotNull null
                ResolvedMinyan(minyan = m, dateTime = dt, dayOffset = 0)
            }
            .sortedBy { it.dateTime }
    }

    /**
     * Finds the very next minyan starting from `now`, searching up to 7 days ahead.
     */
    fun nextMinyan(
        minyanim: List<Minyan>,
        lat: Double,
        lng: Double,
        now: ZonedDateTime = ZonedDateTime.now(),
    ): ResolvedMinyan? {
        if (minyanim.isEmpty()) return null
        val zone = now.zone
        val today = now.toLocalDate()
        var best: ResolvedMinyan? = null
        for (offset in 0..7) {
            val date = today.plusDays(offset.toLong())
            val weekday = toMikvaWeekday(date.dayOfWeek)
            for (m in minyanim) {
                if (weekday !in m.days) continue
                val dt = resolveForDate(m, lat, lng, date, zone) ?: continue
                if (!dt.isAfter(now)) continue
                val candidateDayOffset = java.time.temporal.ChronoUnit.DAYS
                    .between(today, dt.toLocalDate()).toInt()
                if (best == null || dt.isBefore(best.dateTime)) {
                    best = ResolvedMinyan(m, dt, candidateDayOffset)
                }
            }
            if (best != null && best.dayOffset <= offset) {
                break
            }
        }
        return best
    }
}
