package app.parchment.lib.ask

import app.parchment.lib.library.frequentChipMeta
import app.parchment.types.AskEndpoint
import app.parchment.types.AskPoint
import app.parchment.types.AskWhere
import app.parchment.types.Bookmark
import app.parchment.types.Coordinates

private const val MAX_PLACES = 10
private const val MAX_NAME = 60

/**
 * `useAskContext`: the map's centre, and only with [shareLocation] the device's fix and the user's frequents (Home and Work
 * by their label keys, which [label] translates), at most 10.
 */
fun askContext(
    center: Coordinates?,
    shareLocation: Boolean,
    fix: Coordinates?,
    bookmarks: List<Bookmark>,
    units: String,
    label: (String) -> String,
): AskWhere {
    val places = if (!shareLocation) emptyList() else bookmarks.filter { !it.frequentType.isNullOrEmpty() }.map { bookmark ->
        val meta = frequentChipMeta(bookmark)
        AskEndpoint(bookmark.lat, bookmark.lng, (meta.labelKey?.let(label) ?: meta.title ?: bookmark.name).take(MAX_NAME))
    }.take(MAX_PLACES)
    return AskWhere(
        lat = center?.lat,
        lng = center?.lng,
        here = fix?.takeIf { shareLocation }?.let { AskPoint(it.lat, it.lng) },
        places = places,
        units = units,
    )
}
