import Foundation

/// `portolan-client.service.ts`: Portolan's pyramid index and per-feed indexes through the server's tile proxy.
enum PortolanService {
    private static let base = "/proxy/portolan"

    /// Every pyramid; a failure is none.
    static func regions(api: ApiClient = .shared) async -> [PortolanIndexEntry] {
        let list: [JSONValue]? = try? await api.get("\(base)/index.json")
        return (list ?? []).compactMap { $0.decode(PortolanIndexEntry.self) }
    }

    /// `<feed>/routes.json`, nil when the feed publishes none. Entries without a label are skipped.
    static func routeIndex(feed: String, api: ApiClient = .shared) async -> PortolanBullets.RouteIndex? {
        guard case .object(let entries)? = try? await api.get("\(base)/\(feed)/routes.json") as JSONValue else { return nil }
        return entries.compactMapValues { $0.decode(PortolanBullet.self) }
    }

    /// `<feed>/stops.json`, nil when the feed publishes none.
    static func stopIndex(feed: String, api: ApiClient = .shared) async -> PortolanBullets.StopIndex? {
        guard case .object(let entries)? = try? await api.get("\(base)/\(feed)/stops.json") as JSONValue else { return nil }
        return entries.compactMapValues(\.stringValue)
    }
}
