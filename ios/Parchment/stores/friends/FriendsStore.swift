import Foundation
import Observation

/// The friend list half of `friends.store.ts`, which sharing reads; invitations and locations are 22.
@Observable
final class FriendsStore: AccountScoped {
    static let shared = FriendsStore()

    private(set) var friends: [Friendship] = []
    private(set) var hasLoaded = false

    @ObservationIgnored private var account: AccountSession?
    @ObservationIgnored private var loading: Task<Void, Never>?
    @ObservationIgnored private let service: FriendsService
    @ObservationIgnored private let scope: AccountScope

    init(service: FriendsService = FriendsService(), scope: AccountScope = .shared) {
        self.service = service
        self.scope = scope
    }

    func open(_ account: AccountSession) async {
        self.account = account
    }

    func close() {
        loading?.cancel()
        loading = nil
        account = nil
        friends = []
        hasLoaded = false
    }

    func friend(handle: String) -> Friendship? {
        let key = Handle.canonical(handle)
        return friends.first { Handle.canonical($0.friendHandle) == key }
    }

    /// One request at a time; a failure keeps the list it had.
    func load() async {
        if let loading { return await loading.value }
        guard let account else { return }
        let task = Task {
            guard let fresh = try? await service.friends(server: account.server), scope.isCurrent(account) else { return }
            friends = fresh
            hasLoaded = true
        }
        loading = task
        await task.value
        loading = nil
    }

    func loadIfNeeded() async {
        if !hasLoaded { await load() }
    }
}
