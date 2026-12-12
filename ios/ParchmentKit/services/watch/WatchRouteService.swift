import Foundation

/// The route overview's plan (31b): the fastest trip in one mode, with its rides and its turn list.
public nonisolated struct WatchRoute: Equatable, Sendable {
    public struct Step: Codable, Hashable, Sendable, Identifiable {
        public var id: Int
        /// `ManeuverKind`'s raw value.
        public var maneuver: String
        public var text: String
        /// Metres to the next step.
        public var distance: Double

        public init(id: Int, maneuver: String, text: String, distance: Double) {
            self.id = id
            self.maneuver = maneuver
            self.text = text
            self.distance = distance
        }
    }

    public var plan: LeavePlan
    public var steps: [Step]
    /// The route's line, for the phone to draw its map.
    public var line: [Coordinates]

    public init(plan: LeavePlan, steps: [Step], line: [Coordinates] = []) {
        self.plan = plan
        self.steps = steps
        self.line = line
    }
}

public enum WatchRouteService {
    /// Nil when the planner found no way there in that mode.
    public static func route(from origin: Coordinates, to destination: WatchDestination, mode: String, api: ApiClient) async throws -> WatchRoute? {
        let body = LeavePlanService.body(from: origin, to: destination.coordinates, named: destination.name, mode: mode)
        let response: LeavePlan.Response = try await api.post("/directions/", body: body, timeout: 25)
        guard let fastest = fastest(response) else { return nil }
        let single = LeavePlan.Response(trips: [fastest])
        guard let plan = await LeavePlanService.lettered(single, mode: mode, api: api).first else { return nil }
        return WatchRoute(plan: plan, steps: steps(fastest.trip), line: fastest.trip.segments.flatMap { $0.geometry ?? [] })
    }

    /// The trip that arrives first.
    static func fastest(_ response: LeavePlan.Response) -> LeavePlan.Response.Candidate? {
        response.trips.min { (ISODate.parse($0.trip.latestEndTime) ?? .distantFuture) < (ISODate.parse($1.trip.latestEndTime) ?? .distantFuture) }
    }

    static func steps(_ trip: LeavePlan.Response.Trip) -> [WatchRoute.Step] {
        let parts = trip.segments.flatMap { $0.details?.multimodalSegments?.isEmpty == false ? $0.details!.multimodalSegments! : [$0] }
        return parts.flatMap { $0.instructions ?? [] }.enumerated().map { index, instruction in
            WatchRoute.Step(id: index, maneuver: ManeuverKind(type: instruction.type, modifier: instruction.modifier).rawValue,
                            text: instruction.text, distance: instruction.distance)
        }
    }
}

/// Travel times for the place rows (`POST /directions/estimates`): rough door-to-door seconds in one mode.
public enum WatchEstimatesService {
    private struct Body: Encodable {
        var waypoints: [Coordinates]
        var modes: [String]
    }

    private struct Response: Decodable {
        var estimates: [String: Double?]
    }

    public static func seconds(from origin: Coordinates, to destination: Coordinates, mode: String, api: ApiClient) async throws -> TimeInterval? {
        let response: Response = try await api.post("/directions/estimates", body: Body(waypoints: [origin, destination], modes: [mode]), timeout: 10)
        return response.estimates[mode] ?? nil
    }
}
