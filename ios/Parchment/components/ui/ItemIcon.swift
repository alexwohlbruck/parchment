import ParchmentKit
import SwiftUI

enum IconPack: String, Sendable {
    case lucide, maki
}

/// The web's `ItemIcon`: a user-content or category icon on a tinted tile.
struct ItemIcon: View {
    enum Size: CaseIterable {
        case xxs, xs, sm, md, lg

        var tile: CGFloat {
            switch self {
            case .xxs: 16
            case .xs: 20
            case .sm: 32
            case .md: 40
            case .lg: 48
            }
        }

        var glyph: CGFloat {
            switch self {
            case .xxs: 10
            case .xs: 12
            case .sm: 16
            case .md: 20
            case .lg: 24
            }
        }
    }

    enum Variant {
        case solid, ghost
    }

    enum Shape {
        case square, circle
    }

    private enum Glyph {
        case lucide(String), maki(String), system(String)
    }

    private let glyph: Glyph
    private let color: ThemeColor
    private let size: Size
    private let variant: Variant
    private let plain: Bool
    private let customColor: String?
    private let shape: Shape
    private let imageURL: URL?

    @Environment(\.surface) private var surface
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.displayScale) private var displayScale
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize

    /// Icons grow with the text beside them up to AX1; the row's label carries the meaning past that.
    private func scaled(_ base: CGFloat) -> CGFloat {
        TypeScale.scaled(base, relativeTo: .body, at: dynamicTypeSize, cap: .accessibility1)
    }

    init(
        _ icon: String = LucideIcon.fallback,
        iconPack: IconPack = .lucide,
        color: ThemeColor = .cobalt,
        size: Size = .md,
        variant: Variant = .solid,
        plain: Bool = false,
        customColor: String? = nil,
        shape: Shape = .square,
        imageURL: URL? = nil
    ) {
        glyph = iconPack == .maki ? .maki(icon) : .lucide(icon)
        self.color = color
        self.size = size
        self.variant = variant
        self.plain = plain
        self.customColor = customColor
        self.shape = shape
        self.imageURL = imageURL
    }

    /// The same tile around an SF Symbol, for app chrome such as the dashboard and settings.
    init(systemImage: String, color: ThemeColor, size: Size = .sm, variant: Variant = .ghost) {
        glyph = .system(systemImage)
        self.color = color
        self.size = size
        self.variant = variant
        plain = false
        customColor = nil
        shape = .square
        imageURL = nil
    }

    var body: some View {
        let colors = tileColors
        content(foreground: colors.foreground)
            .frame(width: scaled(size.tile), height: scaled(size.tile))
            .background(plain ? .clear : colors.background.opacity(isSolidOnGlass ? Self.glassOpacity : 1), in: tileShape)
            .clipShape(tileShape)
            .overlay {
                if imageURL != nil { tileShape.strokeBorder(.separator, lineWidth: 1 / displayScale) }
            }
            .accessibilityIgnoresInvertColors()
            .accessibilityHidden(true)
    }

    @ViewBuilder
    private func content(foreground: Color) -> some View {
        if let imageURL {
            RemoteImage(url: imageURL) { (phase: RemoteImagePhase) in
                switch phase {
                case .success(let image): image.resizable().scaledToFit()
                case .loading, .failure: Color.clear
                }
            }
            .padding(2)
        } else {
            glyphView
                .foregroundStyle(plain ? AnyShapeStyle(.foreground) : AnyShapeStyle(foreground))
        }
    }

    @ViewBuilder
    private var glyphView: some View {
        switch glyph {
        case .lucide(let name):
            Text(verbatim: LucideIcon.glyph(name))
                .font(.custom(LucideIcon.fontName, fixedSize: scaled(size.glyph)))
                .frame(width: scaled(size.glyph), height: scaled(size.glyph))
        case .maki(let name):
            Image(MakiIcon.assetName(name))
                .renderingMode(.template)
                .resizable()
                .scaledToFit()
                .frame(width: scaled(size.glyph), height: scaled(size.glyph))
        case .system(let name):
            Image(systemName: name)
                .font(.system(size: scaled(size.glyph), weight: .semibold))
                .frame(width: scaled(size.glyph), height: scaled(size.glyph))
        }
    }

    /// Lets the sheet's glass through a solid tile, which would otherwise read as a sticker on it.
    private static let glassOpacity = 0.5

    private var isSolidOnGlass: Bool { surface == .glass && variant == .solid && imageURL == nil }

    private var tileShape: RoundedRectangle {
        switch shape {
        case .square: RoundedRectangle(cornerRadius: 6, style: .continuous)
        case .circle: RoundedRectangle(cornerRadius: scaled(size.tile) / 2, style: .circular)
        }
    }

    private var tileColors: (background: Color, foreground: Color) {
        if imageURL != nil { return (Color(uiColor: .systemBackground), .primary) }
        if let customColor { return customTile(customColor) }
        return variant == .ghost ? color.ghost : color.solid
    }

    private func customTile(_ color: String) -> (background: Color, foreground: Color) {
        let isDark = colorScheme == .dark
        let raw = Self.color(css: color) ?? .clear
        guard let tint = customColorTint(color, variant: variant == .ghost ? .ghost : .solid, isDark: isDark),
              let foreground = Self.color(css: tint.foreground)
        else { return (raw, .white) }
        let background = variant == .ghost ? raw.opacity(isDark ? 0.2 : 0.1) : tint.background.flatMap(Self.color(css:)) ?? raw
        return (background, foreground)
    }

    private static func color(css: String) -> Color? { Color(css: css) }
}
