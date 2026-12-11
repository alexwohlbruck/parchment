package app.parchment.lib.mapmarker

import app.parchment.lib.color.TintVariant
import app.parchment.lib.color.getCustomColorTint

// The web's lib/map-marker/marker-paint.ts and the spec half of marker-image.ts.

/** `disc` is a place, `square` a station, `glyph` the bare icon on a halo. */
enum class MarkerShape(val id: String) { Disc("disc"), Square("square"), Glyph("glyph") }

/** [plate] is null for a glyph marker, which leans on [ring] as a halo. */
data class MarkerPaint(val plate: String?, val ink: String, val ring: String)

val MARKER_HALO = mapOf("light" to "#FFFFFF", "dark" to "#0D0D0D")

/** The plate, glyph and ring [color] tints to; an unparseable colour draws a flat marker rather than none. */
fun markerPaint(color: String, shape: MarkerShape, isDark: Boolean): MarkerPaint {
    val halo = MARKER_HALO.getValue(if (isDark) "dark" else "light")
    val variant = if (shape == MarkerShape.Glyph) TintVariant.Ghost else TintVariant.Solid
    val tint = getCustomColorTint(color, variant, isDark)
    if (shape == MarkerShape.Glyph) return MarkerPaint(null, tint?.foreground ?: color, halo)
    val ink = tint?.foreground ?: if (isDark) "#0C0C0C" else "#FFFFFF"
    return MarkerPaint(tint?.background ?: color, ink, tint?.ring ?: ink)
}

/** One baked marker image: [name] is the glyph, or empty for a bare plate. */
data class MarkerImageSpec(val shape: MarkerShape, val pack: String, val name: String, val paint: MarkerPaint)

/** A feature's registered marker image and the ink its label is drawn in. */
data class PlaceMark(val image: String, val ink: String)

const val MARKER_IMAGE_PREFIX = "pm|"

fun markerImageId(spec: MarkerImageSpec): String = listOf(
    MARKER_IMAGE_PREFIX + spec.shape.id,
    spec.pack,
    spec.name,
    spec.paint.plate.orEmpty(),
    spec.paint.ink,
    spec.paint.ring,
).joinToString("|")
