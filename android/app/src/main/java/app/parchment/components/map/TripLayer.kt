package app.parchment.components.map

import android.annotation.SuppressLint
import android.graphics.PointF
import android.graphics.RectF
import android.view.MotionEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.lib.color.TintVariant
import app.parchment.lib.color.getCustomColorTint
import app.parchment.lib.directions.getSegmentCaseColor
import app.parchment.lib.directions.getSegmentColor
import app.parchment.lib.directions.GradientStop
import app.parchment.lib.directions.RouteProfileType
import app.parchment.lib.directions.legDetail
import app.parchment.lib.transit.GuidanceSegment
import app.parchment.lib.transit.WalkRun
import app.parchment.lib.transit.replacedTransferWalks
import app.parchment.lib.transit.stationWalkRuns
import app.parchment.lib.directions.routeGradientStops
import app.parchment.lib.geo.haversineMeters
import app.parchment.lib.mapstyle.basemapPoiLook
import app.parchment.lib.search.getSearchResultCategory
import app.parchment.lib.search.getSearchResultIconName
import app.parchment.lib.search.getSearchResultIconPack
import app.parchment.stores.place.colorFor
import app.parchment.types.Coordinates
import app.parchment.types.Place
import app.parchment.types.TimelineSegment
import app.parchment.types.TripOption
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonOptions
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

// The web's services/map/strategies/trip-group.ts (mode colours, colour by), services/layers/markers/waypoints-layer.ts,
// trip-stops-layer.ts and trip-instructions-layer.ts.

/**
 * A stop Directions marks: [plain] draws the hollow ring a From with no place of its own gets. A stop the plan made for
 * the traveller, such as a bike rack, isn't [draggable].
 */
data class StopMark(val index: Int, val point: Coordinates, val place: Place?, val label: String, val plain: Boolean, val draggable: Boolean = true)

data class DirectionsDrawing(val trip: TripOption?, val stops: List<StopMark>)

private const val TRIP_PREFIX = "trip-"
private const val INSTRUCTIONS_SOURCE = "directions-instructions-source-internal"
private const val INSTRUCTIONS_LAYER = "directions-instructions-internal"
private const val STOPS_SOURCE = "directions-waypoints-source-internal"
private const val STOPS_LAYER = "directions-waypoints-internal"
private const val PLAIN_IMAGE = "directions-waypoint-plain"
private const val CONNECTOR_CASE = "#654f2c"
private const val CONNECTOR = "#a18559"
private const val HIT_BOX_DP = 44f

/** Draws [MapCanvasState.directions] after every style load, and lets a long press drag a stop's marker. */
@Composable
internal fun TripLayerEffect(state: MapCanvasState, mapView: MapView) {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val palette by container.categoryPaletteStore.palette.collectAsStateWithLifecycle()
    val badges = rememberPoiBadges()
    val drawing = state.directions
    val features = remember { StopFeatures() }

    val profiles = remember { mutableMapOf<Int, RouteProfileType>() }
    LaunchedEffect(state.loadedStyle, drawing?.trip?.id) {
        val style = state.loadedStyle?.style ?: return@LaunchedEffect
        style.showTrip(drawing?.trip)
        profiles.clear()
        style.showInstructionPoints(drawing?.trip, state.highlightedInstruction)
    }
    LaunchedEffect(state.loadedStyle, drawing?.trip?.id, state.tripProfiles) {
        val style = state.loadedStyle?.style ?: return@LaunchedEffect
        val trip = drawing?.trip ?: return@LaunchedEffect
        trip.segments.indices.forEach { i ->
            val profile = state.tripProfiles[i]
            if (profiles[i] == profile) return@forEach
            if (profile == null) profiles.remove(i) else profiles[i] = profile
            style.setSegmentRouteProfile(trip, i, profile)
        }
    }
    LaunchedEffect(state.loadedStyle, state.highlightedInstruction) {
        state.loadedStyle?.style?.highlightInstructionPoint(state.highlightedInstruction)
    }

    LaunchedEffect(state.loadedStyle, drawing?.stops, palette, badges) {
        val loaded = state.loadedStyle ?: return@LaunchedEffect
        val style = loaded.style
        val stops = drawing?.stops.orEmpty()
        if (stops.isEmpty()) {
            style.removeLayer(STOPS_LAYER)
            style.removeSource(STOPS_SOURCE)
            return@LaunchedEffect
        }
        val (badgePalette, metrics) = badges ?: return@LaunchedEffect
        val flavor = loaded.source.flavor
        val dark = flavor == "dark"
        val renderer = MarkerRenderer(context)
        if (style.getImage(PLAIN_IMAGE + flavor) == null) style.addImage(PLAIN_IMAGE + flavor, renderer.plainStop(dark))
        features.list = stops.map { stop ->
            val place = stop.place
            val image: String
            val ink: String
            if (stop.plain) {
                image = PLAIN_IMAGE + flavor
                ink = if (dark) "#F5F5F5" else "#1A1A1A"
            } else {
                val category = place?.let(::getSearchResultCategory) ?: "default"
                val icon = place?.let(::getSearchResultIconName) ?: "MapPin"
                val pack = place?.let(::getSearchResultIconPack) ?: "lucide"
                image = "stop-badge|$pack|$icon|$category|$flavor"
                val colors = badgePalette.colors(category, flavor) ?: badgePalette.colors("default", flavor)
                if (style.getImage(image) == null && colors != null) style.addImage(image, renderer.badge(pack, icon, colors, metrics))
                val color = palette.colorFor(category, dark)
                ink = getCustomColorTint(color, TintVariant.Solid, dark)?.foreground ?: color
            }
            Feature.fromGeometry(Point.fromLngLat(stop.point.lng, stop.point.lat)).apply {
                addNumberProperty("index", stop.index)
                addBooleanProperty("drag", stop.draggable)
                addStringProperty("image", image)
                addStringProperty("ink", ink)
                addStringProperty("name", stop.label)
            }
        }
        val collection = FeatureCollection.fromFeatures(features.list)
        style.getSourceAs<GeoJsonSource>(STOPS_SOURCE)?.setGeoJson(collection) ?: style.addSource(GeoJsonSource(STOPS_SOURCE, collection))
        // Re-added above the trip line and anything added since.
        style.removeLayer(STOPS_LAYER)
        style.addLayer(
            SymbolLayer(STOPS_LAYER, STOPS_SOURCE).apply {
                applyPoiLook(basemapPoiLook(style.json))
                setProperties(
                    PropertyFactory.iconImage(Expression.get("image")),
                    PropertyFactory.iconAllowOverlap(true),
                    PropertyFactory.iconIgnorePlacement(true),
                    PropertyFactory.textField(Expression.get("name")),
                    PropertyFactory.textSize(13f),
                    PropertyFactory.textMaxWidth(8f),
                    PropertyFactory.textAnchor(Property.TEXT_ANCHOR_TOP),
                    PropertyFactory.textOffset(arrayOf(0f, 1.1f)),
                    PropertyFactory.textOptional(true),
                    PropertyFactory.textColor(Expression.get("ink")),
                    PropertyFactory.textHaloColor(LABEL_HALO.getValue(flavor.takeIf { it == "dark" } ?: "light")),
                    PropertyFactory.textHaloWidth(1f),
                )
            },
        )
    }

    StopDrag(state, mapView, features)
}

/** The stop markers last drawn, which a drag redraws with one moved. */
private class StopFeatures {
    var list: List<Feature> = emptyList()
}

/** One line per segment over a wider case, and a dashed connector across any gap between segments, in the route slot. */
private fun Style.showTrip(trip: TripOption?) {
    layers.map { it.id }.filter { it.startsWith(TRIP_PREFIX) }.forEach { removeLayer(it) }
    sources.map { it.id }.filter { it.startsWith(TRIP_PREFIX) }.forEach { removeSource(it) }
    trip ?: return
    val id = "$TRIP_PREFIX${trip.id}"
    val guidance = trip.segments.map(GuidanceSegment::of)
    val replaced = replacedTransferWalks(guidance)
    trip.segments.forEachIndexed { i, seg ->
        if (seg.geometry.size < 2 || i in replaced) return@forEachIndexed
        val source = "$id-segment-$i"
        addSource(segmentSource(source, seg, lineMetrics = false))
        addInSlot(routeLine("$id-segment-case-layer-$i", source, getSegmentCaseColor(seg.mode, seg.lineColor), 8f), "route")
        addInSlot(routeLine("$id-segment-layer-$i", source, getSegmentColor(seg.mode, seg.lineColor), 6f), "route")
    }
    trip.segments.zipWithNext().forEachIndexed { i, (a, b) ->
        val from = a.geometry.lastOrNull() ?: return@forEachIndexed
        val to = b.geometry.firstOrNull() ?: return@forEachIndexed
        if (from == to) return@forEachIndexed
        val source = "$id-connector-$i"
        addSource(GeoJsonSource(source, LineString.fromLngLats(listOf(Point.fromLngLat(from.lng, from.lat), Point.fromLngLat(to.lng, to.lat)))))
        addInSlot(routeLine("$id-connector-case-layer-$i", source, CONNECTOR_CASE, 6f, dashed = true), "route")
        addInSlot(routeLine("$id-connector-layer-$i", source, CONNECTOR, 4f, dashed = true), "route")
    }
    showStationWalks(id, stationWalkRuns(guidance))
}

/** Walks inside stations on top of everything, in the walking colours, a run per floor; every floor full until indoor maps. */
private fun Style.showStationWalks(id: String, runs: List<WalkRun>) {
    if (runs.isEmpty()) return
    val source = "$id-station-walks"
    val features = runs.map { run ->
        Feature.fromGeometry(LineString.fromLngLats(run.coordinates.map { Point.fromLngLat(it[0], it[1]) })).apply { run.level?.let { addNumberProperty("level", it) } }
    }
    addSource(GeoJsonSource(source, FeatureCollection.fromFeatures(features)))
    addLayer(
        LineLayer("$id-station-walk-case", source).withProperties(
            PropertyFactory.lineColor(getSegmentCaseColor("walking", null)),
            PropertyFactory.lineWidth(6f),
            PropertyFactory.lineOpacity(0.35f),
            PropertyFactory.lineCap(Property.LINE_CAP_BUTT),
        ),
    )
    addLayer(
        LineLayer("$id-station-walk", source).withProperties(
            PropertyFactory.lineColor(getSegmentColor("walking", null)),
            PropertyFactory.lineWidth(4f),
            PropertyFactory.lineDasharray(arrayOf(1.4f, 1f)),
        ),
    )
}

private fun segmentSource(id: String, segment: TimelineSegment, lineMetrics: Boolean) = GeoJsonSource(
    id,
    LineString.fromLngLats(segment.geometry.map { Point.fromLngLat(it.lng, it.lat) }),
    GeoJsonOptions().withLineMetrics(lineMetrics),
)

/**
 * Rebuilds one segment coloured by [profile]: its source gains line metrics and both layers draw a `line-gradient` over
 * `line-progress`, the case in the categories' case colours. Null rebuilds it flat (`setSegmentRouteProfile`).
 */
private fun Style.setSegmentRouteProfile(trip: TripOption, index: Int, profile: RouteProfileType?) {
    val id = "$TRIP_PREFIX${trip.id}"
    val source = "$id-segment-$index"
    val mainId = "$id-segment-layer-$index"
    val caseId = "$id-segment-case-layer-$index"
    val ids = layers.map { it.id }
    val above = ids.indexOf(mainId).takeIf { it >= 0 }?.let { ids.getOrNull(it + 1) } ?: return
    val segment = trip.segments[index]
    val edges = legDetail(segment).edges
    val colored = profile != null && edges.isNotEmpty()
    removeLayer(mainId)
    removeLayer(caseId)
    removeSource(source)
    addSource(segmentSource(source, segment, lineMetrics = colored))
    val caseColor = getSegmentCaseColor(segment.mode, segment.lineColor)
    val mainColor = getSegmentColor(segment.mode, segment.lineColor)
    val case = routeLine(caseId, source, caseColor, 8f)
    val main = routeLine(mainId, source, mainColor, 6f)
    if (colored) {
        val total = segment.geometry.zipWithNext().sumOf { (a, b) -> haversineMeters(a.lat, a.lng, b.lat, b.lng) }
        case.setProperties(PropertyFactory.lineGradient(gradient(routeGradientStops(edges, total, profile!!, caseColor, true))))
        main.setProperties(PropertyFactory.lineGradient(gradient(routeGradientStops(edges, total, profile, mainColor, false))))
    }
    addLayerBelow(case, above)
    addLayerBelow(main, above)
}

internal fun gradient(stops: List<GradientStop>): Expression = Expression.interpolate(
    Expression.linear(),
    Expression.lineProgress(),
    *stops.map { Expression.stop(it.fraction, Expression.color(android.graphics.Color.parseColor(it.color))) }.toTypedArray(),
)

/** Instruction points' border colour per mode (`trip-instructions-layer.ts`). */
private val INSTRUCTION_COLORS = mapOf(
    "walking" to "#0089e9",
    "biking" to "#7ca06a",
    "cycling" to "#7ca06a",
    "driving" to "#7965f0",
    "transit" to "#a18559",
    "truck" to "#f86f3b",
)

/**
 * A small white point at each instruction with a coordinate, ringed in its segment's mode colour, keyed by segment and
 * instruction index so a pressed row grows its own point.
 */
private fun Style.showInstructionPoints(trip: TripOption?, highlight: Pair<Int, Int>?) {
    removeLayer(INSTRUCTIONS_LAYER)
    removeSource(INSTRUCTIONS_SOURCE)
    trip ?: return
    val features = trip.segments.flatMapIndexed { s, segment ->
        legDetail(segment).instructions.mapIndexedNotNull { i, instruction ->
            val at = instruction.coordinate ?: return@mapIndexedNotNull null
            Feature.fromGeometry(Point.fromLngLat(at.lng, at.lat)).apply {
                addStringProperty("key", "$s-$i")
                addStringProperty("color", INSTRUCTION_COLORS[segment.mode] ?: INSTRUCTION_COLORS.getValue("walking"))
            }
        }
    }
    if (features.isEmpty()) return
    addSource(GeoJsonSource(INSTRUCTIONS_SOURCE, FeatureCollection.fromFeatures(features)))
    addInSlot(
        CircleLayer(INSTRUCTIONS_LAYER, INSTRUCTIONS_SOURCE).withProperties(
            PropertyFactory.circleColor("#ffffff"),
            PropertyFactory.circleStrokeColor(Expression.get("color")),
            PropertyFactory.circlePitchAlignment(Property.CIRCLE_PITCH_ALIGNMENT_MAP),
        ),
        "route",
    )
    highlightInstructionPoint(highlight)
}

/** 6 pt with a 1.5 pt ring, or 12 pt with a 2 pt ring for the highlighted point. */
private fun Style.highlightInstructionPoint(highlight: Pair<Int, Int>?) {
    val layer = getLayerAs<CircleLayer>(INSTRUCTIONS_LAYER) ?: return
    val key = highlight?.let { (s, i) -> "$s-$i" }.orEmpty()
    val lit = Expression.eq(Expression.get("key"), Expression.literal(key))
    layer.setProperties(
        PropertyFactory.circleRadius(Expression.switchCase(lit, Expression.literal(6f), Expression.literal(3f))),
        PropertyFactory.circleStrokeWidth(Expression.switchCase(lit, Expression.literal(2f), Expression.literal(1.5f))),
    )
}

internal fun routeLine(id: String, source: String, color: String, width: Float, dashed: Boolean = false) = LineLayer(id, source).withProperties(
    PropertyFactory.lineColor(color),
    PropertyFactory.lineWidth(width),
    PropertyFactory.lineOpacity(1f),
    PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
    PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
    *(if (dashed) arrayOf(PropertyFactory.lineDasharray(arrayOf(1f, 2f))) else emptyArray()),
)

/**
 * MapLibre Android has no draggable annotation: a long press on a stop's marker picks it up, the finger moves it, and
 * lifting commits it through [MapCanvasState.onStopDragged].
 */
@SuppressLint("ClickableViewAccessibility")
@Composable
private fun StopDrag(state: MapCanvasState, mapView: MapView, features: StopFeatures) {
    val map = state.map ?: return
    val onDragged by rememberUpdatedState(state.onStopDragged)
    DisposableEffect(map, mapView) {
        var dragging: Int? = null
        val longClick = MapLibreMap.OnMapLongClickListener { latLng ->
            if (onDragged == null) return@OnMapLongClickListener false
            val index = map.stopAt(map.projection.toScreenLocation(latLng), mapView.resources.displayMetrics.density) ?: return@OnMapLongClickListener false
            dragging = index
            map.uiSettings.isScrollGesturesEnabled = false
            true
        }
        map.addOnMapLongClickListener(longClick)
        mapView.setOnTouchListener { _, event ->
            val index = dragging ?: return@setOnTouchListener false
            val latLng = map.projection.fromScreenLocation(PointF(event.x, event.y))
            when (event.actionMasked) {
                MotionEvent.ACTION_MOVE -> map.style?.moveStop(features, index, latLng)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    dragging = null
                    map.uiSettings.isScrollGesturesEnabled = true
                    if (event.actionMasked == MotionEvent.ACTION_UP) onDragged?.invoke(index, Coordinates(latLng.latitude, latLng.longitude))
                }
            }
            true
        }
        onDispose {
            map.removeOnMapLongClickListener(longClick)
            mapView.setOnTouchListener(null)
            map.uiSettings.isScrollGesturesEnabled = true
        }
    }
}

internal fun MapLibreMap.stopAt(tap: PointF, density: Float): Int? {
    if (style?.getLayer(STOPS_LAYER) == null) return null
    val half = HIT_BOX_DP * density / 2
    val feature = queryRenderedFeatures(RectF(tap.x - half, tap.y - half, tap.x + half, tap.y + half), STOPS_LAYER)
        .firstOrNull { it.hasNonNullValueForProperty("drag") && it.getBooleanProperty("drag") } ?: return null
    return if (feature.hasNonNullValueForProperty("index")) feature.getNumberProperty("index").toInt() else null
}

/** Moves the dragged stop's marker under the finger, before the drag is committed. */
private fun Style.moveStop(features: StopFeatures, index: Int, to: LatLng) {
    val moved = features.list.map { feature ->
        if (feature.getNumberProperty("index")?.toInt() == index) Feature.fromGeometry(Point.fromLngLat(to.longitude, to.latitude), feature.properties()) else feature
    }
    getSourceAs<GeoJsonSource>(STOPS_SOURCE)?.setGeoJson(FeatureCollection.fromFeatures(moved))
}
