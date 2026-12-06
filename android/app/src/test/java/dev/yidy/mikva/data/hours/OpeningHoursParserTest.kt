package dev.yidy.mikva.data.hours

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class OpeningHoursParserTest {

    private val json = Json

    @Test
    fun parsesStandardOsmHoursAndEvaluatesOpenNow() {
        val el = json.parseToJsonElement(""""Mo-Sa 06:00-22:00; Su off"""")
        val parsed = OpeningHoursParser.parse(el)
        assertNotNull(parsed)
        parsed!!

        assertEquals(7, parsed.days.size)
        assertEquals(DaySchedule.Closed, parsed.days[Weekday.SUNDAY])
        for (day in listOf(
            Weekday.MONDAY,
            Weekday.TUESDAY,
            Weekday.WEDNESDAY,
            Weekday.THURSDAY,
            Weekday.FRIDAY,
            Weekday.SATURDAY,
        )) {
            val sched = parsed.days[day] as DaySchedule.Open
            assertEquals("06:00–22:00", sched.format(he = false))
        }
        assertTrue(parsed.extraNotes.isEmpty())

        val zone = ZoneId.of("America/New_York")
        // Monday 10:00 -> open
        assertEquals(true, OpeningHoursParser.isOpenNow(parsed, ZonedDateTime.of(2026, 12, 7, 10, 0, 0, 0, zone)))
        // Monday 22:00 -> closed (end exclusive)
        assertEquals(false, OpeningHoursParser.isOpenNow(parsed, ZonedDateTime.of(2026, 12, 7, 22, 0, 0, 0, zone)))
        // Sunday 12:00 -> closed
        assertEquals(false, OpeningHoursParser.isOpenNow(parsed, ZonedDateTime.of(2026, 12, 6, 12, 0, 0, 0, zone)))
    }

    @Test
    fun parsesComplexOsmWithMidnightOvernightAndSolarSunset() {
        val raw = "Su-We 12:00-24:00; Th 12:00-01:00; Fr 08:00-(sunset-02:48); Sa off"
        val parsed = OpeningHoursParser.parse(JsonPrimitive(raw))
        assertNotNull(parsed)
        parsed!!

        assertEquals(7, parsed.days.size)
        assertTrue(parsed.extraNotes.isEmpty())

        // Su-We 12:00-24:00
        for (day in listOf(Weekday.SUNDAY, Weekday.MONDAY, Weekday.TUESDAY, Weekday.WEDNESDAY)) {
            assertEquals("12:00–24:00", parsed.days[day]?.format(he = false))
        }
        // Th 12:00-01:00
        assertEquals("12:00–01:00", parsed.days[Weekday.THURSDAY]?.format(he = false))
        // Fr 08:00-(sunset-02:48)
        val fri = parsed.days[Weekday.FRIDAY] as DaySchedule.Open
        assertEquals(1, fri.ranges.size)
        assertEquals(ParsedTimePoint.Fixed(8 * 60), fri.ranges[0].start)
        assertEquals(ParsedTimePoint.Solar(SolarEvent.SUNSET, -168), fri.ranges[0].end)
        assertEquals("08:00–2h 48m before sunset", fri.format(he = false))
        assertTrue(fri.format(he = true).contains("לפני השקיעה"))
        // Sa off
        assertEquals(DaySchedule.Closed, parsed.days[Weekday.SATURDAY])

        val zone = ZoneId.of("America/New_York")
        // Sunday 23:30 -> open (12:00-24:00)
        assertEquals(true, OpeningHoursParser.isOpenNow(parsed, ZonedDateTime.of(2026, 12, 6, 23, 30, 0, 0, zone)))
        // Thursday 23:45 -> open (overnight 12:00-01:00)
        assertEquals(true, OpeningHoursParser.isOpenNow(parsed, ZonedDateTime.of(2026, 12, 10, 23, 45, 0, 0, zone)))
        // Friday 00:30 -> STILL OPEN via Thursday spillover!
        assertEquals(true, OpeningHoursParser.isOpenNow(parsed, ZonedDateTime.of(2026, 12, 11, 0, 30, 0, 0, zone)))
        // Friday 01:05 -> closed
        assertEquals(false, OpeningHoursParser.isOpenNow(parsed, ZonedDateTime.of(2026, 12, 11, 1, 5, 0, 0, zone)))
        // Friday 07:30 -> closed (even without coordinates, strictly before 08:00)
        assertEquals(false, OpeningHoursParser.isOpenNow(parsed, ZonedDateTime.of(2026, 12, 11, 7, 30, 0, 0, zone)))
        // Friday 10:00 in Lakewood NJ (winter sunset ~16:30, sunset-2:48 ~13:42) -> open!
        assertEquals(
            true,
            OpeningHoursParser.isOpenNow(
                parsed = parsed,
                now = ZonedDateTime.of(2026, 12, 11, 10, 0, 0, 0, zone),
                lat = 40.0979,
                lng = -74.2179,
            )
        )
        // Friday 15:00 in Lakewood NJ (after sunset-2:48) -> closed!
        assertEquals(
            false,
            OpeningHoursParser.isOpenNow(
                parsed = parsed,
                now = ZonedDateTime.of(2026, 12, 11, 15, 0, 0, 0, zone),
                lat = 40.0979,
                lng = -74.2179,
            )
        )
        // Friday 10:00 without coordinates -> null (unknown solar close)
        assertNull(OpeningHoursParser.isOpenNow(parsed, ZonedDateTime.of(2026, 12, 11, 10, 0, 0, 0, zone)))
    }

    @Test
    fun parses24x7AndMultiRangeAndWraparoundAndOverrides() {
        val always = OpeningHoursParser.parse(JsonPrimitive("24/7"))!!
        assertTrue(always.is24x7)
        assertEquals(7, always.days.size)
        assertEquals(true, OpeningHoursParser.isOpenNow(always))

        val multi = OpeningHoursParser.parse(
            JsonPrimitive("Fr-Mo 09:00-13:00, 15:00-19:00; Sa off; PH off")
        )!!
        assertEquals("09:00–13:00, 15:00–19:00", multi.days[Weekday.FRIDAY]?.format(false))
        assertEquals(DaySchedule.Closed, multi.days[Weekday.SATURDAY]) // later rule wins
        assertEquals("09:00–13:00, 15:00–19:00", multi.days[Weekday.SUNDAY]?.format(false))
        assertEquals("09:00–13:00, 15:00–19:00", multi.days[Weekday.MONDAY]?.format(false))
        assertEquals(listOf("PH off"), multi.extraNotes)
    }

    @Test
    fun neverCrashesOnNullEmptyOrOddInputs() {
        assertNull(OpeningHoursParser.parse(null))
        assertNull(OpeningHoursParser.parse(JsonNull))
        assertNull(OpeningHoursParser.parse(json.parseToJsonElement("{}")))
        assertNull(OpeningHoursParser.parse(JsonPrimitive("")))
        assertNull(OpeningHoursParser.parse(JsonPrimitive("   ")))
        assertNull(OpeningHoursParser.parse(JsonPrimitive("null")))
        assertNull(OpeningHoursParser.parse(json.parseToJsonElement("[]")))

        val freeText = OpeningHoursParser.parse(JsonPrimitive("Call ahead for appointment"))!!
        assertFalse(freeText.hasStructuredDays)
        assertEquals(listOf("Call ahead for appointment"), freeText.extraNotes)
        assertNull(OpeningHoursParser.isOpenNow(freeText))

        val weird = OpeningHoursParser.parse(JsonPrimitive("Apr-Oct Mo-Fr 09:00-17:00; ;; ; ???"))!!
        assertTrue(weird.extraNotes.isNotEmpty())
        assertNull(OpeningHoursParser.isOpenNow(weird))

        // Partial schedule: Sunday only -> Tuesday should return null (unknown), not false
        val partial = OpeningHoursParser.parse(
            json.parseToJsonElement("""{"sunday":{"open":"09:00","close":"17:00","closed":false}}""")
        )!!
        val zone = ZoneId.of("UTC")
        assertEquals(true, OpeningHoursParser.isOpenNow(partial, ZonedDateTime.of(2026, 12, 6, 12, 0, 0, 0, zone)))
        assertNull(OpeningHoursParser.isOpenNow(partial, ZonedDateTime.of(2026, 12, 8, 12, 0, 0, 0, zone)))
    }

    @Test
    fun weeklyHoursDraftSerializesToWebsiteJsonShapeAndCopiesToWeekdays() {
        val draft = WeeklyHoursDraft()
            .withDay(Weekday.SUNDAY, DayHoursDraft(open = "08:30", close = "18:00", closed = false))
            .copyDayToWeekdays(Weekday.SUNDAY)
            .withDay(Weekday.FRIDAY, DayHoursDraft(open = "08:30", close = "14:00", closed = false))
            .withDay(Weekday.SATURDAY, DayHoursDraft(closed = true))

        assertNull(draft.validate())
        val obj = draft.toJsonObject()
        assertEquals(
            setOf("sunday", "monday", "tuesday", "wednesday", "thursday", "friday", "saturday"),
            obj.keys,
        )
        for (key in listOf("sunday", "monday", "tuesday", "wednesday", "thursday")) {
            val dayObj = obj[key]!!.jsonObject
            assertEquals("08:30", dayObj["open"]!!.jsonPrimitive.content)
            assertEquals("18:00", dayObj["close"]!!.jsonPrimitive.content)
            assertFalse(dayObj["closed"]!!.jsonPrimitive.boolean)
        }
        val friObj = obj["friday"]!!.jsonObject
        assertEquals("08:30", friObj["open"]!!.jsonPrimitive.content)
        assertEquals("14:00", friObj["close"]!!.jsonPrimitive.content)
        val satObj = obj["saturday"]!!.jsonObject
        assertTrue(satObj["closed"]!!.jsonPrimitive.boolean)
        assertFalse(satObj.containsKey("open"))

        // Round-trip via parser back to editable draft
        val parsed = OpeningHoursParser.parse(obj)!!
        val roundTripped = parsed.toEditableDraft()
        assertEquals("08:30", roundTripped.get(Weekday.WEDNESDAY).open)
        assertEquals("18:00", roundTripped.get(Weekday.WEDNESDAY).close)
        assertTrue(roundTripped.get(Weekday.SATURDAY).closed)

        // Incomplete day fails validation
        val bad = WeeklyHoursDraft().withDay(Weekday.MONDAY, DayHoursDraft(open = "09:00", close = ""))
        assertEquals(HoursValidationError.INCOMPLETE_DAY, bad.validate())
    }
}
