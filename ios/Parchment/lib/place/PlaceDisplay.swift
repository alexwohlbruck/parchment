import Foundation
import ParchmentKit

/// The shape every place row draws from, as `services/place/place-display.ts`. Nil means "don't draw this line".
nonisolated struct PlaceDisplay: Equatable {
    enum OpenState: Equatable {
        case open, closed
    }

    var id: String?
    var title: String
    var icon: String
    var iconPack: IconPack
    /// The palette category the icon is coloured by.
    var category: String
    var imageURL: URL?
    var placeType: String?
    var address: String?
    var summary: String?
    var phone: String?
    /// 0–5, scaled from the stored 0–1.
    var rating: Double?
    var reviewCount: Double?
    var openState: OpenState?
    var hoursText: String?

    /// Types that say nothing as a subtitle: geometry fallbacks and the catch-all.
    private static let uninformativeTypes: Set = ["place", "poi", "Point", "LineString", "Polygon", "MultiPolygon", "Line", "Area"]

    /// `placeToDisplay`.
    init(_ place: Place, now: Date = .now, locale: Locale = .current) {
        let title = Self.name(place)
        let address = PlaceDetails.formatAddress(place.address?.value)
        id = place.id
        self.title = title
        icon = place.icon?.icon.nilIfEmpty ?? "MapPin"
        iconPack = place.icon?.iconPack == "maki" ? .maki : .lucide
        category = place.icon?.category ?? "default"
        if place.name?.value.isEmpty == false, let type = place.placeType?.value, !type.isEmpty,
           !Self.uninformativeTypes.contains(type) {
            placeType = type.capitalizedFirst
        }
        self.address = address.isEmpty || address == title ? nil : address
        summary = Self.summary(place, type: placeType)
        phone = place.contactInfo?.phone?.value
        if let rating = place.ratings?.rating.value, rating != 0 { self.rating = rating * 5 }
        reviewCount = place.ratings?.reviewCount?.value
        if let status = PlaceHours.resolve(place.openingHours?.value, timezone: place.timezone, now: now) {
            openState = status.isOpen ? .open : .closed
            hoursText = PlaceHours.describe(status, locale: locale).line
        }
    }

    /// The server's summary without the parts that name the category again: its type, or the cuisine it leads with
    /// for food places ("Coffee Shop" under "Coffeehouse"). The type line is the row's one category, as in the header.
    static func summary(_ place: Place, type: String?) -> String? {
        let cuisine = place.tags?["cuisine"]?.split(separator: ";").first.map {
            $0.trimmingCharacters(in: .whitespaces).replacing(/[-_]/, with: " ").capitalized
        }
        let repeats = Set([type, cuisine].compactMap { $0?.lowercased() })
        let parts = (place.summary ?? "").components(separatedBy: " · ").filter { !$0.isEmpty && !repeats.contains($0.lowercased()) }
        return parts.isEmpty ? nil : parts.joined(separator: " · ")
    }

    /// `getSearchResultName`: the name, else the type, else the address.
    static func name(_ place: Place) -> String {
        if let name = place.name?.value, !name.isEmpty { return name }
        if let type = place.placeType?.value, !type.isEmpty, !uninformativeTypes.contains(type) { return type.capitalizedFirst }
        return PlaceDetails.formatAddress(place.address?.value)
    }
}
