import Foundation

/// One kept fix of a Backtrack recording (31n). Seconds since 1970.
public nonisolated struct BacktrackFix: Codable, Equatable, Sendable {
    public var lat: Double
    public var lng: Double
    public var altitude: Double?
    public var t: Double

    public init(lat: Double, lng: Double, altitude: Double? = nil, t: Double) {
        self.lat = lat
        self.lng = lng
        self.altitude = altitude
        self.t = t
    }

    public var coordinates: Coordinates { Coordinates(lat: lat, lng: lng) }
}

/// The path walked since *Record my path*, kept only on the watch and gone 24 hours after recording stops.
public nonisolated struct BacktrackPath: Codable, Equatable, Sendable {
    public static let interval = 5.0
    public static let minDistance = 10.0
    public static let maxAccuracy = 50.0
    public static let keepFor: TimeInterval = 24 * 3600

    public var fixes: [BacktrackFix] = []
    public var startedAt: Double
    public var stoppedAt: Double?

    public init(startedAt: Double) {
        self.startedAt = startedAt
    }

    public var isRecording: Bool { stoppedAt == nil }
    public var line: [Coordinates] { fixes.map(\.coordinates) }
    public var canRetrace: Bool { fixes.count >= 2 && Backtrack.length(line) >= Self.minDistance * 2 }

    /// Keeps a fix every 5 s that has moved 10 m, and none worse than 50 m. True when it was kept.
    @discardableResult
    public mutating func record(_ fix: BacktrackFix, accuracy: Double) -> Bool {
        guard isRecording, accuracy <= Self.maxAccuracy else { return false }
        if let last = fixes.last {
            guard fix.t - last.t >= Self.interval, Geodesy.distanceMeters(last.coordinates, fix.coordinates) >= Self.minDistance else { return false }
        }
        fixes.append(fix)
        return true
    }

    public func isExpired(now: Double) -> Bool {
        stoppedAt.map { now - $0 >= Self.keepFor } ?? false
    }

    /// The way back: the recording reversed and simplified, ending where it started.
    public var retrace: [Coordinates] { Backtrack.simplify(line.reversed()) }

    /// Heights along the way back, when the fixes carried them.
    public var retraceProfile: RouteElevation? {
        let heights = fixes.compactMap { fix in fix.altitude.map { (fix.coordinates, $0) } }
        guard heights.count == fixes.count else { return nil }
        return RouteElevation.sampled(heights.reversed())
    }
}

/// Turning a recorded path into a route 31k's engine guides along, with a turn at every bend over 45°.
public nonisolated enum Backtrack {
    public static let tolerance = 5.0
    public static let bendDegrees = 45.0
    public static let sharpDegrees = 135.0
    /// Bends are measured over this far either side, so GPS jitter at a corner doesn't read as two turns.
    public static let reach = 15.0
    public static let minBendGap = 20.0
    public static let walkingSpeed = 1.3

    public struct Bend: Equatable, Sendable {
        public var index: Int
        /// Signed: right is positive.
        public var degrees: Double

        /// The maneuver's modifier: `left`, `right`, `sharp-left` or `sharp-right`.
        public var modifier: String {
            let side = degrees > 0 ? "right" : "left"
            return abs(degrees) >= Backtrack.sharpDegrees ? "sharp-\(side)" : side
        }
    }

    /// Douglas–Peucker at `tolerance` metres.
    public static func simplify(_ line: [Coordinates], tolerance: Double = tolerance) -> [Coordinates] {
        guard let first = line.first else { return [] }
        let worldMetres = 2 * Double.pi * Geodesy.earthRadiusMeters * cos(first.lat * .pi / 180)
        return RouteThinning.thin(line, tolerance: tolerance / worldMetres)
    }

    public static func length(_ line: [Coordinates]) -> Double {
        zip(line, line.dropFirst()).reduce(0) { $0 + Geodesy.distanceMeters($1.0, $1.1) }
    }

    public static func bends(_ line: [Coordinates]) -> [Bend] {
        guard line.count >= 3 else { return [] }
        var along = [0.0]
        for i in 1..<line.count { along.append(along[i - 1] + Geodesy.distanceMeters(line[i - 1], line[i])) }
        var found: [Bend] = []
        for i in 1..<(line.count - 1) {
            let before = line.indices.last { along[$0] <= along[i] - reach } ?? 0
            let after = line.indices.first { along[$0] >= along[i] + reach } ?? line.count - 1
            let turn = signedTurn(Geodesy.bearingDeg(line[before], line[i]), Geodesy.bearingDeg(line[i], line[after]))
            guard abs(turn) >= bendDegrees else { continue }
            if let last = found.last, along[i] - along[last.index] < minBendGap {
                if abs(turn) > abs(last.degrees) { found[found.count - 1] = Bend(index: i, degrees: turn) }
                continue
            }
            found.append(Bend(index: i, degrees: turn))
        }
        return found
    }

    /// The planner's instruction objects for `line`: a start, a turn at each bend, then the end. `word` turns a
    /// maneuver key (`straight`, `left`, `sharp-right`, `arrive`) into the words shown.
    public static func instructions(_ line: [Coordinates], word: (String) -> String) -> [JSONValue] {
        guard line.count >= 2 else { return [] }
        var along = [0.0]
        for i in 1..<line.count { along.append(along[i - 1] + Geodesy.distanceMeters(line[i - 1], line[i])) }
        let stops: [(index: Int, type: String, modifier: String?, key: String)] =
            [(0, "start", nil, "straight")] + bends(line).map { ($0.index, "turn", $0.modifier, $0.modifier) } + [(line.count - 1, "destination", nil, "arrive")]
        return stops.enumerated().map { n, stop in
            let distance = n + 1 < stops.count ? along[stops[n + 1].index] - along[stop.index] : 0
            var object: [String: JSONValue] = [
                "type": .string(stop.type), "text": .string(word(stop.key)), "distance": .number(distance),
                "duration": .number(distance / walkingSpeed),
                "coordinate": .object(["lat": .number(line[stop.index].lat), "lng": .number(line[stop.index].lng)]),
            ]
            if let modifier = stop.modifier { object["modifier"] = .string(modifier) }
            return .object(object)
        }
    }

    /// One walking segment along `line`, as guidance takes a planned leg.
    public static func segment(_ line: [Coordinates], id: String, now: Date = .now, word: (String) -> String) -> TimelineSegment {
        let distance = length(line)
        let duration = distance / walkingSpeed
        return TimelineSegment(id: id, legIndex: 0, mode: "walking", vehicleType: "walking", startTime: now, endTime: now.addingTimeInterval(duration),
                               duration: duration, distance: distance, geometry: line,
                               raw: ["mode": .string("walking"), "instructions": .array(instructions(line, word: word))])
    }

    private static func signedTurn(_ from: Double, _ to: Double) -> Double {
        var d = (to - from).truncatingRemainder(dividingBy: 360)
        if d > 180 { d -= 360 }
        if d <= -180 { d += 360 }
        return d
    }
}
