package app.parchment.stores.library

import app.parchment.lib.directions.GradientStop
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A route line coloured by a chart's profile, in the route's mode colour. */
data class RouteInsightsProfile(val geometry: List<List<Double>>, val stops: List<GradientStop>, val color: String)

/**
 * What a route's insights draw on the map (`useRouteInsightsLayer`): the line coloured by the chart's profile, a picked
 * climb, and the point under the finger on the chart or the turn last tapped. Charts stack as pages do, so closing the builder shows the page beneath's line again.
 */
class RouteInsightsStore {
    private val charts = LinkedHashMap<Any, RouteInsightsProfile?>()
    private val _profile = MutableStateFlow<RouteInsightsProfile?>(null)
    val profile: StateFlow<RouteInsightsProfile?> = _profile.asStateFlow()
    val hover = MutableStateFlow<List<Double>?>(null)
    val highlight = MutableStateFlow<List<List<Double>>?>(null)
    /** The climb picked in the list, shaded on the chart. */
    val selectedClimb = MutableStateFlow<Int?>(null)
    /** The turn last tapped, marked on the map while the chart is idle. */
    val pinned = MutableStateFlow<List<Double>?>(null)

    fun show(owner: Any, profile: RouteInsightsProfile?) {
        charts.remove(owner)
        charts[owner] = profile
        _profile.value = profile
    }

    fun clear(owner: Any) {
        val wasTop = charts.keys.lastOrNull() === owner
        charts.remove(owner) ?: return
        if (!wasTop) return
        _profile.value = charts.values.lastOrNull()
        hover.value = null
        highlight.value = null
        selectedClimb.value = null
        pinned.value = null
    }
}
