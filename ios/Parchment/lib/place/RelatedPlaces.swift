import ParchmentKit

/// Port of `web/src/lib/place/related-places.ts`, and the row route for a related place.
enum RelatedPlaces {
    /// Enough of a place to draw a related parent as a row.
    static func place(_ parent: RelatedParent) -> Place {
        var place = Place(id: parent.id)
        place.name = parent.name.map { AttributedValue(value: $0, sourceId: "") }
        place.placeType = parent.placeType.map { AttributedValue(value: $0, sourceId: "") }
        place.icon = parent.icon
        return place
    }

    /// Track presets that each draw one line through a station, where OSM maps a track per direction or section.
    private static let linePresets: Set<String> = [
        "railway/light_rail", "railway/subway", "railway/rail", "railway/tram", "railway/monorail", "railway/narrow_gauge",
        "railway/funicular",
    ]

    /// A station's children with one row per line: tracks sharing a line's name and preset collapse into the first.
    static func children(_ places: [Place]) -> [Place] {
        var seen: Set<String> = []
        return places.filter { place in
            guard let preset = place.icon?.presetId, linePresets.contains(preset),
                  let name = place.name?.value.nilIfEmpty else { return true }
            return seen.insert("\(preset)|\(name)").inserted
        }
    }

    /// `getPlaceRoute`, reading a bare `node|way|relation/<n>` id, which the Overpass fallback returns, as OSM.
    static func route(_ placeId: String) -> AppRoute {
        if let match = placeId.wholeMatch(of: /(node|way|relation)\/(\d+)/) {
            return .place(type: String(match.1), id: String(match.2))
        }
        return PlaceRoute.route(for: placeId)
    }
}
