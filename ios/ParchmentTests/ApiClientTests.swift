import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

struct ApiClientTests {
    let production = URL(string: "https://api.parchment.app")!
    let local = URL(string: "http://localhost:5000")!

    @Test func sendsEachServerOnlyItsOwnToken() async throws {
        let (api, stub) = StubServer.client { _ in .init(json: "{}") }
        api.setSessionToken("prod-token", for: production)

        api.baseURL = production
        let _: [String: String] = try await api.get("auth/passkeys")
        api.baseURL = local
        let _: [String: String] = try await api.get("auth/passkeys")

        #expect(stub.requests[0].value(forHTTPHeaderField: "Authorization") == "Bearer prod-token")
        #expect(stub.requests[1].value(forHTTPHeaderField: "Authorization") == nil)
    }

    @Test func reportsUnauthorizedWithTheServer() async {
        let (api, _) = StubServer.client { _ in .init(status: 401, json: #"{"message":"Unauthorized"}"#) }
        api.baseURL = local
        var unauthorized: URL?
        api.onUnauthorized = { unauthorized = $0 }

        await #expect(throws: ApiError.status(401, message: "Unauthorized")) {
            try await api.delete("auth/passkeys/1")
        }
        #expect(unauthorized == local)
    }

    @Test func keepsChallengeCookieButNotSessionCookie() async throws {
        let (api, stub) = StubServer.client { request in
            guard request.url!.path().hasSuffix("options") else { return .init(json: "{}") }
            return .init(json: "{}", headers: ["Set-Cookie": "challenge=abc; Path=/, auth_session=secret; Path=/"])
        }
        api.baseURL = production

        let _: [String: String] = try await api.post("auth/passkeys/authenticate/options")
        let _: [String: String] = try await api.post("auth/passkeys/authenticate/verify")

        let cookie = stub.requests[1].value(forHTTPHeaderField: "Cookie")
        #expect(cookie == "challenge=abc")
    }
}
