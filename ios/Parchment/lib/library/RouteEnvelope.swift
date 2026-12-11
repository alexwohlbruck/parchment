import Foundation
import ParchmentKit

/// The web's `route-envelope.ts` (`hydrateRoute`) and the routes persistence rule (13a).
nonisolated enum RouteEnvelope {
    /// Opens the metadata envelope (always present) and, for a private route, the body envelope. Either failing
    /// leaves its fields empty; a name still missing falls back to `body.name`.
    static func hydrate(_ route: SavedRoute, seed: Data?, userId: String) -> SavedRoute {
        var route = route
        route.metadata = CollectionMetadata()
        route.openedBody = nil
        if let seed {
            if let envelope = route.metadataEncrypted,
               let json = try? LibraryCrypto.openRecord(.routeMetadata, envelope: envelope, seed: seed, userId: userId, id: route.id) {
                route.metadata = CollectionMetadata(json: json)
            }
            if route.isPrivate, let envelope = route.bodyEncrypted,
               let json = try? LibraryCrypto.openRecord(.routeBody, envelope: envelope, seed: seed, userId: userId, id: route.id) {
                route.openedBody = json.objectValue
            }
        }
        if route.metadata.name?.nilIfEmpty == nil, let name = route.body?["name"]?.stringValue?.nilIfEmpty {
            route.metadata.name = name
        }
        return route
    }

    /// The route as it may be written to disk: envelopes and plain columns only.
    static func persistable(_ route: SavedRoute) -> SavedRoute {
        var route = route
        route.metadata = CollectionMetadata()
        route.openedBody = nil
        return route
    }

    static func body(_ route: SavedRoute) -> RouteBody? { route.body.map(RouteBody.init(json:)) }

    /// The row's distance, else the body's.
    static func distance(_ route: SavedRoute) -> Double? { route.distance ?? body(route)?.stats?.distance }

    /// `body.stats` when present, else the row's columns (`RouteDetail.vue`'s `stats`).
    static func stats(_ route: SavedRoute) -> RouteBody.Stats {
        body(route)?.stats ?? RouteBody.Stats(distance: route.distance ?? 0, duration: route.duration ?? 0,
                                               elevationGain: route.elevationGain, elevationLoss: route.elevationLoss)
    }

    static func title(_ route: SavedRoute) -> String {
        route.name?.nilIfEmpty ?? String(localized: "library.entities.routes.untitled")
    }

    /// Name, last modified, or the route's length (`RouteList`'s `distance` comparator), stably.
    static func sorted(_ routes: [SavedRoute], by sort: LibrarySort.State) -> [SavedRoute] {
        guard sort.by == .distance else {
            return LibrarySort.sorted(routes, by: sort) { ($0.name, $0.createdAt, $0.updatedAt) }
        }
        return routes.enumerated().sorted { lhs, rhs in
            let a = distance(lhs.element) ?? 0, b = distance(rhs.element) ?? 0
            if a == b { return lhs.offset < rhs.offset }
            return sort.order == .ascending ? a < b : a > b
        }.map(\.element)
    }
}
