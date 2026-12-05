import SwiftUI

struct ItemIcon: View {
    enum Variant {
        case solid, ghost
    }

    let systemImage: String
    let color: ThemeColor
    var variant = Variant.ghost
    var size: CGFloat = 32

    var body: some View {
        Image(systemName: systemImage)
            .font(.system(size: size * 0.5, weight: .semibold))
            .foregroundStyle(variant == .ghost ? color.ghostForeground : .white)
            .frame(width: size, height: size)
            .background(
                variant == .ghost ? color.ghostBackground : color.base,
                in: .rect(cornerRadius: size * 0.28, style: .continuous)
            )
            .accessibilityHidden(true)
    }
}
