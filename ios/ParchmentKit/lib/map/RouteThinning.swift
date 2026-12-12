import CoreGraphics
import Foundation

/// Douglas–Peucker in Web Mercator, so a route line costs the watch a few hundred points a frame, not thousands.
public nonisolated enum RouteThinning {
    /// About 2 m at the equator: finer than a point at the map's closest zoom.
    public static let defaultTolerance = 5e-8

    public static func thin(_ path: [Coordinates], tolerance: Double = defaultTolerance) -> [Coordinates] {
        guard path.count > 2 else { return path }
        let points = path.map(WebMercator.unit)
        var keep = [Bool](repeating: false, count: points.count)
        keep[0] = true
        keep[points.count - 1] = true
        var stack = [(0, points.count - 1)]
        while let (first, last) = stack.popLast() {
            guard last > first + 1 else { continue }
            var farthest = first, distance = 0.0
            for index in (first + 1)..<last {
                let d = segmentDistance(points[index], points[first], points[last])
                if d > distance { farthest = index; distance = d }
            }
            if distance > tolerance {
                keep[farthest] = true
                stack.append((first, farthest))
                stack.append((farthest, last))
            }
        }
        return path.indices.filter { keep[$0] }.map { path[$0] }
    }

    private static func segmentDistance(_ p: CGPoint, _ a: CGPoint, _ b: CGPoint) -> Double {
        let dx = b.x - a.x, dy = b.y - a.y
        let lengthSquared = dx * dx + dy * dy
        guard lengthSquared > 0 else { return hypot(p.x - a.x, p.y - a.y) }
        let t = min(max(((p.x - a.x) * dx + (p.y - a.y) * dy) / lengthSquared, 0), 1)
        return hypot(p.x - (a.x + t * dx), p.y - (a.y + t * dy))
    }
}
