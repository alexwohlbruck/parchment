import CoreGraphics
import Foundation

/// A fling's coast: velocity decays by `rate` every millisecond, as a scroll view's normal deceleration does.
public nonisolated struct MapInertia: Equatable, Sendable {
    public static let normalRate = 0.998
    /// Below this speed, in points a second, the coast is over.
    public static let restSpeed = 15.0

    public var velocity: CGVector
    public var rate: Double

    public init(velocity: CGVector, rate: Double = normalRate) {
        self.velocity = velocity
        self.rate = rate
    }

    private var speed: Double { hypot(velocity.dx, velocity.dy) }
    /// `ln(rate)` per second.
    private var decay: Double { log(rate) * 1000 }

    /// Seconds until the speed falls below `restSpeed`; zero for a release too slow to coast.
    public var duration: TimeInterval {
        speed > Self.restSpeed ? log(Self.restSpeed / speed) / decay : 0
    }

    /// The distance travelled `elapsed` seconds after release.
    public func offset(after elapsed: TimeInterval) -> CGVector {
        let t = min(max(elapsed, 0), duration)
        let factor = (exp(decay * t) - 1) / decay
        return CGVector(dx: velocity.dx * factor, dy: velocity.dy * factor)
    }
}

/// A camera moving on its own: a coast after a fling, or an eased zoom or move. Pure: the camera at any moment.
public nonisolated struct MapAnimation: Equatable, Sendable {
    public enum Kind: Equatable, Sendable {
        case coast(MapInertia)
        /// Zoom to `zoom` keeping `anchor` still.
        case zoom(to: Double, anchor: CGPoint)
        case move(to: MapCamera)
    }

    public static let zoomDuration: TimeInterval = 0.25

    public var from: MapCamera
    public var kind: Kind
    public var start: Date
    public var viewport: CGSize

    public init(from: MapCamera, kind: Kind, start: Date, viewport: CGSize) {
        self.from = from
        self.kind = kind
        self.start = start
        self.viewport = viewport
    }

    public var duration: TimeInterval {
        if case .coast(let inertia) = kind { return inertia.duration }
        return Self.zoomDuration
    }

    public func isFinished(at date: Date) -> Bool {
        date.timeIntervalSince(start) >= duration
    }

    public func camera(at date: Date) -> MapCamera {
        let elapsed = date.timeIntervalSince(start)
        switch kind {
        case .coast(let inertia):
            return from.panned(by: inertia.offset(after: elapsed))
        case .zoom(let zoom, let anchor):
            let progress = Self.easeOut(elapsed / duration)
            return from.zoomed(to: from.zoom + (zoom - from.zoom) * progress, about: anchor, in: viewport)
        case .move(let target):
            let progress = Self.easeOut(elapsed / duration)
            let a = WebMercator.unit(from.center), b = WebMercator.unit(target.center)
            let unit = CGPoint(x: a.x + WebMercator.wrappedDeltaX(from: a.x, to: b.x) * progress, y: a.y + (b.y - a.y) * progress)
            return MapCamera(center: WebMercator.coordinates(unit), zoom: from.zoom + (target.zoom - from.zoom) * progress)
        }
    }

    static func easeOut(_ t: Double) -> Double {
        let clamped = min(max(t, 0), 1)
        return 1 - pow(1 - clamped, 3)
    }
}

/// The Digital Crown's value as a zoom. The Crown is bound to `crown(for:)` of the camera's zoom, so any other input
/// keeps it in step, and every change it makes reads back through `zoom(for:)`.
public nonisolated struct CrownZoom: Equatable, Sendable {
    public var range: ClosedRange<Double>
    /// Zoom levels per unit of Crown value.
    public var levelsPerUnit: Double

    public init(range: ClosedRange<Double> = MapCamera.zoomRange, levelsPerUnit: Double = 1) {
        self.range = range
        self.levelsPerUnit = levelsPerUnit
    }

    public var crownRange: ClosedRange<Double> { range.lowerBound / levelsPerUnit...range.upperBound / levelsPerUnit }

    public func zoom(for crown: Double) -> Double {
        min(max(crown * levelsPerUnit, range.lowerBound), range.upperBound)
    }

    public func crown(for zoom: Double) -> Double {
        min(max(zoom, range.lowerBound), range.upperBound) / levelsPerUnit
    }

    /// One level in, as double-tap does, landing on a whole level.
    public func zoomIn(from zoom: Double) -> Double {
        min((zoom + 1).rounded(.down), range.upperBound)
    }

    public func zoomOut(from zoom: Double) -> Double {
        max((zoom - 1).rounded(.up), range.lowerBound)
    }
}
