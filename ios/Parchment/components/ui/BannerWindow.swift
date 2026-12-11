import SwiftUI
import UIKit

/// A pass-through window above the app's sheets, so a banner raised from any sheet shows over it.
@MainActor
enum BannerWindow {
    private static var window: UIWindow?
    private static var host: OverlayHost?
    /// Light status bar text, over imagery that ignores the colour scheme. The topmost full-screen window decides it.
    static var lightStatusBar = false {
        didSet { if lightStatusBar != oldValue { host?.setNeedsStatusBarAppearanceUpdate() } }
    }
    /// The banner's frame in the window, the only part that takes touches.
    fileprivate static var bannerFrame: CGRect = .null

    /// Moves the banners over `scene`, the frontmost window.
    static func follow(_ scene: UIWindowScene?) {
        guard let scene, let window, window.windowScene !== scene else { return }
        window.windowScene = scene
    }

    static func install() {
        guard window == nil,
              let scene = UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene }).first
        else { return }
        let window = PassThroughWindow(windowScene: scene)
        let host = OverlayHost(rootView: BannerOverlay())
        self.host = host
        host.view.backgroundColor = .clear
        window.rootViewController = host
        window.windowLevel = .alert + 1
        window.isHidden = false
        self.window = window
    }
}

private final class OverlayHost: UIHostingController<BannerOverlay> {
    override var preferredStatusBarStyle: UIStatusBarStyle {
        BannerWindow.lightStatusBar ? .lightContent : .default
    }
}

/// SwiftUI draws its buttons inside the hosting view, so touches are kept by where the banner is, not by which view.
private final class PassThroughWindow: UIWindow {
    override func hitTest(_ point: CGPoint, with event: UIEvent?) -> UIView? {
        guard BannerStore.shared.banner != nil, BannerWindow.bannerFrame.contains(point) else { return nil }
        return super.hitTest(point, with: event)
    }
}

private struct BannerOverlay: View {
    private let store = BannerStore.shared

    var body: some View {
        VStack {
            Spacer()
            if let banner = store.banner {
                HStack(spacing: 12) {
                    Label(banner.text, systemImage: banner.systemImage)
                        .font(.subheadline.weight(.medium))
                        .multilineTextAlignment(.leading)
                    ForEach(Array(banner.actions.enumerated()), id: \.offset) { _, action in
                        Button(action.title) {
                            store.dismiss(banner.id)
                            action.run()
                        }
                        .font(.subheadline.weight(.semibold))
                        .buttonStyle(.borderless)
                    }
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 10)
                .glassEffect(.regular, in: Capsule())
                .onTapGesture { store.dismiss(banner.id) }
                .onGeometryChange(for: CGRect.self) { $0.frame(in: .global) } action: { BannerWindow.bannerFrame = $0 }
                .padding(.horizontal, 16)
                .padding(.bottom, 24)
                .transition(.move(edge: .bottom).combined(with: .opacity))
                .id(banner.id)
                .task(id: banner.id) {
                    try? await Task.sleep(for: banner.duration)
                    if !Task.isCancelled { store.dismiss(banner.id) }
                }
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .animation(.smooth, value: store.banner?.id)
        .tint(Theme.primary)
    }
}
