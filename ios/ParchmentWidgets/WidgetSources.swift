import CoreLocation
import ParchmentKit

/// The last fix the system shares with widgets; never a fresh one.
enum WidgetLocation {
    static var last: Coordinates? { fix?.coordinates }

    static var fix: (coordinates: Coordinates, at: Date)? {
        #if DEBUG
        if let fixture = WidgetFixtureFile.read() { return (fixture.here, .now) }
        #endif
        return CLLocationManager().location.map { (Coordinates(lat: $0.coordinate.latitude, lng: $0.coordinate.longitude), $0.timestamp) }
    }
}

/// What widgets fetch, from the fixture in a design-pass build.
enum WidgetSources {
    static func plans(from here: Coordinates, to destination: LeaveByDestination, mode: String, api: ApiClient, now: Date) async -> [LeavePlan] {
        #if DEBUG
        if let fixture = WidgetFixtureFile.read() {
            return (fixture.plans[destination.id] ?? []).map { $0.shifted(by: fixture.shift(now)) }
        }
        #endif
        return (try? await LeavePlanService.plans(from: here, to: destination, mode: mode, api: api)) ?? []
    }

    static func stations(near point: Coordinates, api: ApiClient, now: Date, maxStations: Int = 2) async -> [NearbyStation] {
        #if DEBUG
        if let fixture = WidgetFixtureFile.read() { return fixture.stations.map { $0.shifted(by: fixture.shift(now)) } }
        #endif
        return (try? await NearbyDeparturesService.stations(near: point, api: api, now: now, maxStations: maxStations)) ?? []
    }

    static func problems(_ lines: [WatchedLine], api: ApiClient, now: Date) async -> [LineProblem] {
        #if DEBUG
        if let fixture = WidgetFixtureFile.read() { return fixture.problems }
        #endif
        return await LineStatusService.problems(lines, api: api, now: now)
    }
}
