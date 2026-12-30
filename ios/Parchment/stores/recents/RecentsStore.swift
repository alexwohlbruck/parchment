import Foundation
import Observation
import OSLog
import UIKit
import ParchmentKit

/// `recents.store.ts` and `recents-blob.service.ts`: the places opened and searches run, as two personal blobs that
/// sync across devices, with a vault-sealed copy in the account database for offline (`sealed` `blob:<type>`).
@Observable
final class RecentsStore: AccountScoped {
    static let shared = RecentsStore()
    static let saveDebounce: Duration = .milliseconds(1500)

    enum Blob: String, CaseIterable {
        case searches = "search-history"
        case places = "recent-places"

        var sealedKey: String { "blob:\(rawValue)" }
    }

    private(set) var searches = RecentsList<RecentSearchEntry>(identity: { $0.identity }, cap: RecentEntries.cap)
    private(set) var places = RecentsList<RecentPlaceEntry>(identity: { $0.identity }, cap: RecentEntries.cap)

    @ObservationIgnored private var account: AccountSession?
    @ObservationIgnored private var hydrated: Set<Blob> = []
    @ObservationIgnored private var hydrating: [Blob: Task<Void, Never>] = [:]
    @ObservationIgnored private var pending: Set<Blob> = []
    @ObservationIgnored private var flushTask: Task<Void, Never>?
    @ObservationIgnored private let identity: IdentityStore
    @ObservationIgnored private let scope: AccountScope
    @ObservationIgnored private let debounce: Duration
    @ObservationIgnored private let log = Logger(subsystem: "app.parchment", category: "recents")

    init(identity: IdentityStore = .shared, scope: AccountScope = .shared, debounce: Duration = RecentsStore.saveDebounce) {
        self.identity = identity
        self.scope = scope
        self.debounce = debounce
    }

    static let layerId = "recent-places"

    /// The map's faint markers (`selectRecentPlaceMarkers`): signed in, while the layer is on, minus the open place and
    /// anything saved.
    @MainActor
    func mapMarkers(layers: LayersStore = .shared, bookmarks: BookmarksStore = .shared, points: PrivatePointsStore = .shared,
                    selectedId: String?) -> [RecentPlaceEntry] {
        guard account != nil, layers.overrideVisibility(Self.layerId) ?? true else { return [] }
        let saved = bookmarks.bookmarks.map(\.externalIds)
            + points.points.values.joined().map { $0.point.externalIds.compactMapValues(\.stringValue) }
        return RecentEntries.markers(places.newestFirst, saved: saved, selectedId: selectedId)
    }

    // MARK: lifecycle

    /// Paints the sealed copy; the server's lists merge in at `hydrate`.
    func open(_ account: AccountSession) async {
        self.account = account
        let searches = await mirror(.searches, account).compactMap(RecentSearchEntry.init)
        let places = await mirror(.places, account).compactMap(RecentPlaceEntry.init)
        guard self.account === account else { return }
        self.searches.entries = searches
        self.places.entries = places
        watchIdentity(account)
    }

    /// A restore on this device unlocks the server's lists: merge them, then send what waited.
    private func watchIdentity(_ account: AccountSession) {
        withObservationTracking {
            _ = identity.keys
        } onChange: { [weak self] in
            Task { @MainActor in
                guard let self, self.account === account else { return }
                await self.hydrate()
                if !self.pending.isEmpty { await self.flush() }
                self.watchIdentity(account)
            }
        }
    }

    func close() {
        flushTask?.cancel()
        flushTask = nil
        for task in hydrating.values { task.cancel() }
        hydrating = [:]
        account = nil
        hydrated = []
        pending = []
        searches.entries = []
        places.entries = []
    }

    /// After an identity reset erased the server's lists: nothing here survives either.
    func forgetAll() {
        pending = []
        searches.entries = []
        places.entries = []
        for blob in Blob.allCases { saveMirror(blob) }
    }

    // MARK: loading

    /// Once per account per launch: the server's entries, then any recorded here first. Offline, locked or unreadable,
    /// the sealed copy stays and the next call tries again.
    func hydrate() async {
        await withTaskGroup(of: Void.self) { group in
            for blob in Blob.allCases { group.addTask { await self.hydrate(blob) } }
        }
    }

    private func hydrate(_ blob: Blob) async {
        guard let account, !hydrated.contains(blob) else { return }
        if let task = hydrating[blob] { return await task.value }
        let task = Task {
            guard identity.readableSeed != nil else { return }
            do {
                let value = try await identity.loadBlob(blob.rawValue)
                guard scope.isCurrent(account) else { return }
                let server = value?["entries"]?.arrayValue ?? []
                switch blob {
                case .searches: searches = searches.merged(server: server.compactMap(RecentSearchEntry.init))
                case .places: places = places.merged(server: server.compactMap(RecentPlaceEntry.init))
                }
                hydrated.insert(blob)
                saveMirror(blob)
            } catch {
                log.info("recents \(blob.rawValue, privacy: .public) not loaded: \(error.localizedDescription, privacy: .public)")
            }
        }
        hydrating[blob] = task
        await task.value
        hydrating[blob] = nil
    }

    // MARK: recording

    func record(search entry: RecentSearchEntry) {
        guard account != nil else { return }
        searches = searches.recording(entry)
        changed(.searches)
    }

    func record(place entry: RecentPlaceEntry) {
        guard account != nil else { return }
        places = places.recording(entry)
        changed(.places)
    }

    /// `recordSearch`: the trimmed query; an empty one isn't kept.
    func recordSearch(_ query: String) {
        let trimmed = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        record(search: RecentSearchEntry(["query": .string(trimmed), "kind": .string("text"), "at": Self.now]))
    }

    /// `recordCategorySearch`: re-selecting it re-runs the category, not a text search for its name.
    func recordCategorySearch(id: String, name: String, iconName: String?, iconPack: String?, iconCategory: String?) {
        let id = id.trimmingCharacters(in: .whitespaces), name = name.trimmingCharacters(in: .whitespaces)
        guard !id.isEmpty, !name.isEmpty else { return }
        var row: [String: JSONValue] = ["query": .string(name), "kind": .string("category"), "categoryId": .string(id), "at": Self.now]
        if let iconName { row["iconName"] = .string(iconName) }
        if let iconPack { row["iconPack"] = .string(iconPack) }
        if let iconCategory { row["iconCategory"] = .string(iconCategory) }
        record(search: RecentSearchEntry(row))
    }

    /// `recordBrandSearch`, called again once the brand's logo is known.
    func recordBrandSearch(key: String, name: String, logoUrl: String? = nil) {
        let key = key.trimmingCharacters(in: .whitespaces), name = name.trimmingCharacters(in: .whitespaces)
        guard !key.isEmpty, !name.isEmpty else { return }
        var row: [String: JSONValue] = ["query": .string(name), "kind": .string("brand"), "brandKey": .string(key),
                                        "brandName": .string(name), "iconName": .string("Store"), "at": Self.now]
        if let logoUrl { row["brandLogoUrl"] = .string(logoUrl) }
        record(search: RecentSearchEntry(row))
    }

    /// An Ask conversation's first question, reopening that conversation (19d).
    func recordAskSearch(_ question: String, threadId: String) {
        let query = question.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !query.isEmpty else { return }
        record(search: RecentSearchEntry(["query": .string(query), "kind": .string("ask"), "threadId": .string(threadId),
                                          "iconName": .string("MessageCircleQuestion"), "at": Self.now]))
    }

    /// Forgets Ask questions: one conversation's, or every one.
    func forgetAskSearches(threadId: String? = nil) {
        let before = searches.entries.count
        searches = searches.retaining { $0.kind != .ask || (threadId != nil && $0.row["threadId"]?.stringValue != threadId) }
        if searches.entries.count != before { changed(.searches) }
    }

    func recordPlace(_ place: Place) {
        guard let entry = RecentEntries.placeEntry(place, untitled: String(localized: "recents.untitledPlace")) else { return }
        record(place: entry)
    }

    /// Drops the entry, from whichever kind holds it.
    func forget(_ identity: String) {
        if searches.entries.contains(where: { $0.identity == identity }) {
            searches = searches.retaining { $0.identity != identity }
            changed(.searches)
        }
        if places.entries.contains(where: { $0.identity == identity }) {
            places = places.retaining { $0.identity != identity }
            changed(.places)
        }
    }

    /// Clears both lists, on the server too, as the sidebar's Clear recents does.
    func clearAll() {
        if !searches.entries.isEmpty {
            searches = searches.retaining { _ in false }
            changed(.searches)
        }
        if !places.entries.isEmpty {
            places = places.retaining { _ in false }
            changed(.places)
        }
    }

    // MARK: saving

    private func changed(_ blob: Blob) {
        saveMirror(blob)
        pending.insert(blob)
        flushTask?.cancel()
        flushTask = Task { [debounce] in
            try? await Task.sleep(for: debounce)
            guard !Task.isCancelled else { return }
            Task { await self.flush() }
        }
    }

    /// Saves each changed list whole. A list not yet merged with the server's loads first, so a device that's offline
    /// or locked never overwrites what other devices saved. A failed save waits for the next change or the background.
    func flush() async {
        guard let account else { return }
        for blob in pending {
            if !hydrated.contains(blob) { await hydrate(blob) }
            guard hydrated.contains(blob), scope.isCurrent(account) else { continue }
            do {
                try await identity.saveBlob(blob.rawValue, plaintext: plaintext(blob))
                pending.remove(blob)
            } catch {
                log.info("recents \(blob.rawValue, privacy: .public) save failed, will retry: \(error.localizedDescription, privacy: .public)")
            }
        }
    }

    /// Leaving the foreground finishes any save still waiting.
    func flushInBackground() {
        guard !pending.isEmpty else { return }
        flushTask?.cancel()
        var taskId = UIBackgroundTaskIdentifier.invalid
        taskId = UIApplication.shared.beginBackgroundTask { UIApplication.shared.endBackgroundTask(taskId) }
        Task {
            await flush()
            UIApplication.shared.endBackgroundTask(taskId)
        }
    }

    private func plaintext(_ blob: Blob) -> String {
        let entries: [JSONValue] = switch blob {
        case .searches: searches.entries.map { .object($0.row) }
        case .places: places.entries.map { .object($0.row) }
        }
        return JSONText.object([("version", .number(1)), ("entries", .array(entries))])
    }

    private func saveMirror(_ blob: Blob) {
        guard let account else { return }
        let text = plaintext(blob)
        Task { [log] in
            do { try await account.sealed.save(blob.sealedKey, Data(text.utf8)) } catch {
                log.error("recents mirror write failed: \(error.localizedDescription, privacy: .public)")
            }
        }
    }

    private func mirror(_ blob: Blob, _ account: AccountSession) async -> [JSONValue] {
        guard let data = try? await account.sealed.load(blob.sealedKey), let json = try? JSONValue(data: data) else { return [] }
        return json["entries"]?.arrayValue ?? []
    }

    private static var now: JSONValue { .number((Date.now.timeIntervalSince1970 * 1000).rounded()) }
}
