package app.parchment.stores.library

import app.parchment.lib.directions.GradientStop
import kotlinx.coroutines.flow.MutableStateFlow

/** A route line coloured by a chart's profile. */
data class RouteInsightsProfile(val geometry: List<List<Double>>, val stops: List<GradientStop>)

/**
 * What a route's insights draw on the map (`useRouteInsightsLayer`): the line coloured by the chart's profile, and the
 * point under the finger on the chart. [owner] is the chart drawing now, so a page that has gone leaves the next alone.
 */
class RouteInsightsStore {
    val profile = MutableStateFlow<RouteInsightsProfile?>(null)
    val hover = MutableStateFlow<List<Double>?>(null)
    val color = MutableStateFlow("#3b82f6")
    var owner: Any? = null

    fun clear(owner: Any) {
        if (this.owner !== owner) return
        profile.value = null
        hover.value = null
        this.owner = null
    }
}
