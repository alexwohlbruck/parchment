package app.parchment.lib.guidance

import app.parchment.stores.guidance.GuidanceState
import app.parchment.stores.guidance.GuidanceStatus

/** Where guidance stands for picture-in-picture: shrink into it while guiding, open full screen on arrival, close when ended. */
enum class PipPhase { Guiding, Arrived, Off }

fun pipPhase(state: GuidanceState): PipPhase = when {
    state.route == null -> PipPhase.Off
    state.status == GuidanceStatus.Arrived -> PipPhase.Arrived
    else -> PipPhase.Guiding
}
