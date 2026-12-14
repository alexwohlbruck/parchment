import Foundation
@testable import Parchment
import Testing

/// `docs/native/design/buttons.md`: screens use the shared button components, never a stock style of their own.
struct ButtonRulesTests {
    private static let app = URL(fileURLWithPath: #filePath)
        .deletingLastPathComponent().deletingLastPathComponent()
        .appending(path: "Parchment")

    /// The Mac pane header keeps Maps.app's bordered circles.
    private static let allowed: Set<String> = ["components/ui/ActionButton.swift", "components/shell/PageBar.swift"]
    private static let barItems = "components/ui/BarItem.swift"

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

    /// HIG, Designing for iPhone Duo: "Reserve the top of the vertical axis for primary navigation controls, like Back or
    /// Close, followed by prominent actions, like Done."
    @Test func verticalBarsPutCloseFirstThenTheConfirmingAction() {
        #expect(BarSlot.close(vertical: true) == .cancellation)
        #expect(BarSlot.confirm(vertical: true) == .pinnedTrailing)
    }

    /// A horizontal bar keeps Close at its trailing end, the confirming action just before it.
    @Test func horizontalBarsKeepCloseAtTheTrailingEnd() {
        #expect(BarSlot.close(vertical: false) == .pinnedTrailing)
        #expect(BarSlot.confirm(vertical: false) == .confirmation)
        #expect(BarSlot.close(vertical: false, pinned: false) == .trailing)
        #expect(BarSlot.confirm(vertical: true, pinned: false) == .confirmation)
    }

    /// Close, confirming actions and Cancel go through CloseItem, ConfirmItem and CancelItem, which place them for both
    /// bar axes; the pinned placement holds only one item, so nothing else may claim it.
    @Test func navigationAndConfirmPlacementsOnlyInBarItems() throws {
        let placement = /(ToolbarItem|ToolbarItemGroup)\(placement: \.(confirmationAction|cancellationAction|topBarPinnedTrailing)\)|\.topBarPinnedTrailing/
        let offenders = try Self.sources().filter { $0.path != Self.barItems && $0.text.contains(placement) }.map(\.path)
        #expect(offenders.isEmpty, "Use CloseItem, ConfirmItem or CancelItem: \(offenders)")
    }

    @Test func barCloseIsAlwaysCloseItem() throws {
        let close = /(ToolbarItem|BarItem)\(placement: [^)]*\)\s*\{\s*Button\(role: \.close\)/
        let offenders = try Self.sources().filter { $0.text.contains(close) }.map(\.path)
        #expect(offenders.isEmpty, "Use CloseItem: \(offenders)")
    }

    /// Catalyst draws a stock-styled menu as a native button sized to its glyph, so a row's ⋯ is clickable only on its
    /// dots; `MoreMenu` keeps the whole target.
    @Test func ellipsisMenusAreMoreMenu() throws {
        let offenders = try Self.sources()
            .filter { $0.path != "components/ui/ActionButton.swift" && $0.text.contains("Image(systemName: \"ellipsis\")") }
            .map(\.path)
        #expect(offenders.isEmpty, "Use MoreMenu: \(offenders)")
    }

    /// Text-only bar items stay in a horizontal bar on iPhone Duo; every item gives a symbol and a title.
    @Test func noTextOnlyEditButton() throws {
        let offenders = try Self.sources().filter { $0.text.contains("EditButton()") }.map(\.path)
        #expect(offenders.isEmpty, "Use EditItem: \(offenders)")
    }
}
