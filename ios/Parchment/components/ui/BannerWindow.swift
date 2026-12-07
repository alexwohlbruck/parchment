import SwiftUI
import UIKit

/// A pass-through window above the app's sheets, so a banner raised from any sheet shows over it.
@MainActor
enum BannerWindow {
    private static var window: UIWindow?

    static func install() {
        guard window == nil,
              let scene = UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene }).first
        else { return }
        let window = PassThroughWindow(windowScene: scene)
        let host = UIHostingController(rootView: BannerOverlay())
        host.view.backgroundColor = .clear
        window.rootViewController = host
        window.windowLevel = .alert + 1
        window.isHidden = false
        self.window = window
    }
}

private final class PassThroughWindow: UIWindow {
    override func hitTest(_ point: CGPoint, with event: UIEvent?) -> UIView? {
        guard let hit = super.hitTest(point, with: event) else { return nil }
        return hit === rootViewController?.view ? nil : hit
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
