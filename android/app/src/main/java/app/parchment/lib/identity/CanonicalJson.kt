package app.parchment.lib.identity

import java.math.BigDecimal
import java.math.MathContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// server/src/lib/federation/canonical-json.ts, and the bytes JSON.stringify writes.

class NonCanonicalJsonException(message: String) : IllegalArgumentException(message)

object CanonicalJson {
    private val INTEGER_LIKE_KEY = Regex("^(0|[1-9]\\d*)$")

    /** Sorts object keys by UTF-16 code unit, recursively; rejects integer-like keys, lone surrogates and non-finite numbers. */
    fun canonicalize(value: JsonElement, path: String = "$"): JsonElement = when (value) {
        is JsonNull -> value
        is JsonPrimitive -> value.also { checkPrimitive(it, path) }
        is JsonArray -> JsonArray(value.mapIndexed { i, item -> canonicalize(item, "$path[$i]") })
        is JsonObject -> JsonObject(
            value.keys.sorted().associateWithTo(LinkedHashMap()) { key ->
                val keyPath = "$path.$key"
                if (INTEGER_LIKE_KEY.matches(key)) throw NonCanonicalJsonException("$keyPath is an integer-like key")
                checkString(key, keyPath)
                canonicalize(value.getValue(key), keyPath)
            },
        )
    }

    fun canonicalJson(value: JsonElement): String = JsJson.stringify(canonicalize(value))

    /** The v2 federation signable: the envelope's eight fields, canonicalised. */
    fun buildClientSignableV2(envelope: JsonObject): String = canonicalJson(
        JsonObject(
            listOf("protocol_version", "message_type", "message_version", "from", "to", "nonce", "timestamp", "payload")
                .associateWith { envelope[it] ?: JsonNull },
        ),
    )

    private fun checkPrimitive(value: JsonPrimitive, path: String) {
        if (value.isString) return checkString(value.content, path)
        if (value.content == "true" || value.content == "false") return
        val number = value.content.toDoubleOrNull()
        if (number == null || !number.isFinite()) throw NonCanonicalJsonException("$path is not a finite number")
    }

    private fun checkString(value: String, path: String) {
        var i = 0
        while (i < value.length) {
            val c = value[i]
            when {
                c.isHighSurrogate() && i + 1 < value.length && value[i + 1].isLowSurrogate() -> i++
                c.isSurrogate() -> throw NonCanonicalJsonException("$path has a lone surrogate")
            }
            i++
        }
    }
}

/** Writes JSON exactly as ECMAScript's `JSON.stringify` does: insertion order, its escapes, its number format. */
object JsJson {
    fun stringify(value: JsonElement): String = StringBuilder().also { write(it, value) }.toString()

    private fun write(out: StringBuilder, value: JsonElement) {
        when (value) {
            is JsonNull -> out.append("null")
            is JsonPrimitive -> when {
                value.isString -> quote(out, value.content)
                value.content == "true" || value.content == "false" -> out.append(value.content)
                else -> out.append(formatNumber(value.content.toDouble()))
            }
            is JsonArray -> {
                out.append('[')
                value.forEachIndexed { i, item ->
                    if (i > 0) out.append(',')
                    write(out, item)
                }
                out.append(']')
            }
            is JsonObject -> {
                out.append('{')
                value.entries.forEachIndexed { i, (key, item) ->
                    if (i > 0) out.append(',')
                    quote(out, key)
                    out.append(':')
                    write(out, item)
                }
                out.append('}')
            }
        }
    }

    fun quote(out: StringBuilder, text: String) {
        out.append('"')
        for (c in text) {
            when (c) {
                '"' -> out.append("\\\"")
                '\\' -> out.append("\\\\")
                '\b' -> out.append("\\b")
                '\t' -> out.append("\\t")
                '\n' -> out.append("\\n")
                '\u000C' -> out.append("\\f")
                '\r' -> out.append("\\r")
                else -> if (c < ' ') out.append("\\u00").append(Integer.toHexString(c.code).padStart(2, '0')) else out.append(c)
            }
        }
        out.append('"')
    }

    /** ECMAScript `Number.prototype.toString`, from the shortest digits that round-trip. */
    fun formatNumber(value: Double): String {
        require(value.isFinite()) { "JSON has no $value" }
        if (value == 0.0) return "0"
        if (value < 0) return "-" + formatNumber(-value)
        val (digits, exponent) = shortestDigits(value)
        val k = digits.length
        val n = exponent
        return when {
            n in k..21 -> digits + "0".repeat(n - k)
            n in 1..21 -> digits.substring(0, n) + "." + digits.substring(n)
            n in -5..0 -> "0." + "0".repeat(-n) + digits
            else -> {
                val e = n - 1
                val mantissa = if (k == 1) digits else digits[0] + "." + digits.substring(1)
                mantissa + "e" + (if (e >= 0) "+" else "-") + kotlin.math.abs(e)
            }
        }
    }

    /** Digits without trailing zeros, and n such that value = 0.digits × 10ⁿ. */
    private fun shortestDigits(value: Double): Pair<String, Int> {
        val exact = BigDecimal(value)
        for (precision in 1..17) {
            val rounded = exact.round(MathContext(precision))
            if (rounded.toDouble() == value) {
                val stripped = rounded.stripTrailingZeros()
                val digits = stripped.unscaledValue().toString()
                return digits to digits.length - stripped.scale()
            }
        }
        error("unreachable")
    }
}
