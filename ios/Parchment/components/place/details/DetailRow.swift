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

/// A detail row: a Lucide glyph and its text, as `DetailItem.vue`.
struct DetailRow<Content: View>: View {
    let icon: String
    var actions = DetailActions()
    @ViewBuilder let content: Content

    var body: some View {
        HStack(alignment: .center, spacing: 12) {
            LucideGlyph(name: icon)
                .foregroundStyle(.secondary)
            VStack(alignment: .leading, spacing: 2) { content }
                .frame(maxWidth: .infinity, alignment: .leading)
        }
        .contentShape(.rect)
        .detailActions(actions)
    }
}

extension DetailRow where Content == DetailText {
    /// A value with an optional second line; `link` makes it open that URL.
    init(icon: String, value: String, description: String? = nil, link: URL? = nil, actions: DetailActions = DetailActions()) {
        self.icon = icon
        self.actions = actions
        content = DetailText(value: value, description: description, link: link)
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
            Text(value).lineLimit(1)
        }
        if let description, !description.isEmpty {
            Text(description)
                .font(.subheadline)
                .foregroundStyle(.secondary)
                .lineLimit(1)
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

/// A row that expands into a muted inset panel, as `DetailDisclosure.vue`.
struct DetailDisclosure<Title: View, Body: View>: View {
    let icon: String
    var subtitle: String?
    var actions = DetailActions()
    @Binding var isExpanded: Bool
    @ViewBuilder let title: Title
    @ViewBuilder let content: Body

    var body: some View {
        DisclosureGroup(isExpanded: $isExpanded) {
            content
                .font(.subheadline)
                .padding(12)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(Color(.quaternarySystemFill), in: RoundedRectangle(cornerRadius: 6, style: .continuous))
                .padding(.top, 12)
        } label: {
            HStack(spacing: 12) {
                LucideGlyph(name: icon)
                    .foregroundStyle(.secondary)
                VStack(alignment: .leading, spacing: 2) {
                    title.font(.subheadline.weight(.medium))
                    if let subtitle, !subtitle.isEmpty {
                        Text(subtitle)
                            .font(.caption)
                            .foregroundStyle(.secondary)
                            .lineLimit(1)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .contentShape(.rect)
            .detailActions(actions)
        }
        .disclosureGroupStyle(TrailingChevronStyle())
    }
}

/// The label fills the row, the chevron sits at the trailing end and turns when open.
private struct TrailingChevronStyle: DisclosureGroupStyle {
    func makeBody(configuration: Configuration) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            Button {
                withAnimation(.smooth) { configuration.isExpanded.toggle() }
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
            if configuration.isExpanded {
                configuration.content
                    .transition(.opacity.combined(with: .move(edge: .top)))
            }
        }
    }
}

/// A rounded grouped card around a set of rows, as `PlaceSection.vue`.
struct PlaceSection<Content: View>: View {
    @ViewBuilder let content: Content

    var body: some View {
        VStack(alignment: .leading, spacing: 12) { content }
            .padding(12)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(Color(.tertiarySystemFill), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
    }
}
