package app.parchment.components.map

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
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
import app.parchment.lib.mapstyle.basemapPoiLook
import app.parchment.lib.search.getSearchResultCategory
import app.parchment.lib.search.getSearchResultIconName
import app.parchment.lib.search.getSearchResultIconPack
import app.parchment.stores.place.colorFor
import app.parchment.types.Coordinates
import app.parchment.types.Place
import app.parchment.types.TripOption
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

// The web's services/map/strategies/trip-group.ts (mode colours) and services/layers/markers/waypoints-layer.ts.

/** A stop Directions marks: [plain] draws the hollow ring a From with no place of its own gets. */
data class StopMark(val index: Int, val point: Coordinates, val place: Place?, val label: String, val plain: Boolean)

data class DirectionsDrawing(val trip: TripOption?, val stops: List<StopMark>)

private const val TRIP_PREFIX = "trip-"
private const val STOPS_SOURCE = "directions-waypoints-source-internal"
private const val STOPS_LAYER = "directions-waypoints-internal"
private const val PLAIN_IMAGE = "directions-waypoint-plain"
private const val CONNECTOR_CASE = "#654f2c"
private const val CONNECTOR = "#a18559"
private const val HIT_BOX_DP = 44f
private val LABEL_HALO = mapOf("light" to "#FFFFFF", "dark" to "#0D0D0D")

/** Draws [MapCanvasState.directions] after every style load, and lets a long press drag a stop's marker. */
@Composable
internal fun TripLayerEffect(state: MapCanvasState, mapView: MapView) {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val palette by container.categoryPaletteStore.palette.collectAsStateWithLifecycle()
    val badges = rememberPoiBadges()
    val drawing = state.directions
    val features = remember { StopFeatures() }

    LaunchedEffect(state.loadedStyle, drawing?.trip?.id) {
        state.loadedStyle?.style?.showTrip(drawing?.trip)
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
        val renderer = BadgeRenderer(context, metrics)
        if (style.getImage(PLAIN_IMAGE + flavor) == null) style.addImage(PLAIN_IMAGE + flavor, plainStop(context.resources.displayMetrics.density, dark))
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
                if (style.getImage(image) == null && colors != null) style.addImage(image, renderer.render(pack, icon, colors))
                val color = palette.colorFor(category, dark)
                ink = getCustomColorTint(color, TintVariant.Solid, dark)?.foreground ?: color
            }
            Feature.fromGeometry(Point.fromLngLat(stop.point.lng, stop.point.lat)).apply {
                addNumberProperty("index", stop.index)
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
    trip.segments.forEachIndexed { i, seg ->
        if (seg.geometry.size < 2) return@forEachIndexed
        val source = "$id-segment-$i"
        addSource(GeoJsonSource(source, LineString.fromLngLats(seg.geometry.map { Point.fromLngLat(it.lng, it.lat) })))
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
}

private fun routeLine(id: String, source: String, color: String, width: Float, dashed: Boolean = false) = LineLayer(id, source).withProperties(
    PropertyFactory.lineColor(color),
    PropertyFactory.lineWidth(width),
    PropertyFactory.lineOpacity(1f),
    PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
    PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
    *(if (dashed) arrayOf(PropertyFactory.lineDasharray(arrayOf(1f, 2f))) else emptyArray()),
)

/** The 16 dp ring a stop with no place of its own draws: the background with a 1.5 dp border and a soft shadow. */
private fun plainStop(density: Float, dark: Boolean): Bitmap {
    val radius = 8 * density
    val pad = 4 * density
    val size = (2 * (radius + pad)).toInt()
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val c = size / 2f
    val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x40000000
        maskFilter = BlurMaskFilter(2.5f * density, BlurMaskFilter.Blur.NORMAL)
    }
    canvas.drawCircle(c, c + density, radius, shadow)
    canvas.drawCircle(c, c, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (dark) 0xFF0D0D0D.toInt() else 0xFFFFFFFF.toInt() })
    canvas.drawCircle(c, c, radius - 0.75f * density, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
        color = if (dark) 0x99F5F5F5.toInt() else 0x991A1A1A.toInt()
    })
    return bitmap
}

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

private fun MapLibreMap.stopAt(tap: PointF, density: Float): Int? {
    if (style?.getLayer(STOPS_LAYER) == null) return null
    val half = HIT_BOX_DP * density / 2
    val feature = queryRenderedFeatures(RectF(tap.x - half, tap.y - half, tap.x + half, tap.y + half), STOPS_LAYER).firstOrNull() ?: return null
    return if (feature.hasNonNullValueForProperty("index")) feature.getNumberProperty("index").toInt() else null
}

/** Moves the dragged stop's marker under the finger, before the drag is committed. */
private fun Style.moveStop(features: StopFeatures, index: Int, to: LatLng) {
    val moved = features.list.map { feature ->
        if (feature.getNumberProperty("index")?.toInt() == index) Feature.fromGeometry(Point.fromLngLat(to.longitude, to.latitude), feature.properties()) else feature
    }
    getSourceAs<GeoJsonSource>(STOPS_SOURCE)?.setGeoJson(FeatureCollection.fromFeatures(moved))
}
