import SwiftUI

/// A short message in a glass capsule at the bottom of the screen, as place copy confirmations use.
struct BannerMessage: Equatable, Identifiable {
    var id = UUID()
    var text: String
    var systemImage = "checkmark.circle.fill"
    /// Nil keeps it up until it's replaced or cleared.
    var duration: Duration? = .seconds(2.5)
}

private struct TransientBanner: ViewModifier {
    @Binding var message: BannerMessage?

    func body(content: Content) -> some View {
        content
            .overlay(alignment: .bottom) {
                if let message {
                    Label(message.text, systemImage: message.systemImage)
                        .font(.subheadline.weight(.medium))
                        .multilineTextAlignment(.leading)
                        .padding(.horizontal, 16)
                        .padding(.vertical, 10)
                        .glassEffect(.regular, in: Capsule())
                        .padding(.horizontal, 16)
                        .padding(.bottom, 24)
                        .transition(.move(edge: .bottom).combined(with: .opacity))
                        .id(message.id)
                }
            }
            .animation(.smooth, value: message)
            .task(id: message?.id) {
                if let message { AccessibilityAnnouncer.announce(message.text) }
                guard let duration = message?.duration else { return }
                try? await Task.sleep(for: duration)
                if !Task.isCancelled { message = nil }
            }
    }
}

extension View {
    func transientBanner(_ message: Binding<BannerMessage?>) -> some View {
        modifier(TransientBanner(message: message))
    }
}
