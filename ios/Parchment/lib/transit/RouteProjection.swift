import Foundation
import ParchmentKit

/// The web's `lib/transit/route-projection.ts` and `transit-route.store.ts`'s `vehiclesOnRoute`: a live vehicle on a
/// line's stop list.
nonisolated struct VehicleOnRoute: Equatable, Sendable {
    var vehicle: TransitVehiclePosition
    var nearestStopIndex: Int
    var fractionBetweenStops: Double
    /// In the stops' own measure.
    var distanceAlongRoute: Double
    /// Down the stop list, each gap between stops weighing the same, as the timeline spaces them.
    var routeFraction: Double
    var isForwardDirection: Bool
}

nonisolated enum RouteProjection {
    /// Placed between the stops that bracket it on the shape (`[lng, lat]` pairs); nil for a line of one stop.
    static func project(_ v: TransitVehiclePosition, stops: [TransitRouteDetail.Stop], coordinates: [[Double]]? = nil) -> VehicleOnRoute? {
        guard stops.count >= 2 else { return nil }
        let dist = alongShape(v.point, coordinates: coordinates, stops: stops)
        var start = 0
        for i in 0..<(stops.count - 1) where dist >= stops[i].distanceAlongRoute { start = i }
        let end = min(start + 1, stops.count - 1)
        let length = stops[end].distanceAlongRoute - stops[start].distanceAlongRoute
        let fraction = length > 0 ? min(1, max(0, (dist - stops[start].distanceAlongRoute) / length)) : 0
        let index = (Double(start) + fraction) / Double(max(1, stops.count - 1))
        return VehicleOnRoute(vehicle: v, nearestStopIndex: end, fractionBetweenStops: fraction, distanceAlongRoute: dist,
                              routeFraction: min(1, max(0, index)),
                              isForwardDirection: isForward(v.bearing, from: stops[start].point, to: stops[end].point))
    }

    /// Whether `bearing` runs in stop-list order; forward when the feed gives none.
    static func isForward(_ bearing: Double?, from: Coordinates, to: Coordinates) -> Bool {
        guard let bearing else { return true }
        var diff = abs(bearing - Geodesy.bearingDeg(from, to))
        if diff > 180 { diff = 360 - diff }
        return diff < 90
    }

    /// Distance along the line in the stops' measure, from the shape when there is one, else the nearest stop's.
    static func alongShape(_ p: Coordinates, coordinates: [[Double]]?, stops: [TransitRouteDetail.Stop]) -> Double {
        if let coordinates, coordinates.count >= 2 {
            let line = Polyline(coordinates.compactMap { $0.count >= 2 ? Coordinates(lat: $0[1], lng: $0[0]) : nil })
            let fraction = line.snap(p).fraction
            let first = stops[0].distanceAlongRoute
            let span = stops[stops.count - 1].distanceAlongRoute - first
            return span > 0 ? first + fraction * span : fraction * line.totalLength
        }
        let nearest = stops.min { Geodesy.distanceMeters(p, $0.point) < Geodesy.distanceMeters(p, $1.point) }
        return nearest?.distanceAlongRoute ?? 0
    }

    /// The vehicles running the shown direction, placed in display order.
    static func onRoute(_ vehicles: [TransitVehiclePosition], stops: [TransitRouteDetail.Stop], coordinates: [[Double]]?,
                        reversed: Bool) -> [VehicleOnRoute] {
        vehicles.compactMap { project($0, stops: stops, coordinates: coordinates) }
            .filter { $0.isForwardDirection != reversed }
            .map { placed in
                var shown = placed
                if reversed { shown.routeFraction = 1 - placed.routeFraction }
                return shown
            }
            .stableSorted { $0.routeFraction < $1.routeFraction }
    }
}
