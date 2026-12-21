#if os(iOS) && !targetEnvironment(macCatalyst)
import ActivityKit
#endif
import Foundation

/// The lock-screen and Dynamic Island card while guidance runs, shared by the app and `ParchmentWidgets`. The app
/// formats every string, so the widget only lays them out.
public nonisolated struct GuidanceActivityAttributes: Codable {
    public nonisolated enum Status: String, Codable, Hashable, Sendable {
        case navigating, rerouting, offRoute, away, signalLost, locationOff, arrived
    }

    public nonisolated struct ContentState: Codable, Hashable, Sendable {
        public var status: Status
        /// `ManeuverKind`'s raw value.
        public var maneuver: String
        public var roundaboutExit: Int?
        /// The banner's distance, value and unit, e.g. "500 ft".
        public var distance: String
        public var road: String?
        /// The banner's headline in place of the maneuver when not navigating.
        public var headline: String?
        public var arrival: Date
        public var remaining: String
        public var muted: Bool
        /// Distance travelled over the route's length, to 1 %.
        public var progress: Double?
        /// How close the next maneuver is over its step's length, to 5 %.
        public var stepProgress: Double?
        public var transit: TransitState?
        /// `HandoffKind`'s raw value while a segment gives way to the next: park, unlock a bike, get in the car.
        public var handoff: String?

        public init(status: Status, maneuver: String, roundaboutExit: Int? = nil, distance: String, road: String? = nil, headline: String? = nil, arrival: Date, remaining: String, muted: Bool,
                    progress: Double? = nil, stepProgress: Double? = nil, transit: TransitState? = nil, handoff: String? = nil) {
            self.status = status
            self.maneuver = maneuver
            self.roundaboutExit = roundaboutExit
            self.distance = distance
            self.road = road
            self.headline = headline
            self.arrival = arrival
            self.remaining = remaining
            self.muted = muted
            self.progress = progress
            self.stepProgress = stepProgress
            self.transit = transit
            self.handoff = handoff
        }
    }

    /// A transit trip's stage, from the same inputs as the banner.
    public nonisolated struct TransitState: Codable, Hashable, Sendable {
        public nonisolated enum Stage: String, Codable, Hashable, Sendable {
            case walkToStop, waiting, riding, getOff, transfer
        }

        public var stage: Stage
        public var line: ActivityLine
        public var departure: Date?
        public var stopsLeft: Int?
        public var stopsTotal: Int?
        public var alightStop: String?
        public var boardStop: String?

        public init(stage: Stage, line: ActivityLine, departure: Date? = nil, stopsLeft: Int? = nil, stopsTotal: Int? = nil,
                    alightStop: String? = nil, boardStop: String? = nil) {
            self.stage = stage
            self.line = line
            self.departure = departure
            self.stopsLeft = stopsLeft
            self.stopsTotal = stopsTotal
            self.alightStop = alightStop
            self.boardStop = boardStop
        }

        /// Stops ridden so far, for the stop-by-stop bar.
        public var stopsPassed: Int? {
            guard let stopsLeft, let stopsTotal else { return nil }
            return max(0, stopsTotal - stopsLeft)
        }
    }

    public var destination: String
    public var mode: String

    public init(destination: String, mode: String) {
        self.destination = destination
        self.mode = mode
    }
}

// Live Activities aren't on the Mac.
#if os(iOS) && !targetEnvironment(macCatalyst)
nonisolated extension GuidanceActivityAttributes: ActivityAttributes {}
#endif
