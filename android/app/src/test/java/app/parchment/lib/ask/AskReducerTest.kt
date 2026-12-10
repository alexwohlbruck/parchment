package app.parchment.lib.ask

import app.parchment.types.AskCitation
import app.parchment.types.AskEvent
import app.parchment.types.AskExchange
import app.parchment.types.AskStatus
import app.parchment.types.AskStep
import app.parchment.types.AttributedValue
import app.parchment.types.Place
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** `ask.store.test.ts`: the reducer, and the 12-turn history trim. */
class AskReducerTest {
    private val now = 100L
    private fun step(id: String, status: String) = AskStep(id, "find_places", id, status = status)
    private fun place(id: String) = Place(id, name = AttributedValue(id.uppercase(), "osm"))
    private val started = startExchange(emptyList(), "q", null, null, null, followUp = false, now = now)
    private fun List<AskExchange>.apply(event: AskEvent) = applyAskEvent(this, event, now)
    private fun answer(text: String, places: List<AskCitation> = emptyList()) = AskEvent.Answer(text, places, null, listOf("more?"), null)

    @Test
    fun `replaces a step with the same id`() {
        val exchanges = started.apply(AskEvent.Step(step("a", AskStep.RUNNING))).apply(AskEvent.Step(step("a", AskStep.DONE)))
            .apply(AskEvent.Step(step("b", AskStep.RUNNING)))
        assertEquals(listOf(AskStep.DONE, AskStep.RUNNING), exchanges.last().steps.map { it.status })
    }

    @Test
    fun `sets and drops drafts, and the answer clears them`() {
        var exchanges = started.apply(AskEvent.Draft("d1", place("web/1"))).apply(AskEvent.Draft("d2", place("web/2"))).apply(AskEvent.Draft("d1", null))
        assertEquals(listOf("d2"), exchanges.last().drafts.map { it.first })
        exchanges = exchanges.apply(answer("hi"))
        assertTrue(exchanges.last().drafts.isEmpty())
        assertEquals("hi", exchanges.last().text)
    }

    @Test
    fun `finishes only from running, and an error fails`() {
        val failed = started.apply(AskEvent.Error("boom"))
        assertEquals(AskStatus.Error, failed.last().status)
        assertEquals("boom", failed.last().error)
        assertEquals(AskStatus.Error, failed.apply(AskEvent.Done).last().status)
        assertEquals(AskStatus.Done, started.apply(AskEvent.Done).last().status)
        assertEquals(now, started.apply(AskEvent.Done).last().finishedAt)
    }

    @Test
    fun `a follow-up appends and a new question replaces`() {
        val followed = startExchange(started, "next", null, null, null, followUp = true, now = now)
        assertEquals(listOf("q", "next"), followed.map { it.question })
        assertEquals(listOf("new"), startExchange(followed, "new", null, null, null, followUp = false, now = now).map { it.question })
    }

    @Test
    fun `keeps the last twelve turns of finished exchanges`() {
        var exchanges = emptyList<AskExchange>()
        repeat(8) { i ->
            exchanges = startExchange(exchanges, "q$i", null, null, null, followUp = true, now = now)
                .apply(answer("a$i", listOf(AskCitation(place("osm/node/$i"))))).apply(AskEvent.Done)
        }
        exchanges = startExchange(exchanges, "running", null, null, null, followUp = true, now = now)
        val history = askHistory(exchanges)
        assertEquals(12, history.size)
        assertEquals("q2", history.first().content)
        assertEquals("a7\nOSM/NODE/7 (osm/node/7)", history.last().content)
    }
}
