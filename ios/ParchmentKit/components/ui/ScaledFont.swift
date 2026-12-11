import SwiftUI

/// Exact base sizes that still follow Dynamic Type, as a text style does, optionally stopping at a cap (24a).
public enum TypeScale {
    public static func scaled(_ base: CGFloat, relativeTo style: Font.TextStyle = .body, at size: DynamicTypeSize,
                       cap: DynamicTypeSize? = nil) -> CGFloat {
        let clamped = cap.map { min(size, $0) } ?? size
        #if os(watchOS)
        return base * watchFactor(clamped)
        #else
        let traits = UITraitCollection(preferredContentSizeCategory: UIContentSizeCategory(clamped))
        return UIFontMetrics(forTextStyle: style.uiTextStyle).scaledValue(for: base, compatibleWith: traits)
        #endif
    }

    #if os(watchOS)
    /// watchOS has no font metrics to ask: body text's growth per size, near enough for a bullet's label.
    private static func watchFactor(_ size: DynamicTypeSize) -> CGFloat {
        switch size {
        case .xSmall: 0.82
        case .small: 0.88
        case .medium: 0.94
        case .large: 1
        case .xLarge: 1.12
        case .xxLarge: 1.24
        case .xxxLarge: 1.35
        case .accessibility1: 1.6
        case .accessibility2: 1.9
        case .accessibility3: 2.2
        default: 2.6
        }
    }
    #endif
}

private struct ScaledFont: ViewModifier {
    var size: CGFloat
    var weight: Font.Weight?
    var design: Font.Design?
    var style: Font.TextStyle
    var cap: DynamicTypeSize?

    @Environment(\.dynamicTypeSize) private var dynamicTypeSize

    func body(content: Content) -> some View {
        content.font(.system(size: TypeScale.scaled(size, relativeTo: style, at: dynamicTypeSize, cap: cap), weight: weight, design: design))
    }
}

public extension View {
    /// `.font(.system(size:))` that grows with Dynamic Type like `style`, stopping at `cap` when given.
    func scaledFont(_ size: CGFloat, weight: Font.Weight? = nil, design: Font.Design? = nil, relativeTo style: Font.TextStyle,
                    cap: DynamicTypeSize? = nil) -> some View {
        modifier(ScaledFont(size: size, weight: weight, design: design, style: style, cap: cap))
    }
}

#if !os(watchOS)
public extension Font.TextStyle {
    var uiTextStyle: UIFont.TextStyle {
        switch self {
        case .largeTitle: .largeTitle
        case .title: .title1
        case .title2: .title2
        case .title3: .title3
        case .headline: .headline
        case .subheadline: .subheadline
        case .callout: .callout
        case .footnote: .footnote
        case .caption: .caption1
        case .caption2: .caption2
        default: .body
        }
    }
}
#endif
