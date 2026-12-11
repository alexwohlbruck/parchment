import Foundation
import ParchmentKit

// The web's lib/directions/trip-bounds.ts.

nonisolated enum TripBounds {
    /// The box around `lines` and the requested stops, which can sit off the snapped route; nil when there's nothing.
    static func bounds(lines: [[Coordinates]], stops: [Coordinates]) -> PlaceGeometry.Bounds? {
        let points = (lines.flatMap { $0 } + stops).filter { abs($0.lat) <= 90 && abs($0.lng) <= 180 }
        guard !lines.isEmpty, !points.isEmpty else { return nil }
        let lats = points.map(\.lat), lngs = points.map(\.lng)
        return PlaceGeometry.Bounds(minLat: lats.min()!, minLng: lngs.min()!, maxLat: lats.max()!, maxLng: lngs.max()!)
    }

    /// The view already frames `bounds`: they sit inside it and span at least `fill` of it one way or the other.
    static func fillsView(_ bounds: PlaceGeometry.Bounds, view: MapBounds?, fill: Double = 0.5) -> Bool {
        guard let view else { return false }
        let inside = bounds.minLat >= view.south && bounds.maxLat <= view.north
            && bounds.minLng >= view.west && bounds.maxLng <= view.east
        guard inside else { return false }
        let viewHeight = view.north - view.south, viewWidth = view.east - view.west
        let tall = (bounds.maxLat - bounds.minLat) / (viewHeight != 0 ? viewHeight : 1)
        let wide = (bounds.maxLng - bounds.minLng) / (viewWidth != 0 ? viewWidth : 1)
        return max(tall, wide) >= fill
    }
}
