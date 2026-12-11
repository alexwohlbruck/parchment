import Foundation

/// Portolan's pyramid index and the route indexes covering some points, for bullets outside the app. Kept a day in
/// the App Group, so a widget's refresh fetches them at most once a day.
public enum BulletIndexService {
    private nonisolated struct Cached<Value: Codable>: Codable {
        var fetchedAt: Date
        var value: Value
    }

    private static let base = "/proxy/portolan"
    private static let maxAge: TimeInterval = 24 * 3600

    public static func load(at points: [Coordinates], api: ApiClient, now: Date = .now) async -> BulletIndex {
        let regions = await cached("portolan-index.json", now: now) { () async -> [PortolanIndexEntry]? in
            let list: [LenientElement<PortolanIndexEntry>]? = try? await api.get("\(base)/index.json")
            return list?.compactMap(\.value)
        } ?? []
        var index = BulletIndex(regions: regions)
        let feeds = Set(points.flatMap(index.feeds(at:)))
        for feed in feeds {
            index.routes[feed] = await cached("portolan-routes-\(feed).json", now: now) { () async -> PortolanBullets.RouteIndex? in
                let entries: [String: LenientElement<PortolanBullet>]? = try? await api.get("\(base)/\(feed)/routes.json")
                return entries?.compactMapValues(\.value)
            }
        }
        return index
    }

    /// Sign-out: the indexes aren't the account's, but nothing of a session stays behind.
    public static func clear() {
        guard let container = AppGroup.container,
              let names = try? FileManager.default.contentsOfDirectory(atPath: container.path()) else { return }
        names.filter { $0.hasPrefix("portolan-") }.forEach(AppGroup.remove)
    }

    private static func cached<Value: Codable>(_ name: String, now: Date, fetch: () async -> Value?) async -> Value? {
        let decoder = JSONDecoder()
        let stored = AppGroup.read(name).flatMap { try? decoder.decode(Cached<Value>.self, from: $0) }
        if let stored, now.timeIntervalSince(stored.fetchedAt) < maxAge { return stored.value }
        guard let fresh = await fetch() else { return stored?.value }
        if let data = try? JSONEncoder().encode(Cached(fetchedAt: now, value: fresh)) { try? AppGroup.write(data, to: name) }
        return fresh
    }
}
