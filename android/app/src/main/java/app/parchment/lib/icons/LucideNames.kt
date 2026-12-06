package app.parchment.lib.icons

import kotlinx.serialization.json.Json

/** The generated `lucide-names.json`: every name the web's `resolveLucideIcon` accepts, to its font codepoint. */
class LucideNames(private val codepoints: Map<String, Int>) {
    /** `TrainFront`, `TrainFrontIcon` and `LucideTrainFront` are one glyph; anything unknown draws `Folder`. */
    fun glyph(name: String?): String {
        val key = name?.removeSuffix("Icon")?.removePrefix("Lucide")
        val codepoint = codepoints[key] ?: codepoints.getValue(FALLBACK)
        return String(Character.toChars(codepoint))
    }

    companion object {
        private const val FALLBACK = "Folder"

        fun parse(json: String) = LucideNames(Json.decodeFromString<Map<String, Int>>(json))
    }
}
