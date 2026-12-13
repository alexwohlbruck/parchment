import Foundation
import OSLog
import Observation
import ParchmentKit

/// An open account: its server, user, database and vault. `generation` says which opening it is, so an
/// answer that arrives after the account closed can tell it is stale.
nonisolated final class AccountSession: Sendable {
    let server: URL
    let userId: String
    let accountId: String
    let database: AccountDatabase
    let vault: LocalVault
    let generation: Int

    init(server: URL, userId: String, database: AccountDatabase, vault: LocalVault, generation: Int) {
        self.server = server
        self.userId = userId
        accountId = AccountId.of(server: server, userId: userId)
        self.database = database
        self.vault = vault
        self.generation = generation
    }

    var sealed: SealedValues { SealedValues(database: database, vault: vault) }

    func table(_ name: String, columns: [String] = []) -> RowTable {
        RowTable(database: database, name: name, columns: columns)
    }
}

/// Every store holding account data adopts this, and registers once at app start, so sign-out can't
/// forget one.
@MainActor protocol AccountScoped: AnyObject {
    /// Paint from this account's database.
    func open(_ account: AccountSession) async
    /// Drop everything in memory.
    func close()
}

/// Opens, closes and wipes accounts. `current` changes only here.
@Observable
final class AccountScope {
    static let shared = AccountScope()

    private(set) var current: AccountSession?
    /// Bumped by every close, so a request started under one account never lands in another.
    private(set) var generation = 0

    @ObservationIgnored private var members: [AccountScoped] = []
    @ObservationIgnored private let paths: StoragePaths
    @ObservationIgnored private let secure: SecureStore
    @ObservationIgnored private let random: RandomSource
    @ObservationIgnored private let log = Logger(subsystem: "app.parchment", category: "account")

    init(paths: StoragePaths = .standard, secure: SecureStore = KeychainSecureStore(), random: RandomSource = SystemRandom()) {
        self.paths = paths
        self.secure = secure
        self.random = random
    }

    /// In registration order, which is the order they open and close in.
    func register(_ member: AccountScoped) {
        guard !members.contains(where: { $0 === member }) else { return }
        members.append(member)
    }

    func isCurrent(_ session: AccountSession) -> Bool {
        current === session && session.generation == generation
    }

    /// Reuses the account's database when it exists, so an account that never signed out opens from disk.
    @discardableResult
    func open(server: URL, userId: String) async -> AccountSession? {
        if let current, current.server == server, current.userId == userId { return current }
        close()
        let opening = generation
        let accountId = AccountId.of(server: server, userId: userId)
        let session: AccountSession
        do {
            try FileManager.default.createDirectory(at: paths.accounts, withIntermediateDirectories: true)
            AppDatabase.protect(paths.accounts)
            let database = try AccountDatabase.open(at: paths.accountDatabase(accountId))
            try await database.writeMeta(accountId: accountId, server: server.absoluteString, userId: userId)
            let vault = LocalVault.open(accountId: accountId, secure: secure, random: random)
            session = AccountSession(server: server, userId: userId, database: database, vault: vault, generation: opening)
        } catch {
            log.error("account \(accountId, privacy: .public) won't open: \(error.localizedDescription, privacy: .public)")
            return nil
        }
        guard generation == opening, current == nil else { return current }
        current = session
        for member in members {
            await member.open(session)
            guard isCurrent(session) else { return nil }
        }
        return session
    }

    /// Makes every request in flight stale, ahead of closing.
    func invalidate() {
        generation += 1
    }

    /// Closes the open account without deleting anything: a server switch keeps it for later.
    func close() {
        generation += 1
        guard current != nil else { return }
        current = nil
        for member in members { member.close() }
    }

    /// Deletes everything the account keeps on this device: its vault key, its identity secrets and its
    /// database directory. Close it first.
    func wipe(server: URL, userId: String) {
        let accountId = AccountId.of(server: server, userId: userId)
        LocalVault.deleteKey(accountId: accountId, secure: secure)
        secure.set(nil, .seed, account: accountId)
        secure.set(nil, .wrapSecret, account: accountId)
        secure.set(nil, .mangrove, account: accountId)
        AppDatabase.delete(at: paths.accountDatabase(accountId))
        try? FileManager.default.removeItem(at: paths.accountDirectory(accountId))
    }
}
