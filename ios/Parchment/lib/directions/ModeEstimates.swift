import Foundation
import ParchmentKit

// The web's lib/directions/mode-estimates.ts: each mode's travel time, planned beating estimated.

/// Seconds per mode; a present key with a nil value means the mode has no route.
typealias TravelTimes = [String: Double?]

nonisolated enum TravelTime: Equatable, Sendable {
    case ready(Double)
    case noRoute
    case loading
    case unknown
}

/// Travel times per search key, dropping the least recently written past `max`.
nonisolated struct TravelTimesCache: Equatable, Sendable {
    private(set) var keys: [String] = []
    private var entries: [String: TravelTimes] = [:]

    init() {}

    subscript(key: String) -> TravelTimes? { entries[key] }

    /// A copy with `times` merged into the entry at `key`, now the most recent.
    func merging(_ times: TravelTimes, at key: String, max: Int = ModeEstimates.kept) -> TravelTimesCache {
        var next = self
        next.entries[key] = (entries[key] ?? [:]).merging(times) { _, new in new }
        next.keys.removeAll { $0 == key }
        next.keys.append(key)
        while next.keys.count > max {
            next.entries.removeValue(forKey: next.keys.removeFirst())
        }
        return next
    }
}

nonisolated enum ModeEstimates {
    /// The modes the estimates call takes (`ESTIMATE_MODES`).
    static let estimateModes = [SelectedMode.walking, SelectedMode.biking, SelectedMode.driving, SelectedMode.transit]

    static let kept = 30

    /// Coordinates to about 10 m, so a wandering fix still hits the cache.
    static func key(points: [Coordinates], departureTime: String?, preferences: String) -> String {
        let coords = points.map { String(format: "%.4f,%.4f", $0.lat, $0.lng) }.joined(separator: ";")
        return "\(coords)|\(departureTime ?? "")|\(preferences)"
    }

    /// The trip a list leads with: its recommended one, else its first.
    static func leadTrip<T>(_ trips: [T], isRecommended: (T) -> Bool) -> T? {
        trips.first(where: isRecommended) ?? trips.first
    }

    static func travelTime(for mode: String, planned: TravelTimes?, estimated: TravelTimes?, loading: Bool) -> TravelTime {
        let known = planned?.keys.contains(mode) == true
        let present = known || estimated?.keys.contains(mode) == true
        let seconds: Double? = known ? planned?[mode] ?? nil : estimated?[mode] ?? nil
        if let seconds { return .ready(seconds) }
        if present { return .noRoute }
        if mode == SelectedMode.multi { return fastest(planned: planned, estimated: estimated, loading: loading) }
        return loading ? .loading : .unknown
    }

    /// The quickest mode once every mode has a time, standing in for a mixed trip nobody has planned yet.
    static func fastest(planned: TravelTimes?, estimated: TravelTimes?, loading: Bool) -> TravelTime {
        let known = (estimated ?? [:]).merging(planned ?? [:]) { _, new in new }
        guard estimateModes.allSatisfy({ known.keys.contains($0) }) else { return loading ? .loading : .unknown }
        let seconds = estimateModes.compactMap { known[$0] ?? nil }
        return seconds.min().map(TravelTime.ready) ?? .noRoute
    }

    /// Modes still without a time, leaving out the one a full plan is answering.
    static func modesToEstimate(planning: String, planned: TravelTimes?, estimated: TravelTimes?) -> [String] {
        estimateModes.filter { mode in
            mode != planning && planned?.keys.contains(mode) != true && estimated?.keys.contains(mode) != true
        }
    }
}
