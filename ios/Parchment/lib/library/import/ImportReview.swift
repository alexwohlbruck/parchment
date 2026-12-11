import Foundation
import ParchmentKit

/// The web's lib/library/import/import-review.ts: counting what was found, and where to search for the rest.
nonisolated enum ImportReview {
    typealias Resolved = [String: ResolvedCandidate]

    struct Counts: Equatable, Sendable {
        var total = 0
        var found = 0
        var guessed = 0
        var missing = 0
    }

    static func count(_ list: ImportList, _ resolved: Resolved) -> Counts {
        var counts = Counts(total: list.entries.count)
        for entry in list.entries {
            switch resolved[entry.key]?.status ?? .missing {
            case .guessed: counts.guessed += 1
            case .missing: counts.missing += 1
            default: counts.found += 1
            }
        }
        return counts
    }

    private static let anchorRadius = 100_000.0
    private static let maxAnchors = 4

    /// Guesses are left out: one in the wrong city would pull every later search after it.
    private static func placedPoints(_ entries: [ImportEntry], _ resolved: Resolved) -> [Coordinates] {
        entries.compactMap { entry in
            guard let answer = resolved[entry.key], answer.status != .guessed, let place = answer.place else { return nil }
            return Coordinates(lat: place.lat, lng: place.lng)
        }
    }

    /// The middle of the places already placed among these entries, to steer name searches for the rest.
    static func placedCenter(_ entries: [ImportEntry], _ resolved: Resolved) -> Coordinates? {
        let points = placedPoints(entries, resolved)
        guard !points.isEmpty else { return nil }
        let count = Double(points.count)
        return Coordinates(lat: points.reduce(0) { $0 + $1.lat } / count, lng: points.reduce(0) { $0 + $1.lng } / count)
    }

    /// Lists with coordinates first, so every later list has somewhere to search near.
    static func listOrder(_ lists: [ImportList]) -> [ImportList] {
        let placed = { (list: ImportList) in Double(list.entries.filter { $0.lat != nil }.count) / Double(max(list.entries.count, 1)) }
        return lists.enumerated().sorted { a, b in
            let pa = placed(a.element), pb = placed(b.element)
            return pa != pb ? pa > pb : a.offset < b.offset
        }.map(\.element)
    }

    /// Entries that still need the server, those with coordinates first so they can steer the rest.
    static func resolveOrder(_ list: ImportList) -> [ImportEntry] {
        list.entries.filter { $0.lat != nil } + list.entries.filter { $0.lat == nil }
    }

    /// Where the places found so far gather, biggest group first, and then `fallback` unless it's in one of them. A
    /// list with no positions of its own is searched around each in turn, since one middle of two cities is in neither.
    static func searchAnchors(_ entries: [ImportEntry], _ resolved: Resolved, fallback: Coordinates) -> [Coordinates] {
        var groups: [(lat: Double, lng: Double, count: Int)] = []
        for point in placedPoints(entries, resolved) {
            guard let index = groups.firstIndex(where: { GeoLine.haversineMeters($0.lat, $0.lng, point.lat, point.lng) <= anchorRadius }) else {
                groups.append((point.lat, point.lng, 1))
                continue
            }
            let group = groups[index], n = Double(group.count)
            groups[index] = ((group.lat * n + point.lat) / (n + 1), (group.lng * n + point.lng) / (n + 1), group.count + 1)
        }
        var anchors = groups.enumerated()
            .sorted { $0.element.count != $1.element.count ? $0.element.count > $1.element.count : $0.offset < $1.offset }
            .map { Coordinates(lat: $0.element.lat, lng: $0.element.lng) }
        if !anchors.contains(where: { GeoLine.haversineMeters($0.lat, $0.lng, fallback.lat, fallback.lng) <= anchorRadius }) {
            anchors.append(fallback)
        }
        return Array(anchors.prefix(maxAnchors))
    }
}
