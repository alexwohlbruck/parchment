package app.parchment.lib.car

import app.parchment.lib.i18n.Translate
import app.parchment.lib.library.FREQUENT_TYPES
import app.parchment.lib.library.frequentChipMeta
import app.parchment.lib.recents.RecentPlaceEntry
import app.parchment.types.Bookmark
import app.parchment.types.Coordinates

// The car's Places list (14h-a): Frequents, Recents, then Saved places, each left out when empty.

/** A place the car can route to, with the POI icon the phone shows for it. */
data class CarPlace(
    val id: String,
    val title: String,
    val subtitle: String?,
    val coordinates: Coordinates,
    val frequentType: String? = null,
    val icon: CarPlaceIcon? = null,
)

/** A glyph from [pack], coloured by its [category]'s palette entry, or by a saved place's own [color]. */
data class CarPlaceIcon(val icon: String, val pack: String, val category: String? = null, val color: String? = null)

data class CarCollection(val id: String, val name: String)

sealed interface CarPlacesSection {
    data class Frequents(val places: List<CarPlace>) : CarPlacesSection
    data class Recents(val places: List<CarPlace>) : CarPlacesSection
    data class Collections(val collections: List<CarCollection>) : CarPlacesSection
}

/** The library's sections only once it opens; recents are on the device either way. */
fun carPlacesSections(
    libraryOpen: Boolean,
    frequents: List<CarPlace>,
    recents: List<CarPlace>,
    collections: List<CarCollection>,
): List<CarPlacesSection> = buildList {
    if (libraryOpen && frequents.isNotEmpty()) add(CarPlacesSection.Frequents(frequents))
    if (recents.isNotEmpty()) add(CarPlacesSection.Recents(recents))
    if (libraryOpen && collections.isNotEmpty()) add(CarPlacesSection.Collections(collections))
}

/** Home, Work, School, then custom frequents in their saved order. */
fun carFrequents(bookmarks: List<Bookmark>, t: Translate): List<CarPlace> =
    bookmarks.withIndex()
        .filter { it.value.frequentType != null }
        .sortedWith(compareBy({ FREQUENT_TYPES.indexOf(it.value.frequentType).let { i -> if (i < 0) FREQUENT_TYPES.size else i } }, { it.index }))
        .map { carPlace(it.value, t) }

fun carPlace(bookmark: Bookmark, t: Translate): CarPlace {
    val chip = frequentChipMeta(bookmark.frequentType, bookmark.name, bookmark.icon, bookmark.iconPack, bookmark.iconColor)
    return CarPlace(
        id = bookmark.id,
        title = chip.labelKey?.let { t(it) } ?: chip.title ?: bookmark.name,
        subtitle = bookmark.address?.takeIf { it.isNotBlank() },
        coordinates = Coordinates(bookmark.lat, bookmark.lng),
        frequentType = bookmark.frequentType,
        icon = CarPlaceIcon(bookmark.icon, bookmark.iconPack, color = bookmark.iconColor),
    )
}

/** Places only, newest first; transit lines aren't places to drive to. */
fun carRecents(entries: List<RecentPlaceEntry>): List<CarPlace> =
    entries.filter { !it.id.startsWith("transit-route/") }
        .sortedByDescending { it.at }
        .mapNotNull { entry ->
            val lat = entry.lat ?: return@mapNotNull null
            val lng = entry.lng ?: return@mapNotNull null
            val icon = entry.icon?.let { CarPlaceIcon(it, entry.iconPack ?: "lucide", entry.category) }
            CarPlace(entry.id, entry.title, entry.subtitle?.takeIf { it.isNotBlank() }, Coordinates(lat, lng), icon = icon)
        }
