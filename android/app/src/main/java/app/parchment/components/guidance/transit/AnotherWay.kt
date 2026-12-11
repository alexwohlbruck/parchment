package app.parchment.components.guidance.transit

import app.parchment.AppContainer
import app.parchment.router.AppNavigator
import app.parchment.router.Route
import app.parchment.types.Place
import app.parchment.types.SelectedMode
import app.parchment.types.Waypoint
import kotlinx.serialization.json.Json

private val lenient = Json { ignoreUnknownKeys = true; coerceInputValues = true }

/**
 * Find another way (`findAnotherWay`): stops guidance and plans from here to the leg's end with every mode, From set to
 * Current location, in Directions.
 */
fun findAnotherWay(container: AppContainer, navigator: AppNavigator) {
    val state = container.guidanceStore.state.value
    val end = state.route?.points?.lastOrNull() ?: return
    val place = state.destination?.get("place")?.let { runCatching { lenient.decodeFromJsonElement(Place.serializer(), it) }.getOrNull() }
    val directions = container.directionsStore
    container.guidanceStore.stop()
    directions.currentLocationStop()?.let { directions.setStop(0, it) }
    directions.setStop(directions.state.value.waypoints.lastIndex, Waypoint(end, place))
    directions.setModeSelection(listOf(SelectedMode.MULTI))
    navigator.replace(Route.Directions())
}
