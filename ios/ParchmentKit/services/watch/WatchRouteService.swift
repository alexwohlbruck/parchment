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
    /// The whole trip as the planner sent it, for guiding on the watch (31k).
    public var trip: TripOption?
    /// The road it spends longest on, for telling choices apart (31o).
    public var via: String?
    /// Heights along a walk or ride (31n).
    public var profile: RouteElevation?

    public init(plan: LeavePlan, steps: [Step], trip: TripOption? = nil, via: String? = nil, profile: RouteElevation? = nil) {
        self.plan = plan
        self.steps = steps
        self.trip = trip
        self.via = via
        self.profile = profile
    }

    /// The trip's kind when it isn't plainly the mode asked for: *Park and ride* under transit, *Bike share* under cycling.
    public func typeLabel(mode: String) -> String? {
        guard let trip else { return nil }
        let type = TripType.of(trip.segments.map(\.typeSegment))
        let plain: Set<String> = switch TravelMode.canonical(mode) {
        case "transit": ["transit", "transitWalking"]
        case "cycling": ["cycling"]
        case "driving": ["driving"]
        default: ["walking"]
        }
        return plain.contains(type.key) ? nil : t(type.labelKey)
    }

    /// The first leg guidance can follow.
    public var guidedSegments: [TimelineSegment] {
        guard let trip, let leg = LegNavigation.nextNavigableLeg(trip, after: -1) else { return [] }
        return LegNavigation.segments(trip, legIndex: leg)
    }
}

public enum WatchRouteService {
    /// The route overview lists at most this many choices (31o), as Apple's and the car's previews do.
    public static let maxChoices = 3

    /// The trips that travel in `mode`, first to arrive first, up to `maxChoices`. Empty when the planner found none.
    public static func routes(from origin: Coordinates, to destination: WatchDestination, mode: String, api: ApiClient) async throws -> [WatchRoute] {
        var body = LeavePlanService.body(from: origin, to: destination.coordinates, named: destination.name, mode: mode)
        if RouteElevation.isShown(for: mode) { body.elevation = true }
        let data: JSONValue = try await api.post("/directions/", body: body, timeout: 25)
        guard let response = data.decode(LeavePlan.Response.self) else { return [] }
        let options = (data["trips"]?.arrayValue ?? []).enumerated().map { index, trip in
            trip.objectValue.map { TripResponse.mapCandidate($0, index: index) }
        }
        let chosen = choices(response, options: options, mode: mode)
        guard !chosen.isEmpty else { return [] }
        let picked = LeavePlan.Response(trips: chosen.map { response.trips[$0] })
        let plans = await LeavePlanService.letteredEach(picked, mode: mode, api: api)
        return zip(chosen, plans).compactMap { index, plan in
            guard let plan else { return nil }
            let trip = response.trips[index].trip
            let option = options.indices.contains(index) ? options[index] : nil
            let via = option.flatMap { RouteVia.street($0, mode: TravelMode.canonical(mode)) }
            let profile = RouteElevation.from(data["trips"]?.arrayValue.flatMap { $0.indices.contains(index) ? $0[index] : nil })
            return WatchRoute(plan: plan, steps: steps(trip), trip: option, via: via, profile: profile)
        }
    }

    /// Indices of the trips to offer: those with a segment in `mode` (else all of them), first to arrive first.
    static func choices(_ response: LeavePlan.Response, options: [TripOption?], mode: String) -> [Int] {
        let wanted = TravelMode.canonical(mode)
        let all = Array(response.trips.indices)
        let travelling = all.filter { index in
            options.indices.contains(index) && options[index]?.segments.contains { TravelMode.canonical($0.mode) == wanted } == true
        }
        let arrivals = response.trips.map { ISODate.parse($0.trip.latestEndTime) ?? .distantFuture }
        return Array((travelling.isEmpty ? all : travelling).stableSorted { arrivals[$0] < arrivals[$1] }.prefix(maxChoices))
    }

    static func steps(_ trip: LeavePlan.Response.Trip) -> [WatchRoute.Step] {
        leaves(trip).flatMap { $0.instructions ?? [] }.enumerated().map { index, instruction in
            WatchRoute.Step(id: index, maneuver: ManeuverKind(type: instruction.type, modifier: instruction.modifier).rawValue,
                            text: instruction.text, distance: instruction.distance)
        }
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
