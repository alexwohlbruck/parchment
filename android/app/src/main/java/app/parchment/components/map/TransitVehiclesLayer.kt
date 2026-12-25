package app.parchment.components.map

import android.graphics.PointF
import android.graphics.RectF
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.platform.LocalContext
import app.parchment.LocalAppContainer
import app.parchment.components.ui.rememberReduceMotion
import app.parchment.lib.directions.gtfsVehicleIcon
import app.parchment.lib.time.parseIsoMillis
import app.parchment.lib.transit.VehicleTrackSet
import app.parchment.lib.transit.routeHex
import app.parchment.services.transit.TransitVehiclesService
import app.parchment.types.Coordinates
import app.parchment.types.TransitVehiclePosition
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression.get
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

// The web's transit-vehicles-layer.ts and TransitVehicleMarker.vue, as symbol layers on one GeoJSON source.

/**
 * Live vehicles to draw: [emphasized] are full strength and the rest dim when any are; [selected] grows. [shapes] are
 * known route shapes as `[lng, lat]` pairs by route id, so vehicles snap without fetching them.
 */
data class VehicleDrawing(
    val vehicles: List<TransitVehiclePosition>,
    val selected: String? = null,
    val emphasized: Set<String> = emptySet(),
    val shapes: Map<String, List<List<Double>>> = emptyMap(),
    val onTap: ((String) -> Unit)? = null,
)

private const val SOURCE = "transit-vehicles"
private const val BADGE_LAYER = "transit-vehicles"
private const val HEADING_LAYER = "transit-vehicles-arrow"
private const val DEFAULT_COLOR = "#007cbf"
private const val STALE_MS = 120_000L
private const val FRAME_MS = 1000L / 30
private const val HIT_BOX_DP = 32f

/** Glides [MapCanvasState.transitVehicles] between polls at up to 30 fps while any moves, and stops once they settle. */
@Composable
internal fun TransitVehiclesEffect(state: MapCanvasState) {
    val context = LocalContext.current
    val shapes = LocalAppContainer.current.transitVehiclesService
    val tracks = remember { VehicleTrackSet() }
    val reduced = rememberReduceMotion()
    val drawing = state.transitVehicles

    LaunchedEffect(state.loadedStyle, drawing) {
        val style = state.loadedStyle?.style ?: return@LaunchedEffect
        if (drawing == null || drawing.vehicles.isEmpty()) {
            tracks.clear()
            style.clearTransitVehicles()
            return@LaunchedEffect
        }
        val renderer = MarkerRenderer(context)
        drawing.vehicles.forEach { style.ensureVehicleImages(renderer, it) }
        // Overlays added after these would cover them, so they go back on top with each poll.
        style.removeLayer(BADGE_LAYER)
        style.removeLayer(HEADING_LAYER)
        style.ensureVehicleLayers()
        val byId = drawing.vehicles.associateBy { it.vehicleId }
        tracks.glide(drawing, shapes, reduced, FRAME_MS) { positions, now ->
            style.setGeoJson(SOURCE, FeatureCollection.fromFeatures(positions.mapNotNull { (id, at) -> byId[id]?.feature(at, drawing, now) }).toJson())
        }
    }
}

/** Hands [render] where each vehicle is, by id, now and every [stepMs] until all have settled. */
internal suspend fun VehicleTrackSet.glide(
    drawing: VehicleDrawing,
    service: TransitVehiclesService,
    reduced: Boolean,
    stepMs: Long,
    render: (Map<String, Coordinates>, now: Long) -> Unit,
) {
    drawing.vehicles.mapNotNull { v -> v.routeId?.let { id -> drawing.shapes[id]?.let { Triple(v.feedId, id, it) } } }
        .forEach { (feed, route, shape) -> if (!hasShape(feed, route)) addShape(feed, route, shape) }
    val missing = update(drawing.vehicles, System.currentTimeMillis())
    val latest = drawing.vehicles.associate { it.vehicleId to it.position }
    var last: Map<String, Coordinates> = emptyMap()
    fun step(now: Long) {
        val positions = if (reduced) latest else positions(now)
        if (positions == last) return
        last = positions
        render(positions, now)
    }
    step(System.currentTimeMillis())
    missing.forEach { (feed, route) ->
        val shape = try {
            service.shape(feed, route)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
        addShape(feed, route, shape)
    }
    if (reduced) return
    while (isMoving(System.currentTimeMillis())) {
        delay(stepMs)
        withFrameMillis { step(System.currentTimeMillis()) }
    }
}

internal fun MapLibreMap.transitVehicleAt(tap: PointF, density: Float): String? {
    if (style?.getLayer(BADGE_LAYER) == null) return null
    val half = HIT_BOX_DP * density / 2
    val feature = queryRenderedFeatures(RectF(tap.x - half, tap.y - half, tap.x + half, tap.y + half), BADGE_LAYER).firstOrNull() ?: return null
    return if (feature.hasNonNullValueForProperty("id")) feature.getStringProperty("id") else null
}

internal fun TransitVehiclePosition.hex() = routeColor?.ifEmpty { null }?.let(::routeHex) ?: DEFAULT_COLOR

internal fun TransitVehiclePosition.badgeImage() = "veh-${hex().removePrefix("#")}-${gtfsVehicleIcon(routeType)}"

internal fun TransitVehiclePosition.headingImage() = "veh-heading-${hex().removePrefix("#")}"

/** The [heading] to point to, or null for none, and how strong and large a vehicle is drawn. */
internal data class VehicleLook(val heading: Double?, val opacity: Double, val size: Double)

internal fun TransitVehiclePosition.look(drawing: VehicleDrawing, now: Long): VehicleLook {
    val stale = parseIsoMillis(timestamp)?.let { now - it > STALE_MS } ?: true
    val dimmed = drawing.emphasized.isNotEmpty() && vehicleId !in drawing.emphasized
    return VehicleLook(bearing.takeUnless { stale }, if (stale) 0.4 else if (dimmed) 0.35 else 1.0, if (vehicleId == drawing.selected) 1.3 else 1.0)
}

private fun TransitVehiclePosition.feature(at: Coordinates, drawing: VehicleDrawing, now: Long): Feature {
    val look = look(drawing, now)
    return Feature.fromGeometry(Point.fromLngLat(at.lng, at.lat)).apply {
        addStringProperty("id", vehicleId)
        addStringProperty("badge", badgeImage())
        addStringProperty("heading", headingImage())
        addBooleanProperty("showHeading", look.heading != null)
        addNumberProperty("bearing", look.heading ?: 0.0)
        addNumberProperty("opacity", look.opacity)
        addNumberProperty("size", look.size)
    }
}

private fun Style.ensureVehicleImages(renderer: MarkerRenderer, vehicle: TransitVehiclePosition) {
    if (getImage(vehicle.badgeImage()) == null) addImage(vehicle.badgeImage(), renderer.vehicle(vehicle.hex(), gtfsVehicleIcon(vehicle.routeType)))
    if (getImage(vehicle.headingImage()) == null) addImage(vehicle.headingImage(), renderer.vehicleHeading(vehicle.hex()))
}

private fun Style.ensureVehicleLayers() {
    if (getSource(SOURCE) == null) setGeoJson(SOURCE, FeatureCollection.fromFeatures(emptyList()).toJson())
    if (getLayer(HEADING_LAYER) == null) addLayer(
        SymbolLayer(HEADING_LAYER, SOURCE).withProperties(
            PropertyFactory.iconImage(get("heading")),
            PropertyFactory.iconRotate(get("bearing")),
            PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
            PropertyFactory.iconSize(get("size")),
            PropertyFactory.iconOpacity(get("opacity")),
            PropertyFactory.iconAllowOverlap(true),
            PropertyFactory.iconIgnorePlacement(true),
        ).withFilter(get("showHeading")),
    )
    if (getLayer(BADGE_LAYER) == null) addLayer(
        SymbolLayer(BADGE_LAYER, SOURCE).withProperties(
            PropertyFactory.iconImage(get("badge")),
            PropertyFactory.iconSize(get("size")),
            PropertyFactory.iconOpacity(get("opacity")),
            PropertyFactory.iconAllowOverlap(true),
            PropertyFactory.iconIgnorePlacement(true),
            PropertyFactory.iconPitchAlignment(Property.ICON_PITCH_ALIGNMENT_VIEWPORT),
        ),
    )
}

private fun Style.clearTransitVehicles() {
    removeLayer(BADGE_LAYER)
    removeLayer(HEADING_LAYER)
    removeSource(SOURCE)
}
