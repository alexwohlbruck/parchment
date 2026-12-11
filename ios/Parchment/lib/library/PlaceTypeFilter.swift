import Foundation

/// `place-type-filter.ts`: a place's type is the icon its row is drawn with.
nonisolated enum PlaceTypeFilter {
    struct Facet: Equatable, Identifiable, Sendable {
        var key: String
        var label: String
        var look: IconLook
        var count: Int
        var id: String { key }
    }

    static func key(_ bookmark: Bookmark) -> String {
        Frequents.chipMeta(bookmark).look.icon ?? ""
    }

    /// The types a list can be narrowed to; empty unless at least two would split it.
    static func facets(_ bookmarks: [Bookmark], labels: [String: String]) -> [Facet] {
        var facets: [String: Facet] = [:]
        var order: [String] = []
        for bookmark in bookmarks {
            let key = key(bookmark)
            guard let label = labels[key] else { continue }
            if facets[key] != nil {
                facets[key]!.count += 1
                continue
            }
            facets[key] = Facet(key: key, label: label, look: Frequents.chipMeta(bookmark).look, count: 1)
            order.append(key)
        }
        guard facets.count >= 2 else { return [] }
        return order.compactMap { facets[$0] }.enumerated().sorted { lhs, rhs in
            let a = lhs.element, b = rhs.element
            if a.count != b.count { return a.count > b.count }
            let byLabel = a.label.localizedStandardCompare(b.label)
            return byLabel == .orderedSame ? lhs.offset < rhs.offset : byLabel == .orderedAscending
        }.map(\.element)
    }

    /// Places of any selected type; every place when none is selected.
    static func filter(_ bookmarks: [Bookmark], selected: Set<String>) -> [Bookmark] {
        selected.isEmpty ? bookmarks : bookmarks.filter { selected.contains(key($0)) }
    }
}
