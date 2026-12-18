package app.parchment.lib.car

import app.parchment.lib.i18n.Translate
import app.parchment.lib.library.FREQUENT_TYPES
import app.parchment.lib.library.frequentChipMeta
import app.parchment.lib.recents.RecentPlaceEntry
import app.parchment.types.Bookmark
import app.parchment.types.Coordinates

// The car's Places list (14h-a): Frequents, Recents, then Saved places, each left out when empty.

/** A place the car can route to. */
data class CarPlace(val id: String, val title: String, val subtitle: String?, val coordinates: Coordinates, val frequentType: String? = null)

data class CarCollection(val id: String, val name: String)

enum class CarLibrary { SignedOut, Locked, Open }

sealed interface CarPlacesSection {
    data class Frequents(val places: List<CarPlace>) : CarPlacesSection
    data class Recents(val places: List<CarPlace>) : CarPlacesSection
    data class Collections(val collections: List<CarCollection>) : CarPlacesSection
    /** One line in place of Frequents and Saved places, or of everything when there's nothing yet. */
    data class Message(val text: String) : CarPlacesSection
}

fun carPlacesSections(
    library: CarLibrary,
    frequents: List<CarPlace>,
    recents: List<CarPlace>,
    collections: List<CarCollection>,
    t: Translate,
): List<CarPlacesSection> {
    val sections = buildList {
        when (library) {
            CarLibrary.SignedOut -> add(CarPlacesSection.Message(t("guidance.car.browse.signedOut")))
            CarLibrary.Locked -> add(CarPlacesSection.Message(t("guidance.car.browse.libraryLocked")))
            CarLibrary.Open -> if (frequents.isNotEmpty()) add(CarPlacesSection.Frequents(frequents))
        }
        if (recents.isNotEmpty()) add(CarPlacesSection.Recents(recents))
        if (library == CarLibrary.Open && collections.isNotEmpty()) add(CarPlacesSection.Collections(collections))
    }
    return sections.ifEmpty { listOf(CarPlacesSection.Message(t("guidance.car.browse.empty"))) }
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
    )
}

/** Places only, newest first; transit lines aren't places to drive to. */
fun carRecents(entries: List<RecentPlaceEntry>): List<CarPlace> =
    entries.filter { !it.id.startsWith("transit-route/") }
        .sortedByDescending { it.at }
        .mapNotNull { entry ->
            val lat = entry.lat ?: return@mapNotNull null
            val lng = entry.lng ?: return@mapNotNull null
            CarPlace(entry.id, entry.title, entry.subtitle?.takeIf { it.isNotBlank() }, Coordinates(lat, lng))
        }
