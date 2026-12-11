package app.parchment.lib.place

import app.parchment.types.Place
import app.parchment.types.PlacePhoto

// The web's lib/place/place-details.ts and place-photos.ts.

/** The address on one line, as list rows show it. */
fun formatAddress(place: Place): String {
    val address = place.address?.value ?: return ""
    val parts = mutableListOf<String>()
    val street = listOfNotNull(address.street1, address.street2).filter { it.isNotEmpty() }
    if (street.isNotEmpty()) parts += street.joinToString(" ")
    val neighborhood = address.neighborhood?.takeIf { it.isNotEmpty() }
    val locality = address.locality?.takeIf { it.isNotEmpty() }
    when {
        neighborhood != null && locality != null -> parts += "$neighborhood, $locality"
        neighborhood != null -> parts += neighborhood
        locality != null -> parts += locality
    }
    val postalCode = address.postalCode?.takeIf { it.isNotEmpty() }
    val region = address.region?.takeIf { it.isNotEmpty() }
    when {
        postalCode != null && street.isEmpty() -> parts += postalCode
        region != null && street.isEmpty() && postalCode == null -> parts += region
    }
    return parts.joinToString(", ")
}

fun placeWebsites(place: Place?): List<String> {
    val all = place?.contactInfo?.websites?.value
    if (!all.isNullOrEmpty()) return all
    return listOfNotNull(place?.contactInfo?.website?.value?.takeIf { it.isNotEmpty() })
}

/** A website as Google Maps shows it: no scheme, no `www.`, no trailing slash. */
fun websiteLabel(url: String): String =
    url.trim().replaceFirst(Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://"), "").removePrefix("www.").trimEnd('/')

fun parseCuisines(cuisine: String?): List<String>? {
    if (cuisine.isNullOrEmpty()) return null
    return cuisine.split(';')
        .map { it.trim().replace('_', ' ') }
        .map { it.replaceFirstChar(Char::uppercaseChar) }
}

data class WifiStatus(val labelKey: String, val ssid: String?, val password: String?)

fun getWifiStatus(tags: Map<String, String?>): WifiStatus? {
    val access = tags["internet_access"]
    if (access.isNullOrEmpty() || access == "no") return null
    val fee = tags["internet_access:fee"]
    val kind = when {
        access == "free" || fee == "no" -> "free"
        access == "customers" -> "customers"
        fee == "yes" -> "paid"
        else -> "available"
    }
    return WifiStatus("place.details.wifi.$kind", tags["internet_access:ssid"], tags["internet_access:password"])
}

fun getLogoPhoto(place: Place?): PlacePhoto? = place?.photos?.firstOrNull { it.value.isLogo == true }?.value

/** The gallery's photos: every one that isn't the logo. */
fun galleryPhotos(place: Place?): List<PlacePhoto> = place?.photos.orEmpty().map { it.value }.filter { it.isLogo != true }
