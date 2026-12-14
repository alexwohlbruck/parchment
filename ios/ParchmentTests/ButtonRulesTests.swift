import Foundation
import Testing

/// `docs/native/design/buttons.md`: screens use the shared button components, never a stock style of their own.
struct ButtonRulesTests {
    private static let app = URL(fileURLWithPath: #filePath)
        .deletingLastPathComponent().deletingLastPathComponent()
        .appending(path: "Parchment")

    /// The Mac pane header keeps Maps.app's bordered circles.
    private static let allowed: Set<String> = ["components/ui/ActionButton.swift", "components/shell/PageBar.swift"]

    private static func sources() throws -> [(path: String, text: String)] {
        let files = FileManager.default.enumerator(at: app, includingPropertiesForKeys: nil)?
            .compactMap { $0 as? URL }.filter { $0.pathExtension == "swift" } ?? []
        return try files.map { url in
            (String(url.path.dropFirst(app.path.count + 1)), try String(contentsOf: url, encoding: .utf8))
        }
    }

    @Test func stockActionStylesOnlyInSharedComponents() throws {
        let style = /\.buttonStyle\(\.(bordered|borderedProminent|glass|glassProminent)\)/
        let offenders = try Self.sources().filter { !Self.allowed.contains($0.path) && $0.text.contains(style) }.map(\.path)
        #expect(offenders.isEmpty, "Use actionButton, chipButton or glassCircleButton: \(offenders)")
    }

    @Test func closeNeverTakesTheConfirmationPlacement() throws {
        let confirmClose = /\.confirmationAction\)\s*\{\s*Button\(role: \.close\)/
        let offenders = try Self.sources().filter { $0.text.contains(confirmClose) }.map(\.path)
        #expect(offenders.isEmpty, "Use CloseItem: \(offenders)")
    }
}
