import Foundation

// The web's `lib/guidance/alight-watch.ts`: notices a rider has left the vehicle at the alighting stop, so guidance can
// move on to what comes next without being told.

public nonisolated struct AlightSignals: Equatable, Sendable {
    public var nowMs: Double
    /// Riding, at the alighting stop as GPS sees it or as a dwell or fix confirmed.
    public var alighting = false
    /// A precise fix off the line beside the alighting stop, at walking pace.
    public var offLine = false
    /// The pedometer counts a steady walk.
    public var walking = false

    public init(nowMs: Double, alighting: Bool = false, offLine: Bool = false, walking: Bool = false) {
        self.nowMs = nowMs
        self.alighting = alighting
        self.offLine = offLine
        self.walking = walking
    }
}

public nonisolated struct AlightWatch: Sendable {
    public init() {}

    /// Off the line beside the stop this long: out of the vehicle.
    public static let offLineMs = 5_000.0
    /// Walking at the stop this long: off and heading out.
    public static let walkingMs = 8_000.0
    /// At the stop this long, as a dwell or GPS confirms: the rider is off.
    public static let atStopMs = 90_000.0

    private static let preciseAccuracy = 50.0
    private static let offLineMeters = 40.0
    /// How far along the line from the alighting stop a fix still counts as beside it.
    private static let besideStopMeters = 300.0
    private static let walkingSpeed = 3.0
    private static let recentMs = 10_000.0

    private enum Signal { case alighting, offLine, walking }

    private var since: [Signal: Double] = [:]

    /// Whether `fix` puts the rider off the line beside the alighting stop at `alightS`.
    public static func offLineNear(_ fix: RideFix?, speed: Double?, alightS: Double, nowMs: Double) -> Bool {
        guard let fix, nowMs - fix.t <= recentMs, fix.accuracy <= preciseAccuracy, (speed ?? 0) <= walkingSpeed else { return false }
        return fix.offset > fix.accuracy + offLineMeters && abs(alightS - fix.s) <= besideStopMeters
    }

    /// True once the rider is judged off the vehicle.
    public mutating func update(_ signals: AlightSignals) -> Bool {
        let offLine = held(.offLine, signals.offLine, signals.nowMs)
        let alighting = held(.alighting, signals.alighting, signals.nowMs)
        let walking = held(.walking, signals.alighting && signals.walking, signals.nowMs)
        return offLine >= Self.offLineMs || walking >= Self.walkingMs || alighting >= Self.atStopMs
    }

    private mutating func held(_ signal: Signal, _ on: Bool, _ nowMs: Double) -> Double {
        guard on else {
            since[signal] = nil
            return 0
        }
        let start = since[signal] ?? nowMs
        since[signal] = start
        return nowMs - start
    }

    public mutating func reset() {
        since = [:]
    }
}
