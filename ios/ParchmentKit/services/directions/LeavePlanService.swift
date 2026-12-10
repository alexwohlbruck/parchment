import Foundation

/// Plans from here to a destination in one mode, for Leave by: the planner's request cut to what a widget knows, its
/// lines lettered as the stop page letters them.
public enum LeavePlanService {
    private nonisolated struct Body: Encodable {
        struct Stop: Encodable {
            var location: Coordinates
            var type: String
            var label: String
        }

        var waypoints: [Stop]
        var selectedMode: String
        var excludedModes: [String] = []
        var availableVehicles: [String] = []
        var routingPreferences: [String: String] = [:]
        var requestId = UUID().uuidString
    }

    public static func plans(from origin: Coordinates, to destination: LeaveByDestination, mode: String, api: ApiClient) async throws -> [LeavePlan] {
        let body = Body(waypoints: [.init(location: origin, type: "origin", label: ""),
                                    .init(location: destination.coordinates, type: "destination", label: destination.name)],
                        selectedMode: mode)
        let response: LeavePlan.Response = try await api.post("/directions/", body: body, timeout: 25)
        var boarding: [Coordinates] = []
        _ = LeavePlan.plans(response, requested: mode) { _, _, at in
            if let at { boarding.append(at) }
            return LineBullet(label: "")
        }
        let index = boarding.isEmpty ? BulletIndex() : await BulletIndexService.load(at: boarding, api: api)
        return LeavePlan.plans(response, requested: mode) { routeId, line, at in
            index.bullet(routeId: routeId.map(PortolanBullets.localId) ?? "", shortName: line.shortName, longName: line.longName,
                         color: line.color, textColor: line.textColor, type: RouteType.Value(planner: line.type), at: at)
        }
    }
}
