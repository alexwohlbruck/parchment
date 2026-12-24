import Foundation

/// A route as the swap rule compares it.
public nonisolated struct ComparedRoute: Equatable, Sendable {
    public var geometry: [Coordinates]
    public var seconds: Double

    public init(geometry: [Coordinates], seconds: Double) {
        self.geometry = geometry
        self.seconds = seconds
    }
}

/// When the server's reroute replaces the corridor's local one already on screen (14i).
public nonisolated enum RerouteSwap {
    public static let compareMetres = 3_000.0
    public static let nearMetres = 20.0
    public static let sharedFraction = 0.85
    public static let fasterSeconds = 60.0
    public static let fasterFraction = 0.10
    private static let sampleMetres = 25.0

    /// It takes another way, is clearly faster, or the local route found no way back to the old one.
    public static func shouldSwap(local: ComparedRoute, server: ComparedRoute, localRejoined: Bool) -> Bool {
        if !localRejoined { return true }
        let saved = local.seconds - server.seconds
        if saved > fasterSeconds, saved > local.seconds * fasterFraction { return true }
        return shared(server.geometry, with: local.geometry) < sharedFraction
    }

    /// How much of `line`'s first `compareMetres`, sampled every 25 m, lies within `nearMetres` of `other`.
    public static func shared(_ line: [Coordinates], with other: [Coordinates]) -> Double {
        let samples = samples(line)
        guard !samples.isEmpty, other.count >= 2 else { return 0 }
        let near = trimmed(other, metres: compareMetres + sampleMetres * 4)
        return Double(samples.count(where: { distance($0, to: near) <= nearMetres })) / Double(samples.count)
    }

    private static func samples(_ line: [Coordinates]) -> [Coordinates] {
        guard let first = line.first else { return [] }
        var out = [first]
        var walked = 0.0, next = sampleMetres
        for i in line.indices.dropFirst() {
            let a = line[i - 1], b = line[i]
            let piece = Geodesy.distanceMeters(a, b)
            while piece > 0, walked + piece >= next, next <= compareMetres {
                let t = (next - walked) / piece
                out.append(Coordinates(lat: a.lat + (b.lat - a.lat) * t, lng: a.lng + (b.lng - a.lng) * t))
                next += sampleMetres
            }
            walked += piece
            if walked > compareMetres { break }
        }
        return out
    }

    private static func trimmed(_ line: [Coordinates], metres: Double) -> [Coordinates] {
        var walked = 0.0
        for i in line.indices.dropFirst() {
            walked += Geodesy.distanceMeters(line[i - 1], line[i])
            if walked > metres { return Array(line[...i]) }
        }
        return line
    }

    private static func distance(_ p: Coordinates, to line: [Coordinates]) -> Double {
        let cosLat = cos(p.lat * .pi / 180)
        var best = Double.infinity
        for i in 0..<(line.count - 1) { best = min(best, projectOntoSegment(line[i], line[i + 1], p, cosLat: cosLat).d2) }
        return max(0, best).squareRoot() * 111_195
    }
}
