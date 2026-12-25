import Foundation

/// Plans from here to a destination in one mode, for Leave by: the planner's request cut to what a widget knows, its
/// lines lettered as the stop page letters them.
public enum LeavePlanService {
    nonisolated struct Body: Encodable {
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
        /// Asks for `elevationProfile` on each trip (31n).
        var elevation: Bool?
    }

    public static func plans(from origin: Coordinates, to destination: LeaveByDestination, mode: String, api: ApiClient) async throws -> [LeavePlan] {
        let body = body(from: origin, to: destination.coordinates, named: destination.name, mode: mode)
        let response: LeavePlan.Response = try await api.post("/directions/", body: body, timeout: 25)
        return await lettered(response, mode: mode, api: api)
    }

    static func body(from origin: Coordinates, to destination: Coordinates, named name: String, mode: String) -> Body {
        Body(waypoints: [.init(location: origin, type: "origin", label: ""), .init(location: destination, type: "destination", label: name)],
             selectedMode: mode)
    }

    /// The response's plans with their lines lettered as the stop page letters them.
    static func lettered(_ response: LeavePlan.Response, mode: String, api: ApiClient) async -> [LeavePlan] {
        let index = await bulletIndex(response, mode: mode, api: api)
        return LeavePlan.plans(response, requested: mode, bullet: bullet(index))
    }

    /// Each trip's own plan, in the response's order, lettered with one index load.
    static func letteredEach(_ response: LeavePlan.Response, mode: String, api: ApiClient) async -> [LeavePlan?] {
        let index = await bulletIndex(response, mode: mode, api: api)
        return response.trips.map { LeavePlan.plans(LeavePlan.Response(trips: [$0]), requested: mode, bullet: bullet(index)).first }
    }

    private static func bulletIndex(_ response: LeavePlan.Response, mode: String, api: ApiClient) async -> BulletIndex {
        var boarding: [Coordinates] = []
        _ = LeavePlan.plans(response, requested: mode) { _, _, at in
            if let at { boarding.append(at) }
            return LineBullet(label: "")
        }
        return boarding.isEmpty ? BulletIndex() : await BulletIndexService.load(at: boarding, api: api)
    }

    private static func bullet(_ index: BulletIndex) -> (String?, LeavePlan.Response.Line, Coordinates?) -> LineBullet {
        { routeId, line, at in
            index.bullet(routeId: routeId.map(PortolanBullets.localId) ?? "", shortName: line.shortName, longName: line.longName,
                         color: line.color, textColor: line.textColor, type: RouteType.Value(planner: line.type), at: at)
        }
    }
}
