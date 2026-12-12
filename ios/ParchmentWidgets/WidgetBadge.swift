import ParchmentKit
import SwiftUI
import WidgetKit

/// A symbol in a filled circle in full colour; the bare symbol, accented, otherwise.
struct WidgetBadge: View {
    let systemImage: String
    var size: CGFloat = 22

    @Environment(\.widgetRenderingMode) private var renderingMode

    var body: some View {
        if renderingMode == .fullColor {
            Image(systemName: systemImage)
                .font(.system(size: size * 0.5, weight: .semibold))
                .foregroundStyle(.white)
                .frame(width: size, height: size)
                .background(Color.accentColor.gradient, in: .circle)
        } else {
            Image(systemName: systemImage)
                .font(.system(size: size * 0.62, weight: .semibold))
                .frame(width: size, height: size)
                .widgetAccentable()
        }
    }
}
