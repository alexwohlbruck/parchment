import Foundation

/// What widgets show that only the app can work out, because it needs the identity key or the app's stores: written to
/// the App Group by the app, read by the widgets. Each part says when it was made.
public nonisolated struct WidgetFeed: Codable, Equatable, Sendable {
    /// Arrivals at frequents and saved places by weekday and hour (`LeaveByPrediction.patterns`), by place id.
    public var patterns: [String: [Int]] = [:]
    public var patternsAt: Date?
    /// Saved trips still to leave.
    public var trips: [LeaveByDestination] = []
    /// The lines on the saved stops and saved trips, for Line status.
    public var lines: [WatchedLine] = []
    public var linesAt: Date?
    /// The list Want to go draws from, and its places near where the app last was.
    public var wantToGoList: String?
    public var wantToGo: [WantToGoPlace] = []
    public var wantToGoAt: Date?
    /// Friends sharing their location, as of `friendsAt`.
    public var friends: [WidgetFriend] = []
    public var friendsAt: Date?
    /// Your week, from the timeline; nil without location history.
    public var week: WeekSummary?
    public var weekAt: Date?
    /// Around you's maps, by `MapSnapshot.key`.
    public var maps: [String: MapSnapshot] = [:]

    public init() {}
}

public nonisolated enum WidgetFeedFile {
    static let name = "widget-feed.json"

    public static func read() -> WidgetFeed {
        AppGroup.read(name).flatMap { try? JSONDecoder().decode(WidgetFeed.self, from: $0) } ?? WidgetFeed()
    }

    public static func write(_ feed: WidgetFeed) throws {
        try AppGroup.write(try JSONEncoder().encode(feed), to: name)
    }

    public static func clear() {
        AppGroup.remove(name)
    }
}

public nonisolated enum TripMemoryFile {
    static let name = "trip-memory.json"

    public static func read() -> TripMemory {
        AppGroup.read(name).flatMap { try? JSONDecoder().decode(TripMemory.self, from: $0) } ?? TripMemory()
    }

    public static func update(_ change: (inout TripMemory) -> Void) {
        var memory = read()
        change(&memory)
        try? AppGroup.write(try JSONEncoder().encode(memory), to: name)
    }

    public static func clear() {
        AppGroup.remove(name)
    }
}
