package app.parchment.lib.place

import app.parchment.lib.i18n.Translate
import app.parchment.types.OpeningHours
import app.parchment.types.OpeningTime
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The web's place-hours.test.ts. 2026-08-17 is a Monday. */
class PlaceHoursTest {
    private val mon = 1
    private val tue = 2
    private val sat = 6
    private val utc = ZoneId.of("UTC")

    private fun hours(vararg slots: OpeningTime, open24: Boolean = false, permanently: Boolean = false, temporarily: Boolean = false, raw: String? = null) =
        OpeningHours(slots.toList(), open24, permanently, temporarily, rawText = raw)

    private fun status(h: OpeningHours?, at: String, zone: String = "UTC") =
        resolveOpeningStatus(h, zone, Instant.parse(at), utc)

    private fun isOpen(h: OpeningHours?, at: String, zone: String = "UTC") = status(h, at, zone)?.isOpen

    private val bar = hours(OpeningTime(sat, "22:00", "02:00"))
    private val shop = hours(OpeningTime(mon, "09:00", "17:00"), OpeningTime(tue, "09:00", "17:00"))

    @Test fun `overnight span is open before and after midnight, closed outside it`() {
        assertEquals(true, isOpen(bar, "2026-08-22T23:30:00Z"))
        assertEquals(true, isOpen(bar, "2026-08-23T01:00:00Z"))
        assertEquals(false, isOpen(bar, "2026-08-23T02:30:00Z"))
        assertEquals(false, isOpen(bar, "2026-08-22T21:00:00Z"))
        assertEquals("02:00", status(bar, "2026-08-22T23:30:00Z")?.closesAt)
    }

    @Test fun `ordinary spans`() {
        assertEquals(true, isOpen(shop, "2026-08-17T12:00:00Z"))
        status(shop, "2026-08-17T08:00:00Z")!!.let {
            assertFalse(it.isOpen)
            assertEquals("09:00", it.opensAt)
            assertNull(it.opensDay)
        }
        status(shop, "2026-08-17T18:00:00Z")!!.let {
            assertEquals("09:00", it.opensAt)
            assertEquals(tue, it.opensDay)
        }
        assertEquals(mon, status(hours(OpeningTime(mon, "09:00", "17:00")), "2026-08-23T20:00:00Z")?.opensDay)
        assertEquals(false, isOpen(shop, "2026-08-17T17:00:00Z"))
    }

    @Test fun `the place clock decides`() {
        val tokyo = hours(OpeningTime(mon, "09:00", "17:00"))
        assertEquals(true, isOpen(tokyo, "2026-08-17T03:00:00Z", "Asia/Tokyo"))
        assertEquals(false, isOpen(tokyo, "2026-08-17T03:00:00Z", "America/New_York"))
    }

    @Test fun `non-schedule states short-circuit`() {
        assertEquals(OpeningState.Open24x7, status(hours(open24 = true), "2026-08-17T12:00:00Z")?.state)
        assertEquals(OpeningState.PermanentlyClosed, status(hours(permanently = true), "2026-08-17T12:00:00Z")?.state)
        assertEquals(OpeningState.TemporarilyClosed, status(hours(temporarily = true), "2026-08-17T12:00:00Z")?.state)
        assertNull(status(hours(), "2026-08-17T12:00:00Z"))
        assertNull(status(null, "2026-08-17T12:00:00Z"))
    }

    @Test fun `hours that meet at midnight`() {
        val late = hours(OpeningTime(mon, "18:00", "00:00"), OpeningTime(tue, "00:00", "02:00"))
        assertEquals("02:00", status(late, "2026-08-17T20:00:00Z")?.closesAt)
        val always = hours(*(0..6).map { OpeningTime(it, "00:00", "00:00") }.toTypedArray())
        assertEquals(OpeningState.Open24x7, status(always, "2026-08-17T20:00:00Z")?.state)
    }

    @Test fun `timezone notice`() {
        val now = Instant.parse("2026-08-17T03:00:00Z")
        assertNull(getTimezoneDifference("America/New_York", now, ZoneId.of("America/New_York")))
        assertNull(getTimezoneDifference("America/Detroit", now, ZoneId.of("America/New_York")))
        val notice = getTimezoneDifference("Asia/Tokyo", now, ZoneId.of("America/New_York"), Locale.US)!!
        assertEquals("12:00 PM", notice.localTime)
        assertEquals("GMT+9", notice.label)
        assertNull(getTimezoneDifference(null, now))
        assertNull(getTimezoneDifference("Not/AZone", now))
    }

    @Test fun `raw expression on one line`() {
        assertEquals("Apr-Oct Mo-Su 09:00-18:00 · Nov-Mar 10:00-16:00", formatRawHours(hours(raw = "Apr-Oct Mo-Su 09:00-18:00; Nov-Mar 10:00-16:00")))
        assertEquals("Temporarily closed", formatRawHours(hours(raw = "\"Temporarily closed\"")))
        assertEquals("", formatRawHours(hours()))
        assertEquals("", formatRawHours(null))
    }

    private val t: Translate = Translate { key, args, _ -> if (args.isEmpty()) key else "$key ${args.entries.joinToString(",", "{", "}") { "\"${it.key}\":\"${it.value}\"" }}" }

    @Test fun `describes the status`() {
        assertEquals(
            OpeningStatusText("place.hours.openNow", "place.hours.closesAt {\"time\":\"5 PM\"}"),
            describeOpeningStatus(OpeningStatus(true, OpeningState.Open, closesAt = "17:00"), t, Locale.US),
        )
        assertEquals("place.hours.opensAt {\"time\":\"9:30 AM\"}", describeOpeningStatus(OpeningStatus(false, OpeningState.OpensLater, opensAt = "09:30"), t, Locale.US).text)
        assertEquals(
            "place.hours.opensDay {\"day\":\"place.hours.days.1\",\"time\":\"9 AM\"}",
            describeOpeningStatus(OpeningStatus(false, OpeningState.OpensLater, opensAt = "09:00", opensDay = 1), t, Locale.US).text,
        )
        assertEquals("place.hours.open247", describeOpeningStatus(OpeningStatus(true, OpeningState.Open24x7), t).text)
        assertEquals("place.hours.permanentlyClosed", describeOpeningStatus(OpeningStatus(false, OpeningState.PermanentlyClosed), t).text)
        assertEquals("Open now · Closes 5 PM", openingStatusLine(OpeningStatusText("Open now", "Closes 5 PM")))
        assertEquals("Closed", openingStatusLine(OpeningStatusText("Closed", null)))
    }

    @Test fun `acceptance - open 9 to 17 at noon and at 7`() {
        val nine = hours(OpeningTime(mon, "09:00", "17:00"))
        val noon = describeOpeningStatus(status(nine, "2026-08-17T12:00:00Z")!!, t, Locale.US)
        assertEquals("place.hours.closesAt {\"time\":\"5 PM\"}", noon.detail)
        val early = describeOpeningStatus(status(nine, "2026-08-17T07:00:00Z")!!, t, Locale.US)
        assertEquals("place.hours.opensAt {\"time\":\"9 AM\"}", early.text)
    }

    @Test fun `follows the locale and the 24-hour setting`() {
        assertEquals("17:00", formatClockTime("17:00", omitZeroMinutes = true, locale = Locale.US, use24Hour = true))
        assertEquals("17:00", formatClockTime("17:00", omitZeroMinutes = true, locale = Locale.forLanguageTag("es-ES")))
        assertTrue(formatClockTime("09:30", omitZeroMinutes = true, locale = Locale.US).startsWith("9:30"))
    }
}
