import Foundation
import ParchmentKit

/// Port of `web/src/lib/offline/streets/street-graph.ts`: the decoded walk and bike graph of a saved area, or a route
/// corridor's driving graph, both directions of every edge in one adjacency list.
nonisolated final class StreetGraph: @unchecked Sendable {
    enum Profile: String, Sendable { case walking, cycling, driving }

    static let scale = 1e6
    static let cellDegrees = 0.002

    let nodeLng: [Double]
    let nodeLat: [Double]
    let edgeFrom: [Int]
    let edgeTo: [Int]
    /// Metres.
    let edgeLength: [Double]
    let edgeFlags: [Int]
    let edgeName: [Int]
    let shapeStart: [Int]
    let shapeCount: [Int]
    let shapeLng: [Double]
    let shapeLat: [Double]
    let names: [String]
    let structures: [Int: [JSONValue]]?
    /// For node `n`, half-edges `adjStart[n] ..< adjStart[n + 1]` in `adjEdge`; `adjReverse` marks ones walked `to → from`.
    let adjStart: [Int]
    let adjEdge: [Int]
    let adjReverse: [Bool]
    let cells: [Int64: [Int]]
    /// `[west, south, east, north]`.
    let bounds: [Double]
    /// Turn restrictions keyed by `turnKey` of the from edge and the via node: each a to edge and a kind.
    private let restrictions: [Int64: [(to: Int, kind: Int)]]

    private let lock = NSLock()
    private var mainNetworks: [Profile: [Bool]] = [:]
    private var edgeCells: [Int64: [Int]]?

    var nodeCount: Int { nodeLng.count }

    private static func cellKey(_ x: Int, _ y: Int) -> Int64 { Int64(x) << 32 | Int64(UInt32(bitPattern: Int32(truncatingIfNeeded: y))) }
    private static func cell(_ value: Double) -> Int { Int((value / cellDegrees).rounded(.down)) }
    private static func turnKey(_ edge: Int, _ node: Int) -> Int64 { Int64(edge) << 32 | Int64(UInt32(truncatingIfNeeded: node)) }
    /// km/h by `RoadClass` when a way has no `maxspeed`.
    private static let defaultKmh: [Double] = [30, 105, 85, 65, 55, 45, 40, 30, 10, 15, 45, 30, 30, 30, 30, 30]

    init(_ pkg: StreetsPackage) {
        let nodeCount = pkg.nodes.count / 2
        var nodeLng = [Double](repeating: 0, count: nodeCount), nodeLat = nodeLng
        var lng = 0, lat = 0
        for i in 0..<nodeCount {
            lng += pkg.nodes[i * 2]
            lat += pkg.nodes[i * 2 + 1]
            nodeLng[i] = Double(lng) / Self.scale
            nodeLat[i] = Double(lat) / Self.scale
        }
        let stride = StreetFlags.edgeStride
        let edgeCount = pkg.edges.count / stride
        var edgeFrom = [Int](repeating: 0, count: edgeCount), edgeTo = edgeFrom, edgeFlags = edgeFrom, edgeName = edgeFrom
        var shapeStart = edgeFrom, shapeCount = edgeFrom
        var edgeLength = [Double](repeating: 0, count: edgeCount)
        var shapeLng = [Double](repeating: 0, count: pkg.shapes.count / 2), shapeLat = shapeLng
        var degree = [Int](repeating: 0, count: nodeCount + 1)
        var shape = 0
        for e in 0..<edgeCount {
            let o = e * stride
            edgeFrom[e] = pkg.edges[o]
            edgeTo[e] = pkg.edges[o + 1]
            edgeLength[e] = Double(Float(Double(pkg.edges[o + 2]) / 10))
            edgeFlags[e] = pkg.edges[o + 3]
            edgeName[e] = pkg.edges[o + 4]
            let count = pkg.edges[o + 5]
            shapeStart[e] = shape
            shapeCount[e] = count
            var x = nodeLng[edgeFrom[e]] * Self.scale, y = nodeLat[edgeFrom[e]] * Self.scale
            for _ in 0..<count {
                x += Double(pkg.shapes[shape * 2])
                y += Double(pkg.shapes[shape * 2 + 1])
                shapeLng[shape] = x / Self.scale
                shapeLat[shape] = y / Self.scale
                shape += 1
            }
            degree[edgeFrom[e]] += 1
            degree[edgeTo[e]] += 1
        }
        var adjStart = [Int](repeating: 0, count: nodeCount + 1)
        for n in 0..<nodeCount { adjStart[n + 1] = adjStart[n] + degree[n] }
        var fill = Array(adjStart.prefix(nodeCount))
        var adjEdge = [Int](repeating: 0, count: edgeCount * 2)
        var adjReverse = [Bool](repeating: false, count: edgeCount * 2)
        for e in 0..<edgeCount {
            adjEdge[fill[edgeFrom[e]]] = e
            fill[edgeFrom[e]] += 1
            let back = fill[edgeTo[e]]
            fill[edgeTo[e]] += 1
            adjEdge[back] = e
            adjReverse[back] = true
        }
        var cells: [Int64: [Int]] = [:]
        for n in 0..<nodeCount { cells[Self.cellKey(Self.cell(nodeLng[n]), Self.cell(nodeLat[n])), default: []].append(n) }
        var restrictions: [Int64: [(to: Int, kind: Int)]] = [:]
        let records = pkg.restrictions, rs = StreetFlags.restrictionStride
        for o in Swift.stride(from: 0, through: records.count - rs, by: rs) {
            let from = records[o], to = records[o + 1]
            guard (0..<edgeCount).contains(from), (0..<edgeCount).contains(to) else { continue }
            let via: Int
            if edgeTo[from] == edgeFrom[to] || edgeTo[from] == edgeTo[to] { via = edgeTo[from] }
            else if edgeFrom[from] == edgeFrom[to] || edgeFrom[from] == edgeTo[to] { via = edgeFrom[from] }
            else { continue }
            restrictions[Self.turnKey(from, via), default: []].append((to, records[o + 2]))
        }

        self.nodeLng = nodeLng
        self.nodeLat = nodeLat
        self.edgeFrom = edgeFrom
        self.edgeTo = edgeTo
        self.edgeLength = edgeLength
        self.edgeFlags = edgeFlags
        self.edgeName = edgeName
        self.shapeStart = shapeStart
        self.shapeCount = shapeCount
        self.shapeLng = shapeLng
        self.shapeLat = shapeLat
        self.names = pkg.names
        structures = pkg.structures.map { rows in
            Dictionary(grouping: rows) { row in
                row.objectValue?["edge"]?.numberValue.flatMap { Int(exactly: $0) } ?? -1
            }
        }
        self.adjStart = adjStart
        self.adjEdge = adjEdge
        self.adjReverse = adjReverse
        self.cells = cells
        self.bounds = pkg.bounds
        self.restrictions = restrictions
    }

    /// Whether a driver may turn from edge `from` onto edge `to` at node `via`.
    func turnAllowed(from: Int, via: Int, to: Int) -> Bool {
        guard let rules = restrictions[Self.turnKey(from, via)] else { return true }
        let only = rules.filter { $0.kind == StreetFlags.restrictionOnly }
        if !only.isEmpty { return only.contains { $0.to == to } }
        return !rules.contains { $0.to == to }
    }

    /// Seconds to drive edge `e`: its tagged limit, else its road class's usual speed.
    func driveSeconds(_ e: Int) -> Double {
        let flags = edgeFlags[e]
        let tagged = flags >> StreetFlags.maxspeedShift & StreetFlags.maxspeedMask
        let kmh = tagged > 0 ? Double(tagged) : Self.defaultKmh[flags >> StreetFlags.roadClassShift & StreetFlags.roadClassMask]
        return edgeLength[e] / (kmh / 3.6)
    }

    /// Whether a cyclist riding edge `e` in this direction goes against a one-way street.
    func againstOneWay(_ e: Int, reverse: Bool) -> Bool {
        edgeFlags[e] & (reverse ? StreetFlags.bikeForwardOnly : StreetFlags.bikeBackwardOnly) != 0
    }

    /// Whether `profile` may travel edge `e` this way; `walkBike` lets a cyclist push against one-way streets.
    func canTraverse(_ e: Int, reverse: Bool, profile: Profile, walkBike: Bool = false) -> Bool {
        let flags = edgeFlags[e]
        if profile == .walking { return flags & StreetFlags.foot != 0 }
        if profile == .driving {
            if flags & StreetFlags.car == 0 { return false }
            return flags & (reverse ? StreetFlags.carForwardOnly : StreetFlags.carBackwardOnly) == 0
        }
        if flags & StreetFlags.bike == 0 { return false }
        return walkBike || !againstOneWay(e, reverse: reverse)
    }

    func next(_ half: Int) -> Int { adjReverse[half] ? edgeFrom[adjEdge[half]] : edgeTo[adjEdge[half]] }

    /// The half-edge travelling `e` in the given direction.
    func half(_ e: Int, reverse: Bool) -> Int {
        let start = reverse ? edgeTo[e] : edgeFrom[e]
        for i in adjStart[start]..<adjStart[start + 1] where adjEdge[i] == e && adjReverse[i] == reverse { return i }
        preconditionFailure("edge \(e) has no half from node \(start)")
    }

    /// Edges by the cells they pass through: a highway edge can run kilometres between its nodes.
    private func cellsOfEdges() -> [Int64: [Int]] {
        lock.lock()
        defer { lock.unlock() }
        if let edgeCells { return edgeCells }
        var found: [Int64: [Int]] = [:]
        for e in edgeFrom.indices {
            let points = edgePoints(e, reverse: false)
            for (a, b) in zip(points, points.dropFirst()) {
                let pieces = max(1, Int((max(abs(b[0] - a[0]), abs(b[1] - a[1])) / (Self.cellDegrees / 2)).rounded(.up)))
                for k in 0...pieces {
                    let t = Double(k) / Double(pieces)
                    let key = Self.cellKey(Self.cell(a[0] + (b[0] - a[0]) * t), Self.cell(a[1] + (b[1] - a[1]) * t))
                    if found[key]?.last != e { found[key, default: []].append(e) }
                }
            }
        }
        edgeCells = found
        return found
    }

    /// Edges that may pass within `maxMeters` of a point; the caller measures them.
    func edgesNear(lng: Double, lat: Double, maxMeters: Double) -> Set<Int> {
        let reach = Int((maxMeters / 111_195 / Self.cellDegrees / max(0.2, cos(lat * .pi / 180))).rounded(.up))
        let cx = Self.cell(lng), cy = Self.cell(lat), cells = cellsOfEdges()
        var out: Set<Int> = []
        for dx in -reach...reach {
            for dy in -reach...reach { out.formUnion(cells[Self.cellKey(cx + dx, cy + dy)] ?? []) }
        }
        return out
    }

    /// Nodes within `maxMeters` of a point, nearest first.
    func nodesNear(lng: Double, lat: Double, maxMeters: Double) -> [Int] {
        let cosLat = cos(lat * .pi / 180)
        let reach = Int((maxMeters / 111_195 / Self.cellDegrees / max(0.2, cosLat)).rounded(.up))
        let cx = Self.cell(lng), cy = Self.cell(lat)
        var found: [(node: Int, d: Double)] = []
        for dx in -reach...reach {
            for dy in -reach...reach {
                for n in cells[Self.cellKey(cx + dx, cy + dy)] ?? [] {
                    let d = Self.approxMeters(lng, lat, nodeLng[n], nodeLat[n])
                    if d <= maxMeters { found.append((n, d)) }
                }
            }
        }
        return found.sorted { $0.d < $1.d }.map(\.node)
    }

    /// Nodes on the largest network `profile` can travel, ignoring one-way rules, so a stray piece cut off at the
    /// area's edge never strands a route.
    private func mainNetwork(_ profile: Profile) -> [Bool] {
        lock.lock()
        defer { lock.unlock() }
        if let cached = mainNetworks[profile] { return cached }
        var component = [Int](repeating: -1, count: nodeCount)
        var sizes: [Int] = []
        var stack: [Int] = []
        for start in 0..<nodeCount where component[start] < 0 {
            let id = sizes.count
            var size = 0
            component[start] = id
            stack.append(start)
            while let n = stack.popLast() {
                size += 1
                for i in adjStart[n]..<adjStart[n + 1] {
                    let e = adjEdge[i]
                    guard canTraverse(e, reverse: false, profile: profile) || canTraverse(e, reverse: true, profile: profile) else { continue }
                    let next = next(i)
                    if component[next] < 0 {
                        component[next] = id
                        stack.append(next)
                    }
                }
            }
            sizes.append(size)
        }
        let largest = sizes.indices.max { sizes[$0] < sizes[$1] } ?? -1
        let main = component.map { $0 == largest }
        mainNetworks[profile] = main
        return main
    }

    static func approxMeters(_ lng1: Double, _ lat1: Double, _ lng2: Double, _ lat2: Double) -> Double {
        PlaceIndex.approxMeters(lng1, lat1, lng2, lat2)
    }

    func contains(lng: Double, lat: Double) -> Bool {
        lng >= bounds[0] && lng <= bounds[2] && lat >= bounds[1] && lat <= bounds[3]
    }

    /// The nearest node on the main network `profile` travels, within `maxMeters`.
    func nearestNode(lng: Double, lat: Double, profile: Profile, maxMeters: Double = 500) -> Int? {
        let cosLat = cos(lat * .pi / 180)
        let reach = Int((maxMeters / 111_195 / Self.cellDegrees / max(0.2, cosLat)).rounded(.up))
        let cx = Self.cell(lng), cy = Self.cell(lat)
        let main = mainNetwork(profile)
        var best: Int?
        var bestDist = maxMeters
        for ring in 0...max(0, reach) {
            for dx in -ring...ring {
                for dy in -ring...ring where max(abs(dx), abs(dy)) == ring {
                    for n in cells[Self.cellKey(cx + dx, cy + dy)] ?? [] {
                        let d = Self.approxMeters(lng, lat, nodeLng[n], nodeLat[n])
                        if d < bestDist, main[n] {
                            best = n
                            bestDist = d
                        }
                    }
                }
            }
            if best != nil, bestDist < Double(ring) * Self.cellDegrees * 111_195 * cosLat { break }
        }
        return best
    }

    /// The edge's points from where it is entered to where it is left, as `[lng, lat]`.
    func edgePoints(_ e: Int, reverse: Bool) -> [[Double]] {
        var points: [[Double]] = [[nodeLng[edgeFrom[e]], nodeLat[edgeFrom[e]]]]
        for k in 0..<shapeCount[e] { points.append([shapeLng[shapeStart[e] + k], shapeLat[shapeStart[e] + k]]) }
        points.append([nodeLng[edgeTo[e]], nodeLat[edgeTo[e]]])
        return reverse ? points.reversed() : points
    }
}

nonisolated extension StreetGraph {
    /// Project only the traversed piece onto the new line. Never infer an absent altitude.
    static func traversed(_ part: JSONValue, from: Double, until: Double, offset: Double, reverse: Bool = false, edgeLength: Double? = nil) -> JSONValue? {
        // The package quantizes vertex coordinates and profile measures independently.
        func station(_ s: Double) -> Double {
            guard let edgeLength, s > 0, abs(s - edgeLength) <= 0.2 else { return s }
            return edgeLength
        }
        guard var row = part.objectValue, let start = row["startDistance"]?.numberValue,
              let end = row["endDistance"]?.numberValue else { return nil }
        let lo = max(start, from), hi = min(station(end), until)
        guard lo < hi else { return nil }
        func along(_ s: Double) -> Double { offset + (reverse ? until - s : s - from) }
        row["edge"] = nil
        row["startDistance"] = .number(along(reverse ? hi : lo))
        row["endDistance"] = .number(along(reverse ? lo : hi))
        let samples = row.removeValue(forKey: "profile")?.arrayValue?.compactMap(\.arrayValue) ?? []
        var kept: [JSONValue] = []
        for (x, y) in zip(samples, samples.dropFirst()) {
            guard x.count == 3, y.count == 3, let a = x[0].numberValue, let endSample = y[0].numberValue else { continue }
            let b = station(endSample)
            guard a < b, b > lo, a < hi else { continue }
            func at(_ s: Double) -> JSONValue {
                func height(_ i: Int) -> JSONValue {
                    if s == a { return x[i] }
                    if s == b { return y[i] }
                    guard let u = x[i].numberValue, let v = y[i].numberValue else { return .null }
                    return .number(u + (v - u) * (s - a) / (b - a))
                }
                return .array([.number(along(s)), height(1), height(2)])
            }
            if kept.isEmpty { kept.append(at(max(a, lo))) }
            kept.append(at(min(b, hi)))
        }
        if reverse { kept.reverse() }
        if kept.count >= 2 { row["profile"] = .array(kept) }
        return .object(row)
    }

    func pathStructures(_ steps: [StreetRouter.Step], approach: Double = 0, trim: Double = 0) -> [JSONValue]? {
        guard let structures else { return nil }
        if structures.isEmpty { return [] }
        var result: [JSONValue] = []
        var offset = approach
        for (i, step) in steps.enumerated() {
            let points = edgePoints(step.edge, reverse: false)
            var length = 0.0
            for (a, b) in zip(points, points.dropFirst()) { length += GeoLine.haversineMeters(a[1], a[0], b[1], b[0]) }
            let cut = i == 0 ? min(max(trim, 0), length) : 0
            let lo = step.reverse ? 0 : cut, hi = step.reverse ? length - cut : length
            for part in structures[step.edge] ?? [] {
                if let row = Self.traversed(part, from: lo, until: hi, offset: offset, reverse: step.reverse, edgeLength: length) { result.append(row) }
            }
            offset += length - cut
        }
        func start(_ part: JSONValue) -> Double { part.objectValue?["startDistance"]?.numberValue ?? 0 }
        return result.sorted { start($0) < start($1) }
    }
}
