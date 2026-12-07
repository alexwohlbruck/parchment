import ActivityKit
import Foundation

/// The lock-screen and Dynamic Island card while guidance runs, shared by the app and `ParchmentWidgets`. The app
/// formats every string, so the widget only lays them out.
nonisolated struct GuidanceActivityAttributes: ActivityAttributes {
    nonisolated enum Status: String, Codable, Hashable, Sendable {
        case navigating, rerouting, offRoute, away, signalLost, locationOff, arrived
    }

    nonisolated struct ContentState: Codable, Hashable, Sendable {
        var status: Status
        /// `ManeuverKind`'s raw value.
        var maneuver: String
        var roundaboutExit: Int?
        /// The banner's distance, value and unit, e.g. "500 ft".
        var distance: String
        var road: String?
        /// The banner's headline in place of the maneuver when not navigating.
        var headline: String?
        var arrival: Date
        var remaining: String
        var muted: Bool
    }

    var destination: String
    var mode: String
}
