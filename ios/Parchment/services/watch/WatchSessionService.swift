import Foundation
import ParchmentKit

/// Makes the paired watch its own session, a child of this phone's (`POST /auth/sessions/companion`).
struct WatchSessionService {
    private struct Body: Encodable {
        var deviceId: String
        var platform = "watchos"
        var model: String
        var appVersion: String
    }

    var api: ApiClient = .shared

    func create(for hello: WatchHello, server: URL, handle: String?) async throws -> WatchSession {
        let issued: IssuedSession = try await api.post("/auth/sessions/companion",
                                                       body: Body(deviceId: hello.deviceId, model: hello.model, appVersion: hello.appVersion),
                                                       server: server)
        return WatchSession(server: server, token: issued.token, sessionId: issued.sessionId,
                            expiresAt: issued.expiresAt.flatMap(ISODate.parse), handle: handle, deviceId: hello.deviceId)
    }
}
