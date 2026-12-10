import Foundation
import ParchmentKit

// The web's `lib/guidance/nav-route.ts`: one polyline per leg, indexed by distance along it (`s`). Every per-frame
// lookup is a binary search over cumulative distances.

/// A step as guidance reads it: the server's `RouteInstruction`, or one of the steps the client adds
/// (`board`, `enterStation`, `exitStation`, `escalator`, `elevator`, `stairs`).
nonisolated struct NavInstruction: Equatable, Sendable {
    var type: String
    var text = ""
    var coordinate: Coordinates
    /// Metres to the next instruction.
    var distance = 0.0
    /// Seconds to the next instruction.
    var duration = 0.0
    var heading: Double?
    var streetName: String?
    /// `tag` or `geometry` when `streetName` is the street beside an unnamed sidewalk.
    var streetNameSource: String?
    var streetRef: String?
    var modifier: String?
    var exitNumber: Int?
    var exitRef: String?
    var destination: String?
    var roadClass: String?

    var kind: ManeuverKind { ManeuverKind(type: type, modifier: modifier) }
}

nonisolated struct StationEntrance: Equatable, Sendable {
    var name: String?
    var ref: String?
}

/// `RouteEdgeSegment` rebased onto route distance, with the segment it belongs to.
nonisolated struct NavEdge: Equatable, Sendable {
    var startDistance: Double
    var endDistance: Double
    var segmentIndex = 0
    var surface: String?
    var roadClass: String?
    var roadEnvironment: String?
    var roadAccess: String?
    var getOffBike: Bool?
    var cycleway: String?
    var cyclewaySide: String?
    var bikeFacility: String?
    var averageSlope: Double?
    var averageSpeed: Double?
    /// km/h.
    var speedLimit: Double?
    var crossing: String?
    var crossingName: String?
    var crossingIsland: Bool?
    var buttonOperated: Bool?
    var crossingDiagonal: Bool?
    var streetName: String?
    var streetNameSource: String?
    var overpass: String?
    var country: String?
    var state: String?
    var inPark: Bool?
    var parkName: String?
    var plaza: Bool?
    var passage: Passage?
    var entrance: StationEntrance?
    var level: String?
    var conveying: Bool?
    var elevator: Bool?
}

/// `RouteHazard` rebased onto route distance, with the segment it belongs to.
nonisolated struct NavHazard: Equatable, Sendable {
    var kind: String
    /// `low`, `medium` or `high`.
    var severity: String
    var startDistance: Double
    var endDistance: Double?
    var coordinate: Coordinates?
    var segmentIndex: Int
}

nonisolated enum DrivingSide: String, Equatable, Sendable {
    case left, right
}

/// What `NavRoute` is built from: one segment of a leg.
nonisolated struct NavSegmentInput: Equatable, Sendable {
    var mode: String
    var lineColor: String?
    var geometry: [Coordinates] = []
    /// Planned seconds for the segment, any wait at its end included.
    var duration: Double?
    var waitSeconds: Double?
    var instructions: [NavInstruction] = []
    var edgeSegments: [NavEdge] = []
    var drivingSide: DrivingSide?
    /// Where the station entrance this walk uses stands, for an entrance OSM leaves unnamed.
    var entranceCorner: String?
    var hazards: [RouteHazard] = []
    /// Lane plans keyed by instruction index.
    var lanePlans: [Int: LanePlan] = [:]
}

/// How a crosswalk is crossed, and the street crossed as part of a walking maneuver; `first` when crossed before turning.
nonisolated struct StepCrossing: Equatable, Sendable {
    var road: String?
    var signals: Bool
    var first: Bool
    var unmarked = false
    var island = false
    var button = false
    var diagonal = false
    /// The light, not the corner, says which crossing to take.
    var light = false
    /// The cross street where it's crossed.
    var at: String?
    /// A second street crossed straight after, from the far corner.
    var then: String?
}

/// A station entered at, or left by, one of its entrances.
nonisolated struct StationVisit: Equatable, Sendable {
    var name: String?
    var ref: String?
    var exit: Bool
}

/// Switchbacks merged into one step.
nonisolated struct RampShape: Equatable, Sendable {
    var direction: Vertical?
    var bridge: Bool
}

nonisolated struct NavStep: Equatable, Sendable {
    var index: Int
    var segmentIndex: Int
    var startDistance: Double
    var instruction: NavInstruction
    var crossing: StepCrossing?
    var station: StationVisit?
    var ramp: RampShape?
    /// The approach lanes the planner tagged for this step.
    var lanePlan: LanePlan?
}

nonisolated struct NavSegment: Equatable, Sendable {
    var index: Int
    var mode: String
    var lineColor: String?
    var entranceCorner: String?
    var startDistance: Double
    var endDistance: Double
    /// Planned seconds on the move, waits left out.
    var movingSec: Double?
}

/// A polyline indexed by route distance: `cumulative[i]` is the distance along the route at `points[i]`.
nonisolated protocol MeasuredPolyline {
    var points: [Coordinates] { get }
    var cumulative: [Double] { get }
    var length: Double { get }
}

nonisolated struct MeasuredLine: MeasuredPolyline, Equatable, Sendable {
    var points: [Coordinates]
    var cumulative: [Double]
    var length: Double
}

nonisolated struct NavRoute: MeasuredPolyline, Equatable, Sendable {
    var points: [Coordinates]
    var cumulative: [Double]
    var length: Double
    var segments: [NavSegment]
    var steps: [NavStep]
    /// Edge attributes rebased onto route distance, sorted by start.
    var edges: [NavEdge]
    /// Hazards rebased onto route distance, sorted by start.
    var hazards: [NavHazard]
    var drivingSide: DrivingSide
    /// The route drawn in its lanes; always nil until lane guidance is ported.
    var laneLine: MeasuredLine?

    var line: MeasuredLine { MeasuredLine(points: points, cumulative: cumulative, length: length) }
}

/// What the step passes read while the route is being built.
nonisolated struct WalkLine {
    var line: MeasuredLine
    var edges: [NavEdge]
    var segments: [NavSegment]

    func at(_ s: Double) -> Coordinates { line.point(at: s) }

    func segment(_ index: Int) -> NavSegment? {
        segments.indices.contains(index) ? segments[index] : nil
    }
}

nonisolated extension NavRoute {
    init(_ inputs: [NavSegmentInput]) {
        var points: [Coordinates] = []
        var distances: [Double] = []
        var segments: [NavSegment] = []
        var steps: [NavStep] = []
        var edges: [NavEdge] = []
        var hazards: [NavHazard] = []
        var offset = 0.0

        for (segmentIndex, input) in inputs.enumerated() {
            let startDistance = offset
            let firstNew = points.count
            for p in input.geometry {
                if let prev = points.last {
                    let d = GeoLine.haversineMeters(prev.lat, prev.lng, p.lat, p.lng)
                    if d < 0.01 { continue }
                    offset += d
                }
                points.append(Coordinates(lat: p.lat, lng: p.lng))
                distances.append(offset)
            }
            segments.append(NavSegment(
                index: segmentIndex, mode: input.mode, lineColor: input.lineColor, entranceCorner: input.entranceCorner,
                startDistance: startDistance, endDistance: offset,
                movingSec: input.duration.map { max(0, $0 - (input.waitSeconds ?? 0)) }
            ))

            let from = max(0, firstNew - 1)
            let local = Array(distances.suffix(from: from))
            let localPoints = Array(points.suffix(from: from))
            var searchFrom = 0
            let last = segmentIndex == inputs.count - 1
            for (k, instruction) in input.instructions.enumerated() {
                // Only the last segment ends at the destination; a mid-trip arrival is just the next segment's start.
                if !last && instruction.kind == .arrive { continue }
                let located = Self.locate(localPoints, local, instruction.coordinate, from: searchFrom)
                searchFrom = located.index
                steps.append(NavStep(index: steps.count, segmentIndex: segmentIndex, startDistance: located.distance, instruction: instruction,
                                     lanePlan: input.lanePlans[k]))
            }

            for hazard in input.hazards {
                hazards.append(NavHazard(
                    kind: hazard.kind, severity: hazard.severity, startDistance: startDistance + hazard.startDistance,
                    endDistance: hazard.endDistance.map { startDistance + $0 }, coordinate: hazard.coordinate, segmentIndex: segmentIndex
                ))
            }

            for var edge in input.edgeSegments {
                edge.segmentIndex = segmentIndex
                edge.startDistance += startDistance
                edge.endDistance += startDistance
                edges.append(edge)
            }
        }

        edges = Self.byStart(edges, \.startDistance)
        hazards = Self.byStart(hazards, \.startDistance)
        let measured = MeasuredLine(points: points, cumulative: distances, length: offset)
        let walk = WalkLine(line: measured, edges: edges, segments: segments)
        self.init(
            points: points,
            cumulative: distances,
            length: offset,
            segments: segments,
            steps: StationSteps.apply(RampSteps.apply(WalkSteps.apply(steps, walk), walk), walk),
            edges: edges,
            hazards: hazards,
            drivingSide: inputs.lazy.compactMap(\.drivingSide).first ?? .right,
            laneLine: nil
        )
    }

    /// The step being travelled at `s` (the last maneuver passed).
    func stepIndex(at s: Double) -> Int {
        max(0, Self.lastIndex(atOrBefore: s, count: steps.count) { steps[$0].startDistance })
    }

    func edge(at s: Double) -> NavEdge? {
        let i = Self.lastIndex(atOrBefore: s, count: edges.count) { edges[$0].startDistance }
        guard i >= 0 else { return nil }
        return s <= edges[i].endDistance ? edges[i] : nil
    }

    func segment(at s: Double) -> NavSegment? {
        let i = Self.lastIndex(atOrBefore: s, count: segments.count) { segments[$0].startDistance }
        return i < 0 ? segments.first : segments[i]
    }

    /// The route from `s` to its end, thinned to at most `maxPoints`.
    func ahead(from s: Double, maxPoints: Int = 500) -> [Coordinates] {
        let first = min(points.count, segmentIndex(at: s) + 1)
        let rest = Array(points[first...])
        let stride = max(1, Int((Double(rest.count) / Double(maxPoints - 2)).rounded(.up)))
        var thinned = rest.enumerated().filter { $0.offset % stride == 0 }.map(\.element)
        if let last = points.last, rest.isEmpty || (rest.count - 1) % stride != 0 { thinned.append(last) }
        return [point(at: s)] + thinned
    }

    /// Stable, so items starting together keep their planner order.
    private static func byStart<T>(_ items: [T], _ start: (T) -> Double) -> [T] {
        items.enumerated()
            .sorted { start($0.element) != start($1.element) ? start($0.element) < start($1.element) : $0.offset < $1.offset }
            .map(\.element)
    }

    private static func lastIndex(atOrBefore s: Double, count: Int, start: (Int) -> Double) -> Int {
        var lo = 0, hi = count - 1, found = -1
        while lo <= hi {
            let mid = (lo + hi) >> 1
            if start(mid) <= s {
                found = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return found
    }

    /// Distance along `points` of the vertex or projection nearest `target`, scanning forward from `from` so a loop's
    /// repeated points resolve to the next occurrence rather than the first.
    static func locate(_ points: [Coordinates], _ cumulative: [Double], _ target: Coordinates, from: Int) -> (index: Int, distance: Double) {
        if points.count == 1 { return (0, cumulative.first ?? 0) }
        var best = (index: from, distance: cumulative.indices.contains(from) ? cumulative[from] : 0, d2: Double.infinity)
        let cosLat = cos(target.lat * .pi / 180)
        var i = from
        while i < points.count - 1 {
            let proj = projectOntoSegment(points[i], points[i + 1], target, cosLat: cosLat)
            if proj.d2 < best.d2 - 1e-12 {
                best = (i, cumulative[i] + (cumulative[i + 1] - cumulative[i]) * proj.t, proj.d2)
                if proj.d2 < 1e-14 { break }
            }
            i += 1
        }
        return (best.index, best.distance)
    }
}

nonisolated extension MeasuredPolyline {
    /// The line still ahead of `s`, thinned to at most `maxPoints`, starting where the traveller is.
    func ahead(of s: Double, maxPoints: Int = 500) -> [Coordinates] {
        let rest = Array(points.dropFirst(segmentIndex(at: s) + 1))
        let stride = max(1, Int((Double(rest.count) / Double(maxPoints - 2)).rounded(.up)))
        var thinned = rest.enumerated().filter { $0.offset % stride == 0 }.map(\.element)
        if let last = points.last, thinned.last != last { thinned.append(last) }
        return [point(at: s)] + thinned
    }

    /// Index of the polyline segment [i, i+1] containing distance `s`.
    func segmentIndex(at s: Double) -> Int {
        let c = cumulative
        guard c.count >= 2 else { return 0 }
        if s <= c[0] { return 0 }
        if s >= c[c.count - 1] { return c.count - 2 }
        var lo = 0, hi = c.count - 1
        while hi - lo > 1 {
            let mid = (lo + hi) >> 1
            if c[mid] <= s { lo = mid } else { hi = mid }
        }
        return lo
    }

    func point(at s: Double) -> Coordinates {
        guard let first = points.first else { return Coordinates(lat: 0, lng: 0) }
        guard points.count > 1 else { return first }
        let i = segmentIndex(at: s)
        let a = points[i], b = points[i + 1]
        let span = cumulative[i + 1] - cumulative[i]
        let t = span > 0 ? min(1, max(0, (s - cumulative[i]) / span)) : 0
        return Coordinates(lat: a.lat + (b.lat - a.lat) * t, lng: a.lng + (b.lng - a.lng) * t)
    }

    /// Route distance of the point nearest `target`, searching forward from `fromS`.
    func distanceAlong(_ target: Coordinates, from fromS: Double = 0) -> Double {
        guard !points.isEmpty else { return 0 }
        return NavRoute.locate(points, cumulative, target, from: segmentIndex(at: fromS)).distance
    }

    /// Bearing of the polyline segment under `s`.
    func bearing(at s: Double) -> Double {
        guard points.count >= 2 else { return 0 }
        let i = segmentIndex(at: s)
        return Geodesy.bearingDeg(points[i], points[i + 1])
    }

    /// Bearing of the chord from `s − window` to `s + window`, which turns the puck smoothly through corners.
    func smoothedBearing(at s: Double, window: Double) -> Double {
        let from = point(at: max(0, s - window))
        let to = point(at: min(length, s + window))
        if from == to { return bearing(at: s) }
        return Geodesy.bearingDeg(from, to)
    }
}

/// Equirectangular projection of `p` onto segment ab. `d2` is in squared degrees of latitude: compare it, don't convert it.
nonisolated func projectOntoSegment(_ a: Coordinates, _ b: Coordinates, _ p: Coordinates, cosLat: Double) -> (t: Double, d2: Double) {
    let ax = a.lng * cosLat, bx = b.lng * cosLat, px = p.lng * cosLat
    let dx = bx - ax, dy = b.lat - a.lat
    let len2 = dx * dx + dy * dy
    let t = len2 > 0 ? max(0, min(1, ((px - ax) * dx + (p.lat - a.lat) * dy) / len2)) : 0
    let ex = ax + dx * t - px, ey = a.lat + dy * t - p.lat
    return (t, ex * ex + ey * ey)
}

// MARK: - From the planner's segments

nonisolated extension NavSegmentInput {
    /// Reads the segment's own planner object for the parts guidance needs.
    init(_ segment: TimelineSegment) {
        let raw = segment.raw
        self.init(
            mode: segment.mode,
            lineColor: segment.lineColor,
            geometry: segment.geometry,
            duration: segment.duration,
            waitSeconds: segment.waitSeconds,
            instructions: (raw["instructions"]?.arrayValue ?? []).compactMap { $0.objectValue.flatMap(NavInstruction.init(json:)) },
            edgeSegments: (raw["edgeSegments"]?.arrayValue ?? []).compactMap { $0.objectValue.map(NavEdge.init(json:)) },
            drivingSide: raw["drivingSide"]?.stringValue.flatMap(DrivingSide.init(rawValue:)),
            entranceCorner: raw["stationEntrance"]?["cornerLabel"]?.stringValue?.nilIfEmpty,
            hazards: (raw["hazards"]?.arrayValue ?? []).compactMap { $0.objectValue.flatMap(RouteHazard.init(json:)) },
            lanePlans: Dictionary((raw["lanePlan"]?.arrayValue ?? []).compactMap { plan in
                plan["instruction"]?.numberValue.map { (Int($0), LanePlan(json: plan)) }
            }, uniquingKeysWith: { first, _ in first })
        )
        self = withBoardingStep(departureStop: segment.transitDetails?["departureStop"]?["name"]?.stringValue)
    }

    /// A transit ride the planner gave no steps gets one: boarding at its first point. Transit guidance builds on this.
    func withBoardingStep(departureStop: String?) -> NavSegmentInput {
        guard mode == "transit", instructions.isEmpty, let start = geometry.first else { return self }
        var segment = self
        segment.instructions = [NavInstruction(type: "board", text: departureStop ?? "", coordinate: start, streetName: departureStop)]
        return segment
    }
}

nonisolated extension NavInstruction {
    init?(json o: [String: JSONValue]) {
        guard let lat = o["coordinate"]?["lat"]?.numberValue, let lng = o["coordinate"]?["lng"]?.numberValue else { return nil }
        self.init(
            type: o["type"]?.stringValue ?? "continue",
            text: o["text"]?.stringValue ?? "",
            coordinate: Coordinates(lat: lat, lng: lng),
            distance: o["distance"]?.numberValue ?? 0,
            duration: o["duration"]?.numberValue ?? 0,
            heading: o["heading"]?.numberValue,
            streetName: o["streetName"]?.stringValue,
            streetNameSource: o["streetNameSource"]?.stringValue,
            streetRef: o["streetRef"]?.stringValue,
            modifier: o["modifier"]?.stringValue,
            exitNumber: o["exitNumber"]?.numberValue.map { Int($0) },
            exitRef: o["exitRef"]?.stringValue,
            destination: o["destination"]?.stringValue,
            roadClass: o["roadClass"]?.stringValue
        )
    }
}

nonisolated extension NavEdge {
    init(json o: [String: JSONValue]) {
        let str = { (key: String) in o[key]?.stringValue }
        let num = { (key: String) in o[key]?.numberValue }
        let bool = { (key: String) in o[key]?.boolValue }
        self.init(
            startDistance: num("startDistance") ?? 0, endDistance: num("endDistance") ?? 0,
            surface: str("surface"), roadClass: str("roadClass"), roadEnvironment: str("roadEnvironment"), roadAccess: str("roadAccess"),
            getOffBike: bool("getOffBike"), cycleway: str("cycleway"), cyclewaySide: str("cyclewaySide"), bikeFacility: str("bikeFacility"),
            averageSlope: num("averageSlope"), averageSpeed: num("averageSpeed"), speedLimit: num("speedLimit"),
            crossing: str("crossing"), crossingName: str("crossingName"), crossingIsland: bool("crossingIsland"),
            buttonOperated: bool("buttonOperated"), crossingDiagonal: bool("crossingDiagonal"),
            streetName: str("streetName"), streetNameSource: str("streetNameSource"), overpass: str("overpass"),
            country: str("country"), state: str("state"), inPark: bool("inPark"), parkName: str("parkName"), plaza: bool("plaza"),
            passage: str("passage").flatMap(Passage.init(rawValue:)),
            entrance: o["entrance"]?.objectValue.map { StationEntrance(name: $0["name"]?.stringValue, ref: $0["ref"]?.stringValue) },
            level: str("level"), conveying: bool("conveying"), elevator: bool("elevator")
        )
    }
}
