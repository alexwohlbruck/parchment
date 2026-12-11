import Foundation
import ParchmentKit

/// `transit-alerts.store.ts`: alerts cached by exactly what was asked for, for a minute, with concurrent askers
/// sharing one request. A failure is cached as none. 14c's trip legs reuse it.
final class TransitAlertsStore: AccountScoped {
    static let shared = TransitAlertsStore()
    static let ttl: TimeInterval = 60

    private struct Entry {
        var alerts: [ServiceAlert]
        var fetchedAt: Date
    }

    private var cache: [String: Entry] = [:]
    private var inFlight: [String: Task<[ServiceAlert], Never>] = [:]
    private let fetcher: (AlertQuery) async throws -> [ServiceAlert]
    private let now: () -> Date

    init(fetcher: @escaping (AlertQuery) async throws -> [ServiceAlert] = { try await TransitAlertsService.fetch($0) },
         now: @escaping () -> Date = { .now }) {
        self.fetcher = fetcher
        self.now = now
    }

    func open(_ account: AccountSession) async {}

    func close() {
        inFlight.values.forEach { $0.cancel() }
        inFlight = [:]
        cache = [:]
    }

    func alerts(_ query: AlertQuery) async -> [ServiceAlert] {
        guard !query.isEmpty else { return [] }
        let key = query.key
        if let cached = cache[key], now().timeIntervalSince(cached.fetchedAt) < Self.ttl { return cached.alerts }
        if let pending = inFlight[key] { return await pending.value }
        let task = Task {
            let alerts = (try? await fetcher(query)) ?? []
            cache[key] = Entry(alerts: alerts, fetchedAt: now())
            inFlight[key] = nil
            return alerts
        }
        inFlight[key] = task
        return await task.value
    }
}
