package app.parchment.lib.ask

import app.parchment.types.AskCitation
import app.parchment.types.AskEndpoint
import app.parchment.types.AskExchange
import app.parchment.types.AskStatus
import app.parchment.types.AskThread
import app.parchment.types.AskTrip
import app.parchment.types.AttributedValue
import app.parchment.types.Place
import app.parchment.types.PlacePhoto
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** `ask-threads.test.ts`: `savedThread`, `isThreadExpired` and `threadGroups`. */
class AskThreadsTest {
    private val now = 1_800_000_000_000L
    private val day = 86_400_000L

    private fun exchange(question: String, status: AskStatus = AskStatus.Done, trip: Boolean = false) = AskExchange(
        question = question,
        startedAt = now,
        text = "Answer to $question",
        places = listOf(AskCitation(Place("osm/node/1", name = AttributedValue("Cafe", "osm"), photos = listOf(AttributedValue(PlacePhoto(url = "https://p"), "x"))), "Quiet")),
        status = status,
        trip = if (trip) AskTrip(AskEndpoint(1.0, 2.0), AskEndpoint(3.0, 4.0), "transit", plan = buildJsonObject { put("trips", JsonArray(emptyList())) }) else null,
    )

    private fun thread(id: String, at: Long) = AskThread(buildJsonObject { put("id", id); put("title", id); put("at", at); put("exchanges", JsonArray(emptyList())) })

    @Test
    fun `keeps only answered exchanges, compacted, and a trip's ends`() {
        val saved = savedThread("t", now, listOf(exchange("one", trip = true), exchange("two", AskStatus.Error)), now)!!
        assertEquals("one", saved.title)
        val rows = saved.row["exchanges"] as JsonArray
        assertEquals(1, rows.size)
        val first = rows[0] as JsonObject
        val place = ((first["places"] as JsonArray)[0] as JsonObject)["place"] as JsonObject
        assertFalse("photos" in place)
        assertFalse("plan" in (first["trip"] as JsonObject))
        assertEquals(JsonNull, first["plan"])
        val restored = threadExchanges(saved).single()
        assertEquals("one", restored.question)
        assertEquals("Cafe", restored.places.single().place.name?.value)
        assertEquals("Quiet", restored.places.single().reason)
        assertEquals("transit", restored.trip?.kind)
        assertEquals("Answer to one", saved.snippet)
        assertNull(savedThread("t", now, listOf(exchange("x", AskStatus.Running)), now))
    }

    @Test
    fun `expires after the chosen days and never at zero`() {
        val old = thread("a", now - 2 * day)
        assertTrue(isThreadExpired(old, 1, now))
        assertFalse(isThreadExpired(old, 7, now))
        assertFalse(isThreadExpired(old, 0, now))
    }

    @Test
    fun `groups by local day, newest first`() {
        val zone = ZoneId.of("America/New_York")
        val today = LocalDate.ofInstant(java.time.Instant.ofEpochMilli(now), zone).atStartOfDay(zone).toInstant().toEpochMilli()
        val threads = listOf(
            thread("older", today - 40 * day), thread("today", today + 60_000), thread("yesterday", today - 3_600_000),
            thread("week", today - 3 * day), thread("month", today - 20 * day),
        )
        val groups = threadGroups(threads, now, zone)
        assertEquals(AskThreadGroup.entries.toList(), groups.map { it.first })
        assertEquals(listOf("today", "yesterday", "week", "month", "older"), groups.map { it.second.single().id })
    }
}
