package app.parchment.lib.guidance.instructions

import app.parchment.lib.guidance.RouteEdges

// The web's lib/guidance/instructions/borders.ts.

/** A state entered this soon after a country is the same border, drawn a little apart in two datasets. */
private const val SAME_BORDER_METERS = 1000.0

/** Where the route enters another country, by its ISO 3166-1 alpha-3 code, or another state or province, by name. */
sealed interface BorderCrossing {
    val s: Double

    data class Country(override val s: Double, val code: String) : BorderCrossing
    data class State(override val s: Double, val name: String) : BorderCrossing
}

/** Read off the edges: a country entered outranks the state entered with it. Unknown stretches between don't count as a change. */
fun borderCrossings(route: RouteEdges): List<BorderCrossing> {
    val crossings = mutableListOf<BorderCrossing>()
    var country: String? = null
    var state: String? = null
    for (edge in route.edges) {
        val edgeCountry = edge.country
        val edgeState = edge.state
        if (edgeCountry != null && country != null && edgeCountry != country) {
            crossings += BorderCrossing.Country(edge.startDistance, edgeCountry)
        } else if (edgeState != null && state != null && edgeState != state) {
            val last = crossings.lastOrNull()
            if (last !is BorderCrossing.Country || edge.startDistance - last.s > SAME_BORDER_METERS) crossings += BorderCrossing.State(edge.startDistance, edgeState)
        }
        country = edgeCountry ?: country
        state = edgeState ?: state
    }
    return crossings
}
