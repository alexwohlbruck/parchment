import SwiftUI

/// `RouteBullet.vue`: a line's label on its colour, in Portolan's curated outline, so the bullet in a list is the one
/// on the map beside it.
public struct RouteBullet: View {
    public enum Size: CaseIterable {
        case sm, md, lg

        public var height: CGFloat { switch self { case .sm: 22; case .md: 26; case .lg: 34 } }
        public var padding: CGFloat { switch self { case .sm: 6; case .md: 8; case .lg: 10 } }
        public var fontSize: CGFloat { switch self { case .sm: 12; case .md: 14; case .lg: 18 } }
    }

    public let label: String
    public var color: String?
    public var textColor: String?
    public var shape: String?
    public var size: Size = .sm
    public var title: String?

    public init(label: String, color: String? = nil, textColor: String? = nil, shape: String? = nil, size: Size = .sm, title: String? = nil) {
        self.label = label
        self.color = color
        self.textColor = textColor
        self.shape = shape
        self.size = size
        self.title = title
    }

    @Environment(\.dynamicTypeSize) private var dynamicTypeSize

    /// Bullets grow with the text up to AX1; the label carries the line past that.
    private func scaled(_ base: CGFloat) -> CGFloat {
        TypeScale.scaled(base, relativeTo: .body, at: dynamicTypeSize, cap: .accessibility1)
    }

    public init(_ bullet: LineBullet, size: Size = .sm) {
        self.init(label: bullet.label, color: bullet.color, textColor: bullet.textColor, shape: bullet.shape, size: size)
    }

    public var body: some View {
        let shape = TransitBullets.Shape(curated: shape)
        let compact = TransitBullets.isCompact(label)
        let geometry = TransitBullets.geometry(shape, compact: compact, height: scaled(size.height))
        let outline = BulletOutline(shape: shape, corners: geometry.corners)
        Text(verbatim: label)
            .font(.system(size: scaled(size.fontSize), weight: .semibold))
            .lineLimit(1)
            .truncationMode(.tail)
            .offset(y: geometry.textShift)
            .foregroundStyle(ink)
            .padding(.horizontal, scaled(size.padding))
            .frame(minWidth: geometry.minWidth, minHeight: geometry.height, maxHeight: geometry.height)
            .fixedSize(horizontal: compact, vertical: true)
            .background {
                if geometry.isClipped {
                    outline.fill(fill)
                } else {
                    outline.fill(fill)
                        .overlay { outline.strokeBorder(.white.opacity(0.15), lineWidth: 1) }
                        .shadow(color: .black.opacity(0.18), radius: 1, y: 1)
                }
            }
            .accessibilityElement()
            .accessibilityLabel(Text(verbatim: title ?? label))
    }

    /// With no colour to read, the bullet takes the tint, the app's accent.
    private var fill: AnyShapeStyle {
        color.map { AnyShapeStyle(Color(css: $0)) } ?? AnyShapeStyle(.tint)
    }

    /// With no colour to read, the primary carries white glyphs.
    private var ink: Color {
        color.map { Color(css: TransitBullets.textColor($0, curated: textColor)) } ?? .white
    }
}

/// The bullet's outline: a polygon for the angular shapes, rounded corners for the rest.
private nonisolated struct BulletOutline: InsettableShape {
    let shape: TransitBullets.Shape
    let corners: TransitBullets.Corners
    var inset: CGFloat = 0

    func path(in rect: CGRect) -> Path {
        let rect = rect.insetBy(dx: inset, dy: inset)
        if let polygon = shape.polygon {
            return Path { path in
                path.addLines(polygon.map { CGPoint(x: rect.minX + $0.x * rect.width, y: rect.minY + $0.y * rect.height) })
                path.closeSubpath()
            }
        }
        switch corners {
        case .capsule: return Capsule().path(in: rect)
        case .all(let radius): return RoundedRectangle(cornerRadius: max(radius - inset, 0)).path(in: rect)
        case .topTrailing(let radius):
            return UnevenRoundedRectangle(topTrailingRadius: max(radius - inset, 0)).path(in: rect)
        }
    }

    func inset(by amount: CGFloat) -> BulletOutline {
        var copy = self
        copy.inset += amount
        return copy
    }
}
