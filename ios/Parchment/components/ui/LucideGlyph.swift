import SwiftUI

/// A Lucide glyph by its stored name, drawn as text in the Lucide font at `size` points.
struct LucideGlyph: View {
    let name: String
    var size: CGFloat = 16

    var body: some View {
        Text(verbatim: LucideIcon.glyph(name))
            .font(.custom(LucideIcon.fontName, fixedSize: size))
            .frame(width: size, height: size)
            .accessibilityHidden(true)
    }
}
