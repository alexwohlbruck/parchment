import Foundation
import ParchmentKit

/// `saved-places-layers.ts` and `saved-places-features.ts`: collections as virtual rows in the layer selector, and
/// the places those rows switch on. Visibility rides the layer store's override maps, under the web's ids.
nonisolated enum SavedPlaces {
    static let groupId = "virtual:saved-places"
    static let collectionPrefix = "virtual:collection:"
    static let frequentsId = "\(collectionPrefix)frequents"
    static let uncategorizedId = "\(collectionPrefix)uncategorized"

    static func layerId(_ collectionId: String) -> String { collectionPrefix + collectionId }

    struct Visibility: Equatable, Sendable {
        var enabled = false
        var collectionIds: [String] = []
        var frequents = false
        var uncategorized = false
    }

    struct Row: Equatable, Identifiable, Sendable {
        var id: String
        var name: String
        var look: IconLook
        var visible: Bool
        var count: Int
        var locked = false
    }

    struct Projection: Equatable, Sendable {
        var groupVisible: Bool
        var rows: [Row]
        var visibility: Visibility
    }

    struct Labels: Sendable {
        var frequents: String
        var uncategorized: String
        var locked: String
        var untitled: String
    }

    /// Nil when nothing is saved: an empty folder is worse than no folder.
    static func projection(collections all: [Collection], bookmarks: [Bookmark], layerOverrides: [String: Bool],
                           groupOverrides: [String: Bool], labels: Labels) -> Projection? {
        let collections = all.filter { !$0.isArchived }
        let encrypted = collections.filter(\.isPrivate)
        guard !bookmarks.isEmpty || !encrypted.isEmpty else { return nil }
        let groupVisible = groupOverrides[groupId] ?? true

        var counts: [String: Int] = [:]
        var frequents = 0
        var uncategorized = 0
        for bookmark in bookmarks {
            if bookmark.frequentType != nil {
                frequents += 1
            } else if bookmark.collectionIds.isEmpty {
                uncategorized += 1
            } else {
                for id in bookmark.collectionIds { counts[id, default: 0] += 1 }
            }
        }
        let named = collections.enumerated()
            .filter { counts[$0.element.id] != nil || $0.element.isPrivate }
            .sorted { lhs, rhs in
                let order = (lhs.element.name ?? "").localizedStandardCompare(rhs.element.name ?? "")
                return order == .orderedSame ? lhs.offset < rhs.offset : order == .orderedAscending
            }
            .map(\.element)

        var rows: [Row] = []
        var visibility = Visibility(enabled: groupVisible)
        if frequents > 0 {
            let visible = layerOverrides[frequentsId] ?? true
            visibility.frequents = visible && groupVisible
            rows.append(Row(id: frequentsId, name: labels.frequents, look: IconLook(icon: "Star", iconPack: .lucide, color: "amber"),
                            visible: visible, count: frequents))
        }
        for collection in named {
            let id = layerId(collection.id)
            let visible = layerOverrides[id] ?? true
            if visible && groupVisible && !collection.locked { visibility.collectionIds.append(collection.id) }
            rows.append(Row(id: id, name: collection.locked ? labels.locked : collection.name?.nilIfEmpty ?? labels.untitled,
                            look: CollectionDisplay.icon(collection), visible: visible, count: counts[collection.id] ?? 0,
                            locked: collection.locked))
        }
        if uncategorized > 0 {
            let visible = layerOverrides[uncategorizedId] ?? true
            visibility.uncategorized = visible && groupVisible
            rows.append(Row(id: uncategorizedId, name: labels.uncategorized, look: IconLook(icon: "Bookmark", iconPack: .lucide, color: "cobalt"),
                            visible: visible, count: uncategorized))
        }
        return Projection(groupVisible: groupVisible, rows: rows, visibility: visibility)
    }

    /// One drawable place, in the look it inherits.
    struct Place: Equatable, Sendable {
        var id: String
        var coordinates: Coordinates
        var look: IconLook
        var externalIds: [String: String]
    }

    /// Every place switched on (`selectSavedPlaces`). A place in several collections draws if any of them is on,
    /// styled after the most recently added visible one; frequents wear their type's look.
    static func places(bookmarks: [Bookmark], points: [String: [DecryptedPoint]], visibility: Visibility,
                       collections: [String: Collection]) -> [Place] {
        guard visibility.enabled else { return [] }
        let visibleIds = Set(visibility.collectionIds)
        var places: [Place] = []
        for bookmark in bookmarks {
            guard let coordinates = bookmark.coordinates else { continue }
            if let frequent = bookmark.frequentType {
                if visibility.frequents {
                    places.append(Place(id: bookmark.id, coordinates: coordinates, look: inherited(frequent, nil), externalIds: bookmark.externalIds))
                }
                continue
            }
            let memberships = bookmark.collectionIds
            let visible = memberships.isEmpty ? visibility.uncategorized : memberships.contains(where: visibleIds.contains)
            guard visible else { continue }
            let source = memberships.first(where: visibleIds.contains).flatMap { collections[$0] }
            places.append(Place(id: bookmark.id, coordinates: coordinates, look: inherited(nil, source), externalIds: bookmark.externalIds))
        }
        for collectionId in visibility.collectionIds {
            for point in points[collectionId] ?? [] where point.point.lat.isFinite && point.point.lng.isFinite {
                places.append(Place(id: point.id, coordinates: Coordinates(lat: point.point.lat, lng: point.point.lng),
                                    look: inherited(point.point.frequentType.flatMap(FrequentType.init), collections[collectionId]),
                                    externalIds: point.point.externalIds.compactMapValues(\.stringValue)))
            }
        }
        return places
    }

    private static func inherited(_ frequent: FrequentType?, _ collection: Collection?) -> IconLook {
        if let frequent {
            let meta = Frequents.meta(frequent)
            return IconLook(icon: meta.icon, iconPack: .lucide, color: meta.color)
        }
        return IconLook(icon: collection?.icon?.nilIfEmpty ?? "Bookmark", iconPack: collection?.iconPack ?? .lucide,
                        color: collection?.iconColor?.nilIfEmpty ?? "cobalt")
    }
}
