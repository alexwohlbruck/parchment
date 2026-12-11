package app.parchment.lib.text

import java.util.Locale

// The web's lib/string.ts.

/** The first letter in upper case, the rest untouched. */
fun capitalize(value: String, locale: Locale = Locale.ROOT): String =
    if (value.isEmpty()) "" else value.substring(0, 1).uppercase(locale) + value.substring(1)

/** `wheelchair_access` → `Wheelchair Access`: separators to spaces, each word capitalised. */
fun formatWord(value: String): String =
    Regex("(^| )\\w").replace(value.replace(Regex("[-_]"), " ")) { it.value.uppercase() }

/** Every character of [term] appears in [text] in order, ignoring case and spaces, as a permissive fuzzy match does. */
fun isFuzzyMatch(term: String, text: String): Boolean {
    val needle = term.lowercase().filterNot { it.isWhitespace() }
    var at = 0
    val haystack = text.lowercase()
    for (c in needle) {
        at = haystack.indexOf(c, at)
        if (at < 0) return false
        at++
    }
    return true
}
