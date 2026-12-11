import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

struct AuthStoreTests {
    let production = URL(string: "https://api.parchment.app")!
    let local = URL(string: "http://localhost:5000")!
    let user = #"{"id":"1","email":"magellan@parchment.app","firstName":"Ferdinand","lastName":"Magellan","alias":null,"picture":null}"#

    private func store(storage: MemorySessionStorage, server: URL, reply: @escaping (URLRequest) -> StubServer.Reply) -> (AuthStore, ApiClient) {
        let (api, _) = StubServer.client(answering: reply)
        api.baseURL = server
        let scope = AccountScope(paths: temporaryPaths(), secure: MemorySecureStore())
        let realtime = RealtimeService(mintTicket: { _ in "t" }, isOffline: { true })
        return (AuthStore(server: server, storage: storage, api: api, defaults: ephemeralDefaults(), scope: scope, realtime: realtime), api)
    }

    @Test func keepsASeparateSessionPerServer() async throws {
        let storage = MemorySessionStorage()
        let (auth, api) = store(storage: storage, server: production) { [user] _ in
            .init(json: #"{"token":"prod-token","user":\#(user)}"#)
        }

        try await auth.signIn(email: "magellan@parchment.app", code: "12345678")
        #expect(auth.isSignedIn)
        #expect(auth.me?.name == "Ferdinand Magellan")
        #expect(storage.tokens == [production: "prod-token"])

        api.baseURL = local
        auth.restore(for: local)
        #expect(!auth.isSignedIn)
        #expect(api.sessionToken(for: local) == nil)

        api.baseURL = production
        auth.restore(for: production)
        #expect(auth.isSignedIn)
        #expect(auth.me?.email == "magellan@parchment.app")
    }

    @Test func unauthorizedResponseSignsOut() async {
        let storage = MemorySessionStorage()
        storage.tokens[production] = "expired"
        let (auth, _) = store(storage: storage, server: production) { _ in .init(status: 401) }
        #expect(auth.isSignedIn)

        await auth.refresh()
        #expect(!auth.isSignedIn)
        #expect(storage.tokens.isEmpty)
    }

    @Test func unauthorizedFromAnotherServerKeepsSession() {
        let storage = MemorySessionStorage()
        storage.tokens[production] = "token"
        let (auth, api) = store(storage: storage, server: production) { _ in .init() }

        api.onUnauthorized?(local)
        #expect(auth.isSignedIn)
    }

    @Test func signedOutVerdictEndsSession() async {
        let storage = MemorySessionStorage()
        storage.tokens[production] = "token"
        let (auth, _) = store(storage: storage, server: production) { _ in .init(status: 204) }

        await auth.refresh()
        #expect(!auth.isSignedIn)
        #expect(storage.tokens.isEmpty)
    }

    @Test func unreachableServerKeepsSession() async {
        let storage = MemorySessionStorage()
        storage.tokens[production] = "token"
        let (auth, _) = store(storage: storage, server: production) { _ in .init(status: 503) }

        await auth.refresh()
        #expect(auth.isSignedIn)
    }

    @Test func signOutClearsStoredSessionEvenWhenTheServerFails() async {
        let storage = MemorySessionStorage()
        storage.tokens[production] = "token"
        let (auth, _) = store(storage: storage, server: production) { _ in .init(status: 500) }

        await auth.signOut()
        #expect(!auth.isSignedIn)
        #expect(storage.tokens.isEmpty)
    }
}
