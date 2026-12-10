import Foundation
import ParchmentKit

/// The web's `lib/transit/vehicle-tracks.ts`: a vehicle glides from where it is drawn to its latest fix over the gap
/// between fixes, then coasts on at a decaying, confidence-scaled speed. Prediction advances a high-water mark, so a
/// track is a reference type.
nonisolated enum VehicleTracks {
    /// The blend when a new fix arrives too soon after the last to time the glide by.
    static let transitionMs = 2000.0
    private static let decayTau = 20 / log(2.0)
    private static let maxCoastSec = 60.0
    /// Below this, a vehicle is standing (`MIN_DR_SPEED`).
    static let minSpeed = 0.5
    /// Coasting off-shape runs straight past corners, so it never gets full trust.
    private static let freeMaxConfidence = 0.5

    /// Realistic top speeds by GTFS route type, so GPS noise can't fling a streetcar down the tracks.
    static func maxSpeed(routeType: Int?) -> Double {
        switch routeType ?? 3 {
        case 0, 4: 14
        case 1: 36
        case 2: 45
        default: 25
        }
    }

    struct Sample: Equatable, Sendable {
        var point: Coordinates
        var timestampMs: Double
        var speed: Double?
        var heading: Double?
        var routeType: Int?
        var nextStopId: String?
        var nextStopArrivalMs: Double?

        var fix: VehicleMotion.Fix { VehicleMotion.Fix(point: point, timestampMs: timestampMs) }
    }

    /// A stop of the followed route, by the id a vehicle reports as its next.
    struct ShapeStop: Equatable, Sendable {
        var stopId: String
        var point: Coordinates
    }

    final class Track {
        enum Path {
            case constrained(Polyline)
            case free
        }

        let path: Path
        /// Distance along the shape, or the point in free space, the glide starts from and heads to.
        var fromDist: Double, targetDist: Double
        var from: Coordinates, target: Coordinates
        var transitionStartMs: Double
        var transitionDurationMs: Double
        var smoothedSpeed: Double
        var heading: Double?
        var lastSampleMs: Double
        /// Never drawn further back along the shape than this.
        var highWater: Double
        var confidence: Double
        var fixes: [VehicleMotion.Fix]

        init(path: Path, fromDist: Double = 0, targetDist: Double = 0, from: Coordinates, target: Coordinates, startMs: Double,
             durationMs: Double, speed: Double, heading: Double?, lastSampleMs: Double, highWater: Double = 0, confidence: Double,
             fixes: [VehicleMotion.Fix]) {
            self.path = path
            self.fromDist = fromDist
            self.targetDist = targetDist
            self.from = from
            self.target = target
            transitionStartMs = startMs
            transitionDurationMs = durationMs
            smoothedSpeed = speed
            self.heading = heading
            self.lastSampleMs = lastSampleMs
            self.highWater = highWater
            self.confidence = confidence
            self.fixes = fixes
        }
    }

    /// Integrated distance with exponential speed decay: d(t) = v₀·τ·(1 − e^(−t/τ)).
    private static func decayed(_ speed: Double, _ sec: Double) -> Double {
        guard speed >= minSpeed else { return 0 }
        return speed * decayTau * (1 - exp(-min(sec, maxCoastSec) / decayTau))
    }

    /// Glide over the gap between fixes, so the vehicle arrives as the next one does.
    private static func glideMs(_ sample: Sample, _ existing: Track) -> Double {
        let dt = (sample.timestampMs - existing.lastSampleMs) / 1000
        return dt > 2 ? dt * 1000 : transitionMs
    }

    static func constrained(_ existing: Track?, _ sample: Sample, shape: Polyline, now: Double, stops: [ShapeStop]) -> Track {
        let fixes = VehicleMotion.push(existing?.fixes ?? [], sample.fix)
        let pathFixes = fixes.map { VehicleMotion.PathFix(dist: shape.distance(along: $0.point), timestampMs: $0.timestampMs) }
        let newTarget = pathFixes[pathFixes.count - 1].dist
        let heading = shape.snap(sample.point).bearing
        let top = maxSpeed(routeType: sample.routeType)
        func track(from: Double, to: Double, duration: Double, speed: Double, highWater: Double, confidence: Double) -> Track {
            Track(path: .constrained(shape), fromDist: from, targetDist: to, from: sample.point, target: sample.point, startMs: now,
                  durationMs: duration, speed: speed, heading: heading, lastSampleMs: sample.timestampMs, highWater: highWater,
                  confidence: confidence, fixes: fixes)
        }
        guard let existing else {
            return track(from: newTarget, to: newTarget, duration: 0, speed: min(sample.speed ?? 0, top), highWater: newTarget, confidence: 0)
        }
        let current: Double = if case .constrained = existing.path { distance(existing, now) } else { shape.distance(along: predict(existing, now)) }
        let stopDist = sample.nextStopArrivalMs == nil ? nil : stopDistance(stops, id: sample.nextStopId, shape: shape)
        let arrival = stopDist.flatMap { d in
            sample.nextStopArrivalMs.flatMap { VehicleMotion.arrivalSpeed(toStop: d - newTarget, fixMs: sample.timestampMs, arrivalMs: $0) }
        }
        let speed = VehicleMotion.nextSpeed(previous: existing.smoothedSpeed, arrival: arrival, measured: VehicleMotion.measuredSpeed(pathFixes),
                                            feedReportsSpeed: (sample.speed ?? 0) > 0, maxSpeed: top)
        let correction = VehicleMotion.correction(newTarget - current)
        if correction != .glide {
            let settled = correction == .hold ? current : newTarget
            return track(from: settled, to: settled, duration: 0, speed: speed, highWater: settled, confidence: 0)
        }
        let highWater: Double = if case .constrained = existing.path { existing.highWater } else { current }
        return track(from: current, to: newTarget, duration: glideMs(sample, existing), speed: speed, highWater: highWater,
                     confidence: VehicleMotion.confidence(pathFixes))
    }

    static func free(_ existing: Track?, _ sample: Sample, now: Double) -> Track {
        let fixes = VehicleMotion.push(existing?.fixes ?? [], sample.fix)
        let top = maxSpeed(routeType: sample.routeType)
        let heading = sample.heading ?? existing?.heading
        func track(from: Coordinates, to: Coordinates, duration: Double, speed: Double, confidence: Double) -> Track {
            Track(path: .free, from: from, target: to, startMs: now, durationMs: duration, speed: speed, heading: heading,
                  lastSampleMs: sample.timestampMs, confidence: confidence, fixes: fixes)
        }
        guard let existing else {
            return track(from: sample.point, to: sample.point, duration: 0, speed: min(sample.speed ?? 0, top), confidence: 0)
        }
        let current = predict(existing, now)
        let pathFixes = VehicleMotion.alongTrack(fixes)
        let speed = VehicleMotion.nextSpeed(previous: existing.smoothedSpeed, arrival: nil, measured: VehicleMotion.measuredSpeed(pathFixes),
                                            feedReportsSpeed: (sample.speed ?? 0) > 0, maxSpeed: top)
        let progress = existing.heading.map { VehicleMotion.signedProgress(current, sample.point, heading: $0) } ?? 0
        let correction = VehicleMotion.correction(progress)
        if correction != .glide {
            let settled = correction == .hold ? current : sample.point
            return track(from: settled, to: settled, duration: 0, speed: speed, confidence: 0)
        }
        return track(from: current, to: sample.point, duration: glideMs(sample, existing), speed: speed,
                     confidence: min(VehicleMotion.confidence(pathFixes), freeMaxConfidence))
    }

    /// A stop's distance along the shape, by its id or either side of a direction suffix ("101N" and "101").
    static func stopDistance(_ stops: [ShapeStop], id: String?, shape: Polyline) -> Double? {
        guard let id, !stops.isEmpty,
              let stop = stops.first(where: { $0.stopId == id }) ?? stops.first(where: { id.hasPrefix($0.stopId) })
                ?? stops.first(where: { $0.stopId.hasPrefix(id) })
        else { return nil }
        return shape.distance(along: stop.point)
    }

    static func predict(_ track: Track, _ now: Double) -> Coordinates {
        switch track.path {
        case .constrained(let shape):
            return shape.point(at: shape.totalLength > 0 ? distance(track, now) / shape.totalLength : 0)
        case .free:
            let elapsed = now - track.transitionStartMs
            let speed = track.smoothedSpeed * track.confidence
            let ideal = speed >= minSpeed && track.heading != nil
                ? Geodesy.offset(track.target, meters: decayed(speed, elapsed / 1000), headingDeg: track.heading!)
                : track.target
            guard track.transitionDurationMs > 0, elapsed < track.transitionDurationMs else { return ideal }
            return Polyline.lerp(track.from, ideal, easeOut(elapsed / track.transitionDurationMs))
        }
    }

    /// Metres along the shape: the glide toward the fix, then the coast on from it, never backwards.
    static func distance(_ track: Track, _ now: Double) -> Double {
        guard case .constrained(let shape) = track.path else { return 0 }
        let elapsed = now - track.transitionStartMs
        if track.transitionDurationMs > 0, elapsed < track.transitionDurationMs {
            let dist = track.fromDist + (track.targetDist - track.fromDist) * elapsed / track.transitionDurationMs
            track.highWater = max(dist, track.highWater)
            return min(track.highWater, shape.totalLength)
        }
        let since = elapsed / 1000 - track.transitionDurationMs / 1000
        let speed = track.smoothedSpeed * track.confidence
        if since > 0, speed >= minSpeed, since < maxCoastSec {
            track.highWater = max(track.highWater, track.targetDist + decayed(speed, since))
        }
        return min(track.highWater, shape.totalLength)
    }

    private static func easeOut(_ u: Double) -> Double {
        u <= 0 ? 0 : u >= 1 ? 1 : 1 - pow(1 - u, 3)
    }
}

/// One track per vehicle, rebuilt from each poll and predicted every frame (`transit-vehicles-layer.ts`'s sample
/// watcher and tick, without the map).
nonisolated final class VehicleTrackSet {
    private static let maxBootstrapAgeMs = 120_000.0
    private static let stoppedMeters = 2.0
    private static let maxShapes = 100

    private var tracks: [String: VehicleTracks.Track] = [:]
    private var shapes: [String: Polyline] = [:]
    private var shapeOrder: [String] = []

    var ids: Set<String> { Set(tracks.keys) }

    func hasShape(feedId: String, routeId: String) -> Bool { shapes["\(feedId):\(routeId)"] != nil }

    /// A route's shape as `[lng, lat]` pairs; its vehicles snap to it from their next fix.
    func addShape(feedId: String, routeId: String, coordinates: [[Double]]) {
        let line = Polyline(coordinates.compactMap { $0.count >= 2 ? Coordinates(lat: $0[1], lng: $0[0]) : nil })
        guard line.points.count >= 2 else { return }
        let key = "\(feedId):\(routeId)"
        if shapes[key] == nil { shapeOrder.append(key) }
        shapes[key] = line
        while shapeOrder.count > Self.maxShapes { shapes[shapeOrder.removeFirst()] = nil }
    }

    /// Takes a poll's vehicles; returns the routes whose shapes are missing, as `feedId:routeId` pairs.
    @discardableResult
    func update(_ vehicles: [TransitVehiclePosition], now: Double, stops: [VehicleTracks.ShapeStop] = []) -> [(feedId: String, routeId: String)] {
        var missing: [(feedId: String, routeId: String)] = []
        var seen = Set<String>()
        for vehicle in vehicles {
            guard let sample = Self.sample(vehicle) else { continue }
            seen.insert(vehicle.vehicleId)
            var existing = tracks[vehicle.vehicleId]
            if let existing, existing.lastSampleMs == sample.timestampMs { continue }
            if let existing, let last = existing.fixes.last, Geodesy.distanceMeters(last.point, sample.point) < Self.stoppedMeters {
                existing.lastSampleMs = sample.timestampMs
                existing.fixes = VehicleMotion.push(existing.fixes, sample.fix)
                existing.confidence = 0
                continue
            }
            let shape = vehicle.routeId.flatMap { shapes["\(vehicle.feedId):\($0)"] }
            if existing == nil { existing = bootstrap(vehicle, sample, shape: shape, now: now, stops: stops) }
            if let shape {
                tracks[vehicle.vehicleId] = VehicleTracks.constrained(existing, sample, shape: shape, now: now, stops: stops)
            } else {
                if let routeId = vehicle.routeId, !missing.contains(where: { $0 == (vehicle.feedId, routeId) }) { missing.append((vehicle.feedId, routeId)) }
                tracks[vehicle.vehicleId] = VehicleTracks.free(existing, sample, now: now)
            }
        }
        tracks = tracks.filter { seen.contains($0.key) }
        return missing
    }

    func positions(now: Double) -> [String: Coordinates] { tracks.mapValues { VehicleTracks.predict($0, now) } }

    /// Whether any vehicle is still gliding or coasting at `now`, so frames are worth drawing.
    func isMoving(now: Double) -> Bool {
        tracks.values.contains { track in
            let elapsed = now - track.transitionStartMs
            return elapsed < track.transitionDurationMs
                || (track.smoothedSpeed * track.confidence >= VehicleTracks.minSpeed && elapsed / 1000 < 60 + track.transitionDurationMs / 1000)
        }
    }

    func clear() { tracks = [:] }

    /// The first sighting starts from the feed's previous snapshot when it's recent, so it moves before a second poll.
    private func bootstrap(_ vehicle: TransitVehiclePosition, _ sample: VehicleTracks.Sample, shape: Polyline?, now: Double,
                           stops: [VehicleTracks.ShapeStop]) -> VehicleTracks.Track? {
        guard let previous = vehicle.previousPosition,
              let at = vehicle.previousTimestamp.flatMap(ISODate.parse).map({ $0.timeIntervalSince1970 * 1000 }),
              sample.timestampMs - at < Self.maxBootstrapAgeMs
        else { return nil }
        let prior = VehicleTracks.Sample(point: Coordinates(lat: previous.lat, lng: previous.lng), timestampMs: at, routeType: sample.routeType)
        return shape.map { VehicleTracks.constrained(nil, prior, shape: $0, now: now, stops: stops) } ?? VehicleTracks.free(nil, prior, now: now)
    }

    private static func sample(_ v: TransitVehiclePosition) -> VehicleTracks.Sample? {
        guard let at = v.timestampMs else { return nil }
        return VehicleTracks.Sample(point: v.point, timestampMs: at, speed: v.speed, heading: v.bearing, routeType: v.routeType,
                                    nextStopId: v.nextStopId,
                                    nextStopArrivalMs: v.nextStopArrival.flatMap(ISODate.parse).map { $0.timeIntervalSince1970 * 1000 })
    }
}
