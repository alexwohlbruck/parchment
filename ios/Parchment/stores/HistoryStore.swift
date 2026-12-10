import Foundation
import Observation
import ParchmentKit

/// Port of `history.store.ts`: app-wide undo and redo for changes to the user's library. Views that edit something in
/// place claim a scope, and the undo keys go to the newest one until it's released.
@Observable
final class HistoryStore: AccountScoped {
    static let shared = HistoryStore()
    static let limit = 50

    /// A change that can be taken back. Both sides may reach the server.
    struct Entry {
        /// What happened: "Removed Blue Bottle from Coffee".
        var label: String
        /// What taking it back does: "Put Blue Bottle back in Coffee".
        var undoneLabel: String?
        var undo: () async throws -> Void
        /// Nil for a change that can be taken back but not put again; undoing it offers no Redo.
        var redo: (() async throws -> Void)?
    }

    /// A view with an undo stack of its own.
    struct Scope {
        var undo: () -> Void
        var redo: () -> Void
        /// Whether the keys reach the scope while a text field has focus.
        var allowInInput = false
    }

    private(set) var canUndo = false
    private(set) var canRedo = false

    @ObservationIgnored private var past: [Entry] = [] { didSet { canUndo = !past.isEmpty } }
    @ObservationIgnored private var future: [Entry] = [] { didSet { canRedo = !future.isEmpty } }
    @ObservationIgnored private var scopes: [(id: UUID, scope: Scope)] = []
    @ObservationIgnored private var replaying = false
    @ObservationIgnored private let banners: BannerStore

    init(banners: BannerStore = .shared) {
        self.banners = banners
    }

    /// Remembers a change and offers Undo, beside the change's own action if any. A quiet change shows nothing.
    func record(_ entry: Entry, extra: [BannerStore.Action] = [], quiet: Bool = false) {
        guard !replaying else { return }
        past = Array((past + [entry]).suffix(Self.limit))
        future = []
        if !quiet { banners.show(entry.label, actions: extra + [undoAction]) }
    }

    func undo() async {
        await step(redoing: false)
    }

    func redo() async {
        await step(redoing: true)
    }

    /// Routes the keys to `scope` until the returned closure runs.
    func claim(_ scope: Scope) -> () -> Void {
        let id = UUID()
        scopes.append((id, scope))
        return { [weak self] in self?.scopes.removeAll { $0.id == id } }
    }

    /// What the undo key does now: the newest scope, else the library. False hands the key back to a focused field.
    func undoKey(inTextField: Bool = false) -> Bool {
        key(inTextField: inTextField, scope: { $0.undo() }, library: { Task { await self.undo() } })
    }

    func redoKey(inTextField: Bool = false) -> Bool {
        key(inTextField: inTextField, scope: { $0.redo() }, library: { Task { await self.redo() } })
    }

    func clear() {
        past = []
        future = []
    }

    func open(_ account: AccountSession) async {}

    func close() { clear() }

    /// Returns false when the key belongs to the focused text field.
    private func key(inTextField: Bool, scope run: (Scope) -> Void, library: () -> Void) -> Bool {
        let scope = scopes.last?.scope
        if inTextField, scope?.allowInInput != true { return false }
        if let scope { run(scope) } else { library() }
        return true
    }

    private var undoAction: BannerStore.Action {
        BannerStore.Action(title: String(localized: "general.undo")) { [weak self] in Task { await self?.undo() } }
    }

    private var redoAction: BannerStore.Action {
        BannerStore.Action(title: String(localized: "general.redo")) { [weak self] in Task { await self?.redo() } }
    }

    private func step(redoing: Bool) async {
        guard !replaying, let entry = redoing ? future.popLast() : past.popLast() else { return }
        replaying = true
        defer { replaying = false }
        do {
            if redoing {
                try await entry.redo?()
                past.append(entry)
                banners.show(entry.label, actions: [undoAction])
            } else {
                try await entry.undo()
                if entry.redo != nil { future.append(entry) }
                banners.show(entry.undoneLabel ?? String(localized: "history.undone"), actions: entry.redo == nil ? [] : [redoAction])
            }
        } catch {
            banners.error(t(redoing ? "history.redoFailed" : "history.undoFailed"))
        }
    }
}
