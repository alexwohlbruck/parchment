import ParchmentKit
import SwiftUI

/// A canvas annotation's tool symbol on a tile of its colour, in a 24 pt column.
struct AnnotationToolGlyph: View {
    let tool: AnnotationTool
    let color: String?

    @ScaledMetric(relativeTo: .caption2) private var tile: CGFloat = 16

    var body: some View {
        Image(systemName: CanvasLayerNames.symbol(tool))
            .scaledFont(9, weight: .bold, relativeTo: .caption2, cap: .accessibility1)
            .foregroundStyle(.white)
            .frame(width: tile, height: tile)
            .background(fill, in: .rect(cornerRadius: 4, style: .continuous))
            .frame(minWidth: 24)
    }

    private var fill: Color {
        Color(uiColor: UIColor(css: CSSColor(ThemeColor.hex(color ?? AnnotationStyle.defaultColor)) ?? CSSColor("#3B82F6")!))
    }
}
