package app.parchment.lib.layers

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

// The web's lib/layers/editor/draft.ts: the editable shape of a custom layer and the conversions either side of it.
// Keys the editor has no control for ride in `extra`, so a round trip never loses them.

const val LAYER_TYPE_CUSTOM = "custom"
const val LAYER_TYPE_IMAGERY = "imagery"
val SOURCE_KINDS = listOf("raster", "raster-dem", "vector", "geojson", "image")

private val MODELLED_LAYER_KEYS = setOf("id", "type", "source", "source-layer", "minzoom", "maxzoom", "filter", "paint", "layout")
private val MODELLED_SOURCE_KEYS = setOf("id", "type", "url", "tiles", "tileSize", "minzoom", "maxzoom", "attribution", "scheme", "encoding", "data",
    "cluster", "coordinates")

private val pretty = Json { prettyPrint = true; prettyPrintIndent = "  " }

data class SourceDraft(
    val id: String = "",
    val kind: String = "raster",
    /** `tilejson`, `tiles`, `url` or `inline`. */
    val mode: String = "tiles",
    val url: String = "",
    val tiles: List<String> = listOf(""),
    val tileSize: Double? = null,
    val minzoom: Double? = null,
    val maxzoom: Double? = null,
    val attribution: String? = null,
    val scheme: String? = null,
    val encoding: String? = null,
    /** Pasted GeoJSON, as text so its parse errors can show. */
    val data: String = "",
    val cluster: Boolean? = null,
    val coordinates: JsonElement? = null,
    val extra: Map<String, JsonElement> = emptyMap(),
)

/** A problem that stops the layer drawing; [message] is the key under `layers.editor.errors`. */
data class DraftIssue(val field: String, val message: String) {
    val onSourceTab get() = field.startsWith("source") || field == "sourceLayer" || field == "name"
}

data class LayerDraft(
    val type: String = LAYER_TYPE_CUSTOM,
    val name: String = "",
    val icon: String? = null,
    val showInLayerSelector: Boolean = true,
    val fadeBasemap: Boolean = false,
    val visible: Boolean = true,
    val engines: List<String> = listOf("mapbox", "maplibre"),
    val layerId: String = "",
    val kind: String = "raster",
    val sourceLayer: String = "",
    val minzoom: Double? = null,
    val maxzoom: Double? = null,
    val filter: JsonElement? = null,
    val paint: Map<String, JsonElement> = emptyMap(),
    val layout: Map<String, JsonElement> = emptyMap(),
    val extra: Map<String, JsonElement> = emptyMap(),
    val source: SourceDraft = SourceDraft(),
) {
    /** The source as the style spec wants it, `id` included. */
    fun sourceSpec(): JsonObject {
        val spec = source.extra.toMutableMap()
        spec["id"] = JsonPrimitive(source.id)
        spec["type"] = JsonPrimitive(source.kind)
        when (source.kind) {
            "geojson" -> {
                spec["data"] = if (source.mode == "inline") parseGeoJson(source.data) ?: JsonObject(mapOf("type" to JsonPrimitive("FeatureCollection"),
                    "features" to JsonArray(emptyList()))) else JsonPrimitive(source.url)
                if (source.cluster == true) spec["cluster"] = JsonPrimitive(true)
            }
            "image" -> {
                spec["url"] = JsonPrimitive(source.url)
                source.coordinates?.let { spec["coordinates"] = it }
            }
            else -> if (source.mode == "tilejson") spec["url"] = JsonPrimitive(source.url)
            else spec["tiles"] = JsonArray(tileTemplates(source.tiles).map(::JsonPrimitive))
        }
        if (source.kind == "raster") source.tileSize?.let { spec["tileSize"] = jsonNumber(it) }
        if (source.kind == "raster-dem") source.encoding?.let { spec["encoding"] = JsonPrimitive(it) }
        source.minzoom?.let { spec["minzoom"] = jsonNumber(it) }
        source.maxzoom?.let { spec["maxzoom"] = jsonNumber(it) }
        source.attribution?.takeIf { it.isNotEmpty() }?.let { spec["attribution"] = JsonPrimitive(it) }
        if (source.scheme == "tms") spec["scheme"] = JsonPrimitive("tms")
        return JsonObject(spec)
    }

    /** `draftToConfiguration`. */
    fun configuration(): JsonObject {
        val configuration = extra.toMutableMap()
        configuration["id"] = JsonPrimitive(layerId)
        configuration["type"] = JsonPrimitive(kind)
        configuration["source"] = sourceSpec()
        if (source.kind == "vector" && sourceLayer.isNotEmpty()) configuration["source-layer"] = JsonPrimitive(sourceLayer)
        minzoom?.let { configuration["minzoom"] = jsonNumber(it) }
        maxzoom?.let { configuration["maxzoom"] = jsonNumber(it) }
        filter?.let { configuration["filter"] = it }
        if (paint.isNotEmpty()) configuration["paint"] = JsonObject(paint)
        if (layout.isNotEmpty()) configuration["layout"] = JsonObject(layout)
        return JsonObject(configuration)
    }

    /** The library fields, ready for `POST` or `PUT /library/layers`. */
    fun layerFields(): JsonObject = JsonObject(mapOf(
        "type" to JsonPrimitive(type),
        "name" to JsonPrimitive(name.trim()),
        "icon" to (icon?.let(::JsonPrimitive) ?: JsonNull),
        "showInLayerSelector" to JsonPrimitive(if (type == LAYER_TYPE_IMAGERY) false else showInLayerSelector),
        "fadeBasemap" to JsonPrimitive(fadeBasemap),
        "visible" to JsonPrimitive(visible),
        "engine" to JsonArray(engines.map(::JsonPrimitive)),
        "configuration" to configuration(),
    ))

    /** Fills in ids the user never has to think about, derived from the name. */
    fun withGeneratedIds(seed: String): LayerDraft {
        val slug = slugify(name, seed)
        return copy(layerId = layerId.ifEmpty { slug }, source = source.copy(id = source.id.ifEmpty { "$slug-source" }))
    }

    /** Picks a compatible layer type and the kind's first mode; paint and layout are keyed by layer type, so they go. */
    fun withSourceKind(next: String): LayerDraft {
        if (next == source.kind) return this
        return copy(
            kind = StyleCatalogue.shared.layerKinds(next).firstOrNull() ?: "raster",
            paint = emptyMap(),
            layout = emptyMap(),
            source = source.copy(kind = next, mode = sourceModes(next)[0],
                tileSize = if (next == "raster") source.tileSize ?: 256.0 else null,
                encoding = if (next == "raster-dem") source.encoding ?: "mapbox" else null),
        )
    }

    /** Pasted GeoJSON picks the layer type that will draw it, while the style is untouched. */
    fun withGeoJson(text: String): LayerDraft {
        val next = copy(source = source.copy(data = text))
        if (paint.isNotEmpty() || layout.isNotEmpty()) return next
        val inferred = parseGeoJson(text)?.let(::inferLayerKind) ?: return next
        return next.copy(kind = inferred)
    }

    /** A cleared engine list would mean "drawn nowhere", so clearing the last one keeps it. */
    fun withEngine(engine: String, on: Boolean): LayerDraft {
        val next = if (on) (if (engine in engines) engines else engines + engine) else engines - engine
        return copy(engines = next.ifEmpty { listOf(engine) })
    }

    /** Everything that would stop the layer drawing, the one worth jumping to first. */
    fun issues(): List<DraftIssue> {
        val issues = mutableListOf<DraftIssue>()
        if (name.isBlank()) issues += DraftIssue("name", "nameRequired")
        val blank = source.url.isBlank()
        when (source.kind) {
            "geojson" -> if (source.mode == "inline") {
                if (parseGeoJson(source.data) == null) issues += DraftIssue("source.data", "invalidGeoJson")
            } else if (blank) issues += DraftIssue("source.url", "urlRequired")
            "image" -> {
                if (blank) issues += DraftIssue("source.url", "urlRequired")
                if ((source.coordinates as? JsonArray)?.size != 4) issues += DraftIssue("source.coordinates", "cornersRequired")
            }
            else -> if (source.mode == "tilejson") {
                if (blank) issues += DraftIssue("source.url", "urlRequired")
            } else {
                val tiles = tileTemplates(source.tiles)
                if (tiles.isEmpty()) issues += DraftIssue("source.tiles", "tilesRequired")
                else if (!tiles.all(::isTileTemplate)) issues += DraftIssue("source.tiles", "tileTemplate")
            }
        }
        if (type == LAYER_TYPE_IMAGERY && source.kind != "raster") issues += DraftIssue("source.kind", "imageryNeedsRaster")
        if (source.kind == "vector" && sourceLayer.isBlank()) issues += DraftIssue("sourceLayer", "sourceLayerRequired")
        if (minzoom != null && maxzoom != null && minzoom > maxzoom) issues += DraftIssue("minzoom", "zoomRange")
        return issues
    }

    companion object {
        /** A fresh draft for a new layer, pre-filled with something that renders. */
        fun new(kind: String = "raster", type: String = LAYER_TYPE_CUSTOM) =
            LayerDraft(type = type, kind = StyleCatalogue.shared.layerKinds(kind).firstOrNull() ?: "raster", source = emptySource(kind))

        /** An existing layer's row (`layerToDraft`). */
        fun fromLayer(row: JsonObject): LayerDraft {
            val configuration = row["configuration"] as? JsonObject ?: JsonObject(emptyMap())
            val engines = (row["engine"] as? JsonArray).orEmpty().mapNotNull { it.text() }
            return LayerDraft(
                type = row["type"].text() ?: LAYER_TYPE_CUSTOM,
                name = row["name"].text() ?: "",
                icon = row["icon"].text(),
                showInLayerSelector = row["showInLayerSelector"].bool() ?: true,
                fadeBasemap = row["fadeBasemap"].bool() ?: false,
                visible = row["visible"].bool() ?: true,
                engines = engines.ifEmpty { listOf("mapbox", "maplibre") },
                layerId = configuration["id"].text() ?: "",
                kind = configuration["type"].text() ?: "raster",
                sourceLayer = configuration["source-layer"].text() ?: "",
                minzoom = configuration["minzoom"].number(),
                maxzoom = configuration["maxzoom"].number(),
                filter = configuration["filter"],
                paint = (configuration["paint"] as? JsonObject).orEmpty(),
                layout = (configuration["layout"] as? JsonObject).orEmpty(),
                extra = configuration.filterKeys { it !in MODELLED_LAYER_KEYS },
                source = sourceFrom(configuration["source"]),
            )
        }

        private fun sourceFrom(raw: JsonElement?): SourceDraft {
            val o = raw as? JsonObject ?: JsonObject(emptyMap())
            val declared = o["type"].text() ?: "raster"
            val base = emptySource(if (declared in SOURCE_KINDS) declared else "raster")
            val tiles = (o["tiles"] as? JsonArray).orEmpty().mapNotNull { it.text() }
            val data = o["data"]
            val inline = if (data is JsonObject || data is JsonArray) pretty.encodeToString(JsonElement.serializer(), data) else ""
            val mode = when (base.kind) {
                "geojson" -> if (inline.isEmpty()) "url" else "inline"
                "image" -> "url"
                else -> if (tiles.isNotEmpty()) "tiles" else if (o["url"].text() != null) "tilejson" else base.mode
            }
            return base.copy(
                id = o["id"].text() ?: "",
                mode = mode,
                url = if (base.kind == "geojson") data.text() ?: "" else o["url"].text() ?: "",
                tiles = tiles.ifEmpty { listOf("") },
                tileSize = o["tileSize"].number() ?: base.tileSize,
                minzoom = o["minzoom"].number(),
                maxzoom = o["maxzoom"].number(),
                attribution = o["attribution"].text(),
                scheme = if (o["scheme"].text() == "tms") "tms" else null,
                encoding = if (o["encoding"].text() == "terrarium") "terrarium" else if (base.kind == "raster-dem") "mapbox" else null,
                data = inline,
                cluster = if (o["cluster"].bool() == true) true else null,
                coordinates = o["coordinates"] as? JsonArray,
                extra = o.filterKeys { it !in MODELLED_SOURCE_KEYS },
            )
        }
    }
}

/** Valid modes for each source kind, most common first. */
fun sourceModes(kind: String) = when (kind) {
    "vector" -> listOf("tilejson", "tiles")
    "geojson" -> listOf("url", "inline")
    "image" -> listOf("url")
    else -> listOf("tiles", "tilejson")
}

fun emptySource(kind: String) = SourceDraft(kind = kind, mode = sourceModes(kind)[0],
    tileSize = if (kind == "raster") 256.0 else null, encoding = if (kind == "raster-dem") "mapbox" else null)

/** A URL-safe slug, so generated ids read like the layer they belong to. */
fun slugify(input: String, fallback: String): String {
    val slug = input.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(48)
    return slug.ifEmpty { fallback }
}

/** XYZ or quadkey tiles, or a WMS-style export addressed by tile bounds. */
fun isTileTemplate(url: String) = url.lowercase().let { "{z}" in it || "{quadkey}" in it || "{bbox-epsg-3857}" in it }

/** The tile URLs as the engine reads them; some providers spell zoom `{zoom}`. */
fun tileTemplates(tiles: List<String>) = tiles.map { it.trim().replace("{zoom}", "{z}", ignoreCase = true) }.filter { it.isNotEmpty() }

fun parseGeoJson(text: String): JsonElement? {
    if (text.isBlank()) return null
    val parsed = runCatching { Json.parseToJsonElement(text) }.getOrNull()
    return if (parsed is JsonObject || parsed is JsonArray) parsed else null
}

/** A whole number written without a fraction, as the web writes it. */
fun jsonNumber(value: Double) = if (value % 1.0 == 0.0 && kotlin.math.abs(value) < 1e15) JsonPrimitive(value.toLong()) else JsonPrimitive(value)

fun prettyJson(value: JsonElement): String = pretty.encodeToString(JsonElement.serializer(), value)

internal fun JsonElement?.text(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
private fun JsonElement?.bool(): Boolean? = (this as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull
internal fun JsonElement?.number(): Double? = (this as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull
