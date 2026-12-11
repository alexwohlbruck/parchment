package app.parchment.stores.map

import app.parchment.lib.map.ContextSpot
import app.parchment.lib.place.formatAddress
import app.parchment.lib.place.getPlaceRouteFromExternalIds
import app.parchment.types.Coordinates
import app.parchment.types.Place
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** How the menu shows: the dropped-pin sheet after a touch, a dropdown at the pointer after a mouse. */
enum class ContextPresentation { Sheet, Pointer }

/** An open menu: its [spot], where it was pressed on the map view in pixels, and which press opened it. */
data class MapContextMenu(val spot: ContextSpot, val x: Float, val y: Float, val presentation: ContextPresentation, val id: Long)

/** The map's tap-and-hold menu (the web's `ContextMenu.vue` state): the pressed spot, reverse geocoded and in three words. */
class MapContextMenuStore(
    private val scope: CoroutineScope,
    private val geocode: suspend (Coordinates) -> Place?,
    private val words: suspend (Double, Double) -> String?,
) {
    private val _state = MutableStateFlow<MapContextMenu?>(null)
    val state: StateFlow<MapContextMenu?> = _state.asStateFlow()
    private var lookups: Job? = null
    private var opened = 0L

    /** Drops the pin at [point], replacing any open spot, and starts looking it up. */
    fun open(point: Coordinates, x: Float, y: Float, presentation: ContextPresentation) {
        lookups?.cancel()
        val id = ++opened
        _state.value = MapContextMenu(ContextSpot(point, geocoding = true), x, y, presentation, id)
        lookups = scope.launch {
            launch {
                val place = lookUp { geocode(point) }
                update(id) { spot ->
                    spot.copy(
                        geocoding = false,
                        name = place?.name?.value?.ifEmpty { null },
                        address = place?.let(::formatAddress)?.ifEmpty { null },
                        place = place,
                        route = place?.let { getPlaceRouteFromExternalIds(it.externalIds) },
                    )
                }
            }
            launch {
                val found = lookUp { words(point.lat, point.lng) } ?: return@launch
                update(id) { it.copy(words = found) }
            }
        }
    }

    fun close() {
        lookups?.cancel()
        lookups = null
        _state.value = null
    }

    private fun update(id: Long, change: (ContextSpot) -> ContextSpot) =
        _state.update { menu -> if (menu?.id == id) menu.copy(spot = change(menu.spot)) else menu }

    private suspend fun <T> lookUp(block: suspend () -> T?): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}
