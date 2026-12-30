import Foundation
import ParchmentKit

/// A saved place as the place panel's first paint: its name, icon and point, before the details load.
enum BookmarkSeed {
    static func place(_ bookmark: Bookmark) -> (Place, AppRoute)? {
        guard let id = PlaceRoute.primaryPlaceId(bookmark.externalIds) else { return nil }
        var place = Place(id: id)
        place.externalIds = bookmark.externalIds
        let stamp = bookmark.updatedAt
        if !bookmark.name.isEmpty { place.name = AttributedValue(value: bookmark.name, sourceId: "bookmark", timestamp: stamp) }
        if let point = bookmark.coordinates {
            place.geometry = AttributedValue(value: PlaceGeometry(type: .point, center: point), sourceId: "bookmark", timestamp: stamp)
        }
        place.icon = PlaceIcon(category: "default", icon: bookmark.icon, iconPack: bookmark.iconPack.rawValue)
        return (place, PlaceRoute.route(for: id))
    }
}
