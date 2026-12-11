package app.parchment.lib.offline

import app.parchment.types.OfflineBounds
import app.parchment.types.OfflineLayerOption
import app.parchment.types.OfflineSource
import app.parchment.types.OfflineSourceKind
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

/** Port of `layer-options.ts`: every choice Save an area offers, built from the map's style and layers. */
object LayerOptions {
    const val BASEMAP_ID = "basemap"
    const val TERRAIN_ID = "terrain-3d"

    /** Latin, Greek, Cyrillic, and the punctuation and arrows labels use. */
    val GLYPH_RANGES = listOf(0, 256, 512, 768, 1024, 8192, 8448)

    /** Hosts whose usage policies forbid saving tiles in bulk. */
    private val NO_BULK_HOSTS = Regex("""(^|\.)(tile\.openstreetmap\.org|arcgisonline\.com|opentopomap\.org|openrailwaymap\.org|openseamap\.org|mapbox\.com)$""")

    /** Our proxies to the same providers. */
    private val NO_BULK_PROXIES = Regex("""/proxy/(esri|google)/""")
    private val URL_PARTS = Regex("""^https?://([^/?#:]+)(?::\d+)?([^?#]*)""")

    /** Raster zooms past these cost far more than they add on a phone screen. */
    private fun maxZoom(kind: OfflineSourceKind) = if (kind == OfflineSourceKind.RasterDem) 12 else 16

    private fun defaultMaxZoom(kind: OfflineSourceKind) = when (kind) {
        OfflineSourceKind.Vector -> 14
        OfflineSourceKind.Raster -> 16
        OfflineSourceKind.RasterDem -> 12
    }

    data class StyleSource(
        val type: String,
        val tiles: List<String>? = null,
        val minzoom: Double? = null,
        val maxzoom: Double? = null,
        val bounds: List<Double>? = null,
        val tileSize: Double? = null,
        val encoding: String? = null,
    ) {
        companion object {
            fun parse(json: JsonElement?): StyleSource? {
                val obj = json as? JsonObject ?: return null
                val type = obj.string("type") ?: return null
                return StyleSource(
                    type = type,
                    tiles = (obj["tiles"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content },
                    minzoom = obj.number("minzoom"),
                    maxzoom = obj.number("maxzoom"),
                    bounds = (obj["bounds"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.doubleOrNull },
                    tileSize = obj.number("tileSize"),
                    encoding = obj.string("encoding"),
                )
            }
        }
    }

    /** A layer as the options see it: its selector row and the source its style layer draws from (an id, or an inline source). */
    data class MapLayer(
        val id: String,
        val name: String,
        val icon: String?,
        val groupId: String?,
        val showInLayerSelector: Boolean,
        val source: JsonElement?,
    )

    data class Group(val id: String, val name: String, val icon: String?, val parentGroupId: String?)

    /** [terrainExtras] are saved with 3D terrain besides its DEM: the detail tiles with the deck pieces and the tunnel cuts. */
    data class Inputs(
        val styleSources: Map<String, StyleSource>,
        val glyphs: String?,
        val sprite: String?,
        val fontstacks: List<String>,
        val layers: List<MapLayer>,
        val groups: List<Group>,
        val terrainExtras: List<OfflineSource> = emptyList(),
    )

    private fun allowsBulk(template: String): Boolean {
        val match = URL_PARTS.find(template) ?: return false
        return !NO_BULK_HOSTS.containsMatchIn(match.groupValues[1]) && !NO_BULK_PROXIES.containsMatchIn(match.groupValues[2])
    }

    fun offlineSource(spec: StyleSource?): OfflineSource? {
        spec ?: return null
        val tiles = spec.tiles?.takeIf { it.isNotEmpty() } ?: return null
        val kind = OfflineSourceKind.parse(spec.type) ?: return null
        if (!tiles.all { TileMath.isEnumerableTemplate(it) && allowsBulk(it) }) return null
        val bounds = spec.bounds?.takeIf { it.size == 4 }?.let { OfflineBounds(it[0], it[1], it[2], it[3]) }
        return OfflineSource(
            kind = kind,
            tiles = tiles,
            minzoom = spec.minzoom?.toInt() ?: 0,
            maxzoom = minOf(spec.maxzoom?.toInt() ?: defaultMaxZoom(kind), maxZoom(kind)),
            bounds = bounds,
            styleMaxzoom = spec.maxzoom?.toInt(),
            tileSize = spec.tileSize?.toInt(),
            encoding = spec.encoding,
        )
    }

    private fun unique(sources: List<OfflineSource?>): List<OfflineSource> {
        val seen = mutableSetOf<String>()
        return sources.filterNotNull().filter { seen.add(it.tiles[0]) }
    }

    fun glyphFiles(glyphs: String?, fontstacks: List<String>): List<String> {
        glyphs ?: return emptyList()
        return fontstacks.flatMap { stack -> GLYPH_RANGES.map { glyphs.replace("{fontstack}", stack).replace("{range}", "$it-${it + 255}") } }
    }

    fun spriteFiles(sprite: String?): List<String> {
        sprite ?: return emptyList()
        return listOf("", "@2x").flatMap { listOf("$sprite$it.json", "$sprite$it.png") }
    }

    /** Every font stack a style's labels name, as the engine asks for them (`fontstacks`). */
    fun fontstacks(styleLayers: List<JsonElement>): List<String> {
        val stacks = mutableListOf<String>()
        fun visit(value: JsonElement?) {
            val items = value as? JsonArray ?: return
            val strings = items.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }
            if (items.isNotEmpty() && strings.size == items.size && strings[0] != "literal") {
                val stack = strings.joinToString(",")
                if (stack !in stacks) stacks += stack
                return
            }
            items.forEach(::visit)
        }
        for (layer in styleLayers) visit(((layer as? JsonObject)?.get("layout") as? JsonObject)?.get("text-font"))
        return stacks
    }

    private fun sourceSpec(layer: MapLayer, styleSources: Map<String, StyleSource>): StyleSource? =
        when (val source = layer.source) {
            is JsonPrimitive -> styleSources[source.content]
            else -> StyleSource.parse(source)
        }

    fun build(input: Inputs): List<OfflineLayerOption> {
        val layerIds = mutableSetOf<String>()
        val layerTiles = mutableSetOf<String>()
        for (layer in input.layers) {
            when (val source = layer.source) {
                is JsonPrimitive -> layerIds += source.content
                is JsonObject -> {
                    source.string("id")?.let { layerIds += it }
                    StyleSource.parse(source)?.tiles?.let { layerTiles += it }
                }
                else -> Unit
            }
        }
        fun owned(template: String) = template in layerTiles || "/proxy/portolan/" in template
        val styleEntries = input.styleSources.entries.sortedBy { it.key }
            .filter { (id, spec) -> id !in layerIds && spec.tiles.orEmpty().none(::owned) }

        val options = mutableListOf(
            OfflineLayerOption(
                id = BASEMAP_ID,
                name = "basemap",
                icon = null,
                sources = unique(styleEntries.filter { it.value.type != "raster-dem" }.map { offlineSource(it.value) }),
                files = spriteFiles(input.sprite) + glyphFiles(input.glyphs, input.fontstacks),
                required = true,
            ),
        )
        val terrain = unique(styleEntries.filter { it.value.type == "raster-dem" }.map { offlineSource(it.value) })
        if (terrain.isNotEmpty()) {
            options += OfflineLayerOption(TERRAIN_ID, "terrain", "Mountain", unique(terrain + input.terrainExtras), emptyList())
        }

        val children = input.groups.filter { it.parentGroupId != null }.groupBy({ it.parentGroupId!! }, { it.id })
        fun descendants(id: String): List<String> = listOf(id) + children[id].orEmpty().flatMap(::descendants)
        fun add(id: String, name: String, icon: String?, members: List<MapLayer>) {
            val sources = unique(members.map { offlineSource(sourceSpec(it, input.styleSources)) })
            if (sources.isNotEmpty()) options += OfflineLayerOption(id, name, icon, sources, emptyList())
        }
        for (group in input.groups.filter { it.parentGroupId == null }) {
            val ids = descendants(group.id).toSet()
            add(group.id, group.name, group.icon, input.layers.filter { it.groupId in ids })
        }
        for (layer in input.layers.filter { it.groupId == null && it.showInLayerSelector }) add(layer.id, layer.name, layer.icon, listOf(layer))
        return options
    }

    private fun JsonObject.string(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
    private fun JsonObject.number(key: String) = (this[key] as? JsonPrimitive)?.doubleOrNull
}
