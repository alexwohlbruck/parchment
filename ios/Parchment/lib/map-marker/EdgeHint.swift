import CoreGraphics
import Foundation

/// Port of `web/src/lib/map-marker/edge-hint.ts`.
nonisolated enum EdgeHint {
    struct Hint: Equatable {
        var point: CGPoint
        /// Radians, from the hint toward the off-screen point.
        var angle: Double
    }

    /// On the edge of `area` inset by `inset`, along the line from its centre toward the point. Nil while the point
    /// is inside `area`, or when the area is too small to hold a hint.
    static func hint(for point: CGPoint, in area: CGRect, inset: CGFloat) -> Hint? {
        if point.x >= area.minX, point.x <= area.maxX, point.y >= area.minY, point.y <= area.maxY { return nil }
        let halfWidth = area.width / 2 - inset
        let halfHeight = area.height / 2 - inset
        guard halfWidth > 0, halfHeight > 0 else { return nil }
        let dx = point.x - area.midX
        let dy = point.y - area.midY
        let scale = min(dx != 0 ? halfWidth / abs(dx) : .infinity, dy != 0 ? halfHeight / abs(dy) : .infinity)
        return Hint(point: CGPoint(x: area.midX + dx * scale, y: area.midY + dy * scale), angle: atan2(dy, dx))
    }
}
