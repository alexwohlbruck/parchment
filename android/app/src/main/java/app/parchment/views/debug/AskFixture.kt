package app.parchment.views.debug

import android.content.Context
import app.parchment.lib.api.NetworkErrorKind
import app.parchment.lib.api.NetworkException
import app.parchment.lib.ask.FIND_ON_WEB_SKILL
import app.parchment.services.ask.AskBackend
import app.parchment.types.AskAccess
import app.parchment.types.AskCitation
import app.parchment.types.AskEvent
import app.parchment.types.AskQuota
import app.parchment.types.AskRequest
import app.parchment.types.AskSource
import app.parchment.types.AskStep
import app.parchment.types.IntentCategory
import app.parchment.types.IsochroneGeometry
import app.parchment.types.Place
import app.parchment.types.QueryIntent
import java.time.Instant
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * `--es ask-fixture <scenario>` (debug): Ask answers from a stand-in stream citing production places in Charlotte
 * (`assets/ask-fixture.json`, debug builds only), for the spec's screenshots. Scenarios: `answer` (the default), `reach`,
 * `web`, `stall`, `error`, `quota`, `locked`, `off`, `unconfigured` and `own`.
 */
class AskFixture(context: Context, private val scenario: String) : AskBackend {
    @Serializable
    private class Data(val places: List<Place>, val reach: IsochroneGeometry)

    private val data = context.assets.open("ask-fixture.json").use {
        Json { ignoreUnknownKeys = true }.decodeFromString(Data.serializer(), it.readBytes().decodeToString())
    }
    private val resetsAt = Instant.now().atOffset(ZoneOffset.UTC).plusMonths(1).withDayOfMonth(1).truncatedTo(ChronoUnit.DAYS).toInstant().toString()

    override suspend fun access(): AskAccess {
        delay(300)
        return when (scenario) {
            "locked" -> AskAccess.NotPermitted
            "off" -> AskAccess.TurnedOff
            "unconfigured" -> AskAccess.NotConfigured
            "quota" -> AskAccess.QuotaExceeded(5, resetsAt)
            "own" -> AskAccess.Own
            else -> AskAccess.System(AskQuota(46, 50, 4, resetsAt))
        }
    }

    override fun events(request: AskRequest): Flow<AskEvent> = flow {
        when {
            request.skill == FIND_ON_WEB_SKILL || scenario == "web" -> web(request.question)
            request.history != null -> followUp()
            scenario == "reach" -> reach()
            else -> answer()
        }
    }

    private suspend fun FlowCollector<AskEvent>.step(id: String, tool: String, label: String, detail: String? = null, found: Int? = null, ms: Long = 900) {
        emit(AskEvent.Step(AskStep(id, tool, label, detail, AskStep.RUNNING)))
        delay(ms)
        if (scenario == "stall" && id == "2") awaitCancellation()
        emit(AskEvent.Step(AskStep(id, tool, label, detail, AskStep.DONE, found)))
    }

    private val places get() = data.places
    private fun name(index: Int) = places[index].name?.value.orEmpty()

    private suspend fun FlowCollector<AskEvent>.answer() {
        delay(600)
        step("1", "find_places", "Searching", "quiet coffee shops with seating", found = 12)
        if (scenario == "error") throw NetworkException(NetworkErrorKind.Offline)
        step("2", "get_place", "Checking details", "${name(0)}, ${name(1)}, ${name(2)}", found = 3, ms = 1_200)
        emit(
            AskEvent.Answer(
                text = "${name(0)} is calm with long tables, and ${name(1)} has outlets at most seats. ${name(2)} opens earliest if you start before 8.",
                places = listOf(
                    AskCitation(places[0], "Quiet on weekday mornings, with big tables for laptops"),
                    AskCitation(places[1], "Plenty of outlets and a back room that stays calm"),
                    AskCitation(places[2], "Opens at 6:30, before the rush"),
                ),
                browse = QueryIntent(QueryIntent.BROWSE, IntentCategory("amenity/cafe", "Cafés")),
                followUps = listOf("Which of these opens earliest?", "Any with outdoor seating?", "Which has the best Wi-Fi?"),
                sources = listOf(
                    AskSource("https://www.charlotteobserver.com/living/food-drink/", "Charlotte Observer"),
                    AskSource("https://www.reddit.com/r/Charlotte/", "r/Charlotte"),
                ),
            ),
        )
    }

    private suspend fun FlowCollector<AskEvent>.followUp() {
        step("1", "get_place", "Checking details", name(2), found = 1, ms = 1_400)
        emit(AskEvent.Answer("${name(2)} opens first, at 6:30 on weekdays.", listOf(AskCitation(places[2], "Opens at 6:30 on weekdays")), null, null, null))
    }

    private suspend fun FlowCollector<AskEvent>.reach() {
        step("1", "places_within_reach", "Finding places within a 10 minute walk", "walk · 10 min", found = 8)
        emit(AskEvent.Reach(data.reach))
        step("2", "find_places", "Searching", "coffee", found = 2)
        emit(
            AskEvent.Answer(
                "${name(0)} and ${name(1)} are both under 10 minutes on foot.",
                listOf(AskCitation(places[0], "About 6 minutes away"), AskCitation(places[1], "About 9 minutes away")),
                null, listOf("Which is quieter?"), null,
            ),
        )
    }

    private suspend fun FlowCollector<AskEvent>.web(query: String) {
        emit(AskEvent.Step(AskStep("1", "find_place_on_web", "Looking it up on the web", query, AskStep.RUNNING)))
        delay(900)
        val found = places[0]
        emit(AskEvent.Draft("lookup-1", found.copy(geometry = null)))
        delay(900)
        emit(AskEvent.Draft("lookup-1", found))
        delay(2_500)
        emit(AskEvent.Step(AskStep("1", "find_place_on_web", "Looking it up on the web", query, AskStep.DONE, 1)))
        emit(AskEvent.Answer("Found ${name(0)} on its own site.", listOf(AskCitation(found, "Its site lists this address")), null, null, null))
    }
}
