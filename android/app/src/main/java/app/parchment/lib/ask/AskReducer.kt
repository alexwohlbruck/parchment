package app.parchment.lib.ask

import app.parchment.types.AskEvent
import app.parchment.types.AskExchange
import app.parchment.types.AskPoint
import app.parchment.types.AskStatus
import app.parchment.types.AskTripPlan
import app.parchment.types.AskTurn

// `ask.store.ts`'s reducer as pure functions over the conversation.

/** The server accepts at most this many earlier turns. */
const val ASK_MAX_TURNS = 12

fun startExchange(
    exchanges: List<AskExchange>,
    question: String,
    skill: String?,
    placeId: String?,
    point: AskPoint?,
    followUp: Boolean,
    now: Long,
): List<AskExchange> {
    val exchange = AskExchange(question = question, startedAt = now, skill = skill, placeId = placeId, point = point)
    return if (followUp) exchanges + exchange else listOf(exchange)
}

/** Earlier finished exchanges as model turns, so a follow-up can refer back to them; the last 12. */
fun askHistory(exchanges: List<AskExchange>): List<AskTurn> = exchanges.filter { it.status == AskStatus.Done }.flatMap { exchange ->
    val cited = exchange.places.map { "${it.place.name?.value.orEmpty()} (${it.place.id})" }
    listOf(
        AskTurn("user", turnQuestion(exchange.question, exchange.skill)),
        AskTurn("assistant", (listOf(exchange.text) + cited).joinToString("\n")),
    )
}.takeLast(ASK_MAX_TURNS)

fun applyAskEvent(exchanges: List<AskExchange>, event: AskEvent, now: Long): List<AskExchange> {
    val current = exchanges.lastOrNull() ?: return exchanges
    val next = when (event) {
        is AskEvent.Step -> {
            val at = current.steps.indexOfFirst { it.id == event.step.id }
            current.copy(steps = if (at < 0) current.steps + event.step else current.steps.toMutableList().also { it[at] = event.step })
        }
        is AskEvent.Draft -> current.copy(
            drafts = current.drafts.filter { it.first != event.id } + listOfNotNull(event.place?.let { event.id to it }),
        )
        is AskEvent.Reach -> current.copy(reach = event.geometry)
        is AskEvent.Answer -> current.copy(
            text = event.text, places = event.places, drafts = emptyList(), browse = event.browse, followUps = event.followUps, sources = event.sources,
        )
        is AskEvent.Trip -> current.copy(trip = event.trip, plan = AskTripPlan.Planning)
        is AskEvent.Route -> current.copy(route = event.saved)
        is AskEvent.Canvas -> current.copy(canvas = event.saved)
        is AskEvent.Archived -> return exchanges
        is AskEvent.Error -> return failExchange(exchanges, event.message, now)
        AskEvent.Done -> {
            if (current.status != AskStatus.Running) return exchanges
            current.copy(status = AskStatus.Done, drafts = emptyList(), finishedAt = now)
        }
    }
    return exchanges.dropLast(1) + next
}

fun failExchange(exchanges: List<AskExchange>, message: String, now: Long): List<AskExchange> {
    val current = exchanges.lastOrNull() ?: return exchanges
    return exchanges.dropLast(1) + current.copy(status = AskStatus.Error, error = message, drafts = emptyList(), finishedAt = now)
}
