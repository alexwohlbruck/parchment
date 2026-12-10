import CoreLocation
import ParchmentKit

/// The last fix the system shares with widgets; never a fresh one.
enum WidgetLocation {
    static var last: Coordinates? {
        #if DEBUG
        if let fixture = WidgetFixtureFile.read() { return fixture.here }
        #endif
        return CLLocationManager().location.map { Coordinates(lat: $0.coordinate.latitude, lng: $0.coordinate.longitude) }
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
}
