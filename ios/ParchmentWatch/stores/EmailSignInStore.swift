import Foundation
import Observation
import ParchmentKit

/// *Use email* (31j): 01's one-time code, asked for and redeemed on the watch alone. The session it makes is marked as
/// this watch's, and comes back as a bearer token, never a cookie.
@Observable
final class EmailSignInStore {
    enum Step: Equatable {
        case email
        case code(String)
    }

    enum Problem: Equatable {
        case noAccount
        case wrongCode
        case failed
    }

    private(set) var step: Step = .email
    private(set) var busy = false
    private(set) var problem: Problem?

    @ObservationIgnored private let api: ApiClient

    private struct CodeRequest: Encodable {
        var email: String
    }

    private struct Redeem: Encodable {
        var method = "otp"
        var email: String
        var token: String
        var platform = "watchos"
        var model: String
        var deviceId: String
    }

    private struct SignedIn: Decodable {
        struct User: Decodable {
            var alias: String?
            var email: String
        }

        var token: String
        var user: User
    }

    static let transportHeader = ["X-Session-Transport": "bearer"]

    init(api: ApiClient = WatchSessionStore.shared.api) {
        self.api = api
    }

    func requestCode(_ email: String) async {
        let email = email.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !email.isEmpty, !busy else { return }
        busy = true
        problem = nil
        defer { busy = false }
        do {
            try await api.post("/auth/verify", body: CodeRequest(email: email), server: WatchSessionStore.shared.server)
            step = .code(email)
        } catch let error as ApiError where error.statusCode == 404 {
            problem = .noAccount
        } catch {
            problem = .failed
        }
    }

    func verify(_ code: String) async {
        guard case .code(let email) = step, !busy else { return }
        let code = code.filter(\.isNumber)
        guard !code.isEmpty else { return }
        busy = true
        problem = nil
        defer { busy = false }
        let server = WatchSessionStore.shared.server
        let hello = WatchDevice.hello
        do {
            let signedIn: SignedIn = try await api.post("/auth/sessions", body: Redeem(email: email, token: code, model: hello.model,
                                                                                      deviceId: hello.deviceId),
                                                        headers: Self.transportHeader, server: server)
            WatchSessionStore.shared.adopt(WatchSession(server: server, token: signedIn.token, sessionId: "",
                                                        handle: signedIn.user.alias ?? signedIn.user.email, deviceId: hello.deviceId))
        } catch let error as ApiError where error.statusCode == 401 {
            problem = .wrongCode
        } catch {
            problem = .failed
        }
    }

    func back() {
        step = .email
        problem = nil
    }
}
