import SwiftUI

/// The place's remaining OpenStreetMap tags, grouped, as `OsmTagsWidget.vue`, drawn as Details rows: each a caption
/// over its value. Tapping a value copies it.
struct OsmTagsWidget: View {
    let tags: [PlaceWidgetsModel.OsmTag]

    @Environment(\.locale) private var locale
    @Environment(\.copyText) private var copyText
    @Environment(\.openInApp) private var openInApp

    var body: some View {
        let groups = OsmTagRows.groups(tags.map { ($0.key, $0.value) }, metric: AppStore.shared.unitSystem == .metric, locale: locale)
        if !groups.isEmpty {
            PlaceSection {
                ForEach(groups) { group in
                    VStack(alignment: .leading, spacing: 6) {
                        if let caption = group.caption {
                            Text(verbatim: caption).font(.footnote.weight(.semibold)).foregroundStyle(.secondary)
                        }
                        ForEach(group.rows) { row($0) }
                    }
                    .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                }
            }
        }
    }

    private func row(_ row: OsmTagRows.Row) -> some View {
        Button {
            if let link = row.link {
                openInApp(link)
            } else {
                copyText(row.rawValue, String(localized: "place.osmTags.copiedMessage \(row.label)"))
            }
        } label: {
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: row.label).font(.footnote).foregroundStyle(.secondary)
                Text(verbatim: row.text)
                    .foregroundStyle(row.link == nil ? AnyShapeStyle(.primary) : AnyShapeStyle(.tint))
                    .multilineTextAlignment(.leading)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.leading, row.nested ? 12 : 0)
            .contentShape(.rect)
        }
        .buttonStyle(.plain)
    }
}
