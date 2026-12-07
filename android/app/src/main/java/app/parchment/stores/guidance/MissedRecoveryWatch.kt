package app.parchment.stores.guidance

import app.parchment.lib.guidance.MissedRide
import app.parchment.lib.guidance.PlannedTrip
import app.parchment.lib.guidance.PuckState
import app.parchment.lib.guidance.Recovery
import app.parchment.lib.guidance.RecoveryPlan
import app.parchment.lib.guidance.TransitStage
import app.parchment.lib.guidance.classifyRecovery
import app.parchment.lib.guidance.isTransitOnly
import app.parchment.lib.guidance.secondsToStop
import app.parchment.lib.guidance.walksToStop
import app.parchment.lib.transit.approachReach
import app.parchment.lib.transit.isOutOfReach
import java.time.Instant
import kotlinx.coroutines.launch

/** Plans fetched on the way to the stop still stand this long after the miss. */
private const val FRESH_MS = 2 * 60_000L

private class Lookup(val key: String, val missed: MissedRide, val candidates: List<PlannedTrip>, val fetchedAt: Long)

private data class Retimed(
    val key: String,
    val segmentIndex: Int,
    val departureMs: Double,
    val arrivalMs: Double,
    val delayMs: Double,
    val better: RecoveryPlan<PlannedTrip>?,
)

private fun keyOf(stage: TransitStage.Boarding) = "${stage.segmentIndex}:${stage.departureMs}"

/**
 * The web's `useMissedRecovery`: replans from the rider as soon as a boarding looks lost, and again once it is. The same
 * line's next run is taken without asking (`GET /transit/departures`); a clearly sooner plan is offered beside it.
 */
internal class MissedRecoveryWatch(private val guidance: TransitGuidance) {
    private val host get() = guidance.host
    private var lookup: Lookup? = null
    private var retimed: Retimed? = null
    private var fetching: String? = null
    private var failed: String? = null
    private var risk: String? = null

    fun clear() {
        lookup = null
        retimed = null
        failed = null
        risk = null
    }

    fun tick(stage: TransitStage?, puck: PuckState) {
        val atRisk = atRisk(stage, puck)
        val key = atRisk?.let { (boarding, missed) -> "${keyOf(boarding)}:$missed" }
        if (key != risk) {
            risk = key
            if (atRisk != null) guidance.scope.launch { onRisk(atRisk.first, atRisk.second) }
        }
        publish()
    }

    private fun atRisk(stage: TransitStage?, puck: PuckState): Pair<TransitStage.Boarding, Boolean>? {
        if (stage is TransitStage.MissedVehicle) return stage to true
        if (stage !is TransitStage.ToStop) return null
        val route = host.state.route ?: return null
        val runFactor = if (walksToStop(route, stage.segmentIndex)) host.runPace else null
        val late = isOutOfReach(approachReach(stage.departureMs, guidance.nowMs, secondsToStop(route, stage, puck.s), runFactor))
        return if (late) stage to false else null
    }

    private suspend fun onRisk(stage: TransitStage.Boarding, missed: Boolean) {
        val key = keyOf(stage)
        val fresh = lookup?.let { it.key == key && guidance.now() - it.fetchedAt < FRESH_MS } == true
        if (!missed) {
            if (!fresh) fetchFor(stage)
            return
        }
        if (fresh) act()
        fetchFor(stage)
        act()
    }

    private fun decided(): Pair<String, Recovery<PlannedTrip>>? {
        val found = lookup ?: return null
        return classifyRecovery(found.missed, found.candidates, guidance.nowMs)?.let { found.key to it }
    }

    private suspend fun fetchFor(stage: TransitStage.Boarding) {
        val service = guidance.service ?: return
        val key = keyOf(stage)
        val route = host.state.route ?: return
        val position = host.state.progress?.puck?.position ?: return
        val end = host.state.segments.lastOrNull()?.geometry?.lastOrNull() ?: return
        val remaining = host.inputs.drop(stage.segmentIndex)
        if (fetching == key || !isTransitOnly(remaining)) return
        fetching = key
        publish()
        try {
            val candidates = quietly { service.transitItineraries(position, end, Instant.ofEpochMilli(guidance.now())) } ?: return
            if (host.state.route !== route) return
            val missed = lookup?.takeIf { it.key == key }?.missed ?: MissedRide(remaining, stage.departureMs, remaining.lastOrNull()?.endMs ?: Double.NaN)
            lookup = Lookup(key, missed, candidates.map(::PlannedTrip), guidance.now())
        } finally {
            if (fetching == key) fetching = null
            publish()
        }
    }

    /** Takes the same line's later run, keeping any clearly sooner plan on offer beside it. */
    private suspend fun act() {
        val (key, decided) = decided() ?: return
        val next = when (decided) {
            is Recovery.Choose -> return publish()
            is Recovery.Retime -> decided.next
            is Recovery.RecommendSwitch -> decided.next
        }
        val better = (decided as? Recovery.RecommendSwitch)?.better
        retimed?.takeIf { it.key == key }?.let {
            retimed = it.copy(better = better)
            return publish()
        }
        val stage = host.state.transit as? TransitStage.MissedVehicle ?: return
        if (keyOf(stage) != key || guidance.state.value.rebooking) return
        val plannedEndMs = lookup?.missed?.plannedEndMs ?: return
        if (!guidance.catchNextRun(next.departureMs)) {
            failed = key
            return publish()
        }
        val arrivalMs = host.state.segments.lastOrNull()?.endTime?.toEpochMilli()?.toDouble() ?: return
        retimed = Retimed(key, stage.segmentIndex, next.departureMs, arrivalMs, arrivalMs - plannedEndMs, better)
        publish()
    }

    private fun publish() {
        val view = view()
        if (guidance.state.value.recovery != view) guidance.update { it.copy(recovery = view) }
    }

    private fun view(): RecoveryView? {
        val stage = host.state.transit
        if (stage is TransitStage.MissedVehicle) {
            val key = keyOf(stage)
            if (failed == key) return null
            val decided = decided()?.takeIf { it.first == key }?.second
            if (decided is Recovery.Choose) return RecoveryView.Choose(decided.options)
            return if (decided != null || fetching == key || guidance.state.value.rebooking) RecoveryView.Pending else null
        }
        val done = retimed ?: return null
        if ((stage !is TransitStage.ToStop && stage !is TransitStage.Wait) || stage.segmentIndex != done.segmentIndex) return null
        val better = done.better?.takeIf { it.departureMs > guidance.nowMs }
        val line = host.inputs.getOrNull(done.segmentIndex)?.lineName.orEmpty()
        return RecoveryView.Retimed(line, done.departureMs, done.arrivalMs, done.delayMs, better)
    }
}
