import ParchmentKit

/// What tapping a Timeline stay does: open the saved place it was at, else centre the map on it.
enum TimelineStopTarget {
    case place(Place, AppRoute)
    case point(Coordinates)

    static func resolve(_ stop: LocationHistoryStop, bookmark: (String) -> Bookmark?) -> TimelineStopTarget {
        if let id = stop.bookmarkId, let saved = bookmark(id), let (place, route) = BookmarkSeed.place(saved) {
            return .place(place, route)
        }
        return .point(stop.coordinate)
    }
}
