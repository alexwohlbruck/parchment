package app.parchment.wear.lib.guidance

import app.parchment.lib.guidance.LiveChip
import app.parchment.lib.watch.WatchGuidanceState

/** Whether the watch shows its own ongoing guidance (31h): while the phone guides, until arrival. */
fun showsOngoing(state: WatchGuidanceState?): Boolean = state != null && state.active && !state.arrived

/** The ongoing chip's two parts: the distance (or the stage's or handoff's words) and the road. */
fun ongoingParts(state: WatchGuidanceState): Pair<String, String> {
    state.handoff?.let { return it.text to state.destinationName.orEmpty() }
    val lead = if (state.transit != null) state.headline else state.distanceText ?: state.headline
    val road = if (state.transit != null) state.road.orEmpty() else state.road ?: state.destinationName.orEmpty()
    return lead to road
}

/** The Wear OS 7 status chip: a count down to the run being boarded, else the chip's text. */
fun ongoingChip(state: WatchGuidanceState, nowMs: Long): LiveChip? =
    state.transit?.departureAt?.takeIf { it > nowMs }?.let(LiveChip::CountDown) ?: state.chip?.let(LiveChip::Text)
