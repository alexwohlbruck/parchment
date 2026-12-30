import Foundation
import ParchmentKit
import Observation
import OSLog

/// `ask-history.service.ts`: saved conversations, end-to-end encrypted on the account as the `ask-threads` personal
/// blob, the same list as recent searches keep (`{ version, entries }`, oldest first).
@Observable
final class AskHistoryStore: AccountScoped {
    static let shared = AskHistoryStore()
    static let blobType = "ask-threads"

    private(set) var list = RecentsList<AskThread>(identity: { $0.id }, cap: AskThreads.maxEntries)
    private(set) var hasLoaded = false

    @ObservationIgnored private let identity: IdentityStore
    @ObservationIgnored private let recents: RecentsStore
    @ObservationIgnored private var hydrated = false
    @ObservationIgnored private let log = Logger(subsystem: "app.parchment", category: "ask-history")

    init(identity: IdentityStore = .shared, recents: RecentsStore = .shared) {
        self.identity = identity
        self.recents = recents
    }

    /// Newest first, as Home lists them.
    var threads: [AskThread] { list.newestFirst }

    func thread(_ id: String) -> AskThread? { list.entries.first { $0.id == id } }

    func open(_ account: AccountSession) async {}

    func close() {
        list.entries = []
        hydrated = false
        hasLoaded = false
    }

    /// Home and Settings → Ask: the account's list merged with anything saved here first, expired threads dropped.
    func load() async {
        defer { hasLoaded = true }
        guard !hydrated, identity.readableSeed != nil else { return expire() }
        do {
            let value = try await identity.loadBlob(Self.blobType)
            list = list.merged(server: (value?["entries"]?.arrayValue ?? []).compactMap(AskThread.init))
            hydrated = true
        } catch {
            log.info("ask threads not loaded: \(error.localizedDescription, privacy: .public)")
        }
        expire()
    }

    /// Saves the open conversation after an answer, when history is on.
    func record(threadId: String?, createdAt: Date, exchanges: [AskExchange]) {
        guard let threadId, AskPreferences.current.saveHistory,
              let thread = AskThreads.savedThread(id: threadId, createdAt: createdAt, exchanges: exchanges, now: .now)
        else { return }
        list = list.recording(thread)
        if thread.exchanges.count == 1 { recents.recordAskSearch(thread.title, threadId: thread.id) }
        expire()
        save()
    }

    func remove(_ id: String) {
        list = list.retaining { $0.id != id }
        recents.forgetAskSearches(threadId: id)
        save()
    }

    func clear() async {
        list.entries = []
        recents.forgetAskSearches()
        do { try await identity.deleteBlob(Self.blobType) } catch {
            log.info("ask threads not cleared: \(error.localizedDescription, privacy: .public)")
        }
    }

    private func expire() {
        let keepDays = AskPreferences.current.keepDays
        let before = list.entries.count
        list = list.retaining { !AskThreads.isExpired($0, keepDays: keepDays, now: .now) }
        if list.entries.count != before { save() }
    }

    /// A list never merged with the account's isn't saved, so a locked device doesn't overwrite other devices' threads.
    private func save() {
        guard hydrated else { return }
        let text = JSONText.object([("version", .number(1)), ("entries", .array(list.entries.map { .object($0.row) }))])
        Task { [identity, log] in
            do { try await identity.saveBlob(Self.blobType, plaintext: text) } catch {
                log.info("ask threads save failed: \(error.localizedDescription, privacy: .public)")
            }
        }
    }
}
