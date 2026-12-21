import Foundation

/// The guided route on the phone link (31k's `/parchment/route`): 31c's steps and line, plus the plan's id and each
/// segment's geometry, enough for the other device to guide on it without a request. Points are `[lng, lat]`.
public nonisolated struct WatchGuideRoute: Codable, Equatable, Sendable {
    public struct Step: Codable, Equatable, Sendable {
        public var maneuverIcon: String?
        public var text: String
        public var distanceMeters: Double?

        public init(maneuverIcon: String? = nil, text: String, distanceMeters: Double? = nil) {
            self.maneuverIcon = maneuverIcon
            self.text = text
            self.distanceMeters = distanceMeters
        }
    }

    public struct Segment: Codable, Equatable, Sendable {
        public var mode: String
        public var points: [[Double]]
        public var instructions: [Instruction]
        /// Planned seconds, wait included.
        public var duration: Double?
        /// Planned times, epoch ms, so a ride's countdown and a handoff's "then 4 min" survive the trip changing device.
        public var startTime: Int64?
        public var endTime: Int64?
        public var waitSeconds: Double?
        /// `personal` or `shared`: a share bike is docked, your own is locked.
        public var ownership: String?
        /// Where the segment ends, for a handoff's "to Parkwood Station".
        public var endLabel: String?
        public var line: Line?
        /// A ride's trip id, its stops and their times, as the planner's `transitDetails`.
        public var transit: JSONValue?
        /// A share bike's stations and free docks, as the planner's `sharedMobilityDetails`.
        public var shared: JSONValue?

        public struct Line: Codable, Equatable, Sendable {
            public var name: String?
            public var color: String?
            public var textColor: String?
            public var routeType: String?
            public var headsign: String?
            public var direction: String?

            public init(name: String? = nil, color: String? = nil, textColor: String? = nil, routeType: String? = nil, headsign: String? = nil,
                        direction: String? = nil) {
                self.name = name
                self.color = color
                self.textColor = textColor
                self.routeType = routeType
                self.headsign = headsign
                self.direction = direction
            }
        }

        public init(mode: String, points: [[Double]], instructions: [Instruction] = [], duration: Double? = nil, startTime: Int64? = nil,
                    endTime: Int64? = nil, waitSeconds: Double? = nil, ownership: String? = nil, endLabel: String? = nil, line: Line? = nil,
                    transit: JSONValue? = nil, shared: JSONValue? = nil) {
            self.mode = mode
            self.points = points
            self.instructions = instructions
            self.duration = duration
            self.startTime = startTime
            self.endTime = endTime
            self.waitSeconds = waitSeconds
            self.ownership = ownership
            self.endLabel = endLabel
            self.line = line
            self.transit = transit
            self.shared = shared
        }

        public init(from decoder: Decoder) throws {
            let c = try decoder.container(keyedBy: CodingKeys.self)
            mode = try c.decode(String.self, forKey: .mode)
            points = try c.decode([[Double]].self, forKey: .points)
            instructions = try c.decodeIfPresent([Instruction].self, forKey: .instructions) ?? []
            duration = try c.decodeIfPresent(Double.self, forKey: .duration)
            startTime = try c.decodeIfPresent(Int64.self, forKey: .startTime)
            endTime = try c.decodeIfPresent(Int64.self, forKey: .endTime)
            waitSeconds = try c.decodeIfPresent(Double.self, forKey: .waitSeconds)
            ownership = try c.decodeIfPresent(String.self, forKey: .ownership)
            endLabel = try c.decodeIfPresent(String.self, forKey: .endLabel)
            line = try c.decodeIfPresent(Line.self, forKey: .line)
            transit = try c.decodeIfPresent(JSONValue.self, forKey: .transit)
            shared = try c.decodeIfPresent(JSONValue.self, forKey: .shared)
        }
    }

    public struct Instruction: Codable, Equatable, Sendable {
        public var type: String
        public var modifier: String?
        public var text: String
        public var at: [Double]?
        public var distance: Double
        public var duration: Double
        public var street: String?
        public var exit: Int?

        public init(type: String, modifier: String? = nil, text: String, at: [Double]? = nil, distance: Double = 0, duration: Double = 0,
                    street: String? = nil, exit: Int? = nil) {
            self.type = type
            self.modifier = modifier
            self.text = text
            self.at = at
            self.distance = distance
            self.duration = duration
            self.street = street
            self.exit = exit
        }

        public init(from decoder: Decoder) throws {
            let c = try decoder.container(keyedBy: CodingKeys.self)
            type = try c.decode(String.self, forKey: .type)
            modifier = try c.decodeIfPresent(String.self, forKey: .modifier)
            text = try c.decodeIfPresent(String.self, forKey: .text) ?? ""
            at = try c.decodeIfPresent([Double].self, forKey: .at)
            distance = try c.decodeIfPresent(Double.self, forKey: .distance) ?? 0
            duration = try c.decodeIfPresent(Double.self, forKey: .duration) ?? 0
            street = try c.decodeIfPresent(String.self, forKey: .street)
            exit = try c.decodeIfPresent(Int.self, forKey: .exit)
        }
    }

    public var routeId: String
    public var steps: [Step]
    public var route: [[Double]]
    public var planId: String?
    public var geometry: [Segment]?

    public init(routeId: String, steps: [Step], route: [[Double]] = [], planId: String? = nil, geometry: [Segment]? = nil) {
        self.routeId = routeId
        self.steps = steps
        self.route = route
        self.planId = planId
        self.geometry = geometry
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        routeId = try c.decode(String.self, forKey: .routeId)
        steps = try c.decodeIfPresent([Step].self, forKey: .steps) ?? []
        route = try c.decodeIfPresent([[Double]].self, forKey: .route) ?? []
        planId = try c.decodeIfPresent(String.self, forKey: .planId)
        geometry = try c.decodeIfPresent([Segment].self, forKey: .geometry)
    }
}

/// Where a trip has got to: metres along the guided leg and the step under way.
public nonisolated struct WatchProgress: Codable, Equatable, Sendable {
    public var legIndex: Int
    public var stepIndex: Int
    public var distanceAlong: Double

    public init(legIndex: Int = 0, stepIndex: Int = 0, distanceAlong: Double = 0) {
        self.legIndex = legIndex
        self.stepIndex = stepIndex
        self.distanceAlong = distanceAlong
    }
}

/// The watch's sound while it guides.
public nonisolated enum WatchVoice: String, Codable, CaseIterable, Sendable {
    case all, taps, off
}

/// Which device guides; `none` is End on the phone's banner.
public nonisolated enum GuidanceOwner: String, Codable, Sendable {
    case phone, watch, none
}

/// Guidance moving to the receiver (31k). Accepted is `WatchReply.ok`, refused `.error(.refused)`.
public nonisolated struct WatchHandoff: Codable, Equatable, Sendable {
    public var route: WatchGuideRoute
    public var planId: String?
    public var progress: WatchProgress
    public var muted: Bool
    public var voice: WatchVoice
    /// Epoch milliseconds the trip began.
    public var startedAt: Int64

    public init(route: WatchGuideRoute, planId: String?, progress: WatchProgress, muted: Bool, voice: WatchVoice, startedAt: Int64) {
        self.route = route
        self.planId = planId
        self.progress = progress
        self.muted = muted
        self.voice = voice
        self.startedAt = startedAt
    }
}

public nonisolated struct WatchOwnership: Codable, Equatable, Sendable {
    public var owner: GuidanceOwner
    public var progress: WatchProgress?

    public init(owner: GuidanceOwner, progress: WatchProgress? = nil) {
        self.owner = owner
        self.progress = progress
    }
}
