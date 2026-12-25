import Foundation

/// What the watch's complications and Smart Stack widgets show (31g), written by the watch app to its own App Group
/// and read by its widget extension.
public nonisolated struct WatchGlances: Codable, Equatable, Sendable {
    public struct Leave: Codable, Equatable, Sendable {
        public var destination: LeaveByDestination
        public var plan: LeavePlan

        public init(destination: LeaveByDestination, plan: LeavePlan) {
            self.destination = destination
            self.plan = plan
        }
    }

    public struct Home: Codable, Equatable, Sendable {
        public var destination: WatchDestination
        public var seconds: TimeInterval?

        public init(destination: WatchDestination, seconds: TimeInterval? = nil) {
            self.destination = destination
            self.seconds = seconds
        }
    }

    /// The server the watch is signed in to, so a widget can fetch with the watch's session.
    public var server: URL?
    public var leave: Leave?
    public var home: Home?
    public var nearby: [NearbyStation] = []
    public var nearbyAt: Date?
    public var countdowns: [DepartureCountdown] = []
    /// Where the watch last was.
    public var here: Coordinates?
    /// Saved stops' points, for the Smart Stack's relevance.
    public var savedStops: [Coordinates] = []
    /// The trip the watch guides itself, for the Smart Stack (31h): watchOS has no Live Activities of its own.
    public var guidance: WatchGuidanceState?

    public init() {}

    /// Older than this, a widget fetches departures itself.
    public static let nearbyMaxAge: TimeInterval = 15 * 60

    /// Countdowns still running.
    public func liveCountdowns(now: Date) -> [DepartureCountdown] { countdowns.filter { $0.isLive(now: now) } }
}

public nonisolated enum WatchGlancesFile {
    static let name = "watch-glances.json"

    private static let encoder: JSONEncoder = {
        let encoder = JSONEncoder()
        encoder.dateEncodingStrategy = .millisecondsSince1970
        return encoder
    }()

    private static let decoder: JSONDecoder = {
        let decoder = JSONDecoder()
        decoder.dateDecodingStrategy = .millisecondsSince1970
        return decoder
    }()

    public static func read() -> WatchGlances {
        AppGroup.read(name).flatMap { try? decoder.decode(WatchGlances.self, from: $0) } ?? WatchGlances()
    }

    public static func update(_ change: (inout WatchGlances) -> Void) {
        var glances = read()
        let before = glances
        change(&glances)
        guard glances != before else { return }
        try? AppGroup.write(encoder.encode(glances), to: name)
    }

    public static func clear() {
        AppGroup.remove(name)
    }
}
