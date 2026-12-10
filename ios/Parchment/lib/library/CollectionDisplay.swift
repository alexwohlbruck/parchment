import Foundation
import ParchmentKit

/// An `ItemIcon`'s look: the icon, its pack and a theme colour name (or a hex on older rows).
nonisolated struct IconLook: Equatable, Hashable, Sendable {
    var icon: String?
    var iconPack: IconPack
    var color: String
}

/// `collection-display.ts`.
nonisolated enum CollectionDisplay {
    /// A locked collection shows a lock, not its own icon.
    static func icon(_ collection: Collection) -> IconLook {
        if collection.locked { return IconLook(icon: "Lock", iconPack: .lucide, color: "parchment") }
        return IconLook(icon: collection.icon, iconPack: collection.iconPack, color: collection.iconColor ?? "cobalt")
    }

    /// Badges for a saved place: its collections newest first, else a plain bookmark. `except` leaves out the
    /// collection being viewed, which every row would share.
    static func savedPlaceBadges(collectionIds: [String], frequentType: FrequentType?, collections: [String: Collection],
                                 except: String? = nil) -> [IconLook] {
        let found = collectionIds.compactMap { collections[$0] }
        if found.isEmpty && frequentType == nil && except == nil {
            return [IconLook(icon: "Bookmark", iconPack: .lucide, color: "cobalt")]
        }
        return found.filter { $0.id != except }.map(icon)
    }

    static func title(_ collection: Collection) -> String {
        if collection.locked { return String(localized: "library.entities.collections.locked") }
        return collection.name?.nilIfEmpty ?? String(localized: "library.entities.collections.untitled")
    }

    /// Position of each collection in the picker: the last one saved to first, the rest most recently updated
    /// first (`collectionPickerOrder`).
    static func pickerOrder(_ collections: [Collection], lastSavedId: String?) -> [String: Int] {
        let ordered = collections.enumerated().sorted { lhs, rhs in
            if lhs.element.id == lastSavedId { return rhs.element.id != lastSavedId }
            if rhs.element.id == lastSavedId { return false }
            let a = ISODate.parse(lhs.element.updatedAt)?.timeIntervalSince1970 ?? 0
            let b = ISODate.parse(rhs.element.updatedAt)?.timeIntervalSince1970 ?? 0
            return a == b ? lhs.offset < rhs.offset : a > b
        }
        return Dictionary(uniqueKeysWithValues: ordered.enumerated().map { ($0.element.element.id, $0.offset) })
    }

    /// The row as it may be written to disk: a private collection's decrypted name and look stay in memory
    /// (`persistableCollection`).
    static func persistable(_ collection: Collection) -> Collection {
        guard collection.isPrivate else { return collection }
        var stripped = collection
        for key in ["name", "description", "icon", "iconPack", "iconColor"] { stripped.row[key] = nil }
        return stripped
    }

    /// Copies the decrypted display fields that are present (`stampMetadata`).
    static func stamp(_ collection: inout Collection, with metadata: CollectionMetadata) {
        for (key, value) in metadata.fields { collection.row[key] = value }
    }
}

nonisolated enum ExternalIds {
    /// Two records name the same place when any provider gives them the same id (`isSamePlace`).
    static func isSamePlace(_ a: [String: String], _ b: [String: String]) -> Bool {
        a.contains { provider, id in b[provider] == id }
    }
}
