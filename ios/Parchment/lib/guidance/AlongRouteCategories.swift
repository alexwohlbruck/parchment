import Foundation
import ParchmentKit

/// The categories offered for searching ahead (`GET /search/along-route/categories`), in display order for each
/// way of travelling. Each is a regular search category, a preset or a group such as `group/food`.
nonisolated struct AlongRouteCategories: Decodable, Sendable, Equatable {
    var driving: [AlongRouteCategory]
    var cycling: [AlongRouteCategory]
    var walking: [AlongRouteCategory]

    func categories(for mode: String) -> [AlongRouteCategory] {
        switch TravelMode.canonical(mode) {
        case "cycling": cycling
        case "walking": walking
        default: driving
        }
    }
}

/// One option, with the server's short chip label (`shortName`) beside its regular search name.
nonisolated struct AlongRouteCategory: Decodable, Sendable, Equatable {
    var id: String
    var name: String
    var shortName: String
    var iconName: String?
    var iconPack: String?
    var iconCategory: String?
}
