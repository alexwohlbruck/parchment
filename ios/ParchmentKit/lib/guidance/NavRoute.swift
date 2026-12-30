import Foundation

// The web's `lib/guidance/nav-route.ts`: one polyline per leg, indexed by distance along it (`s`). Every per-frame
// lookup is a binary search over cumulative distances.

/// A step as guidance reads it: the server's `RouteInstruction`, or one of the steps the client adds
/// (`board`, `enterStation`, `exitStation`, `escalator`, `elevator`, `stairs`).
public nonisolated struct NavInstruction: Equatable, Sendable {
    public var type: String
    public var text = ""
    public var coordinate: Coordinates
    /// Metres to the next instruction.
    public var distance = 0.0
    /// Seconds to the next instruction.
    public var duration = 0.0
    public var heading: Double?
    public var streetName: String?
    /// `tag` or `geometry` when `streetName` is the street beside an unnamed sidewalk.
    public var streetNameSource: String?
    public var streetRef: String?
    public var modifier: String?
    public var exitNumber: Int?
    public var exitRef: String?
    public var destination: String?
    public var roadClass: String?

    public var kind: ManeuverKind { ManeuverKind(type: type, modifier: modifier) }
}

public nonisolated struct StationEntrance: Equatable, Sendable {
    public var name: String?
    public var ref: String?
}

/// `RouteEdgeSegment` rebased onto route distance, with the segment it belongs to.
public nonisolated struct NavEdge: Equatable, Sendable {
    public var startDistance: Double
    public var endDistance: Double
    public var segmentIndex = 0
    public var surface: String?
    public var roadClass: String?
    public var roadEnvironment: String?
    public var roadAccess: String?
    public var getOffBike: Bool?
    public var cycleway: String?
    public var cyclewaySide: String?
    public var bikeFacility: String?
    public var averageSlope: Double?
    public var averageSpeed: Double?
    /// km/h.
    public var speedLimit: Double?
    public var crossing: String?
    public var crossingName: String?
    public var crossingIsland: Bool?
    public var buttonOperated: Bool?
    public var crossingDiagonal: Bool?
    public var streetName: String?
    public var streetNameSource: String?
    public var overpass: String?
    public var country: String?
    public var state: String?
    public var inPark: Bool?
    public var parkName: String?
    public var plaza: Bool?
    public var passage: Passage?
    public var entrance: StationEntrance?
    public var level: String?
    public var conveying: Bool?
    public var elevator: Bool?
}

/// `RouteHazard` rebased onto route distance, with the segment it belongs to.
public nonisolated struct NavHazard: Equatable, Sendable {
    public var kind: String
    /// `low`, `medium` or `high`.
    public var severity: String
    public var startDistance: Double
    public var endDistance: Double?
    public var coordinate: Coordinates?
    public var segmentIndex: Int
}

public nonisolated enum DrivingSide: String, Equatable, Sendable {
    case left, right
}

/// What `NavRoute` is built from: one segment of a leg.
public nonisolated struct NavSegmentInput: Equatable, Sendable {
    public var mode: String
    public var lineColor: String?
    public var geometry: [Coordinates] = []
    /// Planned seconds for the segment, any wait at its end included.
    public var duration: Double?
    public var waitSeconds: Double?
    public var instructions: [NavInstruction] = []
    public var edgeSegments: [NavEdge] = []
    public var drivingSide: DrivingSide?
    /// Where the station entrance this walk uses stands, for an entrance OSM leaves unnamed.
    public var entranceCorner: String?
    public var hazards: [RouteHazard] = []
    /// Lane plans keyed by instruction index.
    public var lanePlans: [Int: LanePlan] = [:]
    public var laneGeometry: MeasuredLine?
    public var structures: [JSONValue] = []

    public init(mode: String, lineColor: String? = nil, geometry: [Coordinates] = [], duration: Double? = nil, waitSeconds: Double? = nil, instructions: [NavInstruction] = [], edgeSegments: [NavEdge] = [], drivingSide: DrivingSide? = nil, entranceCorner: String? = nil, hazards: [RouteHazard] = [], lanePlans: [Int: LanePlan] = [:]) {
        self.mode = mode
        self.lineColor = lineColor
        self.geometry = geometry
        self.duration = duration
        self.waitSeconds = waitSeconds
        self.instructions = instructions
        self.edgeSegments = edgeSegments
        self.drivingSide = drivingSide
        self.entranceCorner = entranceCorner
        self.hazards = hazards
        self.lanePlans = lanePlans
    }
}

/// How a crosswalk is crossed, and the street crossed as part of a walking maneuver; `first` when crossed before turning.
public nonisolated struct StepCrossing: Equatable, Sendable {
    public var road: String?
    public var signals: Bool
    public var first: Bool
    public var unmarked = false
    public var island = false
    public var button = false
    public var diagonal = false
    /// The light, not the corner, says which crossing to take.
    public var light = false
    /// The cross street where it's crossed.
    public var at: String?
    /// A second street crossed straight after, from the far corner.
    public var then: String?

    public init(road: String? = nil, signals: Bool, first: Bool, unmarked: Bool = false, island: Bool = false, button: Bool = false, diagonal: Bool = false, light: Bool = false, at: String? = nil, then: String? = nil) {
        self.road = road
        self.signals = signals
        self.first = first
        self.unmarked = unmarked
        self.island = island
        self.button = button
        self.diagonal = diagonal
        self.light = light
        self.at = at
        self.then = then
    }
}

/// A station entered at, or left by, one of its entrances.
public nonisolated struct StationVisit: Equatable, Sendable {
    public var name: String?
    public var ref: String?
    public var exit: Bool
}

/// Switchbacks merged into one step.
public nonisolated struct RampShape: Equatable, Sendable {
    public var direction: Vertical?
    public var bridge: Bool
}

public nonisolated struct NavStep: Equatable, Sendable {
    public var index: Int
    public var segmentIndex: Int
    public var startDistance: Double
    public var instruction: NavInstruction
    public var crossing: StepCrossing?
    public var station: StationVisit?
    public var ramp: RampShape?
    /// The approach lanes the planner tagged for this step.
    public var lanePlan: LanePlan?
    /// At a signalled corner on foot: turned before crossing the street ahead, or after it.
    public var lightSide: LightSide?
}

public nonisolated enum LightSide: String, Sendable { case before, after }

public nonisolated struct NavSegment: Equatable, Sendable {
    public var index: Int
    public var mode: String
    public var lineColor: String?
    public var entranceCorner: String?
    public var startDistance: Double
    public var endDistance: Double
    /// Planned seconds on the move, waits left out.
    public var movingSec: Double?
    public var structures: [JSONValue] = []
}

/// A polyline indexed by route distance: `cumulative[i]` is the distance along the route at `points[i]`.
public nonisolated protocol MeasuredPolyline {
    var points: [Coordinates] { get }
    var cumulative: [Double] { get }
    var length: Double { get }
}

public nonisolated struct MeasuredLine: MeasuredPolyline, Equatable, Sendable {
    public var points: [Coordinates]
    public var cumulative: [Double]
    public var length: Double
}

public nonisolated struct NavRoute: MeasuredPolyline, Equatable, Sendable {
    public var points: [Coordinates]
    public var cumulative: [Double]
    public var length: Double
    public var segments: [NavSegment]
    public var steps: [NavStep]
    /// Edge attributes rebased onto route distance, sorted by start.
    public var edges: [NavEdge]
    /// Hazards rebased onto route distance, sorted by start.
    public var hazards: [NavHazard]
    public var drivingSide: DrivingSide
    /// Display geometry is indexed by original route distance.
    public var smoothedLine: MeasuredLine? = nil
    public var laneLine: MeasuredLine?

    public var line: MeasuredLine { MeasuredLine(points: points, cumulative: cumulative, length: length) }
}

/// What the step passes read while the route is being built.
public nonisolated struct WalkLine {
    public var line: MeasuredLine
    public var edges: [NavEdge]
    public var segments: [NavSegment]

    public init(line: MeasuredLine, edges: [NavEdge], segments: [NavSegment]) {
        self.line = line
        self.edges = edges
        self.segments = segments
    }

    public func at(_ s: Double) -> Coordinates { line.point(at: s) }

    public func segment(_ index: Int) -> NavSegment? {
        segments.indices.contains(index) ? segments[index] : nil
    }
}

nonisolated extension NavRoute {
    public init(_ inputs: [NavSegmentInput]) {
        var points: [Coordinates] = []
        var distances: [Double] = []
        var segments: [NavSegment] = []
        var steps: [NavStep] = []
        var edges: [NavEdge] = []
        var hazards: [NavHazard] = []
        var offset = 0.0
        let laned = inputs.contains { $0.laneGeometry != nil } && inputs.allSatisfy { $0.mode != "driving" || $0.laneGeometry != nil }
        var lanes = MeasuredLine(points: [], cumulative: [], length: 0)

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
                movingSec: input.duration.map { max(0, $0 - (input.waitSeconds ?? 0)) }, structures: input.structures
            ))

            let from = max(0, firstNew - 1)
            if laned {
                if let lane = input.laneGeometry {
                    for (p, s) in zip(lane.points, lane.cumulative) {
                        lanes.points.append(p)
                        lanes.cumulative.append(min(offset, max(lanes.cumulative.last ?? 0, startDistance + s)))
                    }
                } else {
                    lanes.points.append(contentsOf: points.dropFirst(from))
                    lanes.cumulative.append(contentsOf: distances.dropFirst(from))
                }
                lanes.length = offset
            }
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
            steps: StationSteps.apply(RampSteps.apply(WalkSteps.apply(DriveLine.steps(steps, measured, segments), walk), walk), walk),
            edges: edges,
            hazards: hazards,
            drivingSide: inputs.lazy.compactMap(\.drivingSide).first ?? .right,
            smoothedLine: laned ? nil : DriveLine.smooth(measured, segments),
            laneLine: laned ? DriveLine.smooth(lanes, segments) : nil
        )
    }

    /// The step being travelled at `s` (the last maneuver passed).
    public func stepIndex(at s: Double) -> Int {
        max(0, Self.lastIndex(atOrBefore: s, count: steps.count) { steps[$0].startDistance })
    }

    public func edge(at s: Double) -> NavEdge? {
        let i = Self.lastIndex(atOrBefore: s, count: edges.count) { edges[$0].startDistance }
        guard i >= 0 else { return nil }
        return s <= edges[i].endDistance ? edges[i] : nil
    }

    public func segment(at s: Double) -> NavSegment? {
        let i = Self.lastIndex(atOrBefore: s, count: segments.count) { segments[$0].startDistance }
        return i < 0 ? segments.first : segments[i]
    }

    /// The route from `s` to its end, thinned to at most `maxPoints`.
    public func ahead(from s: Double, maxPoints: Int = 500) -> [Coordinates] {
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
    public static func locate(_ points: [Coordinates], _ cumulative: [Double], _ target: Coordinates, from: Int) -> (index: Int, distance: Double) {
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
    public func ahead(of s: Double, maxPoints: Int = 500) -> [Coordinates] {
        let rest = Array(points.dropFirst(segmentIndex(at: s) + 1))
        let stride = max(1, Int((Double(rest.count) / Double(maxPoints - 2)).rounded(.up)))
        var thinned = rest.enumerated().filter { $0.offset % stride == 0 }.map(\.element)
        if let last = points.last, thinned.last != last { thinned.append(last) }
        return [point(at: s)] + thinned
    }

    /// Index of the polyline segment [i, i+1] containing distance `s`.
    public func segmentIndex(at s: Double) -> Int {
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

    public func point(at s: Double) -> Coordinates {
        guard let first = points.first else { return Coordinates(lat: 0, lng: 0) }
        guard points.count > 1 else { return first }
        let i = segmentIndex(at: s)
        let a = points[i], b = points[i + 1]
        let span = cumulative[i + 1] - cumulative[i]
        let t = span > 0 ? min(1, max(0, (s - cumulative[i]) / span)) : 0
        return Coordinates(lat: a.lat + (b.lat - a.lat) * t, lng: a.lng + (b.lng - a.lng) * t)
    }

    /// Route distance of the point nearest `target`, searching forward from `fromS`.
    public func distanceAlong(_ target: Coordinates, from fromS: Double = 0) -> Double {
        guard !points.isEmpty else { return 0 }
        return NavRoute.locate(points, cumulative, target, from: segmentIndex(at: fromS)).distance
    }

    /// Bearing of the polyline segment under `s`.
    public func bearing(at s: Double) -> Double {
        guard points.count >= 2 else { return 0 }
        let i = segmentIndex(at: s)
        return Geodesy.bearingDeg(points[i], points[i + 1])
    }

    /// Bearing of the chord from `s − window` to `s + window`, which turns the puck smoothly through corners.
    public func smoothedBearing(at s: Double, window: Double) -> Double {
        let from = point(at: max(0, s - window))
        let to = point(at: min(length, s + window))
        if from == to { return bearing(at: s) }
        return Geodesy.bearingDeg(from, to)
    }
}

/// Equirectangular projection of `p` onto segment ab. `d2` is in squared degrees of latitude: compare it, don't convert it.
public nonisolated func projectOntoSegment(_ a: Coordinates, _ b: Coordinates, _ p: Coordinates, cosLat: Double) -> (t: Double, d2: Double) {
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
    public init(_ segment: TimelineSegment) {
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
        structures = raw["structures"]?.arrayValue ?? []
        laneGeometry = DriveLine.decode(raw["laneGeometry"])
        self = withBoardingStep(departureStop: segment.transitDetails?["departureStop"]?["name"]?.stringValue)
    }

    /// A transit ride the planner gave no steps gets one: boarding at its first point. Transit guidance builds on this.
    public func withBoardingStep(departureStop: String?) -> NavSegmentInput {
        guard mode == "transit", instructions.isEmpty, let start = geometry.first else { return self }
        var segment = self
        segment.instructions = [NavInstruction(type: "board", text: departureStop ?? "", coordinate: start, streetName: departureStop)]
        return segment
    }
}

nonisolated extension NavInstruction {
    public init?(json o: [String: JSONValue]) {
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
    public init(json o: [String: JSONValue]) {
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
