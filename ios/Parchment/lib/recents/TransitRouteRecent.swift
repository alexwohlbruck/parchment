import Foundation
import ParchmentKit

/// `transit-route-recent.ts`: a transit line as a recent place. Its id is the search hit's
/// `transit-route/<feedId>:<routeId>`, so it dedupes with that hit and routes back to the line.
nonisolated enum TransitRouteRecent {
    private static let modeIcons = ["bus": "Bus", "ferry": "Ship"]

    static func entry(_ route: TransitRouteDetail, at: Date = .now) -> RecentPlaceEntry {
        let shortName = route.routeShortName?.trimmingCharacters(in: .whitespaces).nilIfEmpty
        var fields: [String: JSONValue] = [
            "id": .string("transit-route/\(route.feedId):\(route.routeId)"),
            "title": .string(route.routeLongName?.trimmingCharacters(in: .whitespaces).nilIfEmpty ?? shortName ?? route.routeId),
            "icon": .string(modeIcons[RouteType.key(RouteType.Value(gtfs: route.routeType))] ?? "TrainFront"),
            "at": .number((at.timeIntervalSince1970 * 1000).rounded()),
        ]
        if let agency = route.agencyName?.nilIfEmpty { fields["subtitle"] = .string(agency) }
        if let shortName {
            fields["bullet"] = .object([
                "label": .string(shortName),
                "color": route.routeColor.map(JSONValue.string) ?? .null,
                "textColor": route.routeTextColor.map(JSONValue.string) ?? .null,
            ])
        }
        return RecentPlaceEntry(fields)
    }
}
