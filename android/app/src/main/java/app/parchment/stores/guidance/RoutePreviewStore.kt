package app.parchment.stores.guidance

import app.parchment.lib.guidance.NavRoute
import app.parchment.lib.guidance.NavStep
import app.parchment.lib.guidance.buildNavRoute
import app.parchment.lib.guidance.legSegments
import app.parchment.lib.guidance.navSegmentInput
import app.parchment.types.TimelineSegment
import app.parchment.types.TripOption
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class RoutePreviewState(
    val trip: TripOption? = null,
    val legIndex: Int = 0,
    val route: NavRoute? = null,
    val segments: List<TimelineSegment> = emptyList(),
    /** The step on show; null is the whole-route overview. */
    val stepIndex: Int? = null,
) {
    val steps: List<NavStep> get() = route?.steps.orEmpty()
    val step: NavStep? get() = stepIndex?.let(steps::getOrNull)
    val isOpen: Boolean get() = route != null
    val hasPrevious: Boolean get() = stepIndex != null
    val hasNext: Boolean get() = (stepIndex ?: -1) < steps.size - 1
}

/** The web's `route-preview.store`: a step-through of a leg's maneuvers, for when the traveller isn't on the route. */
class RoutePreviewStore {
    private val _state = MutableStateFlow(RoutePreviewState())
    val state: StateFlow<RoutePreviewState> = _state.asStateFlow()

    fun open(trip: TripOption, leg: Int) {
        val segments = legSegments(trip, leg)
        _state.value = RoutePreviewState(trip, leg, buildNavRoute(segments.map(::navSegmentInput)), segments)
    }

    fun close() {
        _state.value = RoutePreviewState()
    }

    fun select(index: Int?) = _state.update { s ->
        s.copy(stepIndex = index?.coerceIn(0, (s.steps.size - 1).coerceAtLeast(0)))
    }

    fun overview() = select(null)

    fun previous() {
        val index = _state.value.stepIndex ?: return
        select(if (index > 0) index - 1 else null)
    }

    fun next() {
        val s = _state.value
        if (s.hasNext) select((s.stepIndex ?: -1) + 1)
    }
}
