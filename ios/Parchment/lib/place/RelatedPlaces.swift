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

    /// `getPlaceRoute`, reading a bare `node|way|relation/<n>` id, which the Overpass fallback returns, as OSM.
    static func route(_ placeId: String) -> AppRoute {
        if let match = placeId.wholeMatch(of: /(node|way|relation)\/(\d+)/) {
            return .place(type: String(match.1), id: String(match.2))
        }
        return PlaceRoute.route(for: placeId)
    }
}
