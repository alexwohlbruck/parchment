package app.parchment.lib.guidance

// Road numbers as US navigation reads them aloud: "I-485" is "I 4 85", not "I four hundred eighty-five".

private val STATES = setOf(
    "AL", "AK", "AZ", "AR", "CA", "CO", "CT", "DE", "FL", "GA", "HI", "ID", "IL", "IN", "IA", "KS", "KY", "LA", "ME", "MD",
    "MA", "MI", "MN", "MS", "MO", "MT", "NE", "NV", "NH", "NJ", "NM", "NY", "NC", "ND", "OH", "OK", "OR", "PA", "RI", "SC",
    "SD", "TN", "TX", "UT", "VT", "VA", "WA", "WV", "WI", "WY", "SR",
)

private val ROAD = Regex("""\b(I|US|[A-Z]{2})[- ](\d{1,4})([NSEW]?)\b""")

/** "485" as "4 85", "405" as "4 oh 5", "1010" as "10 10"; one and two digits stay whole. */
fun spokenNumber(digits: String, zero: String): String = when (digits.length) {
    3 -> "${digits[0]} " + if (digits[1] == '0') "$zero ${digits[2]}" else digits.substring(1)
    4 -> "${digits.substring(0, 2)} " + if (digits[2] == '0') "$zero ${digits[3]}" else digits.substring(2)
    else -> digits
}

/** Rewrites the road numbers in [text] the way they're said, for a speech [lang] such as `en-US` or `es-ES`. */
fun spokenRoadNumbers(text: String, lang: String): String {
    val zero = if (lang.lowercase().startsWith("es")) "cero" else "oh"
    return ROAD.replace(text) { match ->
        val (prefix, digits, bound) = match.destructured
        if (prefix != "I" && prefix != "US" && prefix !in STATES) return@replace match.value
        val name = if (prefix == "I") "I" else prefix.toList().joinToString(" ")
        listOf(name, spokenNumber(digits, zero), bound).filter { it.isNotEmpty() }.joinToString(" ")
    }
}
