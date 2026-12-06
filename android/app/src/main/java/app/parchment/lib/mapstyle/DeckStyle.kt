package app.parchment.lib.mapstyle

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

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

