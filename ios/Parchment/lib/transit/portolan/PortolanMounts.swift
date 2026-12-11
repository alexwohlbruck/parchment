import Foundation
import ParchmentKit

/// A merged pyramid: city systems in `_local`, cross-border rail in `_intercity`.
nonisolated struct MergedTier: Equatable, Sendable {
    var tier: String
    var feeds: [String]
    var maxzoom: Int
    var bounds: [Double]?
    var version: String?
}

extension MergedTier {
    /// `parseMergedTileJSON`: a manifest the client can draw from, or nil for anything malformed.
    nonisolated init?(tier: String, json: JSONValue) {
        let feeds = (json["feeds"]?.arrayValue ?? []).compactMap { $0.stringValue?.nilIfEmpty }
        guard !feeds.isEmpty else { return nil }
        let maxzoom = json["maxzoom"]?.numberValue ?? json["maxzoom"]?.stringValue.flatMap(Double.init)
        let bounds = json["bounds"]?.arrayValue?.compactMap(\.numberValue)
        self.init(
            tier: tier, feeds: feeds, maxzoom: maxzoom.map { Int($0) } ?? 15,
            bounds: bounds?.count == 4 ? bounds : nil, version: json["version"]?.stringValue?.nilIfEmpty
        )
    }
}

/// The web's `lib/transit/portolan/mounts.ts` and `lib/transit/portolan-merged.ts`.
nonisolated enum PortolanMounts {
    struct Viewport: Equatable, Sendable {
        var w: Double
        var s: Double
        var e: Double
        var n: Double
    }

    struct Plan: Equatable, Sendable {
        var want: [PortolanIndexEntry]
        var drop: [String]
    }

    static let mergedTiers = ["_local", "_intercity"]
    /// Feeds wanted for one viewport. Midtown Manhattan alone touches 17.
    static let maxMounted = 24
    /// Feeds kept mounted in total, counting the ones the viewport has left.
    static let maxKept = 40
    /// `ELEVATION_FORMAT` of the web's `lib/map-elevation/elevated-lines.ts`.
    static let elevationFormat = 7
    private static let mountPad = 0.25
    private static let uriComponent = CharacterSet(charactersIn: "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_.!~*'()")

    private static func padded(_ v: Viewport, _ pad: Double) -> Viewport {
        let width = v.e - v.w, height = v.n - v.s
        return Viewport(w: v.w - width * pad, s: v.s - height * pad, e: v.e + width * pad, n: v.n + height * pad)
    }

    private static func hits(_ box: [Double]?, _ v: Viewport) -> Bool {
        guard let box, box.count == 4 else { return true }
        return box[0] <= v.e && box[2] >= v.w && box[1] <= v.n && box[3] >= v.s
    }

    private static func distance(_ box: [Double]?, _ v: Viewport) -> Double {
        guard let box, box.count == 4 else { return 0 }
        let cx = (v.w + v.e) / 2, cy = (v.s + v.n) / 2
        let dx = max(box[0] - cx, 0, cx - box[2])
        let dy = max(box[1] - cy, 0, cy - box[3])
        return dx * dx + dy * dy
    }

    /// `planMounts`: the nearest feeds the padded viewport touches, and the farthest spares past `maxKept`.
    static func plan(_ regions: [PortolanIndexEntry], view: Viewport, mounted: Set<String>) -> Plan {
        let near = padded(view, mountPad)
        let want = regions.enumerated()
            .filter { hits($0.element.bounds, near) }
            .sorted { (distance($0.element.bounds, view), $0.offset) < (distance($1.element.bounds, view), $1.offset) }
            .prefix(maxMounted)
            .map(\.element)
        let wanted = Set(want.map(\.feed))
        let byFeed = Dictionary(regions.map { ($0.feed, $0) }, uniquingKeysWith: { first, _ in first })
        let spare = mounted.subtracting(wanted)
            .map { feed in (feed: feed, distance: byFeed[feed].map { distance($0.bounds, view) } ?? .infinity) }
            .sorted { ($1.distance, $0.feed) < ($0.distance, $1.feed) }
        let fresh = want.count(where: { !mounted.contains($0.feed) })
        let excess = max(0, mounted.count + fresh - maxKept)
        let drop = spare.enumerated().filter { $0.offset < excess || $0.element.distance == .infinity }.map(\.element.feed)
        return Plan(want: want, drop: drop)
    }

    /// `perFeedRegions`: the feeds still needing a pyramid of their own.
    static func perFeed(_ regions: [PortolanIndexEntry], merged: [MergedTier]) -> [PortolanIndexEntry] {
        let inMerged = Set(merged.flatMap(\.feeds))
        return regions.filter { !inMerged.contains($0.feed) }
    }

    /// A pyramid's tile template with Barrelman's elevation format; merged tiers carry their version.
    static func tiles(proxyBase: String, feed: String, version: String? = nil) -> String {
        let base = "\(proxyBase)/\(encode(feed))/{z}/{x}/{y}.mvt"
        let versioned = version.map { "\(base)?v=\(encode($0))" } ?? base
        return "\(versioned)\(versioned.contains("?") ? "&" : "?")elevation=\(elevationFormat)"
    }

    /// `encodeURIComponent`.
    static func encode(_ s: String) -> String {
        s.addingPercentEncoding(withAllowedCharacters: uriComponent) ?? s
    }
}
