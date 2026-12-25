import SwiftUI
import UIKit

extension View {
    /// The Mac window's minimum size and, for a map window, its toolbar (`MacMapToolbar`). Nothing elsewhere.
    func macWindow(minimum: CGSize, toolbarFor scope: WindowScope? = nil) -> some View {
        #if targetEnvironment(macCatalyst)
        background(MacWindowConfigurator(minimum: minimum, scope: scope).frame(width: 0, height: 0))
        #else
        self
        #endif
    }
}

#if targetEnvironment(macCatalyst)
/// SwiftUI on Catalyst has no modifier for either, so they're set on the window scene once the view has a window.
private struct MacWindowConfigurator: UIViewRepresentable {
    var minimum: CGSize
    var scope: WindowScope?

    func makeUIView(context: Context) -> Probe { Probe(minimum: minimum, scope: scope) }
    func updateUIView(_ view: Probe, context: Context) {}

    final class Probe: UIView {
        private let minimum: CGSize
        private let toolbar: MacMapToolbar?

        init(minimum: CGSize, scope: WindowScope?) {
            self.minimum = minimum
            toolbar = scope.map(MacMapToolbar.init)
            super.init(frame: .zero)
            isUserInteractionEnabled = false
            registerForTraitChanges([UITraitUserInterfaceStyle.self]) { (self: Probe, _) in self.appearanceChanged() }
        }

        required init?(coder: NSCoder) { nil }

        override func didMoveToWindow() {
            super.didMoveToWindow()
            guard let scene = window?.windowScene else { return }
            scene.sizeRestrictions?.minimumSize = minimum
            guard let toolbar, let titlebar = scene.titlebar else { return }
            toolbar.window = window
            titlebar.toolbar = toolbar.toolbar
            // Full height, as Maps: compact squeezes the toolbar's buttons around their glyphs.
            titlebar.toolbarStyle = .unified
            titlebar.titleVisibility = .hidden
            appearanceChanged()
        }

        private func appearanceChanged() {
            toolbar?.appearanceChanged(dark: traitCollection.userInterfaceStyle == .dark)
        }
    }
}

#endif
