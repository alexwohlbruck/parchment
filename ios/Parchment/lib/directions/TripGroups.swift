import Foundation
import ParchmentKit

// The web's lib/directions/trip-groups.ts.

nonisolated extension TripType {
    /// Trips by type, common types first, each group in rank order.
    static func groups<T>(_ trips: [T], rank: (T) -> Int, segments: (T) -> [TripTypeSegment]) -> [TripGroup<T>] {
        var keys: [String] = []
        var members: [String: [T]] = [:]
        for trip in TripDisplay.byRank(trips, rank: rank) {
            let key = of(segments(trip)).key
            if members[key] == nil { keys.append(key) }
            members[key, default: []].append(trip)
        }
        func position(_ key: String) -> Int { order.firstIndex(of: key) ?? order.count }
        let ordered = keys.enumerated().sorted { a, b in
            let (pa, pb) = (position(a.element), position(b.element))
            return pa != pb ? pa < pb : a.offset < b.offset
        }
        return ordered.map { TripGroup(key: $0.element, trips: members[$0.element] ?? []) }
    }
}

nonisolated struct TripGroup<T> {
    var key: String
    var trips: [T]
}
