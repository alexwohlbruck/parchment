import SwiftUI

extension View {
    /// A light band sweeping across a loading placeholder, still for Reduce Motion.
    func shimmering() -> some View {
        modifier(Shimmer())
    }
}

extension Text {
    /// Filler for a redacted loading placeholder, about `words` words wide.
    static func skeleton(words: Int) -> Text {
        Text(verbatim: Array(repeating: "000000", count: words).joined(separator: " "))
    }
}

private struct Shimmer: ViewModifier {
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var phase: CGFloat = -1

    func body(content: Content) -> some View {
        content
            .overlay {
                if !reduceMotion {
                    GeometryReader { proxy in
                        LinearGradient(colors: [.clear, .white.opacity(0.25), .clear], startPoint: .leading, endPoint: .trailing)
                            .frame(width: proxy.size.width)
                            .offset(x: proxy.size.width * phase)
                    }
                    .clipped()
                    .onAppear {
                        withAnimation(.linear(duration: 1).repeatForever(autoreverses: false)) { phase = 1 }
                    }
                }
            }
    }
}
