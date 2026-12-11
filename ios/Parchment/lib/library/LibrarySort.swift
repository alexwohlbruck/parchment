import Foundation
import ParchmentKit

/// `library-sort.ts`: how every Library list sorts.
nonisolated enum LibrarySort {
    enum Order: Sendable { case ascending, descending }
    /// `distance` is the Routes tab's own field; its comparator lives with the routes (`RouteEnvelope.sorted`).
    enum Field: String, CaseIterable, Sendable { case name, createdAt, updatedAt, distance }

    struct State: Equatable, Sendable {
        var by: Field = .updatedAt
        var order: Order = .descending
    }

    /// Picking the current field flips its order; a new field starts A–Z for names, newest first otherwise.
    static func next(_ current: State, picking field: Field) -> State {
        if current.by == field { return State(by: field, order: current.order == .ascending ? .descending : .ascending) }
        return State(by: field, order: field == .name ? .ascending : .descending)
    }

    /// `LIBRARY_COMPARATORS`: names by the locale's collation, empty first; times oldest first.
    static func compare(_ field: Field, _ a: (name: String?, createdAt: String, updatedAt: String),
                        _ b: (name: String?, createdAt: String, updatedAt: String)) -> Int {
        switch field {
        case .name:
            switch (a.name ?? "").localizedStandardCompare(b.name ?? "") {
            case .orderedAscending: -1
            case .orderedDescending: 1
            case .orderedSame: 0
            }
        case .createdAt: sign(time(a.createdAt) - time(b.createdAt))
        case .updatedAt: sign(time(a.updatedAt) - time(b.updatedAt))
        case .distance: 0
        }
    }

    /// A stable sort, as `Array.prototype.sort` is.
    static func sorted<T>(_ items: [T], by state: State,
                          key: (T) -> (name: String?, createdAt: String, updatedAt: String)) -> [T] {
        items.enumerated().sorted { lhs, rhs in
            let result = compare(state.by, key(lhs.element), key(rhs.element))
            let ordered = state.order == .ascending ? result : -result
            return ordered == 0 ? lhs.offset < rhs.offset : ordered < 0
        }.map(\.element)
    }

    private static func time(_ text: String) -> Double {
        ISODate.parse(text)?.timeIntervalSince1970 ?? .nan
    }

    private static func sign(_ value: Double) -> Int {
        value.isNaN || value == 0 ? 0 : value < 0 ? -1 : 1
    }
}

/// The Library lists' search: every word of the query, folded, found in one of the listed fields.
nonisolated enum LibrarySearch {
    static func matches(_ query: String, fields: [String?]) -> Bool {
        let words = fold(query).split(whereSeparator: \.isWhitespace)
        guard !words.isEmpty else { return true }
        let haystack = fields.compactMap { $0.map(fold) }.joined(separator: " ")
        return words.allSatisfy { haystack.contains($0) }
    }

    private static func fold(_ text: String) -> String {
        text.folding(options: [.caseInsensitive, .diacriticInsensitive], locale: nil)
    }
}
