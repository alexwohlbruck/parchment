package app.parchment.lib.timeline

import app.parchment.lib.place.savedPlaceId
import app.parchment.types.Bookmark
import app.parchment.types.Coordinates
import app.parchment.types.LocationHistoryStop

/** What tapping a Timeline stay does: open the saved place it was at, else centre the map on it. */
sealed interface TimelineStopTarget {
    data class SavedPlace(val bookmark: Bookmark) : TimelineStopTarget
    data class Point(val coordinate: Coordinates) : TimelineStopTarget

    companion object {
        fun of(stop: LocationHistoryStop, bookmark: (String) -> Bookmark?): TimelineStopTarget =
            stop.bookmarkId?.let(bookmark)?.takeIf { savedPlaceId(it.externalIds) != null }?.let(::SavedPlace)
                ?: Point(stop.coordinate)
    }
}
