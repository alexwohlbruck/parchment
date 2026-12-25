import Foundation

// The web's `lib/guidance/announcements.ts`: when to speak. Each maneuver gets up to three prompts whose lead distances
// grow with speed. Hazard and border prompts come with 14f.

public nonisolated enum AnnouncementPhase: String, Equatable, Sendable {
    case prepare, approach, now, `continue`
}

public nonisolated struct ManeuverPrompt: Equatable, Sendable {
    public var phase: AnnouncementPhase
    public var step: NavStep
    public var distance: Double
    public var then: NavStep?
    /// A crosswalk on the road being turned onto.
    public var pedestrians = false

    public init(phase: AnnouncementPhase, step: NavStep, distance: Double, then: NavStep? = nil, pedestrians: Bool = false) {
        self.phase = phase
        self.step = step
        self.distance = distance
        self.then = then
        self.pedestrians = pedestrians
    }
}

public nonisolated struct StartPrompt: Equatable, Sendable {
    public var heading: Cardinal
    public var road: String?
    public var step: NavStep?
    public var then: NavStep?
}

/// Where to stand for the ride being waited for, and the time to walk there first.
public nonisolated struct BoardingCue: Equatable, Sendable {
    public var section: String
    public var target: StationGuidance.BoardingTarget?
    public var waitSeconds: Double?
}

public nonisolated struct TransitPrompt: Equatable, Sendable {
    public var event: TransitEvent
    public var line: String
    public var headsign: String?
    public var direction: String?
    public var stop: String
    public var boarding: BoardingCue?
}

public nonisolated enum Announcement: Equatable, Sendable {
    case maneuver(ManeuverPrompt)
    case hazard(NavHazard, distance: Double)
    case arrive(distance: Double, side: RoadSide?)
    case arrived(side: RoadSide?)
    case start(StartPrompt)
    case reroute
    case turnAround(heading: Cardinal, road: String?)
    case handoff(Handoff)
    /// A step inside a station, read as its card words it.
    case stationStep(text: String)
    case transit(TransitPrompt)
    /// `vehicle` names the mode, as in "Which train are you on?".
    case vehicleQuestion(vehicle: String)
    /// Heading for another bike share station instead.
    case dockSwitch(station: String)

    /// Turn prompts and station steps are guidance; everything else is an alert, spoken in "alerts only" too.
    public var isAlert: Bool {
        switch self {
        case .maneuver, .stationStep: false
        default: true
        }
    }

    public var maneuver: ManeuverPrompt? {
        if case .maneuver(let prompt) = self { prompt } else { nil }
    }
}

public nonisolated struct LeadDistances: Equatable, Sendable {
    /// Nil on foot, where a turn a couple of minutes off isn't worth mentioning.
    public var prepare: Double?
    public var approach: Double
    public var now: Double
}

public nonisolated final class Announcer {
    /// Seconds an announcement takes to say, given the seconds available when known.
    public typealias SpeechSeconds = (_ announcement: Announcement, _ availableSec: Double?) -> Double

    private static let prepareSec = 115.0
    private static let approachSec = 22.0
    public static let minNowMeters = 12.0
    private static let continueOverMeters = 2000.0
    /// On foot a long block or two already earns a "continue for N blocks".
    private static let walkContinueOverMeters = 400.0
    /// Early prompts wait this long after the previous maneuver, so they don't talk over it.
    private static let minGapSec = 8.0

    public private(set) var route: NavRoute
    private let destination: Coordinates?
    private let speechSeconds: SpeechSeconds
    private var fired = Set<String>()
    private var lastStepIndex = -1
    private var speechUntil = 0.0

    public init(_ route: NavRoute, destination: Coordinates?, speechSeconds: @escaping SpeechSeconds = { _, _ in 4 }) {
        self.route = route
        self.destination = destination
        self.speechSeconds = speechSeconds
    }

    public static func leadDistances(mode: String, speed: Double) -> LeadDistances {
        let v = max(ModeProfile.of(mode).baseSpeed, speed)
        return LeadDistances(
            prepare: mode == "walking" ? nil : v * prepareSec,
            approach: v * approachSec,
            now: max(minNowMeters, v * min((3.6 * v).squareRoot(), 8))
        )
    }

    /// Which side of the road the destination is on, from the route's last bearing.
    public static func destinationSide(_ route: NavRoute, _ destination: Coordinates?) -> RoadSide? {
        guard let destination, route.points.count >= 2 else { return nil }
        let end = route.point(at: route.length)
        let offset = Bearing.delta(route.bearing(at: route.length), Geodesy.bearingDeg(end, destination))
        if abs(offset) < 20 || abs(offset) > 160 { return nil }
        return offset > 0 ? .right : .left
    }

    public func setRoute(_ route: NavRoute) {
        self.route = route
        fired.removeAll()
        lastStepIndex = -1
        speechUntil = 0
    }

    private func once(_ key: String) -> Bool {
        fired.insert(key).inserted
    }

    private func step(_ index: Int) -> NavStep? {
        route.steps.indices.contains(index) ? route.steps[index] : nil
    }

    /// The opening instruction, said straight away and once per route.
    public func start() -> Announcement? {
        guard route.points.count >= 2, once("start") else { return nil }
        let step = route.steps.first { $0.startDistance <= Self.minNowMeters }
        if let next = self.step(1) { fired.insert("continue:\(next.index)") }
        let road: String? = if let step, case .named(let name, _) = GuidanceDisplay.roadPastTurn(route, step) { name } else { nil }
        var initial = Announcement.start(StartPrompt(heading: Cardinal(bearing: route.bearing(at: 0)), road: road, step: step))
        combine(&initial, s: 0, speed: ModeProfile.of(GuidanceDisplay.travelMode(route, 0)).baseSpeed)
        return initial
    }

    private func cover(_ step: NavStep) {
        for phase in ["continue", "prepare", "approach", "now"] { fired.insert("\(phase):\(step.index)") }
    }

    /// Chains a following maneuver that comes up before this prompt could finish, and holds early prompts until it has.
    private func combine(_ announcement: inout Announcement, s: Double, speed: Double) {
        let own: NavStep?
        let early: Bool
        switch announcement {
        case .start(let start): (own, early) = (start.step, false)
        case .maneuver(let prompt): (own, early) = (prompt.step, prompt.phase != .now)
        default: return
        }
        let v = speed > 0.5 ? speed : ModeProfile.of(GuidanceDisplay.travelMode(route, s)).baseSpeed
        let next = step((own?.index ?? 0) + 1)
        let deadline = early ? own : next
        let seconds = speechSeconds(announcement, deadline.map { ($0.startDistance - s) / v }) + 2
        if !early, let next, next.instruction.kind != .arrive, next.segmentIndex == own?.segmentIndex,
           next.startDistance - s - Self.leadDistances(mode: GuidanceDisplay.travelMode(route, s), speed: v).now <= v * seconds {
            switch announcement {
            case .start(var start):
                start.then = next
                announcement = .start(start)
            case .maneuver(var prompt):
                prompt.then = next
                announcement = .maneuver(prompt)
            default: break
            }
            cover(next)
        }
        speechUntil = s + v * (speechSeconds(announcement, nil) + 2)
    }

    /// Prompts due at this puck position, in speaking order.
    public func update(_ puck: PuckState) -> [Announcement] {
        var due: [Announcement] = []
        let mode = GuidanceDisplay.travelMode(route, puck.s)
        let lead = Self.leadDistances(mode: mode, speed: puck.speed)
        let side = Self.destinationSide(route, destination)

        if route.length - puck.s <= Self.minNowMeters * 2 {
            if once("arrived") { due.append(.arrived(side: side)) }
            return due
        }

        guard let next = step(puck.stepIndex + 1) else { return due }
        let distance = next.startDistance - puck.s
        let arriving = next.instruction.kind == .arrive
        let stepStart = step(puck.stepIndex)?.startDistance ?? 0
        let stepLength = next.startDistance - stepStart
        let settled = puck.s - stepStart >= min(Self.minGapSec * max(1, puck.speed), stepLength / 3)

        if puck.stepIndex != lastStepIndex {
            lastStepIndex = puck.stepIndex
            let longStep = mode == "walking" ? Self.walkContinueOverMeters : Self.continueOverMeters
            if distance > longStep && once("continue:\(next.index)") {
                due.append(.maneuver(ManeuverPrompt(phase: .continue, step: next, distance: distance)))
            }
        }

        let phases: [(phase: AnnouncementPhase, at: Double?)] = [(.prepare, lead.prepare), (.approach, lead.approach), (.now, lead.now)]
        // Only the nearest due phase speaks; skipped earlier ones are marked spent.
        for i in phases.indices.reversed() {
            let (phase, at) = phases[i]
            guard let at, distance <= at else { continue }
            if phase != .now && (!settled || puck.s < speechUntil) { continue }
            for earlier in phases[..<i] { fired.insert("\(earlier.phase.rawValue):\(next.index)") }
            guard once("\(phase.rawValue):\(next.index)") else { break }
            if arriving {
                if phase != .now { due.append(.arrive(distance: distance, side: side)) }
            } else {
                let pedestrians = phase == .now && mode == "driving" && Hazards.crosswalkAfter(route, next) != nil
                var announcement = Announcement.maneuver(ManeuverPrompt(phase: phase, step: next, distance: distance, pedestrians: pedestrians))
                combine(&announcement, s: puck.s, speed: puck.speed)
                due.append(announcement)
            }
            break
        }

        if let ahead = Hazards.upcomingHazard(route, s: puck.s, speed: puck.speed),
           once("hazard:\(ahead.hazard.kind):\(Int(ahead.hazard.startDistance.rounded()))") {
            due.append(.hazard(ahead.hazard, distance: ahead.distance))
        }
        return due
    }
}
