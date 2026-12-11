package app.parchment.lib.geo

import java.util.Locale

// The web's lib/geo/country-codes.ts: ISO 3166-1 alpha-3, as routing edges carry it, to the alpha-2 code regions are
// named by.

private val alpha2ByAlpha3: Map<String, String> by lazy {
    Locale.getISOCountries().associateBy { runCatching { Locale("", it).isO3Country }.getOrDefault("") }
}

fun alpha2(alpha3: String): String? = alpha2ByAlpha3[alpha3.uppercase()]

/** A country's name in [languageTag] (`en-US`, `es-ES`), from its alpha-3 code. */
fun countryName(alpha3: String, languageTag: String): String? {
    val code = alpha2(alpha3) ?: return null
    return Locale("", code).getDisplayCountry(Locale.forLanguageTag(languageTag)).ifEmpty { null }
}
