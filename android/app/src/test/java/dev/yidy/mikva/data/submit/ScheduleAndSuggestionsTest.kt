package dev.yidy.mikva.data.submit

import dev.yidy.mikva.data.auth.UnauthorizedException
import dev.yidy.mikva.data.hours.DayHoursDraft
import dev.yidy.mikva.data.hours.Weekday
import dev.yidy.mikva.data.hours.WeeklyHoursDraft
import dev.yidy.mikva.data.model.Minyan
import dev.yidy.mikva.data.network.SupabaseApi
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ScheduleAndSuggestionsTest {

    private val json = Json

    @Test
    fun minyanScheduleJsonMatchesReplaceMinyanimAndCheckConstraint() {
        val drafts = listOf(
            MinyanDraft(
                id = "1",
                prayer = "shacharis",
                days = setOf(4, 0, 2, 1, 3),
                timeType = "fixed",
                fixedTime = "07:15",
                notes = "  Main sanctuary  ",
            ),
            MinyanDraft(
                id = "2",
                prayer = "mincha",
                days = setOf(0, 1, 2, 3, 4),
                timeType = "zman",
                zman = "sunset",
                offsetMinutes = 15,
                before = true,
                notes = "   ",
            ),
            MinyanDraft(
                id = "3",
                prayer = "kabbalas_shabbos",
                days = setOf(5),
                timeType = "zman",
                zman = "plag",
                offsetMinutes = 10,
                before = false,
                notes = "Early Shabbos",
            ),
        )

        assertNull(MinyanScheduleBuilder.validate(drafts))

        val rpcBody = MinyanScheduleBuilder.buildReplaceMinyanimBody("place-uuid-1", drafts)
        assertEquals("place-uuid-1", rpcBody["p_place"]!!.jsonPrimitive.content)
        val schedule = rpcBody["p_schedule"]!!.jsonArray
        assertEquals(3, schedule.size)

        val r0 = schedule[0].jsonObject
        assertEquals("shacharis", r0["prayer"]!!.jsonPrimitive.content)
        assertEquals(listOf(0, 1, 2, 3, 4), r0["days"]!!.jsonArray.map { it.jsonPrimitive.int })
        assertEquals("fixed", r0["time_type"]!!.jsonPrimitive.content)
        assertEquals("07:15", r0["fixed_time"]!!.jsonPrimitive.content)
        assertEquals(JsonNull, r0["zman"])
        assertEquals(0, r0["offset_minutes"]!!.jsonPrimitive.int)
        assertEquals("Main sanctuary", r0["notes"]!!.jsonPrimitive.content)

        val r1 = schedule[1].jsonObject
        assertEquals("mincha", r1["prayer"]!!.jsonPrimitive.content)
        assertEquals("zman", r1["time_type"]!!.jsonPrimitive.content)
        assertEquals(JsonNull, r1["fixed_time"])
        assertEquals("sunset", r1["zman"]!!.jsonPrimitive.content)
        assertEquals(-15, r1["offset_minutes"]!!.jsonPrimitive.int)
        assertEquals(JsonNull, r1["notes"])

        val r2 = schedule[2].jsonObject
        assertEquals("kabbalas_shabbos", r2["prayer"]!!.jsonPrimitive.content)
        assertEquals(listOf(5), r2["days"]!!.jsonArray.map { it.jsonPrimitive.int })
        assertEquals("plag", r2["zman"]!!.jsonPrimitive.content)
        assertEquals(10, r2["offset_minutes"]!!.jsonPrimitive.int)
        assertEquals("Early Shabbos", r2["notes"]!!.jsonPrimitive.content)
    }

    @Test
    fun minyanToDraftsRoundTripsNegativeOffsetAndSeconds() {
        val rows = listOf(
            Minyan(
                id = "m1",
                prayer = "maariv",
                days = listOf(0, 1, 2, 3, 4),
                timeType = "fixed",
                fixedTime = "21:30:00",
                notes = "Beis medrash",
            ),
            Minyan(
                id = "m2",
                prayer = "vasikin",
                days = listOf(0, 1, 2, 3, 4, 5),
                timeType = "zman",
                zman = "sunrise",
                offsetMinutes = -25,
            ),
        )
        val drafts = MinyanScheduleBuilder.toDrafts(rows)
        assertEquals("21:30", drafts[0].fixedTime)
        assertEquals(25, drafts[1].offsetMinutes)
        assertTrue(drafts[1].before)
    }

    @Test
    fun minyanValidationMatchesDatabaseCheckFunction() {
        val noDays = MinyanDraft(prayer = "shacharis", days = emptySet(), timeType = "fixed", fixedTime = "07:00")
        assertEquals(MinyanDraftProblem.NO_DAYS, MinyanScheduleBuilder.draftProblem(noDays))

        val badTime = MinyanDraft(prayer = "shacharis", days = setOf(0), timeType = "fixed", fixedTime = "25:00")
        assertEquals(MinyanDraftProblem.INVALID_FIXED_TIME, MinyanScheduleBuilder.draftProblem(badTime))

        val badZman = MinyanDraft(prayer = "mincha", days = setOf(0), timeType = "zman", zman = "midnight")
        assertEquals(MinyanDraftProblem.INVALID_ZMAN, MinyanScheduleBuilder.draftProblem(badZman))

        val badOffset = MinyanDraft(prayer = "mincha", days = setOf(0), timeType = "zman", zman = "sunset", offsetMinutes = 181)
        assertEquals(MinyanDraftProblem.INVALID_OFFSET, MinyanScheduleBuilder.draftProblem(badOffset))

        val tooMany = List(61) { MinyanScheduleBuilder.newDefaultDraft() }
        assertEquals(MinyanScheduleError.TOO_MANY_ROWS, MinyanScheduleBuilder.validate(tooMany))

        val tooLongNote = "a".repeat(1001)
        assertEquals(MinyanScheduleError.NOTE_TOO_LONG, MinyanScheduleBuilder.validate(emptyList(), tooLongNote))
    }

    @Test
    fun hoursSuggestionBuilderUsesMissingOrOutdatedTypeAndCorrectColumns() {
        val newHours = WeeklyHoursDraft()
            .withDay(Weekday.SUNDAY, DayHoursDraft(open = "09:00", close = "17:00"))
            .withDay(Weekday.SATURDAY, DayHoursDraft(closed = true))

        // Missing when old hours is null or {}
        val missingBody = HoursSuggestionBuilder.buildHoursCorrectionBody(
            placeId = "place-1",
            currentHours = json.parseToJsonElement("{}"),
            newHours = newHours,
        )
        assertEquals("place-1", missingBody["mikvah_id"]!!.jsonPrimitive.content)
        assertEquals("missing_info", missingBody["type"]!!.jsonPrimitive.content)
        assertEquals("hours_of_operation", missingBody["field"]!!.jsonPrimitive.content)
        assertEquals(JsonNull, missingBody["current_value"])
        assertEquals("pending", missingBody["status"]!!.jsonPrimitive.content)
        assertEquals("Hours from the Android app", missingBody["description"]!!.jsonPrimitive.content)
        val suggestedJson = json.parseToJsonElement(missingBody["suggested_value"]!!.jsonPrimitive.content).jsonObject
        assertEquals("09:00", suggestedJson["sunday"]!!.jsonObject["open"]!!.jsonPrimitive.content)

        // Outdated when old hours is an OSM string or non-empty JSON object
        val outdatedBody = HoursSuggestionBuilder.buildHoursCorrectionBody(
            placeId = "place-2",
            currentHours = JsonPrimitive("Mo-Sa 06:00-22:00; Su off"),
            newHours = newHours,
            note = "Summer hours",
        )
        assertEquals("outdated_info", outdatedBody["type"]!!.jsonPrimitive.content)
        assertEquals(""""Mo-Sa 06:00-22:00; Su off"""", outdatedBody["current_value"]!!.jsonPrimitive.content)
        assertEquals("Hours from the Android app — Summer hours", outdatedBody["description"]!!.jsonPrimitive.content)
    }

    @Test
    fun supabaseApiSendsReplaceMinyanimAndSuggestionsWithProperHeadersAnd401() = runTest {
        var lastUrl = ""
        var lastMethod = ""
        var lastAuth = ""
        var lastPrefer = ""
        var lastBody = ""
        var nextCode = 204
        var nextResp = ""

        val client = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val req = chain.request()
                lastUrl = req.url.toString()
                lastMethod = req.method
                lastAuth = req.header("Authorization").orEmpty()
                lastPrefer = req.header("Prefer").orEmpty()
                val buf = Buffer()
                req.body?.writeTo(buf)
                lastBody = buf.readUtf8()
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(nextCode)
                    .message("HTTP $nextCode")
                    .body(nextResp.toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()

        val api = SupabaseApi("https://example.supabase.co", "anon-k", client)

        // 1. replace_minyanim RPC
        val drafts = listOf(MinyanScheduleBuilder.newDefaultDraft())
        api.replaceMinyanim("shul-1", drafts, "jwt-1")
        assertEquals("POST", lastMethod)
        assertEquals("https://example.supabase.co/rest/v1/rpc/replace_minyanim", lastUrl)
        assertEquals("Bearer jwt-1", lastAuth)
        val rpcSent = json.parseToJsonElement(lastBody).jsonObject
        assertEquals("shul-1", rpcSent["p_place"]!!.jsonPrimitive.content)
        assertEquals(1, rpcSent["p_schedule"]!!.jsonArray.size)

        // 2. minyan_suggestions insert
        nextCode = 201
        val minyanSugBody = MinyanScheduleBuilder.buildMinyanSuggestionBody("shul-2", drafts, "Posted on door")
        api.submitMinyanSuggestion(minyanSugBody, "jwt-2")
        assertEquals("POST", lastMethod)
        assertEquals("https://example.supabase.co/rest/v1/minyan_suggestions", lastUrl)
        assertEquals("Bearer jwt-2", lastAuth)
        assertEquals("return=minimal", lastPrefer)
        val sugSent = json.parseToJsonElement(lastBody).jsonObject
        assertEquals("shul-2", sugSent["place_id"]!!.jsonPrimitive.content)
        assertEquals("Posted on door", sugSent["note"]!!.jsonPrimitive.content)

        // 3. corrections insert (must use Prefer: return=minimal because users can't SELECT corrections)
        val hoursDraft = WeeklyHoursDraft().withDay(Weekday.SUNDAY, DayHoursDraft(open = "09:00", close = "17:00"))
        val corrBody = HoursSuggestionBuilder.buildHoursCorrectionBody("place-3", null, hoursDraft)
        api.submitHoursCorrection(corrBody, "jwt-3")
        assertEquals("POST", lastMethod)
        assertEquals("https://example.supabase.co/rest/v1/corrections", lastUrl)
        assertEquals("Bearer jwt-3", lastAuth)
        assertEquals("return=minimal", lastPrefer)
        val corrSent = json.parseToJsonElement(lastBody).jsonObject
        assertEquals("place-3", corrSent["mikvah_id"]!!.jsonPrimitive.content)
        assertEquals("hours_of_operation", corrSent["field"]!!.jsonPrimitive.content)

        // 4. 401 maps to UnauthorizedException
        nextCode = 401
        nextResp = """{"message":"JWT expired"}"""
        try {
            api.submitHoursCorrection(corrBody, "expired-jwt")
            fail("Expected UnauthorizedException")
        } catch (_: UnauthorizedException) {
            // expected
        }
    }
}
