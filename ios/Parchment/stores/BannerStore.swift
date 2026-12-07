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
    }

    func error(_ text: String) {
        show(text, systemImage: "exclamationmark.triangle.fill")
    }

    /// Shows the change with Undo; undoing runs `undo` and confirms with `undone`, or says it couldn't.
    func undoable(_ text: String, undone: String, extra: [Action] = [], undo: @escaping () async throws -> Void) {
        let undoAction = Action(title: String(localized: "general.undo")) { [weak self] in
            Task {
                do {
                    try await undo()
                    self?.show(undone)
                } catch {
                    self?.error(String(localized: "history.undoFailed"))
                }
            }
        }
        show(text, actions: extra + [undoAction])
    }

    func dismiss(_ id: UUID? = nil) {
        if id == nil || banner?.id == id { banner = nil }
    }
}
