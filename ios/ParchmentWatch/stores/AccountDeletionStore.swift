import Foundation
import Observation
import ParchmentKit

/// Delete account on the watch: an emailed code, since a passkey can't be asserted here, then the same
/// `DELETE /users/me` as the phone, and the watch's own wipe.
@Observable
final class AccountDeletionStore {
    enum Problem: Equatable { case wrongCode, lastAdmin, failed }

    private(set) var codeSent = false
    private(set) var busy = false
    private(set) var problem: Problem?

    @ObservationIgnored private let session: WatchSessionStore

    init(session: WatchSessionStore = .shared) {
        self.session = session
    }

    func sendCode() async {
        busy = true
        defer { busy = false }
        do {
            _ = try await session.api.post("users/me/delete/step-up", body: ["method": "email"])
            codeSent = true
            problem = nil
        } catch {
            problem = .failed
        }
    }

    func delete(code: String) async {
        struct Body: Encodable {
            var confirm = "delete-my-account"
            var code: String
        }
        busy = true
        defer { busy = false }
        do {
            try await session.api.delete("users/me", body: Body(code: code.filter(\.isNumber)))
            session.wipe()
        } catch ApiError.status(403, _) {
            problem = .wrongCode
        } catch ApiError.status(409, _) {
            problem = .lastAdmin
        } catch {
            problem = .failed
        }
    }
}
