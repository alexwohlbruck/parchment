import Foundation

// The web's `lib/guidance/lanes.ts`: which lanes lead where at an upcoming turn, read from the turn arrows painted on the
// approach (the basemap's road glyphs, from OSM turn:lanes).

public nonisolated enum LaneArrow: String, CaseIterable, Codable, Sendable {
    case left, slightLeft = "slight-left", through, slightRight = "slight-right", right, uturn
}

public nonisolated struct Lane: Codable, Equatable, Sendable {
    public var arrows: [LaneArrow]
    /// Leads on to the maneuver.
    public var valid: Bool
    public var recommended: Bool

    public init(arrows: [LaneArrow], valid: Bool, recommended: Bool) {
        self.arrows = arrows
        self.valid = valid
        self.recommended = recommended
    }
}

/// The approach lanes at a maneuver, left to right as the driver sees them.
public nonisolated struct LanePlan: Codable, Equatable, Sendable {
    public var lanes: [Lane]

    public init(lanes: [Lane]) {
        self.lanes = lanes
    }
}

nonisolated extension LanePlan {
    public init(json: JSONValue) {
        lanes = (json["lanes"]?.arrayValue ?? []).map { lane in
            Lane(arrows: (lane["arrows"]?.arrayValue ?? []).compactMap { $0.stringValue.flatMap(LaneArrow.init(rawValue:)) },
                 valid: lane["valid"]?.boolValue == true, recommended: lane["recommended"]?.boolValue == true)
        }
    }
}

public nonisolated struct RoadGlyph: Equatable, Sendable {
    public var glyph: String
    /// Compass bearing the arrow reads along.
    public var direction: Double
    public var position: Coordinates

    public init(glyph: String, direction: Double, position: Coordinates) {
        self.glyph = glyph
        self.direction = direction
        self.position = position
    }
}

/// "right two", "left", "middle": which lanes to use.
public nonisolated struct LaneHint: Equatable, Sendable {
    public enum Side: String, Sendable { case left, right, middle }
    public var side: Side
    public var count: Int
}

public nonisolated enum Lanes {
    /// A turn's lanes show once it is this close, or 30 s away at the current speed, whichever is further.
    public static let showMeters = 500.0
    public static let showSeconds = 30.0

    public static func showsAhead(distance: Double, speed: Double) -> Bool {
        distance <= max(showMeters, speed * showSeconds)
    }

    public static let arrows: [String: [LaneArrow]] = [
        "road-arrow-left": [.left],
        "road-arrow-through": [.through],
        "road-arrow-right": [.right],
        "road-arrow-left-through": [.left, .through],
        "road-arrow-through-right": [.through, .right],
        "road-arrow-left-right": [.left, .right],
        "road-arrow-slight-left": [.slightLeft],
        "road-arrow-slight-right": [.slightRight],
        "road-arrow-uturn": [.uturn],
    ]

    /// Arrows are painted this far back from the stop line, at most.
    public static let beforeMeters = 90.0
    public static let pastMeters = 8.0
    public static let acrossMeters = 14.0
    public static let sameHeadingDeg = 35.0
    /// Arrows this close across the road are one lane.
    public static let sameLaneMeters = 1.6
    /// One row of arrows: painted this close along the road, facing the same way.
    public static let rowDepthMeters = 6.0
    public static let rowHeadingDeg = 10.0

    /// The arrows a maneuver can use, best first: a lane leads on when it has an arrow from the first group any lane has.
    /// A bend onto the road ahead uses the through lanes, not the ones turning off.
    public static func laneArrowTiers(_ kind: ManeuverKind) -> [[LaneArrow]] {
        switch kind {
        case .left, .sharpLeft: [[.left]]
        case .right, .sharpRight: [[.right]]
        case .slightLeft: [[.slightLeft], [.through], [.left]]
        case .slightRight: [[.slightRight], [.through], [.right]]
        case .keepLeft: [[.slightLeft, .left], [.through]]
        case .keepRight: [[.slightRight, .right], [.through]]
        case .uturn: [[.uturn, .left]]
        default: [[.through]]
        }
    }

    /// Choose the best available direction across the entire approach.
    public static func actionable(_ plan: LanePlan, _ kind: ManeuverKind) -> LanePlan? {
        let tiers: [[LaneArrow]] = kind == .uturn ? [[.uturn], [.left]] : laneArrowTiers(kind)
        guard let tier = tiers.first(where: { group in
            plan.lanes.contains { $0.valid && $0.arrows.contains(where: group.contains) }
        }) else { return nil }
        var lanes = plan.lanes
        for i in lanes.indices {
            let active = lanes[i].valid && lanes[i].arrows.contains(where: tier.contains)
            lanes[i].valid = active
            if !active { lanes[i].recommended = false }
        }
        if lanes.allSatisfy(\.valid), lanes.contains(where: \.recommended) {
            for i in lanes.indices where !lanes[i].recommended { lanes[i].valid = false }
        }
        return LanePlan(lanes: lanes)
    }

    /// The arrows of a lane that the best group it shares with the maneuver names.
    public static func arrowsUsed(_ arrows: [LaneArrow], _ kind: ManeuverKind) -> [LaneArrow] {
        guard let tier = laneArrowTiers(kind).first(where: { t in arrows.contains(where: t.contains) }) else { return [] }
        return arrows.filter(tier.contains)
    }

    /// Metres along and across the approach heading, right positive.
    private static func frame(_ origin: Coordinates, _ bearing: Double, _ p: Coordinates) -> (along: Double, across: Double) {
        let east = (p.lng - origin.lng) * cos(origin.lat * .pi / 180) * GeoLine.metersPerDegree
        let north = (p.lat - origin.lat) * GeoLine.metersPerDegree
        let rad = bearing * .pi / 180
        return (east * sin(rad) + north * cos(rad), east * cos(rad) - north * sin(rad))
    }

    private struct Placed {
        var glyph: RoadGlyph
        var arrows: [LaneArrow]
        var along: Double
        var across: Double
    }

    /// The lanes on the approach to a maneuver at `at`, reached heading `bearing`, or nil where fewer than two lanes are
    /// painted with arrows.
    public static func lanePlan(_ glyphs: [RoadGlyph], at: Coordinates, bearing: Double, kind: ManeuverKind) -> LanePlan? {
        let near = glyphs
            .compactMap { g -> Placed? in
                guard let arrows = Self.arrows[g.glyph], abs(Bearing.delta(g.direction, bearing)) <= sameHeadingDeg else { return nil }
                let f = frame(at, bearing, g.position)
                return Placed(glyph: g, arrows: arrows, along: f.along, across: f.across)
            }
            .filter { $0.along <= pastMeters && $0.along >= -beforeMeters && abs($0.across) <= acrossMeters }
            .enumerated().sorted { $0.element.along != $1.element.along ? $0.element.along > $1.element.along : $0.offset < $1.offset }
            .map(\.element)

        // The row nearest the stop line only: a divided crossroad paints a second row, at another angle, that must not fill
        // in this one's lanes.
        guard let first = near.first else { return nil }
        let row = near.filter {
            first.along - $0.along <= rowDepthMeters && abs(Bearing.delta($0.glyph.direction, first.glyph.direction)) <= rowHeadingDeg
        }
        var lanes: [Placed] = []
        for g in row where !lanes.contains(where: { abs($0.across - g.across) < sameLaneMeters }) {
            lanes.append(g)
        }
        guard lanes.count >= 2 else { return nil }
        lanes = lanes.enumerated().sorted { $0.element.across != $1.element.across ? $0.element.across < $1.element.across : $0.offset < $1.offset }
            .map(\.element)

        guard let tier = laneArrowTiers(kind).first(where: { t in lanes.contains { $0.arrows.contains(where: t.contains) } }) else {
            return nil
        }
        var plan = lanes.map { Lane(arrows: $0.arrows, valid: $0.arrows.contains(where: tier.contains), recommended: false) }
        let valid = plan.indices.filter { plan[$0].valid }
        let name = kind.rawValue
        let pick = name.contains("left") || kind == .uturn ? valid[0]
            : name.contains("right") ? valid[valid.count - 1]
            : valid[(valid.count - 1) / 2]
        plan[pick].recommended = true
        return LanePlan(lanes: plan)
    }

    /// Which lanes to use, when not all of them work.
    public static func laneHint(_ plan: LanePlan) -> LaneHint? {
        let valid = plan.lanes.indices.filter { plan.lanes[$0].valid }
        if valid.count == plan.lanes.count { return nil }
        if valid.first == 0 { return LaneHint(side: .left, count: valid.count) }
        if valid.last == plan.lanes.count - 1 { return LaneHint(side: .right, count: valid.count) }
        return LaneHint(side: .middle, count: valid.count)
    }
}
