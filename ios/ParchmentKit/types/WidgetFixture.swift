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
