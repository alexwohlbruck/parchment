import Foundation
import ParchmentKit

// 18d's recorder rules as pure functions: which fixes to keep, when the user is staying somewhere, the Overland
// feature Dawarich receives, and what an upload's answer means.

nonisolated enum RecordingMode: String, Codable, Sendable, CaseIterable {
    /// Places and routes: stays, plus GPS while moving.
    case routes
    /// Places only: stays and coarse large moves.
    case places
}

nonisolated enum RecordingActivity: String, Sendable {
    case stationary, walking, running, cycling, driving, unknown
}

/// One location fix as the recorder sees it.
nonisolated struct RecordingFix: Equatable, Sendable {
    var time: Date
    var lat: Double
    var lng: Double
    var accuracy: Double
    var altitude: Double?
    var verticalAccuracy: Double?
    var speed: Double?
    var course: Double?

    var coordinates: Coordinates { Coordinates(lat: lat, lng: lng) }
}

nonisolated enum Thinning {
    /// Fixes older than this at delivery come from the cache.
    static let maxAge: TimeInterval = 10

    /// Keeps a fix that is accurate and new, and has moved enough, turned, or waited a minute since the last kept one.
    static func keep(_ fix: RecordingFix, after last: RecordingFix?, activity: RecordingActivity, mode: RecordingMode) -> Bool {
        guard fix.accuracy >= 0, fix.accuracy <= (mode == .places ? 200 : 50) else { return false }
        guard let last else { return true }
        guard fix.time > last.time else { return false }
        let moved = Geodesy.distanceMeters(last.coordinates, fix.coordinates)
        let elapsed = fix.time.timeIntervalSince(last.time)
        let (distance, interval) = threshold(activity)
        if moved >= distance && elapsed >= interval { return true }
        if let a = fix.course, let b = last.course, turn(a, b) >= 30, moved >= 5 { return true }
        return elapsed >= 60 && moved >= fix.accuracy
    }

    static func isStale(_ fix: RecordingFix, now: Date) -> Bool {
        now.timeIntervalSince(fix.time) > maxAge
    }

    private static func threshold(_ activity: RecordingActivity) -> (Double, TimeInterval) {
        switch activity {
        case .walking, .running: (15, 5)
        case .cycling: (25, 4)
        case .driving, .unknown, .stationary: (50, 3)
        }
    }

    private static func turn(_ a: Double, _ b: Double) -> Double {
        let d = abs(a - b).truncatingRemainder(dividingBy: 360)
        return d > 180 ? 360 - d : d
    }
}

/// Stays from location alone, for when motion isn't allowed: five minutes of fixes within 100 m of their centre
/// begin one, and a fix past 150 m ends it.
nonisolated struct StayDetector: Sendable {
    static let radius = 100.0
    static let exitRadius = 150.0
    static let dwell: TimeInterval = 5 * 60

    enum Event: Equatable, Sendable {
        case arrived(Coordinates, at: Date)
        case departed(Coordinates, at: Date)
    }

    private(set) var stay: (center: Coordinates, since: Date)?
    private var window: [RecordingFix] = []

    var isStaying: Bool { stay != nil }

    mutating func add(_ fix: RecordingFix) -> Event? {
        if let stay {
            guard Geodesy.distanceMeters(stay.center, fix.coordinates) > Self.exitRadius else { return nil }
            self.stay = nil
            window = [fix]
            return .departed(stay.center, at: fix.time)
        }
        window.append(fix)
        var center = Self.centroid(window)
        while window.count > 1, window.contains(where: { Geodesy.distanceMeters(center, $0.coordinates) > Self.radius }) {
            window.removeFirst()
            center = Self.centroid(window)
        }
        guard let first = window.first, fix.time.timeIntervalSince(first.time) >= Self.dwell else { return nil }
        stay = (center, first.time)
        return .arrived(center, at: first.time)
    }

    private static func centroid(_ fixes: [RecordingFix]) -> Coordinates {
        let n = Double(fixes.count)
        return Coordinates(lat: fixes.map(\.lat).reduce(0, +) / n, lng: fixes.map(\.lng).reduce(0, +) / n)
    }
}

/// The battery as the feature reports it.
nonisolated struct RecordingBattery: Equatable, Sendable {
    enum State: String, Sendable { case unknown, charging, full, unplugged }
    var state: State
    /// 0–1, nil when unknown.
    var level: Double?
}

/// The Overland feature Dawarich keeps, field for field, with unknown values left out.
nonisolated enum OverlandFeature {
    static func encode(_ fix: RecordingFix, motion: RecordingActivity?, battery: RecordingBattery?, deviceId: String) -> JSONValue {
        var properties: [String: JSONValue] = [
            "timestamp": .string(fix.time.formatted(Date.ISO8601FormatStyle())),
            "horizontal_accuracy": .number(rounded(fix.accuracy, 1)),
            "device_id": .string(deviceId),
        ]
        if let altitude = fix.altitude { properties["altitude"] = .number(rounded(altitude, 1)) }
        if let v = fix.verticalAccuracy, v >= 0 { properties["vertical_accuracy"] = .number(rounded(v, 1)) }
        if let speed = fix.speed, speed >= 0 { properties["speed"] = .number(rounded(speed, 2)) }
        if let course = fix.course, course >= 0 { properties["course"] = .number(rounded(course, 1)) }
        if let motion, motion != .unknown { properties["motion"] = .array([.string(motion.rawValue)]) }
        if let battery {
            properties["battery_state"] = .string(battery.state.rawValue)
            if let level = battery.level, level >= 0 { properties["battery_level"] = .number(rounded(level, 2)) }
        }
        return .object([
            "type": .string("Feature"),
            "geometry": .object(["type": .string("Point"), "coordinates": .array([.number(rounded(fix.lng, 5)), .number(rounded(fix.lat, 5))])]),
            "properties": .object(properties),
        ])
    }

    /// `parchment-ios-` and the first 8 hex characters of the device id; never the device's name.
    static func deviceId(_ id: String) -> String {
        "parchment-ios-" + String(id.lowercased().filter(\.isHexDigit).prefix(8))
    }

    private static func rounded(_ value: Double, _ places: Int) -> Double {
        let scale = pow(10, Double(places))
        return (value * scale).rounded() / scale
    }
}

/// What Dawarich's answer to a batch means for the queue.
nonisolated enum RecordingUpload {
    enum Outcome: Equatable, Sendable {
        case saved
        /// Network, timeout, 5xx or 429: stays queued.
        case retry
        /// 401: a bad key or the points limit.
        case refused
        /// 422: one point's timestamp is bad.
        case split
        case failed
    }

    static func outcome(status: Int) -> Outcome {
        switch status {
        case 200..<300: .saved
        case 401: .refused
        case 422: .split
        case 429, 500...: .retry
        default: .failed
        }
    }

    /// Whether the buffer should become a batch now.
    static func isDue(count: Int, oldest: Date?, now: Date) -> Bool {
        guard count > 0 else { return false }
        if count >= 100 { return true }
        guard let oldest else { return false }
        return now.timeIntervalSince(oldest) >= 15 * 60
    }

    static let batchSize = 500
    static let retentionDays = 14
    static let retentionPoints = 100_000
}
