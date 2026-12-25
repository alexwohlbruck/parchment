import Foundation
import ParchmentKit

/// Port of `web/src/lib/search/local-search.ts`: search over what is already on the device, for when the server can't
/// answer: coordinates, plus codes and what3words addresses typed in, saved places and recently viewed places.
nonisolated enum LocalSearch {
    struct SavedPlace: Equatable {
        var externalIds: [String: String]
        var name: String
        var address: String?
        var lat: Double
        var lng: Double
        var icon: String?
        var iconPack: String?
        var iconColor: String?

        init?(_ bookmark: Bookmark) {
            guard let point = bookmark.coordinates else { return nil }
            self.init(externalIds: bookmark.externalIds, name: bookmark.name, address: bookmark.address, lat: point.lat, lng: point.lng,
                      icon: bookmark.icon, iconPack: bookmark.iconPack.rawValue, iconColor: bookmark.iconColor)
        }

        init(externalIds: [String: String], name: String, address: String? = nil, lat: Double, lng: Double, icon: String? = nil,
             iconPack: String? = nil, iconColor: String? = nil) {
            self.externalIds = externalIds
            self.name = name
            self.address = address
            self.lat = lat
            self.lng = lng
            self.icon = icon
            self.iconPack = iconPack
            self.iconColor = iconColor
        }
    }

    static let limit = 20

    /// A coordinate as JavaScript prints it, so ids match the web's and the server's.
    static func number(_ value: Double) -> String {
        value == value.rounded() && abs(value) < 1e15 ? String(Int(value)) : String(value)
    }

    static func coordinatePlaceId(_ lat: Double, _ lng: Double) -> String {
        "coords/\(number(lat))/\(number(lng))"
    }

    static func coordinateResult(_ query: String, reference: Coordinates? = nil) -> AutocompleteResult? {
        guard let point = CoordinateQuery.parse(query, reference: reference) else { return nil }
        let plusCode = CoordinateQuery.parsePlusCode(query)
        return AutocompleteResult(id: coordinatePlaceId(point.lat, point.lng), type: .place,
                                  title: plusCode?.code ?? "\(number(point.lat)), \(number(point.lng))",
                                  description: plusCode == nil ? "Coordinates" : "Plus code", icon: "MapPin", iconPack: "lucide",
                                  lat: point.lat, lng: point.lng)
    }

    private static let what3wordsQuery = try! NSRegularExpression(
        pattern: #"^(?:/{3}|https?://(?:www\.)?(?:w3w\.co|what3words\.com)/)?(\p{L}+[.｡。･・︒។։။۔።।]\p{L}+[.｡。･・︒។։။۔።।]\p{L}+)/?$"#)

    /// `parseWhat3words`: lowercase words joined by dots, whether or not they exist.
    static func parseWhat3words(_ query: String) -> String? {
        let text = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let m = what3wordsQuery.firstMatch(in: text, range: NSRange(text.startIndex..., in: text)),
              let range = Range(m.range(at: 1), in: text)
        else { return nil }
        return String(text[range]).map { "｡。･・︒។։။۔።।".contains($0) ? "." : $0 }.reduce(into: "") { $0.append($1) }.lowercased()
    }

    private static let spacedWhat3wordsQuery = try! NSRegularExpression(pattern: #"^(\p{L}+)\s+(\p{L}+)\s+(\p{L}+)$"#)

    /// Plain words are often an ordinary search, so a spaced address counts only this close to the map.
    static let spacedWordsRadiusMeters = 100_000.0

    /// `parseSpacedWhat3words`: three plain words ("Normal ground faster") as a dotted address.
    static func parseSpacedWhat3words(_ query: String) -> String? {
        let text = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let m = spacedWhat3wordsQuery.firstMatch(in: text, range: NSRange(text.startIndex..., in: text)) else { return nil }
        return (1...3).compactMap { Range(m.range(at: $0), in: text).map { String(text[$0]) } }.joined(separator: ".").lowercased()
    }

    static func isNearMap(_ point: Coordinates, _ center: Coordinates) -> Bool {
        GeoLine.haversineMeters(point.lat, point.lng, center.lat, center.lng) <= spacedWordsRadiusMeters
    }

    static func what3wordsResult(_ words: String, at point: Coordinates) -> AutocompleteResult {
        AutocompleteResult(id: coordinatePlaceId(point.lat, point.lng), type: .place, title: "///\(words)", description: "what3words",
                           icon: "MapPin", iconPack: "lucide", lat: point.lat, lng: point.lng)
    }

    static func autocomplete(_ query: String, saved: [SavedPlace], recents: [RecentPlaceEntry], center: Coordinates? = nil,
                             limit: Int = limit) -> [AutocompleteResult] {
        if let coords = coordinateResult(query, reference: center) { return [coords] }
        let tokens = Tokenize.words(query)
        guard !tokens.isEmpty else { return [] }
        var scored: [(result: AutocompleteResult, score: Double)] = []
        var seen = Set<String>()
        for place in saved {
            guard let id = PlaceRoute.primaryPlaceId(place.externalIds), !seen.contains(id) else { continue }
            let score = matchScore(tokens, name: place.name, address: place.address)
            guard score > 0 else { continue }
            seen.insert(id)
            scored.append((AutocompleteResult(id: id, type: .bookmark, title: place.name, description: place.address?.isEmpty == false ? place.address : nil,
                                              icon: place.icon ?? "MapPin", iconPack: place.iconPack ?? "lucide", lat: place.lat, lng: place.lng),
                           score + 0.5))
        }
        for recent in recents where !seen.contains(recent.id) {
            let score = matchScore(tokens, name: recent.title, address: recent.subtitle)
            guard score > 0 else { continue }
            seen.insert(recent.id)
            scored.append((AutocompleteResult(id: recent.id, type: .place, title: recent.title, description: recent.subtitle,
                                              icon: recent.icon ?? "MapPin", iconPack: recent.iconPack?.rawValue ?? "lucide",
                                              iconCategory: recent.category, lat: recent.lat, lng: recent.lng), score))
        }
        let distance = { (r: AutocompleteResult) -> Double in
            guard let center, let lat = r.lat, let lng = r.lng else { return .infinity }
            return GeoLine.haversineMeters(center.lat, center.lng, lat, lng)
        }
        return scored
            .sorted { $0.score != $1.score ? $0.score > $1.score : distance($0.result) < distance($1.result) }
            .prefix(limit).map(\.result)
    }

    private static func matchScore(_ tokens: [String], name: String, address: String?) -> Double {
        let nameWords = Tokenize.words(name)
        if nameWords.joined(separator: " ").hasPrefix(tokens.joined(separator: " ")) { return 3 }
        if Tokenize.everyTokenPrefixes(tokens, nameWords) { return 2 }
        if let address, Tokenize.everyTokenPrefixes(tokens, nameWords + Tokenize.words(address)) { return 1 }
        return 0
    }

    /// A place built from local data alone, its detail fields empty.
    static func place(id: String, name: String, at point: Coordinates, address: String? = nil, placeType: String? = nil,
                      icon: String? = nil, iconPack: String? = nil, externalIds: [String: String]? = nil) -> Place {
        var place = Place(id: id)
        place.externalIds = externalIds ?? [:]
        place.name = AttributedValue(value: name, sourceId: "local")
        place.placeType = AttributedValue(value: placeType ?? "Place", sourceId: "local")
        place.icon = PlaceIcon(category: "default", icon: icon ?? "MapPin", iconPack: iconPack ?? "lucide")
        place.geometry = AttributedValue(value: PlaceGeometry(type: .point, center: point), sourceId: "local")
        if let address { place.address = AttributedValue(value: Address(formatted: address), sourceId: "local") }
        return place
    }

    /// `localResultAsPlace`: the page-ready place for a local result.
    static func place(_ result: AutocompleteResult) -> Place? {
        guard let lat = result.lat, let lng = result.lng else { return nil }
        return place(id: result.id, name: result.title, at: Coordinates(lat: lat, lng: lng),
                     address: result.type == .bookmark ? result.description : nil,
                     placeType: result.id.hasPrefix("coords/") ? result.description : nil, icon: result.icon, iconPack: result.iconPack,
                     externalIds: externalIds(placeId: result.id))
    }

    /// `placeIdExternalIds`: "osm/node/1" → ["osm": "node/1"], so a local place still matches its bookmark.
    static func externalIds(placeId: String) -> [String: String] {
        guard let slash = placeId.firstIndex(of: "/"), slash != placeId.startIndex else { return [:] }
        return [String(placeId[..<slash]): String(placeId[placeId.index(after: slash)...])]
    }
}
