package app.parchment.lib.place

import app.parchment.router.Route
import app.parchment.types.Coordinates
import app.parchment.types.Place
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/** `UnmappedPlaceCard.vue`'s facts: a place Ask found on the web that OpenStreetMap doesn't have yet. */
data class UnmappedPlace(
    val opensSoon: Boolean,
    val site: String,
    val former: String?,
    val placeId: String = "",
    val center: Coordinates = Coordinates(0.0, 0.0),
    /** The element at this address it takes over, as `type` and `id`. */
    val replaces: Pair<String, String>? = null,
    val noteText: String = "",
) {
    /** Update map when it replaces an element, else Add to map at its centre. */
    val addRoute: Route
        get() = replaces?.let { (type, id) -> Route.QuickEditElement(type, id, placeId) } ?: Route.QuickEditNew(center.lat, center.lng, placeId)

    val noteRoute: Route get() = Route.NoteCreate(center.lat, center.lng, noteText, placeId)
}

/** Shown when the place carries `unmapped`, has no OpenStreetMap id and has a centre. */
fun unmappedPlace(place: Place): UnmappedPlace? {
    val unmapped = place.unmapped as? JsonObject ?: return null
    if (place.externalIds["osm"] != null || place.geometry?.value?.center == null) return null
    val former = ((unmapped["replaces"] as? JsonObject)?.get("formerName") as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() }
    val replaces = unmapped["replaces"] as? JsonObject
    val replacedType = (replaces?.get("type") as? JsonPrimitive)?.contentOrNull
    val replacedId = (replaces?.get("id") as? JsonPrimitive)?.longOrNull
    return UnmappedPlace(
        opensSoon = (unmapped["opensSoon"] as? JsonPrimitive)?.booleanOrNull == true,
        site = place.sources.firstOrNull()?.name.orEmpty(),
        former = former,
        placeId = place.id,
        center = place.geometry?.value?.center ?: return null,
        replaces = if (replacedType != null && replacedId != null) replacedType to replacedId.toString() else null,
        noteText = (unmapped["noteText"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
    )
}
