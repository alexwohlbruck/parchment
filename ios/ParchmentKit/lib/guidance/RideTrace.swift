import Foundation

// A ride as the estimator saw it, one JSON object per line, so a real subway ride can be replayed in a test. Android
// writes and reads the same format (RideTrace.kt).

/// One estimator tick: the observation, and the feed's latest calls for the run when it had them.
public nonisolated struct RideTick: Equatable, Sendable {
    public var observation: RideObservation
    public var calls: [String: Double]?
    public var known: Set<String>

    public init(observation: RideObservation, calls: [String: Double]? = nil, known: Set<String> = []) {
        self.observation = observation
        self.calls = calls
        self.known = known
    }
}

public nonisolated enum RideTraceEvent: Equatable, Sendable {
    case motion(MotionSample)
    case tick(RideTick)
}

public nonisolated struct RideTrace: Equatable, Sendable {
    public var stops: [RideStop]
    public var start: (s: Double, t: Double)
    public var realtime: Bool
    /// In the order they happened.
    public var events: [RideTraceEvent]

    public static func == (a: RideTrace, b: RideTrace) -> Bool {
        a.stops == b.stops && a.start == b.start && a.realtime == b.realtime && a.events == b.events
    }
}

/// Writes a ride's trace through `write`, a line at a time, and calls `finish` once the ride is over.
public nonisolated final class RideTraceRecorder {
    private let write: (String) -> Void
    private let finish: () -> Void

    public init(write: @escaping (String) -> Void, finish: @escaping () -> Void = {}) {
        self.write = write
        self.finish = finish
    }

    public func end() { finish() }

    public func begin(_ stops: [RideStop], start: (s: Double, t: Double), realtime: Bool) {
        emit([
            "type": "ride", "realtime": realtime, "start": ["s": start.s, "t": start.t],
            "stops": stops.map { stop -> [String: Any] in
                var row: [String: Any] = ["key": stop.key, "name": stop.name, "s": stop.s]
                row["time"] = stop.timeMs
                row["departure"] = stop.departureMs
                return row
            },
        ])
    }

    public func motion(_ sample: MotionSample) {
        var row: [String: Any] = ["type": "motion", "t": sample.t, "a": Self.vec(sample.accelWithGravity), "r": Self.vec(sample.rotationRate)]
        row["p"] = sample.pressure
        emit(row)
    }

    public func tick(_ tick: RideTick) {
        let o = tick.observation
        var row: [String: Any] = ["type": "tick", "now": o.now]
        row["still"] = o.still
        row["fix"] = o.fix.map(Self.fix)
        row["vehicle"] = o.vehicle.map(Self.fix)
        row["stop"] = o.vehicleStop.map { ["t": $0.t, "stop": $0.stop, "status": $0.status.rawValue] as [String: Any] }
        if let calls = tick.calls {
            row["calls"] = calls
            row["known"] = tick.known.sorted()
        }
        emit(row)
    }

    private func emit(_ object: [String: Any]) {
        guard let data = try? JSONSerialization.data(withJSONObject: object, options: [.sortedKeys]),
              let line = String(data: data, encoding: .utf8) else { return }
        write(line)
    }

    private static func vec(_ v: Vec3) -> [Double] { [v.x, v.y, v.z] }

    private static func fix(_ f: RideFix) -> [String: Any] { ["t": f.t, "s": f.s, "accuracy": f.accuracy, "offset": f.offset] }
}

public nonisolated extension RideTrace {
    /// A trace `RideTraceRecorder` wrote, or nil without its header. Lines it can't read are skipped.
    static func decode(_ lines: some Sequence<String>) -> RideTrace? {
        var header: [String: Any]?
        var events: [RideTraceEvent] = []
        for line in lines {
            guard let data = line.data(using: .utf8),
                  let o = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] else { continue }
            switch o["type"] as? String {
            case "ride":
                header = o
            case "motion":
                guard let t = o["t"] as? Double, let a = vec(o["a"]) else { continue }
                events.append(.motion(MotionSample(t: t, accelWithGravity: a, rotationRate: vec(o["r"]) ?? Vec3(x: 0, y: 0, z: 0),
                                                   pressure: o["p"] as? Double)))
            case "tick":
                guard let now = o["now"] as? Double else { continue }
                let report = (o["stop"] as? [String: Any]).flatMap { r -> RideVehicleStop? in
                    guard let t = r["t"] as? Double, let stop = r["stop"] as? String,
                          let status = (r["status"] as? String).flatMap(VehicleStopStatus.init(rawValue:)) else { return nil }
                    return RideVehicleStop(t: t, stop: stop, status: status)
                }
                let observation = RideObservation(now: now, fix: fix(o["fix"]), still: o["still"] as? Bool, vehicle: fix(o["vehicle"]),
                                                  vehicleStop: report)
                events.append(.tick(RideTick(observation: observation, calls: o["calls"] as? [String: Double],
                                             known: Set(o["known"] as? [String] ?? []))))
            default:
                continue
            }
        }
        guard let header, let start = header["start"] as? [String: Any], let s = start["s"] as? Double, let t = start["t"] as? Double,
              let rows = header["stops"] as? [[String: Any]] else { return nil }
        let stops = rows.compactMap { row -> RideStop? in
            guard let key = row["key"] as? String, let s = row["s"] as? Double else { return nil }
            return RideStop(key: key, name: row["name"] as? String ?? "", s: s, timeMs: row["time"] as? Double, departureMs: row["departure"] as? Double)
        }
        return RideTrace(stops: stops, start: (s, t), realtime: header["realtime"] as? Bool ?? false, events: events)
    }

    private static func vec(_ value: Any?) -> Vec3? {
        guard let v = value as? [Double], v.count == 3 else { return nil }
        return Vec3(x: v[0], y: v[1], z: v[2])
    }

    private static func fix(_ value: Any?) -> RideFix? {
        guard let o = value as? [String: Any], let t = o["t"] as? Double, let s = o["s"] as? Double, let accuracy = o["accuracy"] as? Double
        else { return nil }
        return RideFix(t: t, s: s, accuracy: accuracy, offset: o["offset"] as? Double ?? 0)
    }

    /// Runs the trace back through the estimator as the app drives it: motion into the same stillness detector the
    /// guidance engine uses, and the feed's calls applied before each tick. A trace without motion replays the
    /// stillness it recorded.
    func replay() -> [RideEstimate] {
        let estimator = RideEstimator(stops, start: start, realtime: realtime)
        var stillness = StillnessDetector()
        var sensed = false
        return events.compactMap { event in
            switch event {
            case .motion(let sample):
                sensed = true
                stillness.push(sample)
                return nil
            case .tick(let tick):
                if let calls = tick.calls { estimator.retime(calls, known: tick.known, now: tick.observation.now) }
                var observation = tick.observation
                if sensed { observation.still = stillness.isStill() }
                return estimator.update(observation)
            }
        }
    }
}
