package app.parchment.lib.map

import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.atan
import kotlin.math.sinh

/**
 * Reads tiles out of a PMTiles v3 archive (31l *What a pack is*), as the server writes them: uncompressed
 * directories, one leaf level at most. Safe to share between threads.
 */
class PMTilesReader(file: File) : Closeable {
    private val raf = RandomAccessFile(file, "r")
    private val leaves = object : LinkedHashMap<Long, List<Entry>>(LEAF_CACHE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, List<Entry>>) = size > LEAF_CACHE
    }
    private val leafOffset: Long
    private val dataOffset: Long
    private val root: List<Entry>

    val minZoom: Int
    val maxZoom: Int
    val bounds: GeoBounds
    val tileType: Int

    init {
        val header = read(0, HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN)
        val magic = ByteArray(7).also { header.get(it) }
        if (String(magic) != "PMTiles" || header.get(7).toInt() != 3) throw IOException("Not a PMTiles v3 archive")
        if (header.get(97).toInt() != COMPRESSION_NONE) throw IOException("Compressed directories aren't read")
        val rootOffset = header.getLong(8)
        val rootLength = header.getLong(16)
        leafOffset = header.getLong(40)
        dataOffset = header.getLong(56)
        tileType = header.get(99).toInt()
        minZoom = header.get(100).toInt() and 0xff
        maxZoom = header.get(101).toInt() and 0xff
        bounds = GeoBounds(header.getInt(102) / 1e7, header.getInt(106) / 1e7, header.getInt(110) / 1e7, header.getInt(114) / 1e7)
        root = directory(read(rootOffset, rootLength.toInt()))
    }

    /** The tile's bytes, or null when the archive doesn't hold it. */
    fun tile(z: Int, x: Int, y: Int): ByteArray? {
        if (z !in minZoom..maxZoom) return null
        val id = tileId(z, x, y)
        var dir = root
        repeat(MAX_DEPTH) {
            val entry = find(dir, id) ?: return null
            if (entry.runLength == 0) {
                dir = synchronized(leaves) { leaves[entry.offset] } ?: directory(read(leafOffset + entry.offset, entry.length)).also {
                    synchronized(leaves) { leaves[entry.offset] = it }
                }
                return@repeat
            }
            if (id >= entry.tileId + entry.runLength) return null
            return read(dataOffset + entry.offset, entry.length).array()
        }
        return null
    }

    override fun close() = raf.close()

    private fun read(at: Long, length: Int): ByteBuffer {
        val bytes = ByteArray(length)
        synchronized(raf) {
            raf.seek(at)
            raf.readFully(bytes)
        }
        return ByteBuffer.wrap(bytes)
    }

    private class Entry(val tileId: Long, val offset: Long, val length: Int, val runLength: Int)

    private fun find(entries: List<Entry>, id: Long): Entry? {
        var lo = 0
        var hi = entries.size - 1
        var found: Entry? = null
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (entries[mid].tileId <= id) {
                found = entries[mid]
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return found
    }

    private fun directory(buffer: ByteBuffer): List<Entry> {
        fun varint(): Long {
            var value = 0L
            var shift = 0
            while (true) {
                val b = buffer.get().toInt() and 0xff
                value = value or ((b and 0x7f).toLong() shl shift)
                if (b < 0x80) return value
                shift += 7
            }
        }
        val n = varint().toInt()
        val ids = LongArray(n)
        var last = 0L
        for (i in 0 until n) {
            last += varint()
            ids[i] = last
        }
        val runs = IntArray(n) { varint().toInt() }
        val lengths = IntArray(n) { varint().toInt() }
        val offsets = LongArray(n)
        for (i in 0 until n) {
            val v = varint()
            offsets[i] = if (v == 0L && i > 0) offsets[i - 1] + lengths[i - 1] else v - 1
        }
        return List(n) { Entry(ids[it], offsets[it], lengths[it], runs[it]) }
    }

    companion object {
        private const val HEADER_BYTES = 127
        private const val COMPRESSION_NONE = 1
        private const val MAX_DEPTH = 4
        private const val LEAF_CACHE = 8

        /** The tile's position on the Hilbert curve after every tile of the lower zooms, as PMTiles numbers them. */
        fun tileId(z: Int, x: Int, y: Int): Long {
            var before = 0L
            for (i in 0 until z) before += 1L shl (2 * i)
            var tx = x.toLong()
            var ty = y.toLong()
            val n = 1L shl z
            var d = 0L
            var s = n / 2
            while (s >= 1) {
                val rx = if (tx and s > 0) 1L else 0L
                val ry = if (ty and s > 0) 1L else 0L
                d += s * s * ((3 * rx) xor ry)
                if (ry == 0L) {
                    if (rx == 1L) {
                        tx = n - 1 - tx
                        ty = n - 1 - ty
                    }
                    val t = tx
                    tx = ty
                    ty = t
                }
                s /= 2
            }
            return before + d
        }
    }
}

/** A box in degrees. */
data class GeoBounds(val west: Double, val south: Double, val east: Double, val north: Double) {
    fun contains(lat: Double, lng: Double) = lat in south..north && lng in west..east

    fun encloses(other: GeoBounds) = other.west >= west && other.east <= east && other.south >= south && other.north <= north

    /** Whether any of [tile] lies inside. */
    fun overlaps(tile: TileId): Boolean {
        val n = (1 shl tile.z).toDouble()
        val tileWest = tile.x / n * 360 - 180
        val tileEast = (tile.x + 1) / n * 360 - 180
        val tileNorth = Math.toDegrees(atan(sinh(Math.PI * (1 - 2 * tile.y / n))))
        val tileSouth = Math.toDegrees(atan(sinh(Math.PI * (1 - 2 * (tile.y + 1) / n))))
        return tileWest < east && tileEast > west && tileSouth < north && tileNorth > south
    }
}
