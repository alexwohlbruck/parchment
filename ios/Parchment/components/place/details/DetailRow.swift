import ParchmentKit
import SwiftUI

/// Copy and View on OpenStreetMap for one row, which the web reveals on hover. Touch gets them in a long-press menu.
struct DetailActions: Equatable {
    var copyValue: String?
    /// The confirmation shown once copied.
    var copyMessage: String?
    var osmURL: URL?

    var isEmpty: Bool { copyValue == nil && osmURL == nil }

    /// The OSM link at this point, for rows about a location.
    static func osm(_ url: URL?, at point: Coordinates?) -> URL? {
        guard let url, let point else { return url }
        return URL(string: "\(url.absoluteString)#map=19/\(point.lat)/\(point.lng)")
    }
}

extension EnvironmentValues {
    /// Copies text and confirms it with the given message.
    @Entry var copyText: (_ text: String, _ message: String) -> Void = { text, _ in UIPasteboard.general.string = text }
    /// Opens a web page in the in-app browser.
    @Entry var openInApp: (URL) -> Void = { _ in }
}

/// A Details row as Maps draws one: a caption above its value. `content` is the value.
struct DetailRow<Content: View>: View {
    let label: String
    var actions = DetailActions()
    @ViewBuilder let content: Content

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(verbatim: label)
                .font(.footnote)
                .foregroundStyle(.secondary)
            content
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .contentShape(.rect)
        .detailActions(actions)
    }
}

extension DetailRow where Content == DetailText {
    /// A value with an optional second line; `link` makes it open that URL.
    init(label: String, value: String, description: String? = nil, link: URL? = nil, actions: DetailActions = DetailActions()) {
        self.label = label
        self.actions = actions
        content = DetailText(value: value, description: description, link: link)
    }
}

/// A row stating one fact, led by its glyph: an amenity, or one of the server's chips.
struct DetailFactRow<Label: View>: View {
    let icon: String
    @ViewBuilder let label: Label

    var body: some View {
        HStack(spacing: 8) {
            LucideGlyph(name: icon, size: 18)
                .foregroundStyle(.secondary)
                .frame(width: PlaceRowMetrics.symbolColumn, alignment: .leading)
            label.frame(maxWidth: .infinity, alignment: .leading)
        }
        .contentShape(.rect)
    }
}

struct DetailText: View {
    let value: String
    var description: String?
    var link: URL?

    @Environment(\.openURL) private var openURL
    @Environment(\.openInApp) private var openInApp

    var body: some View {
        if let link {
            Button {
                if link.scheme?.hasPrefix("http") == true { openInApp(link) } else { openURL(link) }
            } label: {
                Text(value).lineLimit(1).truncationMode(.tail).foregroundStyle(.tint)
            }
            .buttonStyle(.plain)
        } else {
            Text(value)
        }
        if let description, !description.isEmpty {
            Text(description).foregroundStyle(.secondary)
        }
    }
}

extension View {
    @ViewBuilder
    func detailActions(_ actions: DetailActions) -> some View {
        if actions.isEmpty {
            self
        } else {
            modifier(DetailActionsMenu(actions: actions))
        }
    }
}

private struct DetailActionsMenu: ViewModifier {
    let actions: DetailActions

    @Environment(\.copyText) private var copyText
    @Environment(\.openInApp) private var openInApp

    func body(content: Content) -> some View {
        content.contextMenu {
            if let value = actions.copyValue {
                Button {
                    copyText(value, actions.copyMessage ?? "")
                } label: {
                    Label("general.copy", systemImage: "doc.on.doc")
                }
            }
            if let osm = actions.osmURL {
                Button {
                    openInApp(osm)
                } label: {
                    Label("place.details.viewOnOpenStreetMap", systemImage: "arrow.up.right.square")
                }
            }
        }
    }
}

/// A Details row that expands, as `DetailDisclosure.vue`: the caption and value, then the extra rows beneath.
struct DetailDisclosure<Title: View, Body: View>: View {
    let label: String
    var subtitle: String?
    var actions = DetailActions()
    @Binding var isExpanded: Bool
    @ViewBuilder let title: Title
    @ViewBuilder let content: Body

    var body: some View {
        DisclosureGroup(isExpanded: $isExpanded) {
            // Each revealed row is its own row of the card, divided like the rest.
            VStack(alignment: .leading, spacing: 0) {
                Group(subviews: content) { rows in
                    ForEach(rows) { row in
                        Divider().padding(.top, PlaceRowMetrics.padding)
                        row.padding(.top, PlaceRowMetrics.padding)
                    }
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        } label: {
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: label).font(.footnote).foregroundStyle(.secondary)
                title
                if let subtitle, !subtitle.isEmpty {
                    Text(subtitle).foregroundStyle(.secondary)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .contentShape(.rect)
            .detailActions(actions)
        }
        .disclosureGroupStyle(TrailingChevronStyle())
    }
}

/// The label fills the row, the chevron sits at the trailing end and turns when open.
private struct TrailingChevronStyle: DisclosureGroupStyle {
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    func makeBody(configuration: Configuration) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            Button {
                withAnimation(.disclosure(reduceMotion: reduceMotion)) { configuration.isExpanded.toggle() }
            } label: {
                HStack(spacing: 8) {
                    configuration.label
                    Image(systemName: "chevron.down")
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(.secondary)
                        .rotationEffect(.degrees(configuration.isExpanded ? 180 : 0))
                }
            }
            .buttonStyle(.plain)
            configuration.content.disclosureReveal(configuration.isExpanded)
        }
    }
}

/// An inset-grouped section, as Maps' Details: an optional heading over a rounded group whose rows are divided by
/// inset hairlines.
struct PlaceSection<Content: View>: View {
    var title: LocalizedStringKey?
    @ViewBuilder let content: Content


    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            if let title {
                Text(title)
                    .font(.title3.bold())
                    .accessibilityAddTraits(.isHeader)
            }
            VStack(alignment: .leading, spacing: 0) {
                Group(subviews: content) { rows in
                    ForEach(Array(rows.enumerated()), id: \.element.id) { index, row in
                        if index > 0 { Divider() }
                        row.padding(.vertical, PlaceRowMetrics.padding)
                    }
                }
            }
            .padding(.horizontal, 16)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(Color(.tertiarySystemFill), in: .rect(cornerRadius: 12, style: .continuous))
        }
    }
}

/// The Details card's row metrics.
enum PlaceRowMetrics {
    static let padding: CGFloat = 11
    /// The leading column a row's symbol sits in.
    static let symbolColumn: CGFloat = 28
}
