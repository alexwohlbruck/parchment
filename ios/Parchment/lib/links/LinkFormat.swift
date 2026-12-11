import Foundation
import ParchmentKit

/// Parchment's link format, modelled on Google's Maps URLs, as the web's `lib/links/link-format.ts` reads it. All three
/// clients pass the table in `web/src/test/fixtures/links/links.json`.
nonisolated enum LinkFormat {
    /// The directions stop that stands for the person's location.
    static let hereWaypoint = "here"

    private static let travelModes = [
        "driving": "driving", "walking": "walking", "bicycling": "cycling", "cycling": "cycling", "transit": "transit",
    ]

    private static let number = #"-?\d+(?:\.\d+)?"#
    private static let point = try! NSRegularExpression(pattern: #"^\s*("# + number + #")\s*,\s*("# + number + #")\s*(?:,([\s\S]*))?$"#)
    private static let mapView = try! NSRegularExpression(pattern: #"^/@("# + number + #"),("# + number + #")(?:[,/].*)?$"#)
    private static let unreserved = CharacterSet(charactersIn: "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~,")

    private struct Point {
        var lat: String
        var lng: String
        var label: String?
    }

    private struct Parts {
        var path: String
        var query: String
        var fragment: String
    }

    /// The web path any Parchment link opens: the documented format rewritten, every other path as it is.
    static func path(_ link: String) -> String {
        if let formatted = formatPath(link) { return formatted }
        let parts = parts(link)
        return parts.path + (parts.query.isEmpty ? "" : "?\(parts.query)") + (parts.fragment.isEmpty ? "" : "#\(parts.fragment)")
    }

    /// The web path a documented-format link opens; nil for any other path.
    static func formatPath(_ link: String) -> String? {
        let parts = parts(link)
        if let view = groups(mapView, parts.path) {
            return point("\(view[0] ?? ""),\(view[1] ?? "")").map { placePath($0, name: nil) }
        }
        let query = params(parts.query)
        if parts.path.range(of: #"^/dir/?$"#, options: [.regularExpression, .caseInsensitive]) != nil { return directions(query) }
        guard query["api"] == "1" else { return nil }
        if parts.path.range(of: #"^/search/?$"#, options: [.regularExpression, .caseInsensitive]) != nil { return search(query["query"] ?? "") }
        if parts.path.range(of: #"^/place/?$"#, options: [.regularExpression, .caseInsensitive]) != nil { return place(query) }
        return nil
    }

    /// Percent-encodes all but A-Z a-z 0-9 - . _ ~ and the comma, the same on every client.
    static func encode(_ value: String) -> String {
        value.addingPercentEncoding(withAllowedCharacters: unreserved) ?? value
    }

    private static func decode(_ value: String) -> String {
        let spaced = value.replacingOccurrences(of: "+", with: " ")
        return spaced.removingPercentEncoding ?? spaced
    }

    private static func params(_ query: String) -> [String: String] {
        var map: [String: String] = [:]
        for pair in query.split(separator: "&", omittingEmptySubsequences: true) {
            let name: String
            let value: String
            if let at = pair.firstIndex(of: "=") {
                name = decode(String(pair[..<at]))
                value = decode(String(pair[pair.index(after: at)...]))
            } else {
                name = decode(String(pair))
                value = ""
            }
            if map[name] == nil { map[name] = value }
        }
        return map
    }

    private static func parts(_ link: String) -> Parts {
        var rest = Substring(link.trimmingCharacters(in: .whitespacesAndNewlines))
        if let scheme = rest.range(of: #"^[a-zA-Z][a-zA-Z0-9+.-]*:"#, options: .regularExpression) {
            let name = rest[scheme].dropLast().lowercased()
            rest = rest[scheme.upperBound...]
            if rest.hasPrefix("//") {
                rest = rest.dropFirst(2)
                let end = rest.firstIndex { $0 == "/" || $0 == "?" || $0 == "#" } ?? rest.endIndex
                let authority = rest[..<end]
                rest = rest[end...]
                // `parchment://dir/…` names the section as its host.
                if name == AppLinks.scheme, !authority.isEmpty { rest = "/\(authority)\(rest)" }
            }
        }
        let hash = rest.firstIndex(of: "#")
        let fragment = hash.map { String(rest[rest.index(after: $0)...]) } ?? ""
        let beforeHash = hash.map { rest[..<$0] } ?? rest
        let mark = beforeHash.firstIndex(of: "?")
        let path = mark.map { String(beforeHash[..<$0]) } ?? String(beforeHash)
        let query = mark.map { String(beforeHash[beforeHash.index(after: $0)...]) } ?? ""
        return Parts(path: path.isEmpty ? "/" : path, query: query, fragment: fragment)
    }

    private static func groups(_ regex: NSRegularExpression, _ text: String) -> [String?]? {
        let range = NSRange(text.startIndex..., in: text)
        guard let match = regex.firstMatch(in: text, range: range) else { return nil }
        return (1..<match.numberOfRanges).map { i in Range(match.range(at: i), in: text).map { String(text[$0]) } }
    }

    private static func point(_ text: String?) -> Point? {
        guard let text, let g = groups(point, text), let lat = g[0], let lng = g[1],
              let la = Double(lat), let ln = Double(lng), abs(la) <= 90, abs(ln) <= 180
        else { return nil }
        let label = g[2]?.trimmingCharacters(in: .whitespacesAndNewlines)
        return Point(lat: lat, lng: lng, label: label?.isEmpty == false ? label : nil)
    }

    private static func wp(_ p: Point) -> String {
        "\(p.lat),\(p.lng)" + (p.label.map { ",\(encode($0))" } ?? "")
    }

    private static func search(_ text: String) -> String {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        return trimmed.isEmpty ? "/search" : "/search?q=\(encode(trimmed))"
    }

    private static func directions(_ query: [String: String]) -> String {
        let destination = query["destination"]?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        guard !destination.isEmpty else { return "/directions" }
        guard let to = point(destination) else { return search(destination) }
        let via = (query["waypoints"] ?? "").split(separator: "|", omittingEmptySubsequences: false).compactMap { point(String($0)) }
        let stops = [point(query["origin"]).map(wp) ?? hereWaypoint] + via.map(wp) + [wp(to)]
        let mode = travelModes[(query["travelmode"] ?? "").trimmingCharacters(in: .whitespaces).lowercased()]
        return "/directions?" + stops.map { "wp=\($0)" }.joined(separator: "&") + (mode.map { "&mode=\($0)" } ?? "")
    }

    private static func placePath(_ p: Point, name: String?) -> String {
        name.map { "/place/location/\(encode($0))/\(p.lat)/\(p.lng)" } ?? "/place/coords/\(p.lat)/\(p.lng)"
    }

    private static func place(_ query: [String: String]) -> String {
        let text = query["query"]?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        let asPoint = point(text)
        if let at = point(query["ll"]) { return placePath(at, name: asPoint == nil && !text.isEmpty ? text : nil) }
        if let asPoint { return placePath(asPoint, name: asPoint.label) }
        return text.isEmpty ? "/" : search(text)
    }
}
