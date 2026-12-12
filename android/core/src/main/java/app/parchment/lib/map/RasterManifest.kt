package app.parchment.lib.map

import kotlinx.serialization.Serializable

/** `GET /tiles/raster/manifest` (31i *Endpoints*). */
@Serializable
data class RasterManifest(
    val version: String,
    val variants: List<String>,
    val tileSize: Int = 256,
    val scales: List<Int> = listOf(1, 2),
    val minZoom: Int = 0,
    val maxZoom: Int = 18,
    val template: String,
    val background: Map<String, String> = emptyMap(),
    val attribution: String = "",
    /** Every credit the tiles need; older servers send only [attribution]. */
    val credits: List<String> = emptyList(),
) {
    /** The credits to list, one per line. */
    val creditLines: List<String> get() = credits.ifEmpty { listOf(attribution) }.filter { it.isNotEmpty() }

    fun path(variant: String, scale: Int, tile: TileId): String = template
        .replace("{version}", version)
        .replace("{variant}", variant)
        .replace("{scale}", scale.toString())
        .replace("{z}", tile.z.toString())
        .replace("{x}", tile.x.toString())
        .replace("{y}", tile.y.toString())

    /** The variant for the appearance, falling back to the first the server offers. */
    fun variant(dark: Boolean): String = variants.firstOrNull { it == if (dark) "watch-dark" else "watch-light" } ?: variants.first()

    /** The scale nearest the screen's density, so a 256-point tile has about one tile pixel per screen pixel. */
    fun scaleFor(density: Float): Int = scales.minByOrNull { kotlin.math.abs(it - density) } ?: 1
}

/** The disk cache key; [tileStem] alone finds the same tile under an older version while the current one loads. */
fun tileCacheKey(version: String, variant: String, scale: Int, tile: TileId): String = "$version/${tileStem(variant, scale, tile)}"

fun tileStem(variant: String, scale: Int, tile: TileId): String = "$variant/$scale/${tile.z}/${tile.x}/${tile.y}"
