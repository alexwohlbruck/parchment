package app.parchment.components.map

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RectF
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.ui.IconResources
import app.parchment.lib.color.ThemeColor
import app.parchment.lib.color.parseCssColor
import app.parchment.lib.color.shade
import app.parchment.lib.layers.BOOKMARKS_CIRCLES_LAYER_ID
import app.parchment.lib.layers.BOOKMARKS_SOURCE_ID
import app.parchment.lib.layers.CollectionStyle
import app.parchment.lib.layers.buildSavedPlacesGeoJSON
import app.parchment.lib.layers.buildSavedPlacesProjection
import app.parchment.lib.layers.selectSavedPlaces
import app.parchment.lib.library.buildCollectionMarkersGeoJSON
import app.parchment.lib.library.collectionMarkerSpec
import app.parchment.lib.library.drawableBookmarks
import app.parchment.lib.library.pointAsBookmark
import app.parchment.lib.mapmarker.MarkerImageSpec
import app.parchment.lib.mapmarker.PlaceMark
import app.parchment.lib.mapmarker.markerImageId
import app.parchment.lib.mapstyle.basemapPoiLook
import kotlin.math.ceil
import kotlin.math.roundToInt
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.expressions.Expression.get
import org.maplibre.android.style.expressions.Expression.interpolate
import org.maplibre.android.style.expressions.Expression.linear
import org.maplibre.android.style.expressions.Expression.literal
import org.maplibre.android.style.expressions.Expression.stop
import org.maplibre.android.style.expressions.Expression.zoom
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.Layer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource

// The web's bookmarks-layer.service.ts and collection-markers-layer.service.ts, with core-layers.ts's paints.

private const val ICONS_LAYER = "bookmarks-icons-internal"
private const val MARKERS_SOURCE = "collection-markers-source-internal"
private const val MARKERS_LAYER = "collection-markers-internal"
private const val LABELS_LAYER = "collection-labels-internal"
private const val PIN_LAYER = "selected-poi"
private const val HIT_BOX_DP = 44f
private const val MARKER_PLATE_SIZE = 19f
private const val MARKER_GLYPH_RATIO = 0.57f
private const val MARKER_IMAGE_SIZE = 24f
private val CONTRAST = mapOf("light" to "#FFFFFF", "dark" to "#0D0D0D")
private val LABEL_HALO = mapOf("light" to "#FFFFFF", "dark" to "#0D0D0D")

/** `markerGlyphSizeForRadius`: the glyph image's scale for a circle of [radius]. */
private fun glyphSize(radius: Float) = ((radius * 2 * MARKER_GLYPH_RATIO / MARKER_IMAGE_SIZE) * 1000).roundToInt() / 1000f

/** A theme colour id as its 500 shade, or the CSS colour an older row stored (`themeColorToHex`). */
fun themeColorHex(color: String): String {
    val hue = ThemeColor.entries.firstOrNull { it.id == color }?.hue ?: return color
    return "#%06X".format(hue.shade(500).toInt() and 0xFFFFFF)
}

/** Every saved place switched on in the layers sheet, as dots that grow into glyph markers. */
@Composable
internal fun SavedPlacesEffect(state: MapCanvasState) {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val collections by container.collectionsStore.collections.collectAsStateWithLifecycle()
    val bookmarks by container.bookmarksStore.bookmarks.collectAsStateWithLifecycle()
    val points by container.privatePointsStore.points.collectAsStateWithLifecycle()
    val layerOverrides by container.layersStore.layerVisibility.collectAsStateWithLifecycle()
    val groupOverrides by container.layersStore.groupVisibility.collectAsStateWithLifecycle()
    val signedIn by container.authStore.signedIn.collectAsStateWithLifecycle()
    val strings = container.strings

    LaunchedEffect(state.loadedStyle, collections, bookmarks, points, layerOverrides, groupOverrides, signedIn) {
        val loaded = state.loadedStyle ?: return@LaunchedEffect
        val style = loaded.style
        val projection = buildSavedPlacesProjection(
            collections, bookmarks, layerOverrides, groupOverrides,
            strings.t("layers.savedPlaces.frequents"), strings.t("layers.savedPlaces.uncategorized"), strings.t("layers.savedPlaces.group"),
            strings.t("layers.savedPlaces.locked"), strings.t("library.entities.collections.untitled"),
        )
        val visibility = if (signedIn) projection.visibility else projection.visibility.copy(enabled = false)
        val byId = collections.associateBy { it.id }
        visibility.collectionIds.mapNotNull { byId[it] }.filter { it.isPrivate && !it.locked && it.id !in points }.forEach { container.privatePointsStore.load(it) }
        val styles = collections.associate { it.id to CollectionStyle(it.icon, it.iconPack, it.iconColor) }
        val places = selectSavedPlaces(bookmarks, points, visibility, styles, ::themeColorHex)
        val flavor = loaded.source.flavor
        val renderer = MarkerRenderer(context)
        places.map { it.iconPack to it.icon }.distinct().forEach { (pack, icon) ->
            val id = "bm-$pack-$icon"
            if (style.getImage(id) == null) style.addImage(id, renderer.glyph(pack, icon, CONTRAST.getValue(flavor)))
        }
        state.savedPlaceLookup = bookmarks.associateBy { it.id } +
            points.values.flatten().associate { point -> point.id to pointAsBookmark(point, byId[point.collectionId]?.userId.orEmpty()) }
        style.setGeoJson(BOOKMARKS_SOURCE_ID, buildSavedPlacesGeoJSON(places).toString())
        style.ensureLayer(CircleLayer(BOOKMARKS_CIRCLES_LAYER_ID, BOOKMARKS_SOURCE_ID).withProperties(
            PropertyFactory.circleColor(get("iconColor")),
            PropertyFactory.circleRadius(interpolate(linear(), zoom(), stop(10.5, 1), stop(13.5, 2.5), stop(14, 6), stop(15, MARKER_PLATE_SIZE / 2))),
            PropertyFactory.circleOpacity(interpolate(linear(), zoom(), stop(10, 0), stop(10.5, 1))),
            PropertyFactory.circleStrokeOpacity(interpolate(linear(), zoom(), stop(10, 0), stop(10.5, 1))),
            PropertyFactory.circleStrokeWidth(interpolate(linear(), zoom(), stop(13.5, 0.5), stop(15, 1.5))),
            PropertyFactory.circleStrokeColor(CONTRAST.getValue(flavor)),
            PropertyFactory.circlePitchAlignment("viewport"),
        ).apply { minZoom = 10f }, UNDER_MARKERS)
        style.ensureLayer(SymbolLayer(ICONS_LAYER, BOOKMARKS_SOURCE_ID).withProperties(
            PropertyFactory.iconImage(Expression.concat(literal("bm-"), get("iconPack"), literal("-"), get("icon"))),
            PropertyFactory.iconSize(interpolate(linear(), zoom(), stop(13.5, glyphSize(2.5f)), stop(14, glyphSize(6f)), stop(15, glyphSize(MARKER_PLATE_SIZE / 2)))),
            PropertyFactory.iconOpacity(interpolate(linear(), zoom(), stop(13.5, 0), stop(14, 1))),
            PropertyFactory.iconAllowOverlap(true),
            PropertyFactory.iconIgnorePlacement(true),
            PropertyFactory.iconPitchAlignment("viewport"),
        ).apply { minZoom = 13.5f }, UNDER_MARKERS)
    }
}

/** The open collection's places as full badges with their own icon and name, at every zoom. */
@Composable
internal fun CollectionMarkersEffect(state: MapCanvasState) {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val places by container.collectionsStore.openPlaces.collectAsStateWithLifecycle()
    val look by produceState<Pair<Style, app.parchment.lib.mapstyle.PoiLook?>?>(null, state.loadedStyle) {
        value = state.loadedStyle?.style?.let { it to basemapPoiLook(it.json) }
    }
    LaunchedEffect(state.loadedStyle, places, look) {
        val loaded = state.loadedStyle ?: return@LaunchedEffect
        val style = loaded.style
        val drawn = drawableBookmarks(places)
        if (drawn.isEmpty()) {
            style.removeLayer(LABELS_LAYER)
            style.removeLayer(MARKERS_LAYER)
            style.removeSource(MARKERS_SOURCE)
            return@LaunchedEffect
        }
        val dark = loaded.source.flavor == "dark"
        val renderer = MarkerRenderer(context)
        val marks = drawn.map { bookmark ->
            val spec = collectionMarkerSpec(bookmark, ::themeColorHex, dark)
            val id = markerImageId(spec)
            if (style.getImage(id) == null) style.addImage(id, renderer.marker(spec))
            PlaceMark(id, spec.paint.ink)
        }
        state.savedPlaceLookup = state.savedPlaceLookup + drawn.associateBy { it.id }
        style.setGeoJson(MARKERS_SOURCE, buildCollectionMarkersGeoJSON(drawn, marks).toString())
        style.ensureLayer(SymbolLayer(MARKERS_LAYER, MARKERS_SOURCE).withProperties(
            PropertyFactory.iconImage(get("markerImage")),
            PropertyFactory.iconAllowOverlap(true),
            PropertyFactory.iconIgnorePlacement(true),
            PropertyFactory.symbolSortKey(get("sortKey")),
        ))
        val labels = SymbolLayer(LABELS_LAYER, MARKERS_SOURCE).withProperties(
            PropertyFactory.textField(get("name")),
            PropertyFactory.textSize(13f),
            PropertyFactory.textFont(arrayOf("DIN Pro Medium", "Arial Unicode MS Regular")),
            PropertyFactory.textMaxWidth(7f),
            PropertyFactory.textLineHeight(1.05f),
            PropertyFactory.textOffset(arrayOf(0f, 1f)),
            PropertyFactory.textAnchor("top"),
            PropertyFactory.textColor(get("ink")),
            PropertyFactory.textHaloColor(LABEL_HALO.getValue(if (dark) "dark" else "light")),
            PropertyFactory.textHaloWidth(1.5f),
            PropertyFactory.textHaloBlur(0.4f),
            PropertyFactory.symbolSortKey(get("sortKey")),
        ).withFilter(Expression.has("name"))
        look?.second?.layout?.get("text-font")?.let { font ->
            runCatching { labels.setProperties(PropertyFactory.textFont(lenientFonts(font.toString()))) }
        }
        style.ensureLayer(labels)
    }
}

/** The saved place under a tap: an open collection's marker first, then a saved-place dot. */
internal fun MapLibreMap.savedPlaceAt(tap: PointF, density: Float): String? {
    val style = style ?: return null
    val layers = listOf(MARKERS_LAYER, ICONS_LAYER, BOOKMARKS_CIRCLES_LAYER_ID).filter { style.getLayer(it) != null }
    if (layers.isEmpty()) return null
    val half = HIT_BOX_DP * density / 2
    val feature = queryRenderedFeatures(RectF(tap.x - half, tap.y - half, tap.x + half, tap.y + half), *layers.toTypedArray()).firstOrNull() ?: return null
    return if (feature.hasNonNullValueForProperty("id")) feature.getStringProperty("id") else null
}

internal fun Style.setGeoJson(source: String, json: String) {
    getSourceAs<GeoJsonSource>(source)?.setGeoJson(json) ?: addSource(GeoJsonSource(source, json))
}

/**
 * Adds the layer once per style (its paint depends only on the style's flavour), below the first of [below] the
 * style has: saved-place dots go under an open collection's markers, and everything under the selected-place pin.
 */
internal fun Style.ensureLayer(layer: Layer, below: List<String> = listOf(PIN_LAYER)) {
    if (getLayer(layer.id) != null) return
    val anchor = below.firstOrNull { getLayer(it) != null }
    if (anchor != null) addLayerBelow(layer, anchor) else addLayer(layer)
}

private val UNDER_MARKERS = listOf(MARKERS_LAYER, LABELS_LAYER, PIN_LAYER)

internal fun lenientFonts(json: String): Array<String> = Regex("\"([^\"]+)\"").findAll(json).map { it.groupValues[1] }.toList().toTypedArray()

/** Bakes the glyph-only and disc marker images, at the device's density so they draw at their CSS size. */
internal class MarkerRenderer(private val context: Context) {
    private val metrics = context.resources.displayMetrics
    private val density = metrics.density

    fun glyph(pack: String, icon: String, color: String): Bitmap {
        val size = ceil(MARKER_IMAGE_SIZE * density).toInt()
        val bitmap = Bitmap.createBitmap(metrics, size, size, Bitmap.Config.ARGB_8888)
        drawGlyph(Canvas(bitmap), pack, icon, size / 2f, size.toFloat(), parseCssColor(color) ?: 0)
        return bitmap
    }

    fun marker(spec: MarkerImageSpec): Bitmap {
        val plate = MARKER_PLATE_SIZE / 2 * density
        val ring = 1.5f * density
        val size = ceil(2 * (plate + ring) + 2).toInt()
        val bitmap = Bitmap.createBitmap(metrics, size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val c = size / 2f
        fun paint(css: String?) = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = css?.let(::parseCssColor) ?: 0 }
        canvas.drawCircle(c, c, plate + ring, paint(spec.paint.ring))
        spec.paint.plate?.let { canvas.drawCircle(c, c, plate, paint(it)) }
        drawGlyph(canvas, spec.pack, spec.name, c, MARKER_PLATE_SIZE * MARKER_GLYPH_RATIO * density, parseCssColor(spec.paint.ink) ?: 0)
        return bitmap
    }

    private fun drawGlyph(canvas: Canvas, pack: String, icon: String, c: Float, glyph: Float, ink: Int) {
        if (icon.isEmpty()) return
        if (pack == "maki") {
            val drawable = ContextCompat.getDrawable(context, IconResources.maki(context, icon))?.mutate() ?: return
            drawable.setTint(ink)
            val half = glyph / 2
            drawable.setBounds((c - half).toInt(), (c - half).toInt(), (c + half).toInt(), (c + half).toInt())
            drawable.draw(canvas)
            return
        }
        val text = IconResources.lucide(context).glyph(icon, fallback = "Bookmark")
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            typeface = ResourcesCompat.getFont(context, R.font.lucide)
            textSize = glyph
            textAlign = Paint.Align.CENTER
        }
        val bounds = android.graphics.Rect().also { paint.getTextBounds(text, 0, text.length, it) }
        canvas.drawText(text, c, c - bounds.exactCenterY(), paint)
    }
}
