package app.parchment.lib.place

import app.parchment.types.Address

// The web's lib/place/address-lines.ts.

/** The first line: the street, or the provider's formatted address when there's no street. */
fun getAddressDisplay(address: Address?): String {
    if (address == null) return ""
    if (address.formatted != null && address.street1.isNullOrEmpty()) return address.formatted
    return address.street1.orEmpty()
}

/** The city line under the street; empty for a formatted-only address. */
fun getAddressSecondary(address: Address?): String {
    if (address == null) return ""
    if (address.formatted != null && address.street1.isNullOrEmpty()) return ""
    val locality = address.locality?.takeIf { it.isNotEmpty() } ?: return ""
    val region = address.region?.takeIf { it.isNotEmpty() }?.let { ", $it" }.orEmpty()
    return "$locality$region ${address.postalCode.orEmpty()}".trim()
}

fun getFullAddress(address: Address?): String {
    if (address == null) return ""
    address.formatted?.takeIf { it.isNotEmpty() }?.let { return it }
    return listOf(address.street1, address.locality, address.region, address.postalCode)
        .filterNot { it.isNullOrEmpty() }
        .joinToString(", ")
}
