import SwiftUI

/// The leading column of a list row: a plain accent symbol, or a tile where its colour is the user's own. Every row
/// gives it the same width, so titles and separators line up down a list.
struct RowIcon: View {
    private enum Glyph {
        case symbol(String), lucide(String), tile(AnyView)
    }

    private let glyph: Glyph
    /// A selected sidebar row is filled with the accent, which would swallow an accent symbol.
    @Environment(\.backgroundProminence) private var prominence
    @ScaledMetric(relativeTo: .body) private var column = 32
    @ScaledMetric(relativeTo: .body) private var lucideSize = 20

    init(systemImage: String) {
        glyph = .symbol(systemImage)
    }

    /// A Lucide glyph, for icons the user or the web chose.
    init(lucide name: String) {
        glyph = .lucide(name)
    }

    /// A coloured tile, only where the colour is user data, such as a collection's.
    init(@ViewBuilder tile: () -> some View) {
        glyph = .tile(AnyView(tile()))
    }

    var body: some View {
        content
            .frame(width: column)
            .accessibilityHidden(true)
    }

    @ViewBuilder
    private var content: some View {
        switch glyph {
        case .symbol(let name):
            Image(systemName: name)
                .font(.body)
                .imageScale(.large)
                .foregroundStyle(prominence == .increased ? Theme.primaryForeground : Theme.primary)
        case .lucide(let name):
            Text(verbatim: LucideIcon.glyph(name))
                .font(.custom(LucideIcon.fontName, fixedSize: lucideSize))
                .foregroundStyle(prominence == .increased ? Theme.primaryForeground : Theme.primary)
        case .tile(let tile):
            tile
        }
    }
}

/// A list row's label: icon, title and an optional secondary line. The trailing accessory comes from the stock
/// control it sits in, a `Toggle`, `NavigationLink`, `Picker` or `LabeledContent`.
struct RowLabel<Title: View>: View {
    private let title: Title
    private let subtitle: Text?
    private let icon: RowIcon?

    @Environment(\.dynamicTypeSize) private var dynamicTypeSize

    init(icon: RowIcon?, subtitle: Text? = nil, @ViewBuilder title: () -> Title) {
        self.title = title()
        self.subtitle = subtitle
        self.icon = icon
    }

    var body: some View {
        Label {
            VStack(alignment: .leading, spacing: 2) {
                title
                    .lineLimit(dynamicTypeSize.isAccessibilitySize ? nil : 1)
                if let subtitle {
                    subtitle
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                        .lineLimit(dynamicTypeSize.isAccessibilitySize ? nil : 2)
                }
            }
            .alignmentGuide(.listRowSeparatorLeading) { $0[.leading] }
        } icon: {
            icon
        }
    }
}

extension RowLabel where Title == Text {
    init(_ title: Text, subtitle: Text? = nil, icon: RowIcon?) {
        self.init(icon: icon, subtitle: subtitle) { title }
    }

    init(_ title: LocalizedStringKey, subtitle: Text? = nil, systemImage: String) {
        self.init(Text(title), subtitle: subtitle, icon: RowIcon(systemImage: systemImage))
    }

    init(verbatim title: String, subtitle: Text? = nil, icon: RowIcon?) {
        self.init(Text(verbatim: title), subtitle: subtitle, icon: icon)
    }
}

/// A count at the end of a row, as Maps' and Settings' trailing values.
struct RowCount: View {
    let count: Int

    var body: some View {
        Text(count, format: .number)
            .foregroundStyle(.secondary)
            .monospacedDigit()
    }
}
