package app.parchment.lib.transit

import kotlin.math.min
import kotlin.math.roundToInt

// The web's lib/transit/transit-bullets.ts: Portolan's bullet order, glyph colour and outlines.

/** Portolan's `bullet_order` style knob. */
enum class BulletOrder { Color, Feed, Natural }

/** The outlines Portolan's curation can put a bullet in; circle is the default. */
enum class BulletShape(val id: String) {
    Circle("circle"), Square("square"), Rounded("rounded"), Notch("notch"),
    Diamond("diamond"), Triangle("triangle"), Hexagon("hexagon"), Octagon("octagon");

    /** How much wider than tall the box must be for the outline to hold the same glyphs (Portolan's `SHAPE_PAD`). */
    val pad: Double get() = when (this) {
        Hexagon -> 1.18
        Octagon -> 1.06
        Diamond -> 1.42
        Triangle -> 1.6
        else -> 1.0
    }

    companion object {
        /** A curated shape name; anything missing or unknown is a circle. */
        fun of(id: String?) = entries.firstOrNull { it.id == id } ?: Circle
    }
}

/** What ordering needs to know about a route. */
data class BulletRoute(val label: String, val color: String? = null, val sortOrder: Int? = null, val id: String? = null)

/** Portolan's fallback when nothing gives a route a colour. */
private const val NO_COLOR = "888888"

private val HEX6 = Regex("^[0-9a-fA-F]{6}$")
private val INT = Regex("^[+-]?\\d+$")

/** The colour a bullet groups by: hex without `#`, upper-cased, or the fallback grey. */
fun bulletHex(color: String?): String {
    val hex = color.orEmpty().replace("#", "").trim()
    return if (HEX6.matches(hex)) hex.uppercase() else NO_COLOR
}

/** A whole-string integer, as Go's `strconv.Atoi` decides it: "7X" is not seven. */
private fun asInt(s: String): Long? = s.trim().takeIf { INT.matches(it) }?.toLongOrNull()

/** "2" before "10", numbers before letters, otherwise plain string order. */
fun naturalCmp(a: String, b: String): Int {
    val na = asInt(a)
    val nb = asInt(b)
    if (na != null && nb != null) return na.compareTo(nb)
    if (na != null) return -1
    if (nb != null) return 1
    return a.compareTo(b).coerceIn(-1, 1)
}

/** Ranks colour groups: numbers among themselves numerically, but letter groups before number groups. */
fun lettersFirstCmp(a: String, b: String): Int {
    val na = asInt(a)
    val nb = asInt(b)
    if (na != null && nb != null) return naturalCmp(a, b)
    if (na != null) return 1
    if (nb != null) return -1
    return a.compareTo(b).coerceIn(-1, 1)
}

/** A station's routes in one of Portolan's orders; the input is left as it is. */
fun <T> orderBullets(items: List<T>, policy: BulletOrder = BulletOrder.Color, read: (T) -> BulletRoute): List<T> {
    val meta = items.associateWith { read(it) }
    fun at(item: T) = meta.getValue(item)
    val byId = Comparator<T> { a, b -> at(a).id.orEmpty().compareTo(at(b).id.orEmpty()) }
    return when (policy) {
        BulletOrder.Feed -> {
            fun order(item: T) = at(item).sortOrder?.takeIf { it >= 0 } ?: Int.MAX_VALUE
            items.sortedWith(compareBy<T> { order(it) }.thenComparator { a, b -> naturalCmp(at(a).label, at(b).label) }.then(byId))
        }
        BulletOrder.Natural -> items.sortedWith(Comparator<T> { a, b -> naturalCmp(at(a).label, at(b).label) }.then(byId))
        BulletOrder.Color -> {
            val rep = mutableMapOf<String, String>()
            for (item in items) {
                val hex = bulletHex(at(item).color)
                val label = at(item).label
                val current = rep[hex]
                if (current == null || naturalCmp(label, current) < 0) rep[hex] = label
            }
            items.sortedWith { a, b ->
                val ha = bulletHex(at(a).color)
                val hb = bulletHex(at(b).color)
                if (ha != hb) {
                    lettersFirstCmp(rep.getValue(ha), rep.getValue(hb)).takeIf { it != 0 } ?: ha.compareTo(hb)
                } else {
                    naturalCmp(at(a).label, at(b).label).takeIf { it != 0 } ?: byId.compare(a, b)
                }
            }
        }
    }
}

/** Perceived luminance, 0–255, with the bullet baker's weights. */
fun bulletLuma(color: String?): Double {
    val n = bulletHex(color).toInt(16)
    return 0.299 * (n shr 16) + 0.587 * ((n shr 8) and 255) + 0.114 * (n and 255)
}

/** The glyph colour: a curated 6-hex wins, else dark on a light bullet (above 160) and white otherwise. */
fun bulletTextColor(color: String?, curated: String? = null): String {
    val own = curated.orEmpty().replace("#", "").trim()
    if (HEX6.matches(own)) return "#$own"
    return if (bulletLuma(color) > 160) "#111111" else "#ffffff"
}

/** A GTFS colour as `#hex`, whether or not the feed wrote the `#`. */
fun routeHex(color: String) = if (color.startsWith("#")) color else "#$color"

/**
 * A bullet's outline at a box [height], in the units [height] is in: the web's `bulletGeometry`. Corner radii are
 * top-left, top-right, bottom-right, bottom-left; [polygon] holds the angular outlines' vertices as fractions of the box.
 */
data class BulletGeometry(
    val minWidth: Double,
    val height: Double,
    val corners: List<Double>,
    val polygon: List<Pair<Double, Double>>? = null,
    val textShift: Double = 0.0,
) {
    /** A clipped outline takes neither a border nor a shadow. */
    val clipped: Boolean get() = polygon != null
}

/** The baker's ratios are for its 14 px box, so a bullet of any size has the same shape as the one in the tiles. */
fun bulletGeometry(shape: BulletShape, compact: Boolean, height: Double): BulletGeometry {
    val boxHeight = if (shape == BulletShape.Triangle) height * 1.15 else height
    val minWidth = (height * shape.pad).roundToInt().toDouble()
    fun r(px: Double) = ((px / 14) * height * 10).roundToInt() / 10.0
    fun all(radius: Double) = List(4) { radius }
    val textShift = if (shape == BulletShape.Triangle) ((2.5 / 14) * height * 10).roundToInt() / 10.0 else 0.0
    val base = BulletGeometry(minWidth, boxHeight.roundToInt().toDouble(), all(0.0), textShift = textShift)
    return when (shape) {
        BulletShape.Square -> base
        BulletShape.Rounded -> base.copy(corners = all(r(min(4.0, 14.0 / 3))))
        BulletShape.Notch -> base.copy(corners = listOf(0.0, r(min(6.0, 7.0)), 0.0, 0.0))
        BulletShape.Diamond -> base.copy(polygon = listOf(0.5 to 0.0, 1.0 to 0.5, 0.5 to 1.0, 0.0 to 0.5))
        BulletShape.Triangle -> base.copy(polygon = listOf(0.5 to 0.0, 1.0 to 1.0, 0.0 to 1.0))
        BulletShape.Hexagon -> base.copy(polygon = listOf(0.25 to 0.0, 0.75 to 0.0, 1.0 to 0.5, 0.75 to 1.0, 0.25 to 1.0, 0.0 to 0.5))
        BulletShape.Octagon -> base.copy(
            polygon = listOf(0.29 to 0.0, 0.71 to 0.0, 1.0 to 0.29, 1.0 to 0.71, 0.71 to 1.0, 0.29 to 1.0, 0.0 to 0.71, 0.0 to 0.29),
        )
        BulletShape.Circle -> base.copy(corners = all(if (compact) Double.POSITIVE_INFINITY else r(3.5)))
    }
}

/** How far to move a label from advance-centred, and how far below the box's centre its baseline goes. */
data class LabelNudge(val dx: Float, val baseline: Float)

/** Centres a label by its ink: the glyphs' own bounds across, capital height down, rather than the font's metrics. */
fun labelNudge(advance: Float, inkLeft: Float, inkRight: Float, capHeight: Float) =
    LabelNudge(advance / 2 - (inkLeft + inkRight) / 2, capHeight / 2)

/** One or two glyphs sit in a 1:1 box; a longer label is a pill. */
fun isCompactBullet(label: String) = label.length <= 2
