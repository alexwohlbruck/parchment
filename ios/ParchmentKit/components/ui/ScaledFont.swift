import SwiftUI

/// Exact base sizes that still follow Dynamic Type, as a text style does, optionally stopping at a cap (24a).
public enum TypeScale {
    public static func scaled(_ base: CGFloat, relativeTo style: Font.TextStyle = .body, at size: DynamicTypeSize,
                       cap: DynamicTypeSize? = nil) -> CGFloat {
        let clamped = cap.map { min(size, $0) } ?? size
        let traits = UITraitCollection(preferredContentSizeCategory: UIContentSizeCategory(clamped))
        return UIFontMetrics(forTextStyle: style.uiTextStyle).scaledValue(for: base, compatibleWith: traits)
    }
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
