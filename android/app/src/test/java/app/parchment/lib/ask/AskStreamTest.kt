package app.parchment.lib.ask

import app.parchment.types.AskEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** `sse-events.test.ts`: frames split across reads, multi-line data, and frames the question skips. */
class AskStreamTest {
    @Test
    fun `emits each payload, including frames split across reads`() {
        val parser = SseParser()
        val payloads = parser.feed("event: step\ndata: {\"type\":\"step\",\"id\":\"1\"}\n\nevent: ans".toByteArray()) +
            parser.feed("wer\ndata: {\"type\":\"answer\"".toByteArray()) +
            parser.feed(",\"text\":\"hi\"}\r\n\r\n".toByteArray())
        assertEquals(listOf("""{"type":"step","id":"1"}""", """{"type":"answer","text":"hi"}"""), payloads)
    }

    @Test
    fun `joins multi-line data and keeps a character split across reads`() {
        val parser = SseParser()
        val bytes = "data: {\"type\":\"error\",\ndata: \"message\":\"café\"}\n\n".toByteArray()
        val cut = bytes.indexOf(0xC3.toByte()) + 1
        val payloads = parser.feed(bytes.copyOfRange(0, cut)) + parser.feed(bytes.copyOfRange(cut, bytes.size))
        assertEquals(listOf<AskEvent>(AskEvent.Error("café")), payloads.mapNotNull(::decodeAskEvent))
    }

    @Test
    fun `skips unknown types and JSON that won't decode`() {
        assertNull(decodeAskEvent("""{"type":"weather","at":{}}"""))
        assertNull(decodeAskEvent("""{"type":"trip","from":{}}"""))
        assertNull(decodeAskEvent("{nope"))
        assertEquals(AskEvent.Done, decodeAskEvent("""{"type":"done"}"""))
    }

    @Test
    fun `decodes an answer with its places, browse and follow-ups`() {
        val event = decodeAskEvent(
            """{"type":"answer","text":"Try Amélie's.","places":[{"place":{"id":"osm/node/1","name":{"value":"Amélie's","sourceId":"osm"}},"reason":"Open late"}],
               "browse":{"intent":"browse","category":{"id":"amenity/cafe","name":"Cafes"},"residual":""},"followUps":["Open now?"]}""",
        ) as AskEvent.Answer
        assertEquals("osm/node/1", event.places.single().place.id)
        assertEquals("Open late", event.places.single().reason)
        assertEquals("amenity/cafe", event.browse?.category?.id)
        assertEquals(listOf("Open now?"), event.followUps)
    }

    @Test
    fun `decodes the trip event`() {
        val trip = (decodeAskEvent(
            """{"type":"trip","from":{"lat":1,"lng":2,"here":true},"to":{"lat":3,"lng":4,"name":"Park"},"kind":"transit","lines":["A"],"tripIndex":0}""",
        ) as AskEvent.Trip).trip
        assertTrue(trip.from.here == true)
        assertEquals(listOf("A"), trip.lines)
        assertEquals(0, trip.tripIndex)
    }
}
