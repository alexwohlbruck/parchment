import Foundation

/// The station guidance Barrelman attaches to transit legs (`station-guidance.types.ts`), and the web's
/// `lib/transit/station/*` reading of it: transfers, entrances and exits, where to board, and walks inside stations.
public nonisolated enum StationGuidance {
    public struct Step: Decodable, Equatable, Sendable {
        public var type: String
        public var instruction: String
        public var duration: Double
        public var levelChange: Double?
        public var landmark: String?
        /// Metres walked in the step.
        public var distance = 0.0
        public var fromLevel: Double?
        public var toLevel: Double?
        /// Across a short gap the map does not connect.
        public var bridged = false

        public init(type: String, instruction: String, duration: Double, levelChange: Double? = nil, landmark: String? = nil,
             distance: Double = 0, fromLevel: Double? = nil, toLevel: Double? = nil, bridged: Bool = false) {
            self.type = type
            self.instruction = instruction
            self.duration = duration
            self.levelChange = levelChange
            self.landmark = landmark
            self.distance = distance
            self.fromLevel = fromLevel
            self.toLevel = toLevel
            self.bridged = bridged
        }

        public init(from decoder: Decoder) throws {
            let c = try decoder.container(keyedBy: CodingKeys.self)
            type = try c.decode(String.self, forKey: .type)
            instruction = c.lenient(String.self, .instruction) ?? ""
            duration = c.lenient(Double.self, .duration) ?? 0
            levelChange = c.lenient(Double.self, .levelChange)
            landmark = c.lenient(String.self, .landmark)
            distance = c.lenient(Double.self, .distance) ?? 0
            fromLevel = c.lenient(Double.self, .fromLevel)
            toLevel = c.lenient(Double.self, .toLevel)
            bridged = c.lenient(Bool.self, .bridged) ?? false
        }

        private enum CodingKeys: CodingKey { case type, instruction, duration, levelChange, landmark, distance, fromLevel, toLevel, bridged }

        public var levels: Double { levelChange ?? fromLevel.flatMap { from in toLevel.map { $0 - from } } ?? 0 }
    }

    public struct Walk: Decodable, Equatable, Sendable {
        public var estimate: Bool
        public var seconds: Double
        public var geometry: [[Double]]
        public var vertexLevels: [Double?]
        public var steps: [Step]

        public init(estimate: Bool, seconds: Double, geometry: [[Double]] = [], vertexLevels: [Double?] = [], steps: [Step] = []) {
            self.estimate = estimate
            self.seconds = seconds
            self.geometry = geometry
            self.vertexLevels = vertexLevels
            self.steps = steps
        }

        public init(from decoder: Decoder) throws {
            let c = try decoder.container(keyedBy: CodingKeys.self)
            estimate = c.lenient(Bool.self, .estimate) ?? true
            seconds = c.lenient(Double.self, .seconds) ?? 0
            geometry = c.lenient(Geometry.self, .geometry)?.coordinates ?? []
            vertexLevels = c.lenient([Double?].self, .vertexLevels) ?? []
            steps = c.lenientArray(Step.self, .steps)
        }

        private struct Geometry: Decodable { var coordinates: [[Double]] }
        private enum CodingKeys: CodingKey { case estimate, seconds, geometry, vertexLevels, steps }

        /// An estimate is a time between two ends only: nothing to draw or narrate.
        public var isWalked: Bool { !estimate && geometry.count >= 2 }
    }

    public struct Access: Decodable, Equatable, Sendable {
        public var walk: Walk?
        public var name: String?
        public var ref: String?
        public var cornerLabel: String?

        /// What to call the exit: its corner, else its name or ref.
        public var label: String? { cornerLabel?.nilIfEmpty ?? name?.nilIfEmpty ?? ref?.nilIfEmpty }
    }

    public struct Transfer: Decodable, Equatable, Sendable {
        public var `class`: String
        public var surfaces: Bool?
        public var reentryFree: Bool?
        public var seconds: Double?
        public var source: String?
        public var walk: Walk?
    }

    public struct BoardingPosition: Decodable, Equatable, Sendable {
        public var section: String
        public var fraction: Double
        public var savesSeconds: Double
        public var toward: String
        public var landmark: String?
        public var platformWalkSeconds: Double?
    }

    /// A walking segment's station entrance or exit (`segment.stationEntrance`).
    public struct Entrance: Decodable, Equatable, Sendable {
        public var role: String?
        public var name: String?
        public var ref: String?
        public var cornerLabel: String?
        public var description: String?
        public var accessType: String?
    }

    /// What one segment carries.
    public struct Segment: Equatable, Sendable {
        public var mode: String
        public var routeType: String?
        public var lineName: String?
        public var headsign: String?
        public var directionLabel: String?
        public var transfer: Transfer?
        public var entrance: Access?
        public var exit: Access?
        public var boardingPosition: BoardingPosition?
        public var stationEntrance: Entrance?

        public init(_ segment: TimelineSegment) {
            let td = segment.transitDetails
            mode = segment.mode
            routeType = segment.routeType
            lineName = segment.lineName
            headsign = segment.headsign
            directionLabel = segment.directionLabel
            transfer = td?["transfer"]?.decode(Transfer.self)
            entrance = td?["entrance"]?.decode(Access.self)
            exit = td?["exit"]?.decode(Access.self)
            boardingPosition = td?["boardingPosition"]?.decode(BoardingPosition.self)
            stationEntrance = segment.raw["stationEntrance"]?.decode(Entrance.self)
        }

        public init(mode: String, routeType: String? = nil, lineName: String? = nil, headsign: String? = nil, directionLabel: String? = nil,
             transfer: Transfer? = nil, entrance: Access? = nil, exit: Access? = nil, boardingPosition: BoardingPosition? = nil) {
            self.mode = mode
            self.routeType = routeType
            self.lineName = lineName
            self.headsign = headsign
            self.directionLabel = directionLabel
            self.transfer = transfer
            self.entrance = entrance
            self.exit = exit
            self.boardingPosition = boardingPosition
        }
    }

    public enum WalkKind: String, Sendable { case access, transfer, egress }

    public struct PlacedWalk: Equatable, Sendable {
        public var kind: WalkKind
        public var walk: Walk
        public var ride: Int
    }

    private static let stationRouteTypes: Set<String> = ["subway", "rail", "monorail", "funicular", "1", "2", "7", "12"]
    private static func isRide(_ s: Segment?) -> Bool { s?.mode == "transit" }
    private static func inStation(_ s: Segment?) -> Bool { isRide(s) && (s?.routeType.map(stationRouteTypes.contains) ?? true) }
    private static func at(_ segments: [Segment], _ i: Int) -> Segment? { segments.indices.contains(i) ? segments[i] : nil }

    /// How the rider changes onto the ride at `index`, or onto the ride after the walk at `index`.
    public static func transfer(_ segments: [Segment], at index: Int) -> Transfer? {
        let (from, to) = isRide(at(segments, index)) ? (at(segments, index - 1), at(segments, index)) : (at(segments, index - 1), at(segments, index + 1))
        return inStation(from) && inStation(to) ? to?.transfer : nil
    }

    public static func walks(_ segments: [Segment]) -> [PlacedWalk] {
        segments.enumerated().flatMap { ride, s -> [PlacedWalk] in
            guard isRide(s) else { return [] }
            return [s.entrance?.walk.map { PlacedWalk(kind: .access, walk: $0, ride: ride) },
                    s.transfer?.walk.map { PlacedWalk(kind: .transfer, walk: $0, ride: ride) },
                    s.exit?.walk.map { PlacedWalk(kind: .egress, walk: $0, ride: ride) }].compactMap { $0 }
        }
    }

    /// The walks belonging with segment `index`: the exit before a street walk, the entrance after it, or the change.
    public static func walks(_ segments: [Segment], at index: Int) -> [PlacedWalk] {
        let previous = isRide(at(segments, index - 1)), next = isRide(at(segments, index + 1))
        let ride = isRide(at(segments, index))
        return walks(segments).filter { placed in
            if ride { return placed.kind == .transfer && placed.ride == index && previous }
            if placed.kind == .transfer { return placed.ride == index + 1 && previous }
            if previous && next { return false }
            return (placed.kind == .egress && placed.ride == index - 1) || (placed.kind == .access && placed.ride == index + 1)
        }
    }

    /// Where a walk into a ride should end on the platform; none for an exit.
    public static func platformSpot(_ segments: [Segment], kind: WalkKind, ride: Int) -> String? {
        kind == .egress ? nil : (at(segments, ride)?.boardingPosition?.section ?? "middle")
    }

    /// A step's text, the closing walk along the boarding platform aimed at the spot to board.
    public static func stepText(_ steps: [Step], _ i: Int, spot: String?) -> String {
        var closing = steps.count - 1
        while closing > 0, steps[closing].type == "board" { closing -= 1 }
        if let spot, i == closing, i > 0, steps[i].type == "platform" { return t("directions.station.platformWalk.\(spot)") }
        return steps[i].instruction
    }

    /// The level a step leads to, by the name the station's signs give it, else how many levels up or down.
    public static func stepLevelLabel(_ step: Step, names: [Double: String]) -> String? {
        step.toLevel.flatMap { names[$0] } ?? levelChangeText(step.levelChange)
    }

    public static func levelChangeText(_ change: Double?) -> String? {
        guard let change, change != 0 else { return nil }
        let n = Int(abs(change))
        return t(change > 0 ? "directions.station.levelUp" : "directions.station.levelDown", ["n": n], count: n)
    }

    /// What the station's signs point to, for a walk without steps.
    public static func signText(_ segments: [Segment], _ placed: PlacedWalk) -> String? {
        guard let ride = at(segments, placed.ride) else { return nil }
        if placed.kind == .egress { return t("directions.station.signs.exit") }
        if placed.kind == .transfer, ride.transfer?.class == "same_platform" { return nil }
        guard let line = ride.lineName else { return nil }
        let toward = ride.directionLabel?.nilIfEmpty ?? ride.headsign?.nilIfEmpty
        return toward.map { t("directions.station.signs.platform", ["line": line, "toward": $0]) } ?? t("directions.station.signs.line", ["line": line])
    }

    /// `isGuessed`: the time comes from a distance, not a path through the station.
    public static func isEstimate(_ transfer: Transfer) -> Bool {
        transfer.source == "estimated" || transfer.source == "straight_line"
    }

    /// `transferSummary`: the change's kind word and its parts after it.
    public static func transferParts(_ transfer: Transfer) -> (kind: String, parts: [String]) {
        let kinds = ["same_platform": "crossPlatform", "in_station": "inStation", "in_system_passage": "passageway", "out_of_system": "reenter"]
        let kind = kinds[transfer.class] ?? "inStation"
        var parts: [String] = []
        if kind != "crossPlatform", let seconds = transfer.seconds { parts.append((isEstimate(transfer) ? "≈ " : "") + DurationFormat.short(seconds)) }
        if transfer.surfaces == true { parts.append(t("directions.station.viaStreet")) }
        if kind == "reenter" {
            parts.append(t(transfer.reentryFree == true ? "directions.station.reentryFree"
                           : transfer.reentryFree == false ? "directions.station.reentryPaid" : "directions.station.reentryUnknown"))
        }
        return (t("directions.station.transfer.\(kind)"), parts)
    }

    /// `entrancePhrase`.
    public static func entrancePhrase(_ entrance: Entrance?) -> String? {
        guard let entrance else { return nil }
        let exit = entrance.role == "exit"
        if let place = entrance.name?.nilIfEmpty ?? entrance.ref?.nilIfEmpty ?? entrance.cornerLabel?.nilIfEmpty {
            return t(exit ? "directions.entrance.exitAt" : "directions.entrance.enterAt", ["place": place])
        }
        if !exit, let description = entrance.description?.nilIfEmpty { return t("directions.entrance.enterToward", ["description": description]) }
        return nil
    }

    /// The boarding hint's headline and detail.
    public static func boardingText(_ position: BoardingPosition, waitSeconds: Double? = nil) -> (headline: String, detail: String) {
        let section = t("directions.station.section.\(position.section)")
        let headline = waitSeconds.map {
            t("directions.station.waitWalk", ["duration": DurationFormat.long(Double(waitMinutes($0)) * 60), "section": section])
        } ?? t("directions.station.boardToward", ["section": section])
        if let target = boardingTarget(position) {
            return (headline, t("directions.station.for.\(target.kind)", ["name": target.name]))
        }
        let saves = position.savesSeconds
        return (headline, t("directions.station.saves", ["duration": saves >= 60 ? DurationFormat.long(saves) : DurationFormat.short(saves)]))
    }

    /// What boarding there lines the rider up with: the exit's corner, or the line changed to.
    public struct BoardingTarget: Equatable, Sendable {
        /// `exit` or `transfer`.
        public var kind: String
        public var name: String
    }

    /// Walks along the platform shorter than this aren't worth a wait hint.
    public static let waitWalkMinSec = 20.0
    /// Time to spare on top of the walk before it is worth suggesting.
    public static let waitWalkMarginSec = 60.0

    public static func boardingTarget(_ position: BoardingPosition) -> BoardingTarget? {
        let name = position.landmark?.components(separatedBy: " · ").first?.replacing(#/^the /#, with: "").trimmingCharacters(in: .whitespaces)
        return name?.nilIfEmpty.map { BoardingTarget(kind: position.toward, name: $0) }
    }

    /// Seconds left before departure when the rider can comfortably walk to the boarding spot first, else nil.
    public static func waitWalkSeconds(_ position: BoardingPosition, departureMs: Double, nowMs: Double) -> Double? {
        guard let walk = position.platformWalkSeconds, walk >= waitWalkMinSec else { return nil }
        let left = (departureMs - nowMs) / 1000
        return left >= walk + waitWalkMarginSec ? left : nil
    }

    /// Whole minutes to say for a wait, never rounding up past what is left.
    public static func waitMinutes(_ seconds: Double) -> Int { max(1, Int((seconds / 60).rounded(.down))) }

    /// The car to ride in of five, counted from the back.
    public static func car(_ position: BoardingPosition, cars: Int = 5) -> Int { min(cars - 1, Int(position.fraction * Double(cars))) }

    /// Street walks between rides that a drawn station walk stands for.
    public static func replacedTransferWalks(_ segments: [Segment]) -> Set<Int> {
        Set(segments.indices.filter { i in
            segments[i].mode == "walking" && isRide(at(segments, i - 1)) && transfer(segments, at: i)?.walk?.isWalked == true
        })
    }

    /// Each drawable walk split where it changes level, `[lng, lat]` runs with their level.
    public static func walkRuns(_ segments: [Segment]) -> [(kind: WalkKind, level: Double?, coordinates: [[Double]])] {
        walks(segments).filter(\.walk.isWalked).flatMap { placed in
            levelRuns(placed.walk).map { (placed.kind, $0.level, $0.coordinates) }
        }
    }

    public static func levelRuns(_ walk: Walk) -> [(level: Double?, coordinates: [[Double]])] {
        var runs: [(level: Double?, coordinates: [[Double]])] = []
        for (i, point) in walk.geometry.enumerated() {
            let level = walk.vertexLevels.indices.contains(i) ? walk.vertexLevels[i] : nil
            if let last = runs.last, last.level == level {
                runs[runs.count - 1].coordinates.append(point)
                continue
            }
            if !runs.isEmpty { runs[runs.count - 1].coordinates.append(point) }
            runs.append((level, [point]))
        }
        return runs.filter { $0.coordinates.count >= 2 }
    }
}
