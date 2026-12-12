package app.parchment.wear.lib.guidance

import app.parchment.lib.watch.WatchGuidanceState

/** Whether the watch shows its own ongoing guidance (31h): while the phone guides, until arrival. */
fun showsOngoing(state: WatchGuidanceState?): Boolean = state != null && state.active && !state.arrived

/** The ongoing chip's two parts: the distance (or the stage's headline on transit) and the road. */
fun ongoingParts(state: WatchGuidanceState): Pair<String, String> {
    val lead = if (state.transit != null) state.headline else state.distanceText ?: state.headline
    val road = if (state.transit != null) state.road.orEmpty() else state.road ?: state.destinationName.orEmpty()
    return lead to road
}
