import ParchmentKit
import SwiftUI
import WidgetKit

/// A line's bullet in a widget: its own colours in full colour; outlined with the label in the tinted and clear home
/// screens, where a filled shape would flatten into a blob.
struct WidgetBullet: View {
    let bullet: LineBullet
    var size: RouteBullet.Size = .sm

    @Environment(\.widgetRenderingMode) private var renderingMode

    var body: some View {
        if renderingMode == .fullColor {
            RouteBullet(bullet, size: size)
        } else {
            Text(verbatim: bullet.label)
                .font(.system(size: size.fontSize, weight: .bold))
                .lineLimit(1)
                .padding(.horizontal, size.padding - 2)
                .frame(minWidth: size.height - 2, minHeight: size.height - 2)
                .fixedSize()
                .overlay { Capsule().strokeBorder(lineWidth: 1.5) }
                .widgetAccentable()
        }
    }
}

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
