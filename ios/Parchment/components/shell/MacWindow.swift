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
            // No toolbar of our own: Catalyst hosts the sidebar's toggle and search in the window's toolbar, as Maps.
            guard wantsToolbar, let titlebar = scene.titlebar else { return }
            // Compact, as Maps: a tall unified toolbar's strip swallows clicks on the page pane's header.
            titlebar.toolbarStyle = .unifiedCompact
            titlebar.titleVisibility = .hidden
        }
    }
}

#endif
