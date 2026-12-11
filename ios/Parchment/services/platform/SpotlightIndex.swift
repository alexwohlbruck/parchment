import CoreSpotlight
import Foundation
import ParchmentKit

/// Saved places, collections, routes, canvases and recent searches in Spotlight, on this device only: names, addresses
/// and collection names, never notes. Places are indexed as `PlaceEntity`, which `OpenPlaceIntent` opens; every other
/// item's identifier is the path it opens.
enum SpotlightIndex {
    /// Places indexed as plain items before they were entities.
    private static let legacyPlacesDomain = "app.parchment.places"
    private static let collectionsDomain = "app.parchment.collections"
    private static let domains = [legacyPlacesDomain, collectionsDomain] + SpotlightEntries.Kind.allCases.map(domain)

    static func replace(places: [PlatformSnapshot.Place], collections: [Collection], entries: [SpotlightEntries.Entry] = []) async {
        let index = CSSearchableIndex.default()
        try? await index.deleteAppEntities(ofType: PlaceEntity.self)
        try? await index.deleteSearchableItems(withDomainIdentifiers: domains)
        if !places.isEmpty { try? await index.indexAppEntities(places.map(PlaceEntity.init)) }
        let items = collections.map(item) + entries.map(item)
        if !items.isEmpty { try? await index.indexSearchableItems(items) }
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

    private static func item(_ entry: SpotlightEntries.Entry) -> CSSearchableItem {
        let attributes = CSSearchableItemAttributeSet(contentType: .content)
        attributes.title = entry.title
        attributes.contentDescription = String(localized: String.LocalizationValue(entry.kind.labelKey))
        return CSSearchableItem(uniqueIdentifier: entry.path, domainIdentifier: domain(entry.kind), attributeSet: attributes)
    }

    nonisolated private static func domain(_ kind: SpotlightEntries.Kind) -> String { "app.parchment.\(kind.rawValue)" }
}
