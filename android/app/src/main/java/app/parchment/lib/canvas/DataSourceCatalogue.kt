package app.parchment.lib.canvas

import app.parchment.lib.canvas.datastyle.defaultStyleFor
import app.parchment.lib.canvas.render.obj
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// The web's lib/canvas/data-source-catalogue.ts and `librarySourceLayer`.

/** A curated source: tiles drawn as a style layer, or GeoJSON fetched by URL into a data layer. */
data class DataSource(val id: String, val provider: String, val icon: String, val configuration: JsonObject? = null, val url: String? = null, val render: String = "points") {
    val nameKey get() = "canvases.sources.catalogue.$id.name"
    val descriptionKey get() = "canvases.sources.catalogue.$id.description"
}

private fun raster(tiles: String, attribution: String) = obj(
    "type" to "raster",
    "source" to mapOf("type" to "raster", "tiles" to listOf(tiles), "tileSize" to 256, "attribution" to attribution),
)

val GLOBAL_LIBRARY = listOf(
    DataSource(
        "timezones", "Natural Earth", "Clock",
        url = "https://raw.githubusercontent.com/evansiroky/timezone-boundary-builder/master/legacy/dist/combined-shapefile.json", render = "shapes",
    ),
    DataSource("osm-raster", "OpenStreetMap", "Map", raster("https://tile.openstreetmap.org/{z}/{x}/{y}.png", "© OpenStreetMap contributors")),
    DataSource("opentopomap", "OpenTopoMap", "Mountain", raster("https://a.tile.opentopomap.org/{z}/{x}/{y}.png", "© OpenTopoMap (CC-BY-SA)")),
    DataSource(
        "terrain-dem", "AWS Terrain Tiles", "MountainSnow",
        obj("type" to "hillshade", "source" to mapOf("type" to "raster-dem", "tiles" to listOf("https://s3.amazonaws.com/elevation-tiles-prod/terrarium/{z}/{x}/{y}.png"), "tileSize" to 256, "encoding" to "terrarium")),
    ),
    DataSource("openrailwaymap", "OpenRailwayMap", "TrainFront", raster("https://a.tiles.openrailwaymap.org/standard/{z}/{x}/{y}.png", "© OpenRailwayMap contributors")),
    DataSource("openseamap", "OpenSeaMap", "Anchor", raster("https://tiles.openseamap.org/seamark/{z}/{x}/{y}.png", "© OpenSeaMap contributors")),
)

/** The database connectors offered but not yet available: id and glyph. */
val DATABASE_CONNECTORS = listOf("Postgres" to "Database", "BigQuery" to "ChartColumn", "Snowflake" to "Snowflake")

/** Sources whose provider, or [label] for them (their name and description), contains [term]. */
fun searchLibrary(term: String, label: (DataSource) -> String): List<DataSource> {
    val query = term.trim().lowercase()
    if (query.isEmpty()) return GLOBAL_LIBRARY
    return GLOBAL_LIBRARY.filter { listOf(label(it), it.provider).joinToString(" ").lowercase().contains(query) }
}

/** A curated source as a layer on this canvas, named [name]; GeoJSON is pointed at by URL rather than inlined. */
fun librarySourceLayer(source: DataSource, name: String): JsonObject {
    val id = JsonPrimitive(newCanvasId("cl"))
    source.configuration?.let { configuration ->
        return JsonObject(mapOf("id" to id, "kind" to JsonPrimitive("style"), "name" to JsonPrimitive(name), "visible" to JsonPrimitive(true), "configuration" to configuration))
    }
    return JsonObject(
        mapOf(
            "id" to id, "kind" to JsonPrimitive("data"), "name" to JsonPrimitive(name), "visible" to JsonPrimitive(true),
            "render" to JsonPrimitive(source.render), "url" to JsonPrimitive(source.url.orEmpty()),
            "data" to JsonObject(mapOf("type" to JsonPrimitive("FeatureCollection"), "features" to JsonArray(emptyList()))),
            "origin" to JsonObject(mapOf("format" to JsonPrimitive("geojson"), "filename" to JsonPrimitive(source.provider))),
            "style" to defaultStyleFor(source.render),
        ),
    )
}
