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
        } else if let destination = mapsRequestDestination(url) {
            openPath(AppLinks.directions(to: destination).absoluteString)
        } else if url.scheme == AppLinks.scheme {
            openPath(url.absoluteString)
        } else if let path = PublicLinks.claimedPath(url) {
            PublicLinkStore.shared.originHost = url.host()
            Router.shared.open(path)
        } else if let path = UniversalLinks.path(url) {
            openPath(path)
        }
    }

    /// A Parchment link: the documented format rewritten, a link to directions filling the stops, and one this build
    /// doesn't route opening the map with a notice, as Maps apps do.
    static func openPath(_ link: String) {
        PublicLinkStore.shared.originHost = nil
        let path = LinkFormat.path(link)
        switch RouteParser.route(from: path) {
        case .notFound:
            Router.shared.open("/")
            BannerStore.shared.error(t("platform.links.notFound"))
        case .directions(let query) where !query.url.wp.isEmpty:
            let store = DirectionsStore.shared
            store.apply(query.url)
            Router.shared.open(RouteParser.path(for: .directions(DirectionsQuery(url: store.query))))
        default:
            Router.shared.open(path)
        }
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
