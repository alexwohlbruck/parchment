import Foundation

/// Port of `web/src/services/place/place-cache.ts`: an LRU of place responses by request, also indexed by place id.
final class PlaceCache {
    struct Entry {
        let place: Place
        let fetchedAt: Date
    }

    static let maxSize = 50
    static let staleAfter: TimeInterval = 10 * 60

    private let now: () -> Date
    /// Oldest first.
    private var order: [String] = []
    private var byRequest: [String: Entry] = [:]
    private var byPlaceId: [String: (key: String, entry: Entry)] = [:]

    init(now: @escaping () -> Date = Date.init) {
        self.now = now
    }

    func get(_ key: String, placeId: String? = nil) -> Entry? {
        if let entry = byRequest[key] { return entry }
        return placeId.flatMap { byPlaceId[$0]?.entry }
    }

    func set(_ key: String, _ place: Place) {
        let entry = Entry(place: place, fetchedAt: now())
        order.removeAll { $0 == key }
        order.append(key)
        byRequest[key] = entry
        byPlaceId[place.id] = (key, entry)
        while order.count > Self.maxSize {
            let evicted = order.removeFirst()
            guard let old = byRequest.removeValue(forKey: evicted) else { continue }
            // A newer entry may share the place id.
            if let indexed = byPlaceId[old.place.id], indexed.key == evicted, indexed.entry.fetchedAt == old.fetchedAt {
                byPlaceId[old.place.id] = nil
            }
        }
    }

    func isStale(_ entry: Entry) -> Bool {
        now().timeIntervalSince(entry.fetchedAt) > Self.staleAfter
    }

    func clear() {
        order = []
        byRequest = [:]
        byPlaceId = [:]
    }

    /// Request parameters as a stable key, sorted so their order doesn't matter.
    static func key(_ params: [String: String]) -> String {
        params.keys.sorted().map { "\($0)=\(params[$0]!)" }.joined(separator: "&")
    }
}
