package app.parchment.lib.car

import app.parchment.types.Coordinates
import java.nio.charset.CharacterCodingException

/** Read the exact way geometry and posted limits in Barrelman's osm_roads v1 tile. Ignore optional deck data. */
internal fun decodeCarRoadTile(bytes: ByteArray): List<LimitWay> {
    if (bytes.size !in 6..4_194_304) return emptyList()
    return try {
        CarRoadReader(bytes).roads()
    } catch (_: IllegalArgumentException) {
        emptyList()
    } catch (_: CharacterCodingException) {
        emptyList()
    }
}

private class CarRoadReader(private val bytes: ByteArray) {
    private var pos = 0
    // Bound allocations across all lists, including repeated references to the same nodes.
    private var remaining = 600_000

    private fun uint(): Long {
        var n = 0L
        for (shift in 0..56 step 7) {
            require(pos < bytes.size)
            val b = bytes[pos++].toInt() and 255
            n = n or ((b and 127).toLong() shl shift)
            if (b < 128) return n
        }
        throw IllegalArgumentException("Oversized road tile integer")
    }

    private fun signed(): Long {
        val n = uint()
        return (n ushr 1) xor -(n and 1L)
    }

    private fun bounded(max: Int): Int {
        val n = uint()
        require(n <= max)
        return n.toInt()
    }

    private fun count(max: Int): Int {
        val n = bounded(minOf(max, remaining, bytes.size - pos))
        remaining -= n
        return n
    }

    fun roads(): List<LimitWay> {
        require(bytes.decodeToString(0, 4) == "OSMR" && bytes[4].toInt() == 1)
        pos = 5
        val length = bounded(bytes.size)
        require(length in 5..bytes.size - pos)
        val end = pos + length
        repeat(5) { uint() }
        require(pos <= end)
        pos = end

        val strings = List(count(65_536)) {
            val length = bounded(4096)
            require(length <= bytes.size - pos)
            bytes.decodeToString(pos, pos + length, throwOnInvalidSequence = true).also { pos += length }
        }
        var lat = 0L
        var lng = 0L
        val nodes = List(count(150_000)) {
            uint() // Node id delta. Ways refer to indices, not ids.
            lat += signed()
            lng += signed()
            require(lat in -900_000_000L..900_000_000L && lng in -1_800_000_000L..1_800_000_000L)
            Coordinates(lat / 1e7, lng / 1e7)
        }
        var tagged = 0
        repeat(count(nodes.size)) {
            tagged += bounded(nodes.lastIndex - tagged)
            repeat(count(256)) {
                bounded(strings.lastIndex)
                bounded(strings.lastIndex)
            }
        }

        val roads = mutableListOf<LimitWay>()
        repeat(count(40_000)) {
            uint() // Way id delta.
            var index = 0L
            val points = List(count(16_384)) {
                index += signed()
                require(index in 0L until nodes.size.toLong())
                nodes[index.toInt()]
            }
            val tags = mutableMapOf<String, String>()
            repeat(count(256)) {
                val key = strings[bounded(strings.lastIndex)]
                tags[key] = strings[bounded(strings.lastIndex)]
            }
            if (points.size >= 2) limitWay(points, tags)?.let(roads::add)
        }
        return roads
    }
}
