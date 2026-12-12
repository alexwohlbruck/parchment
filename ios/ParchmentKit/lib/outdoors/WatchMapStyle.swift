import Foundation

/// The watch map's two looks (31n): the everyday map, or contours, hillshade and trails.
public nonisolated enum WatchMapStyle: String, Codable, CaseIterable, Sendable {
    case standard
    case outdoors

    /// The raster variant to draw: `outdoors-dark`, or its `-ft` copy for imperial units, since contour labels are baked
    /// into the tiles. Falls back to the metric copy, then to the standard variant, when the server lacks one.
    public func variant(in variants: [String], dark: Bool, imperial: Bool, standard: String?) -> String? {
        guard self == .outdoors else { return standard }
        let base = dark ? "outdoors-dark" : "outdoors-light"
        let wanted = imperial ? ["\(base)-ft", base] : [base]
        return wanted.first(where: variants.contains) ?? standard
    }

    /// Outdoors for a walk that's mostly on paths and tracks, where the everyday map shows little.
    public static func forTrip(_ route: NavRoute) -> WatchMapStyle? {
        let walked = route.edges.filter { route.segments.indices.contains($0.segmentIndex) && TravelMode.canonical(route.segments[$0.segmentIndex].mode) == "walking" }
        let total = walked.reduce(0) { $0 + $1.endDistance - $1.startDistance }
        let off = walked.filter { offStreetClasses.contains($0.roadClass ?? "") }.reduce(0) { $0 + $1.endDistance - $1.startDistance }
        return total > 0 && off / total > 0.5 ? .outdoors : nil
    }

    public static let offStreetClasses: Set<String> = ["path", "track", "bridleway"]
}
