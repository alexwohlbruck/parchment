#if os(iOS) && !targetEnvironment(macCatalyst)
import ActivityKit
#endif
import AppIntents
import Foundation

/// A line on a lock-screen card: its bullet's label, colours and curated outline, and its GTFS mode.
public nonisolated struct ActivityLine: Codable, Hashable, Sendable {
    public var name: String
    public var color: String?
    public var textColor: String?
    public var mode: String?
    public var shape: String?

    public init(name: String, color: String? = nil, textColor: String? = nil, mode: String? = nil, shape: String? = nil) {
        self.name = name
        self.color = color
        self.textColor = textColor
        self.mode = mode
        self.shape = shape
    }

    /// A departure's line as its board draws it: the curated bullet where Portolan knows the route, else the feed's own.
    public init(_ route: TransitDeparture.Route, curated: PortolanBullet?) {
        let type = RouteType.Value(gtfs: route.type)
        let bullet = LineBullet.resolve(shortName: route.shortName, longName: route.longName, color: route.color,
                                        textColor: route.textColor, type: type, curated: curated)
        self.init(name: bullet.label, color: bullet.color, textColor: bullet.textColor, mode: route.type.map(String.init), shape: bullet.shape)
    }
}

/// The countdown to one departure, outside guidance. It ticks on its own; the app updates it only when the time moves.
public nonisolated struct DepartureActivityAttributes: Codable {
    public nonisolated struct ContentState: Codable, Hashable, Sendable {
        public var departure: Date
        public var realtime: Bool
        /// Minutes late (positive) or early, when the feed says.
        public var delayMinutes: Int?

        public init(departure: Date, realtime: Bool, delayMinutes: Int? = nil) {
            self.departure = departure
            self.realtime = realtime
            self.delayMinutes = delayMinutes
        }
    }

    /// The card stays this long after the run leaves, then goes.
    public static let lingerAfterDeparture: TimeInterval = 120

    public var stop: String
    public var line: ActivityLine
    public var headsign: String
    /// The stop's web path, opened on tap.
    public var path: String

    public init(stop: String, line: ActivityLine, headsign: String, path: String) {
        self.stop = stop
        self.line = line
        self.headsign = headsign
        self.path = path
    }
}

// Live Activities aren't on the Mac.
#if os(iOS) && !targetEnvironment(macCatalyst)
nonisolated extension DepartureActivityAttributes: ActivityAttributes {}

public struct EndDepartureCountdownIntent: LiveActivityIntent {
    public static let title: LocalizedStringResource = "platform.departure.stop"

    public init() {}

    public func perform() async throws -> some IntentResult {
        for activity in Activity<DepartureActivityAttributes>.activities {
            await activity.end(nil, dismissalPolicy: .immediate)
        }
        return .result()
    }
}
#endif
