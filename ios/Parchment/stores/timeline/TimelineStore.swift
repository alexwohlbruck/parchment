import Foundation
import Observation
import ParchmentKit

/// Port of `timeline.store.ts`: the range on show, its history, and the last 8 ranges loaded.
@Observable
final class TimelineStore: AccountScoped {
    static let shared = TimelineStore()
    static let cacheLimit = 8

    enum Failure: Equatable {
        /// No `location:sharing`.
        case noAccess
        /// The tracker answered with an error, or there's no provider (502, 503).
        case trackerDown
        /// Missing credentials or any other failure.
        case failed
    }

    private(set) var range: TimelineRange
    private(set) var data: LocationHistory? {
        didSet { if data != oldValue { drawing = data.map { TimelineDrawing(entries: $0.entries) } } }
    }
    /// What the map draws, built once per answer rather than on every map update.
    private(set) var drawing: TimelineDrawing?
    private(set) var isLoading = false
    private(set) var failure: Failure?

    @ObservationIgnored private var cache: [String: LocationHistory] = [:]
    @ObservationIgnored private var recency: [String] = []
    @ObservationIgnored private var request: Task<Void, Never>?
    @ObservationIgnored private var requestId = 0
    @ObservationIgnored private let fetcher: LocationHistoryFetching
    @ObservationIgnored private let credentials: () -> DawarichCredentials?
    @ObservationIgnored private let onTrackerDown: () -> Void
    @ObservationIgnored private let calendar: Calendar

    init(fetcher: LocationHistoryFetching = TimelineService.shared,
         credentials: @escaping () -> DawarichCredentials? = { IntegrationsStore.shared.dawarichCredentials() },
         onTrackerDown: @escaping () -> Void = { IntegrationsStore.shared.markDegraded(DawarichConfig.integrationId) },
         calendar: Calendar = .current) {
        self.fetcher = fetcher
        self.credentials = credentials
        self.onTrackerDown = onTrackerDown
        self.calendar = calendar
        range = TimelineRanges.day(.now, calendar: calendar)
    }

    var entries: [LocationHistoryEntry] { data?.entries ?? [] }
    var dailyStats: [LocationHistoryDailyStats] { data?.dailyStats ?? [] }

    func setRange(_ next: TimelineRange) {
        range = next
        load()
    }

    /// A cached range paints at once; otherwise the newest request wins and any older one is cancelled.
    func load() {
        failure = nil
        #if DEBUG
        if let fixture { return data = fixture(range) }
        #endif
        let key = TimelineRanges.cacheKey(range)
        request?.cancel()
        requestId += 1
        if let cached = cache[key] {
            touch(key)
            data = cached
            isLoading = false
            return
        }
        guard let credentials = credentials() else {
            data = nil
            isLoading = false
            failure = .failed
            return
        }
        let id = requestId
        let range = range
        isLoading = true
        request = Task { [fetcher, calendar] in
            do {
                let history = try await fetcher.history(range: range, stats: TimelineRanges.stats(for: range, calendar: calendar),
                                                        timezone: calendar.timeZone.identifier, credentials: credentials)
                guard id == self.requestId else { return }
                self.store(history, key: key)
                self.data = history
            } catch {
                guard id == self.requestId, !Self.isCancellation(error) else { return }
                self.data = nil
                self.failure = self.failure(for: error)
            }
            if id == self.requestId { self.isLoading = false }
        }
    }

    /// Leaving the view, signing out, or the tracker going off.
    func clear() {
        request?.cancel()
        requestId += 1
        cache = [:]
        recency = []
        data = nil
        failure = nil
        isLoading = false
        range = TimelineRanges.day(.now, calendar: calendar)
    }

    func open(_ account: AccountSession) async {}

    func close() { clear() }

    private func failure(for error: Error) -> Failure {
        switch (error as? ApiError)?.statusCode {
        case 403: return .noAccess
        case 502, 503:
            onTrackerDown()
            return .trackerDown
        default: return .failed
        }
    }

    private func store(_ history: LocationHistory, key: String) {
        cache[key] = history
        touch(key)
        while recency.count > Self.cacheLimit {
            cache[recency.removeFirst()] = nil
        }
    }

    private func touch(_ key: String) {
        recency.removeAll { $0 == key }
        recency.append(key)
    }

    #if DEBUG
    @ObservationIgnored private var fixture: ((TimelineRange) -> LocationHistory)?

    /// Debug screenshots: every range answers from the fixture, with no request.
    func showFixture(_ fixture: @escaping (TimelineRange) -> LocationHistory) {
        self.fixture = fixture
        load()
    }
    #endif

    private static func isCancellation(_ error: Error) -> Bool {
        if error is CancellationError { return true }
        if case .network(let kind, _) = error as? ApiError { return kind == .cancelled }
        return false
    }
}
