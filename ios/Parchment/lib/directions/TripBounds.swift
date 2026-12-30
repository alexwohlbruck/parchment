import CoreGraphics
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

    /// The view already frames a box on screen: it sits inside the visible `view` and spans at least `fill` of it one way
    /// or the other. Both are in screen points, so a globe's or a pitched camera's horizon doesn't count as framing.
    static func fillsView(_ box: CGRect, view: CGRect, fill: Double = 0.5) -> Bool {
        guard view.contains(box) else { return false }
        let tall = box.height / (view.height != 0 ? view.height : 1)
        let wide = box.width / (view.width != 0 ? view.width : 1)
        return max(tall, wide) >= fill
    }
}
