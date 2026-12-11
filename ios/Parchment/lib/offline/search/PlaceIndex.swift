import Foundation
import ParchmentKit

/// Port of `web/src/lib/offline/search/place-index.ts`: the saved areas' named places, ranked against typed text.
nonisolated struct PlaceIndex: Sendable {
    private struct Entry: Sendable {
        var place: PackagePlace
        var name: String
        var words: [String]
        var extra: [String]
    }

    private var entries: [Entry] = []
    private(set) var byId: [String: PackagePlace] = [:]

    static let streetDedupeMetres = 1500.0
    static let distanceHalfMetres = 3000.0

    init<S: Sequence>(_ places: S) where S.Element == PackagePlace {
        var streets: [String: [PackagePlace]] = [:]
        for place in places where byId[place.id] == nil {
            if place.category?.hasPrefix("highway/") == true {
                var seen = streets[place.name] ?? []
                if seen.contains(where: { Self.approxMeters($0.lng, $0.lat, place.lng, place.lat) < Self.streetDedupeMetres }) { continue }
                seen.append(place)
                streets[place.name] = seen
            }
            byId[place.id] = place
            let words = Tokenize.words(place.name)
            let extra = Tokenize.words([place.placeType, place.address?.street].compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: " "))
            entries.append(Entry(place: place, name: words.joined(separator: " "), words: words, extra: extra))
        }
    }

    func search(_ query: String, near: Coordinates? = nil, limit: Int = 20) -> [PackagePlace] {
        let tokens = Tokenize.words(query)
        guard !tokens.isEmpty else { return [] }
        let phrase = tokens.joined(separator: " ")
        var matches: [(place: PackagePlace, score: Double)] = []
        for entry in entries {
            var score: Double
            if entry.name == phrase { score = 4 }
            else if entry.name.hasPrefix(phrase) { score = 3 }
            else if Tokenize.everyTokenPrefixes(tokens, entry.words) { score = 2 }
            else if Tokenize.everyTokenPrefixes(tokens, entry.words + entry.extra) { score = 1 }
            else { continue }
            if let near {
                score += 0.9 * pow(0.5, Self.approxMeters(near.lng, near.lat, entry.place.lng, entry.place.lat) / Self.distanceHalfMetres)
            }
            if entry.place.transit != nil { score += 0.2 }
            matches.append((entry.place, score))
        }
        return Array(matches.enumerated().sorted { a, b in
            a.element.score != b.element.score ? a.element.score > b.element.score : a.offset < b.offset
        }.prefix(limit).map(\.element.place))
    }

    /// Equirectangular metres, as `approxMeters` in the street graph.
    static func approxMeters(_ lng1: Double, _ lat1: Double, _ lng2: Double, _ lat2: Double) -> Double {
        let x = (lng2 - lng1) * cos((lat1 + lat2) / 2 * .pi / 180)
        let y = lat2 - lat1
        return (x * x + y * y).squareRoot() * 111_195
    }
}
