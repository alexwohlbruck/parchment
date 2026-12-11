import Foundation
import Observation

/// `usePlaceVisitHistory.ts` for the open place: one request with up to 100 visits, shared by the Overview row and
/// the visits page. Failures hide the row and say nothing.
@Observable
final class PlaceVisitsStore: AccountScoped {
    static let shared = PlaceVisitsStore()

    private(set) var request: PlaceVisitRequest?
    private(set) var history: PlaceVisitHistory?
    private(set) var isLoading = false

    @ObservationIgnored private var requestId = 0
    @ObservationIgnored private let fetcher: LocationHistoryFetching
    @ObservationIgnored private let credentials: () -> DawarichCredentials?

    init(fetcher: LocationHistoryFetching = TimelineService.shared,
         credentials: @escaping () -> DawarichCredentials? = { IntegrationsStore.shared.dawarichCredentials() }) {
        self.fetcher = fetcher
        self.credentials = credentials
    }

    /// The answer when the place has been visited; nil hides the row.
    func visits(for request: PlaceVisitRequest?) -> PlaceVisitHistory? {
        guard let request, request == self.request, let history, history.totalVisits > 0 else { return nil }
        return history
    }

    func isLoading(_ request: PlaceVisitRequest?) -> Bool {
        request != nil && request == self.request && isLoading
    }

    /// Nil (no tracker, no access, no centre) clears it without a request.
    func load(_ next: PlaceVisitRequest?) async {
        requestId += 1
        let id = requestId
        request = next
        history = nil
        #if DEBUG
        if let fixture, next != nil { return history = fixture }
        #endif
        guard let next, let credentials = credentials() else { return isLoading = false }
        isLoading = true
        let answer = try? await fetcher.placeVisits(next, credentials: credentials)
        guard id == requestId else { return }
        history = answer
        isLoading = false
    }

    func open(_ account: AccountSession) async {}

    func close() {
        requestId += 1
        request = nil
        history = nil
        isLoading = false
    }

    #if DEBUG
    @ObservationIgnored var fixture: PlaceVisitHistory?
    #endif
}
