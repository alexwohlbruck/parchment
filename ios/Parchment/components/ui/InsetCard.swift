import SwiftUI

extension View {
    /// Groups content inside a sheet or card on the surface's platter: callouts, pickers, stat strips and inline cards.
    func insetCard(cornerRadius: CGFloat = InsetCard.cornerRadius) -> some View {
        modifier(Platter(shape: RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)))
    }
}

enum InsetCard {
    static let cornerRadius: CGFloat = 12
}

private struct Platter<S: Shape>: ViewModifier {
    let shape: S
    @Environment(\.surface) private var surface

    func body(content: Content) -> some View {
        content.background(surface.platter, in: shape)
    }
}

/// A one-line callout inside a sheet: a symbol and a footnote on an inset card, secondary unless `tint` is set.
struct InlineNotice: View {
    private let text: Text
    private let systemImage: String
    private let tint: Color?

    init(_ key: LocalizedStringKey, systemImage: String, tint: Color? = nil) {
        text = Text(key)
        self.systemImage = systemImage
        self.tint = tint
    }

    init(verbatim string: String, systemImage: String, tint: Color? = nil) {
        text = Text(verbatim: string)
        self.systemImage = systemImage
        self.tint = tint
    }

    var body: some View {
        let label = Label { text } icon: { Image(systemName: systemImage) }
            .font(.footnote)
            .foregroundStyle(tint.map(AnyShapeStyle.init) ?? AnyShapeStyle(.secondary))
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, 12)
            .padding(.vertical, 10)
            .accessibilityElement(children: .combine)
        if let tint {
            label.background(tint.opacity(0.12), in: .rect(cornerRadius: InsetCard.cornerRadius, style: .continuous))
        } else {
            label.insetCard()
        }
    }
}

extension View {
    /// A list row that draws its own content, with no cell background or separator, so page content can sit above
    /// stock sections in one plain list.
    func bareListRow() -> some View {
        listRowInsets(EdgeInsets(top: 8, leading: 20, bottom: 8, trailing: 20))
            .listRowBackground(Color.clear)
            .listRowSeparator(.hidden)
    }
}
