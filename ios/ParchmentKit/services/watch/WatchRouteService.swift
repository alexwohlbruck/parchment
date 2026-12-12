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
    /// The line to draw on the watch's map, thinned.
    public var path: [Coordinates]
    /// The whole trip as the planner sent it, for guiding on the watch (31k).
    public var trip: TripOption?

    public init(plan: LeavePlan, steps: [Step], path: [Coordinates] = [], trip: TripOption? = nil) {
        self.plan = plan
        self.steps = steps
        self.path = path
        self.trip = trip
    }

    /// The first leg guidance can follow.
    public var guidedSegments: [TimelineSegment] {
        guard let trip, let leg = LegNavigation.nextNavigableLeg(trip, after: -1) else { return [] }
        return LegNavigation.segments(trip, legIndex: leg)
    }
}

public enum WatchRouteService {
    /// Nil when the planner found no way there in that mode.
    public static func route(from origin: Coordinates, to destination: WatchDestination, mode: String, api: ApiClient) async throws -> WatchRoute? {
        let body = LeavePlanService.body(from: origin, to: destination.coordinates, named: destination.name, mode: mode)
        let data: JSONValue = try await api.post("/directions/", body: body, timeout: 25)
        guard let response = data.decode(LeavePlan.Response.self), let index = fastest(response) else { return nil }
        let fastest = response.trips[index]
        let single = LeavePlan.Response(trips: [fastest])
        guard let plan = await LeavePlanService.lettered(single, mode: mode, api: api).first else { return nil }
        let trip = data["trips"]?.arrayValue?[index].objectValue.map { TripResponse.mapCandidate($0, index: index) }
        return WatchRoute(plan: plan, steps: steps(fastest.trip), path: path(fastest.trip), trip: trip)
    }

    /// The index of the trip that arrives first.
    static func fastest(_ response: LeavePlan.Response) -> Int? {
        let arrivals = response.trips.map { ISODate.parse($0.trip.latestEndTime) ?? .distantFuture }
        return arrivals.indices.min { arrivals[$0] < arrivals[$1] }
    }

    static func steps(_ trip: LeavePlan.Response.Trip) -> [WatchRoute.Step] {
        leaves(trip).flatMap { $0.instructions ?? [] }.enumerated().map { index, instruction in
            WatchRoute.Step(id: index, maneuver: ManeuverKind(type: instruction.type, modifier: instruction.modifier).rawValue,
                            text: instruction.text, distance: instruction.distance)
        }
    }

    /// Every leg's geometry joined, thinned for drawing.
    static func path(_ trip: LeavePlan.Response.Trip) -> [Coordinates] {
        RouteThinning.thin(leaves(trip).flatMap { $0.geometry ?? [] })
    }

    private static func leaves(_ trip: LeavePlan.Response.Trip) -> [LeavePlan.Response.Segment] {
        trip.segments.flatMap { $0.details?.multimodalSegments?.isEmpty == false ? $0.details!.multimodalSegments! : [$0] }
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
