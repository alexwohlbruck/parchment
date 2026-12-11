import Foundation

/// The web's `lib/directions/elevation-profile.ts` and `surface-breakdown.ts`: elevation against distance, its grades,
/// and how much of a route is paved.
nonisolated enum ElevationProfile {
    struct Point: Equatable, Sendable {
        var distance: Double
        var elevation: Double
    }

    /// A run of the route at one grade, in percent, positive uphill.
    struct Stretch: Equatable, Sendable {
        var startDistance: Double
        var endDistance: Double
        var grade: Double
    }

    /// Consecutive profile points on one edge; each run starts on the last point of the one before.
    struct Run: Equatable, Sendable {
        var edgeIndex: Int
        var points: [Point]
    }

    static let gradeStep = 10.0
    /// Metres each elevation is averaged over, so the steepest grade and the colours agree.
    static let gradeSmoothing = 150.0

    /// Elevation against metres travelled, for the vertices that carry one.
    static func profile(_ geometry: [[Double]], elevation: [Double]?) -> [Point] {
        guard let elevation, !elevation.isEmpty else { return [] }
        let distances = RouteTrack.cumulativeDistances(geometry)
        return geometry.indices.compactMap { i in i < elevation.count ? Point(distance: distances[i], elevation: elevation[i]) : nil }
    }

    /// The vertical range, padded 12 % so the line clears the edges; a flat profile gets a 20 m band.
    static func domain(_ data: [Point]) -> (min: Double, max: Double) {
        guard let range = range(data) else { return (0, 100) }
        let span = range.max - range.min == 0 ? 20 : range.max - range.min
        return (range.min - span * 0.12, range.max + span * 0.12)
    }

    static func range(_ data: [Point]) -> (min: Double, max: Double)? {
        guard let first = data.first else { return nil }
        return data.reduce((first.elevation, first.elevation)) { (min($0.0, $1.elevation), max($0.1, $1.elevation)) }
    }

    /// The profile point closest to `distance` along the route.
    static func nearest(_ data: [Point], _ distance: Double) -> Point? {
        data.min { abs($0.distance - distance) < abs($1.distance - distance) }
    }

    /// The edge covering `distance`, half-open, or -1.
    static func edgeIndex(_ edges: [RouteEdgeSegment], _ distance: Double) -> Int {
        var lo = 0, hi = edges.count - 1
        while lo <= hi {
            let mid = (lo + hi) / 2
            if distance < edges[mid].startDistance { hi = mid - 1 } else if distance >= edges[mid].endDistance { lo = mid + 1 } else { return mid }
        }
        return -1
    }

    /// `coloredProfilePaths` without the SVG: the profile cut where the covering edge changes.
    static func runs(_ data: [Point], edges: [RouteEdgeSegment]) -> [Run] {
        guard data.count >= 2 else { return [] }
        guard !edges.isEmpty else { return [Run(edgeIndex: -1, points: data)] }
        var runs: [Run] = []
        for point in data {
            let index = edgeIndex(edges, point.distance)
            if let last = runs.last, last.edgeIndex == index {
                runs[runs.count - 1].points.append(point)
            } else {
                runs.append(Run(edgeIndex: index, points: (runs.last?.points.last.map { [$0] } ?? []) + [point]))
            }
        }
        return runs.filter { $0.points.count >= 2 }
    }

    /// The elevation at `distance`, interpolated, searching on from `from`.
    private static func elevation(_ data: [Point], at distance: Double, from: Int) -> (elevation: Double, index: Int) {
        var i = from
        while i < data.count - 2 && data[i + 1].distance < distance { i += 1 }
        let a = data[i], b = i + 1 < data.count ? data[i + 1] : a
        let span = b.distance - a.distance
        let t = span > 0 ? min(1, max(0, (distance - a.distance) / span)) : 0
        return (a.elevation + (b.elevation - a.elevation) * t, i)
    }

    /// Resampled every `step` metres and averaged over `window` metres.
    static func smoothed(_ data: [Point], step: Double, window: Double) -> [Point] {
        guard data.count >= 2, let last = data.last else { return data }
        var samples: [Point] = []
        var index = 0
        var distance = data[0].distance
        while distance <= last.distance {
            let at = elevation(data, at: distance, from: index)
            index = at.index
            samples.append(Point(distance: distance, elevation: at.elevation))
            distance += step
        }
        if samples[samples.count - 1].distance < last.distance { samples.append(Point(distance: last.distance, elevation: last.elevation)) }
        let half = max(0, Int((window / step / 2).rounded()))
        guard half > 0 else { return samples }
        return samples.indices.map { i in
            let lo = max(0, i - half), hi = min(samples.count - 1, i + half)
            let sum = samples[lo...hi].reduce(0) { $0 + $1.elevation }
            return Point(distance: samples[i].distance, elevation: sum / Double(hi - lo + 1))
        }
    }

    /// Runs of at least `length` metres (100 m, or 1/150 of a long route), each with its grade.
    static func gradeStretches(_ data: [Point], length: Double? = nil) -> [Stretch] {
        guard data.count >= 2 else { return [] }
        let total = data[data.count - 1].distance - data[0].distance
        let run = length ?? max(100, total / 150)
        let samples = smoothed(data, step: gradeStep, window: gradeSmoothing)
        let every = max(1, Int((run / gradeStep).rounded()))
        return stride(from: 0, to: samples.count - 1, by: every).compactMap { i in
            let a = samples[i], b = samples[min(i + every, samples.count - 1)]
            let span = b.distance - a.distance
            return span > 0 ? Stretch(startDistance: a.distance, endDistance: b.distance, grade: (b.elevation - a.elevation) / span * 100) : nil
        }
    }

    /// The steepest climb over any 100 m, in percent, or 0.
    static func maxGrade(_ data: [Point]) -> Double {
        guard data.count >= 2, data[data.count - 1].distance - data[0].distance >= 100 else { return 0 }
        let samples = smoothed(data, step: gradeStep, window: gradeSmoothing)
        let every = Int((100 / gradeStep).rounded())
        guard samples.count > every else { return 0 }
        return (0..<(samples.count - every)).reduce(0) { steepest, i in
            let a = samples[i], b = samples[i + every]
            return max(steepest, (b.elevation - a.elevation) / (b.distance - a.distance) * 100)
        }
    }

    /// What a profile is coloured by; incline reads the elevation itself, steadier than the engine's slope.
    static func edges(for profile: RouteProfile, edges: [RouteEdgeSegment], data: [Point]) -> [RouteEdgeSegment] {
        guard profile == .incline, data.count > 1 else { return edges }
        return gradeStretches(data).map { RouteEdgeSegment(startDistance: $0.startDistance, endDistance: $0.endDistance, averageSlope: $0.grade) }
    }
}

/// How much of a route is paved, unpaved or of unknown surface (`surface-breakdown.ts`).
nonisolated enum SurfaceBreakdown {
    enum Kind: String, CaseIterable, Sendable { case paved, unpaved, unknown }

    struct Share: Equatable, Sendable {
        var kind: Kind
        var distance: Double
        var share: Double
    }

    static func kind(_ surface: String?) -> Kind {
        switch surface {
        case "paved_smooth", "paved", "paved_rough": .paved
        case "compacted", "gravel", "dirt", "path": .unpaved
        default: .unknown
        }
    }

    /// Stretches no edge covers count as unknown; empty without edges, so old routes show no bar.
    static func shares(_ edges: [RouteEdgeSegment], total: Double) -> [Share] {
        guard total > 0, !edges.isEmpty else { return [] }
        var distance: [Kind: Double] = [:]
        for edge in edges {
            distance[kind(edge.surface), default: 0] += max(0, min(edge.endDistance, total) - max(edge.startDistance, 0))
        }
        let covered = distance.values.reduce(0, +)
        distance[.unknown, default: 0] += max(0, total - covered)
        return Kind.allCases.compactMap { kind in
            let meters = distance[kind] ?? 0
            return meters > 0 ? Share(kind: kind, distance: meters, share: meters / total) : nil
        }
    }
}
