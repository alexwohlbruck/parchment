import Foundation
import Observation

/// The one confirmation banner every screen shares, drawn above the sheets by `BannerWindow`. A banner with an
/// action (Undo, View) stays a little longer, as the web's history toast does.
@Observable
final class BannerStore {
    static let shared = BannerStore()
    static let duration: Duration = .seconds(2.5)
    static let actionDuration: Duration = .seconds(4)

    struct Action {
        var title: String
        var run: () -> Void
    }

    struct Banner: Identifiable {
        let id = UUID()
        var text: String
        var systemImage: String
        var actions: [Action]
        var duration: Duration
    }

    private(set) var banner: Banner?

    func show(_ text: String, systemImage: String = "checkmark.circle.fill", actions: [Action] = []) {
        banner = Banner(text: text, systemImage: systemImage, actions: actions,
                        duration: actions.isEmpty ? Self.duration : Self.actionDuration)
        AccessibilityAnnouncer.announce(text)
    }

    func error(_ text: String) {
        show(text, systemImage: "exclamationmark.triangle.fill")
    }

    /// Records the change in the undo history and shows it with Undo; undoing confirms with `undone` and offers Redo
    /// when the change can be put again.
    func undoable(_ text: String, undone: String, extra: [Action] = [], undo: @escaping () async throws -> Void,
                  redo: (() async throws -> Void)? = nil) {
        HistoryStore.shared.record(HistoryStore.Entry(label: text, undoneLabel: undone, undo: undo, redo: redo), extra: extra)
    }

    /// Confirms an archive or unarchive already made, with Undo and Redo through `set`.
    func archived(_ archived: Bool, set: @escaping (Bool) async throws -> Void) {
        undoable(String(localized: archived ? "services.archive.archived" : "services.archive.unarchived"),
                 undone: String(localized: archived ? "services.archive.unarchived" : "services.archive.archived"),
                 undo: { try await set(!archived) }, redo: { try await set(archived) })
    }

    func dismiss(_ id: UUID? = nil) {
        if id == nil || banner?.id == id { banner = nil }
    }
}
