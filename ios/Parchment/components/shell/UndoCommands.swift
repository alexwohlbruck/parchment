import SwiftUI
import UIKit

/// The Edit menu's Undo and Redo, with ⌘Z and ⇧⌘Z, sent to the newest undo scope or the library's history. A text
/// field with focus keeps its own undo unless the scope asks for the keys.
struct UndoCommands: Commands {
    var body: some Commands {
        CommandGroup(replacing: .undoRedo) {
            Button("general.undo") { Self.send(undo: true) }
                .keyboardShortcut("z", modifiers: .command)
            Button("general.redo") { Self.send(undo: false) }
                .keyboardShortcut("z", modifiers: [.command, .shift])
        }
    }

    private static func send(undo: Bool) {
        let field = FirstResponder.current as? (UIResponder & UITextInput)
        let history = HistoryStore.shared
        let handled = undo ? history.undoKey(inTextField: field != nil) : history.redoKey(inTextField: field != nil)
        guard !handled, let manager = field?.undoManager else { return }
        if undo { manager.undo() } else { manager.redo() }
    }
}

/// The view holding keyboard focus, found by asking it to answer an action sent to no one in particular.
private enum FirstResponder {
    private static weak var found: UIResponder?

    static var current: UIResponder? {
        found = nil
        UIApplication.shared.sendAction(#selector(UIResponder.parchmentReportFirstResponder), to: nil, from: nil, for: nil)
        return found
    }

    fileprivate static func report(_ responder: UIResponder) { found = responder }
}

private extension UIResponder {
    @objc func parchmentReportFirstResponder() { FirstResponder.report(self) }
}
