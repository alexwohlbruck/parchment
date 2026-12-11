import Observation

/// The related groups an open place has loaded, so See all can push one in full without loading it again.
@Observable
final class RelatedPlacesStore {
    static let shared = RelatedPlacesStore()

    struct Group: Equatable {
        var data: RelatedPlacesData
        var params: [String: String]
        var heading: String
    }

    private var groups: [String: Group] = [:]

    func set(_ group: Group, place: AppRoute, tab: String) {
        if groups[Self.key(place, tab)] != group { groups[Self.key(place, tab)] = group }
    }

    func group(place: AppRoute, tab: String) -> Group? {
        groups[Self.key(place, tab)]
    }

    private static func key(_ place: AppRoute, _ tab: String) -> String {
        RouteParser.path(for: place.with(PlaceQuery())) + "#" + tab
    }
}
