import Foundation

// The web's lib/directions/leg-stretches.ts: a street-level leg as the runs a traveller remembers, one street or path
// each, rather than the router's every turn.

nonisolated enum StretchSurface: String, Sendable {
    case steps, protected, lane, path, quiet, road, unknown
}

nonisolated struct Stretch: Equatable, Sendable {
    /// The street or path's name, or nil when the way has none.
    var name: String?
    /// Metres from the segment's start.
    var from: Double
    var to: Double
    /// The instructions this stretch covers, by index.
    var instructions: [Int]
    /// The maneuvers that leave this stretch for the next one, including any jogs folded in between.
    var exits: [RouteInstruction]
    var surface: StretchSurface
    /// Bike-friendliness, for cycling legs with priority data.
    var quality: ProfileCategory?
    /// Average uphill grade in percent, when the stretch holds a real climb.
    var climb: Int?
}

nonisolated enum LegStretches {
    /// Pieces shorter than this are a jog across a junction, folded into the stretch before them.
    static let jogMeters = 30.0
    /// Pieces shorter than this are a connector between stretches rather than a stretch of their own.
    static let minStretchMeters = 75.0
    private static let climbPercent = 4.0
    private static let climbMeters = 100.0

    private struct Piece {
        var name: String?
        var key: String?
        var from: Double
        var to: Double
        var instructions: [Int]
        /// Leads of the short pieces folded onto this one's end: turns out of it.
        var absorbed: [Int]

        var length: Double { to - from }
    }

    private static var directionPrefix: Regex<Substring> { /^(?i:north|south|east|west|n|s|e|w)\.?\s+/ }

    /// "South Davidson Street" and "North Davidson Street" are one street to someone riding it.
    static func streetKey(_ name: String) -> String {
        name.replacing(directionPrefix, with: "", maxReplacements: 1).trimmingCharacters(in: .whitespaces).lowercased()
    }

    private static func joined(_ a: Piece, _ b: Piece) -> Piece {
        let name: String? = if let an = a.name, let bn = b.name, an != bn {
            an.replacing(directionPrefix, with: "", maxReplacements: 1)
        } else {
            a.name ?? b.name
        }
        return Piece(name: name, key: a.key, from: a.from, to: b.to, instructions: a.instructions + b.instructions, absorbed: b.absorbed)
    }

    private static func pieces(_ instructions: [RouteInstruction]) -> [Piece] {
        var pieces: [Piece] = []
        var offset = 0.0
        for (index, instruction) in instructions.enumerated() {
            let distance = instruction.distance
            if distance <= 0 && index == instructions.count - 1 { continue }
            let name = instruction.streetName?.nilIfEmpty ?? instruction.streetRef?.nilIfEmpty
            pieces.append(Piece(name: name, key: name.map(streetKey), from: offset, to: offset + distance, instructions: [index], absorbed: []))
            offset += distance
        }
        return pieces
    }

    private static func joinSameStreet(_ pieces: [Piece]) -> [Piece] {
        var out: [Piece] = []
        for piece in pieces {
            if let last = out.last, last.key == piece.key { out[out.count - 1] = joined(last, piece) } else { out.append(piece) }
        }
        return out
    }

    /// Folds every piece shorter than `meters` into a neighbour, shortest first, rejoining same-street runs as it goes.
    private static func foldShort(_ pieces: [Piece], _ meters: Double) -> [Piece] {
        var list = joinSameStreet(pieces)
        while true {
            var shortest = -1
            for (i, piece) in list.enumerated() where list.count > 1 && piece.length < meters {
                if shortest < 0 || piece.length < list[shortest].length { shortest = i }
            }
            guard shortest >= 0 else { return list }
            let short = list[shortest]
            if shortest == 0 {
                var after = list[1]
                after.from = short.from
                after.instructions = short.instructions + after.instructions
                list.replaceSubrange(0...1, with: [after])
            } else {
                var before = list[shortest - 1]
                before.to = short.to
                before.instructions += short.instructions
                before.absorbed += [short.instructions[0]] + short.absorbed
                list.replaceSubrange((shortest - 1)...shortest, with: [before])
            }
            list = joinSameStreet(list)
        }
    }

    static func surface(_ edge: RouteEdgeSegment) -> StretchSurface {
        let road = edge.roadClass ?? ""
        if road == "steps" { return .steps }
        if road == "cycleway" || edge.cycleway == "track" || edge.cycleway == "separate" { return .protected }
        if edge.cycleway == "lane" || edge.cycleLane == "dedicated" { return .lane }
        if ["path", "footway", "pedestrian", "track", "bridleway"].contains(road) { return .path }
        if ["residential", "living_street", "service", "unclassified"].contains(road) { return .quiet }
        if road.wholeMatch(of: /^(tertiary|secondary|primary|trunk|motorway).*/) != nil { return .road }
        return .unknown
    }

    private static func overlap(_ edge: RouteEdgeSegment, _ from: Double, _ to: Double) -> Double {
        max(0, min(edge.endDistance, to) - max(edge.startDistance, from))
    }

    private static func describe(_ piece: Piece, _ edges: [RouteEdgeSegment], cycling: Bool) -> (StretchSurface, ProfileCategory?, Int?) {
        var bySurface: [(StretchSurface, Double)] = []
        var priority = 0.0, priorityLength = 0.0, rise = 0.0, length = 0.0
        for edge in edges {
            let meters = overlap(edge, piece.from, piece.to)
            guard meters > 0 else { continue }
            let kind = surface(edge)
            if let i = bySurface.firstIndex(where: { $0.0 == kind }) { bySurface[i].1 += meters } else { bySurface.append((kind, meters)) }
            if let p = edge.bikePriority {
                priority += (edge.getOffBike == true ? 0 : p) * meters
                priorityLength += meters
            }
            if let slope = edge.averageSlope { rise += max(0, slope) * meters }
            length += meters
        }
        var top: (StretchSurface, Double)?
        for entry in bySurface where top == nil || entry.1 > top!.1 { top = entry }
        let grade = length >= climbMeters ? rise / length : 0
        return (
            top?.0 ?? .unknown,
            cycling && priorityLength > 0 ? RouteProfileColors.stressCategory(priority / priorityLength, getOffBike: false) : nil,
            grade >= climbPercent ? Int(grade.rounded()) : nil
        )
    }

    static func stretches(mode: String, instructions: [RouteInstruction], edges: [RouteEdgeSegment]) -> [Stretch] {
        guard !instructions.isEmpty else { return [] }
        let cycling = mode == "cycling" || mode == "biking"
        let folded = foldShort(foldShort(pieces(instructions), jogMeters), minStretchMeters)
        return folded.enumerated().map { i, piece in
            let next = i + 1 < folded.count ? [folded[i + 1].instructions[0]] : []
            let (surface, quality, climb) = describe(piece, edges, cycling: cycling)
            return Stretch(name: piece.name, from: piece.from, to: piece.to, instructions: piece.instructions,
                           exits: (piece.absorbed + next).map { instructions[$0] }, surface: surface, quality: quality, climb: climb)
        }
    }

    /// Share of a cycling leg's distance on ways rated comfortable or better, 0–1, or nil without priority data.
    static func comfortableShare(_ edges: [RouteEdgeSegment]) -> Double? {
        var comfortable = 0.0, total = 0.0
        for edge in edges {
            guard let priority = edge.bikePriority else { continue }
            let meters = edge.endDistance - edge.startDistance
            let group = RouteProfileColors.stressCategory(priority, getOffBike: edge.getOffBike).group
            if group == "high" || group == "very_high" { comfortable += meters }
            total += meters
        }
        return total > 0 ? comfortable / total : nil
    }
}

nonisolated struct HeadsUp: Equatable, Sendable {
    var kind: String
    /// Metres into the leg of the first one.
    var at: Double
    var count: Int
    var severity: String
}

/// The web's lib/directions/leg-heads-up.ts: what a leg's card warns about, by how the traveller moves.
nonisolated enum LegHeadsUp {
    /// Pushing for less than this, over a crosswalk or a curb cut, isn't worth a word (`MIN_DISMOUNT_METERS`).
    static let minDismountMeters = 20.0

    private static let kinds: [String: Set<String>] = [
        "walking": ["steps", "no_sidewalk", "unlit", "uncontrolled_crossing", "rail_crossing", "ford", "flood_prone", "steep_grade", "hazard"],
        "cycling": ["dismount", "steep_grade", "rail_crossing", "tram_tracks", "tram_crossing", "rough_surface", "bike_lane_end", "steps",
                    "ford", "unlit", "hazard"],
        "driving": ["toll", "ferry", "low_clearance", "ford", "movable_bridge", "flood_prone", "icy_bridge", "school_zone", "hazard"],
    ]

    private static func rank(_ severity: String) -> Int {
        switch severity {
        case "high": 0
        case "medium": 1
        default: 2
        }
    }

    /// Every hazard on the leg worth warning about, in route order.
    static func hazards(mode: String, _ hazards: [RouteHazard]) -> [RouteHazard] {
        let wanted = kinds[TravelMode.canonical(mode)] ?? []
        return hazards.filter { hazard in
            wanted.contains(hazard.kind)
                && (hazard.kind != "dismount" || (hazard.endDistance ?? hazard.startDistance) - hazard.startDistance >= minDismountMeters)
        }
    }

    /// The same, one per kind, most severe first, then nearest.
    static func headsUp(mode: String, _ hazards: [RouteHazard]) -> [HeadsUp] {
        var byKind: [HeadsUp] = []
        for hazard in Self.hazards(mode: mode, hazards) {
            if let i = byKind.firstIndex(where: { $0.kind == hazard.kind }) {
                byKind[i].count += 1
                if rank(hazard.severity) < rank(byKind[i].severity) { byKind[i].severity = hazard.severity }
            } else {
                byKind.append(HeadsUp(kind: hazard.kind, at: hazard.startDistance, count: 1, severity: hazard.severity))
            }
        }
        return byKind.enumerated().sorted { a, b in
            let (x, y) = (a.element, b.element)
            if rank(x.severity) != rank(y.severity) { return rank(x.severity) < rank(y.severity) }
            if x.at != y.at { return x.at < y.at }
            return a.offset < b.offset
        }.map(\.element)
    }

    /// Hazards of `counted` kinds on the leg, most common first (`hazardCounts`).
    static func counts(_ hazards: [RouteHazard], kinds counted: [String]) -> [(kind: String, count: Int)] {
        var counts: [(kind: String, count: Int)] = []
        for hazard in hazards where counted.contains(hazard.kind) {
            if let i = counts.firstIndex(where: { $0.kind == hazard.kind }) { counts[i].count += 1 } else { counts.append((hazard.kind, 1)) }
        }
        return counts.enumerated().sorted { $0.element.count != $1.element.count ? $0.element.count > $1.element.count : $0.offset < $1.offset }
            .map(\.element)
    }
}
