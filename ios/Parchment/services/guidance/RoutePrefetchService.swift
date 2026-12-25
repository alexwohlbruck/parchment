@preconcurrency import MapLibre
import Foundation
import Network
import ParchmentKit

/// Fetches the tiles along the road ahead in one burst while guidance follows a route online, so the radio wakes once
/// for a long stretch and a dead zone ahead still has a map (`route-prefetch.service.ts`). Each tile goes into the
/// engine's ambient cache under the exact URL the map asks for.
final class RoutePrefetchService {
    static let shared = RoutePrefetchService()

    /// The view shows about this far either side of the route.
    static let reachMeters = 500.0
    static let maxTilesPerBurst = 150
    static let concurrent = 6

    private var fetched: Set<String> = []
    private var queue: [URL] = []
    private var running = 0
    private var coveredTo = -Double.infinity
    private var coveredRoute: Double?
    private var generation = 0
    private var constrained = false
    private var monitor: NWPathMonitor?
    private var sources: [OfflineSource]?

    /// Called on each progress update; does nothing until the traveller is halfway through what's been fetched.
    func update(route: NavRoute, s: Double, mode: String, zoom: Double?) {
        startMonitor()
        let ahead = RouteTiles.ahead(mode)
        if route.length != coveredRoute { coveredTo = -.infinity }
        guard RouteTiles.isDue(s: s, ahead: ahead, coveredTo: coveredTo), let zoom else { return }
        guard !ConnectivityService.shared.isOffline, !constrained else { return }
        let from = max(s, coveredTo)
        coveredRoute = route.length
        coveredTo = s + ahead
        let z = Int(zoom.rounded(.down))
        var urls: [URL] = []
        for source in tileSources() where z >= source.minzoom {
            for tile in RouteTiles.tiles(route, from: from, to: coveredTo, z: min(z, source.styleMaxzoom ?? source.maxzoom), reach: Self.reachMeters) {
                let string = TileMath.tileUrl(source.tiles, z: tile.z, x: tile.x, y: tile.y)
                guard !fetched.contains(string), let url = URL(string: string) else { continue }
                fetched.insert(string)
                urls.append(url)
            }
        }
        queue += urls.prefix(Self.maxTilesPerBurst)
        for dropped in urls.dropFirst(Self.maxTilesPerBurst) { fetched.remove(dropped.absoluteString) }
        pump()
    }

    /// Guidance ended or the route changed.
    func stop() {
        generation += 1
        queue = []
        fetched = []
        coveredTo = -.infinity
        coveredRoute = nil
        sources = nil
        monitor?.cancel()
        monitor = nil
    }

    /// The basemap's xyz sources for the selected server, the ones the map draws its streets from.
    private func tileSources() -> [OfflineSource] {
        if let sources { return sources }
        let inputs = OfflineMapSources.shared.inputs(server: ServerStore.shared.selected, settings: .shared, layers: .shared)
        let found = (inputs?.styleSources.values.compactMap(LayerOptions.offlineSource) ?? []).filter { $0.kind != .rasterDem || MapSettingsStore.shared.terrain3d }
        sources = found
        return found
    }

    /// Low Data Mode stands in for the web's `saveData`.
    private func startMonitor() {
        guard monitor == nil else { return }
        let monitor = NWPathMonitor()
        monitor.pathUpdateHandler = { [weak self] path in
            let constrained = path.isConstrained
            Task { @MainActor in self?.constrained = constrained }
        }
        monitor.start(queue: DispatchQueue(label: "app.parchment.route-prefetch"))
        self.monitor = monitor
    }

    private func pump() {
        let generation = generation
        while running < Self.concurrent, !queue.isEmpty {
            let url = queue.removeFirst()
            running += 1
            Task { [weak self] in
                let stored = await Self.fetch(url)
                guard let self, self.generation == generation else { return }
                running -= 1
                if !stored { fetched.remove(url.absoluteString) }
                pump()
            }
        }
    }

    private nonisolated static func fetch(_ url: URL) async -> Bool {
        var request = URLRequest(url: url)
        request.networkServiceType = .background
        guard let (data, response) = try? await URLSession.shared.data(for: request, delegate: LowPriority.shared),
              let http = response as? HTTPURLResponse, http.statusCode == 200 || http.statusCode == 204
        else { return false }
        let headers = CacheHeaders(http)
        MLNOfflineStorage.shared.preload(data, for: url, modifiedOn: headers.modified, expiresOn: headers.expires, eTag: headers.eTag,
                                         mustRevalidate: headers.mustRevalidate)
        return true
    }
}

/// Starts each prefetch request at low priority, behind anything the map asks for itself.
private final class LowPriority: NSObject, URLSessionTaskDelegate, Sendable {
    static let shared = LowPriority()

    func urlSession(_ session: URLSession, didCreateTask task: URLSessionTask) {
        task.priority = URLSessionTask.lowPriority
    }
}

/// The caching headers the engine keeps with a preloaded resource.
private nonisolated struct CacheHeaders {
    var modified: Date?
    var expires: Date?
    var eTag: String?
    var mustRevalidate = false

    init(_ response: HTTPURLResponse) {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.timeZone = .gmt
        formatter.dateFormat = "EEE, dd MMM yyyy HH:mm:ss zzz"
        let header = { (name: String) in response.value(forHTTPHeaderField: name) }
        modified = header("Last-Modified").flatMap(formatter.date(from:))
        eTag = header("ETag")
        let control = header("Cache-Control")?.lowercased() ?? ""
        mustRevalidate = control.contains("must-revalidate") || control.contains("no-cache")
        if let maxAge = control.split(separator: ",").lazy.compactMap({ part -> Double? in
            let pair = part.trimmingCharacters(in: .whitespaces).split(separator: "=")
            return pair.count == 2 && pair[0] == "max-age" ? Double(pair[1]) : nil
        }).first {
            expires = Date().addingTimeInterval(maxAge)
        } else {
            expires = header("Expires").flatMap(formatter.date(from:))
        }
    }
}
