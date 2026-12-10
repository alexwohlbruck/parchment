package app.parchment.lib.place

import app.parchment.types.Place
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/** `UnmappedPlaceCard.vue`'s facts: a place Ask found on the web that OpenStreetMap doesn't have yet. */
data class UnmappedPlace(val opensSoon: Boolean, val site: String, val former: String?)

/** Shown when the place carries `unmapped`, has no OpenStreetMap id and has a centre. */
fun unmappedPlace(place: Place): UnmappedPlace? {
    val unmapped = place.unmapped as? JsonObject ?: return null
    if (place.externalIds["osm"] != null || place.geometry?.value?.center == null) return null
    val former = ((unmapped["replaces"] as? JsonObject)?.get("formerName") as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() }
    return UnmappedPlace(
        opensSoon = (unmapped["opensSoon"] as? JsonPrimitive)?.booleanOrNull == true,
        site = place.sources.firstOrNull()?.name.orEmpty(),
        former = former,
    )
}
