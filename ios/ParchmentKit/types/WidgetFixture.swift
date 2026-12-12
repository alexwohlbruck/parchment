#if DEBUG
import Foundation

/// What the widgets show for the design pass instead of asking the server or the system for a fix: written by the
/// app's `-platform-fixture` launch, its times moved on by however long ago that was.
public nonisolated struct WidgetFixture: Codable, Sendable {
    public var writtenAt: Date
    public var here: Coordinates
    public var plans: [String: [LeavePlan]] = [:]
    public var stations: [NearbyStation] = []
    public var problems: [LineProblem] = []

    public init(writtenAt: Date, here: Coordinates, plans: [String: [LeavePlan]] = [:], stations: [NearbyStation] = [], problems: [LineProblem] = []) {
        self.writtenAt = writtenAt
        self.here = here
        self.plans = plans
        self.stations = stations
        self.problems = problems
    }

    /// How far to move the written times to read as now.
    public func shift(_ now: Date) -> TimeInterval { now.timeIntervalSince(writtenAt) }

    /// The two stations at Grand Central, each line's runs `at` so many minutes on.
    public static func grandCentral(_ at: @escaping (Double) -> Date) -> [NearbyStation] {
        let line = { (label: String, color: String, headsign: String, minutes: [Double], live: Bool, alert: Bool) in
            NearbyStation.Line(routeKey: label, routeId: label, bullet: LineBullet(label: label, color: color), headsign: headsign,
                               departures: minutes.map(at), realtime: live, alert: alert)
        }
        return [
            NearbyStation(name: "Grand Central – 42 St", coordinates: Coordinates(lat: 40.7518, lng: -73.9765), distance: 80, lines: [
                line("S", "808183", "Times Sq – 42 St", [1, 6, 11], true, false),
                line("6", "00933C", "Pelham Bay Park", [3, 8, 14], true, false),
                line("7", "B933AD", "Flushing – Main St", [4, 10, 17], true, true),
                line("4", "00933C", "Woodlawn", [6, 13, 21], false, false),
                line("5", "00933C", "Flatbush Av", [9, 18], true, false),
            ]),
            NearbyStation(name: "Grand Central", coordinates: Coordinates(lat: 40.7527, lng: -73.9772), distance: 150, lines: [
                line("Hudson", "009B3A", "Poughkeepsie", [7, 37], false, false),
                line("Harlem", "0039A6", "Southeast", [12, 42], true, false),
                line("New Haven", "EE0034", "Stamford", [18, 33], false, true),
            ]),
        ]
    }
}

public nonisolated enum WidgetFixtureFile {
    static let name = "widget-fixture.json"

    public static func read() -> WidgetFixture? {
        AppGroup.read(name).flatMap { try? JSONDecoder().decode(WidgetFixture.self, from: $0) }
    }

    public static func write(_ fixture: WidgetFixture) {
        if let data = try? JSONEncoder().encode(fixture) { try? AppGroup.write(data, to: name) }
    }
}

public nonisolated extension LeavePlan {
    func shifted(by interval: TimeInterval) -> LeavePlan {
        var plan = self
        plan.leave += interval
        plan.arrive += interval
        plan.rides = rides.map { ride in
            var ride = ride
            ride.departs += interval
            return ride
        }
        return plan
    }
}
public nonisolated extension NearbyStation {
    func shifted(by interval: TimeInterval) -> NearbyStation {
        var station = self
        station.lines = lines.map { line in
            var line = line
            line.departures = line.departures.map { $0 + interval }
            return line
        }
        return station
    }
}
#endif
