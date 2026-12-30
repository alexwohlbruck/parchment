import SwiftUI
import WidgetKit

/// A line's bullet in a widget: its own colours in full colour; outlined with the label in the tinted and clear home
/// screens, where a filled shape would flatten into a blob.
public struct WidgetBullet: View {
    let bullet: LineBullet
    var size: RouteBullet.Size = .sm

    public init(bullet: LineBullet, size: RouteBullet.Size = .sm) {
        self.bullet = bullet
        self.size = size
    }

    @Environment(\.widgetRenderingMode) private var renderingMode

    public var body: some View {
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
