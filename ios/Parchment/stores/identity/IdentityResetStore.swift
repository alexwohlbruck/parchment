import Foundation
import Observation
import ParchmentKit

/// `resetIdentity` and the reset path of `RecoveryWordsDialog.vue`: after the server erases everything, this device
/// drops its seed and every decrypted cache, and the identity reads Needs setup.
@Observable
final class IdentityResetStore {
    static let shared = IdentityResetStore()

    enum Failure: LocalizedError {
        case verify, server(String?)

        var errorDescription: String? {
            switch self {
            case .verify: String(localized: "settings.identity.recoveryKey.reset.verifyFailed")
            case .server(let message): message ?? String(localized: "settings.identity.recoveryKey.reset.failedFallback")
            }
        }
    }

    @ObservationIgnored private let service: IdentityResetService
    @ObservationIgnored private let scope: AccountScope

    init(service: IdentityResetService = IdentityResetService(), scope: AccountScope = .shared) {
        self.service = service
        self.scope = scope
    }

    func stepUp(email: Bool = false) async throws -> IdentityResetService.StepUp {
        guard let account = scope.current else { throw IdentityStore.Failure.noAccount }
        return try await service.stepUp(email: email, server: account.server)
    }

    func erase(code: String? = nil, passkey: WebAuthn.AuthenticationCredential? = nil) async throws {
        guard let account = scope.current else { throw IdentityStore.Failure.noAccount }
        do {
            try await service.reset(code: code, passkey: passkey, server: account.server)
        } catch ApiError.status(401, _) {
            throw Failure.verify
        } catch {
            throw Failure.server((error as? ApiError)?.message)
        }
        await IdentityStore.shared.forgetSeed()
        await FriendKeyPinsStore.shared.reset()
        CollectionKeysStore.shared.close()
        PrivatePointsStore.shared.clearAll()
        RecentsStore.shared.forgetAll()
        async let collections: Void = CollectionsStore.shared.refresh()
        async let bookmarks: Void = BookmarksStore.shared.refresh()
        async let routes: Void = RoutesStore.shared.refresh()
        async let canvases: Void = CanvasesStore.shared.refresh()
        async let trips: Void = SavedTripsStore.shared.refresh()
        _ = await (collections, bookmarks, routes, canvases, trips)
    }
}
