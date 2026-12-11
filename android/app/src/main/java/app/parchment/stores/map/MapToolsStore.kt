package app.parchment.stores.map

import app.parchment.lib.map.interaction.PlacementMode
import app.parchment.lib.measure.isClosedPath
import app.parchment.types.Coordinates
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

// The web's stores/map/map-tools.store.ts.

enum class MapTool { None, Measure, Radius, Isochrone }

data class RadiusState(
    val center: Coordinates? = null,
    val edge: Coordinates? = null,
    val meters: Double = 0.0,
    val confirmed: Boolean = false,
)

data class MapToolsState(
    val active: MapTool = MapTool.None,
    val placement: PlacementMode = PlacementMode.Crosshair,
    val measurePoints: List<Coordinates> = emptyList(),
    val measureHistory: List<List<Coordinates>> = emptyList(),
    val measureHistoryIndex: Int = -1,
    val radius: RadiusState = RadiusState(),
) {
    val canUndo get() = measureHistoryIndex > 0
    val canRedo get() = measureHistoryIndex < measureHistory.size - 1
    val measureClosed get() = isClosedPath(measurePoints)
}

/** One map tool at a time, a measurement with its undo history, and the circle. */
class MapToolsStore(private val onLeaveIsochrone: () -> Unit = {}) {
    private val _state = MutableStateFlow(MapToolsState())
    val state: StateFlow<MapToolsState> = _state.asStateFlow()

    /** Activating a tool clears every other tool's state; travel time's inputs live on in its own store. */
    fun setActiveTool(tool: MapTool, placement: PlacementMode = _state.value.placement) {
        _state.update { current ->
            MapToolsState(
                active = tool,
                placement = placement,
                measurePoints = if (tool == MapTool.Measure) current.measurePoints else emptyList(),
                measureHistory = if (tool == MapTool.Measure) current.measureHistory else emptyList(),
                measureHistoryIndex = if (tool == MapTool.Measure) current.measureHistoryIndex else -1,
                radius = if (tool == MapTool.Radius) current.radius else RadiusState(),
            )
        }
        if (tool != MapTool.Isochrone) onLeaveIsochrone()
    }

    /** The first input of the other kind switches how points are placed. */
    fun setPlacement(placement: PlacementMode) = _state.update { it.copy(placement = placement) }

    /** One history step; the first records the empty start, so undoing the first point empties the measurement. */
    fun pushMeasureState(points: List<Coordinates>) = _state.update { s ->
        if (s.measureHistory.isEmpty() && s.measureHistoryIndex == -1) {
            s.copy(measurePoints = points, measureHistory = listOf(emptyList(), points), measureHistoryIndex = 1)
        } else {
            val history = s.measureHistory.take(s.measureHistoryIndex + 1) + listOf(points)
            s.copy(measurePoints = points, measureHistory = history, measureHistoryIndex = history.lastIndex)
        }
    }

    fun setMeasurePoints(points: List<Coordinates>) = _state.update { it.copy(measurePoints = points) }

    fun measureUndo() = _state.update { s ->
        if (s.measureHistoryIndex <= 0) s else s.copy(measureHistoryIndex = s.measureHistoryIndex - 1, measurePoints = s.measureHistory[s.measureHistoryIndex - 1])
    }

    fun measureRedo() = _state.update { s ->
        if (!s.canRedo) s else s.copy(measureHistoryIndex = s.measureHistoryIndex + 1, measurePoints = s.measureHistory[s.measureHistoryIndex + 1])
    }

    /** A null centre clears the whole circle. */
    fun setRadiusCenter(center: Coordinates?) = _state.update {
        it.copy(radius = if (center == null) RadiusState() else it.radius.copy(center = center))
    }

    fun setRadiusEdge(edge: Coordinates?, meters: Double) = _state.update { it.copy(radius = it.radius.copy(edge = edge, meters = meters)) }

    fun confirmRadius() = _state.update { it.copy(radius = it.radius.copy(confirmed = true)) }

    /** Moves the circle: the edge shifts by the same change, the radius stays. */
    fun moveRadius(center: Coordinates) = _state.update { s ->
        val r = s.radius
        val old = r.center ?: return@update s
        val edge = r.edge?.let { Coordinates(it.lat + center.lat - old.lat, it.lng + center.lng - old.lng) }
        s.copy(radius = r.copy(center = center, edge = edge))
    }
}
