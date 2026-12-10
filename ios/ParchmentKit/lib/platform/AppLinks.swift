import Foundation

/// The `parchment://` links widgets, intents, controls and Spotlight open. A web path opens as the router reads it;
/// directions to one place carry `to`, which the app fills in from the current location.
public nonisolated enum AppLinks {
    public static let scheme = "parchment"

    public struct Destination: Equatable, Sendable {
        public var coordinates: Coordinates
        public var name: String?
        public var mode: String?

        public init(coordinates: Coordinates, name: String? = nil, mode: String? = nil) {
            self.coordinates = coordinates
            self.name = name
            self.mode = mode
        }
    }

    /// A web path, such as a place's, as an app link.
    public static func path(_ path: String) -> URL {
        URL(string: "\(scheme)://\(path.hasPrefix("/") ? path : "/\(path)")")!
    }

    public static let navigate = path("/navigate")
    /// The search field, focused.
    public static let search = path("/search")

    public static func directions(to destination: Destination) -> URL {
        var components = URLComponents()
        components.scheme = scheme
        components.host = ""
        components.path = "/directions"
        let point = "\(format(destination.coordinates.lat)),\(format(destination.coordinates.lng))"
        components.queryItems = [URLQueryItem(name: "to", value: [point, destination.name].compactMap { $0 }.joined(separator: ","))]
            + (destination.mode.map { [URLQueryItem(name: "mode", value: $0)] } ?? [])
        return components.url!
    }

    /// Directions to Home, else the first frequent; the app's start when there's neither.
    public static func directionsHome(_ snapshot: PlatformSnapshot?) -> URL {
        guard let home = snapshot?.home else { return path("/") }
        return directions(to: Destination(coordinates: home.coordinates, name: home.name, mode: snapshot?.mode))
    }

    /// The destination of a `directions(to:)` link; nil for any other link.
    public static func destination(_ url: URL) -> Destination? {
        guard url.scheme == scheme, url.path == "/directions",
              let items = URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems,
              let to = items.first(where: { $0.name == "to" })?.value
        else { return nil }
        let parts = to.split(separator: ",", maxSplits: 2, omittingEmptySubsequences: false).map(String.init)
        guard parts.count >= 2, let lat = Double(parts[0]), let lng = Double(parts[1]), abs(lat) <= 90, abs(lng) <= 180 else { return nil }
        let name = parts.count > 2 ? parts[2].trimmingCharacters(in: .whitespaces).nilIfEmpty : nil
        return Destination(coordinates: Coordinates(lat: lat, lng: lng), name: name, mode: items.first { $0.name == "mode" }?.value?.nilIfEmpty)
    }

    /// The web path and query an app link opens, percent-encoding kept.
    public static func webPath(_ url: URL) -> String {
        guard let components = URLComponents(url: url, resolvingAgainstBaseURL: false) else { return "/" }
        let path = components.percentEncodedPath.isEmpty ? "/" : components.percentEncodedPath
        return components.percentEncodedQuery.map { "\(path)?\($0)" } ?? path
    }

    private static func format(_ value: Double) -> String {
        String(format: "%.6f", value)
    }
}
