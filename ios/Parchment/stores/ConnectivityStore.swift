import Observation

/// The network status views read, published by `ConnectivityService`.
@Observable
final class ConnectivityStore {
    static let shared = ConnectivityStore()

    private(set) var status: ConnectivityStatus

    var isOffline: Bool { status.isOffline }

    @ObservationIgnored private var subscription: Subscription?

    init(service: ConnectivityService = .shared) {
        status = service.status
        subscription = service.onStatusChange { [weak self] in self?.status = $0 }
    }
}
