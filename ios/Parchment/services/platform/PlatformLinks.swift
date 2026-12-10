import Foundation
import ParchmentKit

/// What the app does with a link from a widget, an intent or a control that the router can't express as a path.
enum PlatformLinks {
    /// Directions from the current location to the destination, in its mode when it names one.
    static func directions(to destination: AppLinks.Destination) {
        let store = DirectionsStore.shared
        let target = DirectionsUrlWaypoint(lat: destination.coordinates.lat, lng: destination.coordinates.lng, label: destination.name)
        if let waypoint = Waypoints.sharedLink([target]).first {
            if store.waypoints[0].point == nil, let here = store.currentLocationStop() { store.setStop(0, here) }
            store.setStop(1, waypoint)
        }
        if let mode = destination.mode, SelectedMode.selectable.contains(mode) { store.setModeSelection([mode]) }
        Router.shared.open(RouteParser.path(for: .directions(DirectionsQuery(url: store.query))))
    }
}
