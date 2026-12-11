import Foundation

/// The collections as the map and the layer selector see them (`saved-places-layers.ts`), from the library stores
/// and the layer store's visibility overrides.
@MainActor
struct SavedPlacesStore {
    var collections: CollectionsStore = .shared
    var bookmarks: BookmarksStore = .shared
    var points: PrivatePointsStore = .shared
    var layers: LayersStore = .shared

    static let labels = SavedPlaces.Labels(
        frequents: String(localized: "layers.savedPlaces.frequents"),
        uncategorized: String(localized: "layers.savedPlaces.uncategorized"),
        locked: String(localized: "layers.savedPlaces.locked"),
        untitled: String(localized: "library.entities.collections.untitled")
    )

    var projection: SavedPlaces.Projection? {
        SavedPlaces.projection(collections: collections.collections, bookmarks: bookmarks.bookmarks, layerOverrides: layers.layerOverrides,
                               groupOverrides: layers.groupOverrides, labels: Self.labels)
    }

    var places: [SavedPlaces.Place] {
        guard let visibility = projection?.visibility else { return [] }
        return SavedPlaces.places(bookmarks: bookmarks.bookmarks, points: points.points, visibility: visibility, collections: collections.byId)
    }

    /// Private collections switched on, whose places decrypt when their row is on.
    var visiblePrivate: [Collection] {
        let ids = Set(projection?.visibility.collectionIds ?? [])
        return collections.collections.filter { $0.isPrivate && ids.contains($0.id) }
    }

    /// The open collection's places after its type filter, in list order.
    var openMarkers: [Bookmark] {
        let shared = PublicLinkStore.shared.collectionMarkers
        if !shared.isEmpty { return shared }
        guard let id = collections.openCollectionId, let collection = collections.collection(id), !collection.locked else { return [] }
        let places = collection.isPrivate
            ? (points.points[id] ?? []).map { $0.asBookmark(ownerUserId: collection.userId ?? "") }
            : bookmarks.inCollection(id)
        return PlaceTypeFilter.filter(places, selected: collections.openTypeFilter).filter { $0.coordinates != nil }
    }

    /// A saved place's record, public or decrypted.
    func bookmark(id: String) -> Bookmark? {
        bookmarks.bookmark(id) ?? points.points.values.joined().first { $0.id == id }.flatMap { point in
            collections.collection(point.collectionId).map { point.asBookmark(ownerUserId: $0.userId ?? "") }
        }
    }

    /// Opens a tapped saved place, seeded with what's saved.
    func open(id: String) {
        guard let bookmark = bookmark(id: id), let (place, route) = BookmarkSeed.place(bookmark) else { return }
        PlaceService.shared.open(place, route: route)
    }
}
