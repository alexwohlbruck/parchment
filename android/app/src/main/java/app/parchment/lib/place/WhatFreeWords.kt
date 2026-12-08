package app.parchment.lib.place

import java.math.BigInteger
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cbrt
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin

// The server's lib/whatfreewords/index.ts: three-word addresses computed on the device, from the bundled word list
// and region table (scripts/export-native-assets.ts copies both).

/** Grid rows: 1/24° each, 4320 from pole to pole. */
private const val ROWS = 4320

/** Squares along a cell's latitude. */
private const val CELL_HEIGHT = 1546L

/** One run of cells on a grid row. */
data class Region(val x: Int, val y: Int, val length: Int, val start: Long)

/** Square columns per cell at row [y], narrowing toward the poles. */
private fun cellWidth(y: Int): Long = max(1.0, floor(CELL_HEIGHT * sin(((y + 0.5) / 24) * (PI / 180)))).toLong()

/** The region table: a count, then zigzag row deltas, zigzag gaps and run lengths, each a varint column. */
fun decodeRegions(bytes: ByteArray): List<Region> {
    var pos = 0
    fun read(): Long {
        var v = 0L
        var scale = 1L
        while (true) {
            val b = bytes[pos++].toInt() and 0xFF
            v += (b and 127) * scale
            if (b < 128) return v
            scale *= 128
        }
    }
    fun unzigzag(v: Long) = if (v % 2 == 1L) -(v + 1) / 2 else v / 2

    val n = read().toInt()
    val dy = LongArray(n) { read() }
    val gap = LongArray(n) { read() }
    val len = LongArray(n) { read() }
    val regions = ArrayList<Region>(n)
    var x = 0L
    var y = 0L
    var q = 0L
    for (i in 0 until n) {
        y += unzigzag(dy[i])
        x += unzigzag(gap[i])
        regions += Region(x.toInt(), y.toInt(), len[i].toInt(), q)
        q += len[i] * cellWidth(y.toInt()) * CELL_HEIGHT
        x += len[i]
    }
    return regions
}

/** Each block of square numbers is permuted by a multiplication modulo its size: start, size, forward, inverse. */
private val SHUFFLE_BLOCKS = listOf(
    "0 15625000000 9401181441 12459868161",
    "15625000000 109375000000 87526181441 12459868161",
    "125000000000 296875000000 118776181441 184334868161",
    "421875000000 578125000000 525026181441 418709868161",
    "1000000000000 953125000000 337526181441 840584868161",
    "1953125000000 1421875000000 1400026181441 668709868161",
    "3375000000000 1984375000000 1790651181441 59334868161",
    "5359375000000 2640625000000 2618776181441 59334868161",
    "8000000000000 3390625000000 2275026181441 778084868161",
    "11390625000000 4234375000000 228151181441 1934334868161",
    "15625000000000 5171875000000 1228151181441 3934334868161",
    "20796875000000 6203125000000 2673590513073 1560207133137",
    "27000000000000 7328125000000 2275026181441 1434334868161",
    "34328125000000 8546875000000 7962526181441 1949959868161",
    "42875000000000 9859375000000 1587526181441 403084868161",
    "52734375000000 11265625000000 11025026181441 7778084868161",
).map { line -> line.split(' ').map(::BigInteger) }

private fun shuffle(value: Long, factorIndex: Int): Long? {
    val v = BigInteger.valueOf(value)
    for (block in SHUFFLE_BLOCKS) {
        val (start, size) = block
        if (v >= start && v < start + size) return ((v - start) * block[factorIndex] % size + start).toLong()
    }
    return null
}

class WhatFreeWords(private val words: List<String>, private val regions: List<Region>) {
    private val byRow: List<List<Region>> = List(ROWS) { mutableListOf<Region>() }.also { rows ->
        for (r in regions) rows[r.y] += r
        for (row in rows) row.sortBy { it.x }
    }

    /** `filled.count.soap`, or null where the grid has no square. */
    fun latLngToWords(lat: Double, lng: Double): String? {
        if (!(abs(lat) <= 90 && abs(lng) <= 180)) return null
        val bigX = floor((lng + 180) * 24).toInt()
        val bigY = floor((lat + 90) * 24).toInt()
        val x = floor(cellWidth(bigY) * frac((lng + 180) * 24)).toLong()
        val y = floor(CELL_HEIGHT * frac((lat + 90) * 24)).toLong()
        val start = cellStart(bigX, bigY) ?: return null
        val m = shuffle(start + x * CELL_HEIGHT + y, 2) ?: return null
        val names = toIndices(m).map { words.getOrNull(it.toInt()) ?: return null }
        return names.joinToString(".")
    }

    private val wordIndex: Map<String, Long> by lazy {
        HashMap<String, Long>(words.size * 2).also { map -> words.forEachIndexed { i, word -> map.putIfAbsent(word, i.toLong()) } }
    }

    /** The centre of the square for `filled.count.soap`, rounded as `Math.round` does, or null for words not on the list. */
    fun wordsToLatLng(address: String): Pair<Double, Double>? {
        val parts = address.lowercase().split('.')
        if (parts.size != 3) return null
        val (i, j, k) = parts.map { wordIndex[it] ?: return null }
        val n = shuffle(number(i, j, k), 3) ?: return null
        val (cellX, cellY, start) = cellOf(n) ?: return null
        val offset = n - start
        val x = offset / CELL_HEIGHT
        val y = offset - x * CELL_HEIGHT
        val lat = (cellY + (y + 0.5) / CELL_HEIGHT) / 24 - 90
        val lng = (cellX + (x + 0.5) / cellWidth(cellY)) / 24 - 180
        fun round(v: Double) = floor(v * 1e6 + 0.5) / 1e6
        return round(lat) to round(lng)
    }

    private fun cellOf(n: Long): Triple<Int, Int, Long>? {
        var lo = 0
        var hi = regions.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            val region = regions[mid]
            val size = cellWidth(region.y) * CELL_HEIGHT
            if (n >= region.start && n < region.start + region.length * size) {
                val i = (n - region.start) / size
                return Triple(region.x + i.toInt(), region.y, region.start + i * size)
            }
            if (n < region.start) hi = mid else lo = mid + 1
        }
        return null
    }

    private fun number(i: Long, j: Long, k: Long): Long {
        val l = maxOf(i, j, k)
        val l2 = l * l
        val l3 = l2 * l
        return when (l) {
            i -> l3 + (l + 1) * j + k
            j -> l3 + l2 + 2 * l + 1 + (l + 1) * i + k
            else -> l3 + 2 * l2 + 3 * l + 1 + l * i + j
        }
    }

    private fun cellStart(x: Int, y: Int): Long? {
        val row = byRow.getOrNull(y) ?: return null
        var lo = 0
        var hi = row.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            val r = row[mid]
            if (x >= r.x && x < r.x + r.length) return r.start + (x - r.x) * cellWidth(y) * CELL_HEIGHT
            if (x < r.x) hi = mid else lo = mid + 1
        }
        return null
    }

    /** A square's number spread over three word indices, shell by shell. */
    private fun toIndices(m: Long): List<Long> {
        var l = floor(cbrt(m.toDouble())).toLong()
        while ((l + 1) * (l + 1) * (l + 1) <= m) l++
        while (l * l * l > m) l--
        val l2 = l * l
        val l3 = l2 * l
        if (m < l3 + l2 + 2 * l + 1) {
            val r = m - l3
            return listOf(l, r / (l + 1), r % (l + 1))
        }
        if (m < l3 + 2 * l2 + 3 * l + 1) {
            val r = m - (l3 + l2 + 2 * l + 1)
            return listOf(r / (l + 1), l, r % (l + 1))
        }
        val r = m - (l3 + 2 * l2 + 3 * l + 1)
        return listOf(r / l, r % l, l)
    }

    private fun frac(v: Double) = v - floor(v)
}
