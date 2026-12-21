import CoreGraphics
import Foundation

/// A gesture CarPlay reports as a running total since it began. Some head units never say when one begins or ends;
/// there, a pause after which the total has started again from nothing begins the next one.
nonisolated struct CarGestureTotal<Value: Equatable & Sendable>: Equatable, Sendable {
    static var gap: Double { 0.25 }

    private var last: Value?
    private var lastAt = 0.0
    private var announced = false

    mutating func begin(_ zero: Value) {
        last = zero
        announced = true
    }

    /// The total before `value`, or `zero` when `value` starts a new gesture. `distance` measures how far apart two totals are.
    mutating func previous(_ value: Value, zero: Value, at t: Double, distance: (Value, Value) -> Double) -> Value {
        defer {
            last = value
            lastAt = t
        }
        guard let last else { return zero }
        if announced { return last }
        let restarted = t - lastAt > Self.gap && distance(value, zero) < distance(value, last)
        return restarted ? zero : last
    }

    mutating func end() {
        last = nil
        announced = false
    }
}

/// A touch drag on the car's map.
nonisolated struct CarDrag: Equatable, Sendable {
    private var total = CarGestureTotal<CGPoint>()

    mutating func begin() { total.begin(.zero) }

    /// How far the map's centre moves for this update, in points.
    mutating func update(_ translation: CGPoint, at t: Double) -> CGVector {
        let from = total.previous(translation, zero: .zero, at: t) { hypot($0.x - $1.x, $0.y - $1.y) }
        return CGVector(dx: from.x - translation.x, dy: from.y - translation.y)
    }

    mutating func end() { total.end() }
}

/// A pinch on the car's map, in zoom levels from where it began.
nonisolated struct CarPinch: Equatable, Sendable {
    private var total = CarGestureTotal<Double>()

    mutating func begin() { total.begin(0) }

    /// How many zoom levels this update adds.
    mutating func update(scale: CGFloat, at t: Double) -> Double {
        let levels = log2(Double(max(scale, 0.01)))
        return levels - total.previous(levels, zero: 0, at: t) { abs($0 - $1) }
    }

    mutating func end() { total.end() }
}

/// The coast after a fling, slowing as a scroll view does at its normal rate.
nonisolated struct CarFling: Equatable, Sendable {
    /// Share of the speed kept after a second.
    static let decay = 0.135
    static let maxSpeed = 5000.0
    static let stopSpeed = 30.0

    private(set) var velocity: CGVector

    /// `velocity` is the finger's, in points per second; nil when it's too slow to coast.
    init?(velocity: CGPoint) {
        let speed = hypot(velocity.x, velocity.y)
        guard speed >= Self.stopSpeed * 2 else { return nil }
        let scale = min(1, Self.maxSpeed / speed)
        self.velocity = CGVector(dx: velocity.x * scale, dy: velocity.y * scale)
    }

    var isMoving: Bool { hypot(velocity.dx, velocity.dy) >= Self.stopSpeed }

    /// How far the map's centre moves over `dt` seconds, against the finger's travel.
    mutating func step(_ dt: Double) -> CGVector {
        let k = log(Self.decay)
        let kept = exp(k * dt)
        let travelled = (kept - 1) / k
        let offset = CGVector(dx: -velocity.dx * travelled, dy: -velocity.dy * travelled)
        velocity = CGVector(dx: velocity.dx * kept, dy: velocity.dy * kept)
        return offset
    }
}
