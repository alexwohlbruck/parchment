package app.parchment.stores.map

import app.parchment.router.Route
import app.parchment.types.Coordinates
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The fixed pin at the centre of the visible map while a view picks a point by moving the map under it (26's
 * *Location*): new notes, new places and moving a node.
 */
class CentrePinStore {
    data class Pin(val owner: Route, val start: Coordinates, val point: Coordinates)

    private val _pin = MutableStateFlow<Pin?>(null)
    val pin: StateFlow<Pin?> = _pin.asStateFlow()

    fun show(owner: Route, at: Coordinates) {
        _pin.value = Pin(owner, at, at)
    }

    fun moved(point: Coordinates) {
        _pin.value = _pin.value?.copy(point = point)
    }

    fun hide(owner: Route) {
        if (_pin.value?.owner == owner) _pin.value = null
    }

    /** Where the owner's point is now, else where it started. */
    fun point(owner: Route, fallback: Coordinates?): Coordinates? = _pin.value?.takeIf { it.owner == owner }?.point ?: fallback
}
