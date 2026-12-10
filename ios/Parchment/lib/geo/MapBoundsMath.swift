import Foundation
import ParchmentKit

/// Port of `web/src/lib/geo/map-bounds.ts`. Areas are in square degrees, for comparing views only.
nonisolated enum MapBoundsMath {
    static func area(_ bounds: MapBounds) -> Double {
        abs(bounds.east - bounds.west) * abs(bounds.north - bounds.south)
    }

    static func intersectionArea(_ a: MapBounds, _ b: MapBounds) -> Double {
        if a.east < b.west || a.west > b.east || a.north < b.south || a.south > b.north { return 0 }
        return area(MapBounds(
            north: min(a.north, b.north),
            south: max(a.south, b.south),
            east: min(a.east, b.east),
            west: max(a.west, b.west)
        ))
    }

    /// How much of `current` wasn't in `previous`: 1 is an entirely new view, 0 an unmoved one.
    static func newViewFraction(previous: MapBounds, current: MapBounds) -> Double {
        let currentArea = area(current)
        if currentArea == 0 { return 0 }
        return (currentArea - intersectionArea(previous, current)) / currentArea
    }

    /// The box around the points, skipping non-finite ones; nil when none remain.
    static func boundsOfPoints<S: Sequence>(_ points: S) -> MapBounds? where S.Element == Coordinates {
        var box: MapBounds?
        for point in points where point.lat.isFinite && point.lng.isFinite {
            guard var current = box else {
                box = MapBounds(north: point.lat, south: point.lat, east: point.lng, west: point.lng)
                continue
            }
            current.north = max(current.north, point.lat)
            current.south = min(current.south, point.lat)
            current.east = max(current.east, point.lng)
            current.west = min(current.west, point.lng)
            box = current
        }
        return box
    }

    /// A box reaching `radiusKm` each way from `center`; longitude scales by cos(lat).
    static func boundsAround(_ center: Coordinates, radiusKm: Double) -> MapBounds {
        let latDelta = radiusKm / 111
        let lngDelta = radiusKm / (111 * cos(center.lat * .pi / 180))
        return MapBounds(
            north: center.lat + latDelta,
            south: center.lat - latDelta,
            east: center.lng + lngDelta,
            west: center.lng - lngDelta
        )
    }

    static func contains(_ bounds: MapBounds, _ point: Coordinates) -> Bool {
        point.lat <= bounds.north && point.lat >= bounds.south && point.lng <= bounds.east && point.lng >= bounds.west
    }
}
