package app.parchment.lib.quickedit

import app.parchment.types.Address

/** `address-tags.ts`: a geocoder's address as `addr:*` tags, and the lines the address field shows. */
object AddressTags {
    data class StreetLine(val housenumber: String? = null, val street: String? = null)

    private val numberedStreet = Regex("""^(\d+[a-zA-Z]?(?:[-/]\d+[a-zA-Z]?)?)\s+(.+)$""")

    /** The `addr:*` tags a geocoder result implies, ready to merge into a feature. */
    fun tags(address: Address?): Map<String, String> {
        if (address == null) return emptyMap()
        val (housenumber, street) = splitStreetLine(address.street1)
        return listOfNotNull(
            housenumber?.let { "addr:housenumber" to it },
            street?.let { "addr:street" to it },
            address.street2.nonEmpty()?.let { "addr:unit" to it },
            address.locality.nonEmpty()?.let { "addr:city" to it },
            address.region.nonEmpty()?.let { "addr:state" to it },
            address.postalCode.nonEmpty()?.let { "addr:postcode" to it },
            address.countryCode.nonEmpty()?.let { "addr:country" to it.uppercase() },
        ).toMap()
    }

    /** A suggestion's one line; some providers leave `formatted` empty. */
    fun line(address: Address?): String {
        if (address == null) return ""
        address.formatted.nonEmpty()?.let { return it }
        val regionLine = listOfNotNull(address.region.nonEmpty(), address.postalCode.nonEmpty()).joinToString(" ")
        return listOfNotNull(address.street1.nonEmpty(), address.locality.nonEmpty(), regionLine.nonEmpty()).joinToString(", ")
    }

    /** "155 New Bern St" as its house number and street; a line without a leading number is all street. */
    fun splitStreetLine(line: String?): StreetLine {
        val trimmed = line?.trim().nonEmpty() ?: return StreetLine()
        val match = numberedStreet.find(trimmed) ?: return StreetLine(street = trimmed)
        return StreetLine(match.groupValues[1], match.groupValues[2])
    }

    /** The feature's address on one line, as the search field's placeholder. */
    fun summary(tags: Map<String, String>): String {
        val line = listOfNotNull(tags["addr:housenumber"].nonEmpty(), tags["addr:street"].nonEmpty()).joinToString(" ")
        val rest = listOfNotNull(tags["addr:city"].nonEmpty(), tags["addr:postcode"].nonEmpty()).joinToString(" ")
        return listOf(line, rest).filter { it.isNotEmpty() }.joinToString(", ")
    }

    /** The geocoder returns bare fragments ("155") alongside real addresses; only these are worth a row. */
    fun isSuggestion(address: Address?) = address?.street1.nonEmpty() != null || address?.formatted.nonEmpty() != null

    private fun String?.nonEmpty() = this?.takeIf { it.isNotEmpty() }
}
