import CoreSpotlight
import Foundation
import ParchmentKit

/// Saved places and collections in Spotlight, on this device only: names, addresses and collection names, never notes.
/// An item's identifier is the path it opens.
enum SpotlightIndex {
    private static let placesDomain = "app.parchment.places"
    private static let collectionsDomain = "app.parchment.collections"

    static func replace(places: [PlatformSnapshot.Place], collections: [Collection]) async {
        let index = CSSearchableIndex.default()
        try? await index.deleteSearchableItems(withDomainIdentifiers: [placesDomain, collectionsDomain])
        let items = places.map(item) + collections.map(item)
        guard !items.isEmpty else { return }
        try? await index.indexSearchableItems(items)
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

    private static func item(_ place: PlatformSnapshot.Place) -> CSSearchableItem {
        let attributes = CSSearchableItemAttributeSet(contentType: .content)
        attributes.title = place.name
        attributes.contentDescription = [place.address, place.collections.joined(separator: ", ").nilIfEmpty].compactMap { $0 }
            .joined(separator: " · ")
        attributes.latitude = NSNumber(value: place.coordinates.lat)
        attributes.longitude = NSNumber(value: place.coordinates.lng)
        attributes.namedLocation = place.name
        attributes.supportsNavigation = true
        return CSSearchableItem(uniqueIdentifier: place.path, domainIdentifier: placesDomain, attributeSet: attributes)
    }

    private static func item(_ collection: Collection) -> CSSearchableItem {
        let attributes = CSSearchableItemAttributeSet(contentType: .content)
        attributes.title = CollectionDisplay.title(collection)
        attributes.contentDescription = String(localized: "library.title")
        return CSSearchableItem(uniqueIdentifier: RouteParser.path(for: .collection(id: collection.id)), domainIdentifier: collectionsDomain,
                                attributeSet: attributes)
    }
}
