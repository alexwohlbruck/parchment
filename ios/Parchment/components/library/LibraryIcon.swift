import SwiftUI

extension ItemIcon {
    /// A stored look: a theme colour name, or a hex colour on older rows.
    init(look: IconLook, size: Size = .md, variant: Variant = .solid, shape: Shape = .square) {
        let theme = ThemeColor(rawValue: look.color)
        self.init(look.icon ?? LucideIcon.fallback, iconPack: look.iconPack, color: theme ?? .cobalt, size: size, variant: variant,
                  customColor: theme == nil ? look.color : nil, shape: shape)
    }
}

/// An item icon with tiny badges at its top-right corner (`savedPlaceBadges`, the last-saved clock).
struct BadgedIcon<Badge: View>: View {
    let look: IconLook
    var size: ItemIcon.Size = .md
    var variant: ItemIcon.Variant = .solid
    @ViewBuilder var badge: () -> Badge

    var body: some View {
        ItemIcon(look: look, size: size, variant: variant)
            .overlay(alignment: .topTrailing) {
                badge().offset(x: 5, y: -5)
            }
    }
}

/// Up to three overlapping circular icons, for a place's other collections.
struct IconBadges: View {
    let looks: [IconLook]

    var body: some View {
        HStack(spacing: -6) {
            ForEach(Array(looks.prefix(3).enumerated()), id: \.offset) { _, look in
                ItemIcon(look: look, size: .xxs, shape: .circle)
                    .overlay(Circle().strokeBorder(Color(.systemBackground), lineWidth: 1.5))
            }
        }
    }
}
