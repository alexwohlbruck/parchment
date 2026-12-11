package app.parchment.components.map

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import app.parchment.lib.library.ArrowPiece
import app.parchment.lib.library.ROUTE_ARROW_SPACING
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

/** Arrows sit above their line and under the selected place's pin. */
internal val ROUTE_ARROWS_BELOW = listOf("selected-poi")

private const val CHEVRON_IMAGE = "route-builder-chevron"
private const val BIDIRECTIONAL_IMAGE = "route-builder-bidir"

/** Lucide `chevron-right` and `move-horizontal`, on a 24-unit grid. */
private val CHEVRON = listOf(listOf(9f to 18f, 15f to 12f, 9f to 6f))
private val BIDIRECTIONAL = listOf(listOf(2f to 12f, 22f to 12f), listOf(18f to 8f, 22f to 12f, 18f to 16f), listOf(6f to 8f, 2f to 12f, 6f to 16f))

/** The chevrons and two-headed arrows along a route line, on their own source, below [below] (the line's own markers). */
internal fun Style.drawRouteArrows(prefix: String, pieces: List<ArrowPiece>, below: List<String>) {
    clearRouteArrows(prefix)
    if (pieces.isEmpty()) return
    if (getImage(CHEVRON_IMAGE) == null) addImage(CHEVRON_IMAGE, arrowImage(CHEVRON))
    if (getImage(BIDIRECTIONAL_IMAGE) == null) addImage(BIDIRECTIONAL_IMAGE, arrowImage(BIDIRECTIONAL))
    val features = pieces.filter { it.coordinates.size >= 2 }.map { piece ->
        Feature.fromGeometry(LineString.fromLngLats(piece.coordinates.map { Point.fromLngLat(it[0], it[1]) })).apply { addBooleanProperty("bidir", piece.bidirectional) }
    }
    addSource(GeoJsonSource("$prefix-symbols", FeatureCollection.fromFeatures(features)))
    for ((suffix, image, bidirectional) in listOf(Triple("oneway", CHEVRON_IMAGE, false), Triple("bidir", BIDIRECTIONAL_IMAGE, true))) {
        val layer = SymbolLayer("$prefix-line-$suffix", "$prefix-symbols")
            .withFilter(Expression.eq(Expression.get("bidir"), Expression.literal(bidirectional)))
            .withProperties(
                PropertyFactory.symbolPlacement(Property.SYMBOL_PLACEMENT_LINE),
                PropertyFactory.symbolSpacing(ROUTE_ARROW_SPACING),
                PropertyFactory.iconImage(image),
                PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
                PropertyFactory.iconKeepUpright(false),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true),
            )
        ensureLayer(layer, below)
    }
}

internal fun Style.clearRouteArrows(prefix: String) {
    removeLayer("$prefix-line-oneway")
    removeLayer("$prefix-line-bidir")
    removeSource("$prefix-symbols")
}

/** A Lucide glyph in white with a soft dark halo, 22 dp (`ensureLucideImage`). */
private fun arrowImage(paths: List<List<Pair<Float, Float>>>): Bitmap {
    val density = Resources.getSystem().displayMetrics.density
    val size = (22 * density).toInt()
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.scale(size / 24f, size / 24f)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    for ((color, width) in listOf(Color.argb(77, 0, 0, 0) to 4f, Color.WHITE to 2.5f)) {
        paint.color = color
        paint.strokeWidth = width
        for (points in paths) {
            val path = Path().apply { points.forEachIndexed { i, (x, y) -> if (i == 0) moveTo(x, y) else lineTo(x, y) } }
            canvas.drawPath(path, paint)
        }
    }
    return bitmap
}
