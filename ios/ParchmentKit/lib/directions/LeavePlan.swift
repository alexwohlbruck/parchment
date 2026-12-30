import Foundation

/// One way to get somewhere from the planner, cut to what a widget shows: when to leave, when it arrives, and each
/// ride's line and where it boards.
public nonisolated struct LeavePlan: Codable, Hashable, Sendable {
    public struct Ride: Codable, Hashable, Sendable {
        public var bullet: LineBullet
        public var departs: Date
        /// The stop it boards at.
        public var from: String?

        public init(bullet: LineBullet, departs: Date, from: String? = nil) {
            self.bullet = bullet
            self.departs = departs
            self.from = from
        }
    }

    public var leave: Date
    public var arrive: Date
    /// The first mode that isn't a walk.
    public var mode: String
    public var rides: [Ride]

    public init(leave: Date, arrive: Date, mode: String, rides: [Ride] = []) {
        self.leave = leave
        self.arrive = arrive
        self.mode = mode
        self.rides = rides
    }

    public var duration: TimeInterval { arrive.timeIntervalSince(leave) }

    /// The planner's answer as plans, soonest departure first, one per departure time; rides lettered by `bullet`.
    public static func plans(_ response: Response, requested mode: String,
                             bullet: (_ routeId: String?, _ line: Response.Line, _ at: Coordinates?) -> LineBullet) -> [LeavePlan] {
        var seen = Set<Date>()
        return response.trips.compactMap { candidate -> LeavePlan? in
            let trip = candidate.trip
            guard let leave = ISODate.parse(trip.earliestStartTime), let arrive = ISODate.parse(trip.latestEndTime) else { return nil }
            let parts = trip.segments.flatMap { $0.details?.multimodalSegments?.isEmpty == false ? $0.details!.multimodalSegments! : [$0] }
            let moving = parts.compactMap(\.mode).first { $0 != "walking" } ?? parts.first?.mode ?? mode
            let rides = parts.compactMap { part -> Ride? in
                guard let details = part.details?.transitDetails, let start = part.startTime.flatMap(ISODate.parse) else { return nil }
                let route = details.route
                let line = Response.Line(shortName: details.shortName?.nilIfEmpty ?? route?.shortName, longName: route?.longName,
                                         color: details.color?.nilIfEmpty ?? route?.color, textColor: details.textColor?.nilIfEmpty ?? route?.textColor,
                                         type: route?.type)
                let at = details.departureStop?.location.map { Coordinates(lat: $0.lat, lng: $0.lng) }
                return Ride(bullet: bullet(route?.id, line, at), departs: start, from: details.departureStop?.name)
            }
            return LeavePlan(leave: leave, arrive: arrive, mode: moving, rides: rides)
        }
        .stableSorted(by: { $0.leave < $1.leave })
        .filter { seen.insert($0.leave).inserted }
    }

    public struct Response: Decodable {
        public struct Line: Sendable {
            public var shortName: String?
            public var longName: String?
            public var color: String?
            public var textColor: String?
            /// The planner's mode name for the route ("subway").
            public var type: String?
        }

        struct Candidate: Decodable { var trip: Trip }
        struct Trip: Decodable {
            var earliestStartTime: String
            var latestEndTime: String
            var segments: [Segment]
        }
        struct Segment: Decodable {
            var mode: String?
            var startTime: String?
            var details: Details?
            var instructions: [Instruction]?
            var geometry: [Coordinates]?

            init(from decoder: Decoder) throws {
                let c = try decoder.container(keyedBy: CodingKeys.self)
                mode = try c.decodeIfPresent(String.self, forKey: .mode)
                startTime = try c.decodeIfPresent(String.self, forKey: .startTime)
                details = try c.decodeIfPresent(Details.self, forKey: .details)
                instructions = try c.decodeIfPresent([Instruction].self, forKey: .instructions)
                geometry = try? c.decodeIfPresent([Coordinates].self, forKey: .geometry)
            }

            private enum CodingKeys: String, CodingKey { case mode, startTime, details, instructions, geometry }
        }
        struct Instruction: Decodable {
            var type: String
            var text: String
            var distance: Double
            var modifier: String?
        }
        struct Details: Decodable {
            var transitDetails: TransitDetails?
            var multimodalSegments: [Segment]?
        }
        struct TransitDetails: Decodable {
            struct Route: Decodable {
                var id: String?
                var shortName: String?
                var longName: String?
                var color: String?
                var textColor: String?
                var type: String?
            }
            struct Stop: Decodable {
                struct Location: Decodable { var lat: Double; var lng: Double }
                var name: String?
                var location: Location?
            }
            var shortName: String?
            var color: String?
            var textColor: String?
            var route: Route?
            var departureStop: Stop?
        }

        var trips: [Candidate]
    }
}
