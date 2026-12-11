package app.parchment.lib.notes

import app.parchment.types.OsmNote
import kotlin.math.abs
import kotlin.math.floor
import kotlinx.serialization.Serializable

/** `note-tiles.ts`: the world in half-degree tiles, so each viewport fetches only the notes it hasn't seen. */
object NoteTiles {
    const val SIZE = 0.5

    /** OSM refuses larger boxes; past this the layer shows nothing. */
    const val MAX_AREA = 25.0

    data class Bbox(val west: Double, val south: Double, val east: Double, val north: Double) {
        val area: Double get() = abs(east - west) * abs(north - south)

        fun contains(lat: Double, lng: Double) = lng in west..east && lat in south..north
    }

    fun string(bbox: Bbox): String = listOf(bbox.west, bbox.south, bbox.east, bbox.north).joinToString(",") { number(it) }

    fun tiles(bbox: Bbox): List<String> {
        val minX = floor(bbox.west / SIZE).toInt()
        val maxX = floor(bbox.east / SIZE).toInt()
        val minY = floor(bbox.south / SIZE).toInt()
        val maxY = floor(bbox.north / SIZE).toInt()
        return (minX..maxX).flatMap { x -> (minY..maxY).map { y -> "$x:$y" } }
    }

    fun bboxOf(tile: String): Bbox? {
        val parts = tile.split(":").mapNotNull { it.toIntOrNull() }
        if (parts.size != 2) return null
        val (x, y) = parts.map { it.toDouble() }
        return Bbox(x * SIZE, y * SIZE, (x + 1) * SIZE, (y + 1) * SIZE)
    }

    private fun number(value: Double): String = if (value == floor(value) && abs(value) < 1e15) value.toLong().toString() else value.toString()
}

/** `notes.store.ts`'s cache: the newest 500 notes seen and when each tile was last fetched, both kept a day. */
@Serializable
data class NotesCache(
    val notes: Map<Long, OsmNote> = emptyMap(),
    val loadedTiles: Map<String, Long> = emptyMap(),
    val updatedAt: Long = 0,
) {
    fun isExpired(now: Long) = now - updatedAt > TTL_MS

    /** The tiles in [bbox] never fetched, or fetched over a day ago. */
    fun unloadedTiles(bbox: NoteTiles.Bbox, now: Long): List<String> =
        NoteTiles.tiles(bbox).filter { tile -> loadedTiles[tile]?.let { now - it > TTL_MS } ?: true }

    fun markLoaded(tiles: List<String>, now: Long) = copy(
        loadedTiles = (loadedTiles + tiles.associateWith { now }).filterValues { now - it <= TTL_MS },
        updatedAt = now,
    )

    fun merge(incoming: List<OsmNote>, now: Long): NotesCache {
        var merged = notes + incoming.associateBy { it.id }
        if (merged.size > MAX_NOTES) merged = merged.values.sortedByDescending { it.createdAt }.take(MAX_NOTES).associateBy { it.id }
        return copy(notes = merged, updatedAt = now)
    }

    fun notesIn(bbox: NoteTiles.Bbox): List<OsmNote> = notes.values.filter { bbox.contains(it.lat, it.lng) }.sortedBy { it.id }

    companion object {
        const val TTL_MS = 24 * 60 * 60 * 1000L
        const val MAX_NOTES = 500
    }
}
