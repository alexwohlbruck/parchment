package app.parchment.lib.icons

import kotlinx.serialization.json.Json

/** The generated `lucide-names.json`: every name the web's `resolveLucideIcon` accepts, to its font codepoint. */
class LucideNames(private val codepoints: Map<String, Int>) {
    /** `TrainFront`, `TrainFrontIcon` and `LucideTrainFront` are one glyph; anything unknown draws [fallback]. */
    fun glyph(name: String?, fallback: String = FALLBACK): String {
        val key = name?.removeSuffix("Icon")?.removePrefix("Lucide")
        val codepoint = codepoints[key] ?: codepoints[fallback] ?: codepoints.getValue(FALLBACK)
        return String(Character.toChars(codepoint))
    }

    /** Every name, A→Z, for the icon picker. */
    val names: List<String> by lazy { codepoints.keys.sorted() }

    companion object {
        private const val FALLBACK = "Folder"

        fun parse(json: String) = LucideNames(Json.decodeFromString<Map<String, Int>>(json))
    }
}

/** A server's kebab-case Lucide name as the PascalCase the table holds: `credit-card` → `CreditCard`. */
fun kebabToPascal(name: String) = name.split('-').joinToString("") { part -> part.replaceFirstChar(Char::uppercaseChar) }
