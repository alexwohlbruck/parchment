import Foundation
import ParchmentKit

/// The web's lib/library/import/google-maps-url.ts: what a Google Maps link says about a place, its customer id, or a
/// spot when it's a dropped pin.
nonisolated enum GoogleMapsUrl {
    struct Link: Equatable, Sendable {
        var cid: String?
        var lat: Double?
        var lng: Double?
    }

    private static var featureId: Regex<(Substring, Substring)> { /!1s0x[0-9a-fA-F]+:0x([0-9a-fA-F]+)/ }
    private static var coordinatePair: Regex<(Substring, Substring, Substring)> { /^(-?\d{1,2}(?:\.\d+)?),\s*(-?\d{1,3}(?:\.\d+)?)$/ }
    private static var searchPath: Regex<(Substring, Substring)> { /\/maps\/search\/([^\/]+)/ }

    private static func coordinates(_ text: String?) -> Link {
        guard let text, let match = text.trimmingCharacters(in: .whitespacesAndNewlines).wholeMatch(of: coordinatePair),
              let lat = Double(match.1), let lng = Double(match.2)
        else { return Link() }
        // Takeout links a starred place it has no position for to 0,0.
        if lat == 0 && lng == 0 { return Link() }
        return abs(lat) <= 90 && abs(lng) <= 180 ? Link(lat: lat, lng: lng) : Link()
    }

    /// Reads the links Google puts in Takeout: `/maps/place/<name>/data=…!1s0x…:0x…` whose second half is the cid in hex,
    /// `?cid=…`, and `/maps/search/<lat>,<lng>` for dropped pins.
    static func read(_ url: String) -> Link {
        guard let components = URLComponents(string: url), components.scheme != nil, components.host != nil else { return Link() }
        let query = { (name: String) in components.queryItems?.first { $0.name == name }?.value?.replacingOccurrences(of: "+", with: " ") }
        if let cid = query("cid"), !cid.isEmpty, cid.allSatisfy { $0.isASCII && $0.isNumber } { return Link(cid: cid) }

        let path = components.percentEncodedPath.removingPercentEncoding ?? components.path
        if let feature = path.firstMatch(of: featureId), let cid = UInt64(feature.1, radix: 16) { return Link(cid: String(cid)) }

        let search = path.firstMatch(of: searchPath).map { String($0.1) }
        return coordinates(search ?? query("q") ?? query("query"))
    }
}

