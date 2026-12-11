import Foundation
import MapKit
import ParchmentKit

/// What the app does with a link from a widget, an intent or a control that the router can't express as a path.
@MainActor
enum PlatformLinks {
    /// The app's own scheme, a public link on the web app's domain (keeping the host so the view asks that server), or
    /// another page of the web app it opens in place.
    static func open(_ url: URL) {
        if url == CarStore.link { return }
        if MapFileOpener.accepts(url) {
            MapFileOpener.open(url)
        } else if let destination = AppLinks.destination(url) ?? mapsRequestDestination(url) {
            PublicLinkStore.shared.originHost = nil
            directions(to: destination)
        } else if url.scheme == AppLinks.scheme {
            PublicLinkStore.shared.originHost = nil
            Router.shared.open(AppLinks.webPath(url))
        } else if let path = PublicLinks.claimedPath(url) {
            PublicLinkStore.shared.originHost = url.host()
            Router.shared.open(path)
        } else if let path = UniversalLinks.path(url) {
            PublicLinkStore.shared.originHost = nil
            Router.shared.open(path)
        }
    }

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

    /// Apple Maps handing a trip to Parchment as its routing app: directions from here to the request's destination.
    private static func mapsRequestDestination(_ url: URL) -> AppLinks.Destination? {
        guard MKDirections.Request.isDirectionsRequest(url),
              let item = MKDirections.Request(contentsOf: url).destination, !item.isCurrentLocation
        else { return nil }
        let point = item.location.coordinate
        return AppLinks.Destination(coordinates: Coordinates(lat: point.latitude, lng: point.longitude), name: item.name)
    }
}
