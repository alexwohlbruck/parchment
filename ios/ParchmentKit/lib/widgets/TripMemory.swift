import Foundation

/// What guidance has been used for, for widgets: the mode last taken to each destination (Leave by) and the transit
/// lines ridden lately (Line status).
public nonisolated struct TripMemory: Codable, Equatable, Sendable {
    public struct Destination: Codable, Equatable, Sendable {
        public var coordinates: Coordinates
        public var mode: String
        public var at: Date
    }

    public struct Ride: Codable, Equatable, Sendable {
        public var line: WatchedLine
        public var at: Date
    }

    /// Newest first.
    public var destinations: [Destination] = []
    /// Newest first.
    public var rides: [Ride] = []

    /// A destination this close to one gone to before is the same place.
    public static let samePlace: Double = 200
    public static let ridesKept: TimeInterval = 14 * 86_400
    static let destinationsKept = 50

    public init() {}

    /// Notes a trip guidance started: where to, in which mode, on which lines.
    public mutating func record(destination: Coordinates, mode: String, lines: [WatchedLine], at now: Date) {
        destinations.removeAll { $0.coordinates.meters(to: destination) < Self.samePlace }
        destinations.insert(Destination(coordinates: destination, mode: mode, at: now), at: 0)
        destinations = Array(destinations.prefix(Self.destinationsKept))
        let ids = Set(lines.map(\.id))
        rides = lines.map { Ride(line: $0, at: now) } + rides.filter { !ids.contains($0.line.id) && now.timeIntervalSince($0.at) < Self.ridesKept }
    }

    /// The mode last taken to a destination, else nil.
    public func mode(to destination: Coordinates) -> String? {
        destinations.first { $0.coordinates.meters(to: destination) < Self.samePlace }?.mode
    }

    /// The lines ridden in the last two weeks, newest first.
    public func recentLines(now: Date) -> [WatchedLine] {
        rides.filter { now.timeIntervalSince($0.at) < Self.ridesKept }.map(\.line)
    }
}
