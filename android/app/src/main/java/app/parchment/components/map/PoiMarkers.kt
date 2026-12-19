package app.parchment.components.map

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.ui.IconResources
import app.parchment.lib.color.parseCssColor
import app.parchment.lib.mapstyle.PoiBadgeColors
import app.parchment.lib.mapstyle.PoiBadgeMetrics
import app.parchment.lib.mapstyle.PoiBadgePalette
import app.parchment.lib.mapstyle.PoiLook
import app.parchment.lib.mapmarker.MarkerImageSpec
import kotlin.math.ceil
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.floatOrNull
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.LayoutPropertyValue
import org.maplibre.android.style.layers.PaintPropertyValue
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.PropertyValue
import org.maplibre.android.style.layers.SymbolLayer

// The pieces map markers share with the basemap's own POIs: its badge colours and metrics, its lettering, and the badge drawing.

/** The basemap's POI badge colours and metrics, once loaded. */
@Composable
internal fun rememberPoiBadges(): Pair<PoiBadgePalette, PoiBadgeMetrics>? {
    val container = LocalAppContainer.current
    val badges by produceState<Pair<PoiBadgePalette, PoiBadgeMetrics>?>(null) {
        val service = container.basemapStyleService
        val colors = service.dataFile("poi-badge-colors.json")?.let(PoiBadgePalette::parse) ?: return@produceState
        value = colors to (service.dataFile("poi-badge-metrics.json")?.let(PoiBadgePalette::parseMetrics) ?: PoiBadgeMetrics())
    }
    return badges
}

/** The lettering a label takes when the style has no labelled POI layer to borrow from (`POI_LABEL_LAYOUT`). */
private val FALLBACK_LAYOUT: Array<PropertyValue<*>> = arrayOf(
    PropertyFactory.textSize(13f),
    PropertyFactory.textFont(arrayOf("DIN Pro Medium", "Arial Unicode MS Regular")),
    PropertyFactory.textMaxWidth(7f),
    PropertyFactory.textLineHeight(1.05f),
    PropertyFactory.textOffset(arrayOf(0f, 1f)),
    PropertyFactory.textAnchor("top"),
)

/** The basemap's POI lettering on [this], or [FALLBACK_LAYOUT] when the style has no labelled POI layer. */
internal fun SymbolLayer.applyPoiLook(look: PoiLook?) {
    if (look == null) setProperties(*FALLBACK_LAYOUT) else applyProperties(look.layout, paint = false)
}

/** Sets style-JSON properties on the layer; one the engine refuses is skipped. */
internal fun SymbolLayer.applyProperties(properties: Map<String, JsonElement>, paint: Boolean) {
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

internal const val MARKER_PLATE_SIZE = 19f
internal const val MARKER_GLYPH_RATIO = 0.57f
internal const val MARKER_IMAGE_SIZE = 24f

/**
 * Every map marker image the app bakes: search and stop badges, saved-place glyphs, collection and recent markers, and the
 * plain stop ring. Drawn at the device's density so the engine shows them at their CSS size.
 */
internal class MarkerRenderer(private val context: Context) {
    private val displayMetrics = context.resources.displayMetrics
    private val density = displayMetrics.density

    /**
     * A badge as `composeBadge` draws it: a soft lift under it, a ring outside the plate, the plate, and the glyph in the
     * ink, [PoiBadgeMetrics.plateSize] points across.
     */
    fun badge(pack: String, icon: String, colors: PoiBadgeColors, metrics: PoiBadgeMetrics): Bitmap {
        val plate = (metrics.plateSize / 2 * density).toFloat()
        val ring = (metrics.ringWidth * density).toFloat()
        val blur = (metrics.liftBlur * density).toFloat()
        val drop = (metrics.liftDrop * density).toFloat()
        val outer = plate + ring
        val size = ceil(2 * (outer + 2 * blur + drop)).toInt()
        val (bitmap, canvas) = canvas(size)
        val c = size / 2f
        canvas.drawCircle(c, c + drop, outer, paint(colors.lift).apply { if (blur > 0) maskFilter = BlurMaskFilter(2 * blur, BlurMaskFilter.Blur.NORMAL) })
        canvas.drawCircle(c, c, outer, paint(colors.ring))
        canvas.drawCircle(c, c, plate, paint(colors.plate))
        drawGlyph(canvas, pack, icon, c, (metrics.plateSize * metrics.glyphRatio * density).toFloat(), parseCssColor(colors.ink) ?: 0, "MapPin")
        return bitmap
    }

    /**
     * A solid disc in [plate] with the glyph in [ink], [sizePx] across: an `ItemIcon` circle tile as a bitmap, or a badge
     * when its outer [ringShare] of the radius is drawn in [ring].
     */
    fun disc(pack: String, icon: String, plate: Int, ink: Int, sizePx: Int, ring: Int = plate, ringShare: Float = 0f): Bitmap {
        val (bitmap, canvas) = canvas(sizePx)
        val c = sizePx / 2f
        val inner = c * (1 - ringShare)
        canvas.drawCircle(c, c, c, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ring })
        canvas.drawCircle(c, c, inner, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = plate })
        drawGlyph(canvas, pack, icon, c, 2 * inner * MARKER_GLYPH_RATIO, ink, "MapPin")
        return bitmap
    }

    /** The bare glyph a saved-place dot grows into. */
    fun glyph(pack: String, icon: String, color: String): Bitmap {
        val size = ceil(MARKER_IMAGE_SIZE * density).toInt()
        val (bitmap, canvas) = canvas(size)
        drawGlyph(canvas, pack, icon, size / 2f, size.toFloat(), parseCssColor(color) ?: 0)
        return bitmap
    }

    /** A collection or recent place marker: ring, plate unless it's a glyph marker, and the glyph. */
    fun marker(spec: MarkerImageSpec): Bitmap {
        val plate = MARKER_PLATE_SIZE / 2 * density
        val ring = 1.5f * density
        val size = ceil(2 * (plate + ring) + 2).toInt()
        val (bitmap, canvas) = canvas(size)
        val c = size / 2f
        canvas.drawCircle(c, c, plate + ring, paint(spec.paint.ring))
        spec.paint.plate?.let { canvas.drawCircle(c, c, plate, paint(it)) }
        drawGlyph(canvas, spec.pack, spec.name, c, MARKER_PLATE_SIZE * MARKER_GLYPH_RATIO * density, parseCssColor(spec.paint.ink) ?: 0)
        return bitmap
    }

    /** A canvas text plate (`text-plates.ts`): a 24 dp rounded card, 6 dp corners, the border at 45 %, stretched in the middle. */
    fun textPlate(fill: String, border: String?): Bitmap {
        val size = ceil(24 * density).toInt()
        val (bitmap, canvas) = canvas(size)
        val inset = density
        val rect = android.graphics.RectF(inset, inset, size - inset, size - inset)
        canvas.drawRoundRect(rect, 6 * density, 6 * density, paint(fill))
        border?.let {
            canvas.drawRoundRect(rect, 6 * density, 6 * density, paint(it).apply {
                style = Paint.Style.STROKE
                strokeWidth = density
                alpha = (0.45f * 255).toInt()
            })
        }
        return bitmap
    }

    /** The 16 dp ring a directions stop with no place of its own draws: the background with a 1.5 dp border and a soft shadow. */
    fun plainStop(dark: Boolean): Bitmap {
        val radius = 8 * density
        val size = (2 * (radius + 4 * density)).toInt()
        val (bitmap, canvas) = canvas(size)
        val c = size / 2f
        canvas.drawCircle(c, c + density, radius, paint(PLAIN_STOP_SHADOW).apply { maskFilter = BlurMaskFilter(2.5f * density, BlurMaskFilter.Blur.NORMAL) })
        canvas.drawCircle(c, c, radius, paint(if (dark) "#0D0D0D" else "#FFFFFF"))
        canvas.drawCircle(c, c, radius - 0.75f * density, paint(if (dark) "#F5F5F599" else "#1A1A1A99").apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.5f * density
        })
        return bitmap
    }

    /**
     * A read-only route builder handle (`RouteBuilderWaypointMarker`): 20 px across with a soft shadow, the start solid in
     * [color] with a white dot, the end white with a [color] ring and dot.
     */
    fun routeEndpoint(end: Boolean, color: String): Bitmap {
        val radius = 10 * density
        val size = (2 * (radius + 4 * density)).toInt()
        val (bitmap, canvas) = canvas(size)
        val c = size / 2f
        canvas.drawCircle(c, c + density, radius, paint(PLAIN_STOP_SHADOW).apply { maskFilter = BlurMaskFilter(2f * density, BlurMaskFilter.Blur.NORMAL) })
        canvas.drawCircle(c, c, radius, paint(if (end) color else "#FFFFFF"))
        val ring = (if (end) 3 else 2) * density
        canvas.drawCircle(c, c, radius - ring, paint(if (end) "#FFFFFF" else color))
        canvas.drawCircle(c, c, 3 * density, paint(if (end) color else "#FFFFFF"))
        return bitmap
    }

    /** A live vehicle (`TransitVehicleMarker`): a 24 dp disc in its line's [color] with a 2 dp white border and the white mode [icon]. */
    fun vehicle(color: String, icon: String): Bitmap {
        val radius = VEHICLE_SIZE / 2 * density
        val size = ceil(2 * (radius + 3 * density)).toInt()
        val (bitmap, canvas) = canvas(size)
        val c = size / 2f
        canvas.drawCircle(c, c + density, radius, paint(PLAIN_STOP_SHADOW).apply { maskFilter = BlurMaskFilter(2f * density, BlurMaskFilter.Blur.NORMAL) })
        canvas.drawCircle(c, c, radius, paint("#FFFFFF"))
        canvas.drawCircle(c, c, radius - 2 * density, paint(color))
        drawGlyph(canvas, "lucide", icon, c, 13 * density, parseCssColor("#FFFFFF") ?: 0, "BusFront")
        return bitmap
    }

    /** The heading wedge drawn under a [vehicle], pointing up so the engine can turn it by the bearing. */
    fun vehicleHeading(color: String): Bitmap {
        val size = ceil(VEHICLE_HEADING_SIZE * density).toInt()
        val (bitmap, canvas) = canvas(size)
        val c = size / 2f
        val tip = 1.5f * density
        val half = 5 * density
        val base = c - (VEHICLE_SIZE / 2 - 3) * density
        val wedge = android.graphics.Path().apply {
            moveTo(c, tip)
            lineTo(c + half, base)
            lineTo(c - half, base)
            close()
        }
        canvas.drawPath(wedge, paint("#FFFFFF").apply { style = Paint.Style.STROKE; strokeWidth = 2 * density; strokeJoin = Paint.Join.ROUND })
        canvas.drawPath(wedge, paint(color))
        return bitmap
    }

    private fun canvas(size: Int): Pair<Bitmap, Canvas> =
        Bitmap.createBitmap(displayMetrics, size, size, Bitmap.Config.ARGB_8888).let { it to Canvas(it) }

    private fun paint(css: String?) = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = css?.let(::parseCssColor) ?: 0 }

    private fun drawGlyph(canvas: Canvas, pack: String, icon: String, c: Float, glyph: Float, ink: Int, fallback: String = "Bookmark") {
        if (icon.isEmpty()) return
        if (pack == "maki") {
            val drawable = ContextCompat.getDrawable(context, IconResources.maki(context, icon))?.mutate() ?: return
            drawable.setTint(ink)
            val half = glyph / 2
            drawable.setBounds((c - half).toInt(), (c - half).toInt(), (c + half).toInt(), (c + half).toInt())
            drawable.draw(canvas)
            return
        }
        val text = IconResources.lucide(context).glyph(icon, fallback = fallback)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            typeface = lucideTypeface(context)
            textSize = glyph
            textAlign = Paint.Align.CENTER
        }
        val bounds = android.graphics.Rect().also { paint.getTextBounds(text, 0, text.length, it) }
        canvas.drawText(text, c, c - bounds.exactCenterY(), paint)
    }

    companion object {
        private const val PLAIN_STOP_SHADOW = "#00000040"
        private const val VEHICLE_SIZE = 24f
        private const val VEHICLE_HEADING_SIZE = 40f
        @Volatile private var lucide: Typeface? = null

        fun lucideTypeface(context: Context): Typeface =
            lucide ?: (ResourcesCompat.getFont(context, R.font.lucide) ?: Typeface.DEFAULT).also { lucide = it }
    }
}
