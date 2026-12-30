import Foundation

/// A display offset only. Road matching and dead reckoning always use the road, never the offset marker.
nonisolated final class CarLaneCenter {
    private struct Target {
        let number: Int
        let right: Double
        let width: Double
        let turnOnly: Bool
    }

    private var group: String?
    private var lastTime = -Double.infinity
    private var last: RoadSnap?
    private var picked: Int?
    private var candidate: Int?
    private var count = 0

    func reset() {
        group = nil
        last = nil
        lastTime = -.infinity
        picked = nil
        candidate = nil
        count = 0
    }

    func position(_ track: TrackedPosition, snap: RoadSnap?, lanes: [CarRoadScene.Lane]) -> Coordinates {
        guard let snap, let (key, row) = across(snap, lanes) else {
            reset()
            return snap?.position ?? track.position
        }
        if group != key || !(0...3).contains(track.t - lastTime) ||
            last.map({ abs(Bearing.delta($0.bearing, snap.bearing)) > 45 || abs(lateral($0, snap.position)) > 5 }) == true {
            reset()
        }
        let moving = !track.estimated && track.speed >= 3 && track.heading != nil
        guard moving || last != nil,
              !moving || abs(Bearing.delta(snap.bearing, track.heading ?? snap.bearing)) <= 35 else {
            reset()
            return snap.position
        }
        if track.t > lastTime {
            let precise = moving && (0.01...1.5).contains(track.accuracy) && (0.01...1.5).contains(track.sigma)
            let right = lateral(snap, track.position)
            let nearest = row.min { abs($0.right - right) < abs($1.right - right) }
            if precise, let nearest, abs(nearest.right - right) <= 0.35 * nearest.width {
                count = candidate == nearest.number ? count + 1 : 1
                candidate = nearest.number
                if count >= 3 { picked = nearest.number }
            } else {
                candidate = nil
                count = 0
                if !precise && moving { picked = nil }
            }
        }
        lastTime = track.t
        last = snap
        group = key
        let shift: Double
        if let choice = row.first(where: { $0.number == picked }) {
            shift = choice.right
        } else {
            picked = nil
            let through = row.filter { !$0.turnOnly }
            guard !through.isEmpty else { return snap.position }
            shift = through.reduce(0) { $0 + $1.right } / Double(through.count)
        }
        return Geodesy.offset(snap.position, meters: shift, headingDeg: snap.bearing + 90)
    }

    private func lateral(_ snap: RoadSnap, _ point: Coordinates) -> Double {
        let (x, y) = LocalMetres.between(snap.position, point)
        let angle = snap.bearing * .pi / 180
        return x * cos(angle) - y * sin(angle)
    }

    /// Take a cross section through the road match. A pocket ahead of the car cannot pull it into a turn.
    private func across(_ snap: RoadSnap, _ lanes: [CarRoadScene.Lane]) -> (String, [Target])? {
        let angle = snap.bearing * .pi / 180
        let east = sin(angle), north = cos(angle)
        var groups: [String: [Int: Target]] = [:]
        for lane in lanes {
            var previous: (along: Double, right: Double)?
            for point in lane.points {
                let (x, y) = LocalMetres.between(snap.position, point)
                let along = x * east + y * north, right = x * north - y * east
                defer { previous = (along, right) }
                guard let p = previous, p.along <= 0, along >= 0, along > p.along,
                      abs(right - p.right) <= (along - p.along) * 0.4663 else { continue }
                let offset = p.right - p.along * (right - p.right) / (along - p.along)
                guard abs(offset) <= 24 else { continue }
                if let old = groups[lane.group]?[lane.number], abs(old.right) <= abs(offset) { continue }
                groups[lane.group, default: [:]][lane.number] = Target(number: lane.number, right: offset,
                                                                        width: lane.width, turnOnly: lane.turnOnly)
            }
        }
        let nearby = groups.compactMapValues { $0.values.map { abs($0.right) }.min() }.filter { $0.value <= 5 }
        guard let best = nearby.min(by: { $0.value < $1.value }),
              !nearby.contains(where: { $0.key != best.key && $0.value <= best.value + 2 }),
              let row = groups[best.key] else { return nil }
        return (best.key, Array(row.values))
    }
}
