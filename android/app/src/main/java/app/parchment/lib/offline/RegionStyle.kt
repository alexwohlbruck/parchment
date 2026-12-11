package app.parchment.lib.offline

import app.parchment.types.OfflinePart
import app.parchment.types.OfflineSource
import app.parchment.types.OfflineSourceKind
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * The style each of an area's packs downloads from: exactly the sources the area saves, with the map's own tile URLs.
 * It names no glyphs or sprite: those are bundled, or saved once per device.
 */
object RegionStyle {
    const val HOST = "offline.parchment.invalid"

    fun url(area: String, part: OfflinePart) = "https://$HOST/$area/${part.id}.json"

    /** The area and part an offline style URL names. */
    fun parse(host: String, pathSegments: List<String>): Pair<String, OfflinePart>? {
        if (host != HOST || pathSegments.size != 2 || !pathSegments[1].endsWith(".json")) return null
        val part = OfflinePart.parse(pathSegments[1].removeSuffix(".json")) ?: return null
        return pathSegments[0] to part
    }

    /** The pack a source belongs in, by the zoom its tiles stop at. Sources the app bundles go in none. */
    fun part(source: OfflineSource, bundledOrigins: List<String>): OfflinePart? {
        if (source.tiles.any { tile -> bundledOrigins.any { tile.startsWith(it) } }) return null
        return when (source.kind) {
            OfflineSourceKind.Vector -> OfflinePart.Tiles
            OfflineSourceKind.RasterDem -> OfflinePart.Terrain
            OfflineSourceKind.Raster -> if (source.tileSize == 256) OfflinePart.Raster else OfflinePart.Tiles
        }
    }

    fun split(sources: List<OfflineSource>, bundledOrigins: List<String>): Map<OfflinePart, List<OfflineSource>> =
        sources.mapNotNull { source -> part(source, bundledOrigins)?.let { it to source } }.groupBy({ it.first }, { it.second })

    fun json(area: String, part: OfflinePart, sources: List<OfflineSource>): JsonObject = buildJsonObject {
        put("version", 8)
        put("name", "parchment-offline:$area:${part.id}")
        put("sources", buildJsonObject {
            sources.forEachIndexed { index, source ->
                put("s$index", buildJsonObject {
                    put("type", source.kind.id)
                    put("tiles", JsonArray(source.tiles.map(::JsonPrimitive)))
                    put("minzoom", source.minzoom)
                    put("maxzoom", source.styleMaxzoom ?: source.maxzoom)
                    source.tileSize?.let { put("tileSize", it) }
                    source.encoding?.let { put("encoding", it) }
                    source.bounds?.let { b -> put("bounds", buildJsonArray { listOf(b.west, b.south, b.east, b.north).forEach { add(JsonPrimitive(it)) } }) }
                })
            }
        })
        put("layers", JsonArray(emptyList()))
    }
}
