import Foundation
import ParchmentKit

/// Search, departures and trip planning over the saved areas' packages (`offline-engine.service.ts` and its worker),
/// off the main thread. Packages load on the first query after the areas change.
actor OfflineEngine {
    static let shared = OfflineEngine()

    struct Region: Equatable, Sendable {
        var id: String
        /// Changes whenever the area's packages are saved again, so they reload.
        var savedAt: String
        var places: URL?
        var timetable: URL?
        var streets: URL?

        var key: String { "\(id)@\(savedAt)" }
    }

    private struct Loaded {
        var key: String
        var places: [PackagePlace]
        var trips: OfflineTrips.Region
    }

    private var regions: [Region] = []
    private var loaded: [String: Loaded] = [:]
    private var synced = false
    private var index: PlaceIndex?

    /// Kept on the main actor so callers can skip the hop when there is nothing to ask.
    @MainActor private(set) static var hasRegions = false

    /// Publishes the areas, flagging them on the main actor at once so a query in the same turn already sees them.
    @MainActor static func publish(_ regions: [Region]) {
        hasRegions = !regions.isEmpty
        Task { await shared.setRegions(regions) }
    }

    /// The ready areas it answers from.
    func setRegions(_ next: [Region]) {
        guard next.map(\.key) != regions.map(\.key) else { return }
        regions = next
        synced = false
        if next.isEmpty {
            loaded = [:]
            index = nil
        }
    }

    func search(_ query: String, near: Coordinates?, limit: Int = 20) -> [PackagePlace] {
        guard sync() else { return [] }
        return placeIndex().search(query, near: near, limit: limit)
    }

    func place(_ id: String) -> PackagePlace? {
        guard sync() else { return nil }
        return placeIndex().byId[id]
    }

    func departures(_ stop: OfflineStopBoard.Query, after: Date = .now) -> TransitStopInfo? {
        guard sync() else { return nil }
        for timetable in loaded.values.compactMap(\.trips.timetable) {
            if let s = OfflineStopBoard.findStop(timetable, stop) {
                return OfflineStopBoard.board(timetable, stop: s, after: Int(after.timeIntervalSince1970))
            }
        }
        return nil
    }

    /// The planner's JSON, its instructions still unworded; nil when no area covers both ends or finds no trip.
    func plan(_ request: OfflineTrips.Request) -> JSONValue? {
        guard sync() else { return nil }
        let response = OfflineTrips.plan(regions.compactMap { loaded[$0.id]?.trips }, request)
        guard let trips = response?["trips"]?.arrayValue, !trips.isEmpty else { return nil }
        return response
    }

    private func sync() -> Bool {
        guard !regions.isEmpty else { return false }
        guard !synced else { return true }
        var next: [String: Loaded] = [:]
        for region in regions {
            if let current = loaded[region.id], current.key == region.key { next[region.id] = current }
            else { next[region.id] = Self.load(region) }
        }
        let changed = next.count != loaded.count || next.contains { loaded[$0.key]?.key != $0.value.key }
        loaded = next
        if changed { index = nil }
        synced = true
        return true
    }

    private func placeIndex() -> PlaceIndex {
        if let index { return index }
        let built = PlaceIndex(regions.compactMap { loaded[$0.id] }.flatMap(\.places))
        index = built
        return built
    }

    private static func read<T: Decodable>(_ type: T.Type, _ url: URL?) -> T? {
        guard let url, let data = try? Data(contentsOf: url) else { return nil }
        do {
            return try JSONDecoder().decode(type, from: data)
        } catch {
            print("[offline] couldn't read \(url.lastPathComponent): \(error)")
            return nil
        }
    }

    private static func load(_ region: Region) -> Loaded {
        let version = OfflinePackageFormat.version
        let places = read(PlacesPackage.self, region.places).flatMap { $0.version == version ? $0.places : nil } ?? []
        let graph = read(StreetsPackage.self, region.streets).flatMap { $0.version == version ? StreetGraph($0) : nil }
        let timetable = read(TimetablePackage.self, region.timetable).flatMap { $0.version == version && !$0.trips.isEmpty ? Timetable($0) : nil }
        let stopNodes = graph.flatMap { g in timetable.map { OfflineTrips.stopNodes(g, $0) } }
        return Loaded(key: region.key, places: places, trips: .init(id: region.id, graph: graph, timetable: timetable, stopNodes: stopNodes))
    }
}
