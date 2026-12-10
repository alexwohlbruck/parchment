import Foundation
import ParchmentKit

/// Port of `web/src/lib/offline/search/package-place.ts`: a saved area's row as a search result and as a place page.
nonisolated enum PackagePlaceMapping {
    static let sourceId = "offline"

    private static func isOsm(_ id: String) -> Bool {
        id.hasPrefix("node/") || id.hasPrefix("way/") || id.hasPrefix("relation/")
    }

    /// `osm/node/1`, or `stop/<feed>/<stop>` for a stop.
    static func placeId(_ place: PackagePlace) -> String { isOsm(place.id) ? "osm/\(place.id)" : place.id }

    /// The saved row id a place id refers to, or nil when no package can hold it.
    static func rowId(placeId: String) -> String? {
        if placeId.hasPrefix("osm/") { return String(placeId.dropFirst(4)) }
        return placeId.hasPrefix("stop/") ? placeId : nil
    }

    private static let transitCategory = try! NSRegularExpression(
        pattern: #"^(public_transport/(station|stop_position|platform)|railway/(station|halt|tram_stop|subway_entrance)|highway/bus_stop|amenity/ferry_terminal)"#)

    static func isTransit(_ place: PackagePlace) -> Bool {
        if place.transit != nil { return true }
        guard let category = place.category else { return false }
        return transitCategory.firstMatch(in: category, range: NSRange(category.startIndex..., in: category)) != nil
    }

    static func address(_ place: PackagePlace) -> String? {
        guard let a = place.address else { return nil }
        let street = [a.housenumber, a.street].compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: " ")
        let region = [a.state, a.postcode].compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: " ")
        let joined = [street, a.city ?? "", region].filter { !$0.isEmpty }.joined(separator: ", ")
        return joined.isEmpty ? nil : joined
    }

    private static func routeNames(_ place: PackagePlace) -> String? {
        let names = place.transit?.routes.map(\.shortName).filter { !$0.isEmpty }.joined(separator: " · ") ?? ""
        return names.isEmpty ? nil : names
    }

    static func result(_ place: PackagePlace) -> AutocompleteResult {
        AutocompleteResult(id: placeId(place), type: .place, title: place.name,
                           description: routeNames(place) ?? address(place) ?? place.placeType,
                           icon: place.icon ?? (place.transit != nil ? "TrainFront" : "MapPin"),
                           iconPack: place.icon != nil ? (place.iconPack ?? "lucide") : "lucide", lat: place.lat, lng: place.lng)
    }

    /// A place page from the saved row, with a departures board for anything riders board at.
    static func place(_ row: PackagePlace) -> Place {
        var place = LocalSearch.place(id: placeId(row), name: row.name, at: Coordinates(lat: row.lat, lng: row.lng), address: address(row),
                                      placeType: row.placeType ?? routeNames(row), icon: row.icon, iconPack: row.iconPack,
                                      externalIds: isOsm(row.id) ? ["osm": row.id] : [:])
        var contact = ContactInfo()
        if let phone = row.phone { contact.phone = AttributedValue(value: phone, sourceId: sourceId) }
        if let website = row.website { contact.website = AttributedValue(value: website, sourceId: sourceId) }
        if contact.phone != nil || contact.website != nil { place.contactInfo = contact }
        if let hours = row.hours {
            place.openingHours = AttributedValue(value: OpeningHours(regularHours: [], isOpen24_7: hours.trimmingCharacters(in: .whitespaces) == "24/7",
                                                                     isPermanentlyClosed: false, isTemporarilyClosed: false, rawText: hours),
                                                 sourceId: sourceId)
        }
        if isTransit(row) {
            var params: [String: JSONValue] = ["lat": .number(row.lat), "lng": .number(row.lng), "name": .string(row.name)]
            if let transit = row.transit {
                params["feedId"] = .string(transit.feedId)
                params["stopId"] = .string(transit.stopId)
            }
            place.widgets = [WidgetDescriptor(type: WidgetType.transit.rawValue, dataType: .async, title: row.name, estimatedHeight: 200, params: params)]
        }
        return place
    }
}
