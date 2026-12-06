package app.parchment.lib.mapstyle

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlin.math.roundToInt

private const val DECK_PALETTE = "parchment:deck-palette"

/** [url] asking for the deck pieces with [param] when [on], and without them otherwise, as the web's `withDeckPieces`. */
fun withDeckPieces(url: String, param: String, on: Boolean): String {
    val plain = url.replace(Regex("&${Regex.escape(param)}(?=&|$)"), "")
    return if (on) "$plain&$param" else plain
}

/** The style with its detail source's tile URLs asking for the deck pieces when [on], set before the style loads. */
fun withDeckTiles(style: String, controls: DeckControls, on: Boolean): String {
    val root = Json.parseToJsonElement(style) as JsonObject
    val sources = root["sources"] as? JsonObject ?: return style
    val detail = sources[controls.detailSource] as? JsonObject ?: return style
    val tiles = detail["tiles"] as? JsonArray ?: return style
    val rewritten = JsonArray(tiles.map { tile -> JsonPrimitive(withDeckPieces((tile as JsonPrimitive).content, controls.tileParam, on)) })
    val sourcesOut = JsonObject(sources + (controls.detailSource to JsonObject(detail + ("tiles" to rewritten))))
    return JsonObject(root + ("sources" to sourcesOut)).toString()
}

/** The tunnel colours from the style's `parchment:deck-palette`, as ARGB colour ints. */
data class TunnelColors(val surface: Int, val concrete: Int, val parapet: Int)

/** The road floor, concrete and wall-top colours of the style's deck palette; null when it has none. */
fun tunnelColors(style: String): TunnelColors? {
    val root = runCatching { Json.parseToJsonElement(style) }.getOrNull() as? JsonObject ?: return null
    val palette = (root["metadata"] as? JsonObject)?.get(DECK_PALETTE) as? JsonObject ?: return null
    fun color(name: String): Int? {
        val rgb = (palette[name] as? JsonArray)?.map { (it as? JsonPrimitive)?.doubleOrNull ?: return null } ?: return null
        if (rgb.size < 3) return null
        val (r, g, b) = rgb.map { (it.coerceIn(0.0, 1.0) * 255).roundToInt() }
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }
    return TunnelColors(color("surface") ?: return null, color("concrete") ?: return null, color("parapet") ?: return null)
}
