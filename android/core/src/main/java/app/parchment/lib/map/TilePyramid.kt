package app.parchment.lib.map

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

/** One tile. [x] may lie outside `[0, 2^z)` for a copy across the antimeridian; [canonical] is the one to fetch. */
data class TileId(val z: Int, val x: Int, val y: Int) {
    val count: Int get() = 1 shl z

    fun canonical(): TileId = copy(x = Math.floorMod(x, count))

    fun parent(levels: Int = 1): TileId = TileId(z - levels, Math.floorDiv(x, 1 shl levels), y shr levels)

    fun children(): List<TileId> = listOf(
        TileId(z + 1, 2 * x, 2 * y), TileId(z + 1, 2 * x + 1, 2 * y),
        TileId(z + 1, 2 * x, 2 * y + 1), TileId(z + 1, 2 * x + 1, 2 * y + 1),
    )

    /** The tile's top-left corner in world units. */
    fun origin(): WorldPoint = WorldPoint(x / count.toDouble(), y / count.toDouble())

    val key: String get() = "$z/$x/$y"
}

/** The part of a source tile to draw: fractions of its side, so the caller scales by the bitmap's size. */
data class SubRect(val left: Double, val top: Double, val size: Double) {
    companion object {
        val FULL = SubRect(0.0, 0.0, 1.0)
    }
}

/** What fills one visible tile's square this frame (31i *Tile loading* step 2). */
sealed interface TileFill {
    data class Exact(val tile: TileId) : TileFill
    data class Ancestor(val tile: TileId, val crop: SubRect) : TileFill
    /** Decoded children, each drawn into its quarter; quarters without one show the background. */
    data class Children(val tiles: List<TileId>) : TileFill
    data object Background : TileFill
}

/** A tile placed on screen: its square in pixels and what fills it. */
data class PlacedTile(val tile: TileId, val left: Double, val top: Double, val size: Double)

object TilePyramid {
    const val MAX_ANCESTOR_LEVELS = 4

    /** `round(zoom)`, so a tile draws between 0.71× and 1.41× its size. */
    fun idealZoom(zoom: Double, minZoom: Int = 0, maxZoom: Int = 18): Int = zoom.roundToInt().coerceIn(minZoom, maxZoom)

    /** Every tile at level [z] that touches the viewport, nearest the centre first. Rows outside the map are skipped. */
    fun cover(camera: WorldCamera, viewport: Viewport, z: Int, ring: Int = 0): List<TileId> {
        val count = 1 shl z
        val tilesPerWorld = count.toDouble()
        val scale = camera.worldScale(viewport)
        val halfW = viewport.widthPx / 2 / scale
        val halfH = viewport.heightPx / 2 / scale
        val minX = floor((camera.x - halfW) * tilesPerWorld).toInt() - ring
        val maxX = ceilExclusive((camera.x + halfW) * tilesPerWorld) + ring
        val minY = max(0, floor((camera.y - halfH) * tilesPerWorld).toInt() - ring)
        val maxY = minOf(count - 1, ceilExclusive((camera.y + halfH) * tilesPerWorld) + ring)
        val cx = camera.x * tilesPerWorld
        val cy = camera.y * tilesPerWorld
        val tiles = ArrayList<TileId>()
        for (y in minY..maxY) for (x in minX..maxX) tiles += TileId(z, x, y)
        return tiles.sortedBy { val dx = it.x + 0.5 - cx; val dy = it.y + 0.5 - cy; dx * dx + dy * dy }
    }

    private fun ceilExclusive(v: Double): Int = kotlin.math.ceil(v).toInt() - 1

    /** Screen squares for [tiles] under [camera]. */
    fun place(tiles: List<TileId>, camera: WorldCamera, viewport: Viewport): List<PlacedTile> = tiles.map { tile ->
        val size = viewport.tileSizePx * 2.0.pow(camera.zoom - tile.z)
        val origin = tile.origin()
        val scale = camera.worldScale(viewport)
        PlacedTile(tile, (origin.x - camera.x) * scale + viewport.widthPx / 2, (origin.y - camera.y) * scale + viewport.heightPx / 2, size)
    }

    /**
     * The tile if decoded; else its nearest decoded ancestor up to four levels, cropped; else its decoded children;
     * else the background. [decoded] takes canonical ids.
     */
    fun fill(tile: TileId, decoded: (TileId) -> Boolean): TileFill {
        val canonical = tile.canonical()
        if (decoded(canonical)) return TileFill.Exact(canonical)
        for (levels in 1..MAX_ANCESTOR_LEVELS) {
            if (canonical.z - levels < 0) break
            val ancestor = canonical.parent(levels)
            if (decoded(ancestor)) return TileFill.Ancestor(ancestor, cropIn(canonical, levels))
        }
        if (canonical.z < MAX_TILE_ZOOM) {
            val children = canonical.children().filter(decoded)
            if (children.isNotEmpty()) return TileFill.Children(children)
        }
        return TileFill.Background
    }

    /** Where [tile] sits inside its ancestor [levels] up, as fractions of the ancestor. */
    fun cropIn(tile: TileId, levels: Int): SubRect {
        val span = 1 shl levels
        val size = 1.0 / span
        return SubRect(Math.floorMod(tile.x, span) * size, Math.floorMod(tile.y, span) * size, size)
    }

    /**
     * What to fetch, in priority order (31i *Tile loading* step 3): the visible tiles at [z] nearest the centre first,
     * the parent level over the viewport, then, when the map is [still], a ring one tile beyond. Canonical and distinct.
     */
    fun fetchOrder(camera: WorldCamera, viewport: Viewport, z: Int, still: Boolean, minZoom: Int = 0): List<TileId> {
        val visible = cover(camera, viewport, z)
        val parents = if (z - 1 >= minZoom) cover(camera, viewport, z - 1) else emptyList()
        val ring = if (still) cover(camera, viewport, z, ring = 1) - visible.toSet() else emptyList()
        return (visible + parents + ring).map { it.canonical() }.distinct()
    }

    /** The tiles worth keeping in flight: visible and ring at [z], and the parent level. */
    fun keep(camera: WorldCamera, viewport: Viewport, z: Int, minZoom: Int = 0): Set<TileId> =
        (cover(camera, viewport, z, ring = 1) + if (z - 1 >= minZoom) cover(camera, viewport, z - 1) else emptyList()).map { it.canonical() }.toSet()

    /** How far the centre moved between two cameras, in tiles at level [z]. */
    fun movedTiles(from: WorldCamera, to: WorldCamera, z: Int): Double {
        val n = (1 shl z).toDouble()
        var dx = abs(to.x - from.x)
        if (dx > 0.5) dx = 1 - dx
        return max(dx, abs(to.y - from.y)) * n
    }

    const val MAX_TILE_ZOOM = 18
}
