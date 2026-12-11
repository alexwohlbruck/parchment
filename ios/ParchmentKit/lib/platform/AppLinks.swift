import Foundation

/// The `parchment://` links widgets, intents, controls and Spotlight open: web paths, and directions from here in the
/// documented link format (`/dir/?api=1&destination=`), so each one also works on the web.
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
        components.path = "/dir/"
        let point = "\(format(destination.coordinates.lat)),\(format(destination.coordinates.lng))"
        components.queryItems = [
            URLQueryItem(name: "api", value: "1"),
            URLQueryItem(name: "destination", value: [point, destination.name].compactMap { $0 }.joined(separator: ",")),
        ] + (destination.mode.map { [URLQueryItem(name: "travelmode", value: $0)] } ?? [])
        // A literal `+` in a name would read back as a space.
        components.percentEncodedQuery = components.percentEncodedQuery?.replacingOccurrences(of: "+", with: "%2B")
        return components.url!
    }

    /// Directions to Home, else the first frequent; the app's start when there's neither.
    public static func directionsHome(_ snapshot: PlatformSnapshot?) -> URL {
        guard let home = snapshot?.home else { return path("/") }
        return directions(to: Destination(coordinates: home.coordinates, name: home.name, mode: snapshot?.mode))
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
