import Foundation
import Observation

/// `stores/place/mangrove.store.ts`: the person's Mangrove signing session, in the Keychain under their account, since
/// its token can sign reviews as them.
@MainActor @Observable
final class MangroveStore {
    static let shared = MangroveStore()

    private(set) var session: MangroveSession?
    @ObservationIgnored private var accountId: String?
    @ObservationIgnored private let secure: SecureStore

    init(secure: SecureStore = KeychainSecureStore()) {
        self.secure = secure
    }

    var activeSession: MangroveSession? {
        guard let session, session.expiresAt > .now else { return nil }
        return session
    }

    /// Reads the session kept for the open account, once per account.
    func load() {
        let accountId = AccountScope.shared.current?.accountId
        guard accountId != self.accountId else { return }
        self.accountId = accountId
        session = accountId.flatMap { secure.data(.mangrove, account: $0) }.flatMap { try? JSONDecoder().decode(MangroveSession.self, from: $0) }
    }

    func set(_ session: MangroveSession) {
        self.session = session
        persist()
    }

    /// Drops the signing token but keeps who the reviewer is, to find their reviews.
    func expire() {
        session?.expiresAt = .distantPast
        persist()
    }

    /// Revokes the session at the signer and forgets it.
    func signOut() async {
        load()
        if let session = activeSession { await MangroveReviewService.shared.revoke(session) }
        session = nil
        persist()
    }

    private func persist() {
        guard let accountId else { return }
        secure.set(session.flatMap { try? JSONEncoder().encode($0) }, .mangrove, account: accountId)
    }
}
