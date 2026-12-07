package app.parchment.lib.transit

// The glyph-colour rules from the web's lib/transit/transit-bullets.ts. Curated outlines come with the Transit feature.

/** Portolan's fallback when nothing gives a route a colour. */
private const val NO_COLOR = "888888"

private val HEX6 = Regex("^[0-9a-fA-F]{6}$")

/** The colour a bullet groups by: hex without `#`, upper-cased, or the fallback grey. */
fun bulletHex(color: String?): String {
    val hex = color.orEmpty().replace("#", "").trim()
    return if (HEX6.matches(hex)) hex.uppercase() else NO_COLOR
}

/** Perceived luminance, 0–255, with the bullet baker's weights. */
fun bulletLuma(color: String?): Double {
    val n = bulletHex(color).toInt(16)
    return 0.299 * (n shr 16) + 0.587 * ((n shr 8) and 255) + 0.114 * (n and 255)
}

/** The glyph colour when curation names none: dark on a light bullet (above 160), white otherwise. */
fun bulletTextColor(color: String?, curated: String? = null): String {
    val own = curated.orEmpty().replace("#", "").trim()
    if (HEX6.matches(own)) return "#$own"
    return if (bulletLuma(color) > 160) "#111111" else "#ffffff"
}
