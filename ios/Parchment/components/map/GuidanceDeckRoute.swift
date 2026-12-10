@preconcurrency import MapLibre
import ParchmentKit
import UIKit

/// The guided route laid over the 3D bridge decks it rides, and its height over the ground there for the puck, as the
/// web's `useGuidanceRouteLine` and `deck-lift.service.ts`.
@MainActor
final class GuidanceDeckRoute {
    private static let identifier = "guidance"
    private static let rebuildDelay: Duration = .milliseconds(400)

    weak var mapView: MLNMapView?
    private var route: NavRoute?
    private var profile: DeckLift.Profile?
    private var rebuild: Task<Void, Never>?
    private var colors: (color: String, caseColor: String)?
    private var travelled: Double?

    /// Whether the route changed.
    @discardableResult
    func setRoute(_ route: NavRoute?) -> Bool {
        guard route != self.route else { return false }
        self.route = route
        colors = nil
        travelled = nil
        rebuild?.cancel()
        rebuild = nil
        profile = nil
        guard let mapView else { return true }
        guard let route, route.points.count > 1 else {
            mapView.setDeckRoute(nil, forIdentifier: Self.identifier)
            mapView.setDeckRouteColor(nil, casingColor: nil)
            mapView.deckRouteTravelledDistance = 0
            return true
        }
        mapView.setDeckRoute(Self.deckRoute(route), forIdentifier: Self.identifier)
        buildProfile()
        return true
    }

    /// The decks drawn changed, so what the route stands on is measured again once they settle.
    func decksChanged() {
        guard route != nil, rebuild == nil else { return }
        rebuild = Task { [weak self] in
            try? await Task.sleep(for: Self.rebuildDelay)
            guard !Task.isCancelled, let self else { return }
            rebuild = nil
            buildProfile()
        }
    }

    func lift(at s: Double) -> Double {
        DeckLift.lift(profile, at: s)
    }

    /// The segment's colours where the puck is, and the metres travelled, drawn in the laid route too.
    func update(travelled: Double, colors: (color: String, caseColor: String)?) {
        guard let mapView, route != nil else { return }
        if let colors, colors != self.colors ?? ("", "") {
            self.colors = colors
            mapView.setDeckRouteColor(UIColor(css: CSSColor(colors.color)!), casingColor: UIColor(css: CSSColor(colors.caseColor)!))
        }
        if travelled != self.travelled {
            self.travelled = travelled
            mapView.deckRouteTravelledDistance = travelled
        }
    }

    private func buildProfile() {
        guard let mapView, let route else { return }
        profile = DeckLift.profile(
            route,
            deckAt: { mapView.deckStandOnElevation(at: $0.clLocation, direction: $1)?.doubleValue },
            groundAt: { mapView.terrainElevation(at: $0.clLocation)?.doubleValue }
        )
    }

    private static func deckRoute(_ route: NavRoute) -> MLNDeckRoute {
        let line = RouteLine.drawnLine(route)
        var coordinates = line.points.map(\.clLocation)
        let deckRoute = MLNDeckRoute(coordinates: &coordinates, count: UInt(coordinates.count))
        deckRoute.distances = line.cumulative.map { NSNumber(value: $0) }
        deckRoute.offset = RouteLine.drawnOffsetMeters(route)
        deckRoute.ridingSpans = DeckLift.bridgeSpans(route).map { MLNDeckRouteSpan(start: $0.start, end: $0.end) }
        return deckRoute
    }
}

private extension Coordinates {
    var clLocation: CLLocationCoordinate2D { CLLocationCoordinate2D(latitude: lat, longitude: lng) }
}
