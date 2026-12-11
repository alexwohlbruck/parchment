import Foundation

// The web's `lib/guidance/handoff.ts`: the moment one segment of a leg gives way to the next, what to tell the
// traveller, and when.

nonisolated struct HandoffSegment: Equatable, Sendable {
    var mode: String
    var ownership: String?
    var duration: Double?
    var endLabel: String?
    var stationName: String?
    var toStationName: String?
    var availableDocks: Int?
}

nonisolated enum HandoffKind: String, Equatable, Sendable {
    case park
    case lockBike = "lock-bike"
    case dockBike = "dock-bike"
    case unlockBike = "unlock-bike"
    case getInCar = "get-in-car"
    case getOnBike = "get-on-bike"
    case `continue`
}

nonisolated struct Handoff: Equatable, Sendable {
    /// Index of the segment being left.
    var from: Int
    var kind: HandoffKind
    var nextMode: String
    /// Planned seconds of the segment that follows.
    var nextDuration: Double
    /// Where the next segment ends, when the planner named it.
    var nextEnd: String?
    var station: String?
    var docks: Int?
}

nonisolated enum Handoffs {
    /// After this long at walking pace, a drive or ride is over even short of its end.
    static let stoppedHandoffSec = 20.0
    private static let stoppedSpeed = 2.0
    private static let stoppedWithinMeters = 300.0

    private static func kind(_ from: HandoffSegment, _ to: HandoffSegment) -> HandoffKind {
        let fromMode = TravelMode.canonical(from.mode), toMode = TravelMode.canonical(to.mode)
        if fromMode == "driving" { return .park }
        if fromMode == "cycling" { return from.ownership == "shared" ? .dockBike : .lockBike }
        if toMode == "cycling" { return to.ownership == "shared" ? .unlockBike : .getOnBike }
        if toMode == "driving" { return .getInCar }
        return .continue
    }

    static func describe(_ segments: [HandoffSegment], from: Int) -> Handoff? {
        guard segments.indices.contains(from), segments.indices.contains(from + 1) else { return nil }
        let current = segments[from], next = segments[from + 1]
        let kind = kind(current, next)
        let shared = kind == .dockBike ? current : kind == .unlockBike ? next : nil
        return Handoff(
            from: from, kind: kind, nextMode: next.mode, nextDuration: next.duration ?? 0, nextEnd: next.endLabel,
            station: kind == .dockBike ? shared?.toStationName ?? shared?.stationName : shared?.stationName,
            docks: kind == .dockBike ? shared?.availableDocks : nil
        )
    }

    /// The handoff due at this position: near the end of a segment that isn't the last, or once a drive or ride has
    /// stopped at walking pace close to its end.
    static func due(_ route: NavRoute, _ puck: PuckState, _ segments: [HandoffSegment], slowForSec: Double) -> Handoff? {
        guard let segment = route.segment(at: puck.s), segment.index < route.segments.count - 1 else { return nil }
        let left = segment.endDistance - puck.s
        let stopped = segment.mode != "walking" && slowForSec >= stoppedHandoffSec && left <= stoppedWithinMeters
        if left > ModeProfile.of(segment.mode).handoffRadius && !stopped { return nil }
        // Live transit guidance owns the stop: waiting, boarding and getting off.
        let next = segments.indices.contains(segment.index + 1) ? segments[segment.index + 1] : nil
        if segment.mode == "transit" || next?.mode == "transit" { return nil }
        return describe(segments, from: segment.index)
    }

    /// How long the traveller has been at walking pace.
    static func slowDuration(_ previous: Double, speed: Double, dtSec: Double) -> Double {
        speed < stoppedSpeed ? previous + dtSec : 0
    }

    /// What becomes of the handoff card this tick. A card no longer due was answered by moving on (`settle` its
    /// segment); a due one not yet settled is shown and read out.
    static func transition(shown: Handoff?, due: Handoff?, settled: Set<Int>) -> (settle: Int?, show: Handoff?) {
        let settle = shown.flatMap { shown in due == nil || due?.from != shown.from ? shown.from : nil }
        let stillShown = settle == nil ? shown : nil
        let show = due.flatMap { due in stillShown == nil && !settled.contains(due.from) ? due : nil }
        return (settle, show)
    }
}

nonisolated extension HandoffSegment {
    init(_ segment: TimelineSegment) {
        let shared = segment.sharedMobilityDetails
        self.init(
            mode: segment.mode, ownership: segment.ownership, duration: segment.duration,
            endLabel: (segment.end ?? segment.raw["end"])?["label"]?.stringValue,
            stationName: shared?["stationName"]?.stringValue, toStationName: shared?["toStationName"]?.stringValue,
            availableDocks: shared?["availableDocks"]?.numberValue.map { Int($0) }
        )
    }
}
