import Foundation
import ParchmentKit

/// A place the car can route to.
nonisolated struct CarPlace: Equatable, Sendable {
    var id: String
    var title: String
    var subtitle: String?
    var coordinates: Coordinates
    var look: IconLook?
    /// Home, work, school or custom, for a frequent.
    var frequent: FrequentType?
}

/// The car's Places list (14h-a): Frequents, Recents, then Saved places, each left out when empty.
nonisolated enum CarPlaces {
    enum Library: Equatable, Sendable { case signedOut, locked, open }

    struct Collection: Equatable, Sendable {
        var id: String
        var name: String
        var look: IconLook
    }

    enum Section: Equatable, Sendable {
        case frequents([CarPlace])
        case recents([CarPlace])
        case collections([Collection])
        /// One line in place of Frequents and Saved places, or of everything when there's nothing yet.
        case message(String)
    }

    static func sections(library: Library, frequents: [CarPlace], recents: [CarPlace], collections: [Collection]) -> [Section] {
        var sections: [Section] = []
        switch library {
        case .signedOut: sections.append(.message(t("guidance.car.browse.signedOut")))
        case .locked: sections.append(.message(t("guidance.car.browse.libraryLocked")))
        case .open: if !frequents.isEmpty { sections.append(.frequents(frequents)) }
        }
        if !recents.isEmpty { sections.append(.recents(recents)) }
        if library == .open, !collections.isEmpty { sections.append(.collections(collections)) }
        return sections.isEmpty ? [.message(t("guidance.car.browse.empty"))] : sections
    }

    /// Home, Work, School, then custom frequents in their saved order.
    static func frequents(_ bookmarks: [Bookmark]) -> [CarPlace] {
        let rank: (Bookmark) -> Int = { bookmark in
            bookmark.frequentType.flatMap { Frequents.canonical.firstIndex(of: $0) } ?? Frequents.canonical.count
        }
        return bookmarks.filter { $0.frequentType != nil }
            .enumerated()
            .sorted { (rank($0.element), $0.offset) < (rank($1.element), $1.offset) }
            .compactMap { place($0.element) }
    }

    static func place(_ bookmark: Bookmark) -> CarPlace? {
        guard let coordinates = bookmark.coordinates else { return nil }
        let chip = Frequents.chipMeta(bookmark)
        let title = chip.labelKey.map { t($0) } ?? chip.title ?? bookmark.name
        return CarPlace(id: bookmark.id, title: title, subtitle: bookmark.address?.nilIfEmpty, coordinates: coordinates, look: chip.look,
                        frequent: bookmark.frequentType)
    }

    /// Places only, newest first; transit lines and searches aren't places to drive to.
    static func recents(_ entries: [RecentPlaceEntry]) -> [CarPlace] {
        entries.filter { !$0.isTransitLine }
            .sorted { $0.at > $1.at }
            .compactMap { entry in
                entry.coordinates.map {
                    CarPlace(id: entry.id, title: entry.title, subtitle: entry.subtitle?.nilIfEmpty, coordinates: $0,
                             look: entry.icon.map { IconLook(icon: $0, iconPack: entry.iconPack ?? .lucide, color: "slate") })
                }
            }
    }
}
