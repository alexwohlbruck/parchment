package app.parchment.components.map.tools

import android.view.HapticFeedbackConstants
import android.view.View
import app.parchment.components.map.MapCanvasState
import app.parchment.lib.geo.haversineMeters
import app.parchment.lib.map.MeasureMenuRow
import app.parchment.lib.map.interaction.PlacementMode
import app.parchment.lib.measure.MeasureClick
import app.parchment.lib.measure.POINTER_THRESHOLDS
import app.parchment.lib.measure.ScreenPoint
import app.parchment.lib.measure.TOUCH_THRESHOLDS
import app.parchment.lib.measure.isClosedPath
import app.parchment.lib.measure.measureCrosshairAction
import app.parchment.lib.measure.moveMeasurePoint
import app.parchment.lib.measure.nextMeasurePoints
import app.parchment.lib.measure.removeMeasurePoint
import app.parchment.lib.measure.scaled
import app.parchment.stores.map.IsochroneStore
import app.parchment.stores.map.MapTool
import app.parchment.stores.map.MapToolsStore
import app.parchment.types.Coordinates

/** The haptic table of spec 10e. */
enum class ToolHaptic(val constant: Int) {
    Placed(HapticFeedbackConstants.CLOCK_TICK),
    Confirmed(HapticFeedbackConstants.CONFIRM),
    Grabbed(HapticFeedbackConstants.SEGMENT_TICK),
    Removed(HapticFeedbackConstants.CONFIRM),
}

/** What taps, the crosshair, the map menu and the dots do to the active tool (the web's tool components' handlers). */
class MapToolController(
    private val tools: MapToolsStore,
    private val isochrone: IsochroneStore,
    private val canvas: MapCanvasState,
    private val view: () -> View?,
) {
    private val state get() = tools.state.value

    fun haptic(kind: ToolHaptic) {
        view()?.performHapticFeedback(kind.constant)
    }

    fun project(point: Coordinates): ScreenPoint? =
        canvas.screenLocation(point)?.let { (x, y) -> ScreenPoint(x.toDouble(), y.toDouble()) }

    private val thresholds
        get() = (if (state.placement == PlacementMode.Crosshair) TOUCH_THRESHOLDS else POINTER_THRESHOLDS).scaled(canvas.density)

    private fun pushMeasure(next: List<Coordinates>, before: List<Coordinates>) {
        tools.pushMeasureState(next)
        haptic(if (!isClosedPath(before) && isClosedPath(next)) ToolHaptic.Confirmed else ToolHaptic.Placed)
    }

    /** A single tap on the map with a tool open. */
    fun tap(click: MeasureClick) {
        when (state.active) {
            MapTool.Measure -> {
                val points = state.measurePoints
                nextMeasurePoints(points, click, ::project, isClosedPath(points), thresholds)?.let { pushMeasure(it, points) }
            }
            MapTool.Radius -> setRadiusAt(click.at)
            MapTool.Isochrone -> {
                isochrone.setOrigin(click.at)
                haptic(ToolHaptic.Placed)
            }
            MapTool.None -> Unit
        }
    }

    /** The placing button: as a tap at the crosshair. */
    fun placeAt(target: MeasureClick) {
        when (state.active) {
            MapTool.Measure -> {
                val points = state.measurePoints
                measureCrosshairAction(points, target, ::project, thresholds).next?.let { pushMeasure(it, points) }
            }
            else -> tap(target)
        }
    }

    private fun setRadiusAt(at: Coordinates) {
        val radius = state.radius
        val center = radius.center
        when {
            center == null -> {
                tools.setRadiusCenter(at)
                haptic(ToolHaptic.Placed)
            }
            !radius.confirmed -> {
                tools.setRadiusEdge(at, haversineMeters(center.lat, center.lng, at.lat, at.lng))
                tools.confirmRadius()
                haptic(ToolHaptic.Confirmed)
            }
        }
    }

    /** A row of the map menu's Measure submenu, at the pressed spot. */
    fun openFromMenu(row: MeasureMenuRow, at: Coordinates, screen: ScreenPoint, placement: PlacementMode) {
        when (row) {
            MeasureMenuRow.Distance -> {
                if (state.active != MapTool.Measure) {
                    tools.setActiveTool(MapTool.Measure, placement)
                    tools.pushMeasureState(listOf(at))
                } else {
                    tap(MeasureClick(at, screen))
                }
            }
            MeasureMenuRow.Circle -> {
                tools.setActiveTool(MapTool.Radius, placement)
                tools.setRadiusCenter(at)
            }
            MeasureMenuRow.TravelTime -> {
                tools.setActiveTool(MapTool.Isochrone, placement)
                isochrone.setOrigin(at)
            }
        }
    }

    fun tapMeasureDot(index: Int) {
        val points = state.measurePoints
        val next = removeMeasurePoint(points, index)
        tools.pushMeasureState(next)
        haptic(if (isClosedPath(next) && !isClosedPath(points)) ToolHaptic.Confirmed else ToolHaptic.Removed)
    }

    fun dropMeasureDot(index: Int, at: Coordinates) = tools.pushMeasureState(moveMeasurePoint(state.measurePoints, index, at))

    fun clearRadius() {
        tools.setRadiusCenter(null)
        haptic(ToolHaptic.Removed)
    }

    fun dropRadiusCenter(at: Coordinates) = tools.moveRadius(at)

    fun dropRadiusEdge(at: Coordinates) {
        val center = state.radius.center ?: return
        tools.setRadiusEdge(at, haversineMeters(center.lat, center.lng, at.lat, at.lng))
    }

    fun clearOrigin() {
        isochrone.setOrigin(null)
        haptic(ToolHaptic.Removed)
    }

    fun dropOrigin(at: Coordinates) = isochrone.setOrigin(at)

    fun close() = tools.setActiveTool(MapTool.None)
}
