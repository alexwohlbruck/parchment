package app.parchment.wear.components.map

import android.graphics.Bitmap
import android.util.DisplayMetrics
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import app.parchment.lib.color.parseCssColor
import app.parchment.types.Coordinates
import app.parchment.wear.services.location.MapFix
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

/**
 * 31i's overlays as layers over `watch-mono`: the route and Backtrack's trail, pins, and the user dot with its accuracy
 * halo and heading cone. The route and the dot are in the accent, the one colour on a grey map.
 */
internal class MapOverlays(private val style: Style, private val pixelRatio: Float) {
    private val pinImages = mutableSetOf<String>()

    fun install(accent: Color, background: Color) {
        listOf(ROUTE, WALKED, TRAIL, PINS, USER).forEach { style.addSource(GeoJsonSource(it)) }
        val round = arrayOf(PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND))
        style.addLayer(LineLayer(ROUTE_CASING, ROUTE).withProperties(*round, PropertyFactory.lineColor(background.toArgb()), PropertyFactory.lineWidth(ROUTE_WIDTH + 2 * CASING_WIDTH)))
        style.addLayer(LineLayer(WALKED, WALKED).withProperties(*round, PropertyFactory.lineColor(accent.toArgb()), PropertyFactory.lineOpacity(WALKED_ALPHA), PropertyFactory.lineWidth(ROUTE_WIDTH)))
        style.addLayer(LineLayer(ROUTE, ROUTE).withProperties(*round, PropertyFactory.lineColor(accent.toArgb()), PropertyFactory.lineWidth(ROUTE_WIDTH)))
        style.addLayer(LineLayer(TRAIL, TRAIL).withProperties(*round, PropertyFactory.lineColor(accent.toArgb()), PropertyFactory.lineWidth(TRAIL_WIDTH), PropertyFactory.lineDasharray(arrayOf(2f, 2f))))
        style.addLayer(
            CircleLayer(HALO, USER).withProperties(PropertyFactory.circleColor(accent.toArgb()), PropertyFactory.circleOpacity(HALO_ALPHA), PropertyFactory.circleRadius(0f), PropertyFactory.circlePitchAlignment(Property.CIRCLE_PITCH_ALIGNMENT_MAP)),
        )
        style.addLayer(
            SymbolLayer(PINS, PINS).withProperties(
                PropertyFactory.iconImage(Expression.get(IMAGE)),
                PropertyFactory.iconSize(Expression.switchCase(Expression.get(SELECTED), Expression.literal(PIN_SELECTED_DP.toFloat() / PIN_DP), Expression.literal(1f))),
                PropertyFactory.symbolSortKey(Expression.switchCase(Expression.get(SELECTED), Expression.literal(1f), Expression.literal(0f))),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true),
            ),
        )
        style.addImage(CONE_IMAGE, coneBitmap(accent))
        style.addLayer(
            SymbolLayer(CONE, USER).withProperties(
                PropertyFactory.iconImage(CONE_IMAGE),
                PropertyFactory.iconRotate(Expression.get(HEADING)),
                PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true),
            ).withFilter(Expression.has(HEADING)),
        )
        style.addLayer(CircleLayer(RING, USER).withProperties(PropertyFactory.circleColor(Color.White.toArgb()), PropertyFactory.circleRadius(DOT_RING)))
        style.addLayer(CircleLayer(DOT, USER).withProperties(PropertyFactory.circleColor(accent.toArgb()), PropertyFactory.circleRadius(DOT_RADIUS)))
    }

    /** The route, the part up to [walkedUpTo] dimmed. */
    fun route(route: List<List<Double>>, walkedUpTo: Int) {
        val points = route.map { Point.fromLngLat(it[0], it[1]) }
        val split = walkedUpTo.coerceIn(0, (points.size - 1).coerceAtLeast(0))
        source(ROUTE)?.setGeoJson(line(points.drop(split)))
        source(WALKED)?.setGeoJson(line(if (split > 0) points.take(split + 1) else emptyList()))
    }

    fun trail(trail: List<Coordinates>) {
        source(TRAIL)?.setGeoJson(line(trail.map { Point.fromLngLat(it.lng, it.lat) }))
    }

    /** Pins with their pictures, each added once as [pinImage] draws it. */
    fun pins(pins: List<MapPin>, selected: String?, image: (MapPin) -> Pair<String, () -> Bitmap?>) {
        val features = pins.mapNotNull { pin ->
            val (name, draw) = image(pin)
            if (name !in pinImages) draw()?.let { style.addImage(name, it); pinImages += name } ?: return@mapNotNull null
            Feature.fromGeometry(Point.fromLngLat(pin.lng, pin.lat)).apply {
                addStringProperty(ID, pin.id)
                addStringProperty(IMAGE, name)
                addBooleanProperty(SELECTED, pin.id == selected)
            }
        }
        source(PINS)?.setGeoJson(FeatureCollection.fromFeatures(features))
    }

    /** The user dot, with a halo when accuracy is worse than 20 m and a cone toward the heading. */
    fun user(fix: MapFix?) {
        if (fix == null) {
            source(USER)?.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
            return
        }
        val dot = Feature.fromGeometry(Point.fromLngLat(fix.lng, fix.lat)).apply { fix.headingDeg?.let { addNumberProperty(HEADING, it) } }
        source(USER)?.setGeoJson(dot)
        val accuracy = fix.accuracyM?.takeIf { it > HALO_MIN_M } ?: 0f
        // Metres to points at zoom 0 on 512-point tiles, doubling with each zoom.
        val atZero = accuracy / (EQUATOR_M_PER_POINT * cos(Math.toRadians(fix.lat)))
        style.getLayer(HALO)?.setProperties(
            PropertyFactory.circleRadius(Expression.interpolate(Expression.exponential(2f), Expression.zoom(), Expression.stop(0, atZero), Expression.stop(MAX_ZOOM, atZero * 2.0.pow(MAX_ZOOM)))),
        )
    }

    private fun source(id: String) = style.getSourceAs<GeoJsonSource>(id)

    private fun line(points: List<Point>): FeatureCollection =
        FeatureCollection.fromFeatures(if (points.size < 2) emptyList() else listOf(Feature.fromGeometry(LineString.fromLngLats(points))))

    private fun coneBitmap(accent: Color): Bitmap = draw(pixelRatio, 2f * CONE_DP) { side ->
        val centre = Offset(side / 2, side / 2)
        drawArc(
            Brush.radialGradient(listOf(accent.copy(alpha = CONE_ALPHA), accent.copy(alpha = 0f)), center = centre, radius = CONE_DP.toFloat()),
            startAngle = -90f - CONE_DEG / 2, sweepAngle = CONE_DEG, useCenter = true,
            topLeft = Offset.Zero, size = Size(side, side),
        )
    }

    companion object {
        /** A pin: [icon] on a disc in [disc], ringed in white; or [picture] in the ring for a friend. */
        fun pinBitmap(pixelRatio: Float, disc: Color, glyph: Color, icon: Painter?, picture: Bitmap?): Bitmap = draw(pixelRatio, PIN_DP + 2 * RING_DP) { side ->
            val centre = Offset(side / 2, side / 2)
            val radius = PIN_DP / 2f
            drawCircle(Color.White, radius + RING_DP, centre)
            if (picture != null) {
                val clip = Path().apply { addOval(androidx.compose.ui.geometry.Rect(centre, radius)) }
                clipPath(clip) {
                    val side = (2 * radius).roundToInt()
                    drawImage(picture.asImageBitmap(), dstOffset = IntOffset((centre.x - radius).roundToInt(), (centre.y - radius).roundToInt()), dstSize = IntSize(side, side))
                }
            } else {
                drawCircle(disc, radius, centre)
                val glyphSize = radius * 1.2f
                if (icon != null) translate(centre.x - glyphSize / 2, centre.y - glyphSize / 2) {
                    with(icon) { draw(Size(glyphSize, glyphSize), colorFilter = ColorFilter.tint(glyph)) }
                }
            }
        }

        /** A bitmap [points] wide at the map's pixel ratio; [block] draws in points across a side of that many. */
        private fun draw(pixelRatio: Float, points: Float, block: DrawScope.(side: Float) -> Unit): Bitmap {
            val px = (points * pixelRatio).roundToInt()
            val image = ImageBitmap(px, px)
            CanvasDrawScope().draw(Density(pixelRatio), LayoutDirection.Ltr, Canvas(image), Size(px.toFloat(), px.toFloat())) {
                scale(pixelRatio, pixelRatio, pivot = Offset.Zero) { block(points) }
            }
            return image.asAndroidBitmap().apply { density = (DisplayMetrics.DENSITY_DEFAULT * pixelRatio).roundToInt() }
        }


        const val PINS = "watch-pins"
        const val ID = "id"
        private const val ROUTE = "watch-route"
        private const val ROUTE_CASING = "watch-route-casing"
        private const val WALKED = "watch-route-walked"
        private const val TRAIL = "watch-trail"
        private const val USER = "watch-user"
        private const val HALO = "watch-user-halo"
        private const val CONE = "watch-user-cone"
        private const val RING = "watch-user-ring"
        private const val DOT = "watch-user-dot"
        private const val CONE_IMAGE = "watch-cone"
        private const val IMAGE = "image"
        private const val SELECTED = "selected"
        private const val HEADING = "heading"
        private const val ROUTE_WIDTH = 5f
        private const val CASING_WIDTH = 1.5f
        private const val TRAIL_WIDTH = 3f
        private const val WALKED_ALPHA = 0.4f
        private const val HALO_ALPHA = 0.15f
        private const val HALO_MIN_M = 20f
        private const val DOT_RING = 9f
        private const val DOT_RADIUS = 6.5f
        private const val RING_DP = 1.5f
        private const val CONE_DP = 40
        private const val CONE_DEG = 60f
        private const val CONE_ALPHA = 0.45f
        private const val MAX_ZOOM = 22
        private const val EQUATOR_M_PER_POINT = 40_075_016.686 / 512
        const val PIN_DP = 28
        const val PIN_SELECTED_DP = 36
        const val PIN_HIT_DP = 44

        fun pinColour(pin: MapPin, accent: Color): Color = pin.colour?.let(::parseCssColor)?.let { Color(it) } ?: accent
    }
}
