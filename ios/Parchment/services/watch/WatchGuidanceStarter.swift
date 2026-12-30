import CoreLocation
import ParchmentKit
import UIKit

/// Start on the watch (31b, 31c): plans on the phone and starts guidance in the background, as the car does, without
/// opening a screen or asking for anything new.
enum WatchGuidanceStarter {
    static func start(_ destination: WatchDestination, mode: String) async -> WatchReply {
        guard AuthStore.shared.isSignedIn else { return .error(.signedOut) }
        guard canGuide else { return .error(.needsPhone) }
        let fix = CarPlanner.shared.here == nil ? await OneShotLocator().locate(.high, timeout: 8) : nil
        let origin = CarPlanner.shared.here ?? fix.map { Coordinates(lat: $0.coordinate.latitude, lng: $0.coordinate.longitude) }
        let place = CarPlace(id: "watch", title: destination.name, coordinates: destination.coordinates)
        guard let trip = try? await CarPlanner.shared.plan(to: place, mode: mode, from: origin, carOnly: false).first else { return .error(.failed) }
        return await GuidanceStarter.shared.start(trip: trip, legIndex: 0) ? .ok : .error(.needsPhone)
    }

    /// Guidance needs precise location, and Always unless the app is in front: nothing can be asked from the wrist.
    private static var canGuide: Bool {
        let manager = CLLocationManager()
        guard manager.accuracyAuthorization == .fullAccuracy else { return false }
        switch manager.authorizationStatus {
        case .authorizedAlways: return true
        case .authorizedWhenInUse: return UIApplication.shared.applicationState == .active
        default: return false
        }
    }
}

