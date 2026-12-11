import CoreSpotlight
import SwiftUI
import UIKit

/// A map window: its own stores, registered with the window it shows in, and its page and camera kept with it.
struct WindowRoot: View {
    @State private var holder = Holder()
    @SceneStorage("camera") private var camera = ""
    @SceneStorage("cardPath") private var path = ""
    private let registry = WindowRegistry.shared

    var body: some View {
        let scope = holder.scope(camera: camera)
        AppView()
            .modifier(PageHandoff())
            .windowScope(scope)
            .background(WindowProbe { registry.attach(scope, to: $0) }.frame(width: 0, height: 0))
            .onDisappear { registry.detach(scope) }
            .onChange(of: registry.scopes.last === scope) { _, frontmost in
                if frontmost { BannerWindow.follow(scope.scene) }
            }
            .onAppear {
                scope.map.onCameraRest = { camera = WindowCamera.encode($0) }
                restore(scope)
                #if DEBUG
                if !LaunchOptions.consumed("windows") { LaunchOptions.windows.forEach { WindowOpener.open(RouteParser.route(from: $0)) } }
                #endif
            }
            .onChange(of: WindowRestore.path(for: scope.router.route)) { _, next in
                if holder.restored { path = next ?? "" }
            }
            .onContinueUserActivity(WindowActivity.type) { activity in
                registry.activate(scope)
                if let opened = WindowActivity.path(activity) { scope.router.open(opened) }
            }
            .onOpenURL { url in
                registry.activate(scope)
                PlatformLinks.open(url)
            }
            .onContinueUserActivity(NSUserActivityTypeBrowsingWeb) { activity in
                registry.activate(scope)
                if let url = activity.webpageURL { PlatformLinks.open(url) }
            }
            .onContinueUserActivity(CSSearchableItemActionType) { activity in
                if let opened = SpotlightIndex.path(activity) { scope.router.open(opened) }
            }
            .handlesExternalEvents(preferring: ["*"], allowing: ["*"])
    }

    /// A launch that opens a link, a debug route or an item for this window keeps that page.
    private func restore(_ scope: WindowScope) {
        defer { holder.restored = true }
        guard !holder.restored, WindowActivity.restoresPages, !path.isEmpty, scope.router.route == .map else { return }
        scope.router.open(path)
    }

    /// Made on the first render rather than with the view, so a rebuilt `WindowRoot` never makes a scope it drops.
    @MainActor
    private final class Holder {
        private var made: WindowScope?
        var restored = false

        func scope(camera: String) -> WindowScope {
            if let made { return made }
            let scope = WindowRegistry.shared.makeScope()
            scope.map.windowCamera = WindowCamera.decode(camera)
            made = scope
            return scope
        }
    }
}

/// Hands back the `UIWindow` a view lands in.
private struct WindowProbe: UIViewRepresentable {
    var onWindow: (UIWindow) -> Void

    func makeUIView(context: Context) -> Probe {
        let probe = Probe()
        probe.onWindow = onWindow
        return probe
    }

    func updateUIView(_ view: Probe, context: Context) {}

    final class Probe: UIView {
        var onWindow: ((UIWindow) -> Void)?

        override func didMoveToWindow() {
            super.didMoveToWindow()
            if let window { onWindow?(window) }
        }
    }
}
