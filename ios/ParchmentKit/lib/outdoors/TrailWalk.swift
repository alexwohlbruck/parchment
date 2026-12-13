import Foundation

/// A walk mostly on paths and tracks, where Backtrack starts recording by itself (31n).
public nonisolated enum TrailWalk {
    public static let offStreetClasses: Set<String> = ["path", "track", "bridleway"]

    public static func matches(_ route: NavRoute) -> Bool {
        let walked = route.edges.filter { route.segments.indices.contains($0.segmentIndex) && TravelMode.canonical(route.segments[$0.segmentIndex].mode) == "walking" }
        let total = walked.reduce(0) { $0 + $1.endDistance - $1.startDistance }
        let off = walked.filter { offStreetClasses.contains($0.roadClass ?? "") }.reduce(0) { $0 + $1.endDistance - $1.startDistance }
        return total > 0 && off / total > 0.5
    }
}
