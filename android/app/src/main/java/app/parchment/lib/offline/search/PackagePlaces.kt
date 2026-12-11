package app.parchment.lib.offline.search

import app.parchment.lib.search.LocalSearch
import app.parchment.types.AttributedValue
import app.parchment.types.AutocompleteResult
import app.parchment.types.ContactInfo
import app.parchment.types.Coordinates
import app.parchment.types.OpeningHours
import app.parchment.types.PackagePlace
import app.parchment.types.Place
import app.parchment.types.WidgetDescriptor
import kotlinx.serialization.json.JsonPrimitive

/** Port of `package-place.ts`: a saved area's row as a search result and as a place page. */
object PackagePlaces {
    const val SOURCE_ID = "offline"
    private val TRANSIT_CATEGORY = Regex("""^(public_transport/(station|stop_position|platform)|railway/(station|halt|tram_stop|subway_entrance)|highway/bus_stop|amenity/ferry_terminal)""")

    private fun isOsm(id: String) = id.startsWith("node/") || id.startsWith("way/") || id.startsWith("relation/")

    /** `osm/node/1`, or `stop/<feed>/<stop>` for a stop. */
    fun placeId(place: PackagePlace) = if (isOsm(place.id)) "osm/${place.id}" else place.id

    /** The saved row id a place id refers to, or null when no package can hold it. */
    fun rowId(placeId: String): String? = when {
        placeId.startsWith("osm/") -> placeId.removePrefix("osm/")
        placeId.startsWith("stop/") -> placeId
        else -> null
    }

    fun isTransit(place: PackagePlace) = place.transit != null || place.category?.let(TRANSIT_CATEGORY::containsMatchIn) == true

    fun address(place: PackagePlace): String? {
        val a = place.address ?: return null
        val street = listOfNotNull(a.housenumber, a.street).filter { it.isNotEmpty() }.joinToString(" ")
        val region = listOfNotNull(a.state, a.postcode).filter { it.isNotEmpty() }.joinToString(" ")
        return listOf(street, a.city.orEmpty(), region).filter { it.isNotEmpty() }.joinToString(", ").ifEmpty { null }
    }

    private fun routeNames(place: PackagePlace) = place.transit?.routes?.map { it.shortName }?.filter { it.isNotEmpty() }?.joinToString(" · ")?.ifEmpty { null }

    fun result(place: PackagePlace) = AutocompleteResult(
        id = placeId(place), type = "place", title = place.name,
        description = routeNames(place) ?: address(place) ?: place.placeType,
        icon = place.icon ?: if (place.transit != null) "TrainFront" else "MapPin",
        iconPack = if (place.icon != null) place.iconPack ?: "lucide" else "lucide",
        lat = place.lat, lng = place.lng,
    )

    /** A place page from the saved row, with a departures board for anything riders board at. */
    fun place(row: PackagePlace): Place {
        val base = LocalSearch.place(
            placeId(row), row.name, Coordinates(row.lat, row.lng), address = address(row), placeType = row.placeType ?: routeNames(row),
            icon = row.icon, iconPack = row.iconPack, externalIds = if (isOsm(row.id)) mapOf("osm" to row.id) else emptyMap(),
        )
        val hours = row.hours?.let {
            AttributedValue(OpeningHours(isOpen24x7 = it.trim() == "24/7", rawText = it), SOURCE_ID)
        }
        val widgets = if (isTransit(row)) {
            val params = buildMap {
                put("lat", JsonPrimitive(row.lat))
                put("lng", JsonPrimitive(row.lng))
                put("name", JsonPrimitive(row.name))
                row.transit?.let {
                    put("feedId", JsonPrimitive(it.feedId))
                    put("stopId", JsonPrimitive(it.stopId))
                }
            }
            listOf(WidgetDescriptor(type = "transit", dataType = "async", title = row.name, estimatedHeight = 200.0, params = params))
        } else {
            null
        }
        return base.copy(
            contactInfo = ContactInfo(
                phone = row.phone?.let { AttributedValue(it, SOURCE_ID) },
                website = row.website?.let { AttributedValue(it, SOURCE_ID) },
            ),
            openingHours = hours,
            widgets = widgets,
        )
    }
}
