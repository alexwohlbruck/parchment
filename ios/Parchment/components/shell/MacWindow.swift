import SwiftUI
import UIKit

extension View {
    /// The Mac window's minimum size and, for the map's window, its unified toolbar (24g). Nothing elsewhere.
    func macWindow(minimum: CGSize, toolbar: Bool = false) -> some View {
        #if targetEnvironment(macCatalyst)
        background(MacWindowConfigurator(minimum: minimum, toolbar: toolbar).frame(width: 0, height: 0))
        #else
        self
        #endif
    }
}

#if targetEnvironment(macCatalyst)
/// SwiftUI on Catalyst has no modifier for either, so they're set on the window scene once the view has a window.
private struct MacWindowConfigurator: UIViewRepresentable {
    var minimum: CGSize
    var toolbar: Bool

    func makeUIView(context: Context) -> Probe { Probe(minimum: minimum, toolbar: toolbar) }
    func updateUIView(_ view: Probe, context: Context) {}

    final class Probe: UIView {
        private let minimum: CGSize
        private let wantsToolbar: Bool

        init(minimum: CGSize, toolbar: Bool) {
            self.minimum = minimum
            wantsToolbar = toolbar
            super.init(frame: .zero)
            isUserInteractionEnabled = false
        }

        required init?(coder: NSCoder) { nil }

        override func didMoveToWindow() {
            super.didMoveToWindow()
            guard let scene = window?.windowScene else { return }
            scene.sizeRestrictions?.minimumSize = minimum
            guard wantsToolbar, let titlebar = scene.titlebar, titlebar.toolbar == nil else { return }
            let toolbar = NSToolbar(identifier: "map")
            toolbar.delegate = MacToolbar.shared
            toolbar.displayMode = .iconOnly
            titlebar.toolbar = toolbar
            titlebar.toolbarStyle = .unified
            titlebar.titleVisibility = .hidden
        }
    }
}

/// The map window's toolbar, as Maps on Mac: the panel on the leading side; search, Directions, layers and your
/// location on the trailing side. Each runs its 24c shortcut, so the menus and the toolbar never disagree.
private final class MacToolbar: NSObject, NSToolbarDelegate {
    static let shared = MacToolbar()

    private static let items: [NSToolbarItem.Identifier: (Hotkey, String)] = [
        .init("panel"): (.toggleCard, "sidebar.leading"),
        .init("search"): (.search, "magnifyingglass"),
        .init("directions"): (.directions, "arrow.triangle.turn.up.right.diamond"),
        .init("layers"): (.layers, "square.3.layers.3d"),
        .init("locate"): (.locate, "location"),
    ]

    private static let order: [NSToolbarItem.Identifier] = [
        .init("panel"), .flexibleSpace, .init("search"), .init("directions"), .init("layers"), .init("locate"),
    ]

    func toolbarDefaultItemIdentifiers(_ toolbar: NSToolbar) -> [NSToolbarItem.Identifier] { Self.order }
    func toolbarAllowedItemIdentifiers(_ toolbar: NSToolbar) -> [NSToolbarItem.Identifier] { Self.order }

    func toolbar(_ toolbar: NSToolbar, itemForItemIdentifier id: NSToolbarItem.Identifier,
                 willBeInsertedIntoToolbar flag: Bool) -> NSToolbarItem? {
        guard let (hotkey, symbol) = Self.items[id] else { return nil }
        let item = NSToolbarItem(itemIdentifier: id)
        let title = String(localized: String.LocalizationValue(label(hotkey)))
        item.image = UIImage(systemName: symbol)
        item.label = title
        item.toolTip = "\(title) (\(hotkey.combo.glyphs))"
        item.isBordered = true
        item.target = self
        item.action = #selector(run(_:))
        item.autovalidates = false
        return item
    }

    @objc private func run(_ item: NSToolbarItem) {
        guard let hotkey = Self.items[item.itemIdentifier]?.0 else { return }
        HotkeyService.run(hotkey)
    }

    private func label(_ hotkey: Hotkey) -> String {
        hotkey == .toggleCard ? "navigation.toggle" : hotkey.labelKey
    }
}
#endif
