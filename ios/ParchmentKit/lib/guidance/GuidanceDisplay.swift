import Foundation

// The web's `lib/guidance/guidance-display.ts` and the banner headline from `instructions/instruction-text.ts`: what
// the guidance UI shows, derived from the route and the puck.

public nonisolated struct SpokenDistance: Equatable, Sendable {
    public nonisolated enum Unit: String, Equatable, Sendable {
        case ft, mi, m, km
    }

    public var value: String
    public var unit: Unit
}

public nonisolated enum RoadLabel: Equatable, Sendable {
    case named(String, ref: String? = nil)
    /// An i18n key under the generic road names: `crosswalk`, `footbridge`, `parkPath`, `road`, ….
    case generic(String)
}

public nonisolated enum GuidanceStatus: String, Equatable, Sendable {
    case navigating, rerouting, arrived, away
}

public nonisolated struct ProgressSummary: Equatable, Sendable {
    /// Seconds left in the leg, from the planned segment durations.
    public var remainingSeconds: Double
    public var remainingMeters: Double
    public var stepIndex: Int
    public var next: NavStep?
    /// The maneuver after `next`, when it follows closely enough to mention.
    public var then: NavStep?
    public var distanceToNext: Double?
    public var speedLimitKmh: Double?

    public init(remainingSeconds: Double, remainingMeters: Double, stepIndex: Int, next: NavStep? = nil, then: NavStep? = nil, distanceToNext: Double? = nil, speedLimitKmh: Double? = nil) {
        self.remainingSeconds = remainingSeconds
        self.remainingMeters = remainingMeters
        self.stepIndex = stepIndex
        self.next = next
        self.then = then
        self.distanceToNext = distanceToNext
        self.speedLimitKmh = speedLimitKmh
    }
}

public nonisolated enum GuidanceDisplay {
    private static let feetPerMeter = 3.28084
    private static let metersPerMile = 1609.344
    /// How far past a maneuver the label waits before naming the new road.
    private static let labelSettleMeters = 15.0
    public static let thenWithinMeters = 150.0
    /// A fix this coarse can't tell arriving from being across the street.
    private static let arrivalMaxAccuracy = 30.0
    private static let arrivalFixMaxAgeSec = 15.0
    /// A destination this close to the saved home is home.
    private static let homeRadiusMeters = 75.0

    /// "0.4 mi", "500 ft", "50 ft": coarse far away, fine close in.
    public static func bannerDistance(_ meters: Double, metric: Bool) -> SpokenDistance {
        let m = max(0, meters)
        if metric {
            if m >= 950 { return SpokenDistance(value: fixed(m / 1000, digits: m >= 9500 ? 0 : 1), unit: .km) }
            let step = m >= 200 ? 50.0 : 10.0
            return SpokenDistance(value: String(Int(max(step == 10 ? 10 : 50, (m / step).rounded() * step))), unit: .m)
        }
        let miles = m / metersPerMile
        if miles >= 0.19 { return SpokenDistance(value: fixed(miles, digits: miles >= 9.5 ? 0 : 1), unit: .mi) }
        let feet = m * feetPerMeter
        let step = feet >= 300 ? 50.0 : 10.0
        return SpokenDistance(value: String(Int(max(10, (feet / step).rounded() * step))), unit: .ft)
    }

    /// JavaScript's `toFixed`, which rounds a tie up.
    private static func fixed(_ value: Double, digits: Int) -> String {
        let scale = pow(10, Double(digits))
        return String(format: "%.\(digits)f", (value * scale).rounded() / scale)
    }

    /// Road-class names for ways without one, and no street beside them.
    private static let genericRoads: [String: String] = [
        "footway": "path", "path": "path", "pedestrian": "pedestrian", "cycleway": "cycleway", "steps": "steps",
        "track": "track", "service": "service",
    ]
    private static let crosswalks: Set<String> = ["marked", "unmarked", "traffic_signals", "uncontrolled"]
    private static let railCrossings: Set<String> = ["railway", "railway_barrier"]
    private static let walkways: Set<String> = ["footway", "path", "pedestrian"]

    /// What an unnamed way is to someone on it: a crosswalk, a footbridge, a park path, else its class.
    private static func genericRoad(_ edge: NavEdge?) -> String {
        let roadClass = edge?.roadClass ?? ""
        let crossing = edge?.crossing?.lowercased() ?? ""
        // A road carries the crossings of junctions it passes through; only a path is the crossing itself.
        if crosswalks.contains(crossing) && (walkways.contains(roadClass) || roadClass == "cycleway") { return "crosswalk" }
        if railCrossings.contains(crossing) { return "railCrossing" }
        if walkways.contains(roadClass) {
            if edge?.roadEnvironment == "bridge" { return "footbridge" }
            if edge?.roadEnvironment == "tunnel" { return "underpass" }
            if edge?.inPark == true && roadClass != "pedestrian" { return "parkPath" }
        }
        return genericRoads[roadClass] ?? "road"
    }

    public static func currentRoadStep(_ route: NavRoute, _ s: Double) -> NavStep? {
        var found: NavStep?
        for step in route.steps {
            if step.startDistance + (step.index == 0 ? 0 : labelSettleMeters) > s { break }
            found = step
        }
        return found
    }

    /// The road under `s`: the street beside a sidewalk as it changes along the step, else the step's own.
    public static func roadLabel(_ route: NavRoute, _ s: Double) -> RoadLabel {
        if let beside = route.edge(at: s)?.streetName, !beside.isEmpty { return .named(beside) }
        return stepRoad(route, currentRoadStep(route, s), s)
    }

    /// The road a step follows, by its name or number, else the street beside the sidewalk under `s`, else its class.
    public static func stepRoad(_ route: NavRoute, _ step: NavStep?, _ s: Double) -> RoadLabel {
        let name = step?.instruction.streetName?.trimmingCharacters(in: .whitespaces).nilIfEmpty
        let ref = step?.instruction.streetRef?.trimmingCharacters(in: .whitespaces).nilIfEmpty
        if let name { return .named(name, ref: ref != name ? ref : nil) }
        if let ref { return .named(ref) }
        let edge = route.edge(at: s)
        if let street = edge?.streetName, !street.isEmpty { return .named(street) }
        return .generic(genericRoad(edge))
    }

    /// `durations` are each segment's planned seconds, by segment index.
    public static func summarize(_ route: NavRoute, _ puck: PuckState, durations: [Double]) -> ProgressSummary {
        var remainingSeconds = 0.0
        for segment in route.segments {
            let span = segment.endDistance - segment.startDistance
            let duration = durations.indices.contains(segment.index) ? durations[segment.index] : 0
            if puck.s >= segment.endDistance || span <= 0 { continue }
            remainingSeconds += duration * min(1, (segment.endDistance - max(puck.s, segment.startDistance)) / span)
        }
        let step = { (i: Int) in route.steps.indices.contains(i) ? route.steps[i] : nil }
        let next = step(puck.stepIndex + 1)
        let afterNext = next.flatMap { step($0.index + 1) }
        let then = next.flatMap { next in afterNext.flatMap { $0.startDistance - next.startDistance <= thenWithinMeters ? $0 : nil } }
        return ProgressSummary(
            remainingSeconds: remainingSeconds,
            remainingMeters: max(0, route.length - puck.s),
            stepIndex: puck.stepIndex,
            next: next,
            then: then,
            distanceToNext: next.map { max(0, $0.startDistance - puck.s) },
            speedLimitKmh: route.edge(at: puck.s)?.speedLimit
        )
    }

    /// A speed limit in the driver's units: mph limits are posted in steps of 5.
    public static func postedLimit(kmh: Double, metric: Bool) -> Int {
        Int(((metric ? kmh : kmh / 1.609344) / 5).rounded() * 5)
    }

    /// Arrived only on a fresh, accurate fix at the destination; an estimated puck never arrives.
    public static func hasArrived(_ route: NavRoute, _ puck: PuckState, fix: Fix?, nowSec: Double) -> Bool {
        let radius = ModeProfile.of(travelMode(route, puck.s)).arrivalRadius
        guard puck.snapped, !puck.estimated, route.length - puck.s <= radius else { return false }
        guard let fix, fix.accuracy <= arrivalMaxAccuracy, nowSec - fix.t <= arrivalFixMaxAgeSec, let end = route.points.last else { return false }
        return Geodesy.distanceMeters(fix.position, end) <= radius + fix.accuracy
    }

    public static func endsAtHome(_ end: Coordinates?, home: Coordinates?) -> Bool {
        guard let end, let home else { return false }
        return Geodesy.distanceMeters(end, home) <= homeRadiusMeters
    }

    public static func travelMode(_ route: NavRoute, _ s: Double) -> String {
        route.segment(at: s)?.mode ?? "driving"
    }

    /// The i18n key the banner shows in place of a maneuver while there is none to give.
    public static func bannerHeadlineKey(_ status: GuidanceStatus, offRoute: Bool) -> String? {
        switch status {
        case .arrived: "guidance.banner.arrived"
        case .away: "guidance.banner.away"
        case .rerouting: "guidance.banner.rerouting"
        case .navigating: offRoute ? "guidance.banner.offRoute" : nil
        }
    }

    public static func bannerHeadline(_ status: GuidanceStatus, offRoute: Bool) -> String? {
        bannerHeadlineKey(status, offRoute: offRoute).map { t($0) }
    }
}
