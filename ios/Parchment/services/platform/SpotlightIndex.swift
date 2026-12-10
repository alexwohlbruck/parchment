import CoreSpotlight
import Foundation
import ParchmentKit

/// Saved places and collections in Spotlight, on this device only: names, addresses and collection names, never notes.
/// Places are indexed as `PlaceEntity`, which `OpenPlaceIntent` opens; a collection's identifier is the path it opens.
enum SpotlightIndex {
    /// Places indexed as plain items before they were entities.
    private static let legacyPlacesDomain = "app.parchment.places"
    private static let collectionsDomain = "app.parchment.collections"

    static func replace(places: [PlatformSnapshot.Place], collections: [Collection]) async {
        let index = CSSearchableIndex.default()
        try? await index.deleteAppEntities(ofType: PlaceEntity.self)
        try? await index.deleteSearchableItems(withDomainIdentifiers: [legacyPlacesDomain, collectionsDomain])
        if !places.isEmpty { try? await index.indexAppEntities(places.map(PlaceEntity.init)) }
        if !collections.isEmpty { try? await index.indexSearchableItems(collections.map(item)) }
    }

    static func removeAll() async {
        try? await CSSearchableIndex.default().deleteAllSearchableItems()
    }

    /// The path a tapped result opens; nil for anything Parchment didn't index.
    static func path(_ activity: NSUserActivity) -> String? {
        guard activity.activityType == CSSearchableItemActionType,
              let id = activity.userInfo?[CSSearchableItemActivityIdentifier] as? String, id.hasPrefix("/")
        else { return nil }
        return id
    }

    private static func item(_ collection: Collection) -> CSSearchableItem {
        let attributes = CSSearchableItemAttributeSet(contentType: .content)
        attributes.title = CollectionDisplay.title(collection)
        attributes.contentDescription = String(localized: "library.title")
        return CSSearchableItem(uniqueIdentifier: RouteParser.path(for: .collection(id: collection.id)), domainIdentifier: collectionsDomain,
                                attributeSet: attributes)
    }
}
