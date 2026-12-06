package dev.yidy.mikva.data.zmanim

import dev.yidy.mikva.data.model.Minyan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class MinyanScheduleCalculatorTest {

    // Lakewood, NJ
    private val lakewoodLat = 40.0979
    private val lakewoodLng = -74.2179
    private val nyZone = ZoneId.of("America/New_York")

    @Test
    fun resolvesFixedMinyanAndFindsNext() {
        val shacharis = Minyan(
            prayer = "shacharis",
            days = listOf(0, 1, 2, 3, 4, 5),
            timeType = "fixed",
            fixedTime = "07:30:00",
        )
        val mincha = Minyan(
            prayer = "mincha",
            days = listOf(0, 1, 2, 3, 4),
            timeType = "fixed",
            fixedTime = "13:30:00",
        )
        val maariv = Minyan(
            prayer = "maariv",
            days = listOf(0, 1, 2, 3, 4),
            timeType = "fixed",
            fixedTime = "21:00:00",
        )
        // Monday 10:00 AM
        val now = ZonedDateTime.of(LocalDate.of(2026, 6, 15), LocalTime.of(10, 0), nyZone)
        val upcoming = MinyanScheduleCalculator.todayMinyanim(
            listOf(shacharis, mincha, maariv),
            lakewoodLat,
            lakewoodLng,
            now,
            upcomingOnly = true,
        )
        assertEquals(2, upcoming.size)
        assertEquals("mincha", upcoming[0].minyan.prayer)
        assertEquals(LocalTime.of(13, 30), upcoming[0].dateTime.toLocalTime())

        val next = MinyanScheduleCalculator.nextMinyan(
            listOf(shacharis, mincha, maariv),
            lakewoodLat,
            lakewoodLng,
            now,
        )
        assertNotNull(next)
        assertEquals("mincha", next!!.minyan.prayer)
        assertEquals(0, next.dayOffset)
    }

    @Test
    fun resolvesZmanBasedMinyanUsingKosherJava() {
        val minchaBeforeShkiah = Minyan(
            prayer = "mincha",
            days = listOf(0, 1, 2, 3, 4),
            timeType = "zman",
            zman = "sunset",
            offsetMinutes = -15,
        )
        val summerMonday = LocalDate.of(2026, 6, 15)
        val resolved = MinyanScheduleCalculator.resolveForDate(
            minchaBeforeShkiah,
            lakewoodLat,
            lakewoodLng,
            summerMonday,
            nyZone,
        )
        assertNotNull(resolved)
        // In Lakewood in mid-June, sunset is around 8:25 PM EDT, so -15 min is around 8:10 PM (20:xx)
        val hour = resolved!!.hour
        assertTrue("Expected evening hour around 20, got $hour", hour in 19..21)
    }

    @Test
    fun findsNextMinyanOnFollowingDayAfterLastMinyanToday() {
        val shacharis = Minyan(
            prayer = "shacharis",
            days = listOf(0, 1, 2, 3, 4, 5),
            timeType = "fixed",
            fixedTime = "07:00:00",
        )
        // Monday 11:00 PM
        val lateNight = ZonedDateTime.of(LocalDate.of(2026, 6, 15), LocalTime.of(23, 0), nyZone)
        val next = MinyanScheduleCalculator.nextMinyan(
            listOf(shacharis),
            lakewoodLat,
            lakewoodLng,
            lateNight,
        )
        assertNotNull(next)
        assertEquals(1, next!!.dayOffset)
        assertEquals(LocalTime.of(7, 0), next.dateTime.toLocalTime())
    }
}
