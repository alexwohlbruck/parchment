package app.parchment.lib.search

import app.parchment.types.Coordinates
import com.google.openlocationcode.OpenLocationCode
import java.net.URLDecoder
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToLong

/** Port of `server/src/lib/search/coordinate-query.ts`: a query that is a coordinate pair, map link or plus code. */
object CoordinateQuery {
    data class PlusCodeQuery(val code: String, val short: Boolean, val locality: String?)

    private const val NUMBER = """([-+]?\d{1,3}(?:\.\d+)?)\s*(°)?\s*(?:(\d{1,2}(?:\.\d+)?)\s*'\s*(?:(\d{1,2}(?:\.\d+)?)\s*"\s*)?)?"""

    private fun pair(axis: String) = Regex("""^$axis\s*([,;/]?)\s*$axis$""", RegexOption.IGNORE_CASE)

    private val PAIRS: List<Pair<Regex, Boolean?>> = listOf(
        pair("""([NSEW])\s*$NUMBER""") to true,
        pair("""$NUMBER\s*([NSEW])""") to false,
        pair(NUMBER) to null,
    )
    private val BRACKETS = mapOf('(' to ')', '[' to ']', '{' to '}', '<' to '>')
    private val LABEL = Regex("""\b(?:lat(?:itude)?|lng|lon(?:g(?:itude)?)?)\s*[:=]\s*""", RegexOption.IGNORE_CASE)
    private const val OLC = "[23456789CFGHJMPQRVWX]"
    private val PLUS_CODE = Regex("""^($OLC{8}|$OLC{4}|$OLC{6})\+($OLC{2,3})?(?:[\s,]+(.+))?$""", RegexOption.IGNORE_CASE)
    private val MAP_URLS = listOf(
        """[?&](?:q|ll|query|destination)=NUM,\s*NUM""", """@NUM,NUM""", """[?&]mlat=NUM&mlon=NUM""", """#map=\d+(?:\.\d+)?/NUM/NUM""",
    ).map { Regex(it.replace("NUM", """(-?\d{1,3}(?:\.\d+)?)""")) }

    /** [reference] recovers a short plus code; without one, short codes aren't recognised. */
    fun parse(query: String, reference: Coordinates? = null): Coordinates? {
        parseMapUrl(query.trim())?.let { return it }
        parsePlusCode(query)?.let { code ->
            if (!code.short) return decodePlusCode(code.code)
            if (code.locality != null || reference == null) return null
            return runCatching { OpenLocationCode(code.code).recover(reference.lat, reference.lng).code }.getOrNull()?.let(::decodePlusCode)
        }
        var text = normalise(query)
        if (text.lowercase().startsWith("geo:")) text = text.drop(4).split(';', '?').first()
        text = stripBrackets(text)
        text = LABEL.replace(text, "").replace("&", ",").trim()
        for ((re, letterFirst) in PAIRS) {
            val m = re.find(text) ?: continue
            return fromMatch(m.groups.map { it?.value }, letterFirst)
        }
        return null
    }

    fun parsePlusCode(query: String): PlusCodeQuery? {
        val m = PLUS_CODE.find(query.trim()) ?: return null
        val head = m.groups[1]?.value.orEmpty()
        val tail = m.groups[2]?.value.orEmpty()
        val locality = m.groups[3]?.value?.trim()
        if (head.length == 8 && locality != null) return null
        return PlusCodeQuery("$head+${tail.take(2)}".uppercase(), head.length < 8, locality?.ifEmpty { null })
    }

    private fun decodePlusCode(code: String): Coordinates? = runCatching {
        val area = OpenLocationCode.decode(code)
        validate(round6(area.centerLatitude), round6(area.centerLongitude), allowSwap = false)
    }.getOrNull()

    private fun round6(v: Double) = floor(v * 1e6 + 0.5) / 1e6

    private class Axis(val deg: String, val degSign: String?, val min: String?, val sec: String?, val hemi: Char?)

    private fun fromMatch(m: List<String?>, letterFirst: Boolean?): Coordinates? {
        val width = if (letterFirst == null) 4 else 5
        fun axis(start: Int): Axis? {
            val g = m.subList(start, start + width).toMutableList()
            val letter = when (letterFirst) {
                true -> g.removeAt(0)
                false -> g.removeAt(g.lastIndex)
                null -> null
            }
            val deg = g[0] ?: return null
            return Axis(deg, g[1], g[2], g[3], letter?.uppercase()?.firstOrNull())
        }
        val one = axis(1) ?: return null
        val two = axis(2 + width) ?: return null
        val separator = m[1 + width].orEmpty()
        val marked = one.hemi != null || one.degSign != null || two.degSign != null || one.min != null || two.min != null
        if (separator.isEmpty() && !marked && !("." in one.deg && "." in two.deg)) return null
        val a = toDecimal(one) ?: return null
        val b = toDecimal(two) ?: return null
        val hemiA = one.hemi
        val hemiB = two.hemi
        if (hemiA == null || hemiB == null) return validate(a, b, allowSwap = true)
        return fromHemispheres(a, hemiA, b, hemiB)
    }

    private fun toDecimal(axis: Axis): Double? {
        val d = axis.deg.toDoubleOrNull() ?: return null
        val m = axis.min?.toDoubleOrNull() ?: 0.0
        val s = axis.sec?.toDoubleOrNull() ?: 0.0
        if (m >= 60 || s >= 60) return null
        if ((axis.min != null || axis.sec != null) && "." in axis.deg) return null
        val magnitude = abs(d) + m / 60 + s / 3600
        val value = if (d < 0 || axis.deg.startsWith("-")) -magnitude else magnitude
        return (value * 1e7).let { if (it < 0) -(-it).roundToLong() else it.roundToLong() } / 1e7
    }

    private fun fromHemispheres(a: Double, hemiA: Char, b: Double, hemiB: Char): Coordinates? {
        if (a < 0 || b < 0) return null
        fun isLat(h: Char) = h == 'N' || h == 'S'
        if (isLat(hemiA) == isLat(hemiB)) return null
        fun signed(v: Double, h: Char) = if (h == 'S' || h == 'W') -v else v
        return if (isLat(hemiA)) validate(signed(a, hemiA), signed(b, hemiB), false) else validate(signed(b, hemiB), signed(a, hemiA), false)
    }

    fun validate(a: Double, b: Double, allowSwap: Boolean): Coordinates? {
        if (!a.isFinite() || !b.isFinite()) return null
        if (abs(a) <= 90 && abs(b) <= 180) return Coordinates(a, b)
        if (allowSwap && abs(b) <= 90 && abs(a) <= 180) return Coordinates(b, a)
        return null
    }

    private fun normalise(query: String): String {
        var text = query.trim()
        listOf("−", "–", "—").forEach { text = text.replace(it, "-") }
        listOf("º", "˚").forEach { text = text.replace(it, "°") }
        text = text.replace("''", "\"")
        listOf("′", "’", "‘", "`").forEach { text = text.replace(it, "'") }
        listOf("″", "“", "”").forEach { text = text.replace(it, "\"") }
        return text
    }

    private fun stripBrackets(text: String): String {
        var out = text
        while (out.length > 1 && BRACKETS[out.first()]?.let { it == out.last() } == true) out = out.drop(1).dropLast(1).trim()
        return out
    }

    private fun parseMapUrl(text: String): Coordinates? {
        val lower = text.lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return null
        val url = runCatching { URLDecoder.decode(text, "UTF-8") }.getOrDefault(text)
        for (re in MAP_URLS) {
            val m = re.find(url) ?: continue
            val a = m.groupValues[1].toDoubleOrNull() ?: continue
            val b = m.groupValues[2].toDoubleOrNull() ?: continue
            return validate(a, b, allowSwap = false)
        }
        return null
    }
}
