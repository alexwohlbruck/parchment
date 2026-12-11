package app.parchment.lib.contacts

/** A contact's postal address as one line to geocode: street lines, city, region with postcode, country. */
fun contactAddressLine(street: String?, city: String?, region: String?, postcode: String?, country: String?): String? {
    fun clean(text: String?) = text.orEmpty().trim { it.isWhitespace() || it == ',' }
    val streetLines = street.orEmpty().lines().map(::clean)
    val parts = streetLines + listOf(clean(city), listOf(region, postcode).map(::clean).filter { it.isNotEmpty() }.joinToString(" "), clean(country))
    return parts.filter { it.isNotEmpty() }.joinToString(", ").ifEmpty { null }
}

/** Providers that fill only the formatted address: its lines joined the same way. */
fun formattedAddressLine(formatted: String?): String? = contactAddressLine(formatted, null, null, null, null)
