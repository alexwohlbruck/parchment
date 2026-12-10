import Foundation
import ParchmentKit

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

    /// `ensureMerged`'s fetch: a merged tier's manifest and class style, or nil when the server has none.
    static func mergedTier(_ tier: String, api: ApiClient = .shared) async -> (tier: MergedTier, style: JSONValue?)? {
        guard let tiles = try? await api.get("\(base)/\(tier)/tiles.json") as JSONValue,
              let merged = MergedTier(tier: tier, json: tiles) else { return nil }
        return (merged, await feedStyle(tier, api: api))
    }

    /// `<feed>/style.json`: the feed's per-class widths and opacities.
    static func feedStyle(_ feed: String, api: ApiClient = .shared) async -> JSONValue? {
        guard let style = try? await api.get("\(base)/\(feed)/style.json") as JSONValue, style.objectValue != nil else { return nil }
        return style
    }

    /// Where the network's tiles are served, for the engine to fetch directly.
    static func proxyBase(api: ApiClient = .shared) -> String {
        var server = api.baseURL.absoluteString
        while server.hasSuffix("/") { server.removeLast() }
        return server + base
    }
}
