import Foundation

/// Port of `web/src/lib/offline/streets/street-graph.ts`: the decoded walk and bike graph of a saved area, both
/// directions of every edge in one adjacency list.
nonisolated final class StreetGraph: @unchecked Sendable {
    enum Profile: String, Sendable { case walking, cycling }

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
    /// For node `n`, half-edges `adjStart[n] ..< adjStart[n + 1]` in `adjEdge`; `adjReverse` marks ones walked `to → from`.
    let adjStart: [Int]
    let adjEdge: [Int]
    let adjReverse: [Bool]
    let cells: [Int64: [Int]]
    /// `[west, south, east, north]`.
    let bounds: [Double]

    private let lock = NSLock()
    private var mainNetworks: [Profile: [Bool]] = [:]

    var nodeCount: Int { nodeLng.count }

    private static func cellKey(_ x: Int, _ y: Int) -> Int64 { Int64(x) << 32 | Int64(UInt32(bitPattern: Int32(truncatingIfNeeded: y))) }
    private static func cell(_ value: Double) -> Int { Int((value / cellDegrees).rounded(.down)) }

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
        self.adjStart = adjStart
        self.adjEdge = adjEdge
        self.adjReverse = adjReverse
        self.cells = cells
        self.bounds = pkg.bounds
    }

    /// Whether a cyclist riding edge `e` in this direction goes against a one-way street.
    func againstOneWay(_ e: Int, reverse: Bool) -> Bool {
        edgeFlags[e] & (reverse ? StreetFlags.bikeForwardOnly : StreetFlags.bikeBackwardOnly) != 0
    }

    /// Whether `profile` may travel edge `e` this way; `walkBike` lets a cyclist push against one-way streets.
    func canTraverse(_ e: Int, reverse: Bool, profile: Profile, walkBike: Bool = false) -> Bool {
        let flags = edgeFlags[e]
        if profile == .walking { return flags & StreetFlags.foot != 0 }
        if flags & StreetFlags.bike == 0 { return false }
        return walkBike || !againstOneWay(e, reverse: reverse)
    }

    func next(_ half: Int) -> Int { adjReverse[half] ? edgeFrom[adjEdge[half]] : edgeTo[adjEdge[half]] }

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
