import SwiftUI

/// One preview tile per appearance, as a radio group, with the selected one's legend underneath
/// (`LayerAppearancePicker.vue`).
struct LayerAppearancePicker: View {
    let appearances: [LayerAppearance]
    let selected: String
    let paths: [LayerAppearanceControls.PreviewPath]
    let onSelect: (String) -> Void

    private static let previewSize = CGSize(width: 100, height: 42)

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 6) {
                ForEach(appearances) { appearance in
                    tile(appearance)
                }
            }
            if let legend = appearances.first(where: { $0.id == selected })?.legend {
                HStack(spacing: 8) {
                    Text(LocalizedStringKey(legend.from))
                    Capsule()
                        .fill(LinearGradient(colors: legend.colors.map(Self.color), startPoint: .leading, endPoint: .trailing))
                        .frame(height: 6)
                    Text(LocalizedStringKey(legend.to))
                }
                .font(.caption2)
                .foregroundStyle(.secondary)
            }
        }
    }

    private func tile(_ appearance: LayerAppearance) -> some View {
        let isSelected = appearance.id == selected
        let shape = RoundedRectangle(cornerRadius: 8, style: .continuous)
        return Button { onSelect(appearance.id) } label: {
            VStack(spacing: 0) {
                preview(appearance.swatch)
                    .frame(height: 40)
                    .frame(maxWidth: .infinity)
                    .background(Color(.tertiarySystemFill))
                Text(LocalizedStringKey(appearance.name))
                    .font(.caption.weight(.medium))
                    .lineLimit(1)
                    .padding(.vertical, 4)
                    .frame(maxWidth: .infinity)
            }
            .background(Color(.secondarySystemGroupedBackground))
            .clipShape(shape)
            .overlay {
                shape.strokeBorder(isSelected ? Theme.primary : Color(.separator), lineWidth: isSelected ? 2 : 1)
            }
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(isSelected ? [.isSelected] : [])
    }

    /// The swatch strokes along the shared street pattern, stretched to the tile as the web's SVG is.
    private func preview(_ swatch: [LayerAppearance.Swatch]) -> some View {
        Canvas { context, size in
            guard !paths.isEmpty else { return }
            let scale = CGAffineTransform(scaleX: size.width / Self.previewSize.width, y: size.height / Self.previewSize.height)
            for (i, stroke) in swatch.enumerated() {
                let path = paths[i % paths.count]
                let dash = stroke.dash?.split(separator: " ").compactMap { Double($0) }.map { CGFloat($0) } ?? []
                context.stroke(
                    SVGPath.path(path.d).applying(scale),
                    with: .color(Self.color(stroke.color)),
                    style: StrokeStyle(lineWidth: path.width, lineCap: .round, dash: dash)
                )
            }
        }
        .accessibilityHidden(true)
    }

    private static func color(_ css: String) -> Color {
        CSSColor(css).map { Color(uiColor: UIColor(css: $0)) } ?? .clear
    }
}

/// The absolute `M`, `L` and `C` commands the preview paths use.
private enum SVGPath {
    static func path(_ d: String) -> Path {
        var path = Path()
        let scanner = Scanner(string: d)
        scanner.charactersToBeSkipped = .whitespacesAndNewlines.union(CharacterSet(charactersIn: ","))
        var command: Character = "M"
        func point() -> CGPoint? {
            guard let x = scanner.scanDouble(), let y = scanner.scanDouble() else { return nil }
            return CGPoint(x: x, y: y)
        }
        while !scanner.isAtEnd {
            if let letter = scanner.scanCharacter(), letter.isLetter {
                command = letter
            } else {
                scanner.currentIndex = d.index(before: scanner.currentIndex)
            }
            switch command {
            case "M":
                guard let p = point() else { return path }
                path.move(to: p)
                command = "L"
            case "L":
                guard let p = point() else { return path }
                path.addLine(to: p)
            case "C":
                guard let c1 = point(), let c2 = point(), let p = point() else { return path }
                path.addCurve(to: p, control1: c1, control2: c2)
            default:
                return path
            }
        }
        return path
    }
}
