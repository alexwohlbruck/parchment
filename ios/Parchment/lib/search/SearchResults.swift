import ParchmentKit

/// Port of `web/src/lib/search/search-result.ts`.
enum SearchResults {
    nonisolated static let currentLocationId = "current-location"

    /// `createSearchResultsRoute`; empty values are left out.
    static func route(query: String? = nil, categoryId: String? = nil, categoryName: String? = nil,
                      categoryIconCategory: String? = nil, overpassQuery: String? = nil) -> AppRoute {
        .searchResults(SearchQuery(
            query: query?.nilIfEmpty,
            categoryId: categoryId?.nilIfEmpty,
            categoryName: categoryName?.nilIfEmpty,
            categoryIconCategory: categoryIconCategory?.nilIfEmpty,
            overpassQuery: overpassQuery?.nilIfEmpty
        ))
    }

    /// `createBrandResultsRoute`: every location of a brand.
    static func brandRoute(brandKey: String, brandName: String? = nil) -> AppRoute {
        .searchResults(SearchQuery(brandKey: brandKey, brandName: brandName?.nilIfEmpty))
    }

    static func iconName(_ place: Place) -> String {
        if place.id == currentLocationId { return "Locate" }
        if let icon = bookmarkIcon(place) { return icon.hasSuffix("Icon") ? String(icon.dropLast(4)) : icon }
        return place.icon?.icon.nilIfEmpty ?? "MapPin"
    }

    static func iconPack(_ place: Place) -> IconPack {
        if place.id == currentLocationId || bookmarkIcon(place) != nil { return .lucide }
        return place.icon?.iconPack == IconPack.maki.rawValue ? .maki : .lucide
    }

    /// The palette category the icon is coloured by.
    static func category(_ place: Place) -> String {
        place.icon?.category.nilIfEmpty ?? "default"
    }

    /// `getSearchResultName`: a bookmark's own name, then current location, then the name, type or address.
    static func name(_ place: Place) -> String {
        if place.placeType?.value == "bookmark", let name = place.bookmark?["name"]?.stringValue { return name }
        if place.id == currentLocationId { return place.name?.value.nilIfEmpty ?? "Current location" }
        return PlaceDisplay.name(place)
    }

    /// `autocompleteResultToPlace`: everything a suggestion knows that a place can hold.
    static func place(from result: AutocompleteResult) -> Place {
        var place = Place(id: result.type == .currentLocation ? currentLocationId : result.id)
        if let lat = result.lat, let lng = result.lng {
            place.geometry = attributed(PlaceGeometry(type: .point, center: Coordinates(lat: lat, lng: lng)))
        }
        if let icon = result.icon?.nilIfEmpty {
            place.icon = PlaceIcon(category: result.iconCategory ?? "default", icon: icon, iconPack: result.iconPack ?? "lucide")
        }
        place.name = attributed(result.title)
        if result.type != .currentLocation, let description = result.description?.nilIfEmpty {
            place.address = attributed(Address(formatted: description))
        }
        let type = switch result.type {
        case .bookmark, .currentLocation, .transitStop, .transitRoute: result.type.rawValue
        default: "place"
        }
        place.placeType = attributed(type)
        if result.type == .bookmark {
            place.bookmark = .object([
                "id": .string(result.id),
                "name": .string(result.title),
                "icon": .string(result.icon?.nilIfEmpty ?? "map-pin"),
                "iconColor": .string("magenta"),
            ])
        }
        return place
    }

    private static func bookmarkIcon(_ place: Place) -> String? {
        guard place.placeType?.value == "bookmark" else { return nil }
        return place.bookmark?["icon"]?.stringValue?.nilIfEmpty
    }

    private static func attributed<Value>(_ value: Value) -> AttributedValue<Value> {
        AttributedValue(value: value, sourceId: "")
    }
}
