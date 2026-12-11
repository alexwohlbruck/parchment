package app.parchment.stores.guidance

import app.parchment.lib.guidance.CandidateSet
import app.parchment.lib.guidance.PuckState
import app.parchment.lib.guidance.RunChoice
import app.parchment.lib.guidance.RunChoiceInput
import app.parchment.lib.guidance.TransitStage
import app.parchment.lib.guidance.exitStops
import app.parchment.lib.guidance.rideStops
import app.parchment.lib.guidance.runChoices
import app.parchment.lib.guidance.secondsToStop
import app.parchment.lib.guidance.stopKey
import app.parchment.lib.guidance.walksToStop
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

private const val REFRESH_MS = 30_000L

/** How far ahead the rider may look for a later run. */
private const val AHEAD_MS = 60 * 60_000.0

/** The runs the rider could take on ride [segmentIndex] instead of the booked one, while it can still be picked. */
data class RunChoices(
    val segmentIndex: Int? = null,
    val choices: List<RunChoice> = emptyList(),
    val loading: Boolean = false,
    val open: Boolean = false,
    /** The ride's stops by key, for naming where an early run lets the rider off. */
    val stopNames: Map<String, String> = emptyMap(),
)

/** The web's `useRunChoices`: fetched as soon as the ride is pickable and kept fresh while it is; opening the list refetches a stale one. */
internal class RunChoicesWatch(private val guidance: TransitGuidance) {
    private val host get() = guidance.host
    private var segmentIndex: Int? = null
    private var generation = -1
    private var set: CandidateSet? = null

    /** Walks to the destination from stops before the planned one, by stop key; null until fetched or when there is none. */
    private val walks = mutableMapOf<String, JsonObject?>()
    private var fetchedAt = 0L
    private var request = 0
    private var refresher: Job? = null
    private var toStopSec = 0.0

    fun clear() {
        refresher?.cancel()
        refresher = null
        segmentIndex = null
        set = null
        walks.clear()
    }

    fun tick(stage: TransitStage?, puck: PuckState) {
        val route = host.state.route
        val pickable = when {
            route == null -> null
            stage is TransitStage.ToStop -> stage.segmentIndex to secondsToStop(route, stage, puck.s)
            stage is TransitStage.Wait -> stage.segmentIndex to 0.0
            else -> null
        }
        toStopSec = pickable?.second ?: 0.0
        val index = pickable?.first
        if (index != segmentIndex || generation != guidance.generation) {
            clear()
            segmentIndex = index
            generation = guidance.generation
            guidance.update { it.copy(runs = RunChoices(segmentIndex = index)) }
            if (index != null) refresher = guidance.scope.launch {
                while (true) {
                    load()
                    delay(REFRESH_MS)
                }
            }
        }
        publish()
    }

    fun setOpen(open: Boolean) {
        guidance.update { it.copy(runs = it.runs.copy(open = open)) }
        if (open && guidance.now() - fetchedAt > REFRESH_MS) guidance.scope.launch { load() }
    }

    private suspend fun load() {
        val service = guidance.service ?: return
        val index = segmentIndex ?: return
        val segment = host.state.segments.getOrNull(index) ?: return
        val mine = ++request
        fetchedAt = guidance.now()
        guidance.update { it.copy(runs = it.runs.copy(loading = true)) }
        try {
            val nowMs = guidance.nowMs
            val fresh = service.boardingCandidates(segment, nowMs, nowMs + AHEAD_MS)
            if (mine == request && fresh != null) {
                set = fresh
                fetchWalks(index, fresh)
            }
        } finally {
            if (mine == request) guidance.update { it.copy(runs = it.runs.copy(loading = false)) }
            publish()
        }
    }

    private fun alightStop(index: Int): String? {
        val route = host.state.route ?: return null
        val input = host.inputs.getOrNull(index) ?: return null
        return rideStops(route, index, input).lastOrNull()?.key
    }

    /** The walk ending the leg after ride [index], when getting off early is an option at all. */
    private fun finalWalk(index: Int) = host.state.segments.let { segments ->
        segments.getOrNull(index + 1)?.takeIf { it.mode == "walking" && index + 2 == segments.size }
    }

    private fun fetchWalks(index: Int, set: CandidateSet) {
        val service = guidance.service ?: return
        val destination = finalWalk(index)?.geometry?.lastOrNull() ?: return
        val stops = host.inputs.getOrNull(index)?.intermediateStops.orEmpty().associateBy(::stopKey)
        for (key in exitStops(set, alightStop(index))) {
            val location = stops[key]?.location ?: continue
            if (key in walks) continue
            walks[key] = null
            guidance.scope.launch {
                val walk = service.walk(location, destination) ?: return@launch
                if (segmentIndex == index) {
                    walks[key] = walk
                    publish()
                }
            }
        }
    }

    private fun publish() {
        val index = segmentIndex
        val input = index?.let { host.inputs.getOrNull(it) }
        val route = host.state.route
        val set = set
        val choices = if (index == null || input == null || route == null || set == null) emptyList() else runChoices(
            RunChoiceInput(
                set = set,
                bookedTripId = input.tripId,
                bookedMs = input.startMs ?: 0.0,
                alightStop = alightStop(index),
                nowMs = guidance.nowMs,
                toStopSec = toStopSec,
                runFactor = if (walksToStop(route, index)) host.runPace else null,
                walkSec = finalWalk(index)?.duration,
                walks = walks.mapValues { (_, walk) -> (walk?.get("duration") as? JsonPrimitive)?.doubleOrNull },
            ),
        )
        val names = input?.intermediateStops.orEmpty().associate { stopKey(it) to it.name }
        guidance.update { it.copy(runs = it.runs.copy(segmentIndex = index, choices = choices, stopNames = names)) }
    }

    fun choose(choice: RunChoice) {
        val index = segmentIndex ?: return
        val known = set?.known.orEmpty()
        guidance.update { it.copy(runs = it.runs.copy(open = false)) }
        val walk = choice.exit?.let { walks[it.stop] }
        guidance.boarding.choose(index, choice.candidate, known, if (choice.exit != null && walk != null) choice.exit to walk else null)
    }
}
