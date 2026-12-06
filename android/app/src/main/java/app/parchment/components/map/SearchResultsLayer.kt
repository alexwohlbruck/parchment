package app.parchment.components.map

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.ui.IconResources
import app.parchment.lib.color.TintVariant
import app.parchment.lib.color.getCustomColorTint
import app.parchment.lib.color.parseCssColor
import app.parchment.lib.mapstyle.PoiBadgeColors
import app.parchment.lib.mapstyle.PoiBadgeMetrics
import app.parchment.lib.mapstyle.PoiBadgePalette
import app.parchment.lib.mapstyle.PoiLook
import app.parchment.lib.mapstyle.basemapPoiLook
import app.parchment.lib.search.getSearchResultCategory
import app.parchment.lib.search.getSearchResultIconName
import app.parchment.lib.search.getSearchResultIconPack
import app.parchment.stores.place.colorFor
import app.parchment.types.Place
import kotlin.math.ceil
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.floatOrNull
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.LayoutPropertyValue
import org.maplibre.android.style.layers.PaintPropertyValue
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.PropertyValue
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

// The web's search-results-layer.service.ts and SearchResultMarker: every result as the basemap's own POI badge, with its name.

private const val SOURCE = "search-results-source-internal"
private const val LAYER = "search-results-labels-internal"
private const val PIN_LAYER = "selected-poi"
private const val HIT_BOX_DP = 44f
private val LABEL_HALO = mapOf("light" to "#FFFFFF", "dark" to "#0D0D0D")

/** The lettering a label takes when the style has no labelled POI layer to borrow from (`POI_LABEL_LAYOUT`). */
private val FALLBACK_LAYOUT: Array<PropertyValue<*>> = arrayOf(
    PropertyFactory.textSize(13f),
    PropertyFactory.textFont(arrayOf("DIN Pro Medium", "Arial Unicode MS Regular")),
    PropertyFactory.textMaxWidth(7f),
    PropertyFactory.textLineHeight(1.05f),
    PropertyFactory.textOffset(arrayOf(0f, 1f)),
    PropertyFactory.textAnchor("top"),
)

/** Draws [MapCanvasState.searchResults] over the basemap, and again after every style load. */
@Composable
internal fun SearchResultsEffect(state: MapCanvasState) {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val palette by container.categoryPaletteStore.palette.collectAsStateWithLifecycle()
    val badges by produceState<Pair<PoiBadgePalette, PoiBadgeMetrics>?>(null) {
        val service = container.basemapStyleService
        val colors = service.dataFile("poi-badge-colors.json")?.let(PoiBadgePalette::parse) ?: return@produceState
        value = colors to (service.dataFile("poi-badge-metrics.json")?.let(PoiBadgePalette::parseMetrics) ?: PoiBadgeMetrics())
    }
    val look = remember { mutableStateOf<Pair<Style, PoiLook?>?>(null) }
    LaunchedEffect(state.loadedStyle, state.searchResults, palette, badges) {
        val loaded = state.loadedStyle ?: return@LaunchedEffect
        val style = loaded.style
        val results = state.searchResults.orEmpty()
        if (results.isEmpty()) {
            style.removeLayer(LAYER)
            style.removeSource(SOURCE)
            return@LaunchedEffect
        }
        val (badgePalette, metrics) = badges ?: return@LaunchedEffect
        val flavor = loaded.source.flavor
        val dark = flavor == "dark"
        val poiLook = look.value?.takeIf { it.first === style }?.second
            ?: basemapPoiLook(style.json).also { look.value = style to it }
        val renderer = BadgeRenderer(context, metrics)

        val features = results.mapIndexedNotNull { index, place ->
            val center = place.geometry?.value?.center ?: return@mapIndexedNotNull null
            val category = getSearchResultCategory(place)
            val colors = badgePalette.colors(category, flavor) ?: return@mapIndexedNotNull null
            val icon = getSearchResultIconName(place)
            val pack = getSearchResultIconPack(place)
            val image = "search-badge|$pack|$icon|$category|$flavor"
            if (style.getImage(image) == null) style.addImage(image, renderer.render(pack, icon, colors))
            val categoryColor = palette.colorFor(category, dark)
            Feature.fromGeometry(Point.fromLngLat(center.lng, center.lat)).apply {
                addStringProperty("id", place.id)
                addStringProperty("badge", image)
                addStringProperty("ink", getCustomColorTint(categoryColor, TintVariant.Solid, dark)?.foreground ?: categoryColor)
                addNumberProperty("sortKey", index)
                labelName(place)?.let { addStringProperty("name", it) }
            }
        }
        val collection = FeatureCollection.fromFeatures(features)
        style.getSourceAs<GeoJsonSource>(SOURCE)?.setGeoJson(collection) ?: style.addSource(GeoJsonSource(SOURCE, collection))
        if (style.getLayer(LAYER) == null) {
            val layer = SymbolLayer(LAYER, SOURCE)
            if (style.getLayer(PIN_LAYER) != null) style.addLayerBelow(layer, PIN_LAYER) else style.addLayer(layer)
        }
        style.getLayerAs<SymbolLayer>(LAYER)?.apply {
            if (poiLook == null) setProperties(*FALLBACK_LAYOUT) else applyLook(poiLook)
            setProperties(
                PropertyFactory.textHaloColor(LABEL_HALO.getValue(if (dark) "dark" else "light")),
                PropertyFactory.textHaloWidth(1.5f),
                PropertyFactory.textHaloBlur(0.4f),
            )
            poiLook?.paint?.let { applyProperties(it, paint = true) }
            setProperties(
                PropertyFactory.iconImage(Expression.get("badge")),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true),
                PropertyFactory.textOptional(true),
                PropertyFactory.textField(Expression.coalesce(Expression.get("name"), Expression.literal(""))),
                PropertyFactory.textColor(Expression.get("ink")),
                PropertyFactory.symbolSortKey(Expression.get("sortKey")),
            )
        }
    }
}

/** The id of the search result badge under a tap, in a touch-sized box. */
internal fun MapLibreMap.searchResultAt(tap: PointF, density: Float): String? {
    if (style?.getLayer(LAYER) == null) return null
    val half = HIT_BOX_DP * density / 2
    val feature = queryRenderedFeatures(RectF(tap.x - half, tap.y - half, tap.x + half, tap.y + half), LAYER).firstOrNull() ?: return null
    return if (feature.hasNonNullValueForProperty("id")) feature.getStringProperty("id") else null
}

/** The place's name for its label, unless it has none or the name is only its type. */
private fun labelName(place: Place): String? {
    val name = place.name?.value?.takeIf { it.isNotEmpty() } ?: return null
    return name.takeIf { it != place.placeType?.value }
}

private fun SymbolLayer.applyLook(look: PoiLook) = applyProperties(look.layout, paint = false)

/** Sets style-JSON properties on the layer; one the engine refuses is skipped. */
private fun SymbolLayer.applyProperties(properties: Map<String, JsonElement>, paint: Boolean) {
    for ((name, json) in properties) {
        val value = styleValue(name, json) ?: continue
        runCatching { setProperties(if (paint) PaintPropertyValue(name, value) else LayoutPropertyValue(name, value)) }
    }
}

/** A style-JSON value as the engine takes it: an expression, a number, a string, a boolean or an array of them. */
private fun styleValue(name: String, json: JsonElement): Any? = when (json) {
    is JsonPrimitive -> when {
        json.isString -> json.content
        json.booleanOrNull != null -> json.booleanOrNull
        else -> json.floatOrNull
    }
    is JsonArray -> {
        val items = json.filterIsInstance<JsonPrimitive>()
        when {
            items.size != json.size -> runCatching { Expression.Converter.convert(json.toString()) }.getOrNull()
            items.all { !it.isString } -> items.mapNotNull { it.floatOrNull }.toTypedArray()
            // A font stack is a list of names, not an expression.
            name == "text-font" && items.all { it.isString } && items.first().content !in setOf("literal", "step", "match", "case", "coalesce") ->
                items.map { it.content }.toTypedArray()
            name.endsWith("-anchor") && name.startsWith("text-variable") -> items.map { it.content }.toTypedArray()
            else -> runCatching { Expression.Converter.convert(json.toString()) }.getOrNull()
        }
    }
    else -> null
}

/**
 * Draws a badge as `composeBadge` does: a soft lift under it, a ring outside the plate, the plate, and the glyph in the ink,
 * at the device's density so the engine draws it at [PoiBadgeMetrics.plateSize] points.
 */
private class BadgeRenderer(private val context: Context, private val metrics: PoiBadgeMetrics) {
    private val displayMetrics = context.resources.displayMetrics
    private val density = displayMetrics.density

    fun render(pack: String, icon: String, colors: PoiBadgeColors): Bitmap {
        val plate = (metrics.plateSize / 2 * density).toFloat()
        val ring = (metrics.ringWidth * density).toFloat()
        val blur = (metrics.liftBlur * density).toFloat()
        val drop = (metrics.liftDrop * density).toFloat()
        val outer = plate + ring
        val size = ceil(2 * (outer + 2 * blur + drop)).toInt()
        val bitmap = Bitmap.createBitmap(displayMetrics, size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val c = size / 2f
        fun paint(css: String) = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = parseCssColor(css) ?: 0 }

        canvas.drawCircle(c, c + drop, outer, paint(colors.lift).apply { if (blur > 0) maskFilter = BlurMaskFilter(2 * blur, BlurMaskFilter.Blur.NORMAL) })
        canvas.drawCircle(c, c, outer, paint(colors.ring))
        canvas.drawCircle(c, c, plate, paint(colors.plate))
        val glyph = (metrics.plateSize * metrics.glyphRatio * density).toFloat()
        val ink = parseCssColor(colors.ink) ?: 0
        if (pack == "maki") drawMaki(canvas, icon, c, glyph, ink) else drawLucide(canvas, icon, c, glyph, ink)
        return bitmap
    }

    private fun drawLucide(canvas: Canvas, icon: String, c: Float, glyph: Float, ink: Int) {
        val text = IconResources.lucide(context).glyph(icon, fallback = "MapPin")
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            typeface = lucideTypeface(context)
            textSize = glyph
            textAlign = Paint.Align.CENTER
        }
        val bounds = android.graphics.Rect().also { paint.getTextBounds(text, 0, text.length, it) }
        canvas.drawText(text, c, c - bounds.exactCenterY(), paint)
    }

    private fun drawMaki(canvas: Canvas, icon: String, c: Float, glyph: Float, ink: Int) {
        val drawable = ContextCompat.getDrawable(context, IconResources.maki(context, icon))?.mutate() ?: return
        drawable.setTint(ink)
        val half = glyph / 2
        drawable.setBounds((c - half).toInt(), (c - half).toInt(), (c + half).toInt(), (c + half).toInt())
        drawable.draw(canvas)
    }

    companion object {
        @Volatile private var lucide: Typeface? = null

        fun lucideTypeface(context: Context): Typeface =
            lucide ?: (ResourcesCompat.getFont(context, R.font.lucide) ?: Typeface.DEFAULT).also { lucide = it }
    }
}
