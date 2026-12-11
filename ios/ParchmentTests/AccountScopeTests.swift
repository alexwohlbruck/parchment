import Foundation
@testable import Parchment
@testable import ParchmentKit
import SwiftUI
import Testing

@MainActor
struct AccountScopeTests {
    final class Member: AccountScoped {
        var opened: [String] = []
        var closed = 0
        func open(_ account: AccountSession) async { opened.append(account.userId) }
        func close() { closed += 1 }
    }

    private let server = URL(string: "http://localhost:5000")!
    private let other = URL(string: "https://api.parchment.app")!
    private let paths = temporaryPaths()
    private let secure = MemorySecureStore()

    private func scope() -> AccountScope {
        AccountScope(paths: paths, secure: secure)
    }

    @Test func opensTheAccountDatabaseWithItsMeta() async throws {
        let scope = scope()
        let member = Member()
        scope.register(member)
        let account = try #require(await scope.open(server: server, userId: "u1"))
        #expect(member.opened == ["u1"])
        #expect(FileManager.default.fileExists(atPath: paths.accountDatabase(account.accountId).path))
        #expect(try await account.database.meta("user_id") == "u1")
        #expect(try await account.database.meta("server") == "http://localhost:5000")
        #expect(secure.data(.vault, account: account.accountId)?.count == 32)
        #expect(await scope.open(server: server, userId: "u1") === account)
    }

    @Test func aServerSwitchKeepsBothDatabases() async throws {
        let scope = scope()
        let first = try #require(await scope.open(server: server, userId: "u1"))
        try await first.database.setSetting("last-saved-collection-id", "c1")
        let second = try #require(await scope.open(server: other, userId: "u1"))
        #expect(!scope.isCurrent(first))
        #expect(scope.isCurrent(second))

        let reopened = try #require(await scope.open(server: server, userId: "u1"))
        #expect(try await reopened.database.setting("last-saved-collection-id") == "c1")
    }

    @Test func closeBumpsTheGenerationAndClosesMembers() async throws {
        let scope = scope()
        let member = Member()
        scope.register(member)
        let account = try #require(await scope.open(server: server, userId: "u1"))
        scope.close()
        #expect(member.closed == 1)
        #expect(scope.current == nil)
        #expect(!scope.isCurrent(account))
    }

    @Test func signOutWipesTheAccountAndKeepsTheDevice() async throws {
        let scope = scope()
        let defaults = ephemeralDefaults()
        let storage = MemorySessionStorage()
        storage.tokens[server] = "token"
        let (api, _) = StubServer.client { _ in .init(status: 204) }
        let realtime = RealtimeService(mintTicket: { _ in "t" }, isOffline: { true })
        let account = try #require(await scope.open(server: server, userId: "u1"))
        secure.set(Data([1]), .seed, account: account.accountId)
        secure.set(Data([2]), .wrapSecret, account: account.accountId)
        for key in UserCacheService.sessionCacheKeys { defaults.set("x", forKey: "\(key):\(server.absoluteString)") }
        defaults.set("{}", forKey: "parchment-layer-visibility")
        let device = ServerDocumentCache(paths: paths)
        await device.write(["kept"], server: server, key: "layers:defaults")

        let cache = UserCacheService(api: api, storage: storage, scope: scope, realtime: realtime, defaults: defaults)
        await cache.signOut(server: server, userId: "u1")

        #expect(!FileManager.default.fileExists(atPath: paths.accountDirectory(account.accountId).path))
        #expect(secure.isEmpty)
        #expect(storage.tokens.isEmpty)
        #expect(UserCacheService.sessionCacheKeys.allSatisfy { defaults.object(forKey: "\($0):\(server.absoluteString)") == nil })
        #expect(defaults.string(forKey: "parchment-layer-visibility") == "{}")
        #expect(await device.read([String].self, server: server, key: "layers:defaults", maxAge: nil)?.value == ["kept"])

        let next = try #require(await scope.open(server: server, userId: "u2"))
        #expect(try await next.database.setting("last-saved-collection-id") == nil)
    }

    @Test func aFetchThatResolvesAfterCloseDoesntTouchTheStore() async throws {
        let scope = scope()
        let gate = DispatchSemaphore(value: 0)
        let (api, _) = StubServer.client { request in
            if request.url!.path.hasSuffix("default-state") { gate.wait() }
            return switch request.url!.path {
            case let path where path.hasSuffix("defaults"): .init(json: #"{"layers":[],"groups":[]}"#)
            case let path where path.hasSuffix("default-state"): .init(json: "[]")
            default: .init(json: "[]")
            }
        }
        let layers = LayersStore(service: LayersService(api: api, documents: ServerDocumentCache(paths: paths)), scope: scope,
                                 defaults: ephemeralDefaults())
        scope.register(layers)
        let account = try #require(await scope.open(server: server, userId: "u1"))
        let load = Task { await layers.load(server: server, account: account) }
        try await Task.sleep(for: .milliseconds(200))
        scope.close()
        gate.signal()
        await load.value
        #expect(layers.sources == nil)
    }
}

@MainActor
struct ForegroundSignalTests {
    @Test func firesOnlyOnReturningFromTheBackground() {
        let (api, _) = StubServer.client { _ in .init(status: 204) }
        let scope = AccountScope(paths: temporaryPaths(), secure: MemorySecureStore())
        let realtime = RealtimeService(mintTicket: { _ in "t" }, isOffline: { true })
        let auth = AuthStore(server: URL(string: "http://localhost:5000")!, storage: MemorySessionStorage(), api: api,
                             defaults: ephemeralDefaults(), scope: scope, realtime: realtime)
        let bootstrap = AuthBootstrap(auth: auth, scope: scope, realtime: realtime, connectivity: ConnectivityService())
        var fired = 0
        bootstrap.onForeground { fired += 1 }

        bootstrap.scenePhaseChanged(to: .active)
        bootstrap.scenePhaseChanged(to: .inactive)
        bootstrap.scenePhaseChanged(to: .active)
        #expect(fired == 0)

        for phase in [ScenePhase.inactive, .background, .inactive, .active] { bootstrap.scenePhaseChanged(to: phase) }
        #expect(fired == 1)
    }
}
