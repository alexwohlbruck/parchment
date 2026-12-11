package app.parchment.lib.guidance

import app.parchment.lib.i18n.Translate

// From the web's lib/guidance/line-sequence.ts.

/** "A", "A, then the F", "A, then the F, then the 7". */
fun lineSequence(lines: List<String>, t: Translate): String =
    lines.filter { it.isNotEmpty() }.reduceOrNull { joined, line -> t("guidance.itinerary.thenLine", mapOf("lines" to joined, "line" to line)) }.orEmpty()
